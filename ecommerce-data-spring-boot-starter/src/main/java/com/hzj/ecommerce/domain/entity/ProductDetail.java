package com.hzj.ecommerce.domain.entity;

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
 * 商品详情页模型：一个商品在详情页上能看到的全部结构化信息。
 *
 * <p>和 {@link ProductItem} 的区别是<b>粒度</b>，不是字段多少：</p>
 * <ul>
 *     <li>{@link ProductItem} 是搜索结果里的<b>一卡片</b>，为了列表能滚动，只留标题 / 价格 /
 *         销量 / 店铺 / 发货地这类「一眼比价」字段；</li>
 *     <li>{@code ProductDetail} 是点进商品后的<b>一个页面</b>，可以有图集、规格参数、SKU 价格区间、
 *         店铺评分这些列表页根本承载不了的东西。</li>
 * </ul>
 *
 * <p>两者不是继承关系：详情页字段列表页没有，列表页的 {@code pageNo / 跨页排序位} 详情页也没有。
 * 需要把详情「压回」列表模型（例如落库到同一张表）时用 {@link #toItem()}，只搬运共有字段。</p>
 *
 * <h2>字段归属</h2>
 * <ul>
 *     <li><b>通用语义层</b>：{@code title}、{@code price}、{@code shopName} 等，各平台含义一致，强类型；</li>
 *     <li><b>平台明细层</b>：{@code prices} 存一口价 / 券后价 / 活动价，{@code skus} 存规格与各自价格；</li>
 *     <li><b>原始兜底层</b>：{@code extra} 存只有某个平台有、且结构不稳定的字段，key 用页面原始名。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductDetail {

    // ------------------------------------------------------------------
    // 来源标识
    // ------------------------------------------------------------------

    /**
     * 站点标识，如 {@code taobao}，由适配器写入。
     */
    private String siteId;

    /**
     * 站点名称，仅用于展示与日志。
     */
    private String siteName;

    // ------------------------------------------------------------------
    // 商品身份
    // ------------------------------------------------------------------

    /**
     * 平台商品唯一标识：淘宝 num_iid / 京东 skuId / 拼多多 goods_id。
     */
    private String itemId;

    /**
     * 商品标题。
     */
    private String title;

    /**
     * 副标题 / 卖点，例如「限时直降 200」。
     */
    private String subTitle;

    /**
     * 详情页地址，已去掉跟踪参数。
     */
    private String url;

    // ------------------------------------------------------------------
    // 价格
    // ------------------------------------------------------------------

    /**
     * 到手价 / 当前最低可成交价。
     */
    private BigDecimal price;

    /**
     * 划线价 / 原价。
     */
    private BigDecimal originalPrice;

    /**
     * 币种，默认 CNY。
     */
    @Builder.Default
    private String currency = "CNY";

    /**
     * 价格明细：一口价、券后价、活动价、会员价等，key 用稳定语义名。
     */
    @Builder.Default
    private Map<String, BigDecimal> prices = new LinkedHashMap<>();

    // ------------------------------------------------------------------
    // 销量与店铺
    // ------------------------------------------------------------------

    /**
     * 平台口径销量，可能为空。
     */
    private Long salesCount;

    /**
     * 销量原始文案，保留页面口径。
     */
    private String salesCountText;

    /**
     * 店铺 ID。
     */
    private String shopId;

    /**
     * 店铺名称。
     */
    private String shopName;

    /**
     * 店铺地址。
     */
    private String shopUrl;

    // ------------------------------------------------------------------
    // 详情页专有
    // ------------------------------------------------------------------

    /**
     * 图集：主图 + 详情图，按页面顺序，第一张通常可当主图。
     */
    @Builder.Default
    private List<String> images = new ArrayList<>();

    /**
     * 规格参数，来自详情页的「参数 / 规格」表，key 用页面标签原文，
     * 例如 {@code 品牌}、{@code 型号}、{@code 材质}。
     */
    @Builder.Default
    private Map<String, String> attributes = new LinkedHashMap<>();

    /**
     * SKU 列表：颜色 / 尺码等组合及各自价格与库存。
     */
    @Builder.Default
    private List<Sku> skus = new ArrayList<>();

    /**
     * 品牌，未识别时为空。
     */
    private String brand;

    /**
     * 类目，建议填面包屑末级。
     */
    private String category;

    /**
     * 发货地 / 所在地。
     */
    private String location;

    /**
     * 标签：包邮、自营、百亿补贴等，保留页面原始文案。
     */
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    // ------------------------------------------------------------------
    // 规格维度
    // ------------------------------------------------------------------

    /**
     * 规格维度：颜色、容量、版本、尺码等可选项，按页面顺序。
     *
     * <p><b>和 {@link #skus} 是「轴」与「点」的关系，不能互推：</b>这里是每个维度各自
     * 有哪些可选值（含色卡图），{@code skus} 是这些维度的合法组合及各自价格库存。
     * 想渲染规格选择器只用本字段就够；想算真实成交价必须用 {@code skus}——
     * 因为部分组合并不存在（例如「亚麻灰 + 1TB」可能根本没有这个 SKU）。</p>
     */
    @Builder.Default
    private List<SpecDimension> specDimensions = new ArrayList<>();

    /**
     * 总库存：各 SKU 库存之和；页面不公开库存时为 null。
     */
    private Long totalStock;

    // ------------------------------------------------------------------
    // 评价
    // ------------------------------------------------------------------

    /**
     * 评价数量。页面文案「用户评价·4000+」解析为 {@code 4000}，
     * 原始文案保留在 {@link #reviewCountText}。
     */
    private Long reviewCount;

    /**
     * 评价数量原始文案，例如 {@code 4000+}、{@code 3万+}。
     *
     * <p>淘宝大量商品只给区间文案，{@code reviewCount} 是它的下界近似值，
     * 需要精确口径时以本字段为准。</p>
     */
    private String reviewCountText;

    /**
     * 好评率文案，例如「近3个月好评率高达98.0%」。
     */
    private String favorableRate;

    /**
     * 评价标签及提及次数，例如「使用体验很棒」883 次。
     */
    @Builder.Default
    private List<ReviewTag> reviewTags = new ArrayList<>();

    // ------------------------------------------------------------------
    // 店铺评分与履约
    // ------------------------------------------------------------------

    /**
     * 店铺 DSR 评分：宝贝描述 / 卖家服务 / 物流服务三项。
     */
    @Builder.Default
    private List<ShopScore> shopScores = new ArrayList<>();

    /**
     * 运费文案，例如「顺丰包邮」。
     */
    private String freight;

    // ------------------------------------------------------------------
    // 图文详情与视频
    // ------------------------------------------------------------------

    /**
     * 图文详情图：详情页「图文详情」页签里的长图，按页面顺序。
     *
     * <p><b>和 {@link #images} 的区别</b>：{@code images} 是商品头部的图集（几张白底主图），
     * 本字段是详情描述里的长图，一个商品常见几十张。两者来源不同——
     * 图集在内嵌数据里，图文详情要单独打开描述页，因此本字段可能为空
     * （采集时关闭了图文详情，或描述页加载失败）。</p>
     */
    @Builder.Default
    private List<String> descImages = new ArrayList<>();

    /**
     * 主图视频地址。
     */
    @Builder.Default
    private List<String> videos = new ArrayList<>();

    // ------------------------------------------------------------------
    // 采集上下文
    // ------------------------------------------------------------------

    /**
     * 采集时间（epoch 毫秒）。
     */
    private Long crawledAt;

    /**
     * 平台独有字段兜底，key 用平台原始字段名。
     */
    @Builder.Default
    private Map<String, String> extra = new LinkedHashMap<>();

    /**
     * 一个 SKU 组合：规格描述 + 价格 + 库存。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Sku {

        /**
         * 平台 SKU 标识，用于与商家系统对齐或按规格下单。
         */
        private String skuId;

        /**
         * 规格描述，例如「黑色 / 128G」。由各维度值按页面顺序拼接而成。
         */
        private String spec;

        /**
         * 平台规格路径，原样保留 {@code pid:vid;pid:vid} 形式，便于反查维度值。
         */
        private String propPath;

        /**
         * 该规格的价格。
         */
        private BigDecimal price;

        /**
         * 库存数量，页面不公开时为空。
         */
        private Long stock;

        /**
         * 库存原始文案，例如「有货(限购1件)」。
         *
         * <p>淘宝常把限购写在这里而不是库存数里，只看 {@code stock} 会丢掉限购信息。</p>
         */
        private String stockText;

        /**
         * 是否可售，页面未标注时为空。
         */
        private Boolean available;

        /**
         * 该规格对应的图片，通常就是选中这个规格后大图区显示的图。
         */
        private String image;
    }

    /**
     * 一个规格维度（轴），例如「机身颜色」「存储容量」。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SpecDimension {

        /**
         * 平台维度 ID（pid），例如 {@code 1627207}。
         */
        private String pid;

        /**
         * 维度名，页面原文，例如「机身颜色」。
         */
        private String name;

        /**
         * 该维度的可选值，按页面顺序。
         */
        @Builder.Default
        private List<SpecValue> values = new ArrayList<>();
    }

    /**
     * 规格维度上的一个可选值，例如「亚麻灰」。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SpecValue {

        /**
         * 平台值 ID（vid），是 {@link Sku#getPropPath()} 里的后半段。
         */
        private String vid;

        /**
         * 值名称，页面原文，例如「亚麻灰」。
         */
        private String name;

        /**
         * 色卡 / 规格小图，非颜色维度通常为空。
         */
        private String image;
    }

    /**
     * 一条评价标签，例如「使用体验很棒」被提及 883 次。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewTag {

        /**
         * 标签文案，页面原文。
         */
        private String name;

        /**
         * 提及次数，页面未给出时为空。
         */
        private Long count;
    }

    /**
     * 一项店铺 DSR 评分。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShopScore {

        /**
         * 评分项名称，例如「宝贝描述」「物流服务」。
         */
        private String title;

        /**
         * 评分值，保留页面原文（可能是 {@code 4.8}）。
         */
        private String score;

        /**
         * 高于 / 低于同行水平的文案，例如「高」。
         */
        private String level;
    }

    /**
     * 主图：取图集第一张，没有图集时返回 null。
     *
     * @return 主图地址
     */
    public String mainImage() {
        return images == null || images.isEmpty() ? null : images.get(0);
    }

    /**
     * 是否是一条有效详情：标题、地址、商品 ID 至少有一个。
     *
     * @return true 表示可以入库
     */
    public boolean isValid() {
        return notBlank(title) || notBlank(url) || notBlank(itemId);
    }

    /**
     * 压回列表模型，只搬运两边都有的字段。
     *
     * <p>用于「详情也落到商品表」这类场景；属于详情的图集、规格参数、SKU 不会被带过去，
     * 需要它们就存 {@code ProductDetail} 本身。</p>
     *
     * @return 列表项模型
     */
    public ProductItem toItem() {
        return ProductItem.builder()
                .siteId(siteId)
                .siteName(siteName)
                .itemId(itemId)
                .title(title)
                .url(url)
                .imageUrl(mainImage())
                .price(price)
                .originalPrice(originalPrice)
                .currency(currency)
                .prices(prices)
                .salesCount(salesCount)
                .salesCountText(salesCountText)
                .shopId(shopId)
                .shopName(shopName)
                .shopUrl(shopUrl)
                .brand(brand)
                .category(category)
                .location(location)
                .tags(tags)
                .crawledAt(crawledAt)
                .extra(extra)
                .build();
    }

    /**
     * 写入一条价格明细。
     *
     * @param type  语义名，如 {@code couponPrice}
     * @param value 金额，为空时忽略
     * @return 当前对象，便于链式调用
     */
    public ProductDetail putPrice(String type, BigDecimal value) {
        if (notBlank(type) && value != null) {
            if (prices == null) {
                prices = new LinkedHashMap<>();
            }
            prices.put(type, value);
        }
        return this;
    }

    /**
     * 写入一条规格参数。
     *
     * @param name  参数名，页面标签原文
     * @param value 参数值，空值忽略
     * @return 当前对象，便于链式调用
     */
    public ProductDetail putAttribute(String name, String value) {
        if (notBlank(name) && notBlank(value)) {
            if (attributes == null) {
                attributes = new LinkedHashMap<>();
            }
            attributes.put(name.trim(), value.trim());
        }
        return this;
    }

    /**
     * 写入一条平台独有字段。
     *
     * @param key   平台原始字段名
     * @param value 字段值，空值忽略
     * @return 当前对象，便于链式调用
     */
    public ProductDetail putExtra(String key, String value) {
        if (notBlank(key) && notBlank(value)) {
            if (extra == null) {
                extra = new LinkedHashMap<>();
            }
            extra.put(key, value);
        }
        return this;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
