package com.hzj.test.dto;

import com.hzj.ecommerce.core.taobao.adapter.TaobaoDetailOptions;
import lombok.Data;

/**
 * 「分页 + 逐项详情」组合采集请求体。
 *
 * <p>参数拆成 query string 时有三个实际问题：详情模式一开，参数就有十来个，
 * {@code keyword} 里的空格、{@code +}、中文需要逐层编码；{@code cdpEndpoint}、
 * {@code exportDir} 这类值带 {@code ://} 与 Windows 反斜杠，塞进 URL 容易出错；
 * 而且每加一个开关都要改动接口签名。改用 JSON body 后这些问题一并消失，
 * 字段不传即取默认值（Jackson 只覆盖请求体里出现的字段）。</p>
 *
 * <p><b>默认值刻意保守</b>：只补前 {@value TaobaoDetailOptions#DEFAULT_MAX_PER_PAGE}
 * 条详情、不采图文详情。详情页单条实测 ≈9 秒，44 条/页就是 6 分钟以上，
 * 全量补采会把一次 HTTP 请求拖到几小时。</p>
 */
@Data
public class PagesDetailRequest {

    /**
     * 未指定人工等待时长时的默认值：90 秒，够拖一次滑块。
     */
    private static final long DEFAULT_HUMAN_WAIT_SECONDS = 90;

    /**
     * 未指定页间隔时的默认值：2 秒，避免高频访问。
     */
    private static final long DEFAULT_PAGE_INTERVAL_MILLIS = 2000;

    /**
     * 搜索关键词，必填。
     */
    private String keyword;

    /**
     * 起始页（含），默认 1。
     */
    private int startPage = 1;

    /**
     * 最终页（含），默认 2。
     *
     * <p>默认值比 {@code /pages} 保守：开了详情之后每页耗时按分钟计。</p>
     */
    private int endPage = 2;

    /**
     * 翻页间隔毫秒，默认 2000。
     */
    private long pageIntervalMs = DEFAULT_PAGE_INTERVAL_MILLIS;

    /**
     * 遇到空页是否提前结束，默认 true。
     */
    private boolean stopOnEmptyPage = true;

    /**
     * 每页补采几条详情，{@code 0} 表示不限额，默认
     * {@value TaobaoDetailOptions#DEFAULT_MAX_PER_PAGE}。
     */
    private int maxDetailPerPage = TaobaoDetailOptions.DEFAULT_MAX_PER_PAGE;

    /**
     * 整轮详情总量闸门，{@code 0} 表示不限额，默认 0。
     */
    private int maxDetailTotal = 0;

    /**
     * 是否采集图文详情（descImages），默认 false。
     *
     * <p>开启后每条再多等一次描述区渲染（≈6 秒），批量场景慎用。</p>
     */
    private boolean fetchDescImages = false;

    /**
     * 单条详情的重试次数，只对非校验、非登录失效的偶发失败生效，默认 0。
     */
    private int detailRetries = 0;

    /**
     * 命中人机校验时是否停掉本页剩余详情，默认 true。
     *
     * <p>逐条硬等人工会雪崩，停掉后按 itemId 事后补采更可控。</p>
     */
    private boolean stopOnChallenge = true;

    /**
     * 登录态失效时是否停掉本页剩余详情，默认 true。
     */
    private boolean stopOnLoginRequired = true;

    /**
     * 两条详情之间的间隔毫秒，{@code 0} 表示不等待，默认 0。
     */
    private long detailIntervalMs = 0;

    /**
     * 出现人机校验时等待人工处理的秒数；小于等于 0 表示不等待，默认 90。
     */
    private long humanWaitSeconds = DEFAULT_HUMAN_WAIT_SECONDS;

    /**
     * 本次任务要接管的 CDP 端点，例如 {@code http://127.0.0.1:9222}；为空表示不接管。
     */
    private String cdpEndpoint;

    /**
     * 是否把「列表 + 详情」导出成 Excel，默认 false。
     *
     * <p>开启后响应体里多出 {@code exportFile} / {@code exportRows}，
     * 采集结果本身照常返回——导出失败不会让一次成功的采集变成失败响应。</p>
     */
    private boolean exportPath;

    /**
     * 导出目录或文件路径，为空时写到桌面。
     *
     * <p>传目录时由 {@code ExportManager} 自动拼上「表名.xlsx」，
     * 表名形如 {@code 商品+详情-机械键盘}。</p>
     */
    private String exportDir;
}
