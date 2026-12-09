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
 * 检测器链：<b>人机校验检测的统一执行入口</b>，按顺序执行所有检测器，第一个命中即返回。
 *
 * <p>本身也实现 {@link ChallengeDetector}（组合模式），因此可以像单个检测器一样
 * 直接交给 {@code PlaywrightPage.waitForHuman(...)}，也可以再被别的链嵌套。</p>
 *
 * <h2>装配方式</h2>
 * <p>Starter 只提供「接口 + 管理器 + 两个内置实现」，链由 Spring 构造器装配：</p>
 * <pre>{@code
 * // 1) 代码里显式组装（顺序由 detector.order() 决定）
 * ChallengeDetector chain = ChallengeDetectorManager.of(
 *         HumanVerificationDetector.defaults(),
 *         CaptchaDetector.defaults());
 *
 * // 2) Spring：容器里所有 ChallengeDetector Bean 自动收进链，
 * //    内置实现是否参与由 PlaywrightStaticConfig#detector 的开关决定
 * @Bean
 * ChallengeDetectorManager challengeDetectorManager(DetectorConfig config,
 *                                                   List<ChallengeDetector> detectors) {
 *     return DetectorChains.build(config, detectors);
 * }
 * }</pre>
 *
 * <h2>扩展方式</h2>
 * <p>外部只需要实现 {@link ChallengeDetector} 并注册为 Bean，名字（{@link #name()}）
 * 与内置实现相同时覆盖内置实现，因此可以在保留默认兜底的前提下替换某一种检测策略。</p>
 *
 * <p>容错约定：单个检测器抛异常只记 debug 日志并跳过，不影响链上其他检测器——
 * 检测是附属能力，不能因为一个选择器写错把采集任务带崩。</p>
 */
public class ChallengeDetectorManager implements ChallengeDetector {

    private static final Logger log = LoggerFactory.getLogger(ChallengeDetectorManager.class);

    private final List<ChallengeDetector> detectors;
    private final String name;

    /**
     * 用一组检测器组装链。
     *
     * <p><b>空集合就是空链</b>：不检测、直接返回 {@code null}。这里刻意不做「空则回退默认链」
     * 的兜底——否则配置里关掉检测器也关不掉，默认链的注入只能由装配层
     * （{@code DetectorChains.build}）按开关决定。需要默认链请显式调用 {@link #defaults()}。</p>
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
        return of(HumanVerificationDetector.defaults(), CaptchaDetector.defaults());
    }

    /**
     * 空链：不含任何检测器，{@link #detect} 恒返回 {@code null}。
     *
     * @return 空链
     */
    public static ChallengeDetectorManager empty() {
        return new ChallengeDetectorManager(List.of());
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

    /**
     * 链上是否没有任何检测器。
     *
     * @return true 表示空链，检测恒为未命中
     */
    public boolean isEmpty() {
        return detectors.isEmpty();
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
