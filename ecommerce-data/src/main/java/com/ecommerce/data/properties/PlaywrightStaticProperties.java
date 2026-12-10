package com.ecommerce.data.properties;

import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@ConfigurationProperties(prefix = "playwright.static")
@Component
public class PlaywrightStaticProperties {

    private PlaywrightStaticConfig config = new PlaywrightStaticConfig();
}
