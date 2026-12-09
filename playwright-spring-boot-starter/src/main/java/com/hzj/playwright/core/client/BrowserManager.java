package com.hzj.playwright.core.client;

import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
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
     * 按任务选项新建一个页面封装，调用方必须关闭。
     *
     * <p>与 {@link #newPage()} 的区别只有连接选址：任务选项里给了 CDP 端点时，
     * 页面建在该端点对应的浏览器上。默认实现忽略选项，等价于 {@link #newPage()}，
     * 这样自行实现的 {@code BrowserManager} 不必被迫跟进新参数。</p>
     *
     * @param options 任务选项，可为空
     * @return 页面封装
     */
    default PlaywrightPage newPage(PlaywrightTaskOptions options) {
        return newPage();
    }

    /**
     * 在临时页面上执行任务，自动关闭页面与上下文，异常同样保证释放。
     *
     * @param action 页面任务
     * @param <T>    返回值类型
     * @return 任务返回值
     */
    <T> T execute(Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行任务，并把本次任务的异常交给指定通知器。
     *
     * @param notifier 本次任务的通知器，可为空（为空时不通知）
     * @param action   页面任务
     * @param <T>      返回值类型
     * @return 任务返回值
     */
    <T> T execute(TaskNotifier notifier, Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行任务，按任务选项处理失败：通知、等待、重试。
     *
     * <p>每次重试都会新建页面与上下文，并重新读取运行时配置，
     * 因此人工更新登录态后下一次尝试即可生效。</p>
     *
     * @param options 任务选项，为空时使用默认（中断、不通知）
     * @param action  页面任务
     * @param <T>     返回值类型
     * @return 任务返回值
     */
    <T> T execute(PlaywrightTaskOptions options, Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行无返回值任务，自动关闭页面与上下文。
     *
     * @param action 页面任务
     */
    void run(Consumer<PlaywrightPage> action);

    /**
     * 在临时页面上执行无返回值任务，并把本次任务的异常交给指定通知器。
     *
     * @param notifier 本次任务的通知器，可为空（为空时不通知）
     * @param action   页面任务
     */
    void run(TaskNotifier notifier, Consumer<PlaywrightPage> action);

    /**
     * 在临时页面上执行无返回值任务，按任务选项处理失败：通知、等待、重试。
     *
     * @param options 任务选项，为空时使用默认（中断、不通知）
     * @param action  页面任务
     */
    void run(PlaywrightTaskOptions options, Consumer<PlaywrightPage> action);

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
