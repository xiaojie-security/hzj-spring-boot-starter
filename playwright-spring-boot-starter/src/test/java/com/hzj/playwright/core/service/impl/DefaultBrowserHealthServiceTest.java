package com.hzj.playwright.core.service.impl;

import com.hzj.playwright.core.entity.BrowserHealthInfo;
import com.hzj.playwright.core.enums.HealthStatus;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 健康探测失败态测试。
 *
 * <p>只覆盖不依赖外部浏览器的确定性分支：LAUNCH 模式、CDP 端口无人监听。
 * 成功分支需要真实 CDP 浏览器，留给集成环境验证，不放进单元测试避免偶发失败。</p>
 */
class DefaultBrowserHealthServiceTest {

    @Test
    @DisplayName("LAUNCH 模式：返回 NOT_CDP_MODE，且是结构化结果而非异常")
    void probeReturnsNotCdpModeWhenLaunchMode() {
        PlaywrightStaticConfig config = new PlaywrightStaticConfig();
        config.setLaunchMode(BrowserLaunchMode.LAUNCH);

        BrowserHealthInfo info = new DefaultBrowserHealthService(config).probe();

        assertFalse(info.isHealthy());
        assertEquals(HealthStatus.NOT_CDP_MODE, info.getStatus());
        assertEquals("LAUNCH", info.getMode());
        assertNotNull(info.getError());
        assertTrue(info.getError().contains("CDP"));
    }

    @Test
    @DisplayName("CDP 模式端口不通：返回 CONNECTION_REFUSED，带上端点与排查建议")
    void probeReturnsConnectionRefusedWhenPortClosed() {
        // 端口 1 是特权端口，常规环境不会有服务监听，探测结果确定
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .launchMode(BrowserLaunchMode.CDP)
                .cdp(CdpConfig.builder()
                        .endpoint("http://127.0.0.1:1")
                        .timeout(2000)
                        .build())
                .build();

        BrowserHealthInfo info = new DefaultBrowserHealthService(config).probe();

        assertFalse(info.isHealthy());
        assertEquals(HealthStatus.CONNECTION_REFUSED, info.getStatus());
        assertEquals("CDP", info.getMode());
        assertEquals("http://127.0.0.1:1", info.getEndpoint());
        assertNotNull(info.getError());
        assertTrue(info.getLatencyMs() >= 0);
    }
}
