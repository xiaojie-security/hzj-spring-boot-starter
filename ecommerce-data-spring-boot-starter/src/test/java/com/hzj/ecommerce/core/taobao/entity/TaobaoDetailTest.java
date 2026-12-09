package com.hzj.ecommerce.core.taobao.entity;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 详情模型的行为：三个扩展块的计数与空值语义，以及聚合对象的状态判定。
 *
 * <p>重点是「没采」与「采了但是空的」必须能区分开 —— 三个开关默认全关，
 * 如果这两种情况都表现为 0，调用方就永远不知道自己是不是忘了开开关。</p>
 */
class TaobaoDetailTest {

    @Test
    void countsShouldBeZeroWhenExtensionBlocksNotCollected() {
        TaobaoDetail detail = TaobaoDetail.builder().title("只采了核心区").build();

        assertThat(detail.paramCount()).isZero();
        assertThat(detail.reviewCount()).isZero();
        assertThat(detail.descImageCount()).isZero();
        // 三个扩展块本身是空容器而不是 null，下游不用到处判空
        assertThat(detail.getParams()).isNotNull().isEmpty();
        assertThat(detail.getReviews()).isNotNull().isEmpty();
        assertThat(detail.getDescImages()).isNotNull().isEmpty();
        // 概要在「没采」时是 null，与「采到但没标签」区分得开
        assertThat(detail.getReviewSummary()).isNull();
    }

    @Test
    void putParamShouldIgnoreBlankNameOrValue() {
        TaobaoDetail detail = TaobaoDetail.builder().build()
                .putParam("品牌", "乐扣")
                .putParam("  ", "忽略")
                .putParam("空值", "   ")
                .putParam(null, "忽略");

        assertThat(detail.getParams()).containsOnlyKeys("品牌");
        assertThat(detail.paramCount()).isEqualTo(1);
    }

    @Test
    void reviewSummaryShouldCarryTotalRateAndTags() {
        TaobaoDetail detail = TaobaoDetail.builder()
                .reviewSummary(TaobaoDetail.ReviewSummary.builder()
                        .totalText("700+")
                        .total(700L)
                        .favorableRate("近3个月好评率高达99.0%")
                        .tags(List.of(TaobaoDetail.ReviewTag.builder()
                                .name("除油力强").count(883L).build()))
                        .build())
                .reviews(List.of(TaobaoDetail.Review.builder()
                        .nick("爱吃虾米").date("2026-10-01")
                        .content("出油量少，去油力很强，材质很厚实。")
                        .spec("1件 百洁布").build()))
                .build();

        assertThat(detail.getReviewSummary().getTotal()).isEqualTo(700L);
        assertThat(detail.getReviewSummary().getTags()).hasSize(1);
        assertThat(detail.getReviewSummary().getTags().get(0).getCount()).isEqualTo(883L);
        assertThat(detail.reviewCount()).isEqualTo(1);
        assertThat(detail.getReviews().get(0).getContent()).contains("去油力很强");
    }

    @Test
    void skuTotalStockShouldStayNullWhenPageGivesNothing() {
        // 0 表示「真的没库存」，null 表示「页面没说」，混用会让补货判断失效
        TaobaoDetail detail = TaobaoDetail.builder().build();
        assertThat(detail.getTotalStock()).isNull();

        detail.setSkus(List.of(TaobaoDetail.Sku.builder()
                .skuId("1").spec("亚麻灰").price(new BigDecimal("1.51")).stock(0L).available(false)
                .build()));
        assertThat(detail.getSkus()).hasSize(1);
        assertThat(detail.getSkus().get(0).getAvailable()).isFalse();
    }

    @Test
    void builderDefaultsShouldNotShareMutableCollections() {
        TaobaoDetail first = TaobaoDetail.builder().build();
        TaobaoDetail second = TaobaoDetail.builder().build();

        first.getImages().add("https://img/1.jpg");
        first.getDescImages().add("https://img/desc.jpg");
        first.getParams().put("品牌", "乐扣");

        assertThat(second.getImages()).isEmpty();
        assertThat(second.getDescImages()).isEmpty();
        assertThat(second.getParams()).isEmpty();
    }

    @Test
    void aggregateShouldTellThreeStatesApart() {
        TaobaoItem item = TaobaoItem.builder().itemId("1").title("列表标题").build();

        TaobaoItemWithDetail skipped = new TaobaoItemWithDetail(item);
        TaobaoItemWithDetail failed = TaobaoItemWithDetail.builder()
                .item(item).detailError("challenge: 滑块").build();
        TaobaoItemWithDetail ok = TaobaoItemWithDetail.builder()
                .item(item).detail(TaobaoDetail.builder().title("详情标题").build()).build();

        assertThat(skipped.hasDetail()).isFalse();
        assertThat(skipped.detailFailed()).isFalse();

        assertThat(failed.hasDetail()).isFalse();
        assertThat(failed.detailFailed()).isTrue();
        assertThat(failed.needsHuman()).isTrue();
        assertThat(failed.needsLogin()).isFalse();

        assertThat(ok.hasDetail()).isTrue();
        assertThat(ok.needsHuman()).isFalse();
        // 标题优先详情侧：详情页的标题才是完整标题
        assertThat(ok.title()).isEqualTo("详情标题");
        assertThat(skipped.title()).isEqualTo("列表标题");
    }

    @Test
    void loginFailureShouldBeRecognisedByPrefix() {
        TaobaoItemWithDetail row = TaobaoItemWithDetail.builder()
                .item(TaobaoItem.builder().itemId("1").build())
                .detailError("login-required: 需要重新登录")
                .build();

        assertThat(row.needsLogin()).isTrue();
        assertThat(row.needsHuman()).isFalse();
        assertThat(row.detailFailed()).isTrue();
    }
}
