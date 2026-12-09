package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
            Function<PlaywrightPage, ProductItem> action = invocation.getArgument(1);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(5000, null);
        ProductItem item = adapter.detail("https://item.taobao.com/item.htm?id=123", options);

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
            Function<PlaywrightPage, ProductItem> action = invocation.getArgument(0);
            return action.apply(page);
        });

        TaobaoSiteAdapter adapter = new TaobaoSiteAdapter(service, selectors, List.of(detector));
        ProductItem item = adapter.detail("https://item.taobao.com/item.htm?id=1080830820725");

        assertThat(item).isNotNull();
        assertThat(item.getItemId()).isEqualTo("1080830820725");
        assertThat(item.getTitle()).isEqualTo("HUAWEI Mate 90 Pro 麒麟9035 华为官方旗舰店");
        assertThat(item.getPrice()).isEqualByComparingTo("6999.00");
        assertThat(item.getShopName()).isEqualTo("华为官方旗舰店");
        assertThat(item.getImageUrl()).isEqualTo("https://img.alicdn.com/imgextra/main.jpg");
    }
}
