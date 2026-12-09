package com.hzj.playwright.core.detector.challenge.impl;

import com.hzj.playwright.core.detector.challenge.AbstractChallengeDetector;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import lombok.Builder;

import java.util.List;

/**
 * 人机校验检测器：滑块、点选、以及整页装进 iframe 的风控 punish 页。
 *
 * <h2>判定维度</h2>
 * <ol>
 *     <li>URL 特征：默认关闭（各站点 punish 路径不同），由站点层提供
 *         （淘宝是 {@code _____tmd_____ / punish / x5sec}）；</li>
 *     <li>可见 iframe 的 src：兼容校验弹层刚插入、内容还没加载完的情况；</li>
 *     <li>选择器：默认关闭。{@code #nc_1_wrapper} / {@code #baxia-dialog} 这类是站点
 *         风控组件的命名，属于站点知识，由站点层注入；</li>
 *     <li>可见文案：跨站点通用部分，内置 18 条中英文文案，其余维度靠站点层补。</li>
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
     * 构造人机校验检测器；参数传 {@code null} 表示使用默认值，传空列表表示关闭该维度。
     *
     * <p><b>选择器默认关闭</b>：{@code #nc_1_wrapper}、{@code #baxia-dialog} 这类结构属于
     * 具体站点的风控组件命名，不是跨站点知识，因此内置实现不提供任何选择器，由站点层
     * （例如 {@code TaobaoSelectors}）通过 {@link #HumanVerificationDetector(List, List, List)}
     * 注入。这样本类只剩「跨站点文案 + 扫描机制」，不掺杂任何站点特征。</p>
     *
     * @param keywords    页面可见文案关键词
     * @param selectors   校验容器选择器，{@code null} 表示不启用该维度
     * @param urlPatterns URL 片段（同时用于子 frame 地址与可见 iframe src）
     */
    @Builder
    public HumanVerificationDetector(List<String> keywords, List<String> selectors, List<String> urlPatterns) {
        super(keywords == null ? DEFAULT_KEYWORDS : keywords,
                selectors == null ? List.of() : selectors,
                urlPatterns == null ? List.of() : urlPatterns);
    }

    /**
     * 默认实例：只用内置关键词，选择器与 URL 特征由站点层补充。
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
