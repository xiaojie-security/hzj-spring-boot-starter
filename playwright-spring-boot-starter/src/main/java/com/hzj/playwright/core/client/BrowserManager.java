package com.hzj.playwright.core.client;

import com.hzj.playwright.core.page.PlaywrightPage;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 浏览器生命周期管理器。
 *
 * <p>负责持有并复用 {@code Playwright} 实例与单个 {@code Browser}，按需惰性启动浏览器；
 * 每个任务使用独立的 BrowserContext + Page，避免登录态与页面状态互相污染。
 * 与 Python 的 {@code with sync_playwright() as p} 上下文管理语义对齐。</p>
 */
public interface BrowserManager extends AutoCloseable {

    /**
     * 获取已启动的浏览器（首次调用时惰性启动），线程安全。
     *
     * @return 浏览器实例
     */
    com.microsoft.playwright.Browser getBrowser();

    /**
     * 根据自动装配配置新建一个 BrowserContext。
     *
     * @return 新的上下文
     */
    com.microsoft.playwright.BrowserContext newContext();

    /**
     * 新建一个带 Context 的页面封装，调用方必须关闭（实现 AutoCloseable）。
     *
     * @return 页面封装
     */
    PlaywrightPage newPage();

    /**
     * 在临时页面上执行任务，自动关闭页面与上下文，异常同样保证释放。
     *
     * @param action 页面任务
     * @param <T>    返回值类型
     * @return 任务返回值
     */
    <T> T execute(Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行无返回值任务，自动关闭页面与上下文。
     *
     * @param action 页面任务
     */
    void run(Consumer<PlaywrightPage> action);

    /**
     * 手动上报一次任务异常通知。供 {@code service.open(url)} 这类持有页面的场景使用。
     *
     * <p>默认空实现，自定义 BrowserManager 可按需覆盖。
     * 通知失败不会影响原任务。</p>
     *
     * @param stage   失败阶段
     * @param error   原始异常
     * @param pageUrl 页面地址，可为空
     */
    default void notifyFailure(String stage, Throwable error, String pageUrl) {
    }

    /**
     * 浏览器是否已启动。
     *
     * @return true 表示已启动且未关闭
     */
    boolean isLaunched();

    /**
     * 关闭浏览器并释放资源，可重复调用。
     */
    @Override
    void close();
}
