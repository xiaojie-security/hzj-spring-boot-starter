package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CDP 接管模式（{@link BrowserLaunchMode#CDP}）专属参数。
 *
 * <p>对应 {@code BrowserType.ConnectOverCDPOptions}：调试地址、连接超时、
 * 附加 HTTP 头。仅在启动模式为 CDP 时生效；此时浏览器由用户启动，
 * 没有自动化启动标记，风控识别风险低于 Playwright 自行启动的浏览器。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CdpConfig {

    /**
     * CDP 调试地址，例如 {@code http://127.0.0.1:9222}。
     *
     * <p>启动示例：
     * {@code chrome.exe --remote-debugging-port=9222 --user-data-dir=C:\tmp\chrome-cdp}，
     * 然后在窗口里人工登录目标站点。CDP 模式下此字段必填。</p>
     */
    private String endpoint;

    /**
     * CDP 连接超时（毫秒），默认 30000。
     */
    @Builder.Default
    private double timeout = 30000;

    /**
     * 连接 CDP 端点时附加的 HTTP 头，用于需要鉴权的远程调试代理。
     */
    @Builder.Default
    private Map<String, String> headers = new LinkedHashMap<>();
}
