package com.hzj.playwright.core.notifier;

import com.hzj.playwright.core.entity.TaskNotification;

/**
 * 任务异常通知器扩展点。
 *
 * <p>Starter 只定义接口与触发时机，不绑定任何通知渠道。接入方实现本接口并注册为
 * Spring Bean，即可把异常推送到企业微信、钉钉、邮件、短信或内部告警平台。</p>
 *
 * <p>实现约定：</p>
 * <ul>
 *     <li>本方法在业务线程中同步调用，应保持轻量；耗时推送请自行异步化。</li>
 *     <li>通知失败不能影响原任务，框架会捕获并忽略实现抛出的异常。</li>
 *     <li>不要记录通知内容中的凭据；框架给出的页面 URL 已脱敏。</li>
 * </ul>
 */
@FunctionalInterface
public interface TaskNotifier {

    /**
     * 通知器名称，运行时配置按此名称选择通知器。默认取类名。
     *
     * @return 通知器名称
     */
    default String name() {
        return getClass().getSimpleName();
    }

    /**
     * 接收一条任务异常通知。
     *
     * @param notification 通知内容
     */
    void notify(TaskNotification notification);
}
