package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动模式（{@link BrowserLaunchMode#LAUNCH}）专属参数。
 *
 * <p>对应 {@code BrowserType.LaunchOptions}：内核选择、通道、可执行文件路径、
 * 启动参数、代理等。仅在启动模式为 LAUNCH 时生效，CDP 模式下这些参数全部忽略。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaunchConfig {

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
     */
    private String browsersPath;

    /**
     * 是否允许驱动自动下载浏览器内核，默认 false。
     */
    @Builder.Default
    private boolean downloadBrowser = false;

    /**
     * 每步操作减速毫秒数，默认 0。
     */
    @Builder.Default
    private double slowMo = 0;

    /**
     * 浏览器启动超时（毫秒），默认 30000。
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
