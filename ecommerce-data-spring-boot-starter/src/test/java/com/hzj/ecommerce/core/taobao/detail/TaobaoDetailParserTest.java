package com.hzj.ecommerce.core.taobao.detail;

import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 详情内嵌数据解析：只验映射规则，不需要浏览器。
 *
 * <p>夹具结构取自真实天猫详情页（{@code loaderData.home.data.res}），刻意保留
 * 「价格库存与规格组合分两张表」「图片是协议相对地址」这些真实特征——
 * 用一份理想化的假数据结构写测试，等于没测。</p>
 *
 * <p>另外盯住 <b>{@code enrich} 的布尔开关</b>：评价概要与其它字段同在 {@code componentsVO} 里，
 * 但属于「用户评价」区域，{@code includeReviews=false} 时必须保持 null，
 * 否则「这个商品没评价」和「没开评价采集」就分不开了。</p>
 */
class TaobaoDetailParserTest {

    /**
     * 与真实页面同构的夹具：skuBase 只有组合，价格库存在 skuCore.sku2info。
     */
    private static final String REAL_SHAPE = """
            {"appData":null,"loaderData":{"home":{"data":{"res":{
              "item":{
                "itemId":"1077813198009",
                "title":"HUAWEI Pura X View 华为阔直屏手机",
                "images":["//img.alicdn.com/imgextra/i3/1-item_pic.jpg","https://img.alicdn.com/imgextra/i2/2.jpg"],
                "videos":[{"url":"//cloud.video.taobao.com/play/u/1/p/1/e/6/t/1/1.mp4"}],
                "pcADescUrl":"//market.m.taobao.com/app/detail-project/desc/index.html?id=1077813198009"
              },
              "seller":{
                "shopName":"华为官方旗舰店","shopId":"150920153","userId":"2838892713",
                "pcShopUrl":"//shop150920153.taobao.com",
                "evaluates":[
                  {"score":"4.8 ","level":"1","levelText":"高","title":"宝贝描述","type":"desc"},
                  {"score":"4.8 ","level":"1","levelText":"高","title":"卖家服务","type":"serv"},
                  {"score":"4.9 ","level":"1","levelText":"高","title":"物流服务","type":"post"}
                ]
              },
              "skuBase":{
                "props":[
                  {"pid":"1627207","name":"机身颜色","values":[
                    {"vid":"3794264","name":"亚麻灰","image":"//gw.alicdn.com/i1/gray.jpg"},
                    {"vid":"825728667","name":"零度白","image":"//gw.alicdn.com/i1/white.jpg"}
                  ]},
                  {"pid":"12304035","name":"存储容量","values":[
                    {"vid":"5134191799","name":"12GB+512GB"},
                    {"vid":"3826034806","name":"12GB+1TB"}
                  ]}
                ],
                "skus":[
                  {"skuId":"6130907505899","propPath":"1627207:3794264;12304035:5134191799",
                   "skuImages":["//gw.alicdn.com/i1/gray.jpg"]},
                  {"skuId":"6130907505900","propPath":"1627207:3794264;12304035:3826034806",
                   "skuImages":["//gw.alicdn.com/i1/gray.jpg"]},
                  {"skuId":"6130907505908","propPath":"1627207:825728667;12304035:5134191799",
                   "skuImages":["//gw.alicdn.com/i1/white.jpg"]},
                  {"skuId":"6130907505909","propPath":"1627207:825728667;12304035:3826034806",
                   "skuImages":["//gw.alicdn.com/i1/white.jpg"]}
                ]
              },
              "skuCore":{"sku2info":{
                "0":{"quantity":234,"price":{"priceText":"6999","priceDesc":"起","priceMoney":"699900"}},
                "6130907505899":{"quantity":200,"price":{"priceText":"6999"},"quantityText":"有货(限购1件)"},
                "6130907505900":{"quantity":34,"price":{"priceText":"8499"},"quantityText":"有货(限购1件)"},
                "6130907505908":{"quantity":0,"price":{"priceText":"6999"},"quantityText":"无货"},
                "6130907505909":{"quantity":0,"price":{"priceText":"8499"},"quantityText":"售罄"}
              }},
              "componentsVO":{
                "rateVO":{
                  "totalCount":"4000+",
                  "favorableRate":{"rateText":"近3个月好评率高达98.0%"},
                  "keywords":[
                    {"title":"使用体验很棒","count":"883"},
                    {"title":"外形外观好看","count":"620"}
                  ]
                },
                "deliveryVO":{"freight":"顺丰包邮","deliveryFromAddr":"湖北武汉"},
                "titleVO":{"subTitles":[{"title":"可开发票"}]}
              }
            }}}}}
            """;

