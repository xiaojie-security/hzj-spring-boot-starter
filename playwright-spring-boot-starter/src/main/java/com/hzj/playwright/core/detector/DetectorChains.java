package com.hzj.playwright.core.detector;

import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.hzj.playwright.provider.entity.DetectorConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 检测链装配器：把「外部检测器」和「内置检测器」按配置合并成一条链。
 *
 * <p>这是全框架<b>唯一</b>决定内置检测器要不要注入的地方：</p>
 * <ul>
 *     <li>外部 Bean（任何 {@link ChallengeDetector} 实现）始终保留，是使用方的显式意图；</li>
 *     <li>{@link DetectorConfig#isEnabled()} 关闭时，不再追加内置的人机校验与验证码检测器；</li>
 *     <li>{@link DetectorConfig#isHumanVerification()} / {@link DetectorConfig#isCaptcha()}
 *         可单独关掉其中一项；</li>
 *     <li>判定顺序仍由 {@link ChallengeDetector#order()} 决定，这里只负责「装哪些」。</li>
 * </ul>
 *
 * <p><b>同名覆盖</b>：外部实现的 {@link ChallengeDetector#name()} 与内置实现相同时，
 * 以外部实现为准，不再注入内置的那一个。站点层正是靠这条规则把「通用人机校验」
 * 换成「带站点特征的同类检测器」，同时继续享受验证码兜底。</p>
 */
public final class DetectorChains {

    private static final Logger log = LoggerFactory.getLogger(DetectorChains.class);

    private DetectorChains() {
    }

    /**
     * 按配置组装检测链。
     *
     * @param config 检测器开关，为空时按全开处理
     * @param custom 外部注册的检测器，可为空
     * @return 检测器链；两者都没有时返回空链（检测恒为未命中）
     */
    public static ChallengeDetectorManager build(DetectorConfig config,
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
                    log.warn("检测器名称重复（{}），后注册的实现被忽略，请确认 Bean 定义", detector.name());
                }
            }
        }

        if (cfg.isEnabled()) {
            addBuiltIn(chain, names, cfg.isHumanVerification(),
                    HumanVerificationDetector.defaults());
            addBuiltIn(chain, names, cfg.isCaptcha(),
                    CaptchaDetector.defaults());
        } else {
            log.info("人机校验检测器总开关已关闭，仅保留外部注册的 {} 个检测器", chain.size());
        }

        ChallengeDetectorManager manager = new ChallengeDetectorManager(chain);
        if (manager.isEmpty()) {
            log.info("检测链为空：不会进行任何人机校验检测（可在 PlaywrightStaticConfig.detector 中开启）");
        } else {
            log.info("人机校验检测链已装配: {}", manager.name());
        }
        return manager;
    }

    /**
     * 追加一个内置检测器，开关关闭或已被同名外部实现覆盖时跳过。
     *
     * @param chain    目标链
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
