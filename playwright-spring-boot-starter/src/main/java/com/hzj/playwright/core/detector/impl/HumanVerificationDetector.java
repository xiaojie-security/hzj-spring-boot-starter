package com.hzj.playwright.core.detector.impl;

import com.hzj.playwright.core.detector.AbstractChallengeDetector;
import com.hzj.playwright.core.detector.enums.ChallengeType;
import lombok.Builder;

import java.util.List;

/**
 * 人机校验检测器：滑块、点选、以及整页装进 iframe 的风控 punish 页。
 *
 * <h2>判定维度</h2>
 * <ol>
 *     <li>URL 特征：默认关闭（各站点 punish 路径不同），淘宝在
 *         {@code TaobaoSelectors} 里配置 {@code _____tmd_____ / punish / x5sec}；</li>
 *     <li>可见 iframe 的 src：兼容校验弹层刚插入、内容还没加载完的情况；</li>
 *     <li>选择器：nocc 滑块容器（{@code #nc_1_wrapper} / {@code .nc-container}）与
 *         baxia 弹窗（{@code #baxia-dialog}）；</li>
 *     <li>可见文案：文案相对稳定的站点兜底。</li>
 * </ol>
 *
 * <p><b>只看可见作用域</b>：验证通过后淘宝会把 punish iframe 隐藏而非移除，
 * 隐藏 frame 的 {@code body.innerText} 仍能读到「请拖动下方滑块」。
 * 如果不过滤可见性，人工拖完滑块后这里会一直判定「校验未解除」，直到等待超时——
 * 这正是「界面已经没有验证了但日志还在刷人机校验」的根因。</p>
 */
public class HumanVerificationDetector extends AbstractChallengeDetector {

    /**
     * 默认关键词：只放明确要求「完成验证」的文案，避免把登录页常见的「获取验证码」误判。
     */
    public static final List<String> DEFAULT_KEYWORDS = List.of(
            "请完成安全验证",
            "请完成验证",
            "请完成下列验证",
            "安全验证",
            "滑动验证",
            "拖动滑块",
            "拖动下方滑块",
            "按住滑块",
            "请按住滑块",
            "拖动到最右边",
            "以确保正常访问",
            "人机验证",
            "行为验证",
            "点击完成验证",
            "验证失败，请重试",
            "verify you are human",
            "are you a robot",
            "unusual traffic");

    /**
     * 默认选择器：nocc 滑块与 baxia 风控弹窗，均为跨站点通用结构。
     */
    public static final List<String> DEFAULT_SELECTORS = List.of(
            "#baxia-dialog",
            ".baxia-dialog",
            "#baxia-dialog-content",
            "#nc_1_wrapper",
            ".nc-container",
            ".nc_scale",
            "#nocaptcha",
            "iframe[src*=\"punish\"]",
            "iframe[src*=\"_____tmd_____\"]");

    /**
     * 构造人机校验检测器；参数传 {@code null} 表示使用默认值，传空列表表示关闭该维度。
     *
     * @param keywords    页面可见文案关键词
     * @param selectors   校验容器选择器
     * @param urlPatterns URL 片段（同时用于子 frame 地址与可见 iframe src）
     */
    @Builder
    public HumanVerificationDetector(List<String> keywords, List<String> selectors, List<String> urlPatterns) {
        super(keywords == null ? DEFAULT_KEYWORDS : keywords,
                selectors == null ? DEFAULT_SELECTORS : selectors,
                urlPatterns == null ? List.of() : urlPatterns);
    }

    /**
     * 默认实例：内置关键词与选择器，URL 特征关闭。
     *
     * @return 检测器
     */
    public static HumanVerificationDetector defaults() {
        return new HumanVerificationDetector(null, null, null);
    }

    @Override
    protected ChallengeType challengeType() {
        return ChallengeType.HUMAN_VERIFICATION;
    }

    @Override
    public String name() {
        return "human-verification";
    }

    @Override
    public int order() {
        return 10;
    }
}
