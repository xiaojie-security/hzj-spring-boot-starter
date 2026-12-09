package com.hzj.amap.config;

import com.hzj.amap.core.webapi.AMapWebApiService;
import com.hzj.amap.provider.webapi.AMapWebApiStaticConfigProvider;
import com.hzj.amap.provider.webapi.entity.AMapWebApiStaticConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 高德地图自动装配条件测试。
 * <p>
 * 移除配置文件兜底后，仅当使用方提供了 {@link AMapWebApiStaticConfigProvider} Bean 时才装配。
 */
class AMapConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AMapConfiguration.class));

    /**
     * 未提供 Provider Bean 时，不应装配 Web 服务 API 服务。
     */
    @Test
    void shouldNotRegisterServiceWhenNoProviderProvided() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(AMapWebApiStaticConfigProvider.class);
            assertThat(context).doesNotHaveBean(AMapWebApiService.class);
        });
    }

    /**
     * 提供 Provider Bean 时，应装配 Web 服务 API 服务。
     */
    @Test
    void shouldRegisterServiceWhenProviderProvided() {
        runner.withUserConfiguration(ProviderConfiguration.class)
                .run(context -> assertThat(context).hasSingleBean(AMapWebApiService.class));
    }

    /**
     * 提供高德 Web 服务 API 配置提供者。
     */
    @Configuration(proxyBeanMethods = false)
    static class ProviderConfiguration {

        @Bean
        AMapWebApiStaticConfigProvider amapWebApiStaticConfigProvider() {
            return AMapWebApiStaticConfig::new;
        }
    }
}
