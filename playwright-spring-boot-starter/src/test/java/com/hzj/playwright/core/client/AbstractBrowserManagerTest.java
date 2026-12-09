package com.hzj.playwright.core.client;

import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.playwright.provider.entity.LaunchConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 启动模式与配置的防御性校验：两种模式各读各的参数，配置不匹配时快速失败。
 */
class AbstractBrowserManagerTest {

    @Test
    void shouldRejectBothChannelAndExecutablePathInLaunchMode() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .launch(LaunchConfig.builder()
                        .channel("chrome")
                        .executablePath("C:/Program Files/Google/Chrome/Application/chrome.exe")
                        .build())
                .build();

        assertThatThrownBy(() -> AbstractBrowserManager.buildLaunchOptions(config))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("互斥")
                .hasMessageContaining("executablePath");
    }

    @Test
    void shouldAcceptChannelOnly() {
        BrowserType.LaunchOptions options = AbstractBrowserManager.buildLaunchOptions(
                PlaywrightStaticConfig.builder()
                        .launch(LaunchConfig.builder().channel("chrome").build())
                        .build());

        assertThat(options).isNotNull();
        assertThat(options.channel).isEqualTo("chrome");
    }

    @Test
    void shouldAcceptExecutablePathOnly() {
        BrowserType.LaunchOptions options = AbstractBrowserManager.buildLaunchOptions(
                PlaywrightStaticConfig.builder()
                        .launch(LaunchConfig.builder().executablePath("C:/chrome.exe").build())
                        .build());

        assertThat(options).isNotNull();
        assertThat(options.executablePath).isNotNull();
    }

    @Test
    void shouldRefuseBuildLaunchOptionsInCdpMode() {
        PlaywrightStaticConfig config = cdpConfig();

        assertThatThrownBy(() -> AbstractBrowserManager.buildLaunchOptions(config))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("不构建启动参数");
    }

    @Test
    void shouldNotRequireEndpointAtStartupInCdpMode() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .launchMode(BrowserLaunchMode.CDP)
                .build();

        assertThat(AbstractBrowserManager.isCdpMode(config)).isTrue();
        // 端点已经下沉到任务级，启动期不再要求它存在；缺端点由 DefaultBrowserManager 在任务入口报错
        assertThatCode(() -> AbstractBrowserManager.validate(config)).doesNotThrowAnyException();
    }

    @Test
    void shouldRejectNullLaunchMode() {
        assertThatThrownBy(() -> AbstractBrowserManager.validate(
                PlaywrightStaticConfig.builder().launchMode(null).build()))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("launchMode");
    }

    @Test
    void shouldConnectOverCdpWithTrimmedEndpoint() {
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        BrowserType chromium = playwright.chromium();

        AbstractBrowserManager.connect(playwright,
                CdpConfig.builder().endpoint("  http://127.0.0.1:9222  ").build());

        verify(chromium).connectOverCDP(eq("http://127.0.0.1:9222"), any());
    }

    @Test
    void shouldRejectConnectWithoutEndpoint() {
        assertThatThrownBy(() -> AbstractBrowserManager.connect(
                mock(Playwright.class), (CdpConfig) null))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("CDP 端点不能为空");
    }

    @Test
    void shouldPassCdpHeaders() {
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        java.util.Map<String, String> headers = java.util.Map.of("Authorization", "Bearer t");
        BrowserType chromium = playwright.chromium();

        AbstractBrowserManager.connect(playwright,
                CdpConfig.builder().endpoint("http://127.0.0.1:9222").headers(headers).build());

        org.mockito.ArgumentCaptor<BrowserType.ConnectOverCDPOptions> captor =
                org.mockito.ArgumentCaptor.forClass(BrowserType.ConnectOverCDPOptions.class);
        verify(chromium).connectOverCDP(eq("http://127.0.0.1:9222"), captor.capture());
        assertThat(captor.getValue().headers).isEqualTo(headers);
    }

    /**
     * 页面默认超时统一取 launch.timeout；CDP 模式不再有独立的静态超时字段。
     */
    @Test
    void shouldUseLaunchTimeoutAsPageTimeout() {
        PlaywrightStaticConfig cdp = PlaywrightStaticConfig.builder()
                .launchMode(BrowserLaunchMode.CDP)
                .launch(LaunchConfig.builder().timeout(9999).build())
                .build();
        PlaywrightStaticConfig launch = PlaywrightStaticConfig.builder()
                .launch(LaunchConfig.builder().timeout(4567).build())
                .build();

        assertThat(cdp.resolveTimeout()).isEqualTo(9999);
        assertThat(launch.resolveTimeout()).isEqualTo(4567);
        assertThat(new PlaywrightStaticConfig().getLaunchMode()).isEqualTo(BrowserLaunchMode.LAUNCH);
        assertThat(new PlaywrightStaticConfig().resolveLaunch()).isNotNull();
    }

    private static PlaywrightStaticConfig cdpConfig() {
        return PlaywrightStaticConfig.builder()
                .launchMode(BrowserLaunchMode.CDP)
                .build();
    }
}
