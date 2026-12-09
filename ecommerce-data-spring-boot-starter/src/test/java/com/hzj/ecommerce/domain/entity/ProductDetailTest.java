package com.hzj.ecommerce.domain.entity;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 详情模型的字段搬运与兜底行为。
 */
class ProductDetailTest {

    @Test
    void mainImageShouldReturnFirstOrNull() {
        assertThat(new ProductDetail().mainImage()).isNull();
        assertThat(ProductDetail.builder()
                .images(java.util.List.of("https://img/1.jpg", "https://img/2.jpg"))
                .build().mainImage()).isEqualTo("https://img/1.jpg");
    }

    @Test
    void toItemShouldCopySharedFieldsAndDropDetailOnlyOnes() {
        ProductDetail detail = ProductDetail.builder()
                .siteId("taobao")
                .siteName("淘宝")
                .itemId("123")
                .title("华为 Mate 90")
                .url("https://item.taobao.com/item.htm?id=123")
                .price(new BigDecimal("6999.00"))
                .shopName("华为官方旗舰店")
                .build()
                .putAttribute("品牌", "HUAWEI")
                .putExtra("dsr", "4.9");
        detail.setImages(java.util.List.of("https://img/main.jpg", "https://img/detail.jpg"));
        detail.setSkus(java.util.List.of(ProductDetail.Sku.builder().spec("黑色").build()));

        ProductItem item = detail.toItem();

        assertThat(item.getItemId()).isEqualTo("123");
        assertThat(item.getTitle()).isEqualTo("华为 Mate 90");
        assertThat(item.getPrice()).isEqualByComparingTo("6999.00");
        assertThat(item.getShopName()).isEqualTo("华为官方旗舰店");
        assertThat(item.getImageUrl()).isEqualTo("https://img/main.jpg");
        assertThat(item.getExtra()).containsEntry("dsr", "4.9");
        assertThat(item.dedupeKey()).isEqualTo("taobao|123");
    }

    @Test
    void puttersShouldIgnoreBlankInput() {
        ProductDetail detail = new ProductDetail()
                .putAttribute(" ", "值")
                .putAttribute("品牌", " ")
                .putExtra(null, "x")
                .putPrice("couponPrice", null);

        assertThat(detail.getAttributes()).isEmpty();
        assertThat(detail.getExtra()).isEmpty();
        assertThat(detail.getPrices()).isEmpty();
    }

    @Test
    void isValidShouldRequireAtLeastOneIdentityField() {
        assertThat(new ProductDetail().isValid()).isFalse();
        assertThat(ProductDetail.builder().itemId("1").build().isValid()).isTrue();
        assertThat(ProductDetail.builder().url("https://example.com").build().isValid()).isTrue();
        assertThat(ProductDetail.builder().title("标题").build().isValid()).isTrue();
    }
}
