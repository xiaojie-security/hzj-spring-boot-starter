package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductWithDetail;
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
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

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
 * 淘宝适配器的映射、地址拼装与空页判定测试。
 *
 * <p>不联网：列表项用构造出来的 {@link ExtractedElement}，页面用 Mock 替代，
 * 选择器正确性需要在真实页面上用 {@code snapshot} 校准。</p>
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

        ProductItem item = adapter().mapItem(element);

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

        ProductItem item = adapter().mapItem(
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

    @Test
    void shouldKeepRawPriceInExtraWhenParseFails() {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("data-nid", "1");
        attrs.put("data-price", "面议");

        ProductItem item = adapter().mapItem(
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

        ProductItem item = adapter().mapCard(row);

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

        List<ProductItem> items = adapter().parseCurrentPage(page, 1);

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

        ProductItem item = adapter().mapCard(row);

        assertThat(item).isNotNull();
        assertThat(item.getPrice()).isEqualByComparingTo("129.50");
    }

    @Test
    void shouldBuildSearchUrlWithOffsetAndEncoding() {
        String first = adapter().searchUrl("蓝牙耳机", 1);
        String third = adapter().searchUrl("蓝牙 耳机", 3);

        assertThat(first).isEqualTo("https://s.taobao.com/search?q=%E8%93%9D%E7%89%99%E8%80%B3%E6%9C%BA&s=0");
        assertThat(third).contains("q=%E8%93%9D%E7%89%99%20%E8%80%B3%E6%9C%BA").endsWith("&s=88");
    }

    @Test
    void shouldDetectLoginHosts() {
        TaobaoSiteAdapter adapter = adapter();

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

        List<ProductItem> items = adapter().parseCurrentPage(page, 2);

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

        List<ProductItem> items = adapter.parseCurrentPage(page, 1, options);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getItemId()).isEqualTo("9");
        verify(raw, atLeast(1)).waitForTimeout(anyDouble());
        assertThat(notifications).isNotEmpty();
        assertThat(notifications.get(0).get("stage")).isEqualTo("captcha");
    }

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
            Function<PlaywrightPage, ProductDetail> action = invocation.getArgument(1);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(5000, null);
        ProductDetail item = adapter.detail("https://item.taobao.com/item.htm?id=123", options);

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
        when(service.execute(any())).thenAnswer(invocation -> {
            Function<PlaywrightPage, ProductDetail> action = invocation.getArgument(0);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        ProductDetail item = adapter.detail("https://item.taobao.com/item.htm?id=1080830820725");

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("1080830820725");
        assertThat(item.getTitle()).isEqualTo("HUAWEI Mate 90 Pro 麒麟9035 华为官方旗舰店");
        assertThat(item.getPrice()).isEqualByComparingTo("6999.00");
        assertThat(item.getShopName()).isEqualTo("华为官方旗舰店");
        assertThat(item.mainImage()).isEqualTo("https://img.alicdn.com/imgextra/main.jpg");
    }

    // ------------------------------------------------------------------
    // 列表 + 逐项详情
    // ------------------------------------------------------------------

    /**
     * 无检测器、无详情字段的适配器：详情采集只会走「开页面 → 取标题兜底」。
     *
     * <p>{@code attachDetails} 是包内可见（只给本包单测用），测试类与适配器同包，可直接调。</p>
     */
    private TaobaoSiteAdapter detailAdapter(List<ChallengeDetector> detectors) {
        return new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors,
                detectors == null ? List.of() : detectors);
    }

    private List<ProductItem> threeItems() {
        return List.of(
                ProductItem.builder().itemId("1").title("商品1")
                        .url("https://item.taobao.com/item.htm?id=1").build(),
                ProductItem.builder().itemId("2").title("商品2")
                        .url("https://item.taobao.com/item.htm?id=2").build(),
                ProductItem.builder().itemId("3").title("商品3")
                        .url("https://item.taobao.com/item.htm?id=3").build());
    }

    @Test
    void shouldAttachDetailOnlyWithinPerPageQuota() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("详情标题");
        when(page.extract(anyString())).thenReturn(List.of());

        List<ProductWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.builder().maxPerPage(1).build(), new AtomicInteger());

        // 条数必须与列表一致：没采详情的条目也要保留
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).hasDetail()).isTrue();
        assertThat(rows.get(0).getDetail().getTitle()).isEqualTo("详情标题");
        assertThat(rows.get(1).hasDetail()).isFalse();
        assertThat(rows.get(1).detailFailed()).isFalse();
        assertThat(rows.get(2).hasDetail()).isFalse();
        // 额度用完后不再导航
        verify(page, times(1)).open(anyString());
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

        List<ProductWithDetail> rows = detailAdapter(List.of(detector)).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults(), new AtomicInteger());

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).needsHuman()).isTrue();
        assertThat(rows.get(0).getDetailError()).startsWith("challenge:");
        // 命中后停掉本页剩余条目：只导航过一次，且后两条既不成功也不算失败
        assertThat(rows.get(1).hasDetail()).isFalse();
        assertThat(rows.get(1).detailFailed()).isFalse();
        verify(page, times(1)).open(anyString());
    }

    @Test
    void shouldKeepListRowWhenDetailFailsButNotThrow() {
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://item.taobao.com/item.htm?id=1");
        when(page.title()).thenReturn("详情标题");
        when(page.extract(anyString())).thenReturn(List.of());
        // 第一条详情直接抛非人机异常，模拟导航失败/页面改版
        when(page.open(contains("id=1"))).thenThrow(new PlaywrightStarterException("net::ERR_ABORTED"));
        when(page.open(contains("id=2"))).thenReturn(page);

        List<ProductWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults(), new AtomicInteger());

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

        List<ProductItem> items = List.of(
                ProductItem.builder().itemId("8").title("没有详情地址").build(),
                ProductItem.builder().itemId("9").title("有地址")
                        .url("https://item.taobao.com/item.htm?id=9").build());

        List<ProductWithDetail> rows = detailAdapter(null).attachDetails(
                page, items, null, TaobaoDetailOptions.defaults(), new AtomicInteger());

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

        List<ProductWithDetail> rows = detailAdapter(null).attachDetails(
                page, threeItems(), null, TaobaoDetailOptions.defaults(), new AtomicInteger());

        assertThat(rows).hasSize(3);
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

        List<ProductWithDetail> rows = detailAdapter(null).attachDetails(
                page, List.of(threeItems().get(0)), null,
                TaobaoDetailOptions.builder().detailRetries(1).build(), new AtomicInteger());

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).hasDetail()).isTrue();
        verify(page, times(2)).open(anyString());
    }

    /**
     * 走公共入口验证串联：分页骨架被 Mock 掉，只保留 collector，
     * 断言「列表条数不变 + 详情按额度补采」。
     */
    @Test
    void shouldCombineListAndDetailThroughPublicApi() {
        PlaywrightService service = mock(PlaywrightService.class);
        PlaywrightPage page = mock(PlaywrightPage.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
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
        when(service.paginate(any(), any(), any())).thenAnswer(invocation -> {
            PageCollector<ProductWithDetail> collector = invocation.getArgument(2);
            List<ProductWithDetail> rows = collector.collect(page, 1);
            return PaginationResult.<ProductWithDetail>builder()
                    .startPage(1).endPage(1).lastSuccessPage(1).completed(true)
                    .pagesAttempted(1).items(rows).build();
        });

        PaginationResult<ProductWithDetail> result = new TaobaoSiteAdapter(service, selectors, List.of())
                .searchPagesWithDetail("abc", PlaywrightPageTaskOptions.of(1, 1),
                        TaobaoDetailOptions.builder().maxPerPage(2).build());

        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getItems()).hasSize(3);
        assertThat(result.getItems()).extracting(ProductWithDetail::itemId)
                .containsExactly("11", "12", "13");
        assertThat(result.getItems()).filteredOn(ProductWithDetail::hasDetail).hasSize(2);
    }
}
