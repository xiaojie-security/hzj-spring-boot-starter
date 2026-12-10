package com.ecommerce.data.config;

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

/**
 * 单机版的双层 Provider 配置。
 *
 * <p>{@code playwright-spring-boot-starter} 采用纯 Provider 模式，没有基于配置文件的兜底，
 * 必须由使用方提供 {@link PlaywrightStaticConfigProvider} 与
 * {@link PlaywrightRuntimeConfigProvider} 两个 Bean 才会装配。本类就是单机版的那一份。</p>
 *
 * <p><b>为什么端点写在配置文件里</b>：单机部署一个进程只对接一台浏览器，端点在一处给出即可。
 * 让每个请求都传一遍端点会多出第二个来源，还会带来「客户端填错地址、服务器静默连到自己」
 * 这类问题。多客户机场景需要的是上层的会话表（按 {@code sessionId} 解析出回环端口），
 * 不是把端点塞回请求参数。</p>
 *
 * <p><b>配置缺失即启动失败</b>：{@code launch-mode=CDP} 而 {@code cdp.endpoint} 为空时，
 * {@code AbstractBrowserManager#validate} 会直接抛异常，不会退化成「本机悄悄开一个无头浏览器」。</p>
 */
@Configuration
public class PlaywrightProviderConfig {

    /**
     * 启动期静态配置：决定自行启动还是接管，以及接管哪一个端点。
     *
     * @param launchMode  启动模式，LAUNCH 或 CDP
     * @param channel     系统浏览器通道，仅 LAUNCH 模式使用
     * @param cdpEndpoint 接管端点，仅 CDP 模式使用，必填
     * @param cdpTimeout  建连超时（毫秒），跨公网隧道握手慢，不要给太小
     * @return 静态配置提供者
     */
    @Bean
    public PlaywrightStaticConfigProvider playwrightStaticConfigProvider(
            @Value("${playwright.launch-mode:CDP}") String launchMode,
            @Value("${playwright.channel:chrome}") String channel,
            @Value("${playwright.cdp.endpoint:}") String cdpEndpoint,
            @Value("${playwright.cdp.timeout:30000}") double cdpTimeout) {

        BrowserLaunchMode mode = parseMode(launchMode);
        PlaywrightStaticConfig.PlaywrightStaticConfigBuilder builder =
                PlaywrightStaticConfig.builder().launchMode(mode);

        if (mode == BrowserLaunchMode.LAUNCH) {
            builder.launch(LaunchConfig.builder()
                    .channel(textOrNull(channel))
                    .build());
        } else {
            builder.cdp(CdpConfig.builder()
                    .endpoint(textOrNull(cdpEndpoint))
                    .timeout(cdpTimeout)
                    .build());
        }
        PlaywrightStaticConfig config = builder.build();
        return () -> config;
    }

    /**
     * 运行时配置：每次创建 Context 时读取。
     *
     * <p>CDP 模式下视口、UA 这些参数对已有页面没有影响（上下文是接管来的），
     * 真正生效的是页面级超时，那由静态配置的 {@code launch.timeout} 决定。
     * 这里只保留语言与时区，尽量贴近站点预期。</p>
     *
     * @param locale           语言环境
     * @param timezoneId       时区
     * @param storageStatePath 登录态文件，仅 LAUNCH 模式有意义
     * @return 运行时配置提供者
     */
    @Bean
    public PlaywrightRuntimeConfigProvider playwrightRuntimeConfigProvider(
            @Value("${playwright.locale:zh-CN}") String locale,
            @Value("${playwright.timezone:Asia/Shanghai}") String timezoneId,
            @Value("${playwright.storage-state-path:}") String storageStatePath) {

        PlaywrightRuntimeConfig config = PlaywrightRuntimeConfig.builder()
                .locale(textOrNull(locale))
                .timezoneId(textOrNull(timezoneId))
                .storageStatePath(textOrNull(storageStatePath))
                .build();
        return () -> config;
    }

    /**
     * 解析启动模式，非法值直接失败而不是回落默认值。
     */
    private static BrowserLaunchMode parseMode(String value) {
        if (!StringUtils.hasText(value)) {
            return BrowserLaunchMode.CDP;
        }
        try {
            return BrowserLaunchMode.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "playwright.launch-mode 只能是 LAUNCH 或 CDP，当前值: " + value, e);
        }
    }

    /**
     * 空白字符串转 null，避免把 {@code ""} 当成有效配置传下去。
     */
    private static String textOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
