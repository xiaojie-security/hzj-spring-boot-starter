package com.hzj.playwright.task;

import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.enums.FailureStrategy;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.task.TaskRetrySupport;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 任务失败处理测试：中断 / 等待重试 / 通知次数 / 预算耗尽 / 中断恢复。
 */
class TaskRetrySupportTest {

    @Test
    void shouldStopImmediatelyWhenStrategyIsAbort() {
        RecordingNotifier notifier = new RecordingNotifier();
        AtomicInteger executions = new AtomicInteger();

        assertThatThrownBy(() -> TaskRetrySupport.run("execute",
                PlaywrightTaskOptions.abort(notifier), context -> {
                    executions.incrementAndGet();
                    throw new IllegalStateException("采集失败");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("采集失败");

        assertThat(executions.get()).isEqualTo(1);
        assertThat(notifier.received).hasSize(1);
        TaskNotification notification = notifier.received.get(0);
        assertThat(notification.getAttempt()).isEqualTo(1);
        assertThat(notification.getMaxAttempts()).isEqualTo(1);
        assertThat(notification.isWillRetry()).isFalse();
    }

    @Test
    void shouldRetryUntilSuccess() {
        RecordingNotifier notifier = new RecordingNotifier();
        AtomicInteger executions = new AtomicInteger();
        PlaywrightTaskOptions options = PlaywrightTaskOptions.retryWait(3, 5, notifier);

        String result = TaskRetrySupport.run("execute", options, context -> {
            if (executions.incrementAndGet() < 3) {
                throw new IllegalStateException("第 " + executions.get() + " 次失败");
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(executions.get()).isEqualTo(3);
        assertThat(notifier.received).hasSize(2);
        assertThat(notifier.received).extracting(TaskNotification::getAttempt)
                .containsExactly(1, 2);
        assertThat(notifier.received).allMatch(TaskNotification::isWillRetry);
        assertThat(notifier.received).allMatch(n -> n.getMaxAttempts() == 4);
    }

    @Test
    void shouldThrowLastExceptionWhenRetriesExhausted() {
        RecordingNotifier notifier = new RecordingNotifier();
        AtomicInteger executions = new AtomicInteger();
        PlaywrightTaskOptions options = PlaywrightTaskOptions.retryWait(2, 1, notifier);

        assertThatThrownBy(() -> TaskRetrySupport.run("run", options, context -> {
            int current = executions.incrementAndGet();
            throw new IllegalStateException("第 " + current + " 次失败");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("第 3 次失败");

        assertThat(executions.get()).isEqualTo(3);
        assertThat(notifier.received).hasSize(3);
        assertThat(notifier.received.get(2).isWillRetry()).isFalse();
        assertThat(notifier.received.get(0).isWillRetry()).isTrue();
        assertThat(notifier.received).extracting(TaskNotification::getTaskId)
                .containsOnly(notifier.received.get(0).getTaskId());
    }

    @Test
    void shouldUseDefaultsWhenOptionsMissing() {
        AtomicInteger executions = new AtomicInteger();

        String result = TaskRetrySupport.run("execute", null, context -> {
            executions.incrementAndGet();
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(executions.get()).isEqualTo(1);
    }

    @Test
    void shouldKeepRetryingWhenNotifierFails() {
        TaskNotifier broken = notification -> {
            throw new IllegalStateException("推送失败");
        };
        AtomicInteger executions = new AtomicInteger();

        String result = TaskRetrySupport.run("execute",
                PlaywrightTaskOptions.retryWait(2, 1, broken), context -> {
                    if (executions.incrementAndGet() < 2) {
                        throw new IllegalStateException("第一次失败");
                    }
                    return "ok";
                });

        assertThat(result).isEqualTo("ok");
        assertThat(executions.get()).isEqualTo(2);
    }

    @Test
    void shouldNormalizeNegativeRetrySettings() {
        RecordingNotifier notifier = new RecordingNotifier();
        AtomicInteger executions = new AtomicInteger();

        assertThatThrownBy(() -> TaskRetrySupport.run("execute",
                PlaywrightTaskOptions.retryWait(-5, -100, notifier), context -> {
                    executions.incrementAndGet();
                    throw new IllegalStateException("失败");
                })).isInstanceOf(IllegalStateException.class);

        assertThat(executions.get()).isEqualTo(1);
        assertThat(notifier.received).hasSize(1);
        assertThat(notifier.received.get(0).getMaxAttempts()).isEqualTo(1);
    }

    @Test
    void shouldWaitBeforeRetry() {
        long start = System.nanoTime();
        AtomicInteger executions = new AtomicInteger();

        TaskRetrySupport.run("execute", PlaywrightTaskOptions.retryWait(1, 40, null), context -> {
            if (executions.incrementAndGet() < 2) {
                throw new IllegalStateException("第一次失败");
            }
            return "ok";
        });

        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMillis).isGreaterThanOrEqualTo(30);
    }

    @Test
    void shouldAbortWhenInterruptedDuringWait() {
        Thread.currentThread().interrupt();
        try {
            RecordingNotifier notifier = new RecordingNotifier();

            assertThatThrownBy(() -> TaskRetrySupport.run("execute",
                    PlaywrightTaskOptions.retryWait(3, 5000, notifier), context -> {
                        throw new IllegalStateException("失败");
                    })).isInstanceOf(IllegalStateException.class);

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(notifier.received).hasSize(1);
            assertThat(notifier.received.get(0).isWillRetry()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldExposeStrategyDescription() {
        assertThat(FailureStrategy.ABORT.description()).isEqualTo("中断任务");
        assertThat(FailureStrategy.RETRY_WAIT.description()).isEqualTo("等待后重试");
    }

    private static class RecordingNotifier implements TaskNotifier {
        private final List<TaskNotification> received = new ArrayList<>();

        @Override
        public void notify(TaskNotification notification) {
            received.add(notification);
        }
    }
}
