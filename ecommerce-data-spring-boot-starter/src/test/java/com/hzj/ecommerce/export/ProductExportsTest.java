package com.hzj.ecommerce.export;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductPage;
import com.hzj.ecommerce.domain.entity.ProductWithDetail;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商品模型到二维表的映射：列数、空值、集合压平、SKU 聚合。
 */
class ProductExportsTest {

    @Test
    void itemsShouldMapEveryFieldInDeclaredOrder() {
        ProductItem item = ProductItem.builder()
                .siteId("taobao")
                .siteName("淘宝")
                .itemId("1080830820725")
                .title("HUAWEI Mate 90 Pro")
                .url("https://item.taobao.com/item.htm?id=1080830820725")
                .imageUrl("https://img.alicdn.com/main.jpg")
                .price(new BigDecimal("6999.00"))
                .originalPrice(new BigDecimal("7999.00"))
                .salesCount(12000L)
                .salesCountText("月销 1.2万+")
                .shopName("华为官方旗舰店")
                .location("上海")
                .brand("华为")
                .category("手机")
                .tags(List.of("包邮", "自营", "包邮"))
                .pageNo(2)
                .crawledAt(1_765_353_600_000L)
                .build();

        ExportTable table = ProductExports.items(List.of(item));

        assertThat(table.name()).isEqualTo("商品列表");
        assertThat(table.columnCount()).isEqualTo(ProductExports.itemColumns().size());
        assertThat(table.rowCount()).isEqualTo(1);

        assertThat(table.cell(0, 0)).isEqualTo("taobao");
        assertThat(table.cell(0, 1)).isEqualTo("1080830820725");
        assertThat(table.cell(0, 2)).isEqualTo("HUAWEI Mate 90 Pro");
        // 金额保留 BigDecimal，不预先转字符串
        assertThat(table.cell(0, 3)).isEqualTo(new BigDecimal("6999.00"));
        assertThat(table.cell(0, 6)).isEqualTo(12000L);
        // 标签去重后按分隔符压平
        assertThat(table.cell(0, 12)).isEqualTo("【包邮】【自营】");
        assertThat(table.cell(0, 15)).isEqualTo(2);
        // 采集时间在这一层就格式化成可读文本
        assertThat(table.cell(0, 16)).asString()
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    @Test
    void itemsShouldKeepBlanksAsNull() {
        ProductItem item = ProductItem.builder().title("只有标题").siteId("taobao").build();

        ExportTable table = ProductExports.items(List.of(item));

        assertThat(table.cell(0, 1)).isNull();
        assertThat(table.cell(0, 3)).isNull();
        assertThat(table.cell(0, 12)).isNull();
        assertThat(table.cell(0, 16)).isNull();
        // 空字符串与空白串都归一为 null
        assertThat(ProductExports.items(List.of(
                ProductItem.builder().title("  ").build())).cell(0, 2)).isNull();
    }

    @Test
    void itemsShouldHandleNullAndEmptyCollections() {
        assertThat(ProductExports.items((List<ProductItem>) null).rowCount()).isZero();
        assertThat(ProductExports.items(List.of()).rowCount()).isZero();
        assertThat(ProductExports.items("自定义", null).name()).isEqualTo("自定义");
    }

    @Test
    void itemsShouldSkipNullElements() {
        ProductItem item = ProductItem.builder().title("有效").build();

        ExportTable table = ProductExports.items(java.util.Arrays.asList(null, item));

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.cell(0, 2)).isEqualTo("有效");
    }

    @Test
    void pageShouldCarryKeywordAndPageNoInTableName() {
        ProductPage page = ProductPage.of("taobao", "淘宝", "降噪耳机", 3, List.of(
                ProductItem.builder().title("耳机 A").siteId("taobao").build()));

        ExportTable table = ProductExports.page(page);

        assertThat(table.name()).isEqualTo("商品列表-降噪耳机-第3页");
        assertThat(table.rowCount()).isEqualTo(1);
    }

    @Test
    void pageShouldFallBackWhenKeywordMissing() {
        ProductPage page = ProductPage.of("taobao", "淘宝", null, 1, List.of());

        assertThat(ProductExports.page(page).name()).isEqualTo("商品列表-第1页");
        assertThat(ProductExports.page(null).rowCount()).isZero();
    }

    @Test
    void pageShouldTruncateLongKeyword() {
        ProductPage page = ProductPage.of("taobao", "淘宝", "超".repeat(40), 1, List.of());

        assertThat(ProductExports.page(page).name().length()).isLessThan(40);
    }

