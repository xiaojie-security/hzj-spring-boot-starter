package com.ecommerce.data.domain.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 分页采集列表请求。
 *
 * <p>只采列表，不带详情。要「列表 + 详情」用 {@link PagesDetailRequest}。</p>
 *
 * <p>失败不会抛异常：已采到的数据照常返回，断点写在 {@code nextStartPage} 里，
 * 下次调用把它写回 {@code startPage} 即可续采。</p>
 */
@Data
public class PagesRequest {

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
     * 翻页间隔（毫秒），默认 2 秒，避免高频访问触发风控。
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
     * 导出配置，未传时取默认值（不导出）。
     */
    private ExportConfig export = new ExportConfig();
}
