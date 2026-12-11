package com.hzj.playwright.core.entity;

import com.hzj.playwright.core.enums.HealthStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 浏览器健康探测结果。
 *
 * <p>对应 CDP 标准端点 {@code GET /json/version} 的返回内容，外加探测状态与耗时。
 * 成功时 {@code healthy=true} 且带浏览器信息；失败时 {@code healthy=false}、
 * {@code status} 指明失败类别、{@code error} 给出可操作的排查建议。</p>
 *
 * <p>刻意不使用 {@code Optional} 包装字段：这是 JSON 序列化后直接返回前端的值对象，
 * 用 null 表达「本次没拿到」比 Optional 更直观，也与项目其他 VO 保持一致。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowserHealthInfo {

    /**
     * 探测是否成功：成功读到浏览器版本信息才为 true。
     */
    private boolean healthy;

    /**
     * 结果分类，失败时用于区分处理建议。
     */
    private HealthStatus status;

    /**
     * 当前启动模式（LAUNCH / CDP）。
     */
    private String mode;

    /**
     * 本次探测的 CDP 端点，便于确认探测的是哪台浏览器。
     */
    private String endpoint;

    /**
     * 浏览器标识，例如 {@code Chrome/124.0.6367.60} 或 {@code Edg/124.0.2478.51}。
     */
    private String browser;

    /**
     * CDP 协议版本，例如 {@code 1.3}。
     */
    private String protocolVersion;

    /**
     * 被接管浏览器的 User-Agent。
     */
    private String userAgent;

    /**
     * CDP WebSocket 调试地址。
     *
     * <p>仅在探测成功时返回。拿到它即可直连浏览器，等同于调试权限，
     * 暴露给外部系统前请自行评估。</p>
     */
    private String webSocketDebuggerUrl;

    /**
     * 本次探测耗时（毫秒）。
     */
    private long latencyMs;

    /**
     * 失败原因与排查建议，成功时为 null。
     */
    private String error;
}
