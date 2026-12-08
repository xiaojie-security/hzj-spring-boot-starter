package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Playwright 启动期静态配置。
 *
 * <p>对应 {@code BrowserType.LaunchOptions}，由 Provider 在启动阶段提供一次，
 * 浏览器启动后不再变化。包含内核选择、可执行文件路径、启动参数、代理等。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaywrightStaticConfig {

    /**
     * 浏览器内核，默认 Chromium。
     */
    @Builder.Default
    private BrowserType browserType = BrowserType.CHROMIUM;

    /**
     * 是否无头模式，默认 true。
     */
    @Builder.Default
    private boolean headless = true;

    /**
     * 浏览器通道，例如 chrome、msedge；留空使用 Playwright 自带内核。
     */
    private String channel;

    /**
     * 自定义浏览器可执行文件路径；留空使用 Playwright 自带内核。
     */
    private String executablePath;

    /**
     * 已下载的浏览器内核目录（对应 PLAYWRIGHT_BROWSERS_PATH）。
     *
     * <p>指向预先下载好的内核根目录（其下应有 chromium-xxxx / chrome-win64 等子目录），
     * 驱动会从该目录读取，不再联网下载。适用于内网环境或统一分发内核的场景。</p>
     */
    private String browsersPath;

    /**
     * 是否允许驱动自动下载浏览器内核，默认 false。
     *
     * <p>默认跳过下载：使用 channel（系统 Chrome / Edge）或 executablePath 时无需自带内核；
     * 使用 browsersPath 时内核已存在。只有确实需要驱动联网下载内核时才设为 true。</p>
     */
    @Builder.Default
    private boolean downloadBrowser = false;

    /**
     * CDP 调试地址，例如 {@code http://127.0.0.1:9222}。
     *
     * <p>非空时不再启动新浏览器，而是接管用户手动打开并已登录的 Chrome 会话。
     * 此时 channel / executablePath / headless / args 都不再生效：浏览器由用户启动，
     * 没有自动化启动标记，风控识别风险显著低于 Playwright 自行启动的浏览器。</p>
     *
     * <p>启动方式示例：
     * {@code chrome.exe --remote-debugging-port=9222 --user-data-dir=C:\tmp\chrome-cdp}，
     * 然后在窗口里人工登录目标站点。</p>
     */
    private String cdpEndpoint;

    /**
     * 每步操作减速毫秒数，默认 0。
     */
    @Builder.Default
    private double slowMo = 0;

    /**
     * 启动超时（毫秒），默认 30000。
     */
    @Builder.Default
    private double timeout = 30000;

    /**
     * 启动参数，例如 --no-sandbox。
     */
    @Builder.Default
    private List<String> args = new ArrayList<>();

    /**
     * 浏览器级代理。
     */
    private ProxyConfig proxy;
}
