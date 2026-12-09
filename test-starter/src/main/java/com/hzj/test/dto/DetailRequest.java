package com.hzj.test.dto;

import lombok.Data;

/**
 * 详情采集请求体。
 *
 * <p>详情页地址是从别处整条复制过来的，通常带着好几个 {@code &}（埋点、推广参数）。
 * 这类地址一旦放进 query string，{@code &} 会被当成参数分隔符，后面的 {@code id}
 * 直接丢失；天猫对没有 id 的详情页返回 {@code 204 No Content}，浏览器层面表现为
 * {@code net::ERR_ABORTED}，几乎看不出根因。</p>
 *
 * <p>放进 JSON body 后，{@code &}、{@code ?}、{@code =}、中文、Windows 路径的反斜杠
 * 都是普通字符，不需要任何编码，也不受代理的 URL 长度限制。</p>
 */
@Data
public class DetailRequest {

    /**
     * 未指定等待时长时的默认值：90 秒，够拖一次滑块。
     */
    private static final long DEFAULT_HUMAN_WAIT_SECONDS = 90;

    /**
     * 详情页完整地址，与 {@link #itemId} 二选一。
     *
     * <p>必须包含 {@code id=数字}，否则会在入口被拒绝——没有 id 的地址天猫返回 204，
     * 排错成本远高于入口校验。</p>
     */
    private String url;

    /**
     * 商品 id（纯数字），优先级高于 {@link #url}。
     *
     * <p>推荐用法：商品 id 才是详情页的真实主键，那些推广参数对采集没有任何意义。</p>
     */
    private String itemId;

    /**
     * 出现人机校验时等待人工处理的秒数；小于等于 0 表示不等待，直接抛异常。
     *
     * <p>不传该字段时按 90 处理——Jackson 只覆盖请求体里出现的字段，
     * 所以这里的初始值就是默认值，无需额外判空。</p>
     */
    private long humanWaitSeconds = DEFAULT_HUMAN_WAIT_SECONDS;

    /**
     * 本次任务要接管的 CDP 端点，例如 {@code http://127.0.0.1:19223}；为空表示不接管。
     */
    private String cdpEndpoint;

    /**
     * 是否采集用户评价（总数 / 好评率 / 标签 / 正文），默认 false。
     *
     * <p>评价区要滚动加载，单条约 +2~4 秒。这是验证三个扩展区域最方便的地方：
     * 一条详情就能看出开关是否真的生效、代价多少。</p>
     */
    private boolean fetchReviews = false;

    /**
     * 评价正文最多采几条，小于等于 0 表示不限；只在 {@link #fetchReviews} 打开时生效。
     */
    private int reviewLimit = 20;

    /**
     * 是否采集「参数信息」页签，默认 false（约 +1~2 秒）。
     */
    private boolean fetchParams = false;

    /**
     * 是否采集图文详情长图，默认 false（固定 +6 秒以上）。
     */
    private boolean fetchDescImages = false;

    /**
     * 是否把这条详情导出成 Excel。
     *
     * <p>开启后响应从「商品详情」变成「详情 + 导出结果」的包裹结构，
     * 因为导出有可能失败，而已经采到的数据不该跟着丢。</p>
     */
    private boolean exportPath;

    /**
     * 导出目录或文件路径，为空时写到桌面。
     *
     * <p>传目录时由 {@code ExportManager} 自动拼上「商品详情.xlsx」。</p>
     */
    private String exportDir;
}
