package com.hzj.ecommerce.config;

import com.hzj.ecommerce.adapter.SiteAdapter;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.provider.entity.DetectorConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EcommerceDataConfiguration {

    /**
     * 淘宝适配器；以具体类型注册，调用方既能按 {@link SiteAdapter} 注入，也能拿到
     * 淘宝专属能力（humanWait 选项、分页续采、详情采集）。
     *
     * <p>检测器开关从 Starter 的静态配置里读，保证站点层与全局配置口径一致：
     * 全局关掉检测后，淘宝也不会自己去建链。</p>
     */
    @Bean
    public TaobaoSiteAdapter taobaoSiteAdapter(PlaywrightService playwrightService,
                                               ObjectProvider<PlaywrightStaticConfig> staticConfigProvider) {
        PlaywrightStaticConfig staticConfig = staticConfigProvider.getIfAvailable();
        DetectorConfig detectorConfig = staticConfig == null ? null : staticConfig.resolveDetector();
        return new TaobaoSiteAdapter(playwrightService, null, null, detectorConfig);
    }
}