    @Test
    @DisplayName("规格维度：pid/name/values 映射，色卡图补全协议")
    void shouldMapSpecDimensions() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.Parsed parsed = TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(parsed.found()).isTrue();
        assertThat(detail.getSpecDimensions()).hasSize(2);
        TaobaoDetail.SpecDimension color = detail.getSpecDimensions().get(0);
        assertThat(color.getPid()).isEqualTo("1627207");
        assertThat(color.getName()).isEqualTo("机身颜色");
        assertThat(color.getValues()).hasSize(2);
        assertThat(color.getValues().get(0).getName()).isEqualTo("亚麻灰");
        assertThat(color.getValues().get(0).getImage()).isEqualTo("https://gw.alicdn.com/i1/gray.jpg");
        // 非颜色维度没有色卡图，应留空而不是拼出个坏地址
        assertThat(detail.getSpecDimensions().get(1).getValues().get(0).getImage()).isNull();
    }

    @Test
    @DisplayName("SKU：propPath 翻译成规格名，价格库存来自 sku2info")
    void shouldJoinSkuWithPriceAndStock() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getSkus()).hasSize(4);
        TaobaoDetail.Sku first = detail.getSkus().get(0);
        assertThat(first.getSkuId()).isEqualTo("6130907505899");
        assertThat(first.getSpec()).isEqualTo("亚麻灰 / 12GB+512GB");
        assertThat(first.getPrice()).isEqualByComparingTo(new BigDecimal("6999.00"));
        assertThat(first.getStock()).isEqualTo(200L);
        assertThat(first.getStockText()).isEqualTo("有货(限购1件)");
        assertThat(first.getAvailable()).isTrue();
        assertThat(first.getImage()).isEqualTo("https://gw.alicdn.com/i1/gray.jpg");

        // 聚合价 6999 不应被当成 SKU，只有 skuBase.skus 里的才算
        assertThat(detail.getSkus()).noneMatch(sku -> "0".equals(sku.getSkuId()));
    }

    @Test
    @DisplayName("SKU：无货文案识别为不可售，总库存求和")
    void shouldMarkUnavailableByStockText() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getSkus().get(2).getStock()).isZero();
        assertThat(detail.getSkus().get(2).getAvailable()).isFalse();
        assertThat(detail.getSkus().get(3).getStockText()).isEqualTo("售罄");
        assertThat(detail.getSkus().get(3).getAvailable()).isFalse();
        assertThat(detail.getTotalStock()).isEqualTo(234L);
    }

    @Test
    @DisplayName("价格：只有区间价才写原价，单价商品不编造划线价")
    void shouldFillPriceRangeOnly() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getPrice()).isEqualByComparingTo(new BigDecimal("6999.00"));
        assertThat(detail.getOriginalPrice()).isEqualByComparingTo(new BigDecimal("8499.00"));
    }

    @Test
    @DisplayName("价格：DOM 已取到展示价时不覆盖")
    void shouldNotOverridePriceFromDom() {
        TaobaoDetail detail = new TaobaoDetail();
        detail.setPrice(new BigDecimal("6888.00"));

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getPrice()).isEqualByComparingTo(new BigDecimal("6888.00"));
    }

    @Test
    @DisplayName("评价：开关打开才解析，数量文案还原、好评率与标签")
    void shouldMapReviewWhenSwitchOn() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail, true);

        assertThat(detail.getReviewSummary()).isNotNull();
        assertThat(detail.getReviewSummary().getTotalText()).isEqualTo("4000+");
        assertThat(detail.getReviewSummary().getTotal()).isEqualTo(4000L);
        assertThat(detail.getReviewSummary().getFavorableRate()).isEqualTo("近3个月好评率高达98.0%");
        assertThat(detail.getReviewSummary().getTags()).hasSize(2);
        assertThat(detail.getReviewSummary().getTags().get(0).getName()).isEqualTo("使用体验很棒");
        assertThat(detail.getReviewSummary().getTags().get(0).getCount()).isEqualTo(883L);
    }

    /**
     * 关掉评价采集时必须留 null：空对象会让「没开开关」和「真的零评价」长得一样。
     */
    @Test
    @DisplayName("评价：开关关闭时不写任何评价字段")
    void shouldSkipReviewWhenSwitchOff() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getReviewSummary()).isNull();
        assertThat(detail.getReviews()).isEmpty();
        assertThat(detail.reviewCount()).isZero();
        // 核心字段照常解析
        assertThat(detail.getTitle()).isEqualTo("HUAWEI Pura X View 华为阔直屏手机");
    }

    @Test
    @DisplayName("店铺：名称、评分三项、地址补协议")
    void shouldMapSeller() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getShopName()).isEqualTo("华为官方旗舰店");
        assertThat(detail.getShopId()).isEqualTo("150920153");
        assertThat(detail.getShopUrl()).isEqualTo("https://shop150920153.taobao.com");
        assertThat(detail.getShopScores()).hasSize(3);
        assertThat(detail.getShopScores().get(2).getTitle()).isEqualTo("物流服务");
        assertThat(detail.getShopScores().get(2).getScore()).isEqualTo("4.9");
    }

    @Test
    @DisplayName("履约与副标题：运费、发货地、卖点")
    void shouldMapDeliveryAndSubTitle() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getFreight()).isEqualTo("顺丰包邮");
        assertThat(detail.getLocation()).isEqualTo("湖北武汉");
        assertThat(detail.getSubTitle()).isEqualTo("可开发票");
    }

    @Test
    @DisplayName("图集与视频：协议相对地址补全，视频对象里取 url")
    void shouldMapImagesAndVideos() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.enrich(REAL_SHAPE, detail);

        assertThat(detail.getImages()).hasSize(2);
        assertThat(detail.getImages().get(0)).startsWith("https://img.alicdn.com");
        assertThat(detail.getVideos()).hasSize(1);
        assertThat(detail.getVideos().get(0)).startsWith("https://cloud.video.taobao.com");
    }

    @Test
    @DisplayName("图文详情地址：协议相对补全，交给调用方二次打开")
    void shouldReturnDescUrl() {
        TaobaoDetailParser.Parsed parsed = TaobaoDetailParser.enrich(REAL_SHAPE, new TaobaoDetail());

        assertThat(parsed.descUrl()).startsWith("https://market.m.taobao.com/app/detail-project/desc/");
    }

    @Test
    @DisplayName("结构不符：返回 found=false，不抛异常也不写脏字段")
    void shouldReportMissingWhenDataAbsent() {
        TaobaoDetail detail = new TaobaoDetail();

        assertThat(TaobaoDetailParser.enrich(null, detail).found()).isFalse();
        assertThat(TaobaoDetailParser.enrich("{}", detail).found()).isFalse();
        assertThat(TaobaoDetailParser.enrich("not-json", detail).found()).isFalse();
        assertThat(detail.getSkus()).isEmpty();
        assertThat(detail.getSpecDimensions()).isEmpty();
    }

    @Test
    @DisplayName("参数表：二维数组写入参数，重复名覆盖")
    void shouldFillParams() {
        TaobaoDetail detail = new TaobaoDetail();

        int written = TaobaoDetailParser.fillParams(
                "[[" + "\"操作系统\",\"HarmonyOS\"" + "],[\"电池容量\",\"7000mAh\"]]", detail);

        assertThat(written).isEqualTo(2);
        assertThat(detail.getParams()).containsEntry("操作系统", "HarmonyOS")
                .containsEntry("电池容量", "7000mAh");
    }

    @Test
    @DisplayName("参数表：重复名覆盖时写入条数按新增算，便于判定页签是否真的展开")
    void shouldCountOnlyNewParams() {
        TaobaoDetail detail = new TaobaoDetail();
        TaobaoDetailParser.fillParams("[[\"品牌\",\"HUAWEI\"]]", detail);

        int written = TaobaoDetailParser.fillParams("[[\"品牌\",\"HUAWEI\"],[\"型号\",\"Mate 90\"]]", detail);

        // 「点开页签后再抽一次」的逻辑依赖这个返回值：覆盖已有键不算新增
        assertThat(written).isEqualTo(1);
        assertThat(detail.paramCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("评价兜底：内嵌数据缺失时从 DOM 文案补数量")
    void shouldFillReviewHeadFromDom() {
        TaobaoDetail detail = new TaobaoDetail();

        TaobaoDetailParser.fillReviewHead(
                "{\"countText\":\"3万+\",\"favorableRate\":\"98.0%\"}", detail);

        assertThat(detail.getReviewSummary()).isNotNull();
        assertThat(detail.getReviewSummary().getTotalText()).isEqualTo("3万+");
        assertThat(detail.getReviewSummary().getTotal()).isEqualTo(30000L);
        assertThat(detail.getReviewSummary().getFavorableRate()).isEqualTo("98.0%");
    }

    /**
     * 兜底只补 null：内嵌数据已经给了数量，DOM 文案就不能覆盖它
     * （DOM 文案带「近3个月」这类限定语，口径更窄）。
     */
    @Test
    @DisplayName("评价兜底：已有数量时不覆盖内嵌数据")
    void shouldNotOverrideReviewHeadFromDom() {
        TaobaoDetail detail = new TaobaoDetail();
        TaobaoDetailParser.enrich(REAL_SHAPE, detail, true);

        TaobaoDetailParser.fillReviewHead(
                "{\"countText\":\"1万+\",\"favorableRate\":\"95.0%\"}", detail);

        assertThat(detail.getReviewSummary().getTotalText()).isEqualTo("4000+");
        assertThat(detail.getReviewSummary().getFavorableRate()).isEqualTo("近3个月好评率高达98.0%");
    }

    @Test
    @DisplayName("评价正文：逐条映射，缺正文的条目丢弃")
    void shouldParseReviews() {
        String json = "[{\"nick\":\"a\",\"date\":\"2026-11-02\",\"content\":\"好用\","
                + "\"spec\":\"亚麻灰 / 12GB+512GB\",\"likes\":\"31\"},{\"nick\":\"b\"}]";

        assertThat(TaobaoDetailParser.parseReviews(json))
                .singleElement()
                .satisfies(review -> {
                    assertThat(review.getNick()).isEqualTo("a");
                    assertThat(review.getContent()).isEqualTo("好用");
                    assertThat(review.getSpec()).isEqualTo("亚麻灰 / 12GB+512GB");
                    assertThat(review.getLikes()).isEqualTo("31");
                });
        assertThat(TaobaoDetailParser.parseReviews("null")).isEmpty();
        assertThat(TaobaoDetailParser.parseReviews("oops")).isEmpty();
        assertThat(TaobaoDetailParser.parseReviews(null)).isEmpty();
    }

    @Test
    @DisplayName("评价载荷：新脚本带 opened/total，老脚本只有数组，两种都要能读")
    void shouldParseReviewPayloadInBothShapes() {
        String payload = "{\"opened\":\"show-button\",\"total\":81,\"reviews\":["
                + "{\"nick\":\"宝**橙\",\"date\":\"2026年11月22日\",\"content\":\"续航耐用\","
                + "\"spec\":\"白沙银 / 12GB+512GB\"}]}";

        TaobaoDetailParser.ReviewPayload parsed = TaobaoDetailParser.parseReviewPayload(payload);
        assertThat(parsed.opened()).isEqualTo("show-button");
        // total 是截断前的命中数，用来判断「是没展开还是只有这么多」
        assertThat(parsed.total()).isEqualTo(81);
        assertThat(parsed.reviews()).singleElement()
                .satisfies(review -> {
                    assertThat(review.getNick()).isEqualTo("宝**橙");
                    assertThat(review.getDate()).isEqualTo("2026年11月22日");
                    assertThat(review.getSpec()).isEqualTo("白沙银 / 12GB+512GB");
                });

        // 老格式（纯数组）仍要兼容，否则回滚脚本就得同步改 Java
        TaobaoDetailParser.ReviewPayload legacy =
                TaobaoDetailParser.parseReviewPayload("[{\"content\":\"好用\"}]");
        assertThat(legacy.opened()).isNull();
        assertThat(legacy.total()).isEqualTo(1);
        assertThat(legacy.reviews()).hasSize(1);

        TaobaoDetailParser.ReviewPayload empty = TaobaoDetailParser.parseReviewPayload("null");
        assertThat(empty.total()).isZero();
        assertThat(empty.reviews()).isEmpty();
    }

    @Test
    @DisplayName("评价载荷：reviews 为空时不把 total 当成条数")
    void payloadShouldNotReportPhantomReviews() {
        TaobaoDetailParser.ReviewPayload parsed =
                TaobaoDetailParser.parseReviewPayload("{\"opened\":\"no-button\",\"total\":0,\"reviews\":[]}");

        assertThat(parsed.opened()).isEqualTo("no-button");
        assertThat(parsed.total()).isZero();
        assertThat(parsed.reviews()).isEmpty();
    }

    @Test
    @DisplayName("数量文案：万/w/亿 按量级还原，非法输入返回 null")
    void shouldParseCountUnits() {
        assertThat(TaobaoDetailParser.count("4000+")).isEqualTo(4000L);
        assertThat(TaobaoDetailParser.count("1.2万")).isEqualTo(12000L);
        assertThat(TaobaoDetailParser.count("3w+")).isEqualTo(30000L);
        assertThat(TaobaoDetailParser.count("无")).isNull();
        assertThat(TaobaoDetailParser.count(null)).isNull();
    }

    @Test
    @DisplayName("字符串数组解析：非法输入返回空列表，便于详情降级")
    void shouldParseStringList() {
        assertThat(TaobaoDetailParser.parseStringList("[\"a\",\"//b/c.jpg\"]"))
                .containsExactly("a", "https://b/c.jpg");
        assertThat(TaobaoDetailParser.parseStringList("null")).isEmpty();
        assertThat(TaobaoDetailParser.parseStringList("oops")).isEmpty();
    }
}
