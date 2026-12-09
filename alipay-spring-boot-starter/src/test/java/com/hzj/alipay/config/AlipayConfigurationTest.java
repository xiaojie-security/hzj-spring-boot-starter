package com.hzj.alipay.config;

import com.hzj.alipay.core.oauth2.AliPayOAuth2Service;
import com.hzj.alipay.core.payment.AlipayPaymentCallbackService;
import com.hzj.alipay.core.payment.AlipayPaymentService;
import com.hzj.alipay.core.transfer.AlipayTransferService;
import com.hzj.alipay.core.verification.AlipayVerificationService;
import com.hzj.alipay.provider.alipay.oauth2.AlipayOAuth2StaticConfigProvider;
import com.hzj.alipay.provider.alipay.oauth2.entity.AlipayOAuth2StaticConfig;
import com.hzj.alipay.provider.alipay.payment.AlipayPaymentRuntimeConfigProvider;
import com.hzj.alipay.provider.alipay.payment.AlipayPaymentStaticConfigProvider;
import com.hzj.alipay.provider.alipay.payment.entity.AlipayPaymentRuntimeConfig;
import com.hzj.alipay.provider.alipay.payment.entity.AlipayPaymentStaticConfig;
import com.hzj.alipay.provider.alipay.transfer.AlipayTransferStaticConfigProvider;
import com.hzj.alipay.provider.alipay.transfer.entity.AlipayTransferStaticConfig;
import com.hzj.alipay.provider.alipay.verification.AlipayVerificationStaticConfigProvider;
import com.hzj.alipay.provider.alipay.verification.entity.AlipayVerificationStaticConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 支付宝自动装配条件测试。
 * <p>
 * 移除配置文件兜底后，各能力仅在对应的 Provider Bean 存在时才装配。
 */
class AlipayConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    AlipayOAuth2Configuration.class,
                    AlipayPaymentConfiguration.class,
                    AlipayTransferConfiguration.class,
                    AlipayVerificationConfiguration.class));

    /**
     * 未提供任何 Provider Bean 时，不应装配任何服务，也不应因缺少依赖而启动失败。
     */
    @Test
    void shouldNotRegisterAnyServiceWhenNoProviderProvided() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(AliPayOAuth2Service.class);
            assertThat(context).doesNotHaveBean(AlipayPaymentService.class);
            assertThat(context).doesNotHaveBean(AlipayPaymentCallbackService.class);
            assertThat(context).doesNotHaveBean(AlipayTransferService.class);
            assertThat(context).doesNotHaveBean(AlipayVerificationService.class);
        });
    }

    /**
     * 仅提供支付 Provider 时，只装配支付与支付回调服务。
     */
    @Test
    void shouldRegisterOnlyPaymentServicesWhenPaymentProviderProvided() {
        runner.withUserConfiguration(PaymentProviderConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(AlipayPaymentService.class);
                    assertThat(context).hasSingleBean(AlipayPaymentCallbackService.class);
                    assertThat(context).doesNotHaveBean(AliPayOAuth2Service.class);
                    assertThat(context).doesNotHaveBean(AlipayTransferService.class);
                    assertThat(context).doesNotHaveBean(AlipayVerificationService.class);
                });
    }

    /**
     * 提供全部 Provider 时，四个能力全部装配。
     */
    @Test
    void shouldRegisterAllServicesWhenAllProvidersProvided() {
        runner.withUserConfiguration(AllProviderConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(AliPayOAuth2Service.class);
                    assertThat(context).hasSingleBean(AlipayPaymentService.class);
                    assertThat(context).hasSingleBean(AlipayPaymentCallbackService.class);
                    assertThat(context).hasSingleBean(AlipayTransferService.class);
                    assertThat(context).hasSingleBean(AlipayVerificationService.class);
                });
    }

    /**
     * 提供支付宝支付配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class PaymentProviderConfiguration {

        @Bean
        AlipayPaymentStaticConfigProvider alipayPaymentStaticConfigProvider() {
            return AlipayPaymentStaticConfig::new;
        }

        @Bean
        AlipayPaymentRuntimeConfigProvider alipayPaymentRuntimeConfigProvider() {
            return AlipayPaymentRuntimeConfig::new;
        }
    }

    /**
     * 提供全部支付宝配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class AllProviderConfiguration {

        @Bean
        AlipayOAuth2StaticConfigProvider alipayOAuth2ConfigProvider() {
            return AlipayOAuth2StaticConfig::new;
        }

        @Bean
        AlipayPaymentStaticConfigProvider alipayPaymentStaticConfigProvider() {
            return AlipayPaymentStaticConfig::new;
        }

        @Bean
        AlipayPaymentRuntimeConfigProvider alipayPaymentRuntimeConfigProvider() {
            return AlipayPaymentRuntimeConfig::new;
        }

        @Bean
        AlipayTransferStaticConfigProvider alipayTransferConfigProvider() {
            return AlipayTransferStaticConfig::new;
        }

        @Bean
        AlipayVerificationStaticConfigProvider alipayVerificationConfigProvider() {
            return AlipayVerificationStaticConfig::new;
        }
    }
}
