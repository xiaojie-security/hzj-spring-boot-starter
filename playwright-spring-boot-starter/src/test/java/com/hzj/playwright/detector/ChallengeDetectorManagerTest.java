package com.hzj.playwright.detector;

import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.ChallengeDetectorManager;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.detector.enums.ChallengeType;
import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 检测器链测试：执行顺序、首个命中即返回、异常隔离、关闭的检测器被跳过。
 */
class ChallengeDetectorManagerTest {

    private static ChallengeDetector always(ChallengeType type, String name, int order) {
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
                return ChallengeHit.of(type, name, "always", null);
            }
        };
    }

    private static ChallengeDetector never(String name, int order) {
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
                return null;
            }
        };
    }

    @Test
    void shouldRunInOrderAndReturnFirstHit() {
        ChallengeDetectorManager manager = ChallengeDetectorManager.of(
                always(ChallengeType.CAPTCHA, "captcha", 20),
                always(ChallengeType.HUMAN_VERIFICATION, "human", 10));

        assertThat(manager.detectors()).extracting(ChallengeDetector::name)
                .containsExactly("human", "captcha");
        assertThat(manager.detect(mock(Page.class)).detector()).isEqualTo("human");
    }

    @Test
    void shouldSkipDetectorThatFindsNothing() {
        ChallengeDetectorManager manager = ChallengeDetectorManager.of(
                never("first", 1),
                always(ChallengeType.CAPTCHA, "second", 2));

        assertThat(manager.detect(mock(Page.class)).detector()).isEqualTo("second");
    }

    @Test
    void shouldIsolateDetectorFailure() {
        ChallengeDetector broken = new ChallengeDetector() {
            @Override
            public String name() {
                return "broken";
            }

            @Override
            public int order() {
                return 1;
            }

            @Override
            public ChallengeHit detect(Page page) {
                throw new IllegalStateException("选择器写错了");
            }
        };
        ChallengeDetectorManager manager = ChallengeDetectorManager.of(
                broken, always(ChallengeType.CAPTCHA, "captcha", 2));

        assertThat(manager.detect(mock(Page.class)).detector()).isEqualTo("captcha");
    }

    @Test
    void shouldSkipDisabledDetector() {
        ChallengeDetector disabled = new ChallengeDetector() {
            @Override
            public String name() {
                return "disabled";
            }

            @Override
            public boolean enabled() {
                return false;
            }

            @Override
            public int order() {
                return 1;
            }

            @Override
            public ChallengeHit detect(Page page) {
                return ChallengeHit.of(ChallengeType.CAPTCHA, "disabled", "should-not-hit", null);
            }
        };
        ChallengeDetectorManager manager = ChallengeDetectorManager.of(disabled);

        assertThat(manager.detect(mock(Page.class))).isNull();
    }

    /**
     * 空集合就是空链，不再隐式回退默认链：配置里关掉检测器必须真的关得掉。
     */
    @Test
    void shouldStayEmptyWhenNoDetectorGiven() {
        ChallengeDetectorManager manager = new ChallengeDetectorManager(List.of());

        assertThat(manager.isEmpty()).isTrue();
        assertThat(manager.detectors()).isEmpty();
        assertThat(manager.detect(mock(Page.class))).isNull();
    }

    @Test
    void shouldBuildDefaultChainExplicitly() {
        ChallengeDetectorManager manager = ChallengeDetectorManager.defaults();

        assertThat(manager.isEmpty()).isFalse();
        assertThat(manager.detectors()).hasSize(2);
        assertThat(manager.detectors().get(0)).isInstanceOf(HumanVerificationDetector.class);
        assertThat(manager.detectors().get(1)).isInstanceOf(CaptchaDetector.class);
        assertThat(manager.name()).contains("human-verification").contains("captcha");
    }

    @Test
    void shouldReturnNullForNullPage() {
        assertThat(ChallengeDetectorManager.defaults().detect(null)).isNull();
    }
}
