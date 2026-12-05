package com.hzj.test.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 示例通知器：把任务异常打印到日志并保存在内存中，方便通过接口查看。
 *
 * <p>真实项目只需实现 {@link TaskNotifier} 并注册为 Spring Bean，
 * 在 notify() 中接入企业微信 / 钉钉 / 邮件 / 短信即可。</p>
 */
@Component
public class DemoTaskNotifier implements TaskNotifier {

    private static final Logger log = LoggerFactory.getLogger(DemoTaskNotifier.class);

    private final List<TaskNotification> history = new CopyOnWriteArrayList<>();

    @Override
    public void notify(TaskNotification notification) {
        log.warn("任务异常通知: taskId={}, stage={}, pageNo={}, url={}, attempt={}/{}, willRetry={}, error={}: {}",
                notification.getTaskId(), notification.getStage(), notification.getPageNo(),
                notification.getPageUrl(),
                notification.getAttempt(), notification.getMaxAttempts(), notification.isWillRetry(),
                notification.getErrorType(), notification.getMessage());
        history.add(notification);
    }

    /**
     * 返回最近的通知摘要，避免把异常对象直接序列化到响应中。
     *
     * @return 通知摘要列表
     */
    public List<Map<String, Object>> summaries() {
        return history.stream()
                .map(notification -> {
                    Map<String, Object> summary = new LinkedHashMap<>();
                    summary.put("taskId", notification.getTaskId());
                    summary.put("stage", notification.getStage());
                    summary.put("pageNo", notification.getPageNo());
                    summary.put("pageUrl", notification.getPageUrl() == null ? "" : notification.getPageUrl());
                    summary.put("errorType", notification.getErrorType());
                    summary.put("message", notification.getMessage() == null ? "" : notification.getMessage());
                    summary.put("attempt", notification.getAttempt());
                    summary.put("maxAttempts", notification.getMaxAttempts());
                    summary.put("willRetry", notification.isWillRetry());
                    summary.put("retryDelayMillis", notification.getRetryDelayMillis());
                    summary.put("timestamp", notification.getTimestamp());
                    return summary;
                })
                .toList();
    }
}
