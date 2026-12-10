package com.ecommerce.data.provider;

import com.ecommerce.data.properties.PlaywrightRuntimeProperties;
import com.ecommerce.data.properties.PlaywrightStaticProperties;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 application.yml 的 {@code playwright.static.*} / {@code playwright.runtime.*} 真的绑定到了
 * Properties，并且 Provider 把同一个对象交给 starter。
 *
 * <p>这一层之前没有任何测试覆盖：Provider 从手写 {@code @Value} 改成
 * {@code @ConfigurationProperties} 之后，绑定失败不会编译报错，只会在启动期
 * 「CDP 缺端点」或运行时「 locale 不对」才暴露，离根因很远。用真实上下文加载一次，
 * 把整条链路钉住。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class PlaywrightPropertiesBindingTest {

    @Autowired
    private PlaywrightStaticProperties staticProperties;

    @Autowired
    private PlaywrightRuntimeProperties runtimeProperties;

    @Autowired
    private PlaywrightStaticConfigProvider staticConfigProvider;

    @Autowired
    private PlaywrightRuntimeConfigProvider runtimeConfigProvider;

    @Autowired
    private PlaywrightStaticConfig starterStaticConfig;

    @Test
    @DisplayName("静态配置：launch-mode 与 cdp 端点从 yml 绑定")
    void staticConfigIsBound() {
        PlaywrightStaticConfig config = staticProperties.getConfig();
        assertEquals(BrowserLaunchMode.CDP, config.getLaunchMode());
        assertTrue(config.isCdpMode());
        assertEquals("http://127.0.0.1:9222", config.getCdp().getEndpoint());
        assertEquals(30000.0, config.getCdp().getTimeout());
    }

    @Test
    @DisplayName("运行时配置：locale 与 viewport 从 yml 绑定")
    void runtimeConfigIsBound() {
        PlaywrightRuntimeConfig config = runtimeProperties.getConfig();
        assertEquals("zh-CN", config.getLocale());
        assertNotNull(config.getViewport());
        assertTrue(config.getViewport().isEnabled());
    }

    @Test
    @DisplayName("Provider 返回 Properties 持有的同一个对象，starter 也拿到它")
    void providerReturnsTheBoundInstance() {
        assertSame(staticProperties.getConfig(), staticConfigProvider.getConfig());
        assertSame(runtimeProperties.getConfig(), runtimeConfigProvider.getConfig());
        // starter 的 playwrightStaticConfig 就是这份配置（且已通过 validate，否则上下文起不来）
        assertSame(staticProperties.getConfig(), starterStaticConfig);
    }
}
