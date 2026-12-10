package com.ecommerce.data.service;

import com.ecommerce.data.domain.dto.DetailRequest;
import com.ecommerce.data.domain.dto.PagesDetailRequest;
import com.ecommerce.data.domain.dto.PagesRequest;
import com.ecommerce.data.domain.dto.SearchRequest;
import com.ecommerce.data.service.impl.TaobaoServiceImpl;
import com.ecommerce.data.support.ExportSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 采集业务层的入参契约。
 *
 * <p>只测「进浏览器之前」就能判定的部分：默认值、地址归一化、空关键词拦截。
 * 这些恰好是最容易在改 DTO 时被悄悄改坏的契约，而且不需要真实浏览器 ——
 * 适配器注入的是 null，一旦有逻辑泄漏到建连之后，测试就会以空指针的形式暴露出来。</p>
 */
class TaobaoServiceImplTest {

    /**
     * 适配器与通知器传 null：本类测试的任何路径都不应该走到它们。
     * 导出支持用真对象，它的 {@code validate} 不碰导出管理器。
     */
    private final TaobaoServiceImpl service =
            new TaobaoServiceImpl(null, null, new ExportSupport(null));

    @Test
    @DisplayName("搜索请求默认值：第 1 页、等人工 90 秒、不导出")
    void searchRequestDefaults() {
        SearchRequest request = new SearchRequest();
        assertEquals(1, request.getPageNo());
        assertEquals(90, request.getHumanWaitSeconds());
        assertFalse(request.getExport().isEnabled());
        assertEquals("EXCEL", request.getExport().getFormat());
    }

    @Test
    @DisplayName("分页请求默认值：2 秒间隔、空页提前结束、不导出")
    void pagesRequestDefaults() {
        PagesRequest request = new PagesRequest();
        assertEquals(1, request.getStartPage());
        assertEquals(3, request.getEndPage());
        assertEquals(2000, request.getPageIntervalMs());
        assertTrue(request.isStopOnEmptyPage());
        assertFalse(request.getExport().isEnabled());
    }

    @Test
    @DisplayName("组合采集的详情开关默认全关，避免默认多花十几秒")
    void pagesDetailRequestDefaults() {
        PagesDetailRequest request = new PagesDetailRequest();
        assertFalse(request.isFetchReviews());
        assertFalse(request.isFetchParams());
        assertFalse(request.isFetchDescImages());
        assertEquals(0, request.getDetailRetries());
        assertTrue(request.isStopOnChallenge());
        assertTrue(request.isStopOnLoginRequired());
        assertFalse(request.getExport().isEnabled());
    }

    @Test
    @DisplayName("详情请求 url 与 itemId 都为空 → 进浏览器之前就失败")
    void detailRequiresUrlOrItemId() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.detail(new DetailRequest()));
        assertTrue(error.getMessage().contains("必须提供 url 或 itemId"));
    }

    @Test
    @DisplayName("itemId 不是纯数字 → 拒绝，而不是拼出一个必然 404 的地址")
    void detailRejectsNonNumericItemId() {
        DetailRequest request = new DetailRequest();
        request.setItemId("1077813198009a");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.detail(request));
        assertTrue(error.getMessage().contains("itemId 必须是纯数字"));
    }

    @Test
    @DisplayName("url 里没有商品 id → 拒绝并说明原因，而不是让它撞 ERR_ABORTED")
    void detailRejectsUrlWithoutItemId() {
        DetailRequest request = new DetailRequest();
        request.setUrl("https://shop123.taobao.com");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.detail(request));
        assertTrue(error.getMessage().contains("url 里找不到商品 id"));
    }

    @Test
    @DisplayName("空白关键词 → 拒绝：发过去只会采回一页推荐商品")
    void searchRejectsBlankKeyword() {
        SearchRequest request = new SearchRequest();
        request.setKeyword("   ");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.search(request));
        assertTrue(error.getMessage().contains("keyword 不能为空"));
    }
}
