package com.hzj.ecommerce.core.taobao.detector;

import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.challenge.impl.HumanVerificationDetector;

import java.util.List;

/**
 * 淘宝默认检测器工厂：把「站点特征」与「检测器实现」拼到一起，供适配器与 Spring 配置共用。
 *
 * <p>顺序即执行顺序：人机校验（order=10）在前，淘宝绝大多数拦截是滑块 / punish 页；
 * 验证码（order=20）在后做兜底，避免图形验证码页被误报成「选择器失效」。</p>
 *
 * <p>没有开关、没有装配器：要多一种校验就再 {@code add} 一个实现，要关掉就不调用本类。</p>
 */
public final class TaobaoDetectors {

    private TaobaoDetectors() {
    }

    /**
     * 按站点选择器构建默认检测器列表。
     *
     * @param selectors 站点选择器，为空时用 {@link TaobaoSelectors#defaults()}
     * @return 人机校验 + 验证码两个检测器，顺序固定
     */
    public static List<ChallengeDetector> defaults(TaobaoSelectors selectors) {
        TaobaoSelectors resolved = selectors == null ? TaobaoSelectors.defaults() : selectors;
        ChallengeDetector humanVerification = HumanVerificationDetector.builder()
                .selectors(resolved.getHumanVerificationSelectors())
                .urlPatterns(resolved.getCaptchaUrlPatterns())
                .build();
        ChallengeDetector captcha = CaptchaDetector.builder()
                .selectors(resolved.getCaptchaSelectors())
                .build();
        return List.of(humanVerification, captcha);
    }
}
