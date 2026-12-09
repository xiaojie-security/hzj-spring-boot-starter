package com.hzj.wechat.config;

import com.hzj.wechat.core.access.WechatAccessTokenService;
import com.hzj.wechat.core.payment.service.WechatVirtualPaymentService;
import com.hzj.wechat.core.xcx.ad.WechatXcxAdDataService;
import com.hzj.wechat.core.xcx.oauth.WechatXcxOAuthService;
import com.hzj.wechat.core.xcx.qrcode.WechatXcxQRCodeService;
import com.hzj.wechat.core.xcx.subscribe_message.WechatXcxSubscribeMessageService;
import com.hzj.wechat.provider.wechat.access.WechatAccessStaticConfigProvider;
import com.hzj.wechat.provider.wechat.access.entity.WechatAccessStaticConfig;
import com.hzj.wechat.provider.wechat.qrcode.WechatQrCodeRuntimeConfigProvider;
import com.hzj.wechat.provider.wechat.qrcode.entity.WechatQrCodeRuntimeConfig;
import com.hzj.wechat.provider.wechat.subscribe_message.WechatSubscribeMessageRuntimeConfigProvider;
import com.hzj.wechat.provider.wechat.subscribe_message.entity.WechatSubscribeMessageRuntimeConfig;
import com.hzj.wechat.provider.wechat.virtual.WechatVirtualPaymentStaticConfigProvider;
import com.hzj.wechat.provider.wechat.virtual.entity.WechatVirtualPaymentStaticConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 微信自动装配条件测试。
 * <p>
 * 移除配置文件兜底后，各能力仅在对应的 Provider Bean 存在时才装配。
 */
class WechatConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    WechatAccessConfiguration.class,
                    WechatAdConfiguration.class,
                    WechatSubscribeMessageConfiguration.class,
                    WechatVirtualPaymentConfiguration.class,
                    WechatXcxQRCodeConfiguration.class,
                    WechatXcxOAuthConfiguration.class));

    /**
     * 未提供任何 Provider Bean 时，不应装配任何服务，也不应因缺少依赖而启动失败。
     */
    @Test
    void shouldNotRegisterAnyServiceWhenNoProviderProvided() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(WechatAccessTokenService.class);
            assertThat(context).doesNotHaveBean(WechatXcxAdDataService.class);
            assertThat(context).doesNotHaveBean(WechatXcxSubscribeMessageService.class);
            assertThat(context).doesNotHaveBean(WechatVirtualPaymentService.class);
            assertThat(context).doesNotHaveBean(WechatXcxQRCodeService.class);
            assertThat(context).doesNotHaveBean(WechatXcxOAuthService.class);
        });
    }

    /**
     * 仅提供 WechatAccessStaticConfigProvider 时，装配凭据服务、登录服务与广告服务，
     * 但不装配还需要各自 Provider 的能力。
     */
    @Test
    void shouldRegisterAccessTokenAndOAuthAndAdWhenAccessProviderProvided() {
        runner.withUserConfiguration(AccessProviderConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(WechatAccessTokenService.class);
                    assertThat(context).hasSingleBean(WechatXcxOAuthService.class);
                    assertThat(context).hasSingleBean(WechatXcxAdDataService.class);
                    assertThat(context).doesNotHaveBean(WechatXcxSubscribeMessageService.class);
                    assertThat(context).doesNotHaveBean(WechatVirtualPaymentService.class);
                    assertThat(context).doesNotHaveBean(WechatXcxQRCodeService.class);
                });
    }

    /**
     * 缺少订阅消息 Provider 时，不应装配订阅消息服务。
     */
    @Test
    void shouldNotRegisterSubscribeMessageServiceWithoutItsProvider() {
        runner.withUserConfiguration(AccessProviderConfiguration.class)
                .run(context -> assertThat(context).doesNotHaveBean(WechatXcxSubscribeMessageService.class));
    }

    /**
     * 同时提供凭据与订阅消息 Provider 时，装配订阅消息服务。
     */
    @Test
    void shouldRegisterSubscribeMessageServiceWhenItsProviderProvided() {
        runner.withUserConfiguration(AccessProviderConfiguration.class,
                        SubscribeMessageProviderConfiguration.class)
                .run(context -> assertThat(context).hasSingleBean(WechatXcxSubscribeMessageService.class));
    }

    /**
     * 仅提供二维码 Provider、缺少凭据服务时，不应装配二维码服务。
     */
    @Test
    void shouldNotRegisterQRCodeServiceWithoutAccessTokenService() {
        runner.withUserConfiguration(QrCodeProviderConfiguration.class)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(WechatAccessTokenService.class);
                    assertThat(context).doesNotHaveBean(WechatXcxQRCodeService.class);
                });
    }

    /**
     * 同时提供凭据与二维码 Provider 时，装配二维码服务。
     */
    @Test
    void shouldRegisterQRCodeServiceWhenItsProviderProvided() {
        runner.withUserConfiguration(AccessProviderConfiguration.class, QrCodeProviderConfiguration.class)
                .run(context -> assertThat(context).hasSingleBean(WechatXcxQRCodeService.class));
    }

    /**
     * 同时提供凭据与虚拟支付 Provider 时，装配虚拟支付服务。
     */
    @Test
    void shouldRegisterVirtualPaymentServiceWhenItsProviderProvided() {
        runner.withUserConfiguration(AccessProviderConfiguration.class, VirtualPaymentProviderConfiguration.class)
                .run(context -> assertThat(context).hasSingleBean(WechatVirtualPaymentService.class));
    }

    /**
     * 使用方自行提供 WechatAccessTokenService 时，Starter 的默认实现应退让。
     */
    @Test
    void shouldBackOffWhenUserProvidesAccessTokenService() {
        WechatAccessTokenService custom = forceRefresh -> null;
        runner.withUserConfiguration(AccessProviderConfiguration.class)
                .withBean(WechatAccessTokenService.class, () -> custom)
                .run(context -> assertThat(context.getBean(WechatAccessTokenService.class)).isSameAs(custom));
    }

    /**
     * 提供微信接口调用凭据配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class AccessProviderConfiguration {

        @Bean
        WechatAccessStaticConfigProvider wechatAccessStaticConfigProvider() {
            return () -> new WechatAccessStaticConfig("test-appid", "test-secret");
        }
    }

    /**
     * 提供微信订阅消息配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class SubscribeMessageProviderConfiguration {

        @Bean
        WechatSubscribeMessageRuntimeConfigProvider wechatSubscribeMessageRuntimeConfigProvider() {
            return WechatSubscribeMessageRuntimeConfig::new;
        }
    }

    /**
     * 提供微信小程序二维码配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class QrCodeProviderConfiguration {

        @Bean
        WechatQrCodeRuntimeConfigProvider wechatQrCodeRuntimeConfigProvider() {
            return WechatQrCodeRuntimeConfig::new;
        }
    }

    /**
     * 提供微信虚拟支付配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class VirtualPaymentProviderConfiguration {

        @Bean
        WechatVirtualPaymentStaticConfigProvider wechatVirtualPaymentStaticConfigProvider() {
            return WechatVirtualPaymentStaticConfig::new;
        }
    }
}
