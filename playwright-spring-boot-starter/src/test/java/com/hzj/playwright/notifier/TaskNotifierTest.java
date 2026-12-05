package com.hzj.playwright.notifier;

import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.notifier.TaskNotifierRegistry;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务异常通知测试：覆盖按名称选择、广播、失败降级、异常透传与 URL 脱敏。
 */
class TaskNotifierTest {

    @Test
    void shouldNotNotifyWhenTaskNotifierBlank() {
        RecordingNotifier notifier = new RecordingNotifier("ops");
        TaskNotifierRegistry registry = new TaskNotifierRegistry(List.of(notifier));

        registry.publish(PlaywrightRuntimeConfig.builder().build(), sampleNotification());
        registry.publish(PlaywrightRuntimeConfig.builder().taskNotifier("  ").build(), sampleNotification());

        assertThat(notifier.received).isEmpty();
    }

    @Test
    void shouldNotifySelectedNotifierOnly() {
        RecordingNotifier ops = new RecordingNotifier("ops");
        RecordingNotifier mail = new RecordingNotifier("mail");
        TaskNotifierRegistry registry = new TaskNotifierRegistry(List.of(ops, mail));

        registry.publish(PlaywrightRuntimeConfig.builder().taskNotifier("mail").build(), sampleNotification());

        assertThat(ops.received).isEmpty();
        assertThat(mail.received).hasSize(1);
        assertThat(mail.received.get(0).getStage()).isEqualTo("execute");
        assertThat(mail.received.get(0).getErrorType()).isEqualTo("java.lang.IllegalStateException");
    }

    @Test
    void shouldBroadcastToAllNotifiers() {
        RecordingNotifier ops = new RecordingNotifier("ops");
        RecordingNotifier mail = new RecordingNotifier("mail");
        TaskNotifierRegistry registry = new TaskNotifierRegistry(List.of(ops, mail));

        registry.publish(PlaywrightRuntimeConfig.builder().taskNotifier(TaskNotifierRegistry.ALL).build(),
                sampleNotification());

        assertThat(ops.received).hasSize(1);
        assertThat(mail.received).hasSize(1);
    }

    @Test
    void shouldIgnoreUnknownNotifierName() {
        RecordingNotifier ops = new RecordingNotifier("ops");
        TaskNotifierRegistry registry = new TaskNotifierRegistry(List.of(ops));

        registry.publish(PlaywrightRuntimeConfig.builder().taskNotifier("missing").build(), sampleNotification());

        assertThat(ops.received).isEmpty();
    }

    @Test
    void shouldSwallowNotifierFailure() {
        TaskNotifier broken = new TaskNotifier() {
            @Override
            public String name() {
                return "broken";
            }

            @Override
            public void notify(TaskNotification notification) {
                throw new IllegalStateException("推送失败");
            }
        };
        RecordingNotifier healthy = new RecordingNotifier("healthy");
        TaskNotifierRegistry registry = new TaskNotifierRegistry(List.of(broken, healthy));

        registry.publish(PlaywrightRuntimeConfig.builder().taskNotifier(TaskNotifierRegistry.ALL).build(),
                sampleNotification());

        assertThat(healthy.received).hasSize(1);
    }

    @Test
    void shouldNotifyOnExecuteFailureAndRethrowOriginalException() {
        RecordingNotifier notifier = new RecordingNotifier("ops");
        DefaultBrowserManager manager = new DefaultBrowserManager(
                mock(Playwright.class, RETURNS_DEEP_STUBS),
                PlaywrightStaticConfig.builder().build(),
                () -> PlaywrightRuntimeConfig.builder().taskNotifier("ops").build(),
                null,
                new TaskNotifierRegistry(List.of(notifier)));

        assertThatThrownBy(() -> manager.execute(page -> {
            throw new IllegalStateException("采集失败");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("采集失败");

        assertThat(notifier.received).hasSize(1);
        TaskNotification notification = notifier.received.get(0);
        assertThat(notification.getStage()).isEqualTo("execute");
        assertThat(notification.getMessage()).isEqualTo("采集失败");
        assertThat(notification.getTaskId()).isNotBlank();
        assertThat(notification.getTimestamp()).isPositive();
    }

    @Test
    void shouldForwardPageUrlWhenOpenFails() {
        BrowserManager browserManager = mock(BrowserManager.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(browserManager.newPage()).thenReturn(page);
        when(page.url()).thenReturn("https://shop.example.com/list?token=secret");
        doThrow(new IllegalStateException("导航失败")).when(page).open(anyString());
        DefaultPlaywrightService service = new DefaultPlaywrightService(browserManager);

        assertThatThrownBy(() -> service.open("https://shop.example.com/search"))
                .isInstanceOf(IllegalStateException.class);

        verify(browserManager).notifyFailure(eq("open"), any(Throwable.class),
                eq("https://shop.example.com/list?token=secret"));
        verify(page).close();
    }

    @Test
    void shouldSanitizeUrlInManagerNotification() {
        RecordingNotifier notifier = new RecordingNotifier("ops");
        DefaultBrowserManager manager = new DefaultBrowserManager(
                mock(Playwright.class, RETURNS_DEEP_STUBS),
                PlaywrightStaticConfig.builder().build(),
                () -> PlaywrightRuntimeConfig.builder().taskNotifier("ops").build(),
                null,
                new TaskNotifierRegistry(List.of(notifier)));

        manager.notifyFailure("open", new IllegalStateException("导航失败"),
                "https://shop.example.com/list?token=secret#frag");

        assertThat(notifier.received).hasSize(1);
        assertThat(notifier.received.get(0).getPageUrl()).isEqualTo("https://shop.example.com/list");
    }

    private static TaskNotification sampleNotification() {
        return TaskNotification.builder()
                .taskId("task-1")
                .stage("execute")
                .errorType(IllegalStateException.class.getName())
                .message("boom")
                .error(new IllegalStateException("boom"))
                .build();
    }

    private static class RecordingNotifier implements TaskNotifier {
        private final String notifierName;
        private final List<TaskNotification> received = new ArrayList<>();

        private RecordingNotifier(String notifierName) {
            this.notifierName = notifierName;
        }

        @Override
        public String name() {
            return notifierName;
        }

        @Override
        public void notify(TaskNotification notification) {
            received.add(notification);
        }
    }
}
