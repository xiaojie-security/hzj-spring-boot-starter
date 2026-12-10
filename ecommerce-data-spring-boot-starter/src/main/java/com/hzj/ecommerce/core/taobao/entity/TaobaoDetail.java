package com.hzj.ecommerce.core.taobao.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 淘宝商品详情。
 *
 * <p>字段按详情页的<b>区域</b>分组，而不是按"通用/扩展"分组 —— 因为采集策略就是按区域开关的：
 * 默认只采核心区（图中红框：标题、价格、店铺、规格、SKU、图集），下面三块扩展信息各有独立开关，
 * 打开才采。这样「对象里为什么这个字段是空的」永远能对应到某个开关，不用翻采集代码。</p>
 *
 * <table border="1">
 *     <caption>区域与开关</caption>
 *     <tr><th>区域</th><th>字段</th><th>开关</th></tr>
 *     <tr><td>核心区（总是采）</td><td>标题、副标题、价格、店铺、图集、规格、SKU、库存、视频</td>
 *         <td>—</td></tr>
 *     <tr><td>用户评价页签</td><td>{@link #reviewSummary}、{@link #reviews}</td>
 *         <td>{@code fetchReviews}</td></tr>
 *     <tr><td>参数信息页签</td><td>{@link #params}</td><td>{@code fetchParams}</td></tr>
 *     <tr><td>图文详情页签</td><td>{@link #descImages}</td><td>{@code fetchDescImages}</td></tr>
 * </table>
 *
 * <p><b>为什么核心区不设开关</b>：这些字段全部来自首屏内嵌 JSON（{@code loaderData}），
 * 采与不采的成本一样，多一个开关只会让调用方多一次判断。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaobaoDetail {

    // ------------------------------------------------------------------
    // 核心区：默认采集，来自首屏内嵌 JSON + DOM 兜底
    // ------------------------------------------------------------------

    /**
     * 站点短码，固定 {@code taobao}。
     */
    private String siteId;

    /**
     * 站点名称，固定 {@code 淘宝}。
     */
    private String siteName;

    /**
     * 商品 ID（{@code id=} 参数）。
     */
    private String itemId;

    /**
     * 标题。
     */
    private String title;

    /**
     * 副标题 / 卖点（{@code titleVO.subTitles}）。
     */
    private String subTitle;

    /**
     * 详情页地址。
     */
    private String url;

    /**
     * 到手价。区间价时取最低价，完整区间看 {@link #skus} 与 {@link #originalPrice}。
     */
    private BigDecimal price;

    /**
     * 划线价。只有 SKU 价格成区间时才有意义，单一时留空而不复制 {@link #price}。
     */
    private BigDecimal originalPrice;

    /**
     * 币种，固定 CNY。
     */
    @Builder.Default
    private String currency = "CNY";

    /**
     * 价格明细，key 用页面口径（如 {@code couponPrice}）。
     */
    @Builder.Default
    private Map<String, BigDecimal> prices = new LinkedHashMap<>();

    /**
     * 付款人数 / 销量数值。
     *
     * <p>注意口径：淘宝详情页这里是「400+人付款」，与列表卡的 {@code realSales} 不是同一个统计窗口。</p>
     */
    private Long salesCount;

    /**
     * 销量原文，如「400+人付款」。
     */
    private String salesCountText;

    /**
     * 店铺 ID。
     */
    private String shopId;

    /**
     * 店铺名。
     */
    private String shopName;

    /**
     * 店铺地址。
     */
    private String shopUrl;

    /**
     * 店铺评分（描述 / 服务 / 物流），来自 {@code seller.evaluates}。
     */
    @Builder.Default
    private List<ShopScore> shopScores = new ArrayList<>();

    /**
     * 图集（主图轮播），按页面顺序，第一张即主图。
     */
    @Builder.Default
    private List<String> images = new ArrayList<>();

    /**
     * 主图视频地址。
     */
    @Builder.Default
    private List<String> videos = new ArrayList<>();

    /**
     * 规格维度（颜色、容量等），来自 {@code skuBase.props}。
     */
    @Builder.Default
    private List<SpecDimension> specDimensions = new ArrayList<>();

    /**
     * SKU 组合，价格与库存来自 {@code skuCore.sku2info}，按 {@code skuId} 关联。
     */
    @Builder.Default
    private List<Sku> skus = new ArrayList<>();

    /**
     * 总库存，各 SKU 求和；页面没给库存时为 null（与「库存 0」不是一回事）。
     */
    private Long totalStock;

    /**
     * 品牌。
     */
    private String brand;

    /**
     * 类目。
     */
    private String category;

    /**
     * 发货地（{@code deliveryVO.deliveryFromAddr}）。
     */
    private String location;

    /**
     * 运费文案（{@code deliveryVO.freight}）。
     */
    private String freight;

    /**
     * 标签（包邮 / 天猫 / 旗舰店等），按页面文案识别。
     */
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    /**
     * 采集时间（epoch 毫秒）。
     */
    private Long crawledAt;

    /**
     * 原始字段兜底，key 用淘宝原始字段名。
     */
    @Builder.Default
    private Map<String, String> extra = new LinkedHashMap<>();

    // ------------------------------------------------------------------
    // 扩展一：用户评价页签（fetchReviews）
    // ------------------------------------------------------------------

    /**
     * 评价概要：总数、好评率、评价标签。
     *
     * <p>三者同属「用户评价」区域，因此同一个开关控制。内嵌 JSON 的 {@code rateVO} 拿不到时，
     * 会用 DOM 兜底读头部文案。</p>
     */
    private ReviewSummary reviewSummary;

    /**
     * 评价正文列表，条数受 {@code reviewLimit} 限制。
     */
    @Builder.Default
    private List<Review> reviews = new ArrayList<>();

    // ------------------------------------------------------------------
    // 扩展二：参数信息页签（fetchParams）
    // ------------------------------------------------------------------

    /**
     * 参数信息，key 是参数名（品牌、型号、操作系统…），保持页面顺序。
     *
     * <p>这块数据<b>不在</b>内嵌 JSON 里，只能读「参数信息」页签的 DOM；
     * 页签未展开时还需要先点开一次。</p>
     */
    @Builder.Default
    private Map<String, String> params = new LinkedHashMap<>();

    // ------------------------------------------------------------------
    // 扩展三：图文详情页签（fetchDescImages）
    // ------------------------------------------------------------------

    /**
     * 图文详情长图地址。
     *
     * <p>需要另开标签页加载 {@code item.pcADescUrl}（一个独立应用），单条多花 6 秒以上，
     * 所以单独一个开关。</p>
     */
    @Builder.Default
    private List<String> descImages = new ArrayList<>();

    // ------------------------------------------------------------------
    // 便捷方法
    // ------------------------------------------------------------------

    /**
     * 写入一条参数信息。
     *
     * @param name  参数名
     * @param value 参数值，空值忽略
     * @return 当前对象，便于链式调用
     */
    public TaobaoDetail putParam(String name, String value) {
        if (notBlank(name) && notBlank(value)) {
            if (params == null) {
                params = new LinkedHashMap<>();
            }
            params.put(name, value);
        }
        return this;
    }

    /**
     * 写入一条原始字段。
     *
     * @param key   淘宝原始字段名
     * @param value 字段值，空值忽略
     * @return 当前对象，便于链式调用
     */
    public TaobaoDetail putExtra(String key, String value) {
        if (notBlank(key) && notBlank(value)) {
            if (extra == null) {
                extra = new LinkedHashMap<>();
            }
            extra.put(key, value);
        }
        return this;
    }

    /**
     * 参数条数。
     *
     * @return 条数，未采集时为 0
     */
    public int paramCount() {
        return params == null ? 0 : params.size();
    }

    /**
     * 评价正文条数。
     *
     * @return 条数，未采集时为 0
     */
    public int reviewCount() {
        return reviews == null ? 0 : reviews.size();
    }

    /**
     * 图文详情图数。
     *
     * @return 张数，未采集时为 0
     */
    public int descImageCount() {
        return descImages == null ? 0 : descImages.size();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    // ------------------------------------------------------------------
    // 内嵌结构
    // ------------------------------------------------------------------

    /**
     * SKU 组合：一个规格组合对应一条。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Sku {

        /**
         * SKU ID。
         */
        private String skuId;

        /**
         * 规格描述，如「亚麻灰 / 512GB」，由 {@code propPath} 翻译得到。
         */
        private String spec;

        /**
         * 原始属性串（{@code pid:vid;pid:vid}）。
         */
        private String propPath;

        /**
         * 价格。
         */
        private BigDecimal price;

        /**
         * 库存数，页面没给时为 null。
         */
        private Long stock;

        /**
         * 库存文案，如「有货」「无货」「限购 2 件」。
         */
        private String stockText;

        /**
         * 是否可售：优先看库存，其次看文案里有没有「无货 / 售罄」。
         */
        private Boolean available;

        /**
         * SKU 主图（色卡图）。
         */
        private String image;
    }

    /**
     * 规格维度，如「机身颜色 → [亚麻灰, 零度白]」。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SpecDimension {

        /**
         * 维度 ID（{@code pid}）。
         */
        private String pid;

        /**
         * 维度名，如「机身颜色」。
         */
        private String name;

        /**
         * 可选值。
         */
        @Builder.Default
        private List<SpecValue> values = new ArrayList<>();
    }

    /**
     * 规格取值。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SpecValue {

        /**
         * 取值 ID（{@code vid}）。
         */
        private String vid;

        /**
         * 取值名，如「亚麻灰」。
         */
        private String name;

        /**
         * 取值配图（色卡）。
         */
        private String image;
    }

    /**
     * 店铺评分项。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShopScore {

        /**
         * 评分项名称，如「宝贝描述」「物流服务」。
         */
        private String title;

        /**
         * 分数，保留页面精度（淘宝给的是 4.8 这种一位小数）。
         */
        private String score;

        /**
         * 等级文案，如「高」「高于同行」。
         */
        private String level;
    }

    /**
     * 评价概要。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewSummary {

        /**
         * 评价总数文案，如「400+」。
         */
        private String totalText;

        /**
         * 评价总数，由 {@link #totalText} 解析（「1.2万」→ 12000）。
         */
        private Long total;

        /**
         * 好评率文案，如「近3个月好评率高达99.0%」。
         */
        private String favorableRate;

        /**
         * 评价标签（"大家都提到"），如「除油力强 883」。
         */
        @Builder.Default
        private List<ReviewTag> tags = new ArrayList<>();
    }

    /**
     * 评价标签及提及数量。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewTag {

        /**
         * 标签名。
         */
        private String name;

        /**
         * 提及数量，页面没给时为 null。
         */
        private Long count;
    }

    /**
     * 单条评价。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Review {

        /**
         * 评价人昵称。
         */
        private String nick;

        /**
         * 评价时间文案，如「2026-10-01」。
         */
        private String date;

        /**
         * 评价正文。
         */
        private String content;

        /**
         * 购买的规格，如「1件 百洁布…」。
         */
        private String spec;

        /**
         * 点赞 / 有用数文案。
         */
        private String likes;
    }
}
