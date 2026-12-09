package com.hzj.ecommerce.core.taobao.list;

import com.hzj.playwright.utils.LoadJavaScriptUtils;

/**
 * 列表页采集用的 JavaScript 脚本常量。
 *
 * <p>脚本正文放在 {@code src/main/resources/script/taobao/list/} 下，这里只声明路径常量，
 * 与本模块详情页脚本（{@code TaobaoDetailScripts}）保持同一套约定。</p>
 */
public final class TaobaoListScripts {

    /**
     * 本模块脚本的 classpath 目录，末尾保留 '/'。
     */
    private static final String SCRIPT_DIR = "script/taobao/list/";

    /**
     * 翻页：滚到底 → 点「下一页」→ 轮询列表是否换新，返回约定字符串。
     *
     * <p>这是淘宝新版搜索页唯一可行的翻页方式：分页状态只活在前端内存，
     * 直接打开 {@code ?page=2} 会被重置回第 1 页（实测 47 条里 46 条重复）。</p>
     *
     * <p>三个占位符由 Java 侧替换：卡片选择器、下一页按钮选择器、等待上限。</p>
     */
    public static final String NEXT_PAGE = LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "next-page.js");

    /**
     * 商品卡片选择器占位符。
     */
    public static final String CARD_SELECTOR_PLACEHOLDER = "__CARD_SELECTOR__";

    /**
     * 「下一页」按钮选择器占位符。
     */
    public static final String NEXT_SELECTOR_PLACEHOLDER = "__NEXT_SELECTOR__";

    /**
     * 等待新列表的上限毫秒占位符。
     */
    public static final String WAIT_PLACEHOLDER = "__WAIT_MS__";

    private TaobaoListScripts() {
    }
}
