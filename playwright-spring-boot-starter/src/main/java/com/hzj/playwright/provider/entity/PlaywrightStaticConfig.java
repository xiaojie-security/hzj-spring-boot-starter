package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

/**
 * Playwright 启动期静态配置。
 *
 * <p>由 Provider 在启动阶段提供一次，浏览器启动后不再变化。这里只描述
 * <b>「这个应用要不要自己启动浏览器」</b>，不描述「接管哪台浏览器」：</p>
 * <ul>
 *     <li>{@link BrowserLaunchMode#LAUNCH}：Starter 自行启动浏览器，读 {@link #launch}；</li>
 *     <li>{@link BrowserLaunchMode#CDP}：不自行启动，每次都从任务选项
 *         （{@code PlaywrightTaskOptions.cdp}）读取 {@link CdpConfig} 接管客户机浏览器。</li>
 * </ul>
 *
 * <p><b>CDP 端点为什么不放这里</b>：一个服务端要服务多个客户机，端点天然是请求级参数。
 * 放在启动期配置里只能固定连一台，也容易和任务参数出现两份来源。所以
 * {@code launchMode} 是唯一开关，端点只从任务来；{@code LAUNCH} 模式下传了 CDP 配置会被拒绝，
 * 而不是悄悄忽略。</p>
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
     * 普通模式参数，仅 launchMode=LAUNCH 时用于启动浏览器。
     *
     * <p>CDP 模式下不参与启动，但 {@code timeout} 仍作为页面默认超时使用。</p>
     */
    @Builder.Default
    private LaunchConfig launch = new LaunchConfig();

    /**
     * 无参构造时显式补齐默认值；Lombok 的 {@code @Builder.Default}
     * 不会作用于无参构造，避免拿到 launch 为 null 的实例。
     */
    public PlaywrightStaticConfig() {
        this.launchMode = BrowserLaunchMode.LAUNCH;
        this.launch = new LaunchConfig();
    }

    /**
     * 是否处于 CDP 接管模式。
     *
     * <p>这是「用不用任务里的 CDP 配置」的唯一判据，也是「任务没给端点就报错」的依据。</p>
     *
     * @return true 表示接管外部浏览器而不是自行启动
     */
    public boolean isCdpMode() {
        return launchMode == BrowserLaunchMode.CDP;
    }

    /**
     * 页面默认超时（毫秒），供 {@code PlaywrightPage} 统一设置。
     *
     * <p>两种模式共用 {@link LaunchConfig#getTimeout()}：CDP 模式下 launch 参数不参与启动，
     * 但页面操作超时仍需要一个值，沿用同一个配置项避免再引入第三个超时字段。</p>
     *
     * @return 毫秒数
     */
    public double resolveTimeout() {
        return resolveLaunch().getTimeout();
    }

    /**
     * 安全读取普通模式参数，为 null 时返回默认实例。
     *
     * @return 普通模式参数
     */
    public LaunchConfig resolveLaunch() {
        return launch == null ? new LaunchConfig() : launch;
    }
}
