package com.hzj.playwright.core.detector;

import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 检测器链：按顺序执行所有检测器，第一个命中即返回。
 *
 * <p>本身也实现 {@link ChallengeDetector}（组合模式），因此可以像单个检测器一样
 * 直接交给 {@code PlaywrightPage.waitForHuman(...)}，也可以再被别的链嵌套。</p>
 *
 * <h2>注入方式</h2>
 * <pre>{@code
 * // 1) 代码里显式组装（顺序由 detector.order() 决定）
 * ChallengeDetector chain = ChallengeDetectorManager.of(
 *         HumanVerificationDetector.defaults(),
 *         CaptchaDetector.defaults());
 *
 * // 2) Spring：把容器里所有 ChallengeDetector Bean 自动收进来
 * @Bean
 * ChallengeDetectorManager challengeDetectorManager(List<ChallengeDetector> detectors) {
 *     return new ChallengeDetectorManager(detectors);
 * }
 * }</pre>
 *
 * <p>容错约定：单个检测器抛异常只记 debug 日志并跳过，不影响链上其他检测器——
 * 检测是附属能力，不能因为一个选择器写错把采集任务带崩。</p>
 */
public class ChallengeDetectorManager implements ChallengeDetector {

    private static final Logger log = LoggerFactory.getLogger(ChallengeDetectorManager.class);

    private final List<ChallengeDetector> detectors;
    private final String name;

    /**
     * 用一组检测器组装链；传空（或全为 {@code null}）时使用默认链
     * （{@link HumanVerificationDetector} + {@link CaptchaDetector}）。
     *
     * @param detectors 检测器集合，可为空
     */
    public ChallengeDetectorManager(Collection<? extends ChallengeDetector> detectors) {
        List<ChallengeDetector> ordered = new ArrayList<>();
        if (detectors != null) {
            detectors.stream()
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparingInt(ChallengeDetector::order))
                    .forEach(ordered::add);
        }
        if (ordered.isEmpty()) {
            ordered.add(HumanVerificationDetector.defaults());
            ordered.add(CaptchaDetector.defaults());
        }
        this.detectors = List.copyOf(ordered);
        this.name = "chain[" + this.detectors.stream()
                .map(ChallengeDetector::name)
                .reduce((a, b) -> a + "," + b)
                .orElse("") + "]";
    }

    /**
     * 默认链：人机校验 → 验证码。
     *
     * @return 检测器链
     */
    public static ChallengeDetectorManager defaults() {
        return new ChallengeDetectorManager(null);
    }

    /**
     * 按给定顺序组装链（内部仍按 {@link ChallengeDetector#order()} 稳定排序）。
     *
     * @param detectors 检测器
     * @return 检测器链
     */
    public static ChallengeDetectorManager of(ChallengeDetector... detectors) {
        return new ChallengeDetectorManager(detectors == null ? null : List.of(detectors));
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public int order() {
        return 0;
    }

    @Override
    public ChallengeHit detect(Page page) {
        if (page == null) {
            return null;
        }
        for (ChallengeDetector detector : detectors) {
            if (!detector.enabled()) {
                continue;
            }
            ChallengeHit hit = null;
            try {
                hit = detector.detect(page);
            } catch (RuntimeException e) {
                log.debug("检测器 {} 执行异常，跳过", detector.name(), e);
            }
            if (hit != null) {
                log.debug("命中 {}: {}", detector.name(), hit.describe());
                return hit;
            }
        }
        return null;
    }

    /**
     * 链上的检测器（不可变，按执行顺序）。
     *
     * @return 检测器列表
     */
    public List<ChallengeDetector> detectors() {
        return detectors;
    }
}
