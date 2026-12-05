package com.hzj.playwright.core.guard;

import com.hzj.playwright.core.enums.ActionRisk;
import com.hzj.playwright.exception.PlaywrightStarterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 默认动作守卫。
 *
 * <p>安全模式由本次任务的运行时配置决定：关闭时只记录告警日志，不阻断自动化；
 * 开启后表单提交、支付、删除、外发类动作直接拒绝。</p>
 */
public class DefaultActionGuard implements ActionGuard {

    private static final Logger log = LoggerFactory.getLogger(DefaultActionGuard.class);

    @Override
    public void check(ActionRisk risk, String description, boolean safeMode) {
        if (risk == null || risk == ActionRisk.NONE) {
            return;
        }
        String message = "检测到高风险动作 [" + risk + "]，目标：" + description;
        if (safeMode) {
            log.warn("{}，安全模式已拦截", message);
            throw new PlaywrightStarterException(message + "，安全模式已拦截；如确认执行请使用强制接口或自定义 ActionGuard");
        }
        log.warn("{}，当前为非安全模式，动作继续执行", message);
    }
}
