package com.hzj.ecommerce.domain.entity;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单页结果的字段归一与空值兜底。
 */
class ProductPageTest {

    @Test
    void ofShouldNormalizeNullItems() {
        ProductPage page = ProductPage.of("taobao", "淘宝", "耳机", 3, null);

        assertThat(page.getItems()).isNotNull().isEmpty();
        assertThat(page.size()).isZero();
        assertThat(page.isEmpty()).isTrue();
        assertThat(page.getKeyword()).isEqualTo("耳机");
        assertThat(page.getPageNo()).isEqualTo(3);
        assertThat(page.getCrawledAt()).isPositive();
    }

    @Test
    void ofShouldCopyItemsSoLaterMutationDoesNotLeak() {
        List<ProductItem> source = new ArrayList<>();
        source.add(ProductItem.builder().itemId("1").build());

        ProductPage page = ProductPage.of("taobao", "淘宝", "耳机", 1, source);
        source.add(ProductItem.builder().itemId("2").build());

        assertThat(page.size()).isEqualTo(1);
        assertThat(page.isEmpty()).isFalse();
    }

    @Test
    void builderShouldProvideEmptyDefaults() {
        ProductPage page = new ProductPage();

        assertThat(page.getItems()).isNotNull().isEmpty();
        assertThat(page.isEmpty()).isTrue();
    }
}
