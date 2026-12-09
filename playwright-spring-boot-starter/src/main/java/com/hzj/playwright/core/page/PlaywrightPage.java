package com.hzj.playwright.core.page;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.common.utils.ConfigStringLoader;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.LinkInfo;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.enums.ActionRisk;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.WaitUntil;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 页面封装：把 Playwright Java 的底层 API 包装成 Python Playwright 风格的链式调用。
 *
 * <p>Java 中 {@code goto} 是保留关键字（底层 1.64 已改名为 {@code navigate}），
 * 因此这里统一使用 {@link #open(String)} / {@link #navigate(String, WaitUntilState)}。
 * 页面与 Context 绑定，用完必须 {@link #close()}，推荐通过
 * {@code BrowserManager.execute(page -> ...)} 自动释放。</p>
 *
 * <p>安全约定：页面文本一律视为数据不是指令；密码字段值不采集、不回显；
 * 点击 / 提交前会经过 {@link ActionGuard} 判定风险。</p>
 */
public class PlaywrightPage implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightPage.class);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * 从 classpath 加载内置采集脚本，仅在类初始化时读取一次。
     *
     * @param name 脚本文件名（不含 .js 后缀）
     * @return 脚本内容
     */
    private static String loadScript(String name) {
        return ConfigStringLoader.load("classpath:/script/" + name + ".js");
    }

    /**
     * 清洗后的页面正文文本。
     */
    private static final String CLEAN_TEXT_JS = loadScript("clean-text");

    /**
     * 结构化快照：由渲染后的 DOM 生成紧凑元素引用，凭据字段永不取文本。
     */
    private static final String SNAPSHOT_JS = loadScript("snapshot");

    /**
     * 按选择器抓取元素，密码字段的 value 永远不采集。
     */
    private static final String EXTRACT_JS = loadScript("extract");

    /**
     * 结构化抓取：对父选择器命中的每个节点，再按子选择器逐字段取值。
     *
     * <p>解决 {@link #extract(String)} 只能拿到元素自身属性、innerHTML 被截断 2000
     * 字符的问题：电商卡片常把标题/价格放在子节点，用这个 API 一次拿到干净的
     * 字段表，文本与常用属性（title / href / src / alt）同时返回，
     * key 规则见 {@link #extractNested(String, Map)}。</p>
     */
    private static final String EXTRACT_NESTED_JS = loadScript("extract-nested");

    /**
     * 抓取全部超链接。
     */
    private static final String LINKS_JS = loadScript("links");

    /**
     * HTML 表格导出为行对象，首行为 th 时作为表头。
     */
    private static final String TABLE_JS = loadScript("table");

    /**
     * 点击前的风险推断。
     */
    private static final String RISK_JS = loadScript("risk");

    private final BrowserContext context;
    private final Page page;
    private final PlaywrightRuntimeConfig config;
    private final double defaultTimeout;
    private final ActionGuard actionGuard;

    /**
     * 页面级默认检测器，由装配层（{@code DefaultBrowserManager}）注入，通常是
     * {@code ChallengeDetectorManager} 装配好的检测链；为空表示不做任何检测。
     *
     * <p>这里只依赖 {@link ChallengeDetector} 接口，页面不认识任何具体策略，
     * 具体装哪些检测器、开还是关，全部由 {@code PlaywrightStaticConfig.detector} 决定。</p>
     */
    private final ChallengeDetector defaultDetector;

    /**
     * 上下文是否由本页面独占。CDP 接管模式下为 false：上下文属于用户浏览器，
     * 任务结束只能关页面，关掉上下文会把用户已登录的窗口一起关掉。
     */
    private final boolean ownContext;

    public PlaywrightPage(BrowserContext context, Page page, PlaywrightRuntimeConfig config,
                          double defaultTimeout, ActionGuard actionGuard) {
        this(context, page, config, defaultTimeout, actionGuard, true);
    }

    public PlaywrightPage(BrowserContext context, Page page, PlaywrightRuntimeConfig config,
                          double defaultTimeout, ActionGuard actionGuard, boolean ownContext) {
        this(context, page, config, defaultTimeout, actionGuard, ownContext, null);
    }

    /**
     * 完整构造器。
     *
     * @param defaultDetector 页面级默认检测器（通常是检测链），可为空
     */
    public PlaywrightPage(BrowserContext context, Page page, PlaywrightRuntimeConfig config,
                          double defaultTimeout, ActionGuard actionGuard, boolean ownContext,
                          ChallengeDetector defaultDetector) {
        this.context = Objects.requireNonNull(context, "BrowserContext 不能为空");
        this.page = Objects.requireNonNull(page, "Page 不能为空");
        this.config = config == null ? new PlaywrightRuntimeConfig() : config;
        this.defaultTimeout = defaultTimeout > 0 ? defaultTimeout : 30000;
        this.actionGuard = actionGuard == null ? (risk, description, safeMode) -> {
        } : actionGuard;
        this.ownContext = ownContext;
        this.defaultDetector = defaultDetector;
        this.page.setDefaultTimeout(this.defaultTimeout);
        this.page.setDefaultNavigationTimeout(this.defaultTimeout);

    }

    // ------------------------------------------------------------------
    // 导航与等待
    // ------------------------------------------------------------------

    /**
     * 使用默认等待策略打开页面。
     *
     * @param url 目标地址
     * @return 当前页面，支持链式调用
     */
    public PlaywrightPage open(String url) {
        return navigate(url, toWaitUntilState(config.getWaitUntil()));
    }

    /**
     * 按指定等待策略打开页面。
     *
     * @param url       目标地址
     * @param waitUntil 等待策略
     * @return 当前页面
     */
    public PlaywrightPage navigate(String url, WaitUntilState waitUntil) {
        return navigate(url, waitUntil, null);
    }

    /**
     * 打开页面并等待指定选择器出现。
     *
     * @param url          目标地址
     * @param waitUntil    等待策略
     * @param waitSelector 需要等待的选择器，可为空
     * @return 当前页面
     */
    public PlaywrightPage navigate(String url, WaitUntilState waitUntil, String waitSelector) {
        Page.NavigateOptions options = new Page.NavigateOptions()
                .setWaitUntil(waitUntil == null ? WaitUntilState.LOAD : waitUntil)
                .setTimeout(resolveNavigationTimeout());
        page.navigate(url, options);
        if (waitSelector != null && !waitSelector.trim().isEmpty()) {
            waitForSelector(waitSelector);
        }
        return this;
    }

    /**
     * 等待元素可见。
     *
     * @param selector CSS / Playwright 选择器
     * @return 当前页面
     */
    public PlaywrightPage waitForSelector(String selector) {
        page.waitForSelector(selector, new Page.WaitForSelectorOptions()
                .setState(WaitForSelectorState.VISIBLE)
                .setTimeout(defaultTimeout));
        return this;
    }

    /**
     * 等待元素可见，使用指定的超时时间。
     *
     * <p>分页采集、列表页判空这类场景不适合用全局 30 秒超时：等不到就该当作
     * 「本页没有数据」继续往后走，而不是把整个任务卡住。</p>
     *
     * @param selector      CSS / Playwright 选择器
     * @param timeoutMillis 超时毫秒数，小于 0 时使用全局默认值
     * @return 当前页面
     */
    public PlaywrightPage waitForSelector(String selector, double timeoutMillis) {
        page.waitForSelector(selector, new Page.WaitForSelectorOptions()
                .setState(WaitForSelectorState.VISIBLE)
                .setTimeout(timeoutMillis < 0 ? defaultTimeout : timeoutMillis));
        return this;
    }

    // ------------------------------------------------------------------
    // 交互动作
    // ------------------------------------------------------------------

    /**
     * 点击元素，执行前自动判定风险并交由 ActionGuard 处理。
     *
     * @param selector 选择器
     * @return 当前页面
     */
    public PlaywrightPage click(String selector) {
        return click(selector, false);
    }

    /**
     * 点击元素。
     *
     * @param selector 选择器
     * @param force    true 表示跳过风险守卫（需调用方自行确认）
     * @return 当前页面
     */
    public PlaywrightPage click(String selector, boolean force) {
        if (!force) {
            actionGuard.check(detectRisk(selector), "点击 " + selector + " @ " + safeUrl(), config.isSafeMode());
        }
        locator(selector).click();
        return this;
    }

    /**
     * 提交表单（显式风险动作）。
     *
     * @param submitSelector 提交按钮选择器
     * @return 当前页面
     */
    public PlaywrightPage submit(String submitSelector) {
        return submit(submitSelector, false);
    }

    /**
     * 提交表单。
     *
     * @param submitSelector 提交按钮选择器
     * @param force          true 表示跳过风险守卫
     * @return 当前页面
     */
    public PlaywrightPage submit(String submitSelector, boolean force) {
        if (!force) {
            actionGuard.check(ActionRisk.SUBMIT_FORM, "提交表单 " + submitSelector + " @ " + safeUrl(), config.isSafeMode());
        }
        locator(submitSelector).click();
        return this;
    }

    /**
     * 填写输入框，值不会写入任何日志。
     *
     * @param selector 选择器
     * @param value    输入值
     * @return 当前页面
     */
    public PlaywrightPage fill(String selector, String value) {
        locator(selector).fill(value == null ? "" : value);
        return this;
    }

    /**
     * 批量填写表单。
     *
     * @param fields selector - 值 映射
     * @return 当前页面
     */
    public PlaywrightPage fill(Map<String, String> fields) {
        if (fields != null) {
            fields.forEach(this::fill);
        }
        return this;
    }

    /**
     * 下拉选择。
     *
     * @param selector 选择器
     * @param value    选项值
     * @return 当前页面
     */
    public PlaywrightPage selectOption(String selector, String value) {
        locator(selector).selectOption(value);
        return this;
    }

    /**
     * 按键，例如 Enter。
     *
     * @param selector 选择器
     * @param key      按键
     * @return 当前页面
     */
    public PlaywrightPage press(String selector, String key) {
        locator(selector).press(key);
        return this;
    }

    // ------------------------------------------------------------------
    // 人机校验检测（只检测，不绕过）
    // ------------------------------------------------------------------

    /**
     * 等待人工时同一条命中原因的日志间隔：每 2 秒轮询一次，若每次都打 warn
     * 会把控制台刷满，这里只在「原因变化」或「间隔到点」时打印。
     */
    private static final long HUMAN_LOG_INTERVAL_MILLIS = 10_000L;

    /**
     * 解析本次实际使用的检测器：显式传入的优先，其次页面级默认检测器。
     *
     * @param detector 显式检测器，可为空
     * @return 生效的检测器；两者都没有时返回 {@code null}，表示不做检测
     */
    private ChallengeDetector resolveDetector(ChallengeDetector detector) {
        return detector == null ? defaultDetector : detector;
    }

    /**
     * 检测当前页面是否出现人机校验（验证码 / 滑块 / 安全验证）。
     *
     * <p>只做识别，不做自动破解。命中后由调用方决定阻断、通知人工还是更新登录态。
     * 检测器的执行统一走 {@code ChallengeDetectorManager}：这里只把页面递进去，
     * 具体有哪些检测器、按什么顺序跑、要不要跑，全部由装配层决定。</p>
     *
     * @param detector 检测器或检测器链，为空时用页面级默认检测器
     * @return 命中结果；未命中或没有可用检测器时返回 {@code null}
     */
    public ChallengeHit detectChallenge(ChallengeDetector detector) {
        ChallengeDetector effective = resolveDetector(detector);
        return effective == null ? null : effective.detect(page);
    }

    /**
     * 断言当前页面没有人机校验；命中则抛出 {@link HumanChallengeException}。
     *
     * <p>配合 {@code PlaywrightTaskOptions.retryWait(...)} 使用：异常会触发通知人工，
     * 人工完成验证并更新登录态后，下一次重试会重新建上下文、重新读取运行时配置。</p>
     *
     * @param detector 检测器或检测器链，为空时用页面级默认检测器
     * @return 当前页面，支持链式调用
     */
    public PlaywrightPage assertNoChallenge(ChallengeDetector detector) {
        ChallengeHit hit = detectChallenge(detector);
        if (hit != null) {
            throw new HumanChallengeException(hit.describe());
        }
        return this;
    }

    /**
     * 在当前页面上等待人工完成人机校验（人工拖滑块 / 点选 / 输入验证码），检测到解除后继续。
     *
     * <p>这是「暂停 → 通知 → 人工处理 → 继续」链路里最关键的一步：<b>不关闭页面、不换上下文</b>，
     * 因此人工在窗口里解开的验证结果（cookie、验证票据）会留在同一个上下文里，
     * 后续采集可以直接复用。若走「关闭页面再重试」的路径，新上下文拿不到这些票据，
     * 人工刚解开的滑块就白解了。</p>
     *
     * <p>典型用法：</p>
     * <pre>{@code
     * ChallengeHit hit = page.detectChallenge(null);   // 用装配层注入的检测链
     * if (hit != null) {
     *     notifier.notify(...);                  // 通知运营：请到浏览器里拖动滑块
     *     page.waitForHuman(null, 120_000, 2_000);
     * }
     * page.waitForSelector(itemSelector);        // 验证通过后页面通常已跳到目标页
     * }</pre>
     *
     * @param detector      检测器或检测器链，为空时用页面级默认检测器
     * @param timeoutMillis 最长等待时间（毫秒），小于等于 0 时用 120 秒
     * @param pollMillis    轮询间隔（毫秒），小于等于 0 时用 2 秒
     * @return 当前页面，支持链式调用
     * @throws HumanChallengeException 等待超时仍未解除时抛出，携带最后一次命中的原因
     */
    public PlaywrightPage waitForHuman(ChallengeDetector detector, double timeoutMillis, double pollMillis) {
        ChallengeDetector effective = resolveDetector(detector);
        if (effective == null) {
            log.debug("未配置人机校验检测器，waitForHuman 直接返回: {}", safeUrl());
            return this;
        }
        long timeout = timeoutMillis > 0 ? (long) timeoutMillis : 120_000L;
        long poll = pollMillis > 0 ? (long) pollMillis : 2_000L;
        long startedAt = System.currentTimeMillis();
        long deadline = startedAt + timeout;
        long lastLogAt = 0L;
        String lastSignature = null;

        ChallengeHit hit = effective.detect(page);
        while (hit != null) {
            long now = System.currentTimeMillis();
            long remaining = deadline - now;
            if (remaining <= 0) {
                throw new HumanChallengeException("等待人工处理超时（" + timeout + " ms），仍未解除: " + hit.describe());
            }
            String signature = hit.type().name() + '|' + hit.reason();
            if (!signature.equals(lastSignature) || now - lastLogAt >= HUMAN_LOG_INTERVAL_MILLIS) {
                log.warn("检测到{}（{}），已暂停并等待人工处理，剩余 {} 秒，请在浏览器窗口中完成验证",
                        hit.type().label(), hit.describe(), remaining / 1000);
                lastSignature = signature;
                lastLogAt = now;
            }
            page.waitForTimeout(Math.min(poll, remaining));
            hit = effective.detect(page);
        }
        log.info("人机校验已解除（本次等待 {} 秒），继续执行后续步骤",
                (System.currentTimeMillis() - startedAt) / 1000);
        return this;
    }

    // ------------------------------------------------------------------
    // 采集 API
    // ------------------------------------------------------------------

    /**
     * 页面标题。
     *
     * @return 标题
     */
    public String title() {
        return page.title();
    }

    /**
     * 当前地址。
     *
     * @return URL
     */
    public String url() {
        return page.url();
    }

    /**
     * 渲染后的完整 HTML。
     *
     * @return HTML
     */
    public String html() {
        return page.content();
    }

    /**
     * 清洗后的页面正文文本（已移除脚本、样式、导航与页脚，归一化空白）。
     *
     * @return 正文文本
     */
    public String text() {
        Object value = page.evaluate(CLEAN_TEXT_JS);
        return value == null ? "" : value.toString();
    }

    /**
     * 指定元素的可见文本。
     *
     * @param selector 选择器
     * @return 元素文本
     */
    public String text(String selector) {
        return locator(selector).innerText();
    }

    /**
     * 按选择器抓取元素（文本 + HTML + 常用属性），密码字段 value 自动剔除。
     *
     * @param selector 选择器
     * @return 元素数据列表
     */
    public List<ExtractedElement> extract(String selector) {
        return parseList(evaluateJson(EXTRACT_JS, selector), new TypeReference<List<ExtractedElement>>() {
        });
    }

    /**
     * 结构化抓取：父选择器命中每个节点后，在节点内部按子选择器逐字段取值。
     *
     * <p>返回每个父节点一行 Map，字段 key 规则：</p>
     * <ul>
     *     <li>{@code <字段名>}：子节点可见文本（多个命中以空格拼接）；</li>
     *     <li>{@code <字段名>@title / @href / @src / @alt}：子节点对应属性；</li>
     *     <li>{@code @id / @href / @data-spm-act-id / @data-id}：父节点自身属性。</li>
     * </ul>
     *
     * <p>典型用法：电商卡片外层是链接、标题/价格/店铺在子节点，且 innerHTML 可能
     * 超过 {@link #extract(String)} 的 2000 字符上限，此时用本方法按字段提取。</p>
     *
     * @param parentSelector 父节点选择器，例如商品卡片
     * @param fields         字段名到子节点选择器的映射，可为空（此时只取父节点属性）
     * @return 每个父节点一行的字段表，永不为 null
     */
    public List<Map<String, String>> extractNested(String parentSelector, Map<String, String> fields) {
        Map<String, Object> arg = new java.util.LinkedHashMap<>();
        arg.put("selector", parentSelector);
        arg.put("fields", fields == null ? Map.of() : fields);
        return parseList(evaluateJson(EXTRACT_NESTED_JS, arg),
                new TypeReference<List<Map<String, String>>>() {
                });
    }

    /**
     * 抓取指定属性的集合。
     *
     * @param selector  选择器
     * @param attribute 属性名，例如 href
     * @return 属性值列表
     */
    public List<String> extractAttribute(String selector, String attribute) {
        List<String> values = new ArrayList<>();
        for (Locator locator : page.locator(selector).all()) {
            String value = locator.getAttribute(attribute);
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    /**
     * 抓取所有超链接（href 为浏览器解析后的绝对地址）。
     *
     * @return 链接列表
     */
    public List<LinkInfo> links() {
        return parseList(evaluateJson(LINKS_JS, null), new TypeReference<List<LinkInfo>>() {
        });
    }

    /**
     * HTML 表格导出，首行为 th 时作为表头。
     *
     * @param selector 表格选择器
     * @return 行数据列表
     */
    public List<Map<String, String>> table(String selector) {
        return parseList(evaluateJson(TABLE_JS, selector),
                new TypeReference<List<Map<String, String>>>() {
                });
    }

    /**
     * 生成结构化元素引用快照，不把整页 HTML 交给调用方。
     *
     * @return 页面快照
     */
    public PageSnapshot snapshot() {
        String json = evaluateJson(SNAPSHOT_JS, config.getMaxSnapshotElements());
        PageSnapshot snapshot = parseObject(json, new TypeReference<PageSnapshot>() {
        });
        if (snapshot == null) {
            return PageSnapshot.builder().title(title()).url(url()).build();
        }
        if (snapshot.getElements() == null) {
            snapshot.setElements(new ArrayList<>());
        }
        return snapshot;
    }

    /**
     * 执行任意 JavaScript 表达式。
     *
     * @param expression JS 表达式
     * @return 执行结果
     */
    public Object js(String expression) {
        return page.evaluate(expression);
    }

    /**
     * 执行 JavaScript，并把结果序列化为 JSON 字符串。
     *
     * @param expression JS 表达式
     * @return JSON 字符串
     */
    public String jsJson(String expression) {
        String result = evaluateJson(expression, null);
        return result == null ? "null" : result;
    }

    // ------------------------------------------------------------------
    // 截图 / PDF / 登录态
    // ------------------------------------------------------------------

    /**
     * 页面截图。
     *
     * @param path     输出路径，可为空（此时只返回字节）
     * @param fullPage 是否整页截图
     * @return 截图字节
     */
    public byte[] screenshot(Path path, boolean fullPage) {
        Page.ScreenshotOptions options = new Page.ScreenshotOptions().setFullPage(fullPage);
        if (path != null) {
            createParentDirs(path);
            options.setPath(path);
        }
        return page.screenshot(options);
    }

    /**
     * 导出 PDF（仅无头 Chromium 支持）。
     *
     * @param path 输出路径
     * @return PDF 字节
     */
    public byte[] pdf(Path path) {
        Page.PdfOptions options = new Page.PdfOptions();
        if (path != null) {
            createParentDirs(path);
            options.setPath(path);
        }
        return page.pdf(options);
    }

    /**
     * 保存当前登录态到 storageState 文件。
     *
     * <p>该文件包含 cookie / token，按密钥对待：不要提交到 git，不要回显内容。</p>
     *
     * @param path 输出路径
     */
    public void saveStorageState(Path path) {
        Objects.requireNonNull(path, "登录态文件路径不能为空");
        createParentDirs(path);
        context.storageState(new BrowserContext.StorageStateOptions().setPath(path));
        log.warn("saveStorageState 登录态已写入 {}，请按密钥对待该文件，不要提交到版本库", path);
    }

    // ------------------------------------------------------------------
    // 底层访问与释放
    // ------------------------------------------------------------------

    /**
     * 获取底层 Playwright Page，供高级场景直接调用。
     *
     * @return 原生 Page
     */
    public Page raw() {
        return page;
    }

    /**
     * 获取底层 BrowserContext。
     *
     * @return 原生 Context
     */
    public BrowserContext context() {
        return context;
    }


    @Override
    public void close() {
        try {
            if (ownContext) {
                context.close();
            } else {
                // CDP 模式：只关当前标签页，用户浏览器与其他标签页保持原样
                page.close();
            }
        } catch (RuntimeException e) {
            log.debug("close 释放页面时忽略异常", e);
        }
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private Locator locator(String selector) {
        return page.locator(selector).first();
    }

    private double resolveNavigationTimeout() {
        return config.getNavigationTimeout() > 0 ? config.getNavigationTimeout() : defaultTimeout;
    }

    private WaitUntilState toWaitUntilState(WaitUntil waitUntil) {
        if (waitUntil == null) {
            return WaitUntilState.LOAD;
        }
        return WaitUntilState.valueOf(waitUntil.name());
    }

    private ActionRisk detectRisk(String selector) {
        Object value = page.evaluate(RISK_JS, selector);
        if (value == null) {
            return ActionRisk.NONE;
        }
        try {
            return ActionRisk.valueOf(value.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ActionRisk.NONE;
        }
    }

    /**
     * 去掉 query 与 fragment，避免 URL 中的 token 进入日志。
     */
    private String safeUrl() {
        String current = page.url();
        if (current == null) {
            return "";
        }
        int index = current.indexOf('?');
        if (index < 0) {
            index = current.indexOf('#');
        }
        return index < 0 ? current : current.substring(0, index);
    }

    private String evaluateJson(String expression, Object arg) {
        Object result = arg == null ? page.evaluate(expression) : page.evaluate(expression, arg);
        if (result == null) {
            return null;
        }
        if (result instanceof String) {
            return (String) result;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(result);
        } catch (Exception e) {
            throw new PlaywrightStarterException("JS 结果序列化失败", e);
        }
    }

    private <T> T parseObject(String json, TypeReference<T> type) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(json, type);
        } catch (Exception e) {
            throw new PlaywrightStarterException("JS 结果解析失败: " + json, e);
        }
    }

    private <T> List<T> parseList(String json, TypeReference<List<T>> type) {
        List<T> result = parseObject(json, type);
        return result == null ? new ArrayList<>() : result;
    }

    private static void createParentDirs(Path path) {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (Exception e) {
                throw new PlaywrightStarterException("创建目录失败: " + parent, e);
            }
        }
    }
}
