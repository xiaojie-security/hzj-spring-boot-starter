package com.hzj.playwright.core.pagination;

import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import com.hzj.playwright.core.page.PlaywrightPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * 分页遍历骨架：导航 → 采集 → 失败按单页重试 → 判定停止 → 记录断点。
 *
 * <p>它只做机械动作，不含任何站点语义：翻哪一页的地址由 {@code urlAt} 给出，
 * 这一页怎么采由 {@link PageCollector} 给出，两个都是调用方注入的。</p>
 *
 * <p>三条关键约定：</p>
 * <ul>
 *     <li><b>单页重试</b>：某一页失败按 {@code taskOptions} 的预算就地重试，页面复用同一个
 *         Context，不重建、不重放已采页面；</li>
 *     <li><b>断点续采</b>：失败即停止本轮并返回已采数据，{@code lastSuccessPage} 记录断点，
 *         调用方用 {@code nextStartPage()} 续采，不会从头再抓一遍；</li>
 *     <li><b>失败不抛异常</b>：分页失败以返回值表达（{@code completed=false}），
 *         前面采到的数据不会因为后面某一页失败而丢弃。</li>
 * </ul>
 */
public final class PaginationSupport {

    private static final Logger log = LoggerFactory.getLogger(PaginationSupport.class);

    /**
     * 分页失败的通知阶段标识，通知消息会另外带上 pageNo。
     */
    public static final String STAGE_PAGINATE = "paginate";

    private PaginationSupport() {
    }

    /**
     * 按分页选项遍历页码范围。
     *
     * @param options   分页选项，为空时按「只采第 1 页」处理
     * @param urlAt     页码到地址的映射，从起始页开始调用
     * @param collector 单页采集器
     * @param page      已创建的任务页面，整个分页过程复用
     * @param <T>       单条数据模型
     * @return 采集结果与断点信息
     */
    public static <T> PaginationResult<T> run(PlaywrightPageTaskOptions options,
                                              IntFunction<String> urlAt,
                                              PageCollector<T> collector,
                                              PlaywrightPage page) {
        return run(options, urlAt, PageTurner.navigate(), collector, page);
    }

