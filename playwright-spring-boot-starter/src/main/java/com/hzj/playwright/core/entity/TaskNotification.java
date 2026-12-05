package com.hzj.playwright.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 任务异常通知消息。
 *
 * <p>只携带定位问题所需的最小信息：任务 ID、失败阶段、脱敏后的页面 URL、
 * 异常类型与消息。原始异常对象一并给出，由通知器实现方决定是否记录堆栈。
 * 页面 URL 已去掉 query 与 fragment，避免 token 等敏感参数进入通知渠道。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskNotification {

    /**
     * 本次任务的唯一 ID，用于把多条通知关联到同一次任务。
     */
    private String taskId;

    /**
     * 失败阶段，例如 newPage / execute / run / open。
     */
    private String stage;

    /**
     * 脱敏后的页面地址，可能为空。
     */
    private String pageUrl;

    /**
     * 异常完整类名。
     */
    private String errorType;

    /**
     * 异常消息，可能为空。
     */
    private String message;

    /**
     * 原始异常，便于实现方记录堆栈；不会自动序列化发送。
     */
    private Throwable error;

    /**
     * 通知产生时间（epoch 毫秒）。
     */
    private long timestamp;

    /**
     * 当前是第几次尝试，从 1 开始。
     */
    @Builder.Default
    private int attempt = 1;

    /**
     * 本次任务允许的总尝试次数（重试次数 + 1）。
     */
    @Builder.Default
    private int maxAttempts = 1;

    /**
     * 是否还会继续重试；false 表示重试预算已耗尽或策略为中断。
     */
    private boolean willRetry;

    /**
     * 下一次重试前的等待时长（毫秒），{@code willRetry=false} 时无意义。
     */
    private long retryDelayMillis;

    /**
     * 分页任务的页码；普通任务为 null。
     *
     * <p>有了它，运营看到通知就知道是「第 3 页崩了」而不是「任务崩了」，
     * 断点续采也能直接对上。</p>
     */
    private Integer pageNo;
}
