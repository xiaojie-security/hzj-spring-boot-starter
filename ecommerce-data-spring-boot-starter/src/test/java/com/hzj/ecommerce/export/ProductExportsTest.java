package com.hzj.ecommerce.export;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductPage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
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
        assertThat(table.cell(0, 12)).isEqualTo("包邮 | 自营");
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
        assertThat(cell(table, "规格参数")).isEqualTo("品牌=华为 | 型号=Mate 90 Pro");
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
                .isEqualTo("机身颜色=亚麻灰/零度白 | 存储容量=12GB+512GB");
        assertThat(cell(table, "SKU明细"))
                .isEqualTo("亚麻灰 / 512GB=6999.00(库存200) | 零度白 / 512GB=6999.00(无货)");
        assertThat(cell(table, "评价数量")).isEqualTo(4000L);
        assertThat(cell(table, "评价数量文案")).isEqualTo("4000+");
        assertThat(cell(table, "好评率")).isEqualTo("近3个月好评率高达98.0%");
        assertThat(cell(table, "评价标签")).isEqualTo("使用体验很棒883");
        assertThat(cell(table, "店铺评分")).isEqualTo("物流服务=4.9");
        assertThat(cell(table, "运费")).isEqualTo("顺丰包邮");
        assertThat(cell(table, "总库存")).isEqualTo(234L);
        assertThat(cell(table, "图文详情图数")).isEqualTo(2);
        assertThat(cell(table, "图文详情图")).isEqualTo("https://img/desc-1.jpg | https://img/desc-2.jpg");
        assertThat(cell(table, "视频")).isEqualTo("https://video/1.mp4");
    }

    @Test
    void shouldExposeColumnNamesForFrontend() {
        assertThat(ProductExports.itemColumns()).contains("商品ID", "到手价", "采集时间");
        assertThat(ProductExports.detailColumns()).contains("SKU数", "规格参数", "图集");
    }

    /**
     * 按列名取单元格：列顺序随导出需求变化，按下标断言会让每次加列都误报失败。
     */
    private static Object cell(ExportTable table, String column) {
        int index = table.columns().indexOf(column);
        assertThat(index).as("详情列「%s」应存在", column).isNotNegative();
        return table.cell(0, index);
    }
}
