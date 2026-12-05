package com.hzj.playwright.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 结构化快照中的元素引用。
 *
 * <p>与 Agent 浏览器自动化基座的元素引用契约保持一致：每个可交互元素分配一个
 * {@code @eN} 引用，并附带可直接用于 Playwright 的定位提示与风险标记。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ElementRef {

    /**
     * 元素引用，例如 {@code @e12}。
     */
    private String ref;

    /**
     * 标签名，小写。
     */
    private String tag;

    /**
     * ARIA role，缺省时由标签推断。
     */
    private String role;

    /**
     * 元素可见文本，凭据字段永远为空。
     */
    private String text;

    /**
     * Playwright 定位器提示，例如 {@code css=button#submit}、{@code text=登录}。
     */
    private String playwrightHint;

    /**
     * 内部使用的 CSS 选择器。
     */
    private String selector;

    /**
     * 风险标记集合：credential_field / submits_form / payment_action /
     * possible_prompt_injection / destructive_action / external_send。
     */
    @Builder.Default
    private Set<String> flags = new LinkedHashSet<>();

    /**
     * 是否为凭据输入框。
     */
    public boolean isCredential() {
        return flags != null && flags.contains("credential_field");
    }

    /**
     * 是否为表单提交元素。
     */
    public boolean isSubmit() {
        return flags != null && flags.contains("submits_form");
    }

    /**
     * 是否为支付类元素。
     */
    public boolean isPayment() {
        return flags != null && flags.contains("payment_action");
    }

    /**
     * 是否存在疑似提示注入。
     */
    public boolean isInjection() {
        return flags != null && flags.contains("possible_prompt_injection");
    }
}
