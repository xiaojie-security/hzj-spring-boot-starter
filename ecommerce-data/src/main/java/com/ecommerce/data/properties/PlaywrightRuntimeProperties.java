package com.ecommerce.data.properties;

import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@ConfigurationProperties(prefix = "playwright.runtime")
@Component
public class PlaywrightRuntimeProperties {

    private PlaywrightRuntimeConfig config = new PlaywrightRuntimeConfig();
}