    /**
     * 按分页选项遍历页码范围，翻页动作由调用方指定。
     *
     * <p>与四参版本的唯一区别是「怎么从第 N 页到第 N+1 页」交给 {@link PageTurner}。
     * 地址可翻页的站点用默认实现即可；列表状态只存在于前端内存、直接改 URL 会被
     * 重置回第 1 页的站点（如淘宝新版搜索页），需要实现成「滚动到底、点击下一页、
     * 等列表换新」。</p>
     *
     * @param options   分页选项，为空时按「只采第 1 页」处理
     * @param urlAt     页码到地址的映射
     * @param turner    翻页动作
     * @param collector 单页采集器
     * @param page      已创建的任务页面，整个分页过程复用
     * @param <T>       单条数据模型
     * @return 采集结果与断点信息
     */
    public static <T> PaginationResult<T> run(PlaywrightPageTaskOptions options,
                                              IntFunction<String> urlAt,
                                              PageTurner turner,
                                              PageCollector<T> collector,
                                              PlaywrightPage page) {
        Objects.requireNonNull(urlAt, "分页地址生成器不能为空");
        Objects.requireNonNull(turner, "翻页动作不能为空");
        Objects.requireNonNull(collector, "页面采集器不能为空");
        Objects.requireNonNull(page, "页面不能为空");

        PlaywrightPageTaskOptions effective = options == null
                ? PlaywrightPageTaskOptions.of(1, 1)
                : options;
        PlaywrightTaskOptions taskOptions = effective.getTaskOptions();

        int startPage = effective.getStartPage();
        int endPage = effective.getEndPage();
        String taskId = UUID.randomUUID().toString();
        long startedAt = System.currentTimeMillis();

        List<T> items = new ArrayList<>();
        List<PaginationResult.PageStat> stats = new ArrayList<>();
        int lastSuccessPage = startPage - 1;
        int pagesAttempted = 0;
        boolean completed = false;
        Throwable failure = null;

        outer:
        for (int pageNo = startPage; pageNo <= endPage; pageNo++) {
            if (pageNo > startPage && !sleep(effective.getPageInterval())) {
                Thread.currentThread().interrupt();
                failure = new IllegalStateException(
                        "等待页间隔期间线程被中断，分页中止于第 " + pageNo + " 页");
                break;
            }
            pagesAttempted++;
            int attemptNo = 1;
            long pageStartedAt = System.currentTimeMillis();
            while (true) {
                try {
                    if (!turner.goTo(page, pageNo, urlAt.apply(pageNo))) {
                        // 翻页动作说没有下一页：这是正常收敛，不是失败。
                        // 这一页压根没打开，从「尝试页数」里退回，避免统计虚高。
                        pagesAttempted--;
                        log.info("分页第 {} 页已无下一页，按已到最后一页处理", pageNo);
                        completed = true;
                        break outer;
                    }
                    List<T> rows = collector.collect(page, pageNo);
                    int count = rows == null ? 0 : rows.size();
                    if (count > 0) {
                        items.addAll(rows);
                    }
                    stats.add(stat(pageNo, count, attemptNo, true, null, pageStartedAt));
                    if (count == 0 && effective.isStopOnEmptyPage()) {
                        log.info("分页第 {} 页采到空结果，按已到最后一页处理", pageNo);
                        completed = true;
                        break outer;
                    }
                    lastSuccessPage = pageNo;
                    break;
                } catch (RuntimeException e) {
                    boolean willRetry = taskOptions.canRetry(attemptNo);
                    TaskNotifierSupport.notifyQuietly(taskOptions.getNotifier(), taskId, STAGE_PAGINATE, e,
                            safeUrl(page), pageNo, attemptNo, taskOptions.getMaxAttempts(),
                            willRetry, taskOptions.getRetryInterval());
                    if (!willRetry) {
                        stats.add(stat(pageNo, 0, attemptNo, false, e, pageStartedAt));
                        failure = e;
                        break outer;
                    }
                    log.warn("分页第 {} 页第 {}/{} 次失败，{} ms 后重试: {}",
                            pageNo, attemptNo, taskOptions.getMaxAttempts(),
                            taskOptions.getRetryInterval(), e.toString());
                    if (!sleep(taskOptions.getRetryInterval())) {
                        stats.add(stat(pageNo, 0, attemptNo, false, e, pageStartedAt));
                        Thread.currentThread().interrupt();
                        failure = e;
                        break outer;
                    }
                    attemptNo++;
                }
            }
        }

        if (failure == null) {
            completed = true;
        }

        PaginationResult<T> result = PaginationResult.<T>builder()
                .taskId(taskId)
                .startPage(startPage)
                .endPage(endPage)
                .lastSuccessPage(lastSuccessPage)
                .completed(completed)
                .pagesAttempted(pagesAttempted)
                .items(items)
                .pages(stats)
                .errorType(failure == null ? null : failure.getClass().getName())
                .errorMessage(failure == null ? null : failure.getMessage())
                .error(failure)
                .costMillis(System.currentTimeMillis() - startedAt)
                .build();

        if (completed) {
            log.info("分页任务完成: {} ~ {}，采到 {} 条，耗时 {} ms",
                    startPage, lastSuccessPage, items.size(), result.getCostMillis());
        } else {
            log.warn("分页任务中断: 已采到第 {} 页，断点从第 {} 页续采，原因: {}",
                    lastSuccessPage, result.nextStartPage(), result.getErrorMessage());
        }
        return result;
    }

    private static PaginationResult.PageStat stat(int pageNo, int itemCount, int attempts,
                                                 boolean success, Throwable error, long pageStartedAt) {
        return PaginationResult.PageStat.builder()
                .pageNo(pageNo)
                .itemCount(itemCount)
                .attempts(attempts)
                .success(success)
                .costMillis(System.currentTimeMillis() - pageStartedAt)
                .errorType(error == null ? null : error.getClass().getName())
                .errorMessage(error == null ? null : error.getMessage())
                .build();
    }

    /**
     * 读取页面地址失败时返回 null，不影响分页流程与通知内容。
     */
    private static String safeUrl(PlaywrightPage page) {
        try {
            return page.url();
        } catch (RuntimeException e) {
            log.debug("分页任务读取页面地址失败", e);
            return null;
        }
    }

    /**
     * 等待指定毫秒；线程被中断时返回 false，由调用方恢复中断标志。
     */
    private static boolean sleep(long millis) {
        if (millis <= 0) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            log.warn("分页等待期间线程被中断，立即中止遍历");
            return false;
        }
    }
}
