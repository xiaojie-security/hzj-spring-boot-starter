package com.hzj.playwright.core.enums;

/**
 * 动作风险等级。
 *
 * <p>由元素特征推断，用于在执行点击 / 提交前交给 {@code ActionGuard} 判定。</p>
 */
public enum ActionRisk {

    /**
     * 无风险：普通浏览、展开、翻页等。
     */
    NONE,

    /**
     * 表单提交：登录、注册、申请等。
     */
    SUBMIT_FORM,

    /**
     * 支付 / 下单 / 充值 / 转账。
     */
    PAYMENT,

    /**
     * 删除 / 修改不可逆数据。
     */
    DELETE,

    /**
     * 对外发出：发消息、发评论、发邮件。
     */
    EXTERNAL_SEND
}
