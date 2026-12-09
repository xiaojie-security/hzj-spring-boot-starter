package com.hzj.playwright.core.detector.challenge;

import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 检测器骨架：把「四路判定」固化下来，子类只提供默认特征与类型。
 *
 * <p>判定顺序固定为：主文档 URL → 可见子 frame URL → 可见 iframe 的 src → 选择器 → 可见文案。
 * 越靠前的维度越便宜、越确定，命中即返回，避免为了读文案去做多次 {@code innerText} 往返。</p>
 *
 * <p>所有维度都只在可见作用域内判定，隐藏的残留 frame 不参与，原因见
 * {@link ChallengeScanner}。</p>
 */
public abstract class AbstractChallengeDetector implements ChallengeDetector {

    private final Logger log = LoggerFactory.getLogger(getClass());

    private final List<String> keywords;
    private final List<String> selectors;
    private final List<String> urlPatterns;

    /**
     * 构造检测器。
     *
     * @param keywords   页面可见文案关键词，传空列表表示不启用该维度
     * @param selectors  校验容器选择器，传空列表表示不启用该维度
     * @param urlPatterns URL 片段，传空列表表示不启用该维度
     */
    protected AbstractChallengeDetector(List<String> keywords, List<String> selectors, List<String> urlPatterns) {
        this.keywords = keywords == null ? List.of() : List.copyOf(keywords);
        this.selectors = selectors == null ? List.of() : List.copyOf(selectors);
        this.urlPatterns = urlPatterns == null ? List.of() : List.copyOf(urlPatterns);
    }

    /**
     * 本检测器负责的校验类型。
     *
     * @return 校验类型
     */
    protected abstract ChallengeType challengeType();

    @Override
    public ChallengeHit detect(Page page) {
        if (page == null || !enabled()) {
            return null;
        }
        try {
            List<ChallengeScanner.Scope> scopes = ChallengeScanner.visibleScopes(page);
            ChallengeScanner.Match match = ChallengeScanner.matchUrl(scopes, urlPatterns);
            if (match == null) {
                match = ChallengeScanner.matchVisibleIframeSrc(page, urlPatterns);
            }
            if (match == null) {
                match = ChallengeScanner.matchSelectors(scopes, selectors);
            }
            if (match == null) {
                match = ChallengeScanner.matchKeywords(scopes, keywords);
            }
            return match == null
                    ? null
                    : ChallengeHit.of(challengeType(), name(), match.reason(), match.url());
        } catch (RuntimeException e) {
            log.debug("{} 检测失败，按未命中处理", name(), e);
            return null;
        }
    }

    /**
     * 生效的关键词。
     *
     * @return 关键词列表
     */
    public List<String> keywords() {
        return keywords;
    }

    /**
     * 生效的选择器。
     *
     * @return 选择器列表
     */
    public List<String> selectors() {
        return selectors;
    }

    /**
     * 生效的 URL 特征。
     *
     * @return URL 片段列表
     */
    public List<String> urlPatterns() {
        return urlPatterns;
    }
}
