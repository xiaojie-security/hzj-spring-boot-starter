package com.ecommerce.data.domain.vo;

import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.playwright.core.entity.PaginationResult;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 「列表 + 详情」组合采集结果。
 *
 * <p>比 {@link PagesVO} 多四个统计：{@code detailFilled} / {@code detailFailed} /
 * {@code detailNeedsHuman} / {@code detailNeedsLogin}。它们是判断「这批数据能不能用」
 * 的唯一依据 —— 比如 {@code detailNeedsHuman} 大于 0，说明中途撞了滑块，
 * 那些条目要用 {@code /taobao/detail} 补采，而不是当成商品没有详情。</p>
 */
@Data
@Builder
public class PagesDetailVO {

    /**
     * 任务标识。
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
     * 最后一个成功页。
     */
    private int lastSuccessPage;

    /**
     * 下次续采起点。
     */
    private int nextStartPage;

    /**
     * 是否已采到结束页。
     */
    private boolean completed;

    /**
     * 是否中途中断。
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
     * 成功补齐详情的条目数。
     */
    private long detailFilled;

    /**
     * 详情采集失败（非人机校验、非登录）的条目数。
     */
    private long detailFailed;

    /**
     * 因人机校验被跳过的条目数，解开滑块后用 {@code /taobao/detail} 补采。
     */
    private long detailNeedsHuman;

    /**
     * 因登录态失效被跳过的条目数，重新登录后补采。
     */
    private long detailNeedsLogin;

    /**
     * 中断原因类型，正常结束时为空。
     */
    private String errorType;

    /**
     * 中断原因说明，正常结束时为空。
     */
    private String errorMessage;

    /**
     * 每页的采集情况。
     */
    private List<PaginationResult.PageStat> pages;

    /**
     * 列表项及其详情。
     */
    private List<TaobaoItemWithDetail> items;

    /**
     * 导出结果，未开启导出时为 {@code null}。
     */
    private ExportVO export;
}
