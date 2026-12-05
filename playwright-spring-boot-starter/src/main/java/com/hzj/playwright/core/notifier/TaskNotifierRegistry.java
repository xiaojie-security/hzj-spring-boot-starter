package com.hzj.playwright.core.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通知器注册表：按运行时配置中的名称选择通知器并分发异常。
 *
 * <p>{@code taskNotifier} 为空时不通知；设置为 {@code *} 时通知全部已注册实现；
 * 设置为具体名称时只通知对应实现。未找到名称只记录告警，不影响任务。</p>
 */
public class TaskNotifierRegistry {

    /**
     * 广播所有已注册通知器的特殊名称。
     */
    public static final String ALL = "*";

    private static final Logger log = LoggerFactory.getLogger(TaskNotifierRegistry.class);

    private static final TaskNotifierRegistry NOOP = new TaskNotifierRegistry(Collections.emptyList());

    private final Map<String, TaskNotifier> notifiers;

    public TaskNotifierRegistry(Collection<TaskNotifier> notifiers) {
        Map<String, TaskNotifier> map = new LinkedHashMap<>();
        if (notifiers != null) {
            for (TaskNotifier notifier : notifiers) {
                if (notifier == null) {
                    continue;
                }
                String name = notifier.name();
                if (name == null || name.isBlank()) {
                    log.warn("TaskNotifier 名称为空，已忽略: {}", notifier.getClass().getName());
                    continue;
                }
                TaskNotifier previous = map.putIfAbsent(name, notifier);
                if (previous != null) {
                    log.warn("TaskNotifier 名称重复，已保留先注册的实现: {}", name);
                }
            }
        }
        this.notifiers = Collections.unmodifiableMap(map);
    }

    /**
     * 空注册表，用于未接入 Spring 的手工装配场景。
     *
     * @return 不做任何通知的注册表
     */
    public static TaskNotifierRegistry noop() {
        return NOOP;
    }

    /**
     * 按运行时配置分发通知。通知实现抛出的异常一律吞掉，绝不覆盖原任务异常。
     *
     * @param config       本次任务的运行时配置
     * @param notification 通知内容
     */
    public void publish(PlaywrightRuntimeConfig config, TaskNotification notification) {
        String name = config == null ? null : config.getTaskNotifier();
        if (name == null || name.isBlank() || notification == null) {
            return;
        }
        String target = name.trim();
        List<TaskNotifier> targets = new ArrayList<>();
        if (ALL.equals(target)) {
            targets.addAll(notifiers.values());
        } else {
            TaskNotifier notifier = notifiers.get(target);
            if (notifier == null) {
                log.warn("运行时配置指定的 TaskNotifier 不存在: {}，可选: {}", target, notifiers.keySet());
                return;
            }
            targets.add(notifier);
        }
        for (TaskNotifier notifier : targets) {
            try {
                notifier.notify(notification);
            } catch (RuntimeException e) {
                log.warn("TaskNotifier 通知失败，已忽略: {}", notifier.name(), e);
            }
        }
    }

    /**
     * 已注册的通知器名称，便于排查配置错误。
     *
     * @return 名称集合
     */
    public Collection<String> names() {
        return Collections.unmodifiableCollection(new ArrayList<>(notifiers.keySet()));
    }
}
