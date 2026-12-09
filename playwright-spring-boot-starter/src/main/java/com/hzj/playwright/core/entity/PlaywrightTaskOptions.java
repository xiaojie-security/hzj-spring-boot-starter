package com.hzj.playwright.core.entity;

import com.hzj.playwright.core.enums.FailureStrategy;
import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 任务级执行选项：一次 {@code execute} / {@code run} / {@code open} 的失败处理策略
 * 与「这次连哪个浏览器」。
 *
 * <p>与 {@code PlaywrightRuntimeConfig} 的区别：运行时配置描述「浏览器怎么开」
 * （视口、语言、登录态等），每个任务会重新读取；任务选项描述「这次任务失败怎么办」
 * 以及「这次连哪台浏览器」，只对当前这一次调用生效，因此不同任务可以用完全不同的
 * 通知渠道、重试预算与 CDP 端点。</p>
 *
 * <p>参数分两组：</p>
 * <ul>
 *     <li>失败处理：{@code notifier} / {@code failureStrategy} / {@code maxRetries} /
 *         {@code retryInterval} / {@code humanWaitMillis}；</li>
 *     <li>连接选址：{@code cdpEndpoint} / {@code cdpTimeout} / {@code cdpHeaders}。
 *         填了 {@code cdpEndpoint} 就走 CDP 接管该端点，为空则回落到启动期静态配置；
 *         <b>连接本身按端点复用，不随任务创建和销毁</b>——同一端点第二次调用直接命中已有连接。</li>
 * </ul>
 *
 * <p>{@code humanWaitMillis} —— 出现验证码 / 滑块时原地等待人工处理的时长；
 * 大于 0 时走「暂停 → 通知 → 人工处理 → 继续」，与重试互斥。</p>
 *
 * <p>重试语义：等待时间到达后才重新执行任务，因此 {@code RETRY_WAIT} 会阻塞当前线程。
 * 生产环境请把任务放到专用线程池，不要把等待中的任务挂在 Web 请求线程上。
 * 同理，{@code humanWaitMillis} 同样会阻塞调用线程，且只在同一个页面上等待。</p>
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class PlaywrightTaskOptions {

    /**
     * 默认重试等待时长：5 秒。
     */
    public static final long DEFAULT_RETRY_INTERVAL_MILLIS = 5000L;

    /**
     * 默认 CDP 连接超时：30 秒。
     */
    public static final double DEFAULT_CDP_TIMEOUT_MILLIS = 30000;

    /**
     * 失败处理策略，默认中断。
     */
    @Builder.Default
    private FailureStrategy failureStrategy = FailureStrategy.ABORT;

    /**
     * 重试次数（不含首次执行），默认 0，负数按 0 处理。
     */
    @Builder.Default
    private int maxRetries = 0;

    /**
     * 两次尝试之间的等待时长（毫秒），默认 5000，负数按 0 处理。
     */
    @Builder.Default
    private long retryInterval = DEFAULT_RETRY_INTERVAL_MILLIS;

    /**
     * 本次任务失败时的通知器，可为空（为空时不通知）。
     */
    private TaskNotifier notifier;

    /**
     * 出现人机校验（验证码 / 滑块）时，在同一页面上等待人工处理的最长时间（毫秒）。
     *
     * <p>0 表示不等待，直接抛 {@code HumanChallengeException}；大于 0 时适配器会
     * 先通知，再调用 {@code PlaywrightPage.waitForHuman(...)} 原地轮询，
     * 人工解开验证后继续采集。<b>不要依赖 {@code RETRY_WAIT} 来等人工</b>：
     * 重试会新建上下文，人工刚解开的验证票据会丢。</p>
     */
    @Builder.Default
    private long humanWaitMillis = 0L;

    /**
     * 本次任务要接管的 CDP 调试地址，例如 {@code http://10.1.2.3:19223}。
     *
     * <p>非空即走 CDP 接管，覆盖启动期静态配置里的 {@code cdp.endpoint}；
     * 为空则回落到静态配置。这个值是<b>任务级</b>的，同一进程可以按请求连接不同客户机。
     * 连接对象按此地址复用，不会因为任务结束而断开。</p>
     */
    private String cdpEndpoint;

    /**
     * CDP 连接超时（毫秒）；小于等于 0 时使用默认 30 秒。
     *
     * <p>跨公网隧道下握手明显慢于本机，超时给太短会误判成「客户没开浏览器」。</p>
     */
    @Builder.Default
    private double cdpTimeout = DEFAULT_CDP_TIMEOUT_MILLIS;

    /**
     * 连接 CDP 端点时附加的 HTTP 头，用于需要鉴权的远程调试代理；为空表示不附加。
     */
    @Builder.Default
    private Map<String, String> cdpHeaders = new LinkedHashMap<>();

    /**
     * 默认选项：中断、不重试、不通知。
     *
     * @return 默认选项
     */
    public static PlaywrightTaskOptions defaults() {
        return PlaywrightTaskOptions.builder().build();
    }

    /**
     * 中断策略 + 通知器：失败时先通知再抛出原始异常。
     *
     * @param notifier 通知器，可为空
     * @return 任务选项
     */
    public static PlaywrightTaskOptions abort(TaskNotifier notifier) {
        return PlaywrightTaskOptions.builder()
                .failureStrategy(FailureStrategy.ABORT)
                .notifier(notifier)
                .build();
    }

    /**
     * 等待后重试策略。
     *
     * @param maxRetries          重试次数（不含首次执行）
     * @param retryIntervalMillis 每次重试前的等待时长（毫秒）
     * @param notifier            通知器，可为空
     * @return 任务选项
     */
    public static PlaywrightTaskOptions retryWait(int maxRetries, long retryIntervalMillis,
                                                  TaskNotifier notifier) {
        return PlaywrightTaskOptions.builder()
                .failureStrategy(FailureStrategy.RETRY_WAIT)
                .maxRetries(maxRetries)
                .retryInterval(retryIntervalMillis)
                .notifier(notifier)
                .build();
    }

    /**
     * 等待后重试策略，等待时长用 {@link Duration} 表达。
     *
     * @param maxRetries    重试次数（不含首次执行）
     * @param retryInterval 每次重试前的等待时长
     * @param notifier      通知器，可为空
     * @return 任务选项
     */
    public static PlaywrightTaskOptions retryWait(int maxRetries, Duration retryInterval,
                                                  TaskNotifier notifier) {
        Objects.requireNonNull(retryInterval, "等待时长不能为空");
        return retryWait(maxRetries, retryInterval.toMillis(), notifier);
    }

    /**
     * 人工接管策略：出现人机校验时原地等待人工处理，不重试、不换上下文。
     *
     * <p>与 {@link #retryWait} 的区别：这里有且只有一个页面，人工解开的验证结果
     * 留在当前上下文里，后续步骤可直接继续。</p>
     *
     * @param waitMillis 最长等待时长（毫秒），负数按 0 处理
     * @param notifier   通知器，可为空（为空时只打日志）
     * @return 任务选项
     */
    public static PlaywrightTaskOptions humanWait(long waitMillis, TaskNotifier notifier) {
        return PlaywrightTaskOptions.builder()
                .failureStrategy(FailureStrategy.ABORT)
                .humanWaitMillis(waitMillis)
                .notifier(notifier)
                .build();
    }

    /**
     * 人工接管策略，等待时长用 {@link Duration} 表达。
     *
     * @param waitDuration 最长等待时长
     * @param notifier     通知器，可为空
     * @return 任务选项
     */
    public static PlaywrightTaskOptions humanWait(Duration waitDuration, TaskNotifier notifier) {
        Objects.requireNonNull(waitDuration, "等待时长不能为空");
        return humanWait(waitDuration.toMillis(), notifier);
    }

    /**
     * 重试次数，负数归一为 0。
     *
     * @return 非负的重试次数
     */
    public int getMaxRetries() {
        return Math.max(0, maxRetries);
    }

    /**
     * 等待时长，负数归一为 0。
     *
     * @return 非负的毫秒数
     */
    public long getRetryInterval() {
        return Math.max(0, retryInterval);
    }

    /**
     * 人工等待时长，负数归一为 0。
     *
     * @return 非负的毫秒数
     */
    public long getHumanWaitMillis() {
        return Math.max(0, humanWaitMillis);
    }

    /**
     * 本次任务是否指定了要接管的 CDP 端点。
     *
     * @return true 表示走 CDP 接管，且以本次任务给出的地址为准
     */
    public boolean hasCdpEndpoint() {
        return cdpEndpoint != null && !cdpEndpoint.isBlank();
    }

    /**
     * 归一化后的 CDP 连接超时，非正数按默认 30 秒处理。
     *
     * @return 毫秒数
     */
    public double getCdpTimeout() {
        return cdpTimeout > 0 ? cdpTimeout : DEFAULT_CDP_TIMEOUT_MILLIS;
    }

    /**
     * 连接 CDP 端点时附加的请求头，为 null 时返回空集合。
     *
     * @return 请求头，不为 null
     */
    public Map<String, String> getCdpHeaders() {
        return cdpHeaders == null ? new LinkedHashMap<>() : cdpHeaders;
    }

    /**
     * 是否启用人工接管（出现人机校验时原地等待人工处理）。
     *
     * @return true 表示等待人工，false 表示直接抛异常
     */
    public boolean canWaitHuman() {
        return getHumanWaitMillis() > 0;
    }

    /**
     * 总执行次数上限 = 重试次数 + 首次执行。
     *
     * @return 总尝试次数（至少 1）
     */
    public int getMaxAttempts() {
        return getMaxRetries() + 1;
    }

    /**
     * 第 {@code attempt} 次执行失败后是否还要继续重试。
     *
     * @param attempt 当前已失败的尝试序号，从 1 开始
     * @return true 表示还有重试预算
     */
    public boolean canRetry(int attempt) {
        return failureStrategy == FailureStrategy.RETRY_WAIT
                && attempt > 0
                && attempt <= getMaxRetries();
    }
}
