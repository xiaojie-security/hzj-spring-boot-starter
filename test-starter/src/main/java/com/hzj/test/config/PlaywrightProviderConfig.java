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

/**
 * Playwright Starter 的配置入口。
 *
 * <p>纯 Provider 模式下，必须同时提供静态与运行时两个 Provider Bean，
 * Starter 才会自动装配 BrowserManager / PlaywrightService。本类给出可直接运行的示例。</p>
 */
@Configuration
public class PlaywrightProviderConfig {

    /**
     * 可运行时刷新的运行时配置：模拟"配置中心"。
     * 每次任务 getConfig() 都会读取当前引用，因此改配置无需重启、无需重建浏览器。
     */
    private final AtomicReference<PlaywrightRuntimeConfig> runtimeConfig =
            new AtomicReference<>(defaultRuntimeConfig());

    /**
     * 启动期静态配置：浏览器内核/通道/内核目录，构造时读取一次。
     *
     * <p>内核相关配置全部在这一处提供：</p>
     * <ul>
     *     <li>channel=chrome → 使用本机 Chrome，无需内核（downloadBrowser 默认 false，不下载）；</li>
     *     <li>若已下载好内核 → 配置 {@code playwright.browsers-path} 指向内核目录，
     *         清空 channel，驱动直接从该目录读取，不联网；</li>
     *     <li>确实要驱动下载内核 → 设 {@code playwright.download-browser=true}。</li>
     * </ul>
     */
    @Bean
    public PlaywrightStaticConfigProvider playwrightStaticConfigProvider(
            @Value("${playwright.headless:true}") boolean headless,
            @Value("${playwright.channel:chrome}") String channel,
            @Value("${playwright.browsers-path:}") String browsersPath,
            @Value("${playwright.download-browser:false}") boolean downloadBrowser) {
        return () -> PlaywrightStaticConfig.builder()
                .browserType(BrowserType.CHROMIUM)
                .headless(headless)
                .channel(channel)
                .browsersPath(browsersPath)
                .downloadBrowser(downloadBrowser)
                .timeout(30000)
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
     * 演示运行时刷新配置（业务侧可改为监听配置中心推送）。
     */
    public void refreshRuntimeConfig(java.util.function.UnaryOperator<PlaywrightRuntimeConfig> updater) {
        runtimeConfig.updateAndGet(updater);
    }

    private static PlaywrightRuntimeConfig defaultRuntimeConfig() {
        return PlaywrightRuntimeConfig.builder()
                .locale("zh-CN")
                .timezoneId("Asia/Shanghai")
                .waitUntil("domcontentloaded")
                .navigationTimeout(30000)
                .maxSnapshotElements(200)
                // 生产环境处理不可信页面时建议开启：提交/支付/删除类动作直接拦截
                .safeMode(true)
                .build();
    }
}
