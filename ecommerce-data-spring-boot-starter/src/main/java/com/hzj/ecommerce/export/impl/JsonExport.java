package com.hzj.ecommerce.export.impl;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.ecommerce.export.Export;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportTable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON 导出策略：把二维表原样输出为 {@code {name, columns, rows}}。
 *
 * <p>刻意<b>不</b>把每行转成 {@code {"列名": 值}} 的对象：中文列名做 key 既不利于程序消费，
 * 又会因为重名列互相覆盖。数组 + 列头是信息量相同但更稳的表示。</p>
 *
 * <p>金额开启 {@code WRITE_BIGDECIMAL_AS_PLAIN}，输出 {@code 6999.00} 而不是 {@code 6.999E+3}。</p>
 *
 * <p>使用自建 {@link ObjectMapper} 而非注入 Spring 的那个：导出的值只有 String / Number / null，
 * 不需要容器的日期格式与模块配置，独立实例让本策略可以被直接 {@code new} 出来做单元测试。</p>
 */
public class JsonExport implements Export {

    private final ObjectMapper objectMapper;

    public JsonExport() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.getFactory().configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);
    }

    @Override
    public ExportFormat format() {
        return ExportFormat.JSON;
    }

    @Override
    public byte[] encode(ExportTable table) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("name", table.name());
        root.put("columns", table.columns());
        root.put("rows", table.rows());
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 导出失败：" + table.name(), e);
        }
    }
}
