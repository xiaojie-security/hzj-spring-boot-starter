package com.hzj.playwright.provider.entity;

/**
 * 页面导航等待策略。
 *
 * <p>对应底层 Playwright 的 {@code WaitUntilState}，用于约束配置取值，
 * 避免字符串拼错在运行时才暴露。枚举名与底层枚举一致，便于直接映射。</p>
 */
public enum WaitUntil {

    /**
     * 等待 load 事件。
     */
    LOAD("load"),

    /**
     * 等待 DOMContentLoaded 事件。
     */
    DOMCONTENTLOADED("domcontentloaded"),

    /**
     * 等待网络空闲（一段时间内无网络连接）。
     */
    NETWORKIDLE("networkidle"),

    /**
     * 只等待收到响应并提交导航。
     */
    COMMIT("commit");

    private final String value;

    WaitUntil(String value) {
        this.value = value;
    }

    /**
     * 返回配置中使用的字符串值。
     *
     * @return load / domcontentloaded / networkidle / commit
     */
    public String value() {
        return value;
    }
}
