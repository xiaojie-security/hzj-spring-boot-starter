package com.hzj.ecommerce.core.taobao.export;

import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.export.ExportTable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 淘宝导出表测试。
 *
 * <p>守三件事，都是「出错了也不报错、只是数据悄悄不对」的类型：</p>
 * <ol>
 *     <li><b>列数与取值数一致</b>：错位后的表格看起来仍然"有数据"，比缺列难发现得多；</li>
 *     <li><b>多值拼接约定</b>：结构化段用【】、URL 用 {@code |}，两种拼法不能互相串；</li>
 *     <li><b>详情缺失时整段占位</b>：行不能被截短，否则后面的行整体左移。</li>
 * </ol>
 */
class TaobaoExportsTest {

    @Test
    @DisplayName("列表：一行一个商品，金额保持数值、时间转文本")
    void shouldExportItemRow() {
        TaobaoItem item = TaobaoItem.builder()
                .siteId("taobao")
                .itemId("123")
                .title("洗碗海绵")
                .price(new BigDecimal("9.90"))
                .originalPrice(new BigDecimal("19.90"))
                .salesCount(1234L)
                .shopName("某某旗舰店")
                .location("广东 深圳")
                .tags(List.of("包邮", "天猫", "包邮"))
                .url("https://item.taobao.com/item.htm?id=123")
                .pageNo(2)
                .crawledAt(1_700_000_000_000L)
                .build();

        ExportTable table = TaobaoExports.items(List.of(item));

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.columnCount()).isEqualTo(TaobaoExports.itemColumns().size());
        assertThat(cell(table, 0, "商品ID")).isEqualTo("123");
        // 金额必须是数值：字符串会让 Excel 里无法求和、CSV 里也丢精度
        assertThat(cell(table, 0, "到手价")).isEqualTo(new BigDecimal("9.90"));
        assertThat(cell(table, 0, "销量")).isEqualTo(1234L);
        // 重复标签去重，只留首次出现
        assertThat(cell(table, 0, "标签")).isEqualTo("【包邮】【天猫】");
        assertThat(cell(table, 0, "页码")).isEqualTo(2);
        assertThat(cell(table, 0, "采集时间")).asString().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    @Test
    @DisplayName("列表：空集合只出表头，null 元素被跳过")
    void shouldKeepHeaderWhenNoRows() {
        ExportTable empty = TaobaoExports.items(List.of());

        assertThat(empty.rowCount()).isZero();
        assertThat(empty.columns()).containsExactlyElementsOf(TaobaoExports.itemColumns());
        assertThat(TaobaoExports.items(null).rowCount()).isZero();
    }

    @Test
    @DisplayName("详情：多值字段按【】分段，URL 列表按 | 分隔")
    void shouldExportDetailRowWithSegments() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("品牌", "HUAWEI");
        params.put("型号", "Mate 90 Pro");

        TaobaoDetail detail = TaobaoDetail.builder()
                .siteId("taobao")
                .itemId("9")
                .title("HUAWEI Mate 90 Pro")
                .price(new BigDecimal("6999.00"))
                .freight("顺丰包邮")
                .params(params)
                .specDimensions(List.of(TaobaoDetail.SpecDimension.builder()
                        .pid("1").name("机身颜色")
                        .values(List.of(
                                TaobaoDetail.SpecValue.builder().vid("11").name("亚麻灰").build(),
                                TaobaoDetail.SpecValue.builder().vid("12").name("零度白").build()))
                        .build()))
                .skus(List.of(
                        TaobaoDetail.Sku.builder().skuId("s1").spec("亚麻灰 / 512GB")
                                .price(new BigDecimal("6999")).stock(200L).available(true).build(),
                        TaobaoDetail.Sku.builder().skuId("s2").spec("零度白 / 512GB")
                                .price(new BigDecimal("8499")).stock(0L).available(false).build()))
                // 总库存是解析阶段求和的（TaobaoDetailParserTest 覆盖），导出层只负责搬运
                .totalStock(200L)
                .images(List.of("https://img.alicdn.com/1.jpg", "https://img.alicdn.com/2.jpg"))
                .descImages(List.of("https://img.alicdn.com/d1.jpg"))
                .build();

