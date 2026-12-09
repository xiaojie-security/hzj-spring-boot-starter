package com.hzj.playwright.core.client.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.RemovalCause;
import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.task.TaskRetrySupport;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.playwright.provider.entity.LaunchConfig;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Playwright;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 默认浏览器管理器。
 *
 * <p>静态配置在构造时读取一次；运行时配置在每次创建页面时读取，因此不同任务可以
 * 使用不同视口、语言与登录态。Playwright 实例由外部注入并统一管理关闭。</p>
 *
 * <p><b>连接按端点复用</b>：{@link PlaywrightTaskOptions#getCdp()} 给出了端点时，
 * 该端点对应一条独立的 {@link Browser} 连接并缓存复用，任务结束只关页面、不断连接。
 * 这样同一进程可以按请求接管不同客户机，第二个请求不必再付一次 CDP 握手成本。</p>
 *
 * <p><b>模式唯一开关是 launchMode</b>：{@code CDP} 模式必须由任务传入端点，
 * {@code LAUNCH} 模式不接受端点，两者错配都在任务入口直接抛异常，
 * 不会退化成「以为在接管客户机、其实在本机自启了一个无头浏览器」。</p>
 *
 * <p><b>空闲回收</b>：端点超过 30 分钟未被使用会被回收。回收在独立单线程上执行，
 * 调用方只做异步移交；只断开 WebSocket，不会关闭被接管的浏览器
 * （实测进程与标签页均保留），客户下次调用重新握手一次即可。</p>
 */
public class DefaultBrowserManager extends AbstractBrowserManager {

    /**
     * 自行启动模式使用的连接键，与任何 CDP 端点都不冲突。
     */
    private static final String LAUNCH_KEY = "";

    /**
     * 端点空闲回收阈值：30 分钟。
     */
    private static final long IDLE_TIMEOUT_MILLIS = 30 * 60 * 1000L;

    /**
     * 关闭时等待回收线程收尾的上限：5 秒。超时就放弃等待，不拖住应用退出。
     */
    private static final long CLOSE_WAIT_SECONDS = 5L;

    private final Playwright playwright;
    private final PlaywrightStaticConfig staticConfig;
    private final PlaywrightRuntimeConfigProvider runtimeConfigProvider;
    private final ActionGuard actionGuard;

    /**
     * 淘汰与监听器专用线程，单线程 + 守护线程。
     */
    private final ExecutorService evictionExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "playwright-browser-eviction");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 端点（归一化后）到浏览器连接的缓存；自行启动模式共用 {@link #LAUNCH_KEY}。
     */
    private final Cache<String, Browser> browsers = Caffeine.<String, Browser>newBuilder()
            .expireAfterAccess(IDLE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            .executor(evictionExecutor)
            .removalListener((String key, Browser browser, RemovalCause cause) ->
                    disconnect(key, browser))
            .build();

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
        validate(this.staticConfig);
        LaunchConfig launch = this.staticConfig.resolveLaunch();
        log.info("DefaultBrowserManager 已读取启动期配置，启动模式: {}, 内核: {}, 无头模式: {}",
                this.staticConfig.getLaunchMode(), launch.getBrowserType(), launch.isHeadless());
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
        return getBrowser(null);
    }

    /**
     * 取得本次任务要用的浏览器连接。
     *
     * <p>是否接管由 {@code launchMode} 决定，端点来自任务选项：CDP 模式按端点独立连接并复用，
     * LAUNCH 模式自行启动。已断开的连接会被丢弃并重新建立，因此客户机重启或换网络后
     * 无需人工干预。</p>
     *
     * @param options 任务选项，可为空（CDP 模式下为空会直接报错）
     * @return 可用连接
     */
    public Browser getBrowser(PlaywrightTaskOptions options) {
        ensureOpen();
        // 先校验再取缓存：模式与参数不匹配时要立刻失败，不能等到建连阶段才暴露
        CdpConfig cdp = resolveCdp(options);
        String key = cdp == null ? LAUNCH_KEY : cdp.normalizedEndpoint();

        Browser cached = browsers.getIfPresent(key);
        if (isUsable(cached)) {
            return cached;
        }
        if (cached != null) {
            // 客户机重启或换网络后连接已失效，淘汰这条再重建
            browsers.invalidate(key);
            log.warn("getBrowser 端点连接已断开，重新建立: {}", describe(key));
        }
        return browsers.get(key, ignored -> {
            log.info("getBrowser 建立连接，端点: {}, 模式: {}",
                    describe(key), isCdpMode() ? "CDP 接管" : "自行启动");
            return cdp == null ? launch(playwright, staticConfig) : connect(playwright, cdp);
        });
    }

    /**
     * 按启动模式解析出本次任务要接管的 CDP 配置，并校验参数与模式是否自洽。
     *
     * <p>两种错配都在这里快速失败，而不是静默降级：</p>
     * <ul>
     *     <li>{@code launchMode=CDP} 但任务没给端点 —— 若放过就会变成「本机悄悄开一个无头浏览器」，
     *         采到的数据与客户机完全无关；</li>
     *     <li>{@code launchMode=LAUNCH} 但任务给了端点 —— 若静默忽略，调用方会以为接管成功了。</li>
     * </ul>
     *
     * @param options 任务选项，可为空
     * @return CDP 配置；LAUNCH 模式返回 null
     */
    private CdpConfig resolveCdp(PlaywrightTaskOptions options) {
        CdpConfig cdp = options == null ? null : options.getCdp();
        boolean provided = cdp != null && cdp.hasEndpoint();
        if (isCdpMode()) {
            if (!provided) {
                throw new PlaywrightStarterException("启动模式为 CDP，本次任务必须提供 CDP 端点："
                        + "请在 PlaywrightTaskOptions.cdp 里填 endpoint（例如隧道地址 http://host:19223）");
            }
            return cdp;
        }
        if (provided) {
            throw new PlaywrightStarterException("启动模式为 LAUNCH，不接受任务级 CDP 端点: "
                    + cdp.getEndpoint() + "；如需接管浏览器请把 launchMode 设为 CDP");
        }
        return null;
    }

    /**
     * 当前应用是否处于 CDP 接管模式，唯一判据是启动期的 {@code launchMode}。
     */
    private boolean isCdpMode() {
        return staticConfig.isCdpMode();
    }

    /**
     * 取得本次任务使用的上下文。
     *
     * <p>CDP 模式下必须复用被接管浏览器的现有上下文（通常是默认上下文），
     * 否则新建的隔离上下文拿不到用户手工登录的 cookie 与验证票据。</p>
     */
    private BrowserContext resolveContext(PlaywrightTaskOptions options, PlaywrightRuntimeConfig runtimeConfig) {
        Browser current = getBrowser(options);
        if (!isCdpMode()) {
            return current.newContext(buildContextOptions(runtimeConfig));
        }
        List<BrowserContext> contexts = current.contexts();
        if (contexts.isEmpty()) {
            throw new PlaywrightStarterException("CDP 连接没有可用上下文，请确认浏览器已打开至少一个标签页");
        }
        if (runtimeConfig != null && hasText(runtimeConfig.getStorageStatePath())) {
            log.warn("CDP 模式忽略 storageStatePath，登录态来自被接管的浏览器本身");
        }
        return contexts.get(0);
    }

    @Override
    public BrowserContext newContext() {
        return resolveContext(null, runtimeConfigProvider.getConfig());
    }

    /**
     * 新建上下文，按本次任务的端点选址。
     *
     * @param options 任务选项，可为空
     * @return 上下文
     */
    public BrowserContext newContext(PlaywrightTaskOptions options) {
        return resolveContext(options, runtimeConfigProvider.getConfig());
    }

    @Override
    public PlaywrightPage newPage() {
        return createPage(null, runtimeConfigProvider.getConfig());
    }

    /**
     * 新建页面，按本次任务的端点选址；调用方负责关闭。
     *
     * @param options 任务选项，可为空
     * @return 页面封装
     */
    public PlaywrightPage newPage(PlaywrightTaskOptions options) {
        return createPage(options, runtimeConfigProvider.getConfig());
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
            try (PlaywrightPage page = createPage(options, runtimeConfig)) {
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
            try (PlaywrightPage page = createPage(options, runtimeConfig)) {
                context.bindPage(page);
                action.accept(page);
                return null;
            }
        });
    }

    /**
     * 创建页面；失败时关闭已创建的上下文，异常交给 {@link TaskRetrySupport} 统一处理。
     */
    private PlaywrightPage createPage(PlaywrightTaskOptions options, PlaywrightRuntimeConfig runtimeConfig) {
        BrowserContext context = null;
        // CDP 模式下上下文属于用户的浏览器，任务结束时只能关页面，不能关上下文
        boolean ownContext = !isCdpMode();
        try {
            context = resolveContext(options, runtimeConfig);
            return new PlaywrightPage(context, context.newPage(), runtimeConfig,
                    staticConfig.resolveTimeout(), actionGuard, ownContext);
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
        return browsers.asMap().values().stream().anyMatch(DefaultBrowserManager::isUsable);
    }

    /**
     * 当前缓存的连接数量（自行启动模式约占一个名额）。
     *
     * @return 连接数
     */
    public int sessionCount() {
        return (int) browsers.estimatedSize();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        browsers.invalidateAll();
        browsers.cleanUp();
        shutdownEvictionExecutor();
    }

    /**
     * 收掉回收线程。
     */
    private void shutdownEvictionExecutor() {
        evictionExecutor.shutdown();
        try {
            if (!evictionExecutor.awaitTermination(CLOSE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("回收线程未在 {} 秒内结束，强制中断", CLOSE_WAIT_SECONDS);
                evictionExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            evictionExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 断开一条连接。CDP 接管下只断 WebSocket，被接管的浏览器与其标签页保持不变。
     *
     * <p>淘汰、显式失效、整体关闭都会走到这里；已经断开的连接直接跳过，
     * 因此同一对象不会被重复关闭。</p>
     */
    private void disconnect(String key, Browser browser) {
        if (!isUsable(browser)) {
            return;
        }
        try {
            browser.close();
            log.info("disconnect 已断开连接: {}, {}", describe(key),
                    isCdpMode() ? "用户浏览器保持运行" : "浏览器已关闭");
        } catch (RuntimeException e) {
            log.warn("disconnect 关闭连接时发生异常: {}", describe(key), e);
        }
    }

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("BrowserManager 已关闭，无法再次启动浏览器");
        }
    }

    private static boolean isUsable(Browser browser) {
        return browser != null && browser.isConnected();
    }

    private static String describe(String key) {
        return LAUNCH_KEY.equals(key) ? "自行启动" : key;
    }
}
