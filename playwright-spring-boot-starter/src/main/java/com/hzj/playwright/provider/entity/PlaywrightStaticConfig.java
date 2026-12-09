package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

/**
 * Playwright 启动期静态配置。
 *
 * <p>由 Provider 在启动阶段提供一次，浏览器启动后不再变化。通过
 * {@link #launchMode} 显式选择启动模式，两种模式的参数分别放在
 * {@link #launch} 与 {@link #cdp}，只读取当前模式对应的那一组：</p>
 * <ul>
 *     <li>{@link BrowserLaunchMode#LAUNCH}：Starter 自行启动浏览器，读 {@link LaunchConfig}；</li>
 *     <li>{@link BrowserLaunchMode#CDP}：接管用户已启动的浏览器，读 {@link CdpConfig}。</li>
 * </ul>
 */
@Data
@Builder
@AllArgsConstructor
public class PlaywrightStaticConfig {

    /**
     * 启动模式，默认普通启动。
     */
    @Builder.Default
    private BrowserLaunchMode launchMode = BrowserLaunchMode.LAUNCH;

    /**
     * 普通模式专属参数，仅 launchMode=LAUNCH 时读取。
     */
    @Builder.Default
    private LaunchConfig launch = new LaunchConfig();

    /**
     * CDP 模式专属参数，仅 launchMode=CDP 时读取。
     */
    @Builder.Default
    private CdpConfig cdp = new CdpConfig();

    /**
     * 人机校验检测器开关，启动阶段读取一次，决定内置检测器是否注入检测链。
     */
    @Builder.Default
    private DetectorConfig detector = new DetectorConfig();

    /**
     * 无参构造时显式补齐默认值；Lombok 的 {@code @Builder.Default}
     * 不会作用于无参构造，避免拿到 launch / cdp / detector 为 null 的实例。
     */
    public PlaywrightStaticConfig() {
        this.launchMode = BrowserLaunchMode.LAUNCH;
        this.launch = new LaunchConfig();
        this.cdp = new CdpConfig();
        this.detector = new DetectorConfig();
    }

    /**
     * 是否处于 CDP 接管模式。
     */
    public boolean isCdpMode() {
        return launchMode == BrowserLaunchMode.CDP;
    }

    /**
     * 取当前模式生效的超时（毫秒），供页面默认超时与连接/启动共用。
     */
    public double resolveTimeout() {
        return isCdpMode() ? resolveCdp().getTimeout() : resolveLaunch().getTimeout();
    }

    /**
     * 安全读取普通模式参数，为 null 时返回默认实例。
     */
    public LaunchConfig resolveLaunch() {
        return launch == null ? new LaunchConfig() : launch;
    }

    /**
     * 安全读取 CDP 模式参数，为 null 时返回默认实例。
     */
    public CdpConfig resolveCdp() {
        return cdp == null ? new CdpConfig() : cdp;
    }

    /**
     * 安全读取检测器开关，为 null 时返回全开默认实例。
     */
    public DetectorConfig resolveDetector() {
        return detector == null ? new DetectorConfig() : detector;
    }
}
