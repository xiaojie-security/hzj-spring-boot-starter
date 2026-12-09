package com.hzj.playwright.config;

import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.ChallengeDetectorManager;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.detector.enums.ChallengeType;
import com.hzj.playwright.core.enums.ActionRisk;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.DetectorConfig;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Lazy;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * 自动装配与 Provider 语义测试。
 *
 * <p>使用 Mockito 替换底层 Playwright，验证装配链路时不启动任何浏览器驱动。</p>
 */
class PlaywrightConfigurationTest {

    private final PlaywrightStaticConfigProvider staticProvider = () -> PlaywrightStaticConfig.builder().build();
    private final PlaywrightRuntimeConfigProvider runtimeProvider = () -> PlaywrightRuntimeConfig.builder().build();

    private ApplicationContextRunner contextRunner() {
        return contextRunner(PlaywrightStaticConfig.builder().build());
    }

    private ApplicationContextRunner contextRunner(PlaywrightStaticConfig staticConfig) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlaywrightConfiguration.class))
                .withBean(Playwright.class, () -> mock(Playwright.class))
                .withBean(PlaywrightStaticConfigProvider.class, () -> () -> staticConfig)
                .withBean(PlaywrightRuntimeConfigProvider.class, () -> runtimeProvider);
    }

    /**
     * 内置检测器默认注入：Spring 构造器装配出「人机校验 + 验证码」链。
     */
    @Test
    void shouldAssembleBuiltInDetectorChain() {
        contextRunner().run(context -> {
            ChallengeDetectorManager chain = context.getBean(ChallengeDetectorManager.class);
            assertThat(chain.detectors()).extracting(ChallengeDetector::name)
                    .containsExactly("human-verification", "captcha");
        });
    }

    /**
     * 配置关掉检测后，内置检测器一个都不注入，链为空。
     */
    @Test
    void shouldNotInjectBuiltInDetectorsWhenDisabled() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .detector(DetectorConfig.builder().enabled(false).build())
                .build();

        contextRunner(config).run(context -> {
            ChallengeDetectorManager chain = context.getBean(ChallengeDetectorManager.class);
            assertThat(chain.isEmpty()).isTrue();
            assertThat(chain.detect(mock(Page.class))).isNull();
        });
    }

    /**
     * 外部只需实现接口并注册 Bean 即可扩展；同时验证链不会把自己收进自己（自引用）。
     */
    @Test
    void shouldCollectCustomDetectorBean() {
        ChallengeDetector custom = new ChallengeDetector() {
            @Override
            public String name() {
                return "company-risk";
            }

            @Override
            public int order() {
                return 5;
            }

            @Override
            public ChallengeHit detect(Page page) {
                return ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, name(), "always", null);
            }
        };

        contextRunner().withBean("companyRiskDetector", ChallengeDetector.class, () -> custom)
                .run(context -> {
                    ChallengeDetectorManager chain = context.getBean(ChallengeDetectorManager.class);
                    assertThat(chain.detectors()).extracting(ChallengeDetector::name)
                            .containsExactly("company-risk", "human-verification", "captcha");
                });
    }

    @Test
    void shouldRegisterCoreBeansWhenBothProvidersPresent() throws Exception {
        contextRunner().run(context -> {
            assertThat(context).hasSingleBean(BrowserManager.class);
            assertThat(context).hasSingleBean(PlaywrightService.class);
            assertThat(context).hasSingleBean(ActionGuard.class);
            assertThat(context.getBean(BrowserManager.class).isLaunched()).isFalse();
            // 惰性初始化：引入 Starter 不应在应用启动时触发浏览器驱动下载
            assertThat(PlaywrightConfiguration.class
                    .getDeclaredMethod("playwright", PlaywrightStaticConfig.class)
                    .isAnnotationPresent(Lazy.class)).isTrue();
        });
    }

    @Test
    void shouldNotAssembleWithoutStaticProvider() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlaywrightConfiguration.class))
                .withBean(Playwright.class, () -> mock(Playwright.class))
                .withBean(PlaywrightRuntimeConfigProvider.class, () -> runtimeProvider)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(BrowserManager.class);
                    assertThat(context).doesNotHaveBean(PlaywrightService.class);
                });
    }

    @Test
    void shouldNotAssembleWithoutRuntimeProvider() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlaywrightConfiguration.class))
                .withBean(Playwright.class, () -> mock(Playwright.class))
                .withBean(PlaywrightStaticConfigProvider.class, () -> staticProvider)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(BrowserManager.class);
                    assertThat(context).doesNotHaveBean(PlaywrightService.class);
                });
    }

    @Test
    void shouldReadStaticConfigOnceAndRuntimeConfigPerTask() {
        AtomicInteger staticCalls = new AtomicInteger();
        AtomicInteger runtimeCalls = new AtomicInteger();
        PlaywrightStaticConfigProvider staticProvider = () -> {
            staticCalls.incrementAndGet();
            return PlaywrightStaticConfig.builder().build();
        };
        PlaywrightRuntimeConfigProvider runtimeProvider = () -> {
            runtimeCalls.incrementAndGet();
            return PlaywrightRuntimeConfig.builder().build();
        };
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        DefaultBrowserManager manager = new DefaultBrowserManager(playwright, staticProvider, runtimeProvider, null);

        assertThat(staticCalls.get()).isEqualTo(1);
        assertThat(runtimeCalls.get()).isZero();

        manager.newContext();
        assertThat(runtimeCalls.get()).isEqualTo(1);
        manager.newContext();
        assertThat(runtimeCalls.get()).isEqualTo(2);
    }

    @Test
    void shouldRespectCustomActionGuard() {
        ActionGuard custom = (risk, description, safeMode) -> {
        };
        contextRunner().withBean(ActionGuard.class, () -> custom)
                .run(context -> assertThat(context.getBean(ActionGuard.class)).isSameAs(custom));
    }

    @Test
    void defaultGuardShouldBlockRiskyActionsAccordingToSafeMode() {
        DefaultActionGuard guard = new DefaultActionGuard();
        guard.check(ActionRisk.NONE, "普通点击", true);
        assertThatThrownBy(() -> guard.check(ActionRisk.PAYMENT, "点击支付按钮", true))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("安全模式已拦截");
        guard.check(ActionRisk.SUBMIT_FORM, "提交表单", false);
    }
}
