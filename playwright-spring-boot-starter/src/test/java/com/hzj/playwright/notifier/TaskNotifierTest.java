package com.hzj.playwright.notifier;

import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务异常通知测试：每次任务直接传入通知器，仅在指定任务失败时回调。
 */
class TaskNotifierTest {

    @Test
    void shouldNotifyOnExecuteFailureAndRethrowOriginalException() {
        RecordingNotifier notifier = new RecordingNotifier();
        DefaultBrowserManager manager = manager();

        assertThatThrownBy(() -> manager.execute(notifier, page -> {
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
    void shouldNotifyOnRunFailure() {
        RecordingNotifier notifier = new RecordingNotifier();
        DefaultBrowserManager manager = manager();

        assertThatThrownBy(() -> manager.run(notifier, page -> {
            throw new IllegalArgumentException("流程失败");
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(notifier.received).hasSize(1);
        assertThat(notifier.received.get(0).getStage()).isEqualTo("run");
    }

    @Test
    void shouldNotRequireNotifier() {
        DefaultBrowserManager manager = manager();

        assertThatCode(() -> manager.execute(page -> "ok")).doesNotThrowAnyException();
        assertThatCode(() -> manager.run(page -> {
        })).doesNotThrowAnyException();
    }

    @Test
    void shouldSwallowNotifierFailureAndKeepOriginalException() {
        TaskNotifier broken = notification -> {
            throw new IllegalStateException("推送失败");
        };
        DefaultBrowserManager manager = manager();

        assertThatThrownBy(() -> manager.execute(broken, page -> {
            throw new IllegalStateException("采集失败");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("采集失败");
    }

    @Test
    void shouldNotifyWhenPageCreationFails() {
        Playwright playwright = mock(Playwright.class);
        when(playwright.chromium()).thenThrow(new IllegalStateException("浏览器启动失败"));
        RecordingNotifier notifier = new RecordingNotifier();
        DefaultBrowserManager manager = new DefaultBrowserManager(
                playwright,
                PlaywrightStaticConfig.builder().build(),
                () -> PlaywrightRuntimeConfig.builder().build(),
                null);

        assertThatThrownBy(() -> manager.execute(notifier, page -> "unused"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("浏览器启动失败");

        assertThat(notifier.received).hasSize(1);
        assertThat(notifier.received.get(0).getStage()).isEqualTo("execute");
    }

    @Test
    void shouldSanitizePageUrlWhenOpenFails() {
        BrowserManager browserManager = mock(BrowserManager.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(browserManager.newPage()).thenReturn(page);
        when(browserManager.newPage(any())).thenReturn(page);
        when(page.url()).thenReturn("https://shop.example.com/list?token=secret#frag");
        doThrow(new IllegalStateException("导航失败")).when(page).open(anyString());
        DefaultPlaywrightService service = new DefaultPlaywrightService(browserManager);
        RecordingNotifier notifier = new RecordingNotifier();

        assertThatThrownBy(() -> service.open("https://shop.example.com/search", notifier))
                .isInstanceOf(IllegalStateException.class);

        assertThat(notifier.received).hasSize(1);
        assertThat(notifier.received.get(0).getStage()).isEqualTo("open");
        assertThat(notifier.received.get(0).getPageUrl()).isEqualTo("https://shop.example.com/list");
        verify(page).close();
    }

    @Test
    void shouldRetryAtManagerLevelAndRecreatePageEachAttempt() {
        RecordingNotifier notifier = new RecordingNotifier();
        DefaultBrowserManager manager = manager();
        AtomicInteger attempts = new AtomicInteger();

        String result = manager.execute(PlaywrightTaskOptions.retryWait(2, 1, notifier), page -> {
            if (attempts.incrementAndGet() < 3) {
                throw new IllegalStateException("出现验证码");
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(attempts.get()).isEqualTo(3);
        assertThat(notifier.received).hasSize(2);
        assertThat(notifier.received.get(0).getStage()).isEqualTo("execute");
        assertThat(notifier.received.get(1).getAttempt()).isEqualTo(2);
    }

    private static DefaultBrowserManager manager() {
        return new DefaultBrowserManager(
                mock(Playwright.class, RETURNS_DEEP_STUBS),
                PlaywrightStaticConfig.builder().build(),
                () -> PlaywrightRuntimeConfig.builder().build(),
                null);
    }

    private static class RecordingNotifier implements TaskNotifier {
        private final List<TaskNotification> received = new ArrayList<>();

        @Override
        public void notify(TaskNotification notification) {
            received.add(notification);
        }
    }
}
