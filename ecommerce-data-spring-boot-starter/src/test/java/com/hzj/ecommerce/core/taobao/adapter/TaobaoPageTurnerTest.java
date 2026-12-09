package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.selector.PageTurnMode;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.page.PlaywrightPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 翻页器单测：这些用例钉住的是「淘宝只能靠点击翻页」这一实测结论，
 * 以及各条收敛/失败路径的语义（返回 false = 正常到底，抛异常 = 该重试）。
 */
class TaobaoPageTurnerTest {

    private static final String PAGE_ONE =
            "https://s.taobao.com/search?q=abc&page=1&search_type=item&tab=all";

    private TaobaoSelectors selectors;

    private PlaywrightPage page;

    private TaobaoPageTurner turner;

    @BeforeEach
    void setUp() {
        selectors = new TaobaoSelectors();
        page = mock(PlaywrightPage.class);
        when(page.open(anyString())).thenReturn(page);
        when(page.url()).thenReturn("about:blank");
        turner = new TaobaoPageTurner(PAGE_ONE, selectors);
    }

    @Test
    void firstPageShouldOpenDirectlyWithoutClicking() {
        assertThat(turner.goTo(page, 1, PAGE_ONE)).isTrue();

        verify(page).open(PAGE_ONE);
        verify(page, never()).js(anyString());
    }

    @Test
    void secondPageShouldOpenFirstPageThenClickOnce() {
        when(page.js(anyString())).thenReturn("ok:11,12,13");

        assertThat(turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2")).isTrue();

        // 分页状态活在前端内存里：必须先把第 1 页开出来，再点过去
        verify(page).open(PAGE_ONE);
        verify(page, times(1)).js(anyString());
    }

    @Test
    void consecutivePagesShouldKeepClickingOnSamePage() {
        // 初始是刚创建的空白页；点击后前端会把真实页码写进地址，游标据此校正
        when(page.url()).thenReturn("about:blank", "https://s.taobao.com/search?q=abc&page=2");
        when(page.js(anyString())).thenReturn("ok:11,12,13");

        turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2");
        turner.goTo(page, 3, "https://s.taobao.com/search?q=abc&page=3");

        // 只打开过一次第 1 页，翻页全靠点击，不重新导航
        verify(page, times(1)).open(anyString());
        verify(page, times(2)).js(anyString());
    }

    @Test
    void retryOnSamePageShouldNotClickAgain() {
        // 采集失败重试时 URL 已经在第 2 页，不该白点一次
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc&page=2");

        assertThat(turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2")).isTrue();

        verify(page, never()).js(anyString());
        verify(page, never()).open(anyString());
    }

    @Test
    void disabledNextButtonShouldEndPaginationInsteadOfFailing() {
        when(page.js(anyString())).thenReturn("last-page");

        assertThat(turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2")).isFalse();
    }

    @Test
    void missingPagerShouldEndPaginationInsteadOfFailing() {
        // 结果不足一页时淘宝不渲染翻页器，语义与「到末页」相同
        when(page.js(anyString())).thenReturn("no-button");

        assertThat(turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2")).isFalse();
    }

    @Test
    void unchangedListAfterClickShouldThrowSoThePageGetsRetried() {
        when(page.js(anyString())).thenReturn("timeout:11,12,13");

        assertThatThrownBy(() -> turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("列表未更新");
    }

    @Test
    void unrecognizedScriptResultShouldBeTreatedAsTimeout() {
        when(page.js(anyString())).thenReturn("something-new");

        assertThatThrownBy(() -> turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void navigateModeShouldOpenTargetUrlDirectly() {
        selectors.setPageTurnMode(PageTurnMode.NAVIGATE);
        String target = "https://s.taobao.com/search?q=abc&page=3";

        assertThat(turner.goTo(page, 3, target)).isTrue();

        verify(page).open(target);
        verify(page, times(1)).open(anyString());
        verify(page, never()).js(anyString());
    }

    @Test
    void scriptShouldCarryConfiguredSelectorsAndWaitLimit() {
        when(page.js(anyString())).thenReturn("ok:11");
        selectors.setNextPageWaitMillis(4321);

        turner.goTo(page, 2, "https://s.taobao.com/search?q=abc&page=2");

        verify(page).js(argThat((String script) -> script.contains("4321")
                && script.contains("next-next")
                && script.contains("doubleCardWrapperAdapt")
                && !script.contains("__NEXT_SELECTOR__")
                && !script.contains("__WAIT_MS__")));
    }
}
