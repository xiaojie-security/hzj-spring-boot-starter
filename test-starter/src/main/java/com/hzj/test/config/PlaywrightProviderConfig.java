package com.hzj.test.config;

import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.BrowserType;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.atomic.AtomicReference;


@Configuration
public class PlaywrightProviderConfig {

    /**
     * 可运行时刷新的运行时配置：每次任务 getConfig() 读取当前引用。
     */
    private final AtomicReference<PlaywrightRuntimeConfig> runtimeConfig =
            new AtomicReference<>(PlaywrightRuntimeConfig.builder().build());

    @Bean
    public PlaywrightStaticConfigProvider playwrightStaticConfigProvider() {
        return () -> PlaywrightStaticConfig.builder()
                .channel("chrome")
                .executablePath("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe")
                .browsersPath("")
                .build();
    }

    /**
     * 运行时任务配置 Provider：每次 newPage() 时调用，不同任务可拿到不同配置。
     */
    @Bean
    public PlaywrightRuntimeConfigProvider playwrightRuntimeConfigProvider() {
        return runtimeConfig::get;
    }

    /**
     * 演示运行时刷新配置：下一次任务即生效，无需重启或重建浏览器。
     */
    public void refreshRuntimeConfig(java.util.function.UnaryOperator<PlaywrightRuntimeConfig> updater) {
        runtimeConfig.updateAndGet(updater);
    }

}
