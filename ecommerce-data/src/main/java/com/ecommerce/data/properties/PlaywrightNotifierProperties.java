package com.ecommerce.data.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 任务通知配置。
 *
 * <p>单机版的场景很具体：<b>人就坐在这台机器前，滑块只能由他亲手拖</b>。
 * 所以通知的唯一形式是桌面弹窗 —— 日志和 HTTP 回调都要求有人主动去看另一个地方，
 * 而这时候人正盯着屏幕等结果。</p>
 *
 * <p>默认开启弹窗。无图形界面时实现会自动降级为日志，不需要在这里额外配置。</p>
 */
@Data
@ConfigurationProperties(prefix = "playwright.notifier")
@Component
public class PlaywrightNotifierProperties {

    /**
     * 是否启用通知，默认 true。
     *
     * <p>关掉时仍会注册一个空实现（{@code NoopTaskNotifier}），
     * 而不是不注册 Bean —— 业务代码按普通依赖注入 {@code TaskNotifier}，
     * 没有 Bean 就是启动失败。</p>
     */
    private boolean enabled = true;

    /**
     * 通知方式。
     */
    private Channel channel = Channel.DESKTOP;

    /**
     * 弹窗标题。
     */
    private String title = "淘宝采集";

    /**
     * 通知方式。
     */
    public enum Channel {

        /**
         * 系统托盘弹窗，默认。人在这台机器前时唯一有效的形式。
         */
        DESKTOP,

        /**
         * 只写日志。调试或静默期用，不弹窗但留痕。
         */
        LOG
    }
}
