package com.hzj.ecommerce.adapter.entity;

import com.hzj.ecommerce.adapter.AbstractSiteAdapter;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.service.PlaywrightService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 统一商品模型与适配器解析工具的单元测试。
 */
class ProductItemTest {

    @Test
    void shouldProvideSafeDefaultsForCollections() {
        ProductItem item = ProductItem.builder().title("测试商品").build();

        assertThat(item.getCurrency()).isEqualTo("CNY");
        assertThat(item.getPrices()).isNotNull().isEmpty();
        assertThat(item.getTags()).isNotNull().isEmpty();
        assertThat(item.getExtra()).isNotNull().isEmpty();
    }

    @Test
    void shouldPreferItemIdThenUrlThenTitleForDedupe() {
        ProductItem byId = ProductItem.builder()
                .siteId("taobao")
                .itemId("654321")
                .url("https://item.taobao.com/item.htm?id=654321")
                .title("同标题")
                .build();
        assertThat(byId.dedupeKey()).isEqualTo("taobao|654321");

        ProductItem byUrl = ProductItem.builder()
                .siteId("jd")
                .url("https://item.jd.com/100.html")
                .title("同标题")
                .build();
        assertThat(byUrl.dedupeKey()).isEqualTo("jd|url|https://item.jd.com/100.html");

        ProductItem byTitle = ProductItem.builder()
                .siteId("pdd")
                .title("无链接商品")
                .price(new BigDecimal("19.90"))
                .build();
        assertThat(byTitle.dedupeKey()).isEqualTo("pdd|title|无链接商品|19.90");
    }

    @Test
    void shouldTreatAnyIdentityAsValid() {
        assertThat(ProductItem.builder().build().isValid()).isFalse();
        assertThat(ProductItem.builder().title("标题").build().isValid()).isTrue();
        assertThat(ProductItem.builder().url("https://example.com").build().isValid()).isTrue();
        assertThat(ProductItem.builder().itemId("1").build().isValid()).isTrue();
    }

    @Test
    void shouldIgnoreBlankPriceTypeAndExtraKey() {
        ProductItem item = new ProductItem();

        item.putPrice("couponPrice", new BigDecimal("99.00"))
                .putPrice("", new BigDecimal("88.00"))
                .putPrice("nullPrice", null)
                .putExtra("dsr", "4.8")
                .putExtra("  ", "忽略")
                .putExtra("blankValue", "  ");

        assertThat(item.getPrices()).containsOnlyKeys("couponPrice");
        assertThat(item.priceOf("couponPrice")).isEqualByComparingTo("99.00");
        assertThat(item.priceOf("missing")).isNull();
        assertThat(item.getExtra()).containsOnlyKeys("dsr");
    }

    @Test
    void shouldParsePriceFromPageText() {
        TestAdapter adapter = new TestAdapter();

        assertThat(adapter.price("¥1,299.00")).isEqualByComparingTo("1299.00");
        assertThat(adapter.price("￥299")).isEqualByComparingTo("299.00");
        assertThat(adapter.price("1.2万")).isEqualByComparingTo("12000.00");
        assertThat(adapter.price("299-399")).isEqualByComparingTo("299.00");
        assertThat(adapter.price("2.5w")).isEqualByComparingTo("25000.00");
        assertThat(adapter.price("面议")).isNull();
        assertThat(adapter.price(null)).isNull();
    }

    @Test
    void shouldParseSalesCountFromPageText() {
        TestAdapter adapter = new TestAdapter();

        assertThat(adapter.count("月销 2万+")).isEqualTo(20_000L);
        assertThat(adapter.count("已拼 10万+ 件")).isEqualTo(100_000L);
        assertThat(adapter.count("1,234")).isEqualTo(1_234L);
        assertThat(adapter.count("暂无销量")).isNull();
    }

    /**
     * 用最小实现暴露基类的解析工具，避免为测试重复实现一套逻辑。
     */
    private static class TestAdapter extends AbstractSiteAdapter {

        private TestAdapter() {
            super(mock(PlaywrightService.class));
        }

        private BigDecimal price(String raw) {
            return parsePrice(raw);
        }

        private Long count(String raw) {
            return parseCount(raw);
        }

        @Override
        protected String searchUrl(String keyword, int pageNo) {
            return "https://example.com/search?q=" + keyword + "&page=" + pageNo;
        }

        @Override
        protected String itemSelector() {
            return ".item";
        }

        @Override
        protected ProductItem mapItem(ExtractedElement element) {
            return new ProductItem();
        }

        @Override
        public String siteId() {
            return "test";
        }

        @Override
        public String siteName() {
            return "测试站点";
        }
    }
}
