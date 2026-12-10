package com.ecommerce.data.config;

import com.ecommerce.data.notifier.DesktopTaskNotifier;
import com.ecommerce.data.notifier.LogTaskNotifier;
import com.ecommerce.data.notifier.NoopTaskNotifier;
import com.hzj.playwright.core.notifier.TaskNotifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * 通知器按配置装配。
 *
 * <p>关键点只有一个：<b>任何配置都能拿到一个 Bean</b>。注入点不判空，
 * 缺 Bean 就是启动失败 —— 而通知恰恰是最容易被「先关掉」的部分，
 * 关掉时更不能让应用起不来。</p>
 */
class NotifierConfigurationTest {

    /**
     * 直接调用装配方法，不启动 Spring 上下文：这里要验的就是这段选择逻辑。
     */
    private final NotifierConfiguration configuration = new NotifierConfiguration();

    @Test
    @DisplayName("默认弹窗：单机版场景下人是唯一能拖滑块的人")
    void defaultIsDesktop() {
        TaskNotifier notifier = configuration.taskNotifier(new NotifierProperties());
        assertInstanceOf(DesktopTaskNotifier.class, notifier);
    }

    @Test
    @DisplayName("channel=LOG 时不弹窗，只留痕")
    void logChannel() {
        NotifierProperties properties = new NotifierProperties();
        properties.setChannel(NotifierProperties.Channel.LOG);
        assertInstanceOf(LogTaskNotifier.class, configuration.taskNotifier(properties));
    }

    @Test
    @DisplayName("关闭通知仍返回 Bean，避免注入失败")
    void disabledReturnsNoop() {
        NotifierProperties properties = new NotifierProperties();
        properties.setEnabled(false);
        assertInstanceOf(NoopTaskNotifier.class, configuration.taskNotifier(properties));
    }

    @Test
    @DisplayName("channel 留空按弹窗处理，不因半份配置启动失败")
    void nullChannelFallsBackToDesktop() {
        NotifierProperties properties = new NotifierProperties();
        properties.setChannel(null);
        assertInstanceOf(DesktopTaskNotifier.class, configuration.taskNotifier(properties));
    }
}
