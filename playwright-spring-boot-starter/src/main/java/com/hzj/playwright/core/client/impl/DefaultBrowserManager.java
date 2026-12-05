package com.hzj.playwright.core.client.impl;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Playwright;

import java.util.Objects;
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
        this.playwright = Objects.requireNonNull(playwright, "Playwright 实例不能为空");
        this.runtimeConfigProvider = Objects.requireNonNull(runtimeConfigProvider,
                "PlaywrightRuntimeConfigProvider 不能为空");
        this.staticConfig = staticConfig == null ? new PlaywrightStaticConfig() : staticConfig;
        this.actionGuard = actionGuard == null ? new DefaultActionGuard() : actionGuard;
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
        return createPage(null, "newPage", runtimeConfigProvider.getConfig());
    }

    @Override
    public <T> T execute(Function<PlaywrightPage, T> action) {
        return execute(null, action);
    }

    @Override
    public <T> T execute(TaskNotifier notifier, Function<PlaywrightPage, T> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        try (PlaywrightPage page = createPage(notifier, "execute", runtimeConfig)) {
            try {
                return action.apply(page);
            } catch (RuntimeException e) {
                TaskNotifierSupport.notifyQuietly(notifier, "execute", e, safePageUrl(page));
                throw e;
            }
        }
    }

    @Override
    public void run(Consumer<PlaywrightPage> action) {
        run(null, action);
    }

    @Override
    public void run(TaskNotifier notifier, Consumer<PlaywrightPage> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        try (PlaywrightPage page = createPage(notifier, "run", runtimeConfig)) {
            try {
                action.accept(page);
            } catch (RuntimeException e) {
                TaskNotifierSupport.notifyQuietly(notifier, "run", e, safePageUrl(page));
                throw e;
            }
        }
    }

    /**
     * 创建页面；创建阶段失败时关闭上下文并把异常交给本次任务的通知器。
     */
    private PlaywrightPage createPage(TaskNotifier notifier, String stage,
                                      PlaywrightRuntimeConfig runtimeConfig) {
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
            TaskNotifierSupport.notifyQuietly(notifier, stage, e, null);
            throw e;
        }
    }

    /**
     * 读取页面地址，读取本身失败时返回 null，绝不覆盖原任务异常。
     */
    private static String safePageUrl(PlaywrightPage page) {
        try {
            return page.url();
        } catch (RuntimeException e) {
            log.debug("读取页面地址失败", e);
            return null;
        }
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
