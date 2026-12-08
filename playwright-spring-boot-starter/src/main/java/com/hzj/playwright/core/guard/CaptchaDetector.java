package com.hzj.playwright.core.guard;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import lombok.Builder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 人机校验检测器：按「URL 特征 → 校验 iframe 地址 → 选择器 → 可见文案」四路识别验证码 / 滑块页面。
 *
 * <p><b>只做检测，不做识别或绕过。</b>命中后由调用方决定是通知人工还是中断任务，
 * 常见的做法是调用 {@code PlaywrightPage.assertNoCaptcha(detector)} 抛
 * {@code HumanChallengeException}，再由 {@code PlaywrightTaskOptions.humanWait(...)}
 * 在同一个页面上等待人工处理。</p>
 *
 * <h2>为什么要跨 frame 检测</h2>
 * <p>淘宝、天猫、阿里系的风控弹层（baxia / nc 滑块）不是渲染在主文档里，而是把一个
 * {@code punish} 页面整体装进 {@code iframe}。此时主文档的 {@code body.innerText}
 * 读不到「请拖动下方滑块」这类文案，{@code page.locator("#nc_1_wrapper")} 也匹配不到
 * 元素——两路都会漏判，最后表现成「商品元素没匹配到」这种误导性错误。</p>
 *
 * <p>因此本类会遍历 {@code page.frames()}（包括跨域 iframe）逐帧判定，
 * 并额外扫描主文档里可见 iframe 的 {@code src} 是否指向校验域。</p>
 *
 * <p>三个维度都是「可配置 + 可关」的：关键词适合文案相对稳定的站点，
 * 选择器适合有固定弹层结构的站点，URL 特征适合验证码走独立域名或独立路径的站点。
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
            "按住滑块",
            "请按住滑块",
            "以确保正常访问",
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

    /**
     * 最多扫描的 frame 数量，防止广告 / 统计 iframe 特别多的页面拖慢检测。
     */
    private static final int MAX_FRAMES = 24;

    /**
     * 取主文档中可见 iframe 的 src：不可见的 iframe 不参与判定。
     */
    private static final String VISIBLE_IFRAME_SRC_JS =
            "() => Array.from(document.querySelectorAll('iframe'))"
                    + ".filter(f => f.offsetWidth || f.offsetHeight || f.getClientRects().length)"
                    + ".map(f => f.src || '')";

    private final List<String> keywords;
    private final List<String> selectors;
    private final List<String> urlPatterns;

    /**
     * 构造检测器；任一维度传空列表表示不启用该维度，传 {@code null} 表示使用默认值
     * （关键词用默认值，选择器与 URL 特征默认关闭）。
     *
     * @param keywords    页面可见文案关键词
     * @param selectors   校验容器选择器
     * @param urlPatterns URL 片段（大小写不敏感的包含匹配），同时用于匹配子 frame 地址与 iframe src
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
            String mainUrl = page.url();
            String byUrl = matchUrl(mainUrl, "url:");
            if (byUrl != null) {
                return byUrl;
            }
            List<Scope> scopes = scopes(page, mainUrl);

            // 子 frame 的地址：punish 页整页装在 iframe 里时主文档 URL 不带任何特征。
            // 只判定仍在页面里可见的 frame：验证通过后淘宝常把 punish iframe 隐藏而非移除，
            // 其 URL 仍含 _____tmd_____，若不过滤可见性会一直误判为「校验未解除」。
            for (Scope scope : scopes) {
                if (scope.main() || !scope.visible()) {
                    continue;
                }
                String hit = matchUrl(scope.url(), "frame-url:");
                if (hit != null) {
                    return hit;
                }
            }

            // 主文档里可见 iframe 的 src：兼容 frame 内容尚未加载完成的情况
            String byFrameSrc = matchVisibleIframeSource(page);
            if (byFrameSrc != null) {
                return byFrameSrc;
            }

            for (Scope scope : scopes) {
                String hit = matchSelector(scope);
                if (hit != null) {
                    return hit;
                }
            }
            for (Scope scope : scopes) {
                String hit = matchKeyword(textOf(scope));
                if (hit != null) {
                    return hit;
                }
            }
            return null;
        } catch (RuntimeException e) {
            log.debug("人机校验检测失败，按未命中处理", e);
            return null;
        }
    }

    /**
     * 把主文档与所有子 frame 统一成可判定的作用域。
     *
     * <p>{@code page.frames()} 的第一个元素是主 frame；取不到时退化为只用主文档，
     * 保证在 Mock 页面或页面已关闭的场景下行为与旧版一致。</p>
     */
    private static List<Scope> scopes(Page page, String mainUrl) {
        List<Scope> result = new ArrayList<>();
        List<Frame> frames = List.of();
        try {
            List<Frame> current = page.frames();
            if (current != null) {
                frames = current;
            }
        } catch (RuntimeException e) {
            log.debug("读取 page.frames() 失败，退化为只检测主文档", e);
        }
        int index = 0;
        for (Frame frame : frames) {
            if (frame == null) {
                continue;
            }
            if (index >= MAX_FRAMES) {
                log.debug("frame 数量超过 {}，其余帧不做人机校验检测", MAX_FRAMES);
                break;
            }
            result.add(new Scope(index == 0, safeFrameUrl(frame), frame::locator,
                    index == 0 || frameIsVisible(frame)));
            index++;
        }
        if (result.isEmpty()) {
            result.add(new Scope(true, mainUrl, page::locator, true));
        }
        return result;
    }

    /**
     * 子 frame 对应的 iframe 元素当前是否可见。
     *
     * <p>取不到 {@code frameElement()}（Mock 页面、iframe 已 detach）时保守返回 true，
     * 宁可多判一次也不能漏掉真实的校验弹层；只有明确取到元素且不可见时才认定为残留 frame。</p>
     *
     * @param frame 子 frame
     * @return true 表示可见或无法判定
     */
    private static boolean frameIsVisible(Frame frame) {
        try {
            ElementHandle element = frame.frameElement();
            if (element == null) {
                return true;
            }
            return element.isVisible();
        } catch (RuntimeException e) {
            log.debug("读取 frameElement 可见性失败，按可见处理", e);
            return true;
        }
    }

    private String matchUrl(String url, String prefix) {
        if (url == null || url.isEmpty() || urlPatterns.isEmpty()) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        for (String pattern : urlPatterns) {
            if (pattern != null && !pattern.isBlank()
                    && lower.contains(pattern.toLowerCase(Locale.ROOT))) {
                return prefix + pattern;
            }
        }
        return null;
    }

    private String matchVisibleIframeSource(Page page) {
        if (urlPatterns.isEmpty()) {
            return null;
        }
        try {
            Object value = page.evaluate(VISIBLE_IFRAME_SRC_JS);
            if (!(value instanceof List<?> sources)) {
                return null;
            }
            for (Object source : sources) {
                String hit = matchUrl(source == null ? null : source.toString(), "iframe-src:");
                if (hit != null) {
                    return hit;
                }
            }
        } catch (RuntimeException e) {
            log.debug("读取 visible iframe src 失败，跳过该维度", e);
        }
        return null;
    }

    private String matchSelector(Scope scope) {
        for (String selector : selectors) {
            if (selector == null || selector.isBlank()) {
                continue;
            }
            try {
                if (scope.locator().locator(selector).first().isVisible()) {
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

    private static String safeFrameUrl(Frame frame) {
        try {
            return frame.url();
        } catch (RuntimeException e) {
            log.debug("读取 frame 地址失败，按空值处理", e);
            return null;
        }
    }

    /**
     * 读取作用域的可见文案；读取失败返回 {@code null}。
     */
    private static String textOf(Scope scope) {
        try {
            return scope.locator().locator("body").innerText(new Locator.InnerTextOptions()
                    .setTimeout(TEXT_TIMEOUT_MILLIS));
        } catch (RuntimeException e) {
            log.debug("读取页面可见文案失败，跳过关键词判定", e);
            return null;
        }
    }

    /**
     * 一个可判定作用域：主文档或某个 iframe。
     *
     * @param main    是否为主文档
     * @param url     该作用域的地址
     * @param locator 该作用域的选择器入口
     * @param visible 该作用域的 iframe 元素是否可见（主文档恒为 true）
     */
    private record Scope(boolean main, String url, LocatorSource locator, boolean visible) {
    }

    /**
     * Page 与 Frame 没有公共父类型，这里抽象出唯一需要的能力：按选择器定位。
     */
    @FunctionalInterface
    private interface LocatorSource {
        Locator locator(String selector);
    }
}
