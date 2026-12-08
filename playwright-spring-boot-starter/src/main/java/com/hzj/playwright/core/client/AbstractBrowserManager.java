package com.hzj.playwright.core.client;

import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.hzj.playwright.provider.entity.ProxyConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Proxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * 浏览器管理器基类。
 *
 * <p>启动期配置由 {@link PlaywrightStaticConfig} 提供，在 {@link #launch} 时使用；
 * 运行时配置由 {@link PlaywrightRuntimeConfig} 提供，在每次
 * {@link #buildContextOptions(PlaywrightRuntimeConfig)} 时使用。
 * {@link #assembly(PlaywrightStaticConfig)} 负责创建底层 {@code Playwright} 对象，浏览器本身惰性启动。</p>
 */
public abstract class AbstractBrowserManager implements BrowserManager {

    /**
     * 底层 Playwright Bean 名称。
     */
    public static final String PLAYWRIGHT_BEAN_NAME = "playwright";

    /**
     * 浏览器管理器 Bean 名称。
     */
    public static final String BROWSER_MANAGER_BEAN_NAME = "playwrightBrowserManager";

    protected static final Logger log = LoggerFactory.getLogger(AbstractBrowserManager.class);

    protected AbstractBrowserManager() {
    }

    /**
     * 创建 Playwright 底层对象。
     *
     * <p>所有内核相关配置统一来自 {@link PlaywrightStaticConfig}，不散落在系统属性或环境变量中：</p>
     * <ul>
     *     <li>{@code downloadBrowser=false}（默认）→ 注入 PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1，不下载；</li>
     *     <li>{@code browsersPath} 非空 → 注入 PLAYWRIGHT_BROWSERS_PATH，驱动从该目录读取已下载内核；</li>
     *     <li>{@code downloadBrowser=true} → 不注入跳过开关，由驱动自行下载内核。</li>
     * </ul>
     *
     * <p>使用 channel（系统 Chrome / Edge）或 executablePath 时无需内核，
     * 保持默认 downloadBrowser=false 即可，这与真实浏览器冒烟测试一致。</p>
     *
     * @param config 启动期静态配置，可为空（此时按默认配置跳过下载）
     * @return Playwright 实例
     */
    public static Playwright assembly(PlaywrightStaticConfig config) {
        log.info("assembly 创建 Playwright 实例");
        PlaywrightStaticConfig source = config == null ? new PlaywrightStaticConfig() : config;
        java.util.Map<String, String> env = new java.util.HashMap<>();

        if (source.isDownloadBrowser()) {
            log.info("assembly 按配置允许驱动下载浏览器内核（downloadBrowser=true）");
        } else {
            env.put("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1");
            log.info("assembly 按配置跳过内核下载（downloadBrowser=false）");
        }

        if (hasText(source.getBrowsersPath())) {
            env.put("PLAYWRIGHT_BROWSERS_PATH", source.getBrowsersPath());
            log.info("assembly 按配置从指定目录读取内核: {}", source.getBrowsersPath());
        }

        return Playwright.create(new Playwright.CreateOptions().setEnv(env));
    }

    /**
     * 根据启动期配置构建浏览器启动参数。
     *
     * @param config 启动期静态配置
     * @return 启动参数
     */
    protected static BrowserType.LaunchOptions buildLaunchOptions(PlaywrightStaticConfig config) {
        PlaywrightStaticConfig source = config == null ? new PlaywrightStaticConfig() : config;
        // CDP 模式根本不启动浏览器，启动参数不会用到，没必要因为历史配置互相冲突而失败
        if (!isCdpMode(source) && hasText(source.getChannel()) && hasText(source.getExecutablePath())) {
            throw new PlaywrightStarterException("Playwright 静态配置冲突: channel 与 executablePath 互斥，"
                    + "只能设置其中一个。使用系统 Chrome 时保留 channel；使用自定义内核时清空 channel 并设置 executablePath");
        }
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions()
                .setHeadless(source.isHeadless())
                .setSlowMo(source.getSlowMo())
                .setTimeout(source.getTimeout());
        if (source.getArgs() != null && !source.getArgs().isEmpty()) {
            options.setArgs(source.getArgs());
        }
        if (hasText(source.getChannel())) {
            options.setChannel(source.getChannel());
        }
        if (hasText(source.getExecutablePath())) {
            options.setExecutablePath(Paths.get(source.getExecutablePath()));
        }
        if (source.getProxy() != null && hasText(source.getProxy().getServer())) {
            options.setProxy(toPlaywrightProxy(source.getProxy()));
        }
        return options;
    }

    /**
     * 按启动期配置选择内核并启动浏览器。
     *
     * @param playwright Playwright 实例
     * @param config     启动期静态配置
     * @return 已启动的浏览器
     */
    protected static Browser launch(Playwright playwright, PlaywrightStaticConfig config) {
        Objects.requireNonNull(playwright, "Playwright 实例不能为空");
        PlaywrightStaticConfig source = config == null ? new PlaywrightStaticConfig() : config;
        BrowserType.LaunchOptions options = buildLaunchOptions(source);
        return switch (source.getBrowserType() == null
                ? com.hzj.playwright.provider.entity.BrowserType.CHROMIUM
                : source.getBrowserType()) {
            case FIREFOX -> playwright.firefox().launch(options);
            case WEBKIT -> playwright.webkit().launch(options);
            default -> playwright.chromium().launch(options);
        };
    }

    /**
     * 是否处于 CDP 接管模式。
     *
     * @param config 启动期静态配置
     * @return true 表示接管外部浏览器而不是自行启动
     */
    public static boolean isCdpMode(PlaywrightStaticConfig config) {
        return config != null && hasText(config.getCdpEndpoint());
    }

    /**
     * 通过 CDP 接管用户已经打开的浏览器。
     *
     * <p>与 {@link #launch} 二选一：接管模式下浏览器进程由用户控制，启动参数全部忽略，
     * 登录态也来自该浏览器本身而不是 storageStatePath。</p>
     *
     * @param playwright Playwright 实例
     * @param config     启动期静态配置，必须带 cdpEndpoint
     * @return 已连接的 Browser
     */
    protected static Browser connect(Playwright playwright, PlaywrightStaticConfig config) {
        Objects.requireNonNull(playwright, "Playwright 实例不能为空");
        PlaywrightStaticConfig source = config == null ? new PlaywrightStaticConfig() : config;
        if (!isCdpMode(source)) {
            throw new PlaywrightStarterException("CDP 接管的 cdpEndpoint 不能为空");
        }
        String endpoint = source.getCdpEndpoint().trim();
        log.info("connect 通过 CDP 接管浏览器: {}", endpoint);
        return playwright.chromium().connectOverCDP(endpoint,
                new BrowserType.ConnectOverCDPOptions().setTimeout(source.getTimeout()));
    }

    /**
     * 根据本次任务的运行时配置构建 BrowserContext 参数。
     *
     * @param config 本次任务的运行时配置
     * @return 上下文参数
     */
    protected Browser.NewContextOptions buildContextOptions(PlaywrightRuntimeConfig config) {
        PlaywrightRuntimeConfig source = config == null ? new PlaywrightRuntimeConfig() : config;
        Browser.NewContextOptions options = new Browser.NewContextOptions()
                .setAcceptDownloads(source.isAcceptDownloads())
                .setIgnoreHTTPSErrors(source.isIgnoreHTTPSErrors())
                .setJavaScriptEnabled(source.isJavaScriptEnabled())
                .setDeviceScaleFactor(source.getDeviceScaleFactor());
        PlaywrightRuntimeConfig.Viewport viewport = source.getViewport();
        if (viewport != null && viewport.isEnabled()) {
            options.setViewportSize(viewport.getWidth(), viewport.getHeight());
        }
        if (hasText(source.getUserAgent())) {
            options.setUserAgent(source.getUserAgent());
        }
        if (hasText(source.getLocale())) {
            options.setLocale(source.getLocale());
        }
        if (hasText(source.getTimezoneId())) {
            options.setTimezoneId(source.getTimezoneId());
        }
        if (source.getProxy() != null && hasText(source.getProxy().getServer())) {
            options.setProxy(toPlaywrightProxy(source.getProxy()));
        }
        String statePath = source.getStorageStatePath();
        if (hasText(statePath)) {
            Path path = Paths.get(statePath);
            if (Files.exists(path)) {
                options.setStorageStatePath(path);
                log.info("buildContextOptions 已加载登录态文件: {}", statePath);
            } else {
                log.warn("buildContextOptions 登录态文件不存在，本次不加载: {}", statePath);
            }
        }
        return options;
    }

    /**
     * 把配置实体转换为 Playwright 代理对象。
     *
     * @param config 代理配置
     * @return Playwright 代理对象
     */
    protected static Proxy toPlaywrightProxy(ProxyConfig config) {
        return new Proxy(config.getServer())
                .setUsername(config.getUsername())
                .setPassword(config.getPassword())
                .setBypass(config.getBypass());
    }

    /**
     * 判断字符串是否有内容。
     *
     * @param value 字符串
     * @return true 表示非空且非空白
     */
    protected static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
