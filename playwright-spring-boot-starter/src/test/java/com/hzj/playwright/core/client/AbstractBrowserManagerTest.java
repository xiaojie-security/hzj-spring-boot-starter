package com.hzj.playwright.core.client;

import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 启动期配置的防御性校验：channel 与 executablePath 不能同时出现。
 */
class AbstractBrowserManagerTest {

    @Test
    void shouldRejectBothChannelAndExecutablePath() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .channel("chrome")
                .executablePath("C:/Program Files/Google/Chrome/Application/chrome.exe")
                .build();

        assertThatThrownBy(() -> AbstractBrowserManager.buildLaunchOptions(config))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("互斥")
                .hasMessageContaining("executablePath");
    }

    @Test
    void shouldAcceptChannelOnly() {
        BrowserType.LaunchOptions options = AbstractBrowserManager.buildLaunchOptions(
                PlaywrightStaticConfig.builder().channel("chrome").build());

        assertThat(options).isNotNull();
        assertThat(options.channel).isEqualTo("chrome");
    }

    @Test
    void shouldAcceptExecutablePathOnly() {
        BrowserType.LaunchOptions options = AbstractBrowserManager.buildLaunchOptions(
                PlaywrightStaticConfig.builder().executablePath("C:/chrome.exe").build());

        assertThat(options).isNotNull();
        assertThat(options.executablePath).isNotNull();
    }

    @Test
    void shouldIgnoreLaunchConflictInCdpMode() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .cdpEndpoint("http://127.0.0.1:9222")
                .channel("chrome")
                .executablePath("C:/chrome.exe")
                .build();

        assertThat(AbstractBrowserManager.isCdpMode(config)).isTrue();
        assertThat(AbstractBrowserManager.buildLaunchOptions(config)).isNotNull();
    }

    @Test
    void shouldConnectOverCdpWithTrimmedEndpoint() {
        PlaywrightStaticConfig config = PlaywrightStaticConfig.builder()
                .cdpEndpoint("  http://127.0.0.1:9222  ")
                .build();
        Playwright playwright = mock(Playwright.class, RETURNS_DEEP_STUBS);
        BrowserType chromium = playwright.chromium();

        AbstractBrowserManager.connect(playwright, config);

        verify(chromium).connectOverCDP(eq("http://127.0.0.1:9222"), any());
    }

    @Test
    void shouldRejectConnectWithoutEndpoint() {
        assertThatThrownBy(() -> AbstractBrowserManager.connect(
                mock(Playwright.class), PlaywrightStaticConfig.builder().build()))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("cdpEndpoint");
    }
}
