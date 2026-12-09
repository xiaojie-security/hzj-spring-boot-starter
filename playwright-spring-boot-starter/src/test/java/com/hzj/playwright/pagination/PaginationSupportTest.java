package com.hzj.playwright.pagination;

import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PaginationSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分页遍历骨架的行为验证：页码范围、单页重试、断点续采、空页停止。
 */
class PaginationSupportTest {

    private PlaywrightPage page;

    @BeforeEach
    void setUp() {
        page = mock(PlaywrightPage.class);
        when(page.open(anyString())).thenReturn(page);
    }

    @Test
    void shouldCollectEveryPlannedPage() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(3)
                .pageInterval(0)
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> List.of("p" + pageNo + "-a", "p" + pageNo + "-b"),
                page);

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.isIncomplete()).isFalse();
        assertThat(result.getItems()).hasSize(6).contains("p1-a", "p3-b");
        assertThat(result.getLastSuccessPage()).isEqualTo(3);
        assertThat(result.nextStartPage()).isEqualTo(4);
        assertThat(result.getPagesAttempted()).isEqualTo(3);
        assertThat(result.getPages()).hasSize(3).allMatch(PaginationResult.PageStat::isSuccess);
        assertThat(result.getTaskId()).isNotBlank();
        verify(page).open("https://shop.example.com/list?page=1");
        verify(page).open("https://shop.example.com/list?page=3");
    }

    @Test
    void shouldStartFromRequestedPage() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(2)
                .endPage(3)
                .pageInterval(0)
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> List.of("p" + pageNo),
                page);

        assertThat(result.getItems()).containsExactly("p2", "p3");
        assertThat(result.getStartPage()).isEqualTo(2);
        assertThat(result.getPagesAttempted()).isEqualTo(2);
        verify(page, never()).open("https://shop.example.com/list?page=1");
    }

    @Test
    void shouldRetrySinglePageThenContinue() {
        AtomicInteger attemptsOnSecondPage = new AtomicInteger();
        CapturingNotifier notifier = new CapturingNotifier();
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(2)
                .pageInterval(0)
                .taskOptions(PlaywrightTaskOptions.retryWait(1, 0, notifier))
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> {
                    if (pageNo == 2 && attemptsOnSecondPage.incrementAndGet() == 1) {
                        throw new IllegalStateException("第 2 页遇到验证码");
                    }
                    return List.of("p" + pageNo);
                },
                page);

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).containsExactly("p1", "p2");
        assertThat(result.getLastSuccessPage()).isEqualTo(2);
        assertThat(result.getPages().get(1).getAttempts()).isEqualTo(2);
        assertThat(result.getPages().get(1).isSuccess()).isTrue();
        assertThat(notifier.received).hasSize(1);
        TaskNotification notification = notifier.received.get(0);
        assertThat(notification.getPageNo()).isEqualTo(2);
        assertThat(notification.getStage()).isEqualTo(PaginationSupport.STAGE_PAGINATE);
        assertThat(notification.getAttempt()).isEqualTo(1);
        assertThat(notification.getMaxAttempts()).isEqualTo(2);
        assertThat(notification.isWillRetry()).isTrue();
        assertThat(notification.getTaskId()).isEqualTo(result.getTaskId());
    }

    @Test
    void shouldStopAtFailedPageAndKeepBreakpoint() {
        CapturingNotifier notifier = new CapturingNotifier();
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(5)
                .pageInterval(0)
                .taskOptions(PlaywrightTaskOptions.retryWait(1, 0, notifier))
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> {
                    if (pageNo >= 2) {
                        throw new IllegalStateException("第 " + pageNo + " 页登录态失效");
                    }
                    return List.of("p" + pageNo);
                },
                page);

        assertThat(result.isIncomplete()).isTrue();
        assertThat(result.getItems()).containsExactly("p1");
        assertThat(result.getLastSuccessPage()).isEqualTo(1);
        assertThat(result.nextStartPage()).isEqualTo(2);
        assertThat(result.getPagesAttempted()).isEqualTo(2);
        assertThat(result.getErrorType()).isEqualTo(IllegalStateException.class.getName());
        assertThat(result.getErrorMessage()).isEqualTo("第 2 页登录态失效");
        assertThat(result.getPages().get(1).isSuccess()).isFalse();
        assertThat(result.getPages().get(1).getAttempts()).isEqualTo(2);

        assertThat(notifier.received).hasSize(2);
        assertThat(notifier.received).extracting(TaskNotification::getAttempt)
                .containsExactly(1, 2);
        assertThat(notifier.received).extracting(TaskNotification::isWillRetry)
                .containsExactly(true, false);
        assertThat(notifier.received).extracting(TaskNotification::getPageNo)
                .containsExactly(2, 2);
        assertThat(notifier.received).extracting(TaskNotification::getTaskId)
                .containsOnly(result.getTaskId());
        verify(page, never()).open("https://shop.example.com/list?page=3");
    }

    @Test
    void shouldStopOnEmptyPage() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(6)
                .pageInterval(0)
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> pageNo >= 3 ? List.of() : List.of("p" + pageNo),
                page);

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).containsExactly("p1", "p2");
        assertThat(result.getPagesAttempted()).isEqualTo(3);
        assertThat(result.getPages().get(2).getItemCount()).isZero();
        assertThat(result.getLastSuccessPage()).isEqualTo(2);
        assertThat(result.nextStartPage()).isEqualTo(3);
        verify(page, never()).open("https://shop.example.com/list?page=4");
    }

    @Test
    void shouldKeepCollectingEmptyPagesWhenStopIsDisabled() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(3)
                .pageInterval(0)
                .stopOnEmptyPage(false)
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> pageNo == 2 ? List.of() : List.of("p" + pageNo),
                page);

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).containsExactly("p1", "p3");
        assertThat(result.getLastSuccessPage()).isEqualTo(3);
        assertThat(result.getPagesAttempted()).isEqualTo(3);
    }

    @Test
    void shouldNormaliseEndPageBeforeStartPage() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.of(3, 1);

        assertThat(options.getStartPage()).isEqualTo(3);
        assertThat(options.getEndPage()).isEqualTo(3);
        assertThat(options.getTotalPages()).isEqualTo(1);

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo) -> List.of("p" + pageNo),
                page);

        assertThat(result.getPagesAttempted()).isEqualTo(1);
        assertThat(result.getItems()).containsExactly("p3");
    }

    @Test
    void shouldDelegateNavigationToInjectedTurner() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(3)
                .pageInterval(0)
                .build();
        List<String> visited = new ArrayList<>();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo, url) -> {
                    visited.add(pageNo + "|" + url);
                    return true;
                },
                (current, pageNo) -> List.of("p" + pageNo),
                page);

        assertThat(visited).containsExactly(
                "1|https://shop.example.com/list?page=1",
                "2|https://shop.example.com/list?page=2",
                "3|https://shop.example.com/list?page=3");
        // 翻页交给 turner 之后，骨架自己不该再导航一次
        verify(page, never()).open(anyString());
        assertThat(result.getItems()).containsExactly("p1", "p2", "p3");
    }

    @Test
    void shouldStopCleanlyWhenTurnerReportsNoNextPage() {
        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(1)
                .endPage(10)
                .pageInterval(0)
                .build();

        PaginationResult<String> result = PaginationSupport.run(options,
                pageNo -> "https://shop.example.com/list?page=" + pageNo,
                (current, pageNo, url) -> pageNo <= 1,
                (current, pageNo) -> List.of("p" + pageNo),
                page);

        // 「没有下一页」是正常收敛，不是失败：completed=true 且断点停在最后一页
        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).containsExactly("p1");
        assertThat(result.getLastSuccessPage()).isEqualTo(1);
        assertThat(result.getPagesAttempted()).isEqualTo(1);
        assertThat(result.getPages()).hasSize(1);
    }

    private static final class CapturingNotifier implements TaskNotifier {

        private final List<TaskNotification> received = new CopyOnWriteArrayList<>();

        @Override
        public void notify(TaskNotification notification) {
            received.add(notification);
        }
    }
}
