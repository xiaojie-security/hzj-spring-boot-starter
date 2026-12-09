package com.hzj.playwright.core.detector.challenge.impl;

import com.hzj.playwright.core.detector.challenge.AbstractChallengeDetector;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import lombok.Builder;

import java.util.List;

/**
 * 验证码检测器：图形验证码、短信验证码、验证码报错提示。
 *
 * <p>与人机校验的区别在于「要不要人输入内容」：滑块只需拖动，验证码需要输入字符。
 * 拆成两个检测器后，调用方可以按类型分流——滑块等人工，验证码可以直接判失败并换会话，
 * 也可以通知人工输入。</p>
 *
 * <p>这里同样只看可见作用域：表单里常驻一个隐藏的验证码容器，登录成功后仍在 DOM 里，
 * 不过滤可见性会被反复误判。</p>
 */
public class CaptchaDetector extends AbstractChallengeDetector {

    /**
     * 默认关键词：验证码相关的提示与报错。
     */
    public static final List<String> DEFAULT_KEYWORDS = List.of(
            "验证码错误",
            "验证码不正确",
            "验证码已过期",
            "验证码输入错误",
            "请输入验证码",
            "图形验证码",
            "图片验证码",
            "短信验证码",
            "captcha",
            "verification code",
            "security code");

    /**
     * 默认选择器：验证码输入框与验证码图片的通用命名。
     *
     * <p>只放跨站点的命名习惯；{@code #J_CheckCode} 这类站点专有 id 由站点层
     * （{@code TaobaoSelectors}）注入，内置实现不掺站点特征。</p>
     */
    public static final List<String> DEFAULT_SELECTORS = List.of(
            "#captcha",
            "input[name*=\"captcha\"]",
            "input[id*=\"captcha\"]",
            "img[src*=\"captcha\"]",
            "img[src*=\"verifycode\"]",
            "img[src*=\"checkcode\"]",
            ".verify-code",
            "[class*=\"captcha\"]");

    /**
     * 构造验证码检测器；参数传 {@code null} 表示使用默认值，传空列表表示关闭该维度。
     *
     * @param keywords    页面可见文案关键词
     * @param selectors   验证码容器 / 输入框选择器
     * @param urlPatterns URL 片段（同时用于子 frame 地址与可见 iframe src）
     */
    @Builder
    public CaptchaDetector(List<String> keywords, List<String> selectors, List<String> urlPatterns) {
        super(keywords == null ? DEFAULT_KEYWORDS : keywords,
                selectors == null ? DEFAULT_SELECTORS : selectors,
                urlPatterns == null ? List.of() : urlPatterns);
    }

    /**
     * 默认实例：内置关键词与选择器，URL 特征关闭。
     *
     * @return 检测器
     */
    public static CaptchaDetector defaults() {
        return new CaptchaDetector(null, null, null);
    }

    @Override
    protected ChallengeType challengeType() {
        return ChallengeType.CAPTCHA;
    }

    @Override
    public String name() {
        return "captcha";
    }

    @Override
    public int order() {
        return 20;
    }
}
