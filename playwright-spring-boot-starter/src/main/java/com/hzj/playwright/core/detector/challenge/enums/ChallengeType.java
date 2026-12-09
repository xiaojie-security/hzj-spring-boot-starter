package com.hzj.playwright.core.detector.challenge.enums;

/**
 * 人机校验的类型。
 *
 * <p>检测器链里每个检测器只负责一类校验，命中结果带上类型，
 * 调用方便能按类型决定后续动作（例如滑块等人工、验证码直接失败、风控页换 IP）。</p>
 */
public enum ChallengeType {

    /**
     * 图形 / 短信验证码：需要输入字符或数字。
     */
    CAPTCHA("验证码"),

    /**
     * 人机校验：滑块、点选、风控 punish 页，只要求「证明是真人」。
     */
    HUMAN_VERIFICATION("人机校验");

    private final String label;

    ChallengeType(String label) {
        this.label = label;
    }

    /**
     * 中文名称，用于日志与异常文案。
     *
     * @return 中文名称
     */
    public String label() {
        return label;
    }
}
