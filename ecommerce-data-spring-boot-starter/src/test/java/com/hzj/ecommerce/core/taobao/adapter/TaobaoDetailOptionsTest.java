package com.hzj.ecommerce.core.taobao.adapter;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 淘宝详情配置测试。
 *
 * <p>这里守两件事：<b>默认值</b>与<b>三个区域开关的语义</b>。批量采详情最容易出事的地方是
 * 一次请求跑上几小时，所以「默认只采核心区」「命中即停」「不重试」这几条被单测钉住，
 * 有人把某个开关的默认值改成 true 会立刻失败。</p>
 */
class TaobaoDetailOptionsTest {

    @Test
    void shouldOnlyCollectCoreAreaByDefault() {
        TaobaoDetailOptions options = TaobaoDetailOptions.defaults();

        // 三个扩展区域默认全关：核心区（标题/价格/店铺/规格/SKU/图集）已经够用
        assertThat(options.isFetchReviews()).isFalse();
        assertThat(options.isFetchParams()).isFalse();
        assertThat(options.isFetchDescImages()).isFalse();
        // 逐条硬等人工会雪崩，默认命中即停
        assertThat(options.isStopOnChallenge()).isTrue();
        // 登录失效时每条都会重定向，继续跑只是重复失败
        assertThat(options.isStopOnLoginRequired()).isTrue();
        assertThat(options.getDetailRetries()).isZero();
        assertThat(options.getIntervalMillis()).isZero();
    }

    @Test
    void reviewLimitShouldDefaultToTwentyAndBeIndependentOfSwitch() {
        assertThat(TaobaoDetailOptions.defaults().getReviewLimit())
                .isEqualTo(TaobaoDetailOptions.DEFAULT_REVIEW_LIMIT);
        // 关掉评价时条数仍在，避免「先设条数、忘了开开关」时误以为采了评价
        TaobaoDetailOptions off = TaobaoDetailOptions.builder().reviewLimit(100).build();
        assertThat(off.getReviewLimit()).isEqualTo(100);
        assertThat(off.isFetchReviews()).isFalse();
    }

    /**
     * 一次打开全部扩展区域，方便人工验证链路；但条数仍取默认值而不是「不限」。
     */
    @Test
    void allShouldOpenThreeAreasWithoutDroppingReviewLimit() {
        TaobaoDetailOptions options = TaobaoDetailOptions.all();

        assertThat(options.isFetchReviews()).isTrue();
        assertThat(options.isFetchParams()).isTrue();
        assertThat(options.isFetchDescImages()).isTrue();
        assertThat(options.getReviewLimit()).isEqualTo(TaobaoDetailOptions.DEFAULT_REVIEW_LIMIT);
        // 失败策略不受影响
        assertThat(options.isStopOnChallenge()).isTrue();
        assertThat(options.getDetailRetries()).isZero();
    }

    /**
     * {@code toBuilder} 必须把未显式设置的字段带过去，否则「在默认值上加一个开关」会丢配置。
     */
    @Test
    void toBuilderShouldKeepUnspecifiedFields() {
        TaobaoDetailOptions base = TaobaoDetailOptions.builder()
                .detailRetries(2)
                .intervalMillis(1500)
                .reviewLimit(5)
                .build();

        TaobaoDetailOptions derived = base.toBuilder().fetchParams(true).build();

        assertThat(derived.isFetchParams()).isTrue();
        assertThat(derived.getDetailRetries()).isEqualTo(2);
        assertThat(derived.getIntervalMillis()).isEqualTo(1500);
        assertThat(derived.getReviewLimit()).isEqualTo(5);
        assertThat(derived.isFetchReviews()).isFalse();
    }

    @Test
    void shouldResolveMaxAttemptsPerItem() {
        assertThat(TaobaoDetailOptions.defaults().maxAttemptsPerItem()).isEqualTo(1);
        assertThat(TaobaoDetailOptions.builder().detailRetries(2).build().maxAttemptsPerItem())
                .isEqualTo(3);
        // 负数按「不重试」处理，不会出现 0 次尝试这种非法值
        assertThat(TaobaoDetailOptions.builder().detailRetries(-5).build().maxAttemptsPerItem())
                .isEqualTo(1);
    }

    /**
     * 只有评价需要滚动加载；参数页签和图文详情是「点一下 / 开个页」，不需要滚动等待。
     */
    @Test
    void needScrollShouldFollowReviewSwitchOnly() {
        assertThat(TaobaoDetailOptions.defaults().needScroll()).isFalse();
        assertThat(TaobaoDetailOptions.builder().fetchParams(true).build().needScroll()).isFalse();
        assertThat(TaobaoDetailOptions.builder().fetchDescImages(true).build().needScroll()).isFalse();
        assertThat(TaobaoDetailOptions.builder().fetchReviews(true).build().needScroll()).isTrue();
    }
}
