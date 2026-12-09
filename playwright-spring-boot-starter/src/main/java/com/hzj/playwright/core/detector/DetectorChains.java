package com.hzj.playwright.core.detector;

import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.hzj.playwright.provider.entity.DetectorConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 检测器列表装配器：把「调用方自己的检测器」和「内置检测器」按配置合并成一个列表。
 *
 * <p>这里只负责「装哪些、按什么顺序」，不负责执行——执行统一走 {@link ChallengeGuard}。
 * 不再有管理器对象，也没有 Spring 自动收集：调用方拿到列表后自己遍历，或直接传给
 * {@link ChallengeGuard#await(com.microsoft.playwright.Page, Collection, double, double)}。</p>
 *
 * <ul>
 *     <li>调用方传入的检测器始终保留，这是显式意图；</li>
 *     <li>{@link DetectorConfig#isEnabled()} 关闭时，不再追加内置的人机校验与验证码检测器；</li>
 *     <li>{@link DetectorConfig#isHumanVerification()} / {@link DetectorConfig#isCaptcha()}
 *         可单独关掉其中一项；</li>
 *     <li>结果按 {@link ChallengeDetector#order()} 稳定排序，数值小的先执行。</li>
 * </ul>
 *
 * <p><b>同名覆盖</b>：调用方实现的 {@link ChallengeDetector#name()} 与内置实现相同时，
 * 以调用方实现为准，不再追加内置的那一个。站点层正是靠这条规则把「通用人机校验」
 * 换成「带站点特征的同类检测器」，同时继续享受验证码兜底。</p>
 */
public final class DetectorChains {

    private static final Logger log = LoggerFactory.getLogger(DetectorChains.class);

    private DetectorChains() {
    }

    /**
     * 按配置组装检测器列表。
     *
     * @param config 检测器开关，为空时按全开处理
     * @param custom 调用方自己的检测器，可为空
     * @return 按 {@code order()} 排序后的检测器；两者都没有时返回空列表
     */
    public static List<ChallengeDetector> build(DetectorConfig config,
                                                Collection<? extends ChallengeDetector> custom) {
        DetectorConfig cfg = config == null ? new DetectorConfig() : config;
        List<ChallengeDetector> chain = new ArrayList<>();
        Set<String> names = new HashSet<>();

        if (custom != null) {
            for (ChallengeDetector detector : custom) {
                if (detector == null) {
                    continue;
                }
                if (names.add(detector.name())) {
                    chain.add(detector);
                } else {
                    log.warn("检测器名称重复（{}），后注册的实现被忽略，请确认定义", detector.name());
                }
            }
        }

        if (cfg.isEnabled()) {
            addBuiltIn(chain, names, cfg.isHumanVerification(),
                    HumanVerificationDetector.defaults());
            addBuiltIn(chain, names, cfg.isCaptcha(),
                    CaptchaDetector.defaults());
        } else {
            log.info("人机校验检测器总开关已关闭，仅保留调用方提供的 {} 个检测器", chain.size());
        }

        chain.sort(Comparator.comparingInt(ChallengeDetector::order));
        if (chain.isEmpty()) {
            log.info("检测器列表为空：不会进行任何人机校验检测（可在 PlaywrightStaticConfig.detector 中开启）");
        } else {
            log.info("检测器列表已装配: {}", chain.stream().map(ChallengeDetector::name).toList());
        }
        return List.copyOf(chain);
    }

    /**
     * 追加一个内置检测器，开关关闭或已被同名外部实现覆盖时跳过。
     *
     * @param chain    目标列表
     * @param names    已占用的名称
     * @param enabled  该内置检测器的开关
     * @param detector 内置实现
     */
    private static void addBuiltIn(List<ChallengeDetector> chain, Set<String> names,
                                   boolean enabled, ChallengeDetector detector) {
        if (!enabled) {
            log.info("内置检测器 {} 已按配置关闭", detector.name());
            return;
        }
        if (!names.add(detector.name())) {
            log.info("内置检测器 {} 已被外部同名实现覆盖，跳过默认实现", detector.name());
            return;
        }
        chain.add(detector);
    }
}
