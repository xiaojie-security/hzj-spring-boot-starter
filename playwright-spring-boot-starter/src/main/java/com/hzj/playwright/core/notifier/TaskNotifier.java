package com.hzj.playwright.core.notifier;

import com.hzj.playwright.core.entity.TaskNotification;

/**
 * 任务异常通知器扩展点。
 *
 * <p>由调用方在每次执行任务时直接传入，例如
 * {@code service.execute(myNotifier, page -> ...)}。Starter 只负责在任务失败时
 * 组装 {@link TaskNotification} 并调用，不绑定任何通知渠道。</p>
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
     * 接收一条任务异常通知。
     *
     * @param notification 通知内容
     */
    void notify(TaskNotification notification);
}
