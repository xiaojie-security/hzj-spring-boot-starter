package com.hzj.ecommerce.core.taobao.adapter;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 淘宝详情配置测试。
 *
 * <p>这里守的是「默认值」：批量采详情最容易出事的地方是一次请求跑上几小时，
 * 所以默认额度、默认关闭图文详情、默认命中即停这几条被单测钉住，改动会立刻失败。</p>
 */
class TaobaoDetailOptionsTest {

    @Test
    void shouldUseConservativeDefaults() {
        TaobaoDetailOptions options = TaobaoDetailOptions.defaults();

        assertThat(options.getMaxPerPage()).isEqualTo(TaobaoDetailOptions.DEFAULT_MAX_PER_PAGE);
        assertThat(options.getMaxTotal()).isZero();
        // 图文详情另开标签页 + 等渲染，批量场景默认不开
        assertThat(options.isFetchDescImages()).isFalse();
        // 逐条硬等人工会雪崩，默认命中即停
        assertThat(options.isStopOnChallenge()).isTrue();
        // 登录失效时每条都会重定向，继续跑只是重复失败
        assertThat(options.isStopOnLoginRequired()).isTrue();
        assertThat(options.getDetailRetries()).isZero();
        assertThat(options.getIntervalMillis()).isZero();
    }

    @Test
    void shouldStopAtPerPageQuota() {
        TaobaoDetailOptions options = TaobaoDetailOptions.builder().maxPerPage(2).build();

        assertThat(options.allowsMore(0, 0)).isTrue();
        assertThat(options.allowsMore(1, 5)).isTrue();
        assertThat(options.allowsMore(2, 5)).isFalse();
    }

    @Test
    void shouldStopAtTotalQuotaAcrossPages() {
        TaobaoDetailOptions options = TaobaoDetailOptions.builder().maxPerPage(10).maxTotal(3).build();

        assertThat(options.allowsMore(0, 2)).isTrue();
        assertThat(options.allowsMore(0, 3)).isFalse();
    }

    @Test
    void shouldTreatNonPositiveAsUnlimited() {
        TaobaoDetailOptions options = TaobaoDetailOptions.builder().maxPerPage(0).maxTotal(-1).build();

        assertThat(options.allowsMore(0, 0)).isTrue();
        assertThat(options.allowsMore(999, 9999)).isTrue();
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

    @Test
    void shouldDeriveFromDefaultsWhenOnlyPerPageGiven() {
        TaobaoDetailOptions options = TaobaoDetailOptions.perPage(3);

        assertThat(options.getMaxPerPage()).isEqualTo(3);
        // 其余仍取默认值，不会被清掉
        assertThat(options.isStopOnChallenge()).isTrue();
        assertThat(options.isFetchDescImages()).isFalse();
    }
}
