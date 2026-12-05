package com.hzj.playwright.exception;

/**
 * 检测到人机校验（验证码 / 滑块 / 安全验证）时抛出的异常。
 *
 * <p>它的语义是「需要人工介入」，不是「技术故障」：调用方可以据此决定
 * 通知运营、更新登录态，或者按任务选项等待后重试。
 * Starter 只负责识别并中断，不做任何自动识别或绕过。</p>
 */
public class HumanChallengeException extends PlaywrightStarterException {

    /**
     * 命中原因，例如 {@code keyword:滑动验证}、{@code selector:iframe[src*=captcha]}。
     */
    private final String reason;

    /**
     * 构造异常。
     *
     * @param reason 命中原因
     */
    public HumanChallengeException(String reason) {
        super("检测到人机校验，需要人工介入后再继续: " + reason);
        this.reason = reason;
    }

    /**
     * 命中原因。
     *
     * @return 命中原因
     */
    public String getReason() {
        return reason;
    }
}
