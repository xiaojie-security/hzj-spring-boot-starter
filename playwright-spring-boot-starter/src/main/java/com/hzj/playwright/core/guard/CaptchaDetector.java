package com.hzj.playwright.core.guard;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import lombok.Builder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;

/**
 * 人机校验检测器：按「URL 特征 → 选择器 → 可见文案」三路识别验证码 / 滑块页面。
 *
 * <p><b>只做检测，不做识别或绕过。</b>命中后由调用方决定是通知人工还是中断任务，
 * 常见的做法是调用 {@code PlaywrightPage.assertNoCaptcha(detector)} 抛
 * {@code HumanChallengeException}，再由任务选项的 {@code RETRY_WAIT} 等待人工处理。</p>
 *
 * <p>三个维度都是「可配置 + 可关」的：关键词适合文案相对稳定的站点，
 * 选择器适合有固定 iframe / 弹层结构的站点，URL 特征适合验证码走独立域名的站点。
 * 默认关键词只放明确表达"需要验证"的短语，避免把登录页常见的"获取验证码"误判成校验页。</p>
 */
public class CaptchaDetector {

    private static final Logger log = LoggerFactory.getLogger(CaptchaDetector.class);

    /**
     * 默认关键词：只匹配明确表示「要求完成验证」的文案。
     */
    public static final List<String> DEFAULT_KEYWORDS = List.of(
            "请完成安全验证",
            "请完成验证",
            "安全验证",
            "滑动验证",
            "拖动滑块",
            "拖动下方滑块",
            "人机验证",
            "行为验证",
            "验证码错误",
            "captcha",
            "verify you are human",
            "are you a robot");

    /**
     * 读取可见文案的超时（毫秒），避免页面缺少 body 时长时间阻塞。
     */
    private static final double TEXT_TIMEOUT_MILLIS = 2000;

    private final List<String> keywords;
    private final List<String> selectors;
    private final List<String> urlPatterns;

    /**
     * 构造检测器；任一维度传空列表表示不启用该维度，传 {@code null} 表示使用默认值
     * （关键词用默认值，选择器与 URL 特征默认关闭）。
     *
     * @param keywords    页面可见文案关键词
     * @param selectors   校验容器选择器
     * @param urlPatterns URL 片段（大小写不敏感的包含匹配）
     */
    @Builder
    public CaptchaDetector(List<String> keywords, List<String> selectors, List<String> urlPatterns) {
        this.keywords = keywords == null ? DEFAULT_KEYWORDS : List.copyOf(keywords);
        this.selectors = selectors == null ? List.of() : List.copyOf(selectors);
        this.urlPatterns = urlPatterns == null ? List.of() : List.copyOf(urlPatterns);
    }

    /**
     * 默认检测器：仅按内置关键词判断。
     *
     * @return 检测器
     */
    public static CaptchaDetector defaults() {
        return new CaptchaDetector(null, null, null);
    }

    /**
     * 执行检测。任何内部异常都按「未命中」处理，检测本身不能让任务失败。
     *
     * @param page 原生页面，可为空
     * @return 命中原因；未命中返回 {@code null}
     */
    public String detect(Page page) {
        if (page == null) {
            return null;
        }
        try {
            String byUrl = matchUrl(page.url());
            if (byUrl != null) {
                return byUrl;
            }
            String bySelector = matchSelector(page);
            if (bySelector != null) {
                return bySelector;
            }
            return matchKeyword(visibleText(page));
        } catch (RuntimeException e) {
            log.debug("人机校验检测失败，按未命中处理", e);
            return null;
        }
    }

    private String matchUrl(String url) {
        if (url == null || urlPatterns.isEmpty()) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        for (String pattern : urlPatterns) {
            if (pattern != null && !pattern.isBlank()
                    && lower.contains(pattern.toLowerCase(Locale.ROOT))) {
                return "url:" + pattern;
            }
        }
        return null;
    }

    private String matchSelector(Page page) {
        for (String selector : selectors) {
            if (selector == null || selector.isBlank()) {
                continue;
            }
            try {
                if (page.locator(selector).first().isVisible()) {
                    return "selector:" + selector;
                }
            } catch (RuntimeException e) {
                // 单个选择器非法或元素不存在都不影响其他判定
                log.debug("选择器 {} 判定失败，跳过", selector, e);
            }
        }
        return null;
    }

    private String matchKeyword(String text) {
        if (text == null || text.isEmpty() || keywords.isEmpty()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String keyword : keywords) {
            if (keyword != null && !keyword.isBlank()
                    && lower.contains(keyword.toLowerCase(Locale.ROOT))) {
                return "keyword:" + keyword;
            }
        }
        return null;
    }

    /**
     * 读取页面可见文案；读取失败返回 {@code null}。
     */
    private static String visibleText(Page page) {
        try {
            return page.locator("body").innerText(new Locator.InnerTextOptions()
                    .setTimeout(TEXT_TIMEOUT_MILLIS));
        } catch (RuntimeException e) {
            log.debug("读取页面可见文案失败，跳过关键词判定", e);
            return null;
        }
    }
}
