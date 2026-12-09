package com.hzj.playwright.core.detector.challenge;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 检测器的公共扫描能力：把页面拆成「可见作用域」，再按 URL / 选择器 / 文案三种手段判定。
 *
 * <h2>为什么一律只看可见作用域</h2>
 * <p>阿里系风控把 punish 页装进 {@code iframe}，验证通过后<b>把 iframe 隐藏而不是移除</b>。
 * 隐藏 frame 的内层文档仍有自己的布局，{@code body.innerText} 照常能读到「请拖动下方滑块」，
 * 而外层 iframe 已经 {@code display:none}。若不过滤可见性，人工拖完滑块后检测器会一直
 * 判定「校验未解除」，直到超时。</p>
 *
 * <p>因此这里统一约定：主文档 + 可见子 frame 才参与判定，隐藏 / 已 detach 的 frame 直接跳过。
 * 取不到 {@code frameElement()} 的场景（Mock 页面、iframe 刚被移除）保守视为可见，
 * 宁可多判一次，也不能漏掉真实弹层。</p>
 */
final class ChallengeScanner {

    private static final Logger log = LoggerFactory.getLogger(ChallengeScanner.class);

    /**
     * 读取可见文案的超时（毫秒）：body 缺失时最多等这么久，避免拖慢整条检测链。
     */
    static final double TEXT_TIMEOUT_MILLIS = 1000;

    /**
     * 最多扫描的 frame 数量，防止广告 / 统计 iframe 特别多的页面拖慢检测。
     */
    static final int MAX_FRAMES = 24;

    /**
     * 取主文档中「有尺寸」的 iframe src：frame 内容尚未加载完时 frame.url() 是 about:blank，
     * 此时仍能从 iframe 元素的 src 上识别出校验地址。
     */
    private static final String VISIBLE_IFRAME_SRC_JS =
            "() => Array.from(document.querySelectorAll('iframe'))"
                    + ".filter(f => f.offsetWidth || f.offsetHeight || f.getClientRects().length)"
                    + ".map(f => f.src || '')";

    private ChallengeScanner() {
    }

    /**
     * 构建可见作用域列表：主文档在前，可见子 frame 按出现顺序在后。
     *
     * @param page 原生页面
     * @return 作用域列表，永不为空
     */
    static List<Scope> visibleScopes(Page page) {
        List<Scope> result = new ArrayList<>();
        List<Frame> frames = null;
        try {
            frames = page.frames();
        } catch (RuntimeException e) {
            log.debug("读取 page.frames() 失败，退化为只检测主文档", e);
        }
        if (frames == null || frames.isEmpty()) {
            result.add(mainScope(page));
            return result;
        }
        int index = 0;
        for (Frame frame : frames) {
            if (frame == null) {
                continue;
            }
            if (result.size() >= MAX_FRAMES) {
                log.debug("可见 frame 数量超过 {}，其余帧不做检测", MAX_FRAMES);
                break;
            }
            boolean main = index == 0;
            if (main || isVisible(frame)) {
                result.add(new Scope(main, safe(safeFrameUrl(frame)), frame::locator));
            }
            index++;
        }
        if (result.isEmpty()) {
            result.add(mainScope(page));
        }
        return result;
    }

    private static Scope mainScope(Page page) {
        String url = null;
        try {
            url = page.url();
        } catch (RuntimeException e) {
            log.debug("读取主文档地址失败", e);
        }
        return new Scope(true, safe(url), page::locator);
    }

    /**
     * 按 URL 特征匹配：主文档用 {@code url:} 前缀，子 frame 用 {@code frame-url:} 前缀。
     *
     * @param scopes   可见作用域
     * @param patterns URL 片段（大小写不敏感的包含匹配）
     * @return 命中结果，未命中返回 {@code null}
     */
    static Match matchUrl(List<Scope> scopes, List<String> patterns) {
        if (isEmpty(patterns)) {
            return null;
        }
        for (Scope scope : scopes) {
            String hit = containsAny(scope.url(), patterns);
            if (hit != null) {
                return new Match((scope.main() ? "url:" : "frame-url:") + hit, scope.url());
            }
        }
        return null;
    }

