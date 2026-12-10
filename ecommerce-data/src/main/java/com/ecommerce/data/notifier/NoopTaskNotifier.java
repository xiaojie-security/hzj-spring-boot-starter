package com.ecommerce.data.notifier;

import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;

/**
 * 空通知器：通知被关掉时用它占位。
 *
 * <p><b>为什么不干脆不注册 Bean</b>：注入点（{@code TaobaoServiceImpl}）按普通依赖注入
 * {@link TaskNotifier}，没有 Bean 就是启动失败。把「关闭通知」表达成一个什么都不做的实现，
 * 比让业务代码到处判空干净。</p>
 */
public enum NoopTaskNotifier implements TaskNotifier {

    /**
     * 单例。
     */
    INSTANCE;

    @Override
    public void notify(TaskNotification notification) {
        // 通知已关闭，有意不做任何事
    }
}
