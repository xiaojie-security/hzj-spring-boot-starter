package com.hzj.ecommerce.export.impl;

import com.alibaba.excel.EasyExcel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.ecommerce.export.ExportTable;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 三种格式策略的行为：BOM、转义、数值类型、结构。
 */
class ExportStrategiesTest {

    private static final List<String> COLUMNS = List.of("名称", "价格", "备注");

    private static ExportTable table() {
        return ExportTable.of("测试表", COLUMNS, List.of(
                Arrays.<Object>asList("a,b", new BigDecimal("6999.00"), null),
                Arrays.<Object>asList("带\"引号\"", new BigDecimal("1E+3"), "第一行\n第二行")));
    }

    // ------------------------------------------------------------------
    // CSV
    // ------------------------------------------------------------------

    @Test
    void csvShouldStartWithUtf8Bom() {
        byte[] bytes = new CsvExport().encode(table());

        assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
    }

    @Test
    void csvShouldQuoteDelimiterQuoteAndNewline() {
        String text = new String(new CsvExport().encode(table()), StandardCharsets.UTF_8);

        assertThat(text).startsWith("\uFEFF名称,价格,备注\r\n");
        // 含逗号 → 整体加引号
        assertThat(text).contains("\"a,b\",6999.00,");
        // 含引号 → 引号翻倍
        assertThat(text).contains("\"带\"\"引号\"\"\",1000,");
        // 含换行 → 保持在同一单元格内，字段被引号包裹
        assertThat(text).contains("\"第一行\n第二行\"");
    }

    @Test
    void csvShouldAvoidScientificNotation() {
        String text = new String(new CsvExport().encode(table()), StandardCharsets.UTF_8);

        assertThat(text).contains("6999.00");
        assertThat(text).contains("1000");
        assertThat(text).doesNotContain("E+3").doesNotContain("6.999");
    }

    @Test
    void csvShouldWriteHeaderOnlyForEmptyTable() {
        String text = new String(
                new CsvExport().encode(ExportTable.empty("空", COLUMNS)), StandardCharsets.UTF_8);

        assertThat(text).isEqualTo("\uFEFF名称,价格,备注\r\n");
    }

    @Test
    void csvShouldUseDeclaredExtension() {
        CsvExport export = new CsvExport();

        assertThat(export.fileName("商品列表")).isEqualTo("商品列表.csv");
        assertThat(export.fileName(null)).isEqualTo("export.csv");
    }

    // ------------------------------------------------------------------
    // JSON
    // ------------------------------------------------------------------

    @Test
    void jsonShouldKeepColumnsAndRowOrder() throws Exception {
        byte[] bytes = new JsonExport().encode(table());

        JsonNode root = new ObjectMapper().readTree(bytes);
        assertThat(root.get("name").asText()).isEqualTo("测试表");
        assertThat(root.get("columns")).hasSize(3);
        assertThat(root.get("columns").get(0).asText()).isEqualTo("名称");
        assertThat(root.get("rows")).hasSize(2);
        assertThat(root.get("rows").get(0).get(0).asText()).isEqualTo("a,b");
        assertThat(root.get("rows").get(0).get(2).isNull()).isTrue();
    }

    @Test
    void jsonShouldWriteDecimalAsPlainNumber() {
        String text = new String(new JsonExport().encode(table()), StandardCharsets.UTF_8);

        assertThat(text).contains("6999.00");
        assertThat(text).doesNotContain("6.999E+3");
    }

    @Test
    void jsonShouldEmitEmptyRowsArray() throws Exception {
        JsonNode root = new ObjectMapper().readTree(
                new JsonExport().encode(ExportTable.empty("空", COLUMNS)));

        assertThat(root.get("rows")).isEmpty();
        assertThat(root.get("columns")).hasSize(3);
    }

    // ------------------------------------------------------------------
    // Excel
    // ------------------------------------------------------------------

    @Test
    void excelShouldProduceZipContainer() {
        byte[] bytes = new ExcelExport().encode(table());

        // .xlsx 本质是 zip，前两字节固定为 PK
        assertThat(bytes).isNotEmpty();
        assertThat(bytes[0]).isEqualTo((byte) 'P');
        assertThat(bytes[1]).isEqualTo((byte) 'K');
    }

    @Test
    void excelShouldBeReadableBack() {
        byte[] bytes = new ExcelExport().encode(table());

        List<Map<Integer, String>> rows = EasyExcel.read(new ByteArrayInputStream(bytes))
                .sheet()
                .headRowNumber(1)
                .doReadSync();

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get(0)).isEqualTo("a,b");
        assertThat(rows.get(1).get(0)).isEqualTo("带\"引号\"");
    }

    @Test
    void excelShouldTolerateIllegalSheetName() {
        ExportTable table = ExportTable.of("商品/列表:[2026]", COLUMNS, List.of());

        byte[] bytes = new ExcelExport().encode(table);

        assertThat(bytes).isNotEmpty();
    }

    @Test
    void excelShouldTruncateOverlongSheetName() {
        String longName = "很长的表名".repeat(10);

        byte[] bytes = new ExcelExport().encode(ExportTable.of(longName, COLUMNS, List.of()));

        assertThat(bytes).isNotEmpty();
    }

    @Test
    void excelShouldUseDeclaredExtension() {
        assertThat(new ExcelExport().fileName("商品")).isEqualTo("商品.xlsx");
    }
}
