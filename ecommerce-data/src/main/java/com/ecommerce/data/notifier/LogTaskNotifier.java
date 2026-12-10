package com.ecommerce.data.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.extern.slf4j.Slf4j;

/**
 * 任务通知：只写日志。
 *
 * <p>默认实现，也是「已经有日志平台」时最省事的做法。实现约定见
 * {@link TaskNotifier}：同步、轻量、抛异常会被框架吞掉。</p>
 *
 * <p>只打阶段、异常类型与脱敏后的页面地址。不打印其它字段：那是业务数据，
 * 日志不该成为第二份数据副本。</p>
 */
@Slf4j
public class LogTaskNotifier implements TaskNotifier {

    /**
     * 记录一条任务异常通知。
     *
     * @param notification 通知内容
     */
    @Override
    public void notify(TaskNotification notification) {
        if (notification == null) {
            return;
        }
        log.warn("任务异常通知: stage={}, error={}, url={}, attempt={}/{}",
                notification.getStage(),
                notification.getErrorType(),
                notification.getPageUrl(),
                notification.getAttempt(),
                notification.getMaxAttempts());
    }
}
