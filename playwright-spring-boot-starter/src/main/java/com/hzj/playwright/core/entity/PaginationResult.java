package com.hzj.playwright.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 分页采集结果：既是本次抓到的数据，也是下次续采的断点凭据。
 *
 * <p>三个关键字段：</p>
 * <ul>
 *     <li>{@code lastSuccessPage} —— 最后一个成功采到数据的页码，一页都没成功时为 0；</li>
 *     <li>{@link #nextStartPage()} —— 下次应该从哪一页开始，把它写回
 *         {@code PlaywrightPageTaskOptions.startPage} 即可续采；</li>
 *     <li>{@code completed} —— 是否正常走到终点（翻完 {@code endPage} 或遇到空页），
 *         false 表示被失败/中断提前终止。</li>
 * </ul>
 *
 * <p>失败被设计成「返回值」而不是异常：前面已采到的数据不会因为后面某一页失败而丢弃，
 * 调用方拿结果自行决定落库与续采。</p>
 *
 * @param <T> 单条数据模型
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaginationResult<T> {

    /**
     * 本次分页任务的唯一 ID，与通知消息中的 taskId 一致。
     */
    private String taskId;

    /**
     * 计划起始页码（含）。
     */
    private int startPage;

    /**
     * 计划最终页码（含）。
     */
    private int endPage;

    /**
     * 最后一个成功采到数据的页码；0 表示一页都没成功。
     */
    private int lastSuccessPage;

    /**
     * 是否正常完成遍历。
     */
    private boolean completed;

    /**
     * 实际尝试过的页数（含失败页）。
     */
    private int pagesAttempted;

    /**
     * 已采集到的数据，按页序拼接。
     */
    @Builder.Default
    private List<T> items = new ArrayList<>();

    /**
     * 每页的执行明细，便于定位是哪一页断了。
     */
    @Builder.Default
    private List<PageStat> pages = new ArrayList<>();

    /**
     * 中断本轮的异常类型，正常完成时为 null。
     */
    private String errorType;

    /**
     * 中断本轮的异常消息，正常完成时为 null。
     */
    private String errorMessage;

    /**
     * 原始异常，便于调用方记录堆栈或按类型分支处理。
     */
    private Throwable error;

    /**
     * 本次分页总耗时（毫秒）。
     */
    private long costMillis;

    /**
     * 下次续采的起始页：断点续采时直接写回 startPage。
     *
     * <p>一页都没成功时回到本次起始页；正常完成时等于 {@code endPage + 1}。</p>
     *
     * @return 下次起始页码
     */
    public int nextStartPage() {
        return Math.max(startPage, lastSuccessPage + 1);
    }

    /**
     * 是否被提前终止。
     *
     * @return true 表示还有页没采到
     */
    public boolean isIncomplete() {
        return !completed;
    }

    /**
     * 单页执行明细。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PageStat {

        /**
         * 页码。
         */
        private int pageNo;

        /**
         * 本页采到的条数。
         */
        private int itemCount;

        /**
         * 本页实际尝试次数（含重试）。
         */
        private int attempts;

        /**
         * 本页是否成功。
         */
        private boolean success;

        /**
         * 本页耗时（毫秒）。
         */
        private long costMillis;

        /**
         * 失败时的异常类型。
         */
        private String errorType;

        /**
         * 失败时的异常消息。
         */
        private String errorMessage;
    }
}
