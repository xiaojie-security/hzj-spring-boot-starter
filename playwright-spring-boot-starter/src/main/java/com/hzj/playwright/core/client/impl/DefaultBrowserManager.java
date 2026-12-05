package com.hzj.playwright.core.client.impl;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.notifier.TaskNotifierRegistry;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Playwright;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 默认浏览器管理器。
 *
 * <p>静态配置在构造时读取一次；运行时配置在每次 {@link #newPage()} 时读取，
 * 因此不同任务可以使用不同配置。Playwright 实例由外部注入并统一管理关闭。</p>
 */
public class DefaultBrowserManager extends AbstractBrowserManager {

    private final Playwright playwright;
    private final PlaywrightStaticConfig staticConfig;
    private final PlaywrightRuntimeConfigProvider runtimeConfigProvider;
    private final ActionGuard actionGuard;
    private final TaskNotifierRegistry notifierRegistry;

    private volatile Browser browser;
    private final Object launchLock = new Object();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * 直接接受配置对象的构造器，Spring 链路使用：静态配置由配置类读取一次并共享。
     */
    public DefaultBrowserManager(Playwright playwright,
                                 PlaywrightStaticConfig staticConfig,
                                 PlaywrightRuntimeConfigProvider runtimeConfigProvider,
                                 ActionGuard actionGuard) {
        this(playwright, staticConfig, runtimeConfigProvider, actionGuard, TaskNotifierRegistry.noop());
    }

    /**
     * 完整构造器：可注入任务异常通知器注册表。
     */
    public DefaultBrowserManager(Playwright playwright,
                                 PlaywrightStaticConfig staticConfig,
                                 PlaywrightRuntimeConfigProvider runtimeConfigProvider,
                                 ActionGuard actionGuard,
                                 TaskNotifierRegistry notifierRegistry) {
        this.playwright = Objects.requireNonNull(playwright, "Playwright 实例不能为空");
        this.runtimeConfigProvider = Objects.requireNonNull(runtimeConfigProvider,
                "PlaywrightRuntimeConfigProvider 不能为空");
        this.staticConfig = staticConfig == null ? new PlaywrightStaticConfig() : staticConfig;
        this.actionGuard = actionGuard == null ? new DefaultActionGuard() : actionGuard;
        this.notifierRegistry = notifierRegistry == null ? TaskNotifierRegistry.noop() : notifierRegistry;
        log.info("DefaultBrowserManager 已读取启动期配置，内核: {}, 无头模式: {}",
                this.staticConfig.getBrowserType(), this.staticConfig.isHeadless());
    }

    /**
     * 兼容构造器：直接从 Provider 读取静态配置（手工装配场景）。
     */
    public DefaultBrowserManager(Playwright playwright,
                                 PlaywrightStaticConfigProvider staticConfigProvider,
                                 PlaywrightRuntimeConfigProvider runtimeConfigProvider,
                                 ActionGuard actionGuard) {
        this(playwright, resolveStaticConfig(staticConfigProvider), runtimeConfigProvider, actionGuard);
    }

    private static PlaywrightStaticConfig resolveStaticConfig(PlaywrightStaticConfigProvider provider) {
        Objects.requireNonNull(provider, "PlaywrightStaticConfigProvider 不能为空");
        PlaywrightStaticConfig provided = provider.getConfig();
        return provided == null ? new PlaywrightStaticConfig() : provided;
    }

    @Override
    public Browser getBrowser() {
        Browser current = browser;
        if (current != null && current.isConnected()) {
            return current;
        }
        synchronized (launchLock) {
            current = browser;
            if (current == null || !current.isConnected()) {
                if (closed.get()) {
                    throw new IllegalStateException("BrowserManager 已关闭，无法再次启动浏览器");
                }
                current = launch(playwright, staticConfig);
                browser = current;
                log.info("getBrowser 浏览器已启动，内核: {}", staticConfig.getBrowserType());
            }
            return current;
        }
    }

    @Override
    public BrowserContext newContext() {
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        return getBrowser().newContext(buildContextOptions(runtimeConfig));
    }

    @Override
    public PlaywrightPage newPage() {
        return createPage("newPage", runtimeConfigProvider.getConfig());
    }

    @Override
    public <T> T execute(Function<PlaywrightPage, T> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        try (PlaywrightPage page = createPage("execute", runtimeConfig)) {
            try {
                return action.apply(page);
            } catch (RuntimeException e) {
                publishFailure("execute", e, runtimeConfig, safePageUrl(page));
                throw e;
            }
        }
    }

    @Override
    public void run(Consumer<PlaywrightPage> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        try (PlaywrightPage page = createPage("run", runtimeConfig)) {
            try {
                action.accept(page);
            } catch (RuntimeException e) {
                publishFailure("run", e, runtimeConfig, safePageUrl(page));
                throw e;
            }
        }
    }

    @Override
    public void notifyFailure(String stage, Throwable error, String pageUrl) {
        publishFailure(stage, error, runtimeConfigProvider.getConfig(), pageUrl);
    }

    /**
     * 创建页面；创建阶段失败时关闭上下文并按本次任务配置发送通知。
     */
    private PlaywrightPage createPage(String stage, PlaywrightRuntimeConfig runtimeConfig) {
        BrowserContext context = null;
        try {
            context = getBrowser().newContext(buildContextOptions(runtimeConfig));
            return new PlaywrightPage(context, context.newPage(), runtimeConfig,
                    staticConfig.getTimeout(), actionGuard);
        } catch (RuntimeException e) {
            if (context != null) {
                try {
                    context.close();
                } catch (RuntimeException closeError) {
                    log.debug("createPage 失败后关闭上下文时忽略异常", closeError);
                }
            }
            publishFailure(stage, e, runtimeConfig, null);
            throw e;
        }
    }

    /**
     * 组装并分发通知。通知逻辑的异常由注册表吞掉，这里只负责构建消息。
     */
    private void publishFailure(String stage, Throwable error,
                                PlaywrightRuntimeConfig runtimeConfig, String rawUrl) {
        if (error == null) {
            return;
        }
        TaskNotification notification = TaskNotification.builder()
                .taskId(UUID.randomUUID().toString())
                .stage(stage)
                .pageUrl(safeUrl(rawUrl))
                .errorType(error.getClass().getName())
                .message(error.getMessage())
                .error(error)
                .timestamp(System.currentTimeMillis())
                .build();
        notifierRegistry.publish(runtimeConfig, notification);
    }

    /**
     * 读取页面地址，读取本身失败时返回 null，绝不覆盖原任务异常。
     */
    private static String safePageUrl(PlaywrightPage page) {
        try {
            return page.url();
        } catch (RuntimeException e) {
            log.debug("publishFailure 读取页面地址失败", e);
            return null;
        }
    }

    /**
     * 去掉 query 与 fragment，避免 token 等敏感参数进入通知渠道。
     */
    private static String safeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) {
            return null;
        }
        int index = rawUrl.indexOf('?');
        if (index < 0) {
            index = rawUrl.indexOf('#');
        }
        return index < 0 ? rawUrl : rawUrl.substring(0, index);
    }

    @Override
    public boolean isLaunched() {
        Browser current = browser;
        return current != null && current.isConnected();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (launchLock) {
            Browser current = browser;
            browser = null;
            if (current != null && current.isConnected()) {
                try {
                    current.close();
                    log.info("close 浏览器已关闭");
                } catch (RuntimeException e) {
                    log.warn("close 关闭浏览器时发生异常", e);
                }
            }
        }
    }
}
