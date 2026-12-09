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
         * 规格描述，例如「黑色 / 128G」。
         */
        private String spec;

        /**
         * 该规格的价格。
         */
        private BigDecimal price;

        /**
         * 库存数量，页面不公开时为空。
         */
        private Long stock;

        /**
         * 是否可售，页面未标注时为空。
         */
        private Boolean available;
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
