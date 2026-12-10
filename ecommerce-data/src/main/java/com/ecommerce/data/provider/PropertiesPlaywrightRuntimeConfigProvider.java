package com.ecommerce.data.provider;

import com.ecommerce.data.properties.PlaywrightRuntimeProperties;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PropertiesPlaywrightRuntimeConfigProvider implements PlaywrightRuntimeConfigProvider {

    private final PlaywrightRuntimeProperties properties;


    @Override
    public PlaywrightRuntimeConfig getConfig() {
        return properties.getConfig();
    }
}
