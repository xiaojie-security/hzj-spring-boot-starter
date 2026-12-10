package com.ecommerce.data.domain.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 「列表 + 详情」组合采集请求：一次调用拿到每页列表项，并给每项补一份详情。
 *
 * <p>语义是一对一 —— 列表里每个商品配一份详情，因此没有「每页补几条」这个参数。
 * 只要前 N 条，拿到结果自己截断。</p>
 *
 * <p>命中人机校验时该条详情被跳过并标 {@code detailError=challenge:...}，
 * 列表数据照常返回；人工解开后用 {@code /taobao/detail} 按 itemId 补采即可。</p>
 */
@Data
public class PagesDetailRequest {

    /**
     * 搜索关键词，必填。
     */
    @NotBlank(message = "keyword 不能为空")
    private String keyword;

    /**
     * 起始页（含），从 1 开始。
     */
    @Min(1)
    private int startPage = 1;

    /**
     * 结束页（含）。
     */
    @Min(1)
    private int endPage = 3;

    /**
     * 翻页间隔（毫秒），默认 2 秒。
     */
    @Min(0)
    private long pageIntervalMs = 2000;

    /**
     * 遇到空页是否提前结束，默认 true。
     */
    private boolean stopOnEmptyPage = true;

    /**
     * 出现人机校验时原地等待人工处理的秒数，小于等于 0 表示不等待。
     */
    @Min(0)
    private long humanWaitSeconds = 90;

    /**
     * 是否采集用户评价，默认 false。
     */
    private boolean fetchReviews = false;

    /**
     * 评价条数上限，仅 {@link #fetchReviews} 为 true 时生效。小于等于 0 表示不限（采到页面能滚出来的全部）。
     */
    private int reviewLimit = 20;

    /**
     * 是否采集参数信息页签，默认 false。
     */
    private boolean fetchParams = false;

    /**
     * 是否采集图文详情页签，默认 false。
     */
    private boolean fetchDescImages = false;

    /**
     * 单条详情失败重试次数，默认 0。
     */
    @Min(0)
    private int detailRetries = 0;

    /**
     * 两条详情之间的间隔（毫秒），默认 0。
     */
    @Min(0)
    private long detailIntervalMs = 0;

    /**
     * 命中人机校验时是否停掉本页剩余详情，默认 true：继续采只会连续撞校验。
     */
    private boolean stopOnChallenge = true;

    /**
     * 登录态失效时是否停掉本页剩余详情，默认 true。
     */
    private boolean stopOnLoginRequired = true;

    /**
     * 导出配置，未传时取默认值（不导出）。
     */
    private ExportConfig export = new ExportConfig();
}
