package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Playwright 运行时任务配置。
 *
 * <p>对应 {@code Browser.NewContextOptions} 与页面级参数，由 Provider 在每次
 * 任务创建 Context 时读取，因此不同任务可以使用不同的视口、语言、登录态、
 * 等待策略与安全模式。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaywrightRuntimeConfig {

    /**
     * 视口配置；{@code enabled=false} 时不设置视口。
     */
    @Builder.Default
    private Viewport viewport = new Viewport();

    /**
     * 自定义 User-Agent。
     */
    private String userAgent;

    /**
     * 语言环境，例如 zh-CN。
     */
    private String locale;

    /**
     * 时区，例如 Asia/Shanghai。
     */
    private String timezoneId;

    /**
     * 设备像素比，默认 1。
     */
    @Builder.Default
    private double deviceScaleFactor = 1;

    /**
     * 是否忽略 HTTPS 证书错误，默认 false。
     */
    private boolean ignoreHTTPSErrors;

    /**
     * 是否允许执行页面 JavaScript，默认 true。
     */
    @Builder.Default
    private boolean javaScriptEnabled = true;

    /**
     * 是否允许下载，默认 true。
     */
    @Builder.Default
    private boolean acceptDownloads = true;

    /**
     * 登录态 storageState 文件路径；按密钥对待，不要提交到版本库。
     */
    private String storageStatePath;

    /**
     * 任务级代理，覆盖浏览器级代理。
     */
    private ProxyConfig proxy;

    /**
     * 默认等待策略，默认 LOAD。
     */
    @Builder.Default
    private WaitUntil waitUntil = WaitUntil.LOAD;

    /**
     * 导航超时（毫秒）；为 0 时使用静态配置的 timeout。
     */
    @Builder.Default
    private double navigationTimeout = 0;

    /**
     * 结构化快照最多保留的元素数，默认 300。
     */
    @Builder.Default
    private int maxSnapshotElements = 300;

    /**
     * 安全模式：开启后点击支付 / 提交 / 删除类元素直接拦截，默认 false。
     */
    private boolean safeMode;

    /**
     * 任务异常通知器名称，对应 {@code TaskNotifier.name()} 返回的 Bean 名称。
     *
     * <p>为空表示不通知；{@code *} 表示广播给所有已注册通知器。
     * 每次任务从 Provider 读取，因此可以按任务选择不同通知渠道。</p>
     */
    private String taskNotifier;

    /**
     * 视口配置。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Viewport {

        /**
         * 是否设置视口，默认 true。
         */
        @Builder.Default
        private boolean enabled = true;

        /**
         * 视口宽度，默认 1280。
         */
        @Builder.Default
        private int width = 1280;

        /**
         * 视口高度，默认 720。
         */
        @Builder.Default
        private int height = 720;
    }
}
