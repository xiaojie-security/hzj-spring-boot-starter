package com.hzj.ecommerce.config;

import com.hzj.ecommerce.adapter.SiteAdapter;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.challenge.impl.HumanVerificationDetector;
import com.hzj.playwright.core.service.PlaywrightService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class EcommerceDataConfiguration {

    /**
     * 淘宝适配器；以具体类型注册，调用方既能按 {@link SiteAdapter} 注入，也能拿到
     * 淘宝专属能力（humanWait 选项、分页续采、详情采集）。
     *
     * <p>检测器由适配器自己按 {@code TaobaoSelectors} 组装，不再读任何全局开关：
     * 想换检测器就自己 {@code new TaobaoSiteAdapter(service, selectors, detectors)}，
     * 想彻底不检测就不调检测入口。</p>
     */
    @Bean
    public TaobaoSiteAdapter taobaoSiteAdapter(PlaywrightService playwrightService) {
        TaobaoSelectors selectors = TaobaoSelectors.defaults();
        return new TaobaoSiteAdapter(playwrightService, selectors, buildDetectors(selectors));
    }

    private static List<ChallengeDetector> buildDetectors(TaobaoSelectors selectors) {
        ChallengeDetector siteHumanVerification = HumanVerificationDetector.builder()
                .selectors(selectors.getHumanVerificationSelectors())
                .urlPatterns(selectors.getCaptchaUrlPatterns())
                .build();
        ChallengeDetector siteCaptcha = CaptchaDetector.builder()
                .selectors(selectors.getCaptchaSelectors())
                .build();
        return List.of(siteHumanVerification, siteCaptcha);
    }
}
