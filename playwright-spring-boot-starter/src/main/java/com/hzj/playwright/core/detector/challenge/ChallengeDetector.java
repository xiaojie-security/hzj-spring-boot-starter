package com.hzj.playwright.core.detector.challenge;

import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.microsoft.playwright.Page;

/**
 * 人机校验检测器（策略接口）。
 *
 * <p>一个检测器只负责一种校验形态：图形验证码、滑块、风控 punish 页……实现类彼此独立，
 * 由调用方自己持有并交给 {@link ChallengeGuard} 执行。要同时用多个检测器，按顺序多调用几次
 * {@code ChallengeGuard.detect(page, detector)}，或把列表交给
 * {@link ChallengeGuard#await(com.microsoft.playwright.Page, java.util.Collection, double, double)}。</p>
 *
 * <p>框架不做容器收集、不做自动注册：加不加、加几个、按什么顺序，全部由调用方决定。</p>
 *
 * <h2>实现约定</h2>
 * <ul>
 *     <li><b>只检测，不绕过</b>：不自动拖滑块、不识别验证码、不伪造票据；</li>
 *     <li><b>不抛异常</b>：内部异常一律按「未命中」处理，检测失败不能把任务带崩；</li>
 *     <li><b>无副作用</b>：不改 DOM、不导航、不点击，只读取；</li>
 *     <li><b>确定性</b>：同一页面状态多次调用应返回一致结果，供轮询使用。</li>
 * </ul>
 */
public interface ChallengeDetector {

    /**
     * 检测器名称，用于日志与诊断。
     *
     * @return 稳定且可读的名称，例如 {@code human-verification}
     */
    default String name() {
        return getClass().getSimpleName();
    }

    /**
     * 是否启用。关闭的检测器会被 {@link ChallengeGuard} 跳过。
     *
     * @return true 表示参与检测
     */
    default boolean enabled() {
        return true;
    }

    /**
     * 执行顺序，数值小的先执行。
     *
     * @return 顺序值
     */
    default int order() {
        return 100;
    }

    /**
     * 检测当前页面。
     *
     * @param page 原生页面，可为空
     * @return 命中结果；未命中返回 {@code null}
     */
    ChallengeHit detect(Page page);
}
