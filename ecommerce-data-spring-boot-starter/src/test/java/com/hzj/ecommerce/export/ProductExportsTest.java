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
        assertThat(table.cell(0, 14)).isEqualTo("https://img/1.jpg | https://img/2.jpg");
        // 规格参数丢掉空值后压平
        assertThat(table.cell(0, 15)).isEqualTo("品牌=华为 | 型号=Mate 90 Pro");
        assertThat(table.cell(0, 16)).isEqualTo(3);
        assertThat(table.cell(0, 17)).isEqualTo(new BigDecimal("6999.00"));
        assertThat(table.cell(0, 18)).isEqualTo(new BigDecimal("8999.00"));
        // available 为 null 视为不可售，只有第一条可售
        assertThat(table.cell(0, 19)).isEqualTo(1L);
    }

    @Test
    void detailShouldHandleEmptySkuAndNullDetail() {
        ProductDetail detail = ProductDetail.builder().title("无规格").build();

        ExportTable table = ProductExports.detail(detail);

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.cell(0, 16)).isEqualTo(0);
        assertThat(table.cell(0, 17)).isNull();
        assertThat(table.cell(0, 18)).isNull();

        assertThat(ProductExports.detail(null).rowCount()).isZero();
        assertThat(ProductExports.details((List<ProductDetail>) null).rowCount()).isZero();
    }

    @Test
    void shouldExposeColumnNamesForFrontend() {
        assertThat(ProductExports.itemColumns()).contains("商品ID", "到手价", "采集时间");
        assertThat(ProductExports.detailColumns()).contains("SKU数", "规格参数", "图集");
    }
}
