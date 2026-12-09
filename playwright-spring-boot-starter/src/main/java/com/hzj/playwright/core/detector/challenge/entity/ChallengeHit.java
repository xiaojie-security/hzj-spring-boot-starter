package com.hzj.playwright.core.detector.challenge.entity;

import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;

/**
 * 检测命中的结果。
 *
 * <p>相比只返回一个字符串原因，这里额外带上类型、命中的检测器和所在 frame 地址，
 * 便于日志定位「是谁判的、在哪个 frame 判的」，也便于调用方按类型分流。</p>
 *
 * @param type     校验类型
 * @param detector 命中的检测器名称
 * @param reason   命中依据，例如 {@code keyword:拖动下方滑块} / {@code frame-url:punish}
 * @param frameUrl 命中所在的 frame 地址（已去掉 query / fragment，避免 token 进日志），可为空
 */
public record ChallengeHit(ChallengeType type, String detector, String reason, String frameUrl) {

    /**
     * 构造命中结果。
     *
     * @param type     校验类型
     * @param detector 检测器名称
     * @param reason   命中依据
     * @param frameUrl frame 地址，可为空
     * @return 命中结果
     */
    public static ChallengeHit of(ChallengeType type, String detector, String reason, String frameUrl) {
        return new ChallengeHit(type, detector, reason, frameUrl);
    }

    /**
     * 可读的完整描述，用于日志与异常文案。
     *
     * @return 形如 {@code human-verification: frame-url:punish @ https://s.taobao.com/search}
     */
    public String describe() {
        StringBuilder sb = new StringBuilder(detector).append(": ").append(reason);
        if (frameUrl != null && !frameUrl.isBlank()) {
            sb.append(" @ ").append(frameUrl);
        }
        return sb.toString();
    }
}
