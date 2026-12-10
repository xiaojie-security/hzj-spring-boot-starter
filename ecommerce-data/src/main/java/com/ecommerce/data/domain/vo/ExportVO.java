package com.ecommerce.data.domain.vo;

import lombok.Builder;
import lombok.Data;

/**
 * 导出结果。
 *
 * <p>未开启导出时整个字段为 {@code null}，前端据此判断「要不要显示下载入口」；
 * 开了但失败时 {@code file} 为空、{@code error} 有值 —— 采集数据照常返回，
 * 导出只是附加动作，不该让一次成功的采集变成失败响应。</p>
 */
@Data
@Builder
public class ExportVO {

    /**
     * 落盘后的文件绝对路径，失败时为空。
     */
    private String file;

    /**
     * 导出行数，失败时为 0。
     */
    private int rows;

    /**
     * 实际使用的格式名，例如 {@code EXCEL}。
     */
    private String format;

    /**
     * 失败原因，成功时为空。
     */
    private String error;
}