    @Test
    void detailShouldAggregateSkuAndFlattenCollections() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("品牌", "华为");
        attributes.put("型号", "Mate 90 Pro");
        attributes.put("空值", "  ");

        ProductDetail detail = ProductDetail.builder()
                .siteId("taobao")
                .itemId("1080830820725")
                .title("HUAWEI Mate 90 Pro")
                .subTitle("麒麟 9035")
                .price(new BigDecimal("6999.00"))
                .shopName("华为官方旗舰店")
                .images(List.of("https://img/1.jpg", "https://img/2.jpg", "https://img/1.jpg"))
                .attributes(attributes)
                .skus(List.of(
                        ProductDetail.Sku.builder().spec("黑色/128G")
                                .price(new BigDecimal("6999.00")).available(true).build(),
                        ProductDetail.Sku.builder().spec("黑色/256G")
                                .price(new BigDecimal("7999.00")).available(false).build(),
                        ProductDetail.Sku.builder().spec("白色/512G")
                                .price(new BigDecimal("8999.00")).build()))
                .build();

        ExportTable table = ProductExports.details(List.of(detail));

        assertThat(table.name()).isEqualTo("商品详情");
        assertThat(table.columnCount()).isEqualTo(ProductExports.detailColumns().size());
        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.cell(0, 3)).isEqualTo("麒麟 9035");
        // 图集去重
        assertThat(cell(table, "图集")).isEqualTo("https://img/1.jpg | https://img/2.jpg");
        // 规格参数丢掉空值后压平
        assertThat(cell(table, "规格参数")).isEqualTo("【品牌=华为】【型号=Mate 90 Pro】");
        assertThat(cell(table, "SKU数")).isEqualTo(3);
        assertThat(cell(table, "最低价")).isEqualTo(new BigDecimal("6999.00"));
        assertThat(cell(table, "最高价")).isEqualTo(new BigDecimal("8999.00"));
        // available 为 null 视为不可售，只有第一条可售
        assertThat(cell(table, "在售SKU")).isEqualTo(1L);
    }

    @Test
    void detailShouldHandleEmptySkuAndNullDetail() {
        ProductDetail detail = ProductDetail.builder().title("无规格").build();

        ExportTable table = ProductExports.detail(detail);

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(cell(table, "SKU数")).isEqualTo(0);
        assertThat(cell(table, "最低价")).isNull();
        assertThat(cell(table, "最高价")).isNull();
        assertThat(cell(table, "SKU明细")).isNull();
        assertThat(cell(table, "评价数量")).isNull();
        assertThat(cell(table, "图文详情图数")).isEqualTo(0);

        assertThat(ProductExports.detail(null).rowCount()).isZero();
        assertThat(ProductExports.details((List<ProductDetail>) null).rowCount()).isZero();
    }

    @Test
    void detailShouldExportSpecSkuReviewAndDesc() {
        ProductDetail detail = ProductDetail.builder()
                .title("小米手环 11")
                .freight("顺丰包邮")
                .totalStock(234L)
                .reviewCount(4000L)
                .reviewCountText("4000+")
                .favorableRate("近3个月好评率高达98.0%")
                .specDimensions(List.of(
                        ProductDetail.SpecDimension.builder().name("机身颜色")
                                .values(List.of(
                                        ProductDetail.SpecValue.builder().name("亚麻灰").build(),
                                        ProductDetail.SpecValue.builder().name("零度白").build()))
                                .build(),
                        ProductDetail.SpecDimension.builder().name("存储容量")
                                .values(List.of(ProductDetail.SpecValue.builder().name("12GB+512GB").build()))
                                .build()))
                .skus(List.of(
                        ProductDetail.Sku.builder().spec("亚麻灰 / 512GB")
                                .price(new BigDecimal("6999.00")).stock(200L).available(true).build(),
                        ProductDetail.Sku.builder().spec("零度白 / 512GB")
                                .price(new BigDecimal("6999.00")).available(false).build()))
                .reviewTags(List.of(
                        ProductDetail.ReviewTag.builder().name("使用体验很棒").count(883L).build()))
                .shopScores(List.of(
                        ProductDetail.ShopScore.builder().title("物流服务").score("4.9").build()))
                .descImages(List.of("https://img/desc-1.jpg", "https://img/desc-2.jpg"))
                .videos(List.of("https://video/1.mp4"))
                .build();

        ExportTable table = ProductExports.detail(detail);

        assertThat(cell(table, "规格维度"))
                .isEqualTo("【机身颜色=亚麻灰/零度白】【存储容量=12GB+512GB】");
        assertThat(cell(table, "SKU明细"))
                .isEqualTo("【亚麻灰 / 512GB=6999.00(库存200)】【零度白 / 512GB=6999.00(无货)】");
        assertThat(cell(table, "评价数量")).isEqualTo(4000L);
        assertThat(cell(table, "评价数量文案")).isEqualTo("4000+");
        assertThat(cell(table, "好评率")).isEqualTo("近3个月好评率高达98.0%");
        assertThat(cell(table, "评价标签")).isEqualTo("【使用体验很棒883】");
        assertThat(cell(table, "店铺评分")).isEqualTo("【物流服务=4.9】");
        assertThat(cell(table, "运费")).isEqualTo("顺丰包邮");
        assertThat(cell(table, "总库存")).isEqualTo(234L);
        assertThat(cell(table, "图文详情图数")).isEqualTo(2);
        assertThat(cell(table, "图文详情图")).isEqualTo("https://img/desc-1.jpg | https://img/desc-2.jpg");
        assertThat(cell(table, "视频")).isEqualTo("https://video/1.mp4");
    }

    @Test
    void withDetailsShouldPrefixBothBlocksAndKeepColumnsUnique() {
        List<String> columns = ProductExports.withDetailColumns();

        // 前缀就是归属声明：不带前缀的列等于没说清自己从哪来
        assertThat(columns).doesNotHaveDuplicates();
        assertThat(columns).startsWith("列表-站点");
        assertThat(columns).endsWith("详情-采集时间");

        List<String> expected = new ArrayList<>();
        ProductExports.itemColumns().forEach(column -> expected.add("列表-" + column));
        expected.addAll(List.of("详情-状态", "详情-错误", "详情-耗时"));
        ProductExports.detailColumns().forEach(column -> expected.add("详情-" + column));
        // 两段必须严格按原列顺序整体平移，顺序一变导出表就和旧文件对不上
        assertThat(columns).containsExactlyElementsOf(expected);
    }

    @Test
    void withDetailsShouldKeepListAndDetailValuesInOwnColumns() {
        ProductItem item = ProductItem.builder()
                .siteId("taobao").itemId("1").title("列表标题")
                .price(new BigDecimal("6999.00")).shopName("列表店铺").pageNo(2).build();
        ProductDetail detail = ProductDetail.builder()
                .siteId("taobao").itemId("1").title("详情标题")
                .price(new BigDecimal("6899.00")).shopName("详情店铺").build();

        ExportTable table = ProductExports.withDetails(List.of(ProductWithDetail.builder()
                .item(item).detail(detail).detailCostMillis(9123L).build()));

        assertThat(table.name()).isEqualTo("商品列表+详情");
        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.columnCount()).isEqualTo(ProductExports.withDetailColumns().size());

        // 同名关键字段各占一列：列表价是活动价，详情价是 SKU 起始价，不该互相覆盖
        assertThat(cell(table, "列表-标题")).isEqualTo("列表标题");
        assertThat(cell(table, "详情-标题")).isEqualTo("详情标题");
        assertThat(cell(table, "列表-到手价")).isEqualTo(new BigDecimal("6999.00"));
        assertThat(cell(table, "详情-到手价")).isEqualTo(new BigDecimal("6899.00"));
        assertThat(cell(table, "列表-店铺")).isEqualTo("列表店铺");
        // 页码只有列表侧有，详情段对应位置留空
        assertThat(cell(table, "列表-页码")).isEqualTo(2);
        assertThat(cell(table, "详情-状态")).isEqualTo(ProductExports.DETAIL_STATUS_OK);
        assertThat(cell(table, "详情-错误")).isNull();
        assertThat(cell(table, "详情-耗时")).isEqualTo(9123L);
    }

    @Test
    void withDetailsShouldMarkStatusAndLeaveDetailBlockBlank() {
        ProductItem item = ProductItem.builder().itemId("1").title("只有列表").build();

        ExportTable table = ProductExports.withDetails(List.of(
                new ProductWithDetail(item),
                ProductWithDetail.builder().item(item)
                        .detailError("challenge: 滑块").detailCostMillis(1200L).build(),
                ProductWithDetail.builder().item(item)
                        .detail(ProductDetail.builder().title("有详情").build()).build()));

        // 行数必须等于采集条数：失败的、没采的都要在表里，否则统计会失真
        assertThat(table.rowCount()).isEqualTo(3);
        assertThat(cell(table, "详情-状态")).isEqualTo(ProductExports.DETAIL_STATUS_SKIPPED);
        assertThat(cell(table, 1, "详情-状态")).isEqualTo(ProductExports.DETAIL_STATUS_FAILED);
        assertThat(cell(table, 1, "详情-错误")).isEqualTo("challenge: 滑块");
        assertThat(cell(table, 2, "详情-状态")).isEqualTo(ProductExports.DETAIL_STATUS_OK);
        assertThat(cell(table, 2, "详情-标题")).isEqualTo("有详情");

        // 前两行详情段整段为空，但列数不变（截短会让表格整体左移）
        List<String> columns = table.columns();
        int firstDetailColumn = columns.indexOf("详情-状态") + 3;
        for (int row = 0; row < 2; row++) {
            assertThat(cell(table, row, "列表-标题")).isEqualTo("只有列表");
            for (int col = firstDetailColumn; col < columns.size(); col++) {
                assertThat(table.cell(row, col))
                        .as("第 %d 行「%s」应为空", row, columns.get(col)).isNull();
            }
        }
    }

    @Test
    void withDetailsShouldHandleNullAndEmptyCollections() {
        ExportTable empty = ProductExports.withDetails((List<ProductWithDetail>) null);

        assertThat(empty.rowCount()).isZero();
        assertThat(empty.columns()).isEqualTo(ProductExports.withDetailColumns());
        assertThat(ProductExports.withDetails(List.of()).rowCount()).isZero();
        // 列表里的 null 元素跳过，不占行
        assertThat(ProductExports.withDetails(Arrays.asList(null, null)).rowCount()).isZero();
    }

    @Test
    void withDetailsOfShouldCarryKeywordInTableName() {
        assertThat(ProductExports.withDetailsOf("机械键盘", List.of()).name())
                .isEqualTo("商品+详情-机械键盘");
        assertThat(ProductExports.withDetailsOf("  ", List.of()).name())
                .isEqualTo("商品列表+详情");

        // Excel sheet 名限 31 字符，前缀 5 个字 + 截断 20 个字
        String longName = ProductExports.withDetailsOf("超".repeat(30), List.of()).name();
        assertThat(longName).isEqualTo("商品+详情-" + "超".repeat(20));
        assertThat(longName.length()).isLessThanOrEqualTo(31);
    }

    @Test
    void shouldWrapStructuredSegmentsButKeepUrlListsPlain() {
        ProductDetail detail = ProductDetail.builder()
                .title("两种拼法")
                .tags(List.of("包邮", "自营", "包邮"))
                .images(List.of("https://img/1.jpg", "https://img/2.jpg"))
                .videos(List.of("https://video/1.mp4"))
                .build();

        ExportTable table = ProductExports.detail(detail);

        // 结构化段：去重 + 【】包裹
        assertThat(cell(table, "标签")).isEqualTo("【包邮】【自营】");
        // URL 列表仍用 | 分隔
        assertThat(cell(table, "图集")).isEqualTo("https://img/1.jpg | https://img/2.jpg");
        // 单个 URL 必须是纯地址，带上括号 Excel 就不再识别成可点击链接
        assertThat(cell(table, "视频")).isEqualTo("https://video/1.mp4");
    }

    @Test
    void segmentsShouldStayUnambiguousWhenValueContainsSeparator() {
        // 值里出现 "|" 也不影响边界：段自带起止，不用靠分隔符猜
        ProductDetail detail = ProductDetail.builder()
                .tags(List.of("满300减|50", "包邮"))
                .build();

        assertThat(cell(ProductExports.detail(detail), "标签"))
                .isEqualTo("【满300减|50】【包邮】");
    }

    @Test
    void shouldExposeColumnNamesForFrontend() {
        assertThat(ProductExports.itemColumns()).contains("商品ID", "到手价", "采集时间");
        assertThat(ProductExports.detailColumns()).contains("SKU数", "规格参数", "图集");
        assertThat(ProductExports.withDetailColumns()).contains("列表-商品ID", "详情-SKU数");
    }

    /**
     * 按列名取单元格：列顺序随导出需求变化，按下标断言会让每次加列都误报失败。
     */
    private static Object cell(ExportTable table, String column) {
        return cell(table, 0, column);
    }

    /**
     * 按「行 + 列名」取单元格。
     */
    private static Object cell(ExportTable table, int row, String column) {
        int index = table.columns().indexOf(column);
        assertThat(index).as("列「%s」应存在", column).isNotNegative();
        return table.cell(row, index);
    }
}
