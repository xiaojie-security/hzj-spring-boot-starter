package com.hzj.playwright.core.task;

import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.UUID;

/**
 * 带「通知 + 等待 + 重试」的任务执行骨架。
 *
 * <p>流程固定为：执行 → 失败则通知（携带第几次尝试、还有没有重试预算）→
 * 若策略允许则等待 {@code retryInterval} 后重跑整个任务 → 预算耗尽则抛出最后一次的原始异常。</p>
 *
 * <p>三个约定：</p>
 * <ul>
 *     <li>通知是 best-effort，通知器抛异常不会覆盖原始任务异常；</li>
 *     <li>重试会重新执行整个任务，页面与上下文在两次尝试之间不共享，
 *         因此人工更新登录态后下一条尝试能拿到新状态；</li>
 *     <li>等待期间线程被中断时立即放弃重试，抛出原始异常并恢复中断标志。</li>
 * </ul>
 */
public final class TaskRetrySupport {

    private static final Logger log = LoggerFactory.getLogger(TaskRetrySupport.class);

    private TaskRetrySupport() {
    }

    /**
     * 一次任务尝试。实现内部负责创建页面并把页面登记到上下文，便于失败时取地址。
     *
     * @param <T> 返回值类型
     */
    @FunctionalInterface
    public interface Attempt<T> {

        /**
         * 执行一次任务。
         *
         * @param context 本次尝试的上下文
         * @return 任务结果
         */
        T run(TaskAttemptContext context);
    }

    /**
     * 按任务选项执行，必要时重试。
     *
     * @param stage   失败阶段，例如 execute / run / open
     * @param options 任务选项，为空时按默认（中断、不通知）
     * @param attempt 任务实现
     * @param <T>     返回值类型
     * @return 任务结果
     */
    public static <T> T run(String stage, PlaywrightTaskOptions options, Attempt<T> attempt) {
        Objects.requireNonNull(attempt, "任务不能为空");
        PlaywrightTaskOptions effective = options == null ? PlaywrightTaskOptions.defaults() : options;
        String taskId = UUID.randomUUID().toString();
        int attemptNo = 1;
        while (true) {
            TaskAttemptContext context = new TaskAttemptContext();
            try {
                return attempt.run(context);
            } catch (RuntimeException e) {
                long interval = effective.getRetryInterval();
                boolean retry = effective.canRetry(attemptNo);
                TaskNotifierSupport.notifyQuietly(effective.getNotifier(), taskId, stage, e, context.pageUrl(),
                        attemptNo, effective.getMaxAttempts(), retry, interval);
                if (!retry) {
                    throw e;
                }
                log.warn("任务 {} 第 {}/{} 次执行失败，{} ms 后重试: {}",
                        stage, attemptNo, effective.getMaxAttempts(), interval, e.toString());
                if (!sleep(interval)) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
                attemptNo++;
            }
        }
    }

    /**
     * 等待下一次重试。
     *
     * @param millis 等待毫秒数，非正数表示不等待
     * @return true 表示等待结束可以继续，false 表示线程被中断
     */
    private static boolean sleep(long millis) {
        if (millis <= 0) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            log.warn("等待重试期间线程被中断，放弃重试");
            return false;
        }
    }
}
