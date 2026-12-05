package com.hzj.playwright.core.entity;

import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.util.Objects;

/**
 * 分页任务选项：专门描述「从第几页抓到第几页」以及页与页之间怎么等待。
 *
 * <p>刻意不复用 {@link PlaywrightTaskOptions}：普通任务关心的是「一次执行失败怎么办」，
 * 分页任务还要关心页码区间、页间隔、空页是否算结束。两者语义不同，混成一个类会让
 * 每个普通任务都背着一堆用不到的字段。</p>
 *
 * <p>但失败处理本身是同一套语义，所以这里不重复定义，而是通过 {@link #taskOptions}
 * 组合一个普通任务选项：重试次数、重试等待、失败通知全部由它描述。</p>
 *
 * <pre>{@code
 * PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
 *         .startPage(1)                                  // 从第 1 页开始
 *         .endPage(10)                                   // 抓到第 10 页
 *         .pageInterval(Duration.ofSeconds(2).toMillis()) // 每页之间停 2 秒
 *         .taskOptions(PlaywrightTaskOptions.retryWait(2, Duration.ofSeconds(30), notifier))
 *         .build();
 * }</pre>
 *
 * <p>断点续采：遍历结果 {@code PaginationResult#nextStartPage()} 会给出「下次从第几页开始」，
 * 调用方把它写回 {@code startPage} 即可续采，不需要框架落库。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaywrightPageTaskOptions {

    /**
     * 默认页间隔：2 秒。翻页属于高频访问，默认不连发请求。
     */
    public static final long DEFAULT_PAGE_INTERVAL_MILLIS = 2000L;

    /**
     * 起始页码（含），默认 1，小于 1 按 1 处理。
     */
    @Builder.Default
    private int startPage = 1;

    /**
     * 最终页码（含），默认 1；小于起始页时按起始页处理。
     *
     * <p>不知道总页数时填一个足够大的值（例如 999），配合 {@link #stopOnEmptyPage}
     * 在采到空页时自动结束。</p>
     */
    @Builder.Default
    private int endPage = 1;

    /**
     * 页与页之间的等待时长（毫秒），默认 2000，负数按 0 处理。
     */
    @Builder.Default
    private long pageInterval = DEFAULT_PAGE_INTERVAL_MILLIS;

    /**
     * 采集结果为空时是否视为「已到最后一页」并结束遍历，默认 true。
     *
     * <p>关闭后空页只记录一条统计，继续翻到 {@code endPage} 为止，
     * 适合列表页中间允许出现空档的站点。</p>
     */
    @Builder.Default
    private boolean stopOnEmptyPage = true;

    /**
     * 失败处理策略：重试次数、重试等待、通知器；为空时按默认（中断、不重试、不通知）。
     *
     * <p>作用粒度是「单页」：某一页失败按这里的预算重试，预算耗尽才中止整个分页任务。</p>
     */
    private PlaywrightTaskOptions taskOptions;

    /**
     * 只指定页码区间，其余取默认值。
     *
     * @param startPage 起始页码（含）
     * @param endPage   最终页码（含）
     * @return 分页任务选项
     */
    public static PlaywrightPageTaskOptions of(int startPage, int endPage) {
        return PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .build();
    }

    /**
     * 页码区间 + 单页失败重试。
     *
     * @param startPage     起始页码（含）
     * @param endPage       最终页码（含）
     * @param maxRetries    单页重试次数（不含首次执行）
     * @param retryInterval 单页重试前的等待时长
     * @param notifier      失败通知器，可为空
     * @return 分页任务选项
     */
    public static PlaywrightPageTaskOptions retryWait(int startPage, int endPage, int maxRetries,
                                                      Duration retryInterval, TaskNotifier notifier) {
        Objects.requireNonNull(retryInterval, "等待时长不能为空");
        return PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .taskOptions(PlaywrightTaskOptions.retryWait(maxRetries, retryInterval, notifier))
                .build();
    }

    /**
     * 归一化后的起始页码，至少为 1。
     *
     * @return 起始页码
     */
    public int getStartPage() {
        return Math.max(1, startPage);
    }

    /**
     * 归一化后的最终页码，不小于起始页码。
     *
     * @return 最终页码
     */
    public int getEndPage() {
        return Math.max(getStartPage(), endPage);
    }

    /**
     * 归一化后的页间隔，非负。
     *
     * @return 页间隔毫秒数
     */
    public long getPageInterval() {
        return Math.max(0, pageInterval);
    }

    /**
     * 普通任务选项，为空时返回默认值，避免调用方到处判空。
     *
     * @return 非空的失败处理策略
     */
    public PlaywrightTaskOptions getTaskOptions() {
        return taskOptions == null ? PlaywrightTaskOptions.defaults() : taskOptions;
    }

    /**
     * 计划遍历的页数上限。
     *
     * @return 页数（至少 1）
     */
    public int getTotalPages() {
        return getEndPage() - getStartPage() + 1;
    }
}
