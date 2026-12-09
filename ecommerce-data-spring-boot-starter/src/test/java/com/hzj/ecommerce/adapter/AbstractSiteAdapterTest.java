package com.hzj.ecommerce.adapter;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductPage;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 基类的任务选项透传：带选项走 {@code execute(options, ...)}，不带选项走 {@code execute(...)}。
 *
 * <p>这两条分支决定了 CDP 端点能否真的生效 —— 选项被忽略时采集照样「成功」，
 * 只是连错了浏览器，所以必须有用例盯着调用形状。</p>
 */
class AbstractSiteAdapterTest {

    private static final String ENDPOINT = "http://10.0.0.5:19223";

    private PlaywrightService service;

    private PlaywrightPage page;

    private TestAdapter adapter;

    @BeforeEach
    void setUp() {
        service = mock(PlaywrightService.class);
        page = mock(PlaywrightPage.class);
        when(page.open(anyString())).thenReturn(page);
        when(page.extract(anyString())).thenReturn(List.of());
        adapter = new TestAdapter(service);
    }

    private static PlaywrightTaskOptions at(String endpoint) {
        return PlaywrightTaskOptions.builder().cdpEndpoint(endpoint).build();
    }

    /**
     * 带选项时，重载的 execute 必须被调用，且旧的一参版本不能被调用。
     */
    @Test
    void searchWithOptionsShouldDelegateToOptionsExecute() {
        PlaywrightTaskOptions options = at(ENDPOINT);
        when(service.execute(eq(options), any()))
                .thenAnswer(invocation -> apply(invocation.getArgument(1)));

        adapter.search("耳机", 2, options);

        verify(service).execute(eq(options), any());
        verify(service, never()).execute(anyOfFunction());
    }

    /**
     * 不带选项时回落到静态配置，行为与改动前一致。
     */
    @Test
    void searchWithoutOptionsShouldKeepDefaultExecute() {
        when(service.execute(anyOfFunction())).thenAnswer(invocation -> apply(invocation.getArgument(0)));

        adapter.search("耳机", 1);

        verify(service).execute(anyOfFunction());
    }

    /**
     * searchPage 的默认实现要把选项一路带到 search，而不是走无选项版本。
     */
    @Test
    void searchPageWithOptionsShouldCarryOptions() {
        PlaywrightTaskOptions options = at(ENDPOINT);
        when(service.execute(eq(options), any()))
                .thenAnswer(invocation -> apply(invocation.getArgument(1)));

        ProductPage result = adapter.searchPage("耳机", 3, options);

        assertThat(result.getSiteId()).isEqualTo("test-site");
        assertThat(result.getSiteName()).isEqualTo("测试站");
        assertThat(result.getKeyword()).isEqualTo("耳机");
        assertThat(result.getPageNo()).isEqualTo(3);
        assertThat(result.getItems()).isEmpty();
        verify(service).execute(eq(options), any());
        verify(service, never()).execute(anyOfFunction());
    }

    /**
     * 详情同样按选项选址。
     */
    @Test
    void detailWithOptionsShouldDelegateToOptionsExecute() {
        PlaywrightTaskOptions options = at(ENDPOINT);
        when(service.execute(eq(options), any()))
                .thenAnswer(invocation -> apply(invocation.getArgument(1)));
        when(page.url()).thenReturn("https://example.com/item/1");

        ProductDetail detail = adapter.detail("https://example.com/item/1", options);

        assertThat(detail.getSiteId()).isEqualTo("test-site");
        assertThat(detail.getUrl()).isEqualTo("https://example.com/item/1");
        verify(service).execute(eq(options), any());
        verify(service, never()).execute(anyOfFunction());
    }

    /**
     * 无选项的详情采集走默认链路。
     */
    @Test
    void detailWithoutOptionsShouldKeepDefaultExecute() {
        when(service.execute(anyOfFunction())).thenAnswer(invocation -> apply(invocation.getArgument(0)));

        adapter.detail("https://example.com/item/1");

        verify(service).execute(anyOfFunction());
    }

    @SuppressWarnings("unchecked")
    private static Function<PlaywrightPage, ?> anyOfFunction() {
        return any(Function.class);
    }

    /**
     * 把任务函数作用到 mock 页面上，让执行链路能真正跑完。
     */
    @SuppressWarnings("unchecked")
    private <T> T apply(Object action) {
        return ((Function<PlaywrightPage, T>) action).apply(page);
    }

    /**
     * 最小可用的站点适配器：只声明站点知识，不覆写任何采集流程。
     */
    private static class TestAdapter extends AbstractSiteAdapter {

        TestAdapter(PlaywrightService playwrightService) {
            super(playwrightService);
        }

        @Override
        public String siteId() {
            return "test-site";
        }

        @Override
        public String siteName() {
            return "测试站";
        }

        @Override
        protected String searchUrl(String keyword, int pageNo) {
            return "https://example.com/search?q=" + keyword + "&page=" + pageNo;
        }

        @Override
        protected String itemSelector() {
            return ".item";
        }

        @Override
        protected ProductItem mapItem(ExtractedElement element) {
            return null;
        }
    }
}