    /**
     * 按主文档中可见 iframe 的 src 匹配，兼容 frame 内容尚未加载完成的情况。
     *
     * @param page     原生页面
     * @param patterns URL 片段
     * @return 命中结果，未命中返回 {@code null}
     */
    static Match matchVisibleIframeSrc(Page page, List<String> patterns) {
        if (page == null || isEmpty(patterns)) {
            return null;
        }
        try {
            Object value = page.evaluate(VISIBLE_IFRAME_SRC_JS);
            if (!(value instanceof List<?> sources)) {
                return null;
            }
            for (Object source : sources) {
                String src = source == null ? null : source.toString();
                String hit = containsAny(src, patterns);
                if (hit != null) {
                    return new Match("iframe-src:" + hit, safe(src));
                }
            }
        } catch (RuntimeException e) {
            log.debug("读取 visible iframe src 失败，跳过该维度", e);
        }
        return null;
    }

    /**
     * 按选择器匹配：只认「可见且命中」的元素。
     *
     * @param scopes    可见作用域
     * @param selectors 选择器列表
     * @return 命中结果，未命中返回 {@code null}
     */
    static Match matchSelectors(List<Scope> scopes, List<String> selectors) {
        if (isEmpty(selectors)) {
            return null;
        }
        for (Scope scope : scopes) {
            for (String selector : selectors) {
                if (selector == null || selector.isBlank()) {
                    continue;
                }
                try {
                    if (scope.locator().locator(selector).first().isVisible()) {
                        return new Match("selector:" + selector, scope.url());
                    }
                } catch (RuntimeException e) {
                    // 单个选择器非法或元素不存在都不影响其他判定
                    log.debug("选择器 {} 判定失败，跳过", selector, e);
                }
            }
        }
        return null;
    }

    /**
     * 按可见文案匹配；只读取可见作用域的 {@code body.innerText}。
     *
     * @param scopes   可见作用域
     * @param keywords 关键词（大小写不敏感的包含匹配）
     * @return 命中结果，未命中返回 {@code null}
     */
    static Match matchKeywords(List<Scope> scopes, List<String> keywords) {
        if (isEmpty(keywords)) {
            return null;
        }
        for (Scope scope : scopes) {
            String text = textOf(scope);
            if (text == null || text.isEmpty()) {
                continue;
            }
            String hit = containsAny(text, keywords);
            if (hit != null) {
                return new Match("keyword:" + hit, scope.url());
            }
        }
        return null;
    }

    /**
     * 读取作用域的可见文案；读取失败返回 {@code null}。
     *
     * @param scope 作用域
     * @return 文案
     */
    static String textOf(Scope scope) {
        try {
            return scope.locator().locator("body").innerText(new Locator.InnerTextOptions()
                    .setTimeout(TEXT_TIMEOUT_MILLIS));
        } catch (RuntimeException e) {
            log.debug("读取页面可见文案失败，跳过关键词判定", e);
            return null;
        }
    }

    /**
     * 子 frame 对应的 iframe 元素当前是否可见。
     *
     * @param frame 子 frame
     * @return true 表示可见或无法判定
     */
    private static boolean isVisible(Frame frame) {
        try {
            if (frame.isDetached()) {
                return false;
            }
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

    private static String safeFrameUrl(Frame frame) {
        try {
            return frame.url();
        } catch (RuntimeException e) {
            log.debug("读取 frame 地址失败，按空值处理", e);
            return null;
        }
    }

    private static boolean isEmpty(List<String> values) {
        return values == null || values.isEmpty();
    }

    private static String containsAny(String text, List<String> patterns) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String pattern : patterns) {
            if (pattern != null && !pattern.isBlank() && lower.contains(pattern.toLowerCase(Locale.ROOT))) {
                return pattern;
            }
        }
        return null;
    }

    /**
     * 去掉 query 与 fragment，避免 URL 里的 token / 票据进入日志。
     *
     * @param url 原始地址
     * @return 脱敏地址
     */
    static String safe(String url) {
        if (url == null) {
            return null;
        }
        int index = url.indexOf('?');
        if (index < 0) {
            index = url.indexOf('#');
        }
        return index < 0 ? url : url.substring(0, index);
    }

    /**
     * 一个可判定作用域：主文档或某个可见 iframe。
     *
     * @param main    是否为主文档
     * @param url     该作用域的地址（已脱敏）
     * @param locator 该作用域的选择器入口
     */
    record Scope(boolean main, String url, LocatorSource locator) {
    }

    /**
     * Page 与 Frame 没有公共父类型，这里抽象出唯一需要的能力：按选择器定位。
     */
    @FunctionalInterface
    interface LocatorSource {
        Locator locator(String selector);
    }

    /**
     * 一次命中的依据与位置。
     *
     * @param reason 命中依据，带维度前缀
     * @param url    命中所在作用域地址（已脱敏）
     */
    record Match(String reason, String url) {
    }
}
