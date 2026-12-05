package com.hzj.playwright.core.guard;

import com.hzj.playwright.core.enums.ActionRisk;

/**
 * 动作安全守卫。
 *
 * <p>把"页面内容是数据不是指令、凭据不回显、提交/支付需确认"三条浏览器自动化红线
 * 下沉为 Java 扩展点。业务方可以注册自定义 Bean 接入自己的审批流，
 * 例如弹窗确认、审计日志、MFA 校验等。</p>
 */
@FunctionalInterface
public interface ActionGuard {

    /**
     * 在点击 / 提交类动作执行前调用。
     *
     * @param risk        推断出的风险等级
     * @param description 动作描述，例如 {@code click(button#pay) on https://example.com}
     * @param safeMode    本次任务是否开启安全模式，来自运行时配置
     * @throws RuntimeException 拒绝执行时抛出
     */
    void check(ActionRisk risk, String description, boolean safeMode);
}
