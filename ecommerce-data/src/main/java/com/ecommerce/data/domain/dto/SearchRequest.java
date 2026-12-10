package com.ecommerce.data.domain.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 单页搜索请求。
 *
 * <p>虽然是「查询」，仍然用 POST + JSON body：本项目所有采集接口统一 POST，
 * 免得前端为一个搜索单独维护一套 query 参数拼装逻辑，也避开了关键词里
 * 空格、{@code +}、中文的编码问题。</p>
 */
@Data
public class SearchRequest {

    /**
     * 搜索关键词，必填。
     */
    @NotBlank(message = "keyword 不能为空")
    private String keyword;

    /**
     * 页码，从 1 开始。
     */
    @Min(1)
    private int pageNo = 1;

    /**
     * 出现人机校验时原地等待人工处理的秒数，小于等于 0 表示不等待、直接失败。
     */
    @Min(0)
    private long humanWaitSeconds = 90;

    /**
     * 导出配置，未传时取默认值（不导出）。
     */
    private ExportConfig export = new ExportConfig();
}
