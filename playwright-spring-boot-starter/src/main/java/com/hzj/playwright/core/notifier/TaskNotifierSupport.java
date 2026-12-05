package com.hzj.playwright.core.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * 通知器调用的公共逻辑：组装消息、脱敏 URL、吞掉通知实现自身的异常。
 */
public final class TaskNotifierSupport {

    private static final Logger log = LoggerFactory.getLogger(TaskNotifierSupport.class);

    private TaskNotifierSupport() {
    }

    /**
     * best-effort 通知：通知器为空或通知失败都不影响原任务。
     *
     * @param notifier 任务级通知器，可为空
     * @param stage    失败阶段
     * @param error    原始异常
     * @param rawUrl   页面地址，可为空
     */
    public static void notifyQuietly(TaskNotifier notifier, String stage, Throwable error, String rawUrl) {
        notifyQuietly(notifier, null, stage, error, rawUrl, 1, 1, false, 0);
    }

    /**
     * best-effort 通知，携带任务 ID、本次尝试与重试预算信息。
     *
     * <p>同一次任务的所有重试尝试共用同一个 {@code taskId}，便于通知渠道把
     * 「第 1 次失败 → 第 2 次失败 → 最终失败」串成一条轨迹。</p>
     *
     * @param notifier         任务级通知器，可为空
     * @param taskId           任务 ID，为空时临时生成
     * @param stage            失败阶段
     * @param error            原始异常
     * @param rawUrl           页面地址，可为空
     * @param attempt          当前第几次尝试，从 1 开始
     * @param maxAttempts      总尝试次数上限
     * @param willRetry        是否还会继续重试
     * @param retryDelayMillis 下次重试前的等待时长
     */
    public static void notifyQuietly(TaskNotifier notifier, String taskId, String stage, Throwable error, String rawUrl,
                                     int attempt, int maxAttempts, boolean willRetry, long retryDelayMillis) {
        notifyQuietly(notifier, taskId, stage, error, rawUrl, null, attempt, maxAttempts,
                willRetry, retryDelayMillis);
    }

    /**
     * best-effort 通知，额外携带分页页码。
     *
     * @param notifier         任务级通知器，可为空
     * @param taskId           任务 ID，为空时临时生成
     * @param stage            失败阶段
     * @param error            原始异常
     * @param rawUrl           页面地址，可为空
     * @param pageNo           分页任务的页码，普通任务传 null
     * @param attempt          当前第几次尝试，从 1 开始
     * @param maxAttempts      总尝试次数上限
     * @param willRetry        是否还会继续重试
     * @param retryDelayMillis 下次重试前的等待时长
     */
    public static void notifyQuietly(TaskNotifier notifier, String taskId, String stage, Throwable error, String rawUrl,
                                     Integer pageNo, int attempt, int maxAttempts,
                                     boolean willRetry, long retryDelayMillis) {
        if (notifier == null || error == null) {
            return;
        }
        TaskNotification notification = TaskNotification.builder()
                .taskId(taskId == null || taskId.isBlank() ? UUID.randomUUID().toString() : taskId)
                .stage(stage)
                .pageUrl(safeUrl(rawUrl))
                .errorType(error.getClass().getName())
                .message(error.getMessage())
                .error(error)
                .timestamp(System.currentTimeMillis())
                .attempt(attempt)
                .maxAttempts(maxAttempts)
                .willRetry(willRetry)
                .retryDelayMillis(retryDelayMillis)
                .pageNo(pageNo)
                .build();
        try {
            notifier.notify(notification);
        } catch (RuntimeException e) {
            log.warn("TaskNotifier 通知失败，已忽略: {}", notifier.getClass().getName(), e);
        }
    }

    /**
     * 去掉 query 与 fragment，避免 token 等敏感参数进入通知渠道。
     *
     * @param rawUrl 原始地址
     * @return 脱敏地址，输入为空时返回 null
     */
    public static String safeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) {
            return null;
        }
        int index = rawUrl.indexOf('?');
        if (index < 0) {
            index = rawUrl.indexOf('#');
        }
        return index < 0 ? rawUrl : rawUrl.substring(0, index);
    }
}
