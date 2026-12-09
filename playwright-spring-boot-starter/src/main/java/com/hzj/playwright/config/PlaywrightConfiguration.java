package com.hzj.playwright.config;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.ChallengeDetectorManager;
import com.hzj.playwright.core.detector.DetectorChains;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.PlaywrightStaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(PlaywrightConfiguration.class);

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
                                                   ObjectProvider<ActionGuard> guardProvider,
                                                   ObjectProvider<ChallengeDetectorManager> detectorProvider) {
        ActionGuard guard = guardProvider.getIfAvailable(DefaultActionGuard::new);
        return new DefaultBrowserManager(playwright, staticConfig, runtimeProvider, guard,
                detectorProvider.getIfAvailable());
    }

    /**
     * 检测器链的 Bean 名称；自动收集检测器时要按名字排除自己，
     * 否则链会把自己当成员去实例化，触发循环依赖。
     */
    private static final String CHALLENGE_MANAGER_BEAN_NAME = "playwrightChallengeDetectorManager";

    /**
     * 注册人机校验检测链——检测的唯一执行入口。
     *
     * <p>装配规则全部收敛在 {@link DetectorChains} 里：</p>
     * <ul>
     *     <li>容器内所有 {@link ChallengeDetector} Bean 自动收进链，这是外部扩展的唯一入口；</li>
     *     <li>内置的人机校验 / 验证码检测器只在
     *         {@link PlaywrightStaticConfig#resolveDetector()} 对应开关打开时注入，
     *         全关时链为空，检测恒为未命中；</li>
     *     <li>外部实现与内置实现同名时覆盖内置，站点层据此替换通用策略。</li>
     * </ul>
     *
     * <p>{@link ChallengeDetectorManager} 自身也实现了 {@link ChallengeDetector}，
     * 所以这里按名字 + 类型双重排除自己：{@code getBeanNamesForType} 会连自己一起返回，
     * 直接取值会导致 {@code BeanCurrentlyInCreationException}。</p>
     *
     * @param staticConfig 启动期静态配置，提供检测器开关
     * @param beanFactory  Bean 工厂，用于按类型收集外部检测器
     * @return 检测器链
     */
    @Bean(name = CHALLENGE_MANAGER_BEAN_NAME)
    @ConditionalOnMissingBean(ChallengeDetectorManager.class)
    public ChallengeDetectorManager playwrightChallengeDetectorManager(
            PlaywrightStaticConfig staticConfig,
            ConfigurableListableBeanFactory beanFactory) {
        List<ChallengeDetector> custom = new ArrayList<>();
        for (String beanName : beanFactory.getBeanNamesForType(ChallengeDetector.class, true, false)) {
            if (CHALLENGE_MANAGER_BEAN_NAME.equals(beanName)) {
                continue;
            }
            ChallengeDetector detector = beanFactory.getBean(beanName, ChallengeDetector.class);
            if (detector instanceof ChallengeDetectorManager) {
                log.debug("跳过容器内的检测链 Bean {}，避免链嵌套自身", beanName);
                continue;
            }
            custom.add(detector);
        }
        return DetectorChains.build(staticConfig.resolveDetector(), custom);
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
