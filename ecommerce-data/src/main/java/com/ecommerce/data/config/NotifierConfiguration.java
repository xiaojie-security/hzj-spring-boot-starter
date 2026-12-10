package com.ecommerce.data.config;

import com.ecommerce.data.notifier.DesktopTaskNotifier;
import com.ecommerce.data.notifier.LogTaskNotifier;
import com.ecommerce.data.notifier.NoopTaskNotifier;
import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 任务通知器装配。
 *
 * <p>{@code playwright-spring-boot-starter} 只定义 {@link TaskNotifier} 接口，
 * 不提供任何默认实现 —— 通知渠道属于使用方业务。单机版在这里装配桌面弹窗，
 * 并且<b>总有一个 Bean</b>：注入点不写 {@code ObjectProvider}，缺 Bean 就是启动失败。</p>
 *
 * <p>用 {@code @ConditionalOnMissingBean} 留口子：以后要接企业微信或短信，
 * 自己声明一个 {@code TaskNotifier} Bean 就覆盖这里，不必改这个类。</p>
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(NotifierProperties.class)
public class NotifierConfiguration {

    /**
     * 按配置装配通知器。
     *
     * @param properties 通知配置
     * @return 通知器实现，永不为 null
     */
    @Bean
    @ConditionalOnMissingBean(TaskNotifier.class)
    public TaskNotifier taskNotifier(NotifierProperties properties) {
        if (!properties.isEnabled()) {
            log.info("任务通知已关闭（playwright.notifier.enabled=false）");
            return NoopTaskNotifier.INSTANCE;
        }
        if (properties.getChannel() == NotifierProperties.Channel.LOG) {
            log.info("任务通知方式: 日志");
            return new LogTaskNotifier();
        }
        log.info("任务通知方式: 桌面弹窗");
        return new DesktopTaskNotifier(properties.getTitle());
    }
}
