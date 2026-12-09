package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailScripts;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PageCollector;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 淘宝适配器的映射、地址拼装、空页判定，以及三块扩展区域的开关行为。
 *
 * <p>不联网：列表项用构造出来的 {@link ExtractedElement} / 字段行，页面用 Mock 替代，
 * 选择器正确性需要在真实页面上用 {@code snapshot} 校准。</p>
 *
 * <p>详情部分守两件事：<b>默认只采核心区</b>（三个扩展开关关着时不能有任何额外脚本动作），
 * 以及<b>开关打开后确实取到了对应区域的数据</b>。前者是成本约束，后者是功能约束，缺一不可。</p>
 */
class TaobaoSiteAdapterTest {

    private final TaobaoSelectors selectors = TaobaoSelectors.defaults();

    private TaobaoSiteAdapter adapter() {
        return new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors, null);
    }

    /**
     * Mock 检测器：{@code enabled()} 在 Mockito 里默认 false，必须显式打开，
     * 否则 {@code ChallengeGuard} 会按契约跳过它。
     */
    private ChallengeDetector mockDetector() {
        ChallengeDetector detector = mock(ChallengeDetector.class);
        when(detector.enabled()).thenReturn(true);
        return detector;
    }

    // ------------------------------------------------------------------
    // 列表映射
    // ------------------------------------------------------------------

    @Test
    void shouldMapStructuredDataAttributes() {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("data-nid", "654321");
        attrs.put("data-title", "小米蓝牙耳机");
        attrs.put("data-price", "1299.00");
        attrs.put("data-sales", "月销 2万+");
        attrs.put("data-nick", "小米官方旗舰店");
        attrs.put("data-sellerLoc", "浙江 杭州");
        attrs.put("data-category", "手机配件");
        attrs.put("data-pic", "//img.alicdn.com/abc.jpg");
        attrs.put("class", "item J_MouserOnverReq");

        ExtractedElement element = ExtractedElement.builder()
                .tag("div")
                .text("小米蓝牙耳机 包邮 天猫")
                .html("<a href=\"//item.taobao.com/item.htm?id=654321\">查看</a>")
                .attributes(attrs)
                .build();

        TaobaoItem item = adapter().mapItem(element);

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("654321");
        assertThat(item.getTitle()).isEqualTo("小米蓝牙耳机");
        assertThat(item.getUrl()).isEqualTo("https://item.taobao.com/item.htm?id=654321");
        assertThat(item.getImageUrl()).isEqualTo("https://img.alicdn.com/abc.jpg");
        assertThat(item.getPrice()).isEqualByComparingTo("1299.00");
        assertThat(item.getSalesCount()).isEqualTo(20_000L);
        assertThat(item.getSalesCountText()).isEqualTo("月销 2万+");
        assertThat(item.getShopName()).isEqualTo("小米官方旗舰店");
        assertThat(item.getLocation()).isEqualTo("浙江 杭州");
        assertThat(item.getCategory()).isEqualTo("手机配件");
        assertThat(item.getTags()).contains("包邮", "天猫");
        assertThat(item.getExtra()).isEmpty();
    }

    @Test
    void shouldFallbackToHrefAndTitleAttribute() {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("href", "//item.taobao.com/item.htm?id=777&spm=a1");
        attrs.put("title", "回退标题");

        TaobaoItem item = adapter().mapItem(
                ExtractedElement.builder().tag("a").attributes(attrs).build());

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("777");
        assertThat(item.getTitle()).isEqualTo("回退标题");
        assertThat(item.getUrl()).isEqualTo("https://item.taobao.com/item.htm?id=777&spm=a1");
        assertThat(item.getPrice()).isNull();
    }

    @Test
    void shouldSkipElementWithoutIdentity() {
        ExtractedElement ad = ExtractedElement.builder()
                .tag("div")
                .text("广告位")
                .html("<span>推荐</span>")
                .build();

        assertThat(adapter().mapItem(ad)).isNull();
        assertThat(adapter().mapItem(null)).isNull();
    }

    /**
     * 价格解析不了时把原文留在 extra：导出后还能人工回看「面议」这类写法，
     * 而不是面对一个空列去猜是采漏了还是页面真没价。
     */
    @Test
    void shouldKeepRawPriceInExtraWhenParseFails() {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("data-nid", "1");
        attrs.put("data-price", "面议");

        TaobaoItem item = adapter().mapItem(
                ExtractedElement.builder().tag("div").attributes(attrs).build());

        assertThat(item.getPrice()).isNull();
        assertThat(item.getExtra()).containsEntry("data-price", "面议");
    }

    @Test
    void shouldMapNewTaobaoCardFields() {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("@id", "item_id_790408217434");
        row.put("@href", "//item.taobao.com/item.htm?id=790408217434&ns=1&spm=a21n57");
        row.put("@data-spm-act-id", "790408217434");
        row.put("title@title", "TEST ECOSAR 2.2软件安装包毒性分析软件配置JAVA送学习教程视频");
        row.put("title", "TEST ECOSAR 2.2软件安装包毒性分析软件配置JAVA送学习教程视频");
        row.put("priceInt", "11");
        row.put("sales", "200+人付款");
        row.put("location", "广东 深圳");
        row.put("shop", "5年老店 五星科研");
        row.put("image@src", "https://g-search3.alicdn.com/img/bao/uploaded/i4/test.jpg");
        row.put("badge", "24小时内发 包邮 公益宝贝");

        TaobaoItem item = adapter().mapCard(row);

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("790408217434");
        assertThat(item.getUrl()).startsWith("https://item.taobao.com/item.htm?id=790408217434");
        assertThat(item.getTitle()).contains("ECOSAR 2.2");
        assertThat(item.getPrice()).isEqualByComparingTo("11.00");
        assertThat(item.getSalesCount()).isEqualTo(200L);
        assertThat(item.getSalesCountText()).isEqualTo("200+人付款");
        assertThat(item.getShopName()).isEqualTo("5年老店 五星科研");
        assertThat(item.getLocation()).isEqualTo("广东 深圳");
        assertThat(item.getImageUrl()).startsWith("https://g-search3.alicdn.com/");
        assertThat(item.getTags()).contains("包邮");
    }

    @Test
    void shouldPreferNestedFieldsOnParsePage() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of(
                ExtractedElement.builder().tag("a").attributes(Map.of("class", "doubleCardWrapperAdapt--xxx")).build()));
        Map<String, String> row = new LinkedHashMap<>();
        row.put("@id", "item_id_888");
        row.put("@href", "//item.taobao.com/item.htm?id=888");
        row.put("title", "新版结构化商品");
        row.put("priceInt", "9");
        when(page.extractNested(anyString(), any())).thenReturn(List.of(row));

        List<TaobaoItem> items = adapter().parseCurrentPage(page, 1);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getItemId()).isEqualTo("888");
        assertThat(items.get(0).getPrice()).isEqualByComparingTo("9.00");
        verify(page).extractNested(anyString(), any());
    }

    @Test
    void shouldMapCardPriceWithFloatPart() {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("@href", "//item.taobao.com/item.htm?id=12345");
        row.put("title", "带小数价格");
        row.put("priceInt", "129");
        row.put("priceFloat", "50");

        TaobaoItem item = adapter().mapCard(row);

        assertThat(item).isNotNull();
        assertThat(item.getPrice()).isEqualByComparingTo("129.50");
    }

    @Test
    void shouldBuildSearchUrlWithPageAndEncoding() {
        String first = adapter().searchUrl("蓝牙耳机", 1);
        String third = adapter().searchUrl("蓝牙 耳机", 3);

        assertThat(first).isEqualTo("https://s.taobao.com/search?q=%E8%93%9D%E7%89%99%E8%80%B3%E6%9C%BA"
                + "&page=1&search_type=item&tab=all&ie=utf8");
        assertThat(third).contains("q=%E8%93%9D%E7%89%99%20%E8%80%B3%E6%9C%BA").contains("&page=3&");
        // 新版搜索页不认老式 s 偏移量，地址里不该再出现
        assertThat(third).doesNotContain("&s=");
    }

    /**
     * 分页必须把「点击翻页器」传进骨架。
     *
     * <p>这条断言防的是回归：一旦有人把 {@code paginate} 改回三参（地址翻页），
     * 代码照样能编译、第一页照样有 48 条，只是第 2 页之后会被前端重置回第 1 页，
     * 去重后每页只剩几条 —— 这种错误不会抛异常，只会静默少数据。</p>
     */
    @Test
    void searchPagesShouldPassClickTurnerToPagination() {
        PlaywrightService service = mock(PlaywrightService.class);
        // doReturn 而不是 when(...)：paginate 是泛型方法，when 形式会把 T 推断成 Object
        doReturn(PaginationResult.<TaobaoItem>builder()
                .startPage(1).endPage(1).lastSuccessPage(1).completed(true)
                .pagesAttempted(1).items(List.of()).build())
                .when(service).paginate(any(), any(), any(), any());

        new TaobaoSiteAdapter(service, selectors, List.of())
                .searchPages("abc", PlaywrightPageTaskOptions.of(1, 1));

        verify(service).paginate(any(), any(), any(TaobaoPageTurner.class), any());
    }

    @Test
    void shouldDetectLoginHosts() {        TaobaoSiteAdapter adapter = adapter();

        assertThat(adapter.isLoginUrl("https://login.taobao.com/member/login.jhtml")).isTrue();
        assertThat(adapter.isLoginUrl("https://login.tmall.com/?redirect")).isTrue();
        assertThat(adapter.isLoginUrl("https://s.taobao.com/search?q=abc")).isFalse();
        assertThat(adapter.isLoginUrl(null)).isFalse();
    }

    @Test
    void shouldFillSourceMetadataWhenParsingPage() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of(
                ExtractedElement.builder()
                        .tag("div")
                        .attributes(Map.of("data-nid", "42", "data-title", "商品"))
                        .build()));

        List<TaobaoItem> items = adapter().parseCurrentPage(page, 2);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getSiteId()).isEqualTo("taobao");
        assertThat(items.get(0).getSiteName()).isEqualTo("淘宝");
        assertThat(items.get(0).getPageNo()).isEqualTo(2);
        assertThat(items.get(0).getCrawledAt()).isNotNull();
    }

    @Test
    void shouldReturnEmptyWhenPageExplainsNoResult() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.waitForSelector(anyString(), anyDouble())).thenReturn(page);
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of());
        when(page.extract(selectors.getEmptyResultSelector()))
                .thenReturn(List.of(ExtractedElement.builder().tag("div").build()));

        assertThat(adapter().parseCurrentPage(page, 1)).isEmpty();
    }

    /**
     * 0 条且没有空结果标记必须报错：否则分页会把「选择器失效」当成「翻到底了」，
     * 静默丢数据。
     */
    @Test
    void shouldFailFastWhenSelectorMatchesNothing() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.waitForSelector(anyString(), anyDouble())).thenReturn(page);
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of());
        when(page.extract(selectors.getEmptyResultSelector())).thenReturn(List.of());
        when(page.text()).thenReturn("这里是一堆看不懂的新版页面结构");

        assertThatThrownBy(() -> adapter().parseCurrentPage(page, 1))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("选择器可能已失效")
                .hasMessageContaining("页面诊断");
    }

    @Test
    void shouldRaiseHumanChallengeWhenCaptchaDetected() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        Page raw = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.raw()).thenReturn(raw);
        ChallengeDetector detector = mockDetector();
        when(detector.detect(raw)).thenReturn(ChallengeHit.of(
                ChallengeType.HUMAN_VERIFICATION, "human-verification", "iframe-src:_____tmd_____", null));
        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors, List.of(detector));

        assertThatThrownBy(() -> adapter.parseCurrentPage(page, 1))
                .isInstanceOf(HumanChallengeException.class)
                .hasMessageContaining("iframe-src:_____tmd_____");
    }

    @Test
    void shouldWaitForHumanThenCollect() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        Page raw = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.raw()).thenReturn(raw);
        ChallengeDetector detector = mockDetector();
        // 前两次命中（前置断言 + 等待首轮），第三轮起解除，模拟人工拖完滑块
        when(detector.detect(raw)).thenReturn(
                ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, "human-verification",
                        "iframe-src:_____tmd_____", null),
                ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, "human-verification",
                        "iframe-src:_____tmd_____", null),
                null);
        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors, List.of(detector));
        when(page.waitForSelector(anyString(), anyDouble())).thenReturn(page);
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of(
                ExtractedElement.builder()
                        .tag("div")
                        .attributes(Map.of("data-nid", "9", "data-title", "华为手机"))
                        .build()));
        List<Map<String, Object>> notifications = new ArrayList<>();
        PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(5000, n -> {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("stage", n.getStage());
            record.put("message", n.getMessage());
            notifications.add(record);
        });

        List<TaobaoItem> items = adapter.parseCurrentPage(page, 1, options);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getItemId()).isEqualTo("9");
        verify(raw, atLeast(1)).waitForTimeout(anyDouble());
        assertThat(notifications).isNotEmpty();
        assertThat(notifications.get(0).get("stage")).isEqualTo("captcha");
    }

    // ------------------------------------------------------------------
    // 详情：核心区
    // ------------------------------------------------------------------

    @Test
    void detailShouldHonorHumanWaitOptions() {
        PlaywrightService service = mock(PlaywrightService.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        Page raw = mock(Page.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=123");
        when(page.title()).thenReturn("测试商品");
        when(page.raw()).thenReturn(raw);
        ChallengeDetector detector = mockDetector();
        when(detector.detect(raw)).thenReturn(
                ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, "human-verification",
                        "selector:#nc_1_wrapper", null),
                ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION, "human-verification",
                        "selector:#nc_1_wrapper", null),
                null);
        when(page.extract(anyString())).thenReturn(List.of());
        when(service.execute(any(PlaywrightTaskOptions.class), any())).thenAnswer(invocation -> {
            Function<PlaywrightPage, TaobaoDetail> action = invocation.getArgument(1);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(5000, null);
        TaobaoDetail item = adapter.detail("https://item.taobao.com/item.htm?id=123", options);

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("123");
        verify(raw, atLeast(1)).waitForTimeout(anyDouble());
    }

    @Test
    void detailShouldParseNewDomStructure() {
        PlaywrightService service = mock(PlaywrightService.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://detail.tmall.com/item.htm?id=1080830820725");
        when(page.title()).thenReturn("页面标题兜底");
        when(page.raw()).thenReturn(mock(Page.class));
        ChallengeDetector detector = mockDetector();

        // 按选择器返回新版详情页节点：标题走 title 属性，价格/店铺走 innerText，主图走 src
        when(page.extract(anyString())).thenAnswer(invocation -> {
            String selector = invocation.getArgument(0);
            if (selector.contains("mainTitle--")) {
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("title", "HUAWEI Mate 90 Pro 麒麟9035 华为官方旗舰店");
                return List.of(ExtractedElement.builder().tag("span")
                        .text("HUAWEI Mate 90 Pro 麒麟9035 华为官方旗舰店")
                        .attributes(attrs).build());
            }
            if (selector.contains("highlightPrice--")) {
                return List.of(ExtractedElement.builder().tag("div").text("￥6999起").build());
            }
            if (selector.contains("shopName--")) {
                return List.of(ExtractedElement.builder().tag("span").text("华为官方旗舰店").build());
            }
            if (selector.contains("mainPic--")) {
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("src", "//img.alicdn.com/imgextra/main.jpg");
                return List.of(ExtractedElement.builder().tag("img").attributes(attrs).build());
            }
            return List.of();
        });
        when(service.execute(any(Function.class))).thenAnswer(invocation -> {
            Function<PlaywrightPage, TaobaoDetail> action = invocation.getArgument(0);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        TaobaoDetail item = adapter.detail("https://item.taobao.com/item.htm?id=1080830820725");

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("1080830820725");
        assertThat(item.getTitle()).isEqualTo("HUAWEI Mate 90 Pro 麒麟9035 华为官方旗舰店");
        assertThat(item.getPrice()).isEqualByComparingTo("6999.00");
        assertThat(item.getShopName()).isEqualTo("华为官方旗舰店");
        assertThat(item.getImages()).containsExactly("https://img.alicdn.com/imgextra/main.jpg");
    }

    // ------------------------------------------------------------------
    // 详情：三个扩展区域的开关
    // ------------------------------------------------------------------

    /**
     * 默认（三个开关全关）只允许执行核心区那一段脚本。
     *
     * <p>这条用例是<b>成本守门人</b>：万一有人把某个扩展采集从「按开关」改成「顺便采一下」，
     * 单条详情的耗时就会从 9 秒涨到 15 秒以上，批量场景直接翻倍。</p>
     */
    @Test
    void defaultOptionsShouldOnlyRunCoreScript() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("核心区标题");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);

        TaobaoDetail detail = detailOf(page, TaobaoDetailOptions.defaults());

        assertThat(detail.getTitle()).isEqualTo("核心区标题");
        verify(page).js(TaobaoDetailScripts.EXTRACT_DATA);
        verify(page, never()).js(TaobaoDetailScripts.EXTRACT_PARAMS);
        // 评价脚本被替换过占位符，只能按正文特征匹配
        verify(page, never()).js(argThat((String script) -> script.contains("const LIMIT = ")));
        verify(page, never()).js(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD);
        verify(page, never()).js(TaobaoDetailScripts.OPEN_PARAMS_TAB);
        verify(page, never()).js(TaobaoDetailScripts.OPEN_REVIEW_TAB);
        verify(page, never()).js(TaobaoDetailScripts.EXTRACT_DESC_IMAGES);
        // 图文详情会新开标签页，默认连 context 都不该碰
        verify(page, never()).context();
        assertThat(detail.getParams()).isEmpty();
        assertThat(detail.getReviews()).isEmpty();
        assertThat(detail.getDescImages()).isEmpty();
    }

    /**
     * 参数页签默认是展开的，能直接抽到就别点 —— 点一次会把页面滚走，
     * 对「只要参数」的场景是纯开销。
     */
    @Test
    void fetchParamsShouldReadTableWithoutClickingTabWhenAlreadyExpanded() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=2");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.EXTRACT_PARAMS))
                .thenReturn("[ [\"品牌\",\"HUAWEI\"], [\"型号\",\"Mate 90 Pro\"] ]");

        TaobaoDetail detail = detailOf(page, TaobaoDetailOptions.builder().fetchParams(true).build());

        assertThat(detail.getParams()).containsEntry("品牌", "HUAWEI")
                .containsEntry("型号", "Mate 90 Pro");
        assertThat(detail.paramCount()).isEqualTo(2);
        verify(page, never()).js(TaobaoDetailScripts.OPEN_PARAMS_TAB);
    }

    /**
     * 抽不到说明页签是收起的：点开、等渲染、再抽一次。
     *
     * <p>这里也钉住「点不开就放弃」——{@code open-params-tab.js} 返回 false 时不能
     * 再抽一次空表，那会白等 1.2 秒。</p>
     */
    @Test
    void fetchParamsShouldClickTabWhenTableIsEmpty() {
        selectors.setParamTabWaitMillis(0);
        AtomicInteger extractCalls = new AtomicInteger();
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=3");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.EXTRACT_PARAMS)).thenAnswer(invocation ->
                extractCalls.incrementAndGet() == 1 ? null : "[ [\"操作系统\",\"HarmonyOS\"] ]");
        when(page.js(TaobaoDetailScripts.OPEN_PARAMS_TAB)).thenReturn(Boolean.TRUE);

        TaobaoDetail detail = detailOf(page, TaobaoDetailOptions.builder().fetchParams(true).build());

        assertThat(detail.getParams()).containsEntry("操作系统", "HarmonyOS");
        assertThat(extractCalls).hasValue(2);
        verify(page).js(TaobaoDetailScripts.OPEN_PARAMS_TAB);
    }

    @Test
    void fetchParamsShouldSkipSecondExtractWhenTabNotFound() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=4");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.EXTRACT_PARAMS)).thenReturn("[]");
        when(page.js(TaobaoDetailScripts.OPEN_PARAMS_TAB)).thenReturn(Boolean.FALSE);

        TaobaoDetail detail = detailOf(page, TaobaoDetailOptions.builder().fetchParams(true).build());

        assertThat(detail.getParams()).isEmpty();
        // 只抽一次：点不开就不重复抽空表
        verify(page, times(1)).js(TaobaoDetailScripts.EXTRACT_PARAMS);
    }

    /**
     * 评价：条数上限必须被替换进脚本，且概要在内嵌数据缺失时用 DOM 兜底。
     */
    @Test
    void fetchReviewsShouldReplaceLimitAndParseBothHeadAndBody() {
        selectors.setReviewWaitMillis(0);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=5");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.OPEN_REVIEW_TAB)).thenReturn(Boolean.TRUE);
        when(page.js(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD))
                .thenReturn("{\"countText\":\"1.2万+\",\"favorableRate\":\"98%\"}");
        when(page.js(argThat((String script) -> script.contains("const LIMIT = "))))
                .thenReturn("[{\"nick\":\"阿*\u002A\",\"date\":\"2026-11-02\",\"content\":\"做工扎实，续航够用\","
                        + "\"spec\":\"曜石黑 / 12GB+512GB\",\"likes\":\"31\"}]");

        TaobaoDetail detail = detailOf(page,
                TaobaoDetailOptions.builder().fetchReviews(true).reviewLimit(5).build());

        assertThat(detail.getReviewSummary()).isNotNull();
        assertThat(detail.getReviewSummary().getTotalText()).isEqualTo("1.2万+");
        assertThat(detail.getReviewSummary().getTotal()).isEqualTo(12_000L);
        assertThat(detail.getReviewSummary().getFavorableRate()).isEqualTo("98%");
        assertThat(detail.getReviews()).hasSize(1);
        assertThat(detail.reviewCount()).isEqualTo(1);
        assertThat(detail.getReviews().get(0).getContent()).isEqualTo("做工扎实，续航够用");

        // 占位符必须被替换：留着 __LIMIT__ 会让 JS 侧拿到 NaN，滚到无穷
        verify(page, never()).js(argThat((String script) -> script.contains("__LIMIT__")));
        verify(page).js(argThat((String script) -> script.contains("const LIMIT = 5;")));
    }

    /**
     * 评价脚本抛异常（页面改版、节点消失）不能拖垮详情：核心字段已经拿到，
     * 半块数据也比整条失败好，所以异常只记日志。
     */
    @Test
    void fetchReviewsShouldSwallowScriptFailure() {
        selectors.setReviewWaitMillis(0);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=6");
        when(page.title()).thenReturn("还能拿到标题");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(argThat((String script) -> script.contains("const LIMIT = "))))
                .thenThrow(new PlaywrightStarterException("Evaluation failed"));

        TaobaoDetail detail = detailOf(page, TaobaoDetailOptions.builder().fetchReviews(true).build());

        assertThat(detail.getTitle()).isEqualTo("还能拿到标题");
        assertThat(detail.getReviews()).isEmpty();
    }

    /**
     * 图文详情：内嵌数据没有 {@code pcADescUrl} 时不该新开标签页 —— 那是 6 秒硬等的开销，
     * 为一个不存在的地址付这笔钱没有意义。
     */
    @Test
    void fetchDescImagesShouldSkipWhenNoDescUrl() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=7");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.EXTRACT_DATA))
                .thenReturn(sampleJson(null));

        TaobaoDetail detail = detailOf(page,
                TaobaoDetailOptions.builder().fetchDescImages(true).build());

        assertThat(detail.getDescImages()).isEmpty();
        verify(page, never()).context();
    }

    @Test
    void fetchDescImagesShouldOpenSeparateTabAndCloseIt() {
        selectors.setDescRenderMillis(0);
        PlaywrightPage page = mock(PlaywrightPage.class);
        BrowserContext context = mock(BrowserContext.class);
        Page descPage = mock(Page.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=8");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenReturn(null);
        when(page.js(TaobaoDetailScripts.EXTRACT_DATA)).thenReturn(sampleJson("//item.taobao.com/desc.htm"));
        when(page.context()).thenReturn(context);
        when(context.newPage()).thenReturn(descPage);
        when(descPage.evaluate(TaobaoDetailScripts.EXTRACT_DESC_IMAGES))
                .thenReturn("[\"//img.alicdn.com/desc-1.jpg\",\"//img.alicdn.com/desc-2.jpg\"]");

        TaobaoDetail detail = detailOf(page,
                TaobaoDetailOptions.builder().fetchDescImages(true).build());

        assertThat(detail.getDescImages())
                .containsExactly("https://img.alicdn.com/desc-1.jpg", "https://img.alicdn.com/desc-2.jpg");
        assertThat(detail.descImageCount()).isEqualTo(2);
        // 描述页是另开的新标签，用完必须关掉，否则批量采集会把浏览器窗口塞满
        verify(descPage).bringToFront();
        verify(descPage).close();
    }

    /**
     * 三个开关同时打开时顺序不能乱：核心区 → 参数 → 评价 → 图文详情。
     * 图文详情最贵，必须排在最后，前面失败也不该为它付时间。
     */
    @Test
    void threeSwitchesShouldRunInCheapToExpensiveOrder() {
        selectors.setParamTabWaitMillis(0);
        selectors.setReviewWaitMillis(0);
        selectors.setDescRenderMillis(0);
        List<String> calls = new ArrayList<>();
        PlaywrightPage page = mock(PlaywrightPage.class);
        BrowserContext context = mock(BrowserContext.class);
        Page descPage = mock(Page.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=9");
        when(page.extract(anyString())).thenReturn(List.of());
        when(page.js(anyString())).thenAnswer(invocation -> {
            String script = invocation.getArgument(0);
            if (script.equals(TaobaoDetailScripts.EXTRACT_DATA)) {
                calls.add("data");
                return sampleJson("//item.taobao.com/desc.htm");
            }
            if (script.equals(TaobaoDetailScripts.EXTRACT_PARAMS)) {
                calls.add("params");
                return "[ [\"品牌\",\"HUAWEI\"] ]";
            }
            if (script.equals(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD)) {
                calls.add("review-head");
                // 返回真实数据：概要一旦填上，collectReviews 结尾就不会再兜底抽一次
                return "{\"countText\":\"128\",\"favorableRate\":\"99%\"}";
            }
            if (script.contains("const LIMIT = ")) {
                calls.add("reviews");
                return "[]";
            }
            return null;
        });
        when(page.context()).thenReturn(context);
        when(context.newPage()).thenReturn(descPage);
        when(descPage.evaluate(TaobaoDetailScripts.EXTRACT_DESC_IMAGES)).thenAnswer(invocation -> {
            calls.add("desc-images");
            return "[]";
        });

        detailOf(page, TaobaoDetailOptions.all());

        assertThat(calls).containsExactly("data", "params", "review-head", "reviews", "desc-images");
    }

    // ------------------------------------------------------------------
    // 列表 + 逐项详情
    // ------------------------------------------------------------------

    /**
     * 无检测器、无内嵌数据的适配器：详情采集只会走「开页面 → DOM/标题兜底」。
     *
     * <p>{@code attachDetails} 是包内可见（只给本包单测用），测试类与适配器同包，可直接调。</p>
     */
    private TaobaoSiteAdapter detailAdapter(List<ChallengeDetector> detectors) {
        return new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors,
                detectors == null ? List.of() : detectors);
    }

    /**
     * 走一次完整的单条详情：用 Mock 服务把流程函数直接作用到页面。
     */
    private TaobaoDetail detailOf(PlaywrightPage page, TaobaoDetailOptions detailOptions) {
        PlaywrightService service = mock(PlaywrightService.class);
        when(service.execute(any(Function.class))).thenAnswer(invocation -> {
            Function<PlaywrightPage, TaobaoDetail> action = invocation.getArgument(0);
            return action.apply(page);
        });
        return new TaobaoSiteAdapter(service, selectors, List.of())
                .detail("https://item.taobao.com/item.htm?id=x", null, detailOptions);
    }

    /**
     * 最小可用的内嵌数据：定位锚点是同时含 {@code skuBase} 与 {@code skuCore}。
     */
    private static String sampleJson(String descUrl) {
        String item = descUrl == null
                ? "{\"itemId\":\"x\",\"title\":\"内嵌标题\"}"
                : "{\"itemId\":\"x\",\"title\":\"内嵌标题\",\"pcADescUrl\":\"" + descUrl + "\"}";
        return "{\"loaderData\":{\"app\":{\"data\":{\"res\":{"
                + "\"item\":" + item + ","
                + "\"seller\":{\"shopName\":\"内嵌店铺\"},"
                + "\"skuBase\":{\"props\":[],\"skus\":[]},"
                + "\"skuCore\":{\"sku2info\":{}}"
                + "}}}}}";
    }

    private List<TaobaoItem> threeItems() {
        return List.of(
                TaobaoItem.builder().itemId("1").title("商品1")
                        .url("https://item.taobao.com/item.htm?id=1").build(),
                TaobaoItem.builder().itemId("2").title("商品2")
                        .url("https://item.taobao.com/item.htm?id=2").build(),
                TaobaoItem.builder().itemId("3").title("商品3")
                        .url("https://item.taobao.com/item.htm?id=3").build());
    }

    /**
     * 一对一是 {@code searchPagesWithDetail} 的定义：三条列表就该有三条详情。
     * 没有「每页补 N 条」的额度了，这条用例钉住「不许再漏采」。
     */
    @Test
    void shouldAttachDetailToEveryItem() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("详情标题");
        when(page.extract(anyString())).thenReturn(List.of());

        List<TaobaoItemWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults());

        assertThat(rows).hasSize(3);
        assertThat(rows).allMatch(TaobaoItemWithDetail::hasDetail);
        assertThat(rows.get(0).getDetail().getTitle()).isEqualTo("详情标题");
        assertThat(rows).allMatch(row -> row.getDetailCostMillis() != null);
        verify(page, times(3)).open(anyString());
    }

    @Test
    void shouldStopRemainingDetailsWhenChallengeHit() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        Page raw = mock(Page.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.raw()).thenReturn(raw);
        ChallengeDetector detector = mockDetector();
        when(detector.detect(raw)).thenReturn(ChallengeHit.of(ChallengeType.HUMAN_VERIFICATION,
                "human-verification", "selector:#nc_1_wrapper", null));

        List<TaobaoItemWithDetail> rows = detailAdapter(List.of(detector)).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults());

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).needsHuman()).isTrue();
        assertThat(rows.get(0).getDetailError()).startsWith("challenge:");
        // 命中后停掉本页剩余条目：只导航过一次，且后两条既不成功也不算失败
        assertThat(rows.get(1).hasDetail()).isFalse();
        assertThat(rows.get(1).detailFailed()).isFalse();
        verify(page, times(1)).open(anyString());
    }

    /**
     * 详情失败不能打断整页，也不能抛出去 —— 分页骨架会把 collector 异常当整页失败并重试，
     * 那会重复采列表页、把断点回退。
     */
    @Test
    void shouldKeepListRowWhenDetailFailsButNotThrow() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("详情标题");
        when(page.extract(anyString())).thenReturn(List.of());
        // 第一条详情直接抛非人机异常，模拟导航失败/页面改版
        when(page.open(contains("id=1"))).thenThrow(new PlaywrightStarterException("net::ERR_ABORTED"));
        when(page.open(contains("id=2"))).thenReturn(page);

        List<TaobaoItemWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults());

        // 失败不打断整页：第 1 条记原因，第 2、3 条继续采
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).detailFailed()).isTrue();
        assertThat(rows.get(0).getDetailError()).contains("ERR_ABORTED");
        assertThat(rows.get(1).hasDetail()).isTrue();
        assertThat(rows.get(2).hasDetail()).isTrue();
    }

    @Test
    void shouldSkipItemsWithoutUrl() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=9");
        when(page.title()).thenReturn("有地址的那条");
        when(page.extract(anyString())).thenReturn(List.of());

        List<TaobaoItem> items = List.of(
                TaobaoItem.builder().itemId("8").title("没有详情地址").build(),
                TaobaoItem.builder().itemId("9").title("有地址")
                        .url("https://item.taobao.com/item.htm?id=9").build());

        List<TaobaoItemWithDetail> rows = detailAdapter(null).attachDetails(
                page, items, null, TaobaoDetailOptions.defaults());

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).hasDetail()).isFalse();
        assertThat(rows.get(0).detailFailed()).isFalse();
        assertThat(rows.get(1).hasDetail()).isTrue();
        verify(page, times(1)).open(anyString());
    }

    @Test
    void shouldStopOnLoginRequiredByDefault() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        // 详情页被重定向到登录页：每条都会这样，继续跑只是重复白等
        when(page.url()).thenReturn("https://login.taobao.com/member/login.jhtml");

        List<TaobaoItemWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults());

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).needsLogin()).isTrue();
        assertThat(rows.get(0).getDetailError()).startsWith("login-required:");
        assertThat(rows.get(1).getDetailError()).isNull();
        verify(page, times(1)).open(anyString());
    }

    @Test
    void shouldRetryDetailWhenConfigured() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("详情标题");
        when(page.extract(anyString())).thenReturn(List.of());
        // 首次导航失败，重试后成功
        when(page.open(anyString()))
                .thenThrow(new PlaywrightStarterException("net::ERR_ABORTED"))
                .thenReturn(page);

        List<TaobaoItemWithDetail> rows = detailAdapter(null).attachDetails(
                page, List.of(threeItems().get(0)), null,
                TaobaoDetailOptions.builder().detailRetries(1).build());

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).hasDetail()).isTrue();
        verify(page, times(2)).open(anyString());
    }

    /**
     * 走公共入口验证两阶段串联：列表阶段被 Mock 掉，详情阶段真跑，
     * 断言「列表条数不变 + 每条都补到详情」。
     *
     * <p>之所以要分两个 Mock：翻页现在靠点击，分页状态活在列表页内存里，
     * 详情只能在新页面上采 —— 两阶段是实现的硬约束，测试必须按这个形状搭。</p>
     */
    @Test
    void shouldCombineListAndDetailThroughPublicApi() {
        PlaywrightService service = mock(PlaywrightService.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc&page=1");
        when(page.waitForSelector(anyString(), anyDouble())).thenReturn(page);
        when(page.title()).thenReturn("详情标题");
        when(page.extract(selectors.getItemSelector())).thenReturn(List.of(
                ExtractedElement.builder().tag("div")
                        .attributes(Map.of("data-nid", "11", "data-title", "商品11",
                                "href", "//item.taobao.com/item.htm?id=11")).build(),
                ExtractedElement.builder().tag("div")
                        .attributes(Map.of("data-nid", "12", "data-title", "商品12",
                                "href", "//item.taobao.com/item.htm?id=12")).build(),
                ExtractedElement.builder().tag("div")
                        .attributes(Map.of("data-nid", "13", "data-title", "商品13",
                                "href", "//item.taobao.com/item.htm?id=13")).build()));
        when(page.extractNested(anyString(), any())).thenReturn(null);

        // 阶段一：只跑列表 collector，翻页动作本身由 TaobaoPageTurner 负责
        when(service.paginate(any(), any(), any(), any())).thenAnswer(invocation -> {
            PageCollector<TaobaoItem> collector = invocation.getArgument(3);
            List<TaobaoItem> rows = collector.collect(page, 1);
            return PaginationResult.<TaobaoItem>builder()
                    .startPage(1).endPage(1).lastSuccessPage(1).completed(true)
                    .pagesAttempted(1).items(rows).build();
        });
        // 阶段二：新页面补详情。用 doAnswer + 无类型 any()：execute 是泛型方法，
        // any(Class) 在泛型擦除后可能匹配不到具体重载，无类型匹配最稳。
        Answer<Object> runAction = invocation -> {
            Function<PlaywrightPage, ?> action = invocation.getArgument(
                    invocation.getArguments().length - 1);
            return action.apply(page);
        };
        doAnswer(runAction).when(service).execute(any());
        doAnswer(runAction).when(service).execute(nullable(PlaywrightTaskOptions.class), any());

        PaginationResult<TaobaoItemWithDetail> result = new TaobaoSiteAdapter(service, selectors, List.of())
                .searchPagesWithDetail("abc", PlaywrightPageTaskOptions.of(1, 1));

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).hasSize(3);
        assertThat(result.getItems()).extracting(TaobaoItemWithDetail::itemId)
                .containsExactly("11", "12", "13");
        // 默认配置下三条都要有详情，一条不少
        assertThat(result.getItems()).allMatch(TaobaoItemWithDetail::hasDetail);
        verify(page, times(3)).open(anyString());
    }
}
