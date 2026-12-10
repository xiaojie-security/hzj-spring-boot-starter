package com.ecommerce.data.domain.dto;

import lombok.Data;

/**
 * 导出配置：每个采集请求都带一份。
 *
 * <p><b>为什么做成对象而不是三个平铺字段</b>：采集接口已经有十几个开关，
 * 再加 {@code exportPath} / {@code exportFormat} / {@code exportEnabled} 三条，
 * 请求体里会出现一堆同前缀字段。收成一个子对象后，前端可以复用一个组件，
 * 后端也可以在 {@link ExportConfig} 上统一加校验与默认值。</p>
 *
 * <p>默认不导出：单机版多数调用只要数据，落盘是显式动作。</p>
 */
@Data
public class ExportConfig {

    /**
     * 是否导出，默认 false。
     */
    private boolean enabled = false;

    /**
     * 导出格式，可传枚举名（{@code EXCEL} / {@code CSV} / {@code JSON}）
     * 或扩展名（{@code xlsx} / {@code csv} / {@code json}），默认 {@code EXCEL}。
     *
     * <p>用字符串而不是枚举接收，是为了让前端可以直接传 {@code xlsx} 这种
     * 扩展名 —— 那是它本来就有的值，不必再维护一张枚举名对照表。</p>
     */
    private String format = "EXCEL";

    /**
     * 导出目录或文件路径，为空时写桌面。
     *
     * <p>传目录时自动拼「表名.xlsx」；传带扩展名的完整路径时按该路径写。</p>
     */
    private String path;
}
