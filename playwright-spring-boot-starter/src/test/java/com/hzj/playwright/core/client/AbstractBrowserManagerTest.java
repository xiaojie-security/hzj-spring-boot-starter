package com.hzj.playwright.core.client;

import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.BrowserType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
}
