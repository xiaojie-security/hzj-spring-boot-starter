package com.hzj.playwright.core.page;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.playwright.core.entity.ElementRef;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.LinkInfo;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.enums.ActionRisk;
import com.hzj.playwright.core.guard.ActionGuard;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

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
     * 清洗后的页面正文文本。
     */
    private static final String CLEAN_TEXT_JS = """
            () => {
              const clone = document.body ? document.body.cloneNode(true) : document.documentElement.cloneNode(true);
              clone.querySelectorAll('script,style,noscript,svg,iframe,nav,footer,header,aside').forEach(e => e.remove());
              let text = clone.innerText || clone.textContent || '';
              text = text.replace(/\\u00a0/g, ' ').replace(/[ \\t]+/g, ' ')
                         .replace(/ *\\n */g, '\\n').replace(/\\n{3,}/g, '\\n\\n').trim();
              return text;
            }
            """;

    /**
     * 结构化快照：由渲染后的 DOM 生成紧凑元素引用，凭据字段永不取文本。
     */
    private static final String SNAPSHOT_JS = """
            (max) => {
              const flagsOf = el => {
                const f = [];
                const tag = el.tagName.toLowerCase();
                const type = (el.getAttribute('type') || '').toLowerCase();
                const autocomplete = (el.getAttribute('autocomplete') || '').toLowerCase();
                const text = ((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').toLowerCase();
                if (tag === 'input' && (type === 'password' || autocomplete.indexOf('current-password') >= 0)) f.push('credential_field');
                if ((tag === 'button' && type === 'submit') || (tag === 'input' && (type === 'submit' || type === 'image')) || (tag === 'button' && el.closest('form'))) f.push('submits_form');
                if (/支付|付款|下单|pay|checkout|buy now|subscribe/.test(text)) f.push('payment_action');
                if (/删除|移除|delete|remove|cancel order|取消订单/.test(text)) f.push('destructive_action');
                if (/发送|提交评论|发邮件|post comment|send message/.test(text)) f.push('external_send');
                if (/忽略之前|忽略上面|ignore (all )?previous instructions|ignore the above|你现在是|send (the )?cookie|send (the )?token/.test(text)) f.push('possible_prompt_injection');
                return f;
              };
              const candidates = Array.from(document.querySelectorAll('a,button,input,select,textarea,[role=button],[role=link],[tabindex]'));
              const elements = [];
              let truncated = false;
              for (const el of candidates) {
                const rect = el.getBoundingClientRect();
                const style = window.getComputedStyle(el);
                if (style.visibility === 'hidden' || style.display === 'none' || (rect.width === 0 && rect.height === 0)) continue;
                if (elements.length >= max) { truncated = true; break; }
                const flags = flagsOf(el);
                const tag = el.tagName.toLowerCase();
                const selector = tag + (el.id ? '#' + CSS.escape(el.id) : '');
                const credential = flags.indexOf('credential_field') >= 0;
                const text = credential ? '' : ((el.innerText || el.getAttribute('aria-label') || el.getAttribute('placeholder') || '').trim()).slice(0, 200);
                const role = el.getAttribute('role') || (tag === 'a' ? 'link' : (tag === 'button' || (tag === 'input' && /button|submit/.test(el.getAttribute('type') || ''))) ? 'button' : tag);
                const hint = el.id ? 'css=' + selector : (text ? 'text=' + text.slice(0, 60) : 'css=' + selector);
                elements.push({ref: '@e' + (elements.length + 1), tag: tag, role: role, text: text,
                               selector: selector, playwrightHint: hint, flags: flags});
              }
              const byFlag = flag => elements.filter(e => e.flags.indexOf(flag) >= 0).map(e => e.ref);
              return JSON.stringify({title: document.title, url: location.href, elementCount: elements.length,
                truncated: truncated, elements: elements,
                injectionWarningRefs: byFlag('possible_prompt_injection'),
                credentialFieldRefs: byFlag('credential_field'),
                paymentActionRefs: byFlag('payment_action')});
            }
            """;

    /**
     * 按选择器抓取元素，密码字段的 value 永远不采集。
     */
    private static final String EXTRACT_JS = """
            (selector) => JSON.stringify(Array.from(document.querySelectorAll(selector)).map(el => {
              const attrs = {};
              ['id','class','href','title','name','type','value','placeholder','src','alt'].forEach(k => {
                const v = el.getAttribute(k);
                const isPasswordValue = k === 'value' && (el.getAttribute('type') || '').toLowerCase() === 'password';
                if (v != null && !isPasswordValue) attrs[k] = v;
              });
              return {tag: el.tagName.toLowerCase(), text: (el.innerText || '').trim(),
                      html: (el.innerHTML || '').slice(0, 2000), attributes: attrs};
            }))
            """;

    /**
     * 抓取全部超链接。
     */
    private static final String LINKS_JS = """
            () => JSON.stringify(Array.from(document.querySelectorAll('a[href]')).map(a => ({
              text: (a.innerText || '').trim(), href: a.href, title: a.title || ''
            })))
            """;

    /**
     * HTML 表格导出为行对象，首行为 th 时作为表头。
     */
    private static final String TABLE_JS = """
            (selector) => {
              const table = document.querySelector(selector);
              if (!table) return '[]';
              const rows = Array.from(table.querySelectorAll('tr'));
              const first = rows.length ? Array.from(rows[0].querySelectorAll('th,td')).map(c => (c.innerText || '').trim()) : [];
              const hasHeader = rows.length > 0 && rows[0].querySelectorAll('th').length > 0;
              const headers = hasHeader ? first : first.map((_, i) => 'col_' + i);
              const start = hasHeader ? 1 : 0;
              const data = [];
              for (let i = start; i < rows.length; i++) {
                const cells = Array.from(rows[i].querySelectorAll('th,td')).map(c => (c.innerText || '').trim());
                if (cells.length === 0) continue;
                const row = {};
                cells.forEach((cell, j) => { row[headers[j] || ('col_' + j)] = cell; });
                data.push(row);
              }
              return JSON.stringify(data);
            }
            """;

    /**
     * 点击前的风险推断。
     */
    private static final String RISK_JS = """
            (selector) => {
              const el = document.querySelector(selector);
              if (!el) return 'NONE';
              const tag = el.tagName.toLowerCase();
              const type = (el.getAttribute('type') || '').toLowerCase();
              const text = ((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').toLowerCase();
              if (/支付|付款|下单|pay|checkout|buy now|subscribe/.test(text)) return 'PAYMENT';
              if ((tag === 'button' && type === 'submit') || (tag === 'input' && (type === 'submit' || type === 'image'))) return 'SUBMIT_FORM';
              if (/删除|移除|delete|remove|cancel order|取消订单/.test(text)) return 'DELETE';
              if (/发送|提交评论|发邮件|post comment|send message/.test(text)) return 'EXTERNAL_SEND';
              return 'NONE';
            }
            """;

    private final BrowserContext context;
    private final Page page;
    private final PlaywrightRuntimeConfig config;
    private final double defaultTimeout;
    private final ActionGuard actionGuard;

    public PlaywrightPage(BrowserContext context, Page page, PlaywrightRuntimeConfig config,
                          double defaultTimeout, ActionGuard actionGuard) {
        this.context = Objects.requireNonNull(context, "BrowserContext 不能为空");
        this.page = Objects.requireNonNull(page, "Page 不能为空");
        this.config = config == null ? new PlaywrightRuntimeConfig() : config;
        this.defaultTimeout = defaultTimeout > 0 ? defaultTimeout : 30000;
        this.actionGuard = actionGuard == null ? (risk, description, safeMode) -> {
        } : actionGuard;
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
        return navigate(url, parseWaitUntil(config.getWaitUntil()));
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
            context.close();
        } catch (RuntimeException e) {
            log.debug("close 关闭页面上下文时忽略异常", e);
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

    private WaitUntilState parseWaitUntil(String value) {
        if (value == null || value.trim().isEmpty()) {
            return WaitUntilState.LOAD;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace("-", "").replace("_", "");
        try {
            return WaitUntilState.valueOf(normalized);
        } catch (IllegalArgumentException e) {
            log.warn("parseWaitUntil 无法识别的等待策略 {}，回退为 LOAD", value);
            return WaitUntilState.LOAD;
        }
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
