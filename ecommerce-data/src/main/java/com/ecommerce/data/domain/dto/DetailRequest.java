package com.ecommerce.data.domain.dto;

import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 商品详情采集请求。
 *
 * <p>{@code url} 与 {@code itemId} 二选一：给了 {@code itemId} 就按它拼地址，
 * 否则校验 {@code url} 里确实带着商品 id。两个都不给、或 url 里没有 id，
 * 都在进浏览器之前失败 —— 天猫对缺 id 的详情页返回 {@code 204 No Content}，
 * Chromium 把主文档 204 视为导航取消，Playwright 侧只看到 {@code net::ERR_ABORTED}，
 * 从那个报错反推「参数丢了」的成本极高。</p>
 *
 * <p><b>为什么是 POST + JSON body</b>：详情页地址通常是从浏览器整条复制的，
 * 带一堆埋点与推广参数，{@code &} 放进 query string 会被当成参数分隔符，
 * 后面的 {@code id} 直接丢失。搬进 body 后这些都是普通字符。</p>
 */
@Data
public class DetailRequest {

    /**
     * 商品详情页地址，可为空（为空时用 {@link #itemId} 拼）。
     */
    private String url;

    /**
     * 商品 id，可为空（与 {@link #url} 二选一，同时给出时以本字段为准）。
     */
    private String itemId;

    /**
     * 出现人机校验时原地等待人工处理的秒数，小于等于 0 表示不等待、直接失败。
     */
    @Min(0)
    private long humanWaitSeconds = 90;

    /**
     * 是否采集用户评价（总数 / 好评率 / 标签 / 正文），默认 false，开启后约 +2~4 秒。
     */
    private boolean fetchReviews = false;

    /**
     * 评价条数上限，仅 {@link #fetchReviews} 为 true 时生效。小于等于 0 表示不限（采到页面能滚出来的全部）。
     */
    private int reviewLimit = 20;

    /**
     * 是否采集参数信息页签，默认 false，开启后约 +1~2 秒。
     */
    private boolean fetchParams = false;

    /**
     * 是否采集图文详情页签，默认 false，开启后固定 +6 秒以上。
     */
    private boolean fetchDescImages = false;

    /**
     * 导出配置，未传时取默认值（不导出）。
     */
    private ExportConfig export = new ExportConfig();
}