        ExportTable table = TaobaoExports.detail(detail);

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.columnCount()).isEqualTo(TaobaoExports.detailColumns().size());

        assertThat(cell(table, 0, "规格维度")).isEqualTo("【机身颜色=亚麻灰/零度白】");
        assertThat(cell(table, 0, "规格参数")).isEqualTo("【品牌=HUAWEI】【型号=Mate 90 Pro】");
        assertThat(cell(table, 0, "参数条数")).isEqualTo(2);
        assertThat(cell(table, 0, "SKU数")).isEqualTo(2);
        assertThat(cell(table, 0, "SKU明细"))
                .isEqualTo("【亚麻灰 / 512GB=6999(库存200)】【零度白 / 512GB=8499(库存0)】");
        assertThat(cell(table, 0, "最低价")).isEqualTo(new BigDecimal("6999"));
        assertThat(cell(table, 0, "最高价")).isEqualTo(new BigDecimal("8499"));
        assertThat(cell(table, 0, "在售SKU")).isEqualTo(1L);
        assertThat(cell(table, 0, "总库存")).isEqualTo(200L);
        // URL 用 | 分隔：单个地址时单元格才是纯地址，Excel 才会自动变超链接
        assertThat(cell(table, 0, "图集"))
                .isEqualTo("https://img.alicdn.com/1.jpg | https://img.alicdn.com/2.jpg");
        assertThat(cell(table, 0, "图文详情图")).isEqualTo("https://img.alicdn.com/d1.jpg");
        assertThat(cell(table, 0, "图文详情图数")).isEqualTo(1);
    }

    /**
     * 三个开关关掉时，三列计数必须是 0 / 空，而不是整列消失 —— 列固定，
     * 下游脚本才不用每次改。
     */
    @Test
    @DisplayName("详情：开关全关时参数/评价列留空，列数不变")
    void shouldKeepColumnsWhenExtensionsOff() {
        TaobaoDetail detail = TaobaoDetail.builder().itemId("1").build();

        ExportTable table = TaobaoExports.detail(detail);

        assertThat(table.columnCount()).isEqualTo(TaobaoExports.detailColumns().size());
        assertThat(cell(table, 0, "参数条数")).isEqualTo(0);
        assertThat(cell(table, 0, "评价条数")).isEqualTo(0);
        assertThat(cell(table, 0, "评价数量")).isNull();
        assertThat(cell(table, 0, "规格参数")).isNull();
        assertThat(cell(table, 0, "评价明细")).isNull();
    }

    @Test
    @DisplayName("详情：评价按「日期｜昵称｜正文」拼接，长正文截断")
    void shouldExportReviewsWithSeparator() {
        TaobaoDetail detail = TaobaoDetail.builder()
                .itemId("1")
                .reviewSummary(TaobaoDetail.ReviewSummary.builder()
                        .totalText("1.2万+").total(12_000L).favorableRate("98.0%")
                        .tags(List.of(TaobaoDetail.ReviewTag.builder()
                                .name("使用体验很棒").count(883L).build()))
                        .build())
                .reviews(List.of(
                        TaobaoDetail.Review.builder().nick("爱*虾").date("2026-10-01")
                                .content("出油量少，去油力很强").build(),
                        TaobaoDetail.Review.builder().nick("匿*")
                                .content("a".repeat(200)).build()))
                .build();

        ExportTable table = TaobaoExports.detail(detail);

        assertThat(cell(table, 0, "评价数量")).isEqualTo(12_000L);
        assertThat(cell(table, 0, "评价数量文案")).isEqualTo("1.2万+");
        assertThat(cell(table, 0, "好评率")).isEqualTo("98.0%");
        assertThat(cell(table, 0, "评价标签")).isEqualTo("【使用体验很棒883】");
        assertThat(cell(table, 0, "评价条数")).isEqualTo(2);

        String reviews = (String) cell(table, 0, "评价明细");
        assertThat(reviews).startsWith("【2026-10-01｜爱*虾｜出油量少，去油力很强】【匿*｜");
        // 正文过长要截断：几十条评价的完整正文能顶到 Excel 单元格上限
        assertThat(reviews).hasSizeLessThan(400).endsWith("…】");
    }

    // ------------------------------------------------------------------
    // 组合采集
    // ------------------------------------------------------------------

    @Test
    @DisplayName("组合：列 = 列表 17 + 状态 3 + 详情 37，分段前缀不混")
    void shouldBuildPrefixedColumns() {
        List<String> columns = TaobaoExports.withDetailColumns();

        assertThat(columns).hasSize(TaobaoExports.itemColumns().size() + 3
                + TaobaoExports.detailColumns().size());
        assertThat(columns).startsWith("列表-站点", "列表-商品ID", "列表-标题");
        assertThat(columns).endsWith("详情-链接", "详情-采集时间");
        // 状态三列插在中间：读到它就知道右边 30 多列为什么是空的
        assertThat(columns.indexOf("详情-状态")).isEqualTo(TaobaoExports.itemColumns().size());
        assertThat(columns.indexOf("详情-错误")).isEqualTo(TaobaoExports.itemColumns().size() + 1);
        assertThat(columns.indexOf("详情-耗时")).isEqualTo(TaobaoExports.itemColumns().size() + 2);
        // 同义字段保留两列，靠前缀区分，不在导出层替调用方选值
        assertThat(columns).contains("列表-到手价", "详情-到手价");
    }

    @Test
    @DisplayName("组合：成功/失败/未采集三种状态各占一行，行数不减")
    void shouldKeepRowCountForAllThreeStates() {
        TaobaoItemWithDetail ok = new TaobaoItemWithDetail(item("1"));
        ok.setDetail(TaobaoDetail.builder().itemId("1").title("详情标题").build());
        ok.setDetailCostMillis(1234L);

        TaobaoItemWithDetail failed = new TaobaoItemWithDetail(item("2"));
        failed.setDetailError("challenge: selector:#nc_1_wrapper");

        TaobaoItemWithDetail skipped = new TaobaoItemWithDetail(item("3"));

        ExportTable table = TaobaoExports.withDetails(List.of(ok, failed, skipped));

        assertThat(table.rowCount()).isEqualTo(3);
        assertThat(table.columnCount()).isEqualTo(TaobaoExports.withDetailColumns().size());

        assertThat(cell(table, 0, "详情-状态")).isEqualTo(TaobaoExports.DETAIL_STATUS_OK);
        assertThat(cell(table, 0, "详情-耗时")).isEqualTo(1234L);
        assertThat(cell(table, 0, "详情-标题")).isEqualTo("详情标题");

        assertThat(cell(table, 1, "详情-状态")).isEqualTo(TaobaoExports.DETAIL_STATUS_FAILED);
        assertThat(cell(table, 1, "详情-错误")).isEqualTo("challenge: selector:#nc_1_wrapper");
        assertThat(cell(table, 1, "详情-耗时")).isNull();

        assertThat(cell(table, 2, "详情-状态")).isEqualTo(TaobaoExports.DETAIL_STATUS_SKIPPED);
        assertThat(cell(table, 2, "详情-错误")).isNull();
    }

    /**
     * 详情缺失必须用等量 null 补满，否则该行后面的列会整体左移 ——
     * 表格看起来仍然"有数据"，但每一列都对不上。
     */
    @Test
    @DisplayName("组合：详情缺失时详情段全为 null，列位置不错位")
    void shouldPadNullsWhenDetailMissing() {
        ExportTable table = TaobaoExports.withDetails(List.of(new TaobaoItemWithDetail(item("7"))));

        List<Object> row = table.rows().get(0);
        assertThat(row).hasSize(TaobaoExports.withDetailColumns().size());
        int detailStart = table.columns().indexOf("详情-标题");
        assertThat(row.subList(detailStart, row.size())).allMatch(value -> value == null);
        // 列表段照常输出：详情没采到不代表列表数据无效
        assertThat(cell(table, 0, "列表-商品ID")).isEqualTo("7");
    }

    @Test
    @DisplayName("组合：表名带关键词，避免同名文件互相覆盖")
    void shouldNameTableWithKeyword() {
        assertThat(TaobaoExports.withDetailsOf("蓝牙耳机", List.of()).name()).isEqualTo("商品+详情-蓝牙耳机");
        assertThat(TaobaoExports.withDetailsOf(null, List.of()).name()).isEqualTo("商品列表+详情");
        // Excel sheet 名上限 31 字符，长关键词要截断
        assertThat(TaobaoExports.withDetailsOf("一".repeat(50), List.of()).name())
                .hasSizeLessThanOrEqualTo(31);
    }

    private static TaobaoItem item(String itemId) {
        return TaobaoItem.builder()
                .itemId(itemId)
                .title("商品" + itemId)
                .price(new BigDecimal("9.90"))
                .url("https://item.taobao.com/item.htm?id=" + itemId)
                .build();
    }

    private static Object cell(ExportTable table, int rowIndex, String column) {
        int index = table.columns().indexOf(column);
        assertThat(index).as("列 %s 应存在", column).isGreaterThanOrEqualTo(0);
        return table.cell(rowIndex, index);
    }
}
