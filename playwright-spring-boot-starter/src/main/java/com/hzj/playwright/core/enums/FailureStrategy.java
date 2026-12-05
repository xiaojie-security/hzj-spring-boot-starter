package com.hzj.playwright.core.enums;

/**
 * 任务失败处理策略，对应 {@code PlaywrightTaskOptions.failureStrategy}。
 *
 * <p>只作用于「任务边界」的一次执行：{@code execute} / {@code run} / {@code open}。
 * 任务内部是不是要重试、怎么重试，由使用方的流程自己决定。</p>
 */
public enum FailureStrategy {

    /**
     * 中断任务：首次失败即停止，抛出原始异常。
     *
     * <p>这是默认策略，行为和未引入任务选项时完全一致。若配置了通知器，
     * 通知会在抛出异常之前发出。</p>
     */
    ABORT("中断任务"),

    /**
     * 等待后重试：失败先通知人工，等待 {@code retryInterval}，
     * 在 {@code maxRetries} 未耗尽前重新执行整个任务。
     *
     * <p>典型场景是风控验证码：第一次失败触发通知，人工在别处完成验证并
     * 更新登录态后，下一次重试会重新读取运行时配置、带着新的登录态继续。</p>
     */
    RETRY_WAIT("等待后重试");

    private final String description;

    FailureStrategy(String description) {
        this.description = description;
    }

    /**
     * 中文描述，便于日志与文档引用。
     *
     * @return 描述文本
     */
    public String description() {
        return description;
    }
}
