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
}
