package com.hzj.playwright.core.detector.challenge;

import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.exception.HumanChallengeException;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 人机校验检测的执行入口：把「检测」与「原地等待人工」从页面对象里剥离出来。
 *
 * <p>{@code PlaywrightPage} 只负责操作浏览器（导航 / 点击 / 采集 / 截图），不认识任何风控概念。
 * 需要判断「当前页是不是被拦了」「要不要等人工」时，由业务层拿页面的原生 {@link Page}
 * 调用本类，或自行直接调用 {@link ChallengeDetector#detect(Page)}。</p>
 *
 * <p>典型用法：</p>
 * <pre>{@code
 * ChallengeHit hit = ChallengeGuard.detect(page.raw(), chain);
 * if (hit != null) {
 *     notifier.notify(...);                                     // 通知运营去拖滑块
 *     ChallengeGuard.await(page.raw(), chain, 120_000, 2_000);  // 原地等，超时抛异常
 * }
 * }</pre>
 *
 * <p><b>为什么用原生 {@link Page} 而不是页面封装</b>：检测是纯只读操作（读 frame、读文案、
 * {@code waitForTimeout}），不经过动作安全守卫，也不需要页面封装的生命周期语义；
 * 反过来让检测包依赖页面封装层会形成倒置依赖。</p>
 *
 * <p><b>为什么等待必须留在同一个 Page 上</b>：人工解开的验证票据存在 {@code BrowserContext}
 * 里，关页面或换上下文都会让票据丢失，滑块白解。因此本类只轮询，不重建任何东西。</p>
 */
public final class ChallengeGuard {

    private static final Logger log = LoggerFactory.getLogger(ChallengeGuard.class);

    /**
     * 默认最长等待时间：2 分钟，够人工反应。
     */
    private static final long DEFAULT_TIMEOUT_MILLIS = 120_000L;

    /**
     * 默认轮询间隔：2 秒，既不会太密集地扫页面，也不会让人工解完后多等太久。
     */
    private static final long DEFAULT_POLL_MILLIS = 2_000L;

    /**
     * 同一条命中原因的日志间隔：轮询每 2 秒一次，若每次都打 warn 会把控制台刷满，
     * 这里只在「原因变化」或「间隔到点」时打印。
     */
    private static final long LOG_INTERVAL_MILLIS = 10_000L;

    private ChallengeGuard() {
    }

    /**
     * 检测当前页是否出现人机校验；只识别，不绕过。
     *
     * @param page     原生页面，为空时返回 {@code null}
     * @param detector 检测器或检测器链，为空表示不检测
     * @return 命中结果；未命中或未配置检测器时返回 {@code null}
     */
    public static ChallengeHit detect(Page page, ChallengeDetector detector) {
        if (page == null || detector == null || !detector.enabled()) {
            return null;
        }
        return detector.detect(page);
    }

    /**
     * 断言当前页没有人机校验；命中则抛出 {@link HumanChallengeException}。
     *
     * @param page     原生页面
     * @param detector 检测器或检测器链
     * @return 未命中时返回 {@code null}，方便调用方继续取用
     * @throws HumanChallengeException 命中校验时抛出，携带类型与依据
     */
    public static ChallengeHit assertNone(Page page, ChallengeDetector detector) {
        ChallengeHit hit = detect(page, detector);
        if (hit != null) {
            throw new HumanChallengeException(hit.describe());
        }
        return null;
    }

    /**
     * 原地等待人工完成校验（拖滑块 / 点选 / 输入验证码），检测到解除后返回。
     *
     * <p>不关闭页面、不更换上下文：人工解开的票据留在当前上下文，后续采集可以直接复用。</p>
     *
     * @param page          原生页面，为空或检测器为空时直接返回
     * @param detector      检测器或检测器链
     * @param timeoutMillis 最长等待时间（毫秒），小于等于 0 时用 120 秒
     * @param pollMillis    轮询间隔（毫秒），小于等于 0 时用 2 秒
     * @throws HumanChallengeException 等待超时仍未解除时抛出，携带最后一次命中的原因
     */
    public static void await(Page page, ChallengeDetector detector, double timeoutMillis, double pollMillis) {
        await(page, detector == null ? List.of() : List.of(detector), timeoutMillis, pollMillis);
    }

    /**
     * 原地等待一组成员检测器全部解除；每一轮按给定顺序执行，任一命中就继续等。
     *
     * <p>顺序由调用方传入的集合顺序决定，不再有隐式排序，也不依赖任何容器收集。</p>
     *
     * @param page          原生页面，为空时直接返回
     * @param detectors     检测器集合，为空或全部关闭时直接返回
     * @param timeoutMillis 最长等待时间（毫秒），小于等于 0 时用 120 秒
     * @param pollMillis    轮询间隔（毫秒），小于等于 0 时用 2 秒
     * @throws HumanChallengeException 等待超时仍未解除时抛出，携带最后一次命中的原因
     */
    public static void await(Page page, Collection<? extends ChallengeDetector> detectors,
                             double timeoutMillis, double pollMillis) {
        List<ChallengeDetector> effective = active(detectors);
        if (page == null || effective.isEmpty()) {
            log.debug("未配置检测器，跳过人工等待");
            return;
        }
        long timeout = timeoutMillis > 0 ? (long) timeoutMillis : DEFAULT_TIMEOUT_MILLIS;
        long poll = pollMillis > 0 ? (long) pollMillis : DEFAULT_POLL_MILLIS;
        long startedAt = System.currentTimeMillis();
        long deadline = startedAt + timeout;
        long lastLogAt = 0L;
        String lastSignature = null;

        ChallengeHit hit = detectAny(page, effective);
        while (hit != null) {
            long now = System.currentTimeMillis();
            long remaining = deadline - now;
            if (remaining <= 0) {
                throw new HumanChallengeException("等待人工处理超时（" + timeout + " ms），仍未解除: "
                        + hit.describe());
            }
            String signature = hit.type().name() + '|' + hit.reason();
            if (!signature.equals(lastSignature) || now - lastLogAt >= LOG_INTERVAL_MILLIS) {
                log.warn("检测到{}（{}），已暂停并等待人工处理，剩余 {} 秒，请在浏览器窗口中完成验证",
                        hit.type().label(), hit.describe(), remaining / 1000);
                lastSignature = signature;
                lastLogAt = now;
            }
            page.waitForTimeout(Math.min(poll, remaining));
            hit = detectAny(page, effective);
        }
        log.info("人机校验已解除（本次等待 {} 秒），继续执行后续步骤",
                (System.currentTimeMillis() - startedAt) / 1000);
    }

    /**
     * 过滤掉空值与已关闭的检测器。
     *
     * @param detectors 检测器集合
     * @return 本次真正参与检测的检测器，顺序与入参一致
     */
    private static List<ChallengeDetector> active(Collection<? extends ChallengeDetector> detectors) {
        if (detectors == null || detectors.isEmpty()) {
            return List.of();
        }
        List<ChallengeDetector> result = new ArrayList<>(detectors.size());
        for (ChallengeDetector detector : detectors) {
            if (detector != null && detector.enabled()) {
                result.add(detector);
            }
        }
        return result;
    }

    /**
     * 按顺序跑一遍检测器，命中即返回。
     *
     * @param page      原生页面
     * @param detectors 已过滤的检测器
     * @return 首个命中；全部未命中返回 {@code null}
     */
    private static ChallengeHit detectAny(Page page, List<ChallengeDetector> detectors) {
        for (ChallengeDetector detector : detectors) {
            ChallengeHit hit = detector.detect(page);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }
}
