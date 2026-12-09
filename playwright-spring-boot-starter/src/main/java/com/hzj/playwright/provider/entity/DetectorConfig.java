package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 人机校验检测器开关，随 {@link PlaywrightStaticConfig} 在启动阶段读取一次。
 *
 * <p>只控制 Starter 内置的两个默认检测器是否参与装配，不影响使用方自己实现并注册为
 * Bean 的 {@code ChallengeDetector}——外部扩展始终生效，配置只决定「默认兜底要不要」。</p>
 *
 * <p>三项全关（或 {@link #enabled} 为 false 且没有任何外部检测器）时，检测链为空，
 * 检测直接返回「未命中」，页面不会因为检测逻辑被阻断。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DetectorConfig {

    /**
     * 总开关，默认开启；关闭后不再注入内置的人机校验与验证码检测器。
     */
    @Builder.Default
    private boolean enabled = true;

    /**
     * 是否注入内置的人机校验检测器（滑块 / 风控 punish 页），默认开启。
     */
    @Builder.Default
    private boolean humanVerification = true;

    /**
     * 是否注入内置的验证码检测器（图形 / 短信验证码），默认开启。
     */
    @Builder.Default
    private boolean captcha = true;

    /**
     * 是否至少开启了一个内置检测器。
     *
     * @return true 表示总开关打开且至少有一项子开关打开
     */
    public boolean hasBuiltIn() {
        return enabled && (humanVerification || captcha);
    }
}
