package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

/**
 * Playwright 启动期静态配置。
 *
 * <p>由 Provider 在启动阶段提供一次，浏览器启动后不再变化。这里同时回答两个问题：
 * <b>「这个应用要不要自己启动浏览器」</b>和<b>「接管的是哪一台浏览器」</b>：</p>
 * <ul>
 *     <li>{@link BrowserLaunchMode#LAUNCH}：Starter 自行启动浏览器，读 {@link #launch}；</li>
 *     <li>{@link BrowserLaunchMode#CDP}：不自行启动，读 {@link #cdp} 接管已登录的浏览器。</li>
 * </ul>
 *
 * <p><b>CDP 端点为什么放在启动期</b>：单机部署下一个进程只对接一台浏览器，端点由配置文件
 * 或环境变量给出一次即可，再让每个请求传一遍就多出第二个来源。多客户机场景
 * （每个客户一条隧道）需要的也不是「任务参数透传」，而是上层的会话表：
 * 按 {@code sessionId} 解析出该会话的回环端口，再构造 {@link CdpConfig} 交给本配置决定的模式。
 * 端点始终只有一个出处，任务选项里不再有同名字段。</p>
 *
 * <p>两种模式错配一律<b>启动即失败</b>：{@code CDP} 缺端点、{@code LAUNCH} 多给端点都会抛异常，
 * 不会退化成「以为在接管客户机、其实在本机自启了一个无头浏览器」。</p>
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
     * 接管参数，仅 launchMode=CDP 时使用；此时 {@link CdpConfig#getEndpoint()} 必填。
     *
     * <p>LAUNCH 模式给了端点会被拒绝，而不是悄悄忽略。</p>
     */
    private CdpConfig cdp;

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
     * <p>这是「用不用 {@link #cdp}」的唯一判据，也是启动期「没给端点就报错」的依据。</p>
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
     * 但页面操作超时仍需要一个值，沿用同一个配置项避免再引入第三个超时字段。
     * {@link CdpConfig#getTimeout()} 是<b>建连</b>超时，语义不同，不要混用。</p>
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

    /**
     * 安全读取接管参数，为 null 时返回空端点实例。
     *
     * <p>返回空实例而不是 null，调用方用 {@link CdpConfig#hasEndpoint()} 判断即可，不必到处判空。</p>
     *
     * @return 接管参数，不为 null
     */
    public CdpConfig resolveCdp() {
        return cdp == null ? new CdpConfig() : cdp;
    }
}
