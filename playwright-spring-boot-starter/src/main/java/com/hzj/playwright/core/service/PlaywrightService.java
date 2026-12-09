package com.hzj.playwright.core.service;

import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.LinkInfo;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PageCollector;
import com.hzj.playwright.core.pagination.PageTurner;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Playwright 采集服务，对外暴露"打开页面即采集"的一行式 API。
 *
 * <p>所有方法都使用独立的 BrowserContext，调用结束自动关闭，不存在跨任务状态污染。
 * 需要多步交互（登录、翻页、等待）时，使用 {@link #execute(Function)} 拿到
 * {@link PlaywrightPage} 做链式编排。</p>
 */
public interface PlaywrightService {

    /**
     * 在临时页面上执行自定义流程，自动释放资源。
     *
     * @param action 页面流程
     * @param <T>    返回值类型
     * @return 流程结果
     */
    <T> T execute(Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行自定义流程，失败时把异常交给本次任务的通知器。
     *
     * @param notifier 本次任务的通知器，可为空（为空时不通知）
     * @param action   页面流程
     * @param <T>      返回值类型
     * @return 流程结果
     */
    <T> T execute(TaskNotifier notifier, Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行自定义流程，按任务选项处理失败：通知、等待、重试。
     *
     * <p>{@code RETRY_WAIT} 会阻塞当前线程等待人工处理结果，
     * 请把任务放到专用线程池，不要挂在 Web 请求线程上。</p>
     *
     * @param options 任务选项，为空时使用默认（中断、不通知）
     * @param action  页面流程
     * @param <T>     返回值类型
     * @return 流程结果
     */
    <T> T execute(PlaywrightTaskOptions options, Function<PlaywrightPage, T> action);

    /**
     * 在临时页面上执行无返回值流程，自动释放资源。
     *
     * @param action 页面流程
     */
    void run(Consumer<PlaywrightPage> action);

    /**
     * 在临时页面上执行无返回值流程，失败时把异常交给本次任务的通知器。
     *
     * @param notifier 本次任务的通知器，可为空（为空时不通知）
     * @param action   页面流程
     */
    void run(TaskNotifier notifier, Consumer<PlaywrightPage> action);

    /**
     * 在临时页面上执行无返回值流程，按任务选项处理失败：通知、等待、重试。
     *
     * @param options 任务选项，为空时使用默认（中断、不通知）
     * @param action  页面流程
     */
    void run(PlaywrightTaskOptions options, Consumer<PlaywrightPage> action);

    /**
     * 按页码区间分页采集，整个分页过程复用同一个页面与上下文。
     *
     * <p>翻页地址由 {@code urlAt} 提供（站点知识），单页怎么采由 {@code collector} 提供；
     * 页间隔、单页重试、空页停止、失败通知都由 {@link PlaywrightPageTaskOptions} 控制。</p>
     *
     * <p>失败以返回值表达而不是抛异常：{@code completed=false} 表示提前中断，
     * {@code lastSuccessPage} 是断点，把它对应的 {@code nextStartPage()} 写回
     * 下一次的 {@code startPage} 即可断点续采，不会从头重抓。</p>
     *
     * @param options   分页选项，为空时按「只采第 1 页」处理
     * @param urlAt     页码到地址的映射
     * @param collector 单页采集器
     * @param <T>       单条数据模型
     * @return 采集结果与断点信息
     */
    <T> PaginationResult<T> paginate(PlaywrightPageTaskOptions options,
                                     IntFunction<String> urlAt,
                                     PageCollector<T> collector);

    /**
     * 按页码区间分页采集，翻页动作由调用方指定。
     *
     * <p>用于「页码不是地址」的站点：列表状态只活在前端内存里，直接打开第 N 页的
     * 地址会被重置回第 1 页，只能靠点击站内翻页控件换数据。这类站点把点击逻辑
     * 写进 {@link PageTurner}，其余（页间隔、重试、断点、通知）仍由骨架统一处理。</p>
     *
     * @param options   分页选项，为空时按「只采第 1 页」处理
     * @param urlAt     页码到地址的映射
     * @param turner    翻页动作，返回 false 表示没有下一页
     * @param collector 单页采集器
     * @param <T>       单条数据模型
     * @return 采集结果与断点信息
     */
    <T> PaginationResult<T> paginate(PlaywrightPageTaskOptions options,
                                     IntFunction<String> urlAt,
                                     PageTurner turner,
                                     PageCollector<T> collector);

    /**
     * 新建页面并打开 URL，调用方负责关闭。
     *
     * @param url 目标地址
     * @return 已打开页面的封装
     */
    PlaywrightPage open(String url);

    /**
     * 新建页面并打开 URL，打开失败时把异常交给本次任务的通知器。
     *
     * @param url      目标地址
     * @param notifier 本次任务的通知器，可为空（为空时不通知）
     * @return 已打开页面的封装
     */
    PlaywrightPage open(String url, TaskNotifier notifier);

    /**
     * 新建页面并打开 URL，按任务选项处理失败：通知、等待、重试。
     *
     * <p>重试成功时返回的是最后一次尝试的页面；调用方负责关闭。</p>
     *
     * @param url     目标地址
     * @param options 任务选项，为空时使用默认（中断、不通知）
     * @return 已打开页面的封装
     */
    PlaywrightPage open(String url, PlaywrightTaskOptions options);

    /**
     * 采集页面清洗后的正文。
     *
     * @param url 目标地址
     * @return 正文文本
     */
    String text(String url);

    /**
     * 采集指定元素的文本。
     *
     * @param url      目标地址
     * @param selector 选择器
     * @return 元素文本
     */
    String text(String url, String selector);

    /**
     * 按选择器采集元素数据。
     *
     * @param url      目标地址
     * @param selector 选择器
     * @return 元素列表
     */
    List<ExtractedElement> extract(String url, String selector);

    /**
     * 采集指定属性的集合。
     *
     * @param url       目标地址
     * @param selector  选择器
     * @param attribute 属性名
     * @return 属性值列表
     */
    List<String> extractAttribute(String url, String selector, String attribute);

    /**
     * 采集全部超链接。
     *
     * @param url 目标地址
     * @return 链接列表
     */
    List<LinkInfo> links(String url);

    /**
     * 采集 HTML 表格。
     *
     * @param url      目标地址
     * @param selector 表格选择器
     * @return 行数据
     */
    List<Map<String, String>> table(String url, String selector);

    /**
     * 执行 JavaScript 并取回结果。
     *
     * @param url        目标地址
     * @param expression JS 表达式
     * @return 执行结果
     */
    Object js(String url, String expression);

    /**
     * 生成结构化元素引用快照。
     *
     * @param url 目标地址
     * @return 页面快照
     */
    PageSnapshot snapshot(String url);

    /**
     * 页面截图。
     *
     * @param url      目标地址
     * @param path     输出路径
     * @param fullPage 是否整页
     * @return 截图字节
     */
    byte[] screenshot(String url, Path path, boolean fullPage);

    /**
     * 导出 PDF（仅无头 Chromium 支持）。
     *
     * @param url  目标地址
     * @param path 输出路径
     * @return PDF 字节
     */
    byte[] pdf(String url, Path path);

    /**
     * 执行登录流程并保存登录态，后续新建上下文会自动加载。
     *
     * @param path       storageState 输出路径
     * @param loginFlow  登录流程，例如填写账号密码后点击登录
     */
    void saveStorageState(Path path, Consumer<PlaywrightPage> loginFlow);
}
