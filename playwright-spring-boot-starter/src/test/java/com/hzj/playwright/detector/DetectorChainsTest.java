package com.hzj.playwright.detector;

import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.DetectorChains;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.detector.enums.ChallengeType;
import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.hzj.playwright.provider.entity.DetectorConfig;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 检测器列表装配测试：内置检测器受开关控制，外部实现始终保留且同名可覆盖内置。
 */
class DetectorChainsTest {

    private static ChallengeDetector named(String name, int order) {
        return new ChallengeDetector() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public int order() {
                return order;
            }

            @Override
            public ChallengeHit detect(Page page) {
                return ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, name, "always", null);
            }
        };
    }

    @Test
    void shouldInjectBuiltInsByDefault() {
        List<ChallengeDetector> chain = DetectorChains.build(new DetectorConfig(), null);

        assertThat(chain).hasSize(2);
        assertThat(chain.get(0)).isInstanceOf(HumanVerificationDetector.class);
        assertThat(chain.get(1)).isInstanceOf(CaptchaDetector.class);
    }

    @Test
    void shouldInjectNothingWhenMasterSwitchOff() {
        DetectorConfig config = DetectorConfig.builder().enabled(false).build();

        List<ChallengeDetector> chain = DetectorChains.build(config, null);

        assertThat(chain).isEmpty();
    }

    @Test
    void shouldRespectIndividualSwitches() {
        List<ChallengeDetector> onlyCaptcha = DetectorChains.build(
                DetectorConfig.builder().humanVerification(false).build(), null);
        List<ChallengeDetector> onlyHuman = DetectorChains.build(
                DetectorConfig.builder().captcha(false).build(), null);

        assertThat(onlyCaptcha).extracting(ChallengeDetector::name).containsExactly("captcha");
        assertThat(onlyHuman).extracting(ChallengeDetector::name).containsExactly("human-verification");
    }

    @Test
    void shouldLetCustomOverrideBuiltInWithSameName() {
        ChallengeDetector siteHuman = named("human-verification", 10);

        List<ChallengeDetector> chain = DetectorChains.build(new DetectorConfig(), List.of(siteHuman));

        assertThat(chain).hasSize(2);
        assertThat(chain.get(0)).isSameAs(siteHuman);
        assertThat(chain.get(1)).isInstanceOf(CaptchaDetector.class);
    }

    @Test
    void shouldKeepCustomDetectorEvenWhenMasterSwitchOff() {
        ChallengeDetector custom = named("company-risk", 5);

        List<ChallengeDetector> chain = DetectorChains.build(
                DetectorConfig.builder().enabled(false).build(), List.of(custom));

        assertThat(chain).containsExactly(custom);
    }

    @Test
    void shouldOrderByDetectorOrder() {
        ChallengeDetector late = named("late", 90);
        ChallengeDetector early = named("early", 1);

        List<ChallengeDetector> chain = DetectorChains.build(new DetectorConfig(), List.of(late, early));

        assertThat(chain).extracting(ChallengeDetector::name)
                .containsExactly("early", "human-verification", "captcha", "late");
    }
}
