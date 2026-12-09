package com.hzj.playwright.config;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.ChallengeDetectorManager;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import java.util.ArrayList;
import java.util.List;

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
     * 检测器链的 Bean 名称；自动收集检测器时要按名字排除自己，
     * 否则链会把自己当成员去实例化，触发循环依赖。
     */
    private static final String CHALLENGE_MANAGER_BEAN_NAME = "playwrightChallengeDetectorManager";

    /**
     * 注册人机校验检测器链。
     *
     * <p>容器里所有 {@link ChallengeDetector} Bean 都会被收进链里，按 {@code order()} 顺序执行；
     * 一个自定义检测器 Bean 都不提供时退回默认链（人机校验 + 验证码）。</p>
     *
     * <p>{@link ChallengeDetectorManager} 自身也实现了 {@link ChallengeDetector}，
     * 所以这里先按名字排除自己再取 Bean：{@code ObjectProvider.orderedStream()} 会连自己一起
     * 实例化，导致 {@code BeanCurrentlyInCreationException}。</p>
     *
     * @param beanFactory Bean 工厂，用于按类型拿检测器名称
     * @return 检测器链
     */
    @Bean(name = CHALLENGE_MANAGER_BEAN_NAME)
    @ConditionalOnMissingBean(ChallengeDetectorManager.class)
    public ChallengeDetectorManager playwrightChallengeDetectorManager(
            ConfigurableListableBeanFactory beanFactory) {
        List<ChallengeDetector> custom = new ArrayList<>();
        for (String beanName : beanFactory.getBeanNamesForType(ChallengeDetector.class, true, false)) {
            if (CHALLENGE_MANAGER_BEAN_NAME.equals(beanName)) {
                continue;
            }
            custom.add(beanFactory.getBean(beanName, ChallengeDetector.class));
        }
        return custom.isEmpty()
                ? ChallengeDetectorManager.defaults()
                : new ChallengeDetectorManager(custom);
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
