package com.hzj.test.config;

import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.BrowserLaunchMode;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.playwright.provider.entity.LaunchConfig;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

/**
 * 示例工程的双层 Provider 配置。
 *
 * <p><b>静态配置</b>在浏览器启动时读取一次；<b>运行时配置</b>在每次创建 Context 时读取，
 * 因此把 storageStatePath 放进可刷新的引用里，人工导入登录态后下一次任务即可生效，
 * 不需要重启应用。</p>
 *
 * <p>启动模式由 {@code playwright.launch-mode} 显式选择：LAUNCH 读 launch 参数，
 * CDP 读 cdp 参数，两种参数互不混用。</p>
 */
@Configuration
public class PlaywrightProviderConfig {

    /**
     * 可刷新的运行时配置：Provider 每次返回当前引用，下一次 newPage 即生效。
     */
    private final AtomicReference<PlaywrightRuntimeConfig> runtimeConfig =
            new AtomicReference<>(buildRuntimeConfig(null));

    /**
     * 启动期静态配置：按 launch-mode 组装对应模式的参数。
     */
    @Bean
    public PlaywrightStaticConfigProvider playwrightStaticConfigProvider(
            @Value("${playwright.launch-mode:LAUNCH}") String launchMode,
            @Value("${playwright.cdp-endpoint:}") String cdpEndpoint,
            @Value("${playwright.channel:chrome}") String channel) {
        BrowserLaunchMode mode = parseMode(launchMode);
        PlaywrightStaticConfig.PlaywrightStaticConfigBuilder builder =
                PlaywrightStaticConfig.builder().launchMode(mode);
        if (mode == BrowserLaunchMode.CDP) {
            builder.cdp(CdpConfig.builder()
                    .endpoint(StringUtils.hasText(cdpEndpoint) ? cdpEndpoint.trim() : null)
                    .build());
        } else {
            builder.launch(LaunchConfig.builder()
                    .channel(StringUtils.hasText(channel) ? channel.trim() : null)
                    // 有头模式方便人工在窗口里拖滑块
                    .headless(false)
                    .build());
        }
        PlaywrightStaticConfig staticConfig = builder.build();
        return () -> staticConfig;
    }

    private static BrowserLaunchMode parseMode(String value) {
        if (!StringUtils.hasText(value)) {
            return BrowserLaunchMode.LAUNCH;
        }
        try {
            return BrowserLaunchMode.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("playwright.launch-mode 只能是 LAUNCH 或 CDP，当前值: " + value, e);
        }
    }

    /**
     * 运行时任务配置 Provider。应用启动时若配置了 store-state-path 则预先载入。
     */
    @Bean
    public PlaywrightRuntimeConfigProvider playwrightRuntimeConfigProvider(
            @Value("${playwright.storage-state-path:}") String storageStatePath) {
        if (StringUtils.hasText(storageStatePath)) {
            runtimeConfig.set(buildRuntimeConfig(storageStatePath.trim()));
        }
        return runtimeConfig::get;
    }

    /**
     * 让后续任务使用指定 storageState 文件。
     *
     * @param path storageState 路径，传空表示不再加载登录态
     * @return 当前生效的登录态路径，空表示未加载
     */
    public String activateStorageState(String path) {
        String normalized = StringUtils.hasText(path) ? path.trim() : null;
        runtimeConfig.set(buildRuntimeConfig(normalized));
        return activeStorageStatePath();
    }

    /**
     * 当前生效的登录态文件路径。
     */
    public String activeStorageStatePath() {
        return runtimeConfig.get().getStorageStatePath();
    }

    /**
     * 直接替换运行时配置，调试其他字段（UA、视口、代理等）时用。
     */
    public void refreshRuntimeConfig(UnaryOperator<PlaywrightRuntimeConfig> updater) {
        runtimeConfig.updateAndGet(current -> {
            PlaywrightRuntimeConfig next = updater.apply(current);
            return next == null ? current : next;
        });
    }

    /**
     * 构建运行时配置：中文语言 / 上海时区，降低与站点预期的环境偏差。
     */
    private static PlaywrightRuntimeConfig buildRuntimeConfig(String storageStatePath) {
        return PlaywrightRuntimeConfig.builder()
                .storageStatePath(storageStatePath)
                .locale("zh-CN")
                .timezoneId("Asia/Shanghai")
                .build();
    }
}
