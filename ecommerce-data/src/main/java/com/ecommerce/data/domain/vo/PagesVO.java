package com.ecommerce.data.domain.vo;

import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.playwright.core.entity.PaginationResult;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 分页采集结果。
 *
 * <p>断点信息是这里最重要的部分：{@code nextStartPage} 即下次续采的起始页，
 * {@code completed=false} 时把已采到的数据和断点一起返回，比直接抛异常有用得多
 * —— 采到一半失败不该让前面几十页白采。</p>
 */
@Data
@Builder
public class PagesVO {

    /**
     * 任务标识，日志里用它把多页串成一次任务。
     */
    private String taskId;

    /**
     * 本次请求的起始页。
     */
    private int startPage;

    /**
     * 本次请求的结束页。
     */
    private int endPage;

    /**
     * 最后一个成功页，0 表示第一页就失败。
     */
    private int lastSuccessPage;

    /**
     * 下次续采起点：把它写回 {@code startPage} 即可接着采。
     */
    private int nextStartPage;

    /**
     * 是否已采到结束页。
     */
    private boolean completed;

    /**
     * 是否中途中断（{@code completed} 的反面，保留给前端直接读）。
     */
    private boolean incomplete;

    /**
     * 实际尝试的页数。
     */
    private int pagesAttempted;

    /**
     * 总耗时（毫秒）。
     */
    private long costMillis;

    /**
     * 列表项总条数。
     */
    private int totalItems;

    /**
     * 中断原因类型，正常结束时为空。
     */
    private String errorType;

    /**
     * 中断原因说明，正常结束时为空。
     */
    private String errorMessage;

    /**
     * 每页的采集情况，用于定位「哪一页开始不对」。
     */
    private List<PaginationResult.PageStat> pages;

    /**
     * 列表项。
     */
    private List<TaobaoItem> items;

    /**
     * 导出结果，未开启导出时为 {@code null}。
     */
    private ExportVO export;
}
