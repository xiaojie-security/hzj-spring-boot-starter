package com.ecommerce.data.provider;

import com.ecommerce.data.properties.PlaywrightRuntimeProperties;
import com.ecommerce.data.properties.PlaywrightStaticProperties;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.BrowserType;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.hzj.playwright.provider.entity.WaitUntil;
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
        assertEquals(1280, config.getViewport().getWidth());
        assertEquals(720, config.getViewport().getHeight());
    }

    @Test
    @DisplayName("补全的枚举项绑定正确：wait-until / browser-type")
    void enumFieldsBindCorrectly() {
        // wait-until 是页面级参数，CDP 下仍生效，枚举写错会在绑定期直接失败
        assertEquals(WaitUntil.LOAD, runtimeProperties.getConfig().getWaitUntil());
        // launch.* 在 CDP 下不生效，但绑定本身仍发生，切 LAUNCH 时直接用
        assertEquals(BrowserType.CHROMIUM, staticProperties.getConfig().getLaunch().getBrowserType());
    }

    @Test
    @DisplayName("页面级数值项与空 proxy 绑定不破坏启动")
    void pageLevelAndOptionalFieldsBind() {
        PlaywrightRuntimeConfig config = runtimeProperties.getConfig();
        assertEquals(300, config.getMaxSnapshotElements());
        assertEquals(0.0, config.getNavigationTimeout());
        // proxy 配了 server 为空的节点，getProxy() 非 null 但 hasText(server)=false，链路应跳过
        assertNotNull(config.getProxy());
        assertEquals(false, config.isSafeMode());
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
