package com.hzj.playwright.core.client;

import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CDP 接管模式：复用用户浏览器的现有上下文，任务结束只关标签页。
 *
 * <p>端点只从任务选项来，静态配置只声明 {@code launchMode=CDP}。</p>
 */
class DefaultBrowserManagerCdpTest {

    private static final String ENDPOINT = "http://127.0.0.1:9222";

    private static PlaywrightTaskOptions options() {
        return PlaywrightTaskOptions.cdp(ENDPOINT);
    }

    private static PlaywrightStaticConfig cdpConfig() {
        return PlaywrightStaticConfig.builder()
                .launchMode(BrowserLaunchMode.CDP)
                .build();
    }

    private static DefaultBrowserManager manager(Playwright playwright) {
        return new DefaultBrowserManager(playwright, cdpConfig(),
                () -> PlaywrightRuntimeConfig.builder().build(), null);
    }

    @Test
    void shouldReuseExistingContextAndOnlyClosePage() {
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        Browser browser = mock(Browser.class);
        BrowserContext context = mock(BrowserContext.class);
        Page page = mock(Page.class);
        when(playwright.chromium().connectOverCDP(anyString(), any())).thenReturn(browser);
        when(browser.isConnected()).thenReturn(true);
        when(browser.contexts()).thenReturn(List.of(context));
        when(context.newPage()).thenReturn(page);

        DefaultBrowserManager manager = manager(playwright);
        PlaywrightPage wrapped = manager.newPage(options());

        assertThat(manager.isLaunched()).isTrue();
        verify(browser, never()).newContext(any());

        wrapped.close();
        verify(page).close();
        verify(context, never()).close();

        manager.close();
        verify(browser).close();
    }

    @Test
    void shouldFailFastWhenBrowserHasNoContext() {
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        Browser browser = mock(Browser.class);
        when(playwright.chromium().connectOverCDP(anyString(), any())).thenReturn(browser);
        when(browser.isConnected()).thenReturn(true);
        when(browser.contexts()).thenReturn(List.of());

        assertThatThrownBy(() -> manager(playwright).newPage(options()))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("没有可用上下文");
    }

    /**
     * CDP 模式但任务没给端点：必须报错，不能退化成在本机自行启动一个浏览器。
     */
    @Test
    void shouldRejectTaskWithoutCdpConfigInCdpMode() {
        DefaultBrowserManager manager = manager(mock(Playwright.class, RETURNS_DEEP_STUBS));

        assertThatThrownBy(() -> manager.newPage())
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("必须提供 CDP 端点");
    }
}
