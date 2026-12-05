package com.hzj.playwright.exception;

/**
 * Playwright Starter 运行时异常。
 *
 * <p>统一包装底层 Playwright 异常、快照解析异常以及安全守卫拦截，便于业务侧捕获。</p>
 */
public class PlaywrightStarterException extends RuntimeException {

    public PlaywrightStarterException(String message) {
        super(message);
    }

    public PlaywrightStarterException(String message, Throwable cause) {
        super(message, cause);
    }
}
