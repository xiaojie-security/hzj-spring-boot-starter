package com.hzj.ecommerce.core.taobao.selector;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 站点特征归属测试。
 *
 * <p>Starter 的内置检测器只保留跨站点文案，<b>不再携带任何选择器与 URL 特征</b>；
 * 淘宝的风控特征必须由这里提供，否则一旦站点层漏配，检测会静默失效（表现成
 * 「商品元素没匹配到」）。这个测试就是防止那一步被误删。</p>
 */
class TaobaoSelectorsTest {

    @Test
    void shouldOwnAllSiteSpecificChallengeSelectors() {
        TaobaoSelectors selectors = TaobaoSelectors.defaults();

        assertThat(selectors.getHumanVerificationSelectors())
                .contains("#baxia-dialog", "#nc_1_wrapper", ".nc-container",
                        "iframe[src*=\"punish\"]", "iframe[src*=\"_____tmd_____\"]");
        assertThat(selectors.getCaptchaSelectors())
                .contains("#J_CheckCode", "img[src*=\"captcha\"]");
        assertThat(selectors.getCaptchaUrlPatterns())
                .contains("_____tmd_____", "punish");
    }

    /**
     * 三个扩展区域的等待时间：都是「给渲染留的余量」，设成 0 会读到空表 / 只拿到首屏图，
     * 表现和「这个商品没有数据」一模一样，很难发现。这里钉住「默认必须大于 0」。
     */
    @Test
    void detailTabWaitsShouldLeaveRoomForRendering() {
        TaobaoSelectors selectors = TaobaoSelectors.defaults();

        assertThat(selectors.getParamTabWaitMillis()).isPositive();
        assertThat(selectors.getReviewWaitMillis()).isPositive();
        assertThat(selectors.getDescRenderMillis()).isPositive();
        // 描述页图片多、常走 CDN，超时要比普通页面宽
        assertThat(selectors.getDescTimeoutMillis()).isGreaterThan(30_000);
        // 默认页签就是「用户评价」，但有的入口是折叠的，先点一次更稳
        assertThat(selectors.isOpenReviewTab()).isTrue();
    }

    /**
     * 分页默认必须靠点击：新版搜索页把分页状态放在前端内存里，
     * 直接打开 {@code ?page=2} 会被重置回第 1 页。若默认值被改成 NAVIGATE，
     * 现象是「第一页 48 条、后面每页只剩几条」，很难联想到是这里。
     */
    @Test
    void paginationShouldClickByDefault() {
        TaobaoSelectors selectors = TaobaoSelectors.defaults();

        assertThat(selectors.getPageTurnMode()).isEqualTo(PageTurnMode.CLICK);
        assertThat(selectors.getNextPageSelector()).contains("next-next");
        assertThat(selectors.getNextPageWaitMillis()).isPositive();
        // 地址模板不再带老式 s 偏移量
        assertThat(selectors.getSearchUrlTemplate()).contains("{page}").doesNotContain("&s=");
    }
}
