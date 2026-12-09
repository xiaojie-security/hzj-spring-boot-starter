package com.hzj.playwright.core.client;

import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务级 CDP 端点：同一端点复用连接，不同端点各自连一条，断线自动重建。
 *
 * <p>端点的唯一来源是任务选项，{@code launchMode} 是唯一模式开关：
 * CDP 模式下不给端点直接报错，LAUNCH 模式下给端点也报错（不静默忽略）。</p>
 */
class DefaultBrowserManagerEndpointTest {

    private static final String ENDPOINT_A = "http://10.0.0.5:19223";
    private static final String ENDPOINT_B = "http://10.0.0.6:19223";

    private static PlaywrightTaskOptions at(String endpoint) {
        return PlaywrightTaskOptions.cdp(endpoint);
    }

    private static Browser connected() {
        Browser browser = mock(Browser.class);
        when(browser.isConnected()).thenReturn(true);
        return browser;
    }

    private static DefaultBrowserManager cdpModeManager(Playwright playwright, BrowserType type) {
        when(playwright.chromium()).thenReturn(type);
        return new DefaultBrowserManager(playwright,
                PlaywrightStaticConfig.builder().launchMode(BrowserLaunchMode.CDP).build(),
                () -> PlaywrightRuntimeConfig.builder().build(), null);
    }

    private static DefaultBrowserManager launchModeManager(Playwright playwright, BrowserType type) {
        when(playwright.chromium()).thenReturn(type);
        return new DefaultBrowserManager(playwright,
                PlaywrightStaticConfig.builder().launchMode(BrowserLaunchMode.LAUNCH).build(),
                () -> PlaywrightRuntimeConfig.builder().build(), null);
    }

    @Test
    void shouldReuseConnectionForSameEndpoint() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        Map<String, Browser> created = new HashMap<>();
        when(type.connectOverCDP(anyString(), any()))
                .thenAnswer(invocation -> created.computeIfAbsent(
                        invocation.getArgument(0), key -> connected()));

        DefaultBrowserManager manager = cdpModeManager(playwright, type);

        Browser first = manager.getBrowser(at(ENDPOINT_A));
        Browser second = manager.getBrowser(at(ENDPOINT_A));

        assertThat(second).isSameAs(first);
        verify(type, times(1)).connectOverCDP(anyString(), any());
        assertThat(manager.sessionCount()).isEqualTo(1);
    }

    @Test
    void shouldOpenSeparateConnectionPerEndpoint() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        Map<String, Browser> created = new HashMap<>();
        when(type.connectOverCDP(anyString(), any()))
                .thenAnswer(invocation -> created.computeIfAbsent(
                        invocation.getArgument(0), key -> connected()));

        DefaultBrowserManager manager = cdpModeManager(playwright, type);

        Browser a = manager.getBrowser(at(ENDPOINT_A));
        Browser b = manager.getBrowser(at(ENDPOINT_B));

        assertThat(a).isNotSameAs(b);
        verify(type, times(2)).connectOverCDP(anyString(), any());
        assertThat(manager.sessionCount()).isEqualTo(2);
    }

    @Test
    void shouldTreatCaseAndTrailingSlashAsSameEndpoint() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        Browser browser = connected();
        when(type.connectOverCDP(anyString(), any())).thenReturn(browser);

        DefaultBrowserManager manager = cdpModeManager(playwright, type);

        manager.getBrowser(at("http://CDP.Example.com:19223/"));
        manager.getBrowser(at("http://cdp.example.com:19223"));

        verify(type, times(1)).connectOverCDP(anyString(), any());
        assertThat(manager.sessionCount()).isEqualTo(1);
    }

    @Test
    void shouldReconnectWhenCachedConnectionDropped() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        Browser dropped = mock(Browser.class);
        when(dropped.isConnected()).thenReturn(false);
        Browser fresh = connected();
        when(type.connectOverCDP(anyString(), any())).thenReturn(dropped, fresh);

        DefaultBrowserManager manager = cdpModeManager(playwright, type);

        assertThat(manager.getBrowser(at(ENDPOINT_A))).isSameAs(dropped);
        assertThat(manager.getBrowser(at(ENDPOINT_A))).isSameAs(fresh);

        verify(type, times(2)).connectOverCDP(anyString(), any());
        assertThat(manager.sessionCount()).isEqualTo(1);
    }

    /**
     * LAUNCH 模式下任务给了端点：直接拒绝，而不是悄悄忽略后在本机自启。
     */
    @Test
    void shouldRejectTaskEndpointInLaunchMode() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        DefaultBrowserManager manager = launchModeManager(playwright, type);

        assertThatThrownBy(() -> manager.getBrowser(at(ENDPOINT_A)))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("launchMode 设为 CDP");
        verify(type, never()).connectOverCDP(anyString(), any());
        verify(type, never()).launch(any());
    }

    /**
     * CDP 模式下任务没给端点：报错，不能退化成自行启动。
     */
    @Test
    void shouldRejectMissingEndpointInCdpMode() {
        Playwright playwright = mock(Playwright.class);
        BrowserType type = mock(BrowserType.class);
        DefaultBrowserManager manager = cdpModeManager(playwright, type);

        assertThatThrownBy(() -> manager.getBrowser(PlaywrightTaskOptions.defaults()))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("必须提供 CDP 端点");
        verify(type, never()).launch(any());
    }
}
