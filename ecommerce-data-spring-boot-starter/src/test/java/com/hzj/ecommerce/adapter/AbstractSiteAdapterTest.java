package com.hzj.ecommerce.adapter;

import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 基类剩下的东西只有三件：注入 {@code PlaywrightService}、页面快照、以及金额/销量/属性解析工具。
 *
 * <p>模板方法（{@code searchUrl / mapItem / applySource ...}）已随统一模型一起移除，
 * 这里不再盯调用形状 —— 各站点自己实现 {@link SiteAdapter}，怎么编排由它决定。
 * 剩下的用例都围绕「解析口径」，因为这类纯函数一旦回退，导出的金额和销量会静默变成 null。</p>
 */
class AbstractSiteAdapterTest {

    private PlaywrightService service;

    private PlaywrightPage page;

    private ToolsAdapter adapter;

    @BeforeEach
    void setUp() {
        service = mock(PlaywrightService.class);
        page = mock(PlaywrightPage.class);
        when(page.open(anyString())).thenReturn(page);
        when(page.extract(anyString())).thenReturn(List.of());
        adapter = new ToolsAdapter(service);
    }

    @Test
    void constructorShouldRejectNullService() {
        assertThatThrownBy(() -> new ToolsAdapter(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("PlaywrightService");
    }

    /**
     * 快照是排障入口，必须原样转给服务层，不能在基类里加缓存或改写 URL。
     */
    @Test
    void snapshotShouldDelegateToService() {
        PageSnapshot expected = PageSnapshot.builder().url("https://example.com/a").build();
        when(service.snapshot("https://example.com/a")).thenReturn(expected);

        assertThat(adapter.snapshot("https://example.com/a")).isSameAs(expected);
        verify(service).snapshot("https://example.com/a");
    }

    @Test
    void parsePriceShouldHandleCurrencyCommaAndRange() {
        assertThat(adapter.price("￥1.51")).isEqualTo(new BigDecimal("1.51"));
        assertThat(adapter.price("¥1,299.00")).isEqualTo(new BigDecimal("1299.00"));
        // 区间取最低价：页面上「299-399」是同一件商品的价格带，取上限会让整列偏高。
        assertThat(adapter.price("299-399")).isEqualTo(new BigDecimal("299.00"));
        assertThat(adapter.price("1.2万")).isEqualTo(new BigDecimal("12000.00"));
    }

    @Test
    void parsePriceShouldReturnNullWhenNoNumber() {
        assertThat(adapter.price("券后")).isNull();
        assertThat(adapter.price("")).isNull();
        assertThat(adapter.price(null)).isNull();
    }

    @Test
    void parseCountShouldKeepIntegerAndExpandUnit() {
        assertThat(adapter.count("月销 2万+")).isEqualTo(20_000L);
        assertThat(adapter.count("300+人付款")).isEqualTo(300L);
        assertThat(adapter.count("1,234")).isEqualTo(1_234L);
        // 销量向下取整：2.9 万不能报成 3 万，那会把榜单顺序改掉。
        assertThat(adapter.count("2.9万")).isEqualTo(29_000L);
        assertThat(adapter.count("暂无")).isNull();
    }

    @Test
    void trimToNullShouldNormalizeBlank() {
        assertThat(adapter.blank("  包邮 \n")).isEqualTo("包邮");
        assertThat(adapter.blank("   ")).isNull();
        assertThat(adapter.blank(null)).isNull();
    }

    @Test
    void attrShouldTolerateMissingElementAndBlankValue() {
        ExtractedElement element = ExtractedElement.builder()
                .attributes(Map.of("href", "  //item.taobao.com/1 ", "title", "   "))
                .build();

        assertThat(adapter.attrOf(element, "href")).isEqualTo("//item.taobao.com/1");
        assertThat(adapter.attrOf(element, "title")).isNull();
        assertThat(adapter.attrOf(element, "data-missing")).isNull();
        assertThat(adapter.attrOf(null, "href")).isNull();
    }

    /**
     * 属性表宁可返回不可变空表也不要 null —— 调用方习惯直接 {@code forEach}，null 会炸在取值处。
     */
    @Test
    void attributesOfShouldNeverReturnNull() {
        ExtractedElement withAttrs = ExtractedElement.builder()
                .attributes(new LinkedHashMap<>(Map.of("data-id", "42")))
                .build();

        assertThat(adapter.attrs(withAttrs)).containsEntry("data-id", "42");
        assertThat(adapter.attrs(null)).isEmpty();
        assertThat(adapter.attrs(ExtractedElement.builder().attributes(null).build())).isEmpty();
    }

    @Test
    void firstTextShouldReadFirstElementAndIgnoreRest() {
        when(page.extract(".price")).thenReturn(List.of(
                ExtractedElement.builder().text(" ￥9.90 ").build(),
                ExtractedElement.builder().text("￥19.90").build()));

        assertThat(adapter.firstTextOf(page, ".price")).isEqualTo("￥9.90");
        assertThat(adapter.firstTextOf(page, ".none")).isNull();
    }

    /**
     * 只暴露基类的 protected 工具，站点业务方法直接用占位实现 —— 本测试不关心它们。
     */
    private static class ToolsAdapter extends AbstractSiteAdapter {

        ToolsAdapter(PlaywrightService playwrightService) {
            super(playwrightService);
        }

        BigDecimal price(String raw) {
            return parsePrice(raw);
        }

        Long count(String raw) {
            return parseCount(raw);
        }

        String blank(String raw) {
            return trimToNull(raw);
        }

        String attrOf(ExtractedElement element, String key) {
            return attr(element, key);
        }

        Map<String, String> attrs(ExtractedElement element) {
            return attributesOf(element);
        }

        String firstTextOf(PlaywrightPage page, String selector) {
            return firstText(page, selector);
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
        public List<?> search(String keyword, int pageNo, PlaywrightTaskOptions options) {
            return List.of();
        }

        @Override
        public Object detail(String url, PlaywrightTaskOptions options) {
            return url;
        }

        @Override
        public PaginationResult<?> searchPages(String keyword, PlaywrightPageTaskOptions options) {
            return PaginationResult.<Object>builder().build();
        }
    }
}
