package com.hzj.playwright.core.client.impl;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.task.TaskRetrySupport;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.LaunchConfig;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Playwright;

import java.util.List;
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

    /**
     * 页面级默认检测器（通常是 Spring 装配好的 {@code ChallengeDetectorManager} 链），
     * 为空表示不做任何检测。页面本身不认识任何具体策略。
     */
    private final ChallengeDetector defaultDetector;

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
        this(playwright, staticConfig, runtimeConfigProvider, actionGuard, null);
    }

    /**
     * 完整构造器：额外接收页面级默认检测器。
     *
     * @param defaultDetector 检测器链，可为空（此时页面不做检测）
     */
    public DefaultBrowserManager(Playwright playwright,
                                 PlaywrightStaticConfig staticConfig,
                                 PlaywrightRuntimeConfigProvider runtimeConfigProvider,
                                 ActionGuard actionGuard,
                                 ChallengeDetector defaultDetector) {
        this.playwright = Objects.requireNonNull(playwright, "Playwright 实例不能为空");
        this.runtimeConfigProvider = Objects.requireNonNull(runtimeConfigProvider,
                "PlaywrightRuntimeConfigProvider 不能为空");
        this.staticConfig = staticConfig == null ? new PlaywrightStaticConfig() : staticConfig;
        this.actionGuard = actionGuard == null ? new DefaultActionGuard() : actionGuard;
        this.defaultDetector = defaultDetector;
        validate(this.staticConfig);
        LaunchConfig launch = this.staticConfig.resolveLaunch();
        log.info("DefaultBrowserManager 已读取启动期配置，启动模式: {}, 内核: {}, 无头模式: {}, 默认检测器: {}",
                this.staticConfig.getLaunchMode(), launch.getBrowserType(), launch.isHeadless(),
                defaultDetector == null ? "无" : defaultDetector.name());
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
                current = isCdpMode() ? connect(playwright, staticConfig) : launch(playwright, staticConfig);
                browser = current;
                log.info("getBrowser 浏览器就绪，模式: {}, 内核: {}",
                        isCdpMode() ? "CDP 接管" : "自行启动", staticConfig.resolveLaunch().getBrowserType());
            }
            return current;
        }
    }

    /**
     * 是否 CDP 接管模式，由启动期静态配置决定。
     */
    private boolean isCdpMode() {
        return AbstractBrowserManager.isCdpMode(staticConfig);
    }

    /**
     * 取得本次任务使用的上下文。
     *
     * <p>CDP 模式下必须复用被接管浏览器的现有上下文（通常是默认上下文），
     * 否则新建的隔离上下文拿不到用户手工登录的 cookie 与验证票据。</p>
     */
    private BrowserContext resolveContext(PlaywrightRuntimeConfig runtimeConfig) {
        Browser current = getBrowser();
        if (!isCdpMode()) {
            return current.newContext(buildContextOptions(runtimeConfig));
        }
        List<BrowserContext> contexts = current.contexts();
        if (contexts == null || contexts.isEmpty()) {
            throw new PlaywrightStarterException("CDP 连接没有可用上下文，请确认浏览器已打开至少一个标签页");
        }
        if (runtimeConfig != null && AbstractBrowserManager.hasText(runtimeConfig.getStorageStatePath())) {
            log.warn("CDP 模式忽略 storageStatePath，登录态来自被接管的浏览器本身");
        }
        return contexts.get(0);
    }

    @Override
    public BrowserContext newContext() {
        PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
        return resolveContext(runtimeConfig);
    }

    @Override
    public PlaywrightPage newPage() {
        return createPage(runtimeConfigProvider.getConfig());
    }

    @Override
    public <T> T execute(Function<PlaywrightPage, T> action) {
        return execute(PlaywrightTaskOptions.defaults(), action);
    }

    @Override
    public <T> T execute(TaskNotifier notifier, Function<PlaywrightPage, T> action) {
        return execute(PlaywrightTaskOptions.abort(notifier), action);
    }

    @Override
    public <T> T execute(PlaywrightTaskOptions options, Function<PlaywrightPage, T> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        return TaskRetrySupport.run("execute", options, context -> {
            PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
            try (PlaywrightPage page = createPage(runtimeConfig)) {
                context.bindPage(page);
                return action.apply(page);
            }
        });
    }

    @Override
    public void run(Consumer<PlaywrightPage> action) {
        run(PlaywrightTaskOptions.defaults(), action);
    }

    @Override
    public void run(TaskNotifier notifier, Consumer<PlaywrightPage> action) {
        run(PlaywrightTaskOptions.abort(notifier), action);
    }

    @Override
    public void run(PlaywrightTaskOptions options, Consumer<PlaywrightPage> action) {
        Objects.requireNonNull(action, "页面任务不能为空");
        TaskRetrySupport.run("run", options, context -> {
            PlaywrightRuntimeConfig runtimeConfig = runtimeConfigProvider.getConfig();
            try (PlaywrightPage page = createPage(runtimeConfig)) {
                context.bindPage(page);
                action.accept(page);
                return null;
            }
        });
    }

    /**
     * 创建页面；失败时关闭已创建的上下文，异常交给 {@link TaskRetrySupport} 统一处理。
     */
    private PlaywrightPage createPage(PlaywrightRuntimeConfig runtimeConfig) {
        BrowserContext context = null;
        // CDP 模式下上下文属于用户的浏览器，任务结束时只能关页面，不能关上下文
        boolean ownContext = !isCdpMode();
        try {
            context = resolveContext(runtimeConfig);
            return new PlaywrightPage(context, context.newPage(), runtimeConfig,
                    staticConfig.resolveTimeout(), actionGuard, ownContext, defaultDetector);
        } catch (RuntimeException e) {
            if (ownContext && context != null) {
                try {
                    context.close();
                } catch (RuntimeException closeError) {
                    log.debug("createPage 失败后关闭上下文时忽略异常", closeError);
                }
            }
            throw e;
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
                    log.info("close {}", isCdpMode()
                            ? "已断开 CDP 连接，用户浏览器保持运行"
                            : "浏览器已关闭");
                } catch (RuntimeException e) {
                    log.warn("close 关闭浏览器时发生异常", e);
                }
            }
        }
    }
}
