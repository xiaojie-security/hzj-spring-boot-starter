package com.hzj.ecommerce.core.taobao.entity;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 列表项模型的行为：去重键、有效性判定、价格明细与原始字段的写入。
 *
 * <p>这三件事都直接影响分页：去重键决定跨页会不会重复，有效性决定空卡片会不会混进结果，
 * 价格明细与 extra 决定解析失败时还能不能回溯原因。</p>
 */
class TaobaoItemTest {

    @Test
    void dedupeKeyShouldPreferItemIdThenUrlThenTitle() {
        TaobaoItem byId = TaobaoItem.builder()
                .siteId("taobao").itemId("1080").url("https://item.taobao.com/item.htm?id=1080").build();
        assertThat(byId.dedupeKey()).isEqualTo("taobao|1080");

        // 没有 itemId 时退到 URL：淘宝的部分广告位只有链接
        TaobaoItem byUrl = TaobaoItem.builder()
                .siteId("taobao").url("https://item.taobao.com/item.htm?id=1080").build();
        assertThat(byUrl.dedupeKey()).isEqualTo("taobao|url|https://item.taobao.com/item.htm?id=1080");

        // 两者都没有时用标题 + 价格，至少不会把所有这种条目去重成一条
        TaobaoItem byTitle = TaobaoItem.builder()
                .siteId("taobao").title("洗碗海绵").price(new BigDecimal("1.51")).build();
        assertThat(byTitle.dedupeKey()).isEqualTo("taobao|title|洗碗海绵|1.51");
    }

    @Test
    void dedupeKeyShouldNeverBeNullEvenWhenEverythingMissing() {
        // 站点、商品ID、标题、价格全空时退化成「|title||」：键本身不能为 null，
        // 否则跨页去重的 HashSet 会在第一次 add 就炸
        assertThat(TaobaoItem.builder().build().dedupeKey()).isEqualTo("|title||");
    }

    @Test
    void isValidShouldRequireAtLeastOneOfTitleUrlOrItemId() {
        assertThat(TaobaoItem.builder().build().isValid()).isFalse();
        assertThat(TaobaoItem.builder().itemId("1").build().isValid()).isTrue();
        assertThat(TaobaoItem.builder().url("https://x/1").build().isValid()).isTrue();
        assertThat(TaobaoItem.builder().title("有标题").build().isValid()).isTrue();
        // 只有价格不算有效数据：这种卡片通常是被拆散的广告位
        assertThat(TaobaoItem.builder().price(new BigDecimal("9.9")).build().isValid()).isFalse();
    }

    @Test
    void putPriceAndPutExtraShouldIgnoreBlanks() {
        TaobaoItem item = TaobaoItem.builder().build()
                .putPrice("couponPrice", new BigDecimal("1.51"))
                .putPrice("  ", new BigDecimal("2.00"))
                .putPrice("nullPrice", null)
                .putExtra("data-price", "￥1.51")
                .putExtra("", "忽略")
                .putExtra("blankValue", "   ");

        assertThat(item.priceOf("couponPrice")).isEqualTo(new BigDecimal("1.51"));
        assertThat(item.priceOf("nullPrice")).isNull();
        assertThat(item.getPrices()).containsOnlyKeys("couponPrice");
        assertThat(item.getExtra()).containsOnlyKeys("data-price");
    }

    @Test
    void builderDefaultsShouldNotShareMutableCollections() {
        TaobaoItem first = TaobaoItem.builder().build();
        TaobaoItem second = TaobaoItem.builder().build();

        first.getTags().add("包邮");
        first.getPrices().put("couponPrice", new BigDecimal("1.00"));

        // 默认值用 @Builder.Default + new，避免两个实例共享同一个列表
        assertThat(second.getTags()).isEmpty();
        assertThat(second.getPrices()).isEmpty();
        assertThat(second.getCurrency()).isEqualTo("CNY");
    }
}
