package com.ecommerce.data.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 任务异常通知：只写日志。
 *
 * <p><b>为什么必须有这个 Bean</b>：{@code playwright-spring-boot-starter} 只定义
 * {@link TaskNotifier} 接口，不提供默认实现 —— 通知渠道属于使用方业务。
 * 单机版不注入它就没法构造「人工接管」的任务选项，而人工接管正是 CDP 模式
 * 唯一可行的失败处理方式（滑块只能在真人面前的浏览器里拖）。</p>
 *
 * <p>实现约定见接口注释：同步调用、必须轻量、抛异常会被框架吞掉。
 * 这里只打一行 warn，不做任何 IO。</p>
 */
@Slf4j
@Component
public class LogTaskNotifier implements TaskNotifier {

    /**
     * 记录一条任务异常通知。
     *
     * <p>只打阶段、异常类型与脱敏后的页面地址。不打印通知正文里的其它字段：
     * 那是业务数据，可能含商品信息与登录痕迹，日志不该成为第二份数据副本。</p>
     *
     * @param notification 通知内容
     */
    @Override
    public void notify(TaskNotification notification) {
        if (notification == null) {
            return;
        }
        log.warn("任务异常通知: stage={}, error={}, url={}",
                notification.getStage(),
                notification.getErrorType(),
                notification.getPageUrl());
    }
}
