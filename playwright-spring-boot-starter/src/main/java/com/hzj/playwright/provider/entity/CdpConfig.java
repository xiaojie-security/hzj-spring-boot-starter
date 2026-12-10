package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CDP 接管参数：调试地址、连接超时、附加 HTTP 头。
 *
 * <p>对应 {@code BrowserType.ConnectOverCDPOptions}。这是「接管哪台浏览器」这件事的
 * <b>唯一</b>定义，避免各处各写一套同名字段。</p>
 *
 * <p>谁来决定用不用它：{@link PlaywrightStaticConfig#getLaunchMode()}。只有
 * {@link BrowserLaunchMode#CDP} 时才会从静态配置 {@link PlaywrightStaticConfig#getCdp()}
 * 读取本对象；{@link BrowserLaunchMode#LAUNCH} 时即使给了也会在启动期被拒绝，而不是悄悄忽略。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CdpConfig {

    /**
     * 默认 CDP 连接超时：30 秒。跨公网隧道握手明显慢于本机，不要给太短。
     */
    public static final double DEFAULT_TIMEOUT_MILLIS = 30000;

    /**
     * CDP 调试地址，例如 {@code http://127.0.0.1:9222} 或隧道地址
     * {@code http://tunnel.example.com:19223}。
     *
     * <p>启动示例：
     * {@code chrome.exe --remote-debugging-port=9222 --user-data-dir=C:\tmp\chrome-cdp}，
     * 然后在窗口里人工登录目标站点。</p>
     */
    private String endpoint;

    /**
     * CDP 连接超时（毫秒），默认 30000；非正数按默认值处理。
     */
    @Builder.Default
    private double timeout = DEFAULT_TIMEOUT_MILLIS;

    /**
     * 连接 CDP 端点时附加的 HTTP 头，用于需要鉴权的远程调试代理。
     */
    @Builder.Default
    private Map<String, String> headers = new LinkedHashMap<>();

    /**
     * 只指定端点，超时取默认值。
     *
     * @param endpoint 调试地址
     * @return CDP 配置
     */
    public static CdpConfig of(String endpoint) {
        return CdpConfig.builder().endpoint(endpoint).build();
    }

    /**
     * 是否给出了可用端点。
     *
     * @return true 表示 endpoint 非空白
     */
    public boolean hasEndpoint() {
        return endpoint != null && !endpoint.trim().isEmpty();
    }

    /**
     * 归一化后的连接超时，非正数按 {@link #DEFAULT_TIMEOUT_MILLIS} 处理。
     *
     * @return 毫秒数
     */
    public double getTimeout() {
        return timeout > 0 ? timeout : DEFAULT_TIMEOUT_MILLIS;
    }

    /**
     * 附加请求头，为 null 时返回空集合。
     *
     * @return 请求头，不为 null
     */
    public Map<String, String> getHeaders() {
        return headers == null ? new LinkedHashMap<>() : headers;
    }

    /**
     * 端点归一化：去空白、去尾部斜杠、统一小写。
     *
     * <p>同一台客户机的隧道地址可能被写成大小写不同或带尾斜杠的形式，
     * 归一化后才能真正当成同一个连接复用。</p>
     *
     * @return 归一化端点，无端点时返回空串
     */
    public String normalizedEndpoint() {
        if (!hasEndpoint()) {
            return "";
        }
        String value = endpoint.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.toLowerCase(java.util.Locale.ROOT);
    }
}
