package com.hzj.ecommerce.config;

import com.hzj.ecommerce.adapter.SiteAdapter;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.playwright.core.service.PlaywrightService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EcommerceDataConfiguration {

    /**
     * 淘宝适配器；以具体类型注册，调用方既能按 {@link SiteAdapter} 注入，也能拿到
     * 淘宝专属能力（humanWait 选项、分页续采、详情采集）。
     */
    @Bean
    public TaobaoSiteAdapter taobaoSiteAdapter(PlaywrightService playwrightService) {
        return new TaobaoSiteAdapter(playwrightService);
    }
}
