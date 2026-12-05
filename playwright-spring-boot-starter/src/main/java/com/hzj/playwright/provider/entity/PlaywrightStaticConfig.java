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
