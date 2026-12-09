package com.hzj.ecommerce.config;

import com.hzj.ecommerce.adapter.SiteAdapter;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.detector.TaobaoDetectors;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.service.PlaywrightService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EcommerceAdapterConfiguration {

    /**
     * 淘宝适配器；以具体类型注册，调用方既能按 {@link SiteAdapter} 注入，也能拿到
     * 淘宝专属能力（humanWait 选项、分页续采、详情采集）。
     *
     * <p>检测器由 {@link TaobaoDetectors#defaults(TaobaoSelectors)} 按站点选择器组装，
     * 不读任何全局开关：想换检测器就自己 {@code new TaobaoSiteAdapter(service, selectors, detectors)}，
     * 想彻底不检测就传空列表。</p>
     */
    @Bean
    public TaobaoSiteAdapter taobaoSiteAdapter(PlaywrightService playwrightService) {
        return new TaobaoSiteAdapter(playwrightService);
    }

}
