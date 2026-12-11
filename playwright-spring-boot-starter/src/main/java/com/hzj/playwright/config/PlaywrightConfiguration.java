package com.hzj.playwright.config;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.service.BrowserHealthService;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.core.service.impl.DefaultBrowserHealthService;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

/**
 * Playwright 自动装配。
 *
 * <p>与 wechat starter 一致，仅当使用方同时提供
 * {@link PlaywrightStaticConfigProvider} 与 {@link PlaywrightRuntimeConfigProvider}
 * 时才会装配，不提供基于配置文件的默认兜底。</p>
 *
 * <p>默认装配三层对象，均可被使用方自定义 Bean 覆盖：</p>
 * <ol>
 *     <li>{@link Playwright}：底层驱动，随容器关闭；</li>
 *     <li>{@link BrowserManager}：浏览器生命周期与 Context 隔离；</li>
 *     <li>{@link PlaywrightService}：面向业务的一行式采集 API。</li>
 * </ol>
 */
@AutoConfiguration
@ConditionalOnBean({PlaywrightStaticConfigProvider.class, PlaywrightRuntimeConfigProvider.class})
public class PlaywrightConfiguration {

    /**
     * 启动期静态配置：读取一次，供 Playwright 实例与 BrowserManager 共享。
     *
     * <p>{@code browsersPath} 字段在此处决定驱动从哪个目录读取已下载的内核。</p>
     *
     * <p>这里立刻校验模式与端点是否自洽。{@link BrowserManager} 是 {@code @Lazy} 的
     * （避免启动时就创建驱动），校验若只放在它的构造器里，「CDP 缺端点」就要等到第一次注入
     * 才暴露。校验只读配置对象，不碰浏览器，因此放在非惰性 Bean 上是安全的。</p>
     */
    @Bean
    @ConditionalOnMissingBean(PlaywrightStaticConfig.class)
    public PlaywrightStaticConfig playwrightStaticConfig(PlaywrightStaticConfigProvider staticProvider) {
        PlaywrightStaticConfig config = staticProvider.getConfig();
        PlaywrightStaticConfig resolved = config == null ? new PlaywrightStaticConfig() : config;
        AbstractBrowserManager.validate(resolved);
        return resolved;
    }

    @Bean(name = AbstractBrowserManager.PLAYWRIGHT_BEAN_NAME, destroyMethod = "close")
    @ConditionalOnMissingBean(Playwright.class)
    @Lazy
    public Playwright playwright(PlaywrightStaticConfig staticConfig) {
        return AbstractBrowserManager.assembly(staticConfig);
    }

    /**
     * 注册动作安全守卫，业务方可自定义 Bean 接入审批流。
     *
     * @return 动作守卫
     */
    @Bean
    @ConditionalOnMissingBean(ActionGuard.class)
    public ActionGuard playwrightActionGuard() {
        return new DefaultActionGuard();
    }

    /**
     * 注册浏览器管理器。
     *
     * @param playwright        底层驱动
     * @param staticConfig      启动期静态配置（与驱动共享，只读取一次）
     * @param runtimeProvider   运行时任务配置提供者
     * @param guardProvider     动作守卫
     * @return 浏览器管理器
     */
    @Bean(name = AbstractBrowserManager.BROWSER_MANAGER_BEAN_NAME, destroyMethod = "close")
    @ConditionalOnMissingBean(BrowserManager.class)
    @Lazy
    public BrowserManager playwrightBrowserManager(Playwright playwright,
                                                   PlaywrightStaticConfig staticConfig,
                                                   PlaywrightRuntimeConfigProvider runtimeProvider,
                                                   ObjectProvider<ActionGuard> guardProvider) {
        ActionGuard guard = guardProvider.getIfAvailable(DefaultActionGuard::new);
        return new DefaultBrowserManager(playwright, staticConfig, runtimeProvider, guard);
    }

    /**
     * 注册采集服务。
     *
     * @param browserManager 浏览器管理器
     * @return 采集服务
     */
    @Bean
    @ConditionalOnMissingBean(PlaywrightService.class)
    @Lazy
    public PlaywrightService playwrightService(BrowserManager browserManager) {
        return new DefaultPlaywrightService(browserManager);
    }

    /**
     * 注册浏览器健康探测服务。
     *
     * <p>只依赖启动期静态配置，不触发 Playwright 驱动或浏览器启动，因此即使探测对象是
     * 一台没起来的浏览器也能正常返回结构化结果。允许使用方自定义 Bean 覆盖。</p>
     *
     * @param staticConfig 启动期静态配置
     * @return 健康探测服务
     */
    @Bean
    @ConditionalOnMissingBean(BrowserHealthService.class)
    public BrowserHealthService browserHealthService(PlaywrightStaticConfig staticConfig) {
        return new DefaultBrowserHealthService(staticConfig);
    }
}
