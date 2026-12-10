package com.ecommerce.data.provider;

import com.ecommerce.data.properties.PlaywrightStaticProperties;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PropertiesPlaywrightStaticConfigProvider implements PlaywrightStaticConfigProvider {

    private final PlaywrightStaticProperties properties;

    @Override
    public PlaywrightStaticConfig getConfig() {
        return properties.getConfig();
    }
}
