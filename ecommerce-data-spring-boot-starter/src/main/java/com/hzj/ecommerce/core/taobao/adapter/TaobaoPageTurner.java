package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.list.TaobaoListScripts;
import com.hzj.ecommerce.core.taobao.selector.PageTurnMode;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PageTurner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 淘宝列表翻页：模拟真人「滚到底、点下一页、等列表换新」。
 *
 * <p><b>为什么不能靠 URL</b>（实测数据，Chrome 158 + 2026 版搜索页）：</p>
 * <ul>
 *     <li>直接打开 {@code ?page=2}：URL 被前端改写回 {@code page=1}，47 条里 46 条与第 1 页重复；</li>
 *     <li>同一 tab 先开第 1 页再导航到 {@code ?page=2}：同样被打回第 1 页；</li>
 *     <li>翻到第 2 页后刷新：又回到第 1 页；</li>
 *     <li>点击站内「下一页」：真正换页，47 条里只有 5 条与第 1 页重叠。</li>
 * </ul>
 *
 * <p>分页状态只存在于页面内存里，所以本类必须复用同一个页面实例、全程不导航不走。
 * 这也意味着<b>详情采集不能占用列表页</b>（一导航分页状态就没了），
 * 由 {@code TaobaoSiteAdapter} 分成「先采完列表、再单独采详情」两阶段来保证。</p>
 */
class TaobaoPageTurner implements PageTurner {

    private static final Logger log = LoggerFactory.getLogger(TaobaoPageTurner.class);

    /**
     * 从地址里读页码，用于校正内部游标。
     *
     * <p>点击下一页后前端会把真实页码写进地址（实测 {@code page=2}），
     * 这是比内部计数更可靠的事实；刷新会重置分页状态，但 {@code reload} 不在本类的路径上。</p>
     */
    private static final Pattern PAGE_IN_URL = Pattern.compile("[?&]page=(\\d+)");

    private final String pageOneUrl;

    private final TaobaoSelectors selectors;

    /**
     * 已知停留在第几页，0 表示未知（页面刚创建或已被带离列表）。
     */
    private int currentPage;

    TaobaoPageTurner(String pageOneUrl, TaobaoSelectors selectors) {
        this.pageOneUrl = pageOneUrl;
        this.selectors = selectors;
    }

    @Override
    public boolean goTo(PlaywrightPage page, int pageNo, String url) {
        if (pageNo <= 1 || selectors.getPageTurnMode() == PageTurnMode.NAVIGATE) {
            page.open(pageNo <= 1 ? pageOneUrl : url);
            currentPage = pageNo;
            return true;
        }
        int actual = pageNoIn(page.url());
        if (actual > 0) {
            currentPage = actual;
        }
        if (currentPage <= 0 || currentPage > pageNo) {
            // 未初始化，或页面被带去了别处（详情采集、异常跳转）：重建分页上下文
            log.debug("分页游标为 {}，目标第 {} 页，重新打开第 1 页建立上下文", currentPage, pageNo);
            page.open(pageOneUrl);
            currentPage = 1;
        }
        while (currentPage < pageNo) {
            Step step = clickNext(page);
            switch (step) {
                case LAST_PAGE -> {
                    log.info("第 {} 页的下一页按钮已禁用，按最后一页处理", currentPage);
                    return false;
                }
                case NO_BUTTON -> {
                    // 结果不足一页时淘宝不渲染翻页器，与「到末页」等价
                    log.info("第 {} 页找不到下一页按钮，按最后一页处理", currentPage);
                    return false;
                }
                case TIMEOUT -> throw new IllegalStateException("点击下一页后 "
                        + selectors.getNextPageWaitMillis() + " ms 内列表未更新，停在第 " + currentPage + " 页");
                default -> {
                    currentPage++;
                    log.debug("已翻到第 {} 页", currentPage);
                }
            }
        }
        return true;
    }

    /**
     * 执行一次点击翻页，把脚本返回的约定字符串翻译成枚举。
     */
    private Step clickNext(PlaywrightPage page) {
        Object raw = page.js(script());
        String result = raw == null ? "" : raw.toString();
        if (result.startsWith("ok:")) {
            return Step.OK;
        }
        if (result.startsWith("timeout:")) {
            return Step.TIMEOUT;
        }
        if ("last-page".equals(result)) {
            return Step.LAST_PAGE;
        }
        if ("no-button".equals(result)) {
            return Step.NO_BUTTON;
        }
        log.warn("翻页脚本返回了无法识别的结果: {}", result);
        return Step.TIMEOUT;
    }

    /**
     * 填充占位符。选择器里含双引号（{@code button[aria-label*="下一页"]}），
     * 脚本里用单引号包裹占位符，替换后仍然是合法字符串字面量。
     */
    private String script() {
        return TaobaoListScripts.NEXT_PAGE
                .replace(TaobaoListScripts.CARD_SELECTOR_PLACEHOLDER, selectors.getItemSelector())
                .replace(TaobaoListScripts.NEXT_SELECTOR_PLACEHOLDER, selectors.getNextPageSelector())
                .replace(TaobaoListScripts.WAIT_PLACEHOLDER,
                        String.valueOf(selectors.getNextPageWaitMillis()));
    }

    private static int pageNoIn(String url) {
        if (url == null) {
            return 0;
        }
        Matcher matcher = PAGE_IN_URL.matcher(url);
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 单次点击的结果。
     */
    private enum Step {
        OK,
        LAST_PAGE,
        NO_BUTTON,
        TIMEOUT
    }
}
