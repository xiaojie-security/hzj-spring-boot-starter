package com.hzj.playwright.config;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.notifier.TaskNotifierRegistry;
import com.hzj.playwright.core.service.PlaywrightService;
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
     * 注册底层 Playwright 驱动实例。
     *
     * @return Playwright 实例
     */
    /**
     * 启动期静态配置：读取一次，供 Playwright 实例与 BrowserManager 共享。
     *
     * <p>{@code browsersPath} 字段在此处决定驱动从哪个目录读取已下载的内核。</p>
     */
    @Bean
    @ConditionalOnMissingBean(PlaywrightStaticConfig.class)
    public PlaywrightStaticConfig playwrightStaticConfig(PlaywrightStaticConfigProvider staticProvider) {
        PlaywrightStaticConfig config = staticProvider.getConfig();
        return config == null ? new PlaywrightStaticConfig() : config;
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
     * 注册通知器注册表，收集使用方提供的所有 TaskNotifier Bean。
     *
     * @param notifierProvider 通知器提供者
     * @return 注册表
     */
    @Bean
    @ConditionalOnMissingBean(TaskNotifierRegistry.class)
    public TaskNotifierRegistry playwrightTaskNotifierRegistry(ObjectProvider<TaskNotifier> notifierProvider) {
        return new TaskNotifierRegistry(notifierProvider.orderedStream().toList());
    }

    /**
     * 注册浏览器管理器。
     *
     * @param playwright        底层驱动
     * @param staticConfig      启动期静态配置（与驱动共享，只读取一次）
     * @param runtimeProvider   运行时任务配置提供者
     * @param guardProvider     动作守卫
     * @param notifierRegistry  任务异常通知器注册表
     * @return 浏览器管理器
     */
    @Bean(name = AbstractBrowserManager.BROWSER_MANAGER_BEAN_NAME, destroyMethod = "close")
    @ConditionalOnMissingBean(BrowserManager.class)
    @Lazy
    public BrowserManager playwrightBrowserManager(Playwright playwright,
                                                   PlaywrightStaticConfig staticConfig,
                                                   PlaywrightRuntimeConfigProvider runtimeProvider,
                                                   ObjectProvider<ActionGuard> guardProvider,
                                                   TaskNotifierRegistry notifierRegistry) {
        ActionGuard guard = guardProvider.getIfAvailable(DefaultActionGuard::new);
        return new DefaultBrowserManager(playwright, staticConfig, runtimeProvider, guard, notifierRegistry);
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
}
