package com.hzj.ecommerce.adapter.entity;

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
 * 跨平台统一商品模型：淘宝 / 京东 / 拼多多等站点的适配器都产出这一种结构，
 * 业务代码只依赖本类，不感知平台差异。
 *
 * <h2>字段分三层，这是抽象能长期活下来的关键</h2>
 * <ol>
 *     <li><b>通用语义层</b>：各平台都存在且含义一致的字段，例如 {@code title}、{@code url}、
 *         {@code price}、{@code shopName}。这类字段必须强类型，业务可以直接用。</li>
 *     <li><b>平台明细层</b>：同一语义在不同平台有多个取值（淘宝一口价 / 券后价，京东京东价 / plus 价，
 *         拼多多拼单价 / 单买价）。统一收敛为 {@code price}（到手价）+ {@code originalPrice}（划线价）
 *         + {@code prices}（平台明细 Map），既不丢信息，也不为某个平台加字段。</li>
 *     <li><b>原始兜底层</b>：只有某平台独有、且结构不稳定的字段（各种评分、DSR、库存文案、活动标签）
 *         一律进 {@code extra}，key 直接用平台原始字段名。宁可放 Map，也不要污染统一模型。</li>
 * </ol>
 *
 * <h2>几条约定</h2>
 * <ul>
 *     <li>金额一律 {@link BigDecimal}，不用 double，避免比价时出现 0.1 + 0.2 的精度问题；
 *         建议适配器统一 {@code setScale(2, RoundingMode.HALF_UP)}。</li>
 *     <li>{@code siteId} 用字符串而不是枚举：平台是开放集合，新增京东 / 拼多多不应该改公共模型并发版。
 *         约定用小写短码：{@code taobao}、{@code jd}、{@code pdd}。</li>
 *     <li>商品身份是 {@code siteId + itemId}，跨页去重用 {@link #dedupeKey()}，不要按列表下标。</li>
 *     <li>{@code salesCount} 是「平台口径销量」：淘宝是月销、京东是评价数、拼多多是已拼件数，
 *         <b>不可直接横向比较</b>，需要严格口径时看 {@code salesCountText} 或 {@code extra}。</li>
 *     <li>本类只承载数据，不放采集逻辑；页面结构、选择器、字段映射全部留在适配器。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductItem {

    // ------------------------------------------------------------------
    // 来源标识
    // ------------------------------------------------------------------

    /**
     * 站点标识，如 {@code taobao} / {@code jd} / {@code pdd}，由适配器写入。
     */
    private String siteId;

    /**
     * 站点名称，仅用于展示与日志，不参与业务判断。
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
     * 商品详情页地址，建议去掉跟踪参数（spm / utm 等）。
     */
    private String url;

    /**
     * 主图地址。
     */
    private String imageUrl;

    // ------------------------------------------------------------------
    // 价格
    // ------------------------------------------------------------------

    /**
     * 到手价 / 当前最低可成交价。比价统一用这个字段。
     */
    private BigDecimal price;

    /**
     * 划线价 / 原价，用于展示折扣，不代表真实成交价。
     */
    private BigDecimal originalPrice;

    /**
     * 币种，默认 CNY。
     */
    @Builder.Default
    private String currency = "CNY";

    /**
     * 平台价格明细，key 由适配器约定，建议使用稳定语义名而不是页面文案：
     * {@code reservePrice}、{@code promotionPrice}、{@code couponPrice}、
     * {@code plusPrice}、{@code groupPrice} 等。
     */
    @Builder.Default
    private Map<String, BigDecimal> prices = new LinkedHashMap<>();

    // ------------------------------------------------------------------
    // 销量与店铺
    // ------------------------------------------------------------------

    /**
     * 平台口径销量，可能为空（部分平台不公开）。横向比较前先确认口径。
     */
    private Long salesCount;

    /**
     * 销量原始文案，如「月销 2万+」「已拼 10万+ 件」，解析失败时仍可追溯。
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
    // 商品属性
    // ------------------------------------------------------------------

    /**
     * 品牌，未识别时为空。
     */
    private String brand;

    /**
     * 类目，建议填平台面包屑的末级或叶子类目。
     */
    private String category;

    /**
     * 发货地 / 所在地。
     */
    private String location;

    /**
     * 标签：包邮、自营、百亿补贴、预售等，保留页面原始文案。
     */
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    // ------------------------------------------------------------------
    // 采集上下文
    // ------------------------------------------------------------------

    /**
     * 该条数据来自第几页，从 1 开始；详情页采集时为空。
     */
    private Integer pageNo;

    /**
     * 采集时间（epoch 毫秒），用于排查数据新鲜度。
     */
    private Long crawledAt;

    /**
     * 平台独有字段兜底，key 用平台原始字段名。
     */
    @Builder.Default
    private Map<String, String> extra = new LinkedHashMap<>();

    // ------------------------------------------------------------------
    // 便捷方法
    // ------------------------------------------------------------------

    /**
     * 跨页去重键：优先「站点 + 商品 ID」，其次「站点 + URL」，最后「站点 + 标题 + 价格」。
     *
     * <p>分页采集时用它做去重，避免置顶推荐位、跨页广告造成的重复数据。</p>
     *
     * @return 去重键，永不为 null
     */
    public String dedupeKey() {
        String site = siteId == null ? "" : siteId;
        if (notBlank(itemId)) {
            return site + "|" + itemId;
        }
        if (notBlank(url)) {
            return site + "|url|" + url;
        }
        return site + "|title|" + (title == null ? "" : title) + "|"
                + (price == null ? "" : price.toPlainString());
    }

    /**
     * 是否是一条有效数据：标题、地址、商品 ID 至少有一个。
     *
     * @return true 表示可以入库
     */
    public boolean isValid() {
        return notBlank(title) || notBlank(url) || notBlank(itemId);
    }

    /**
     * 写入一条平台价格明细。
     *
     * @param type  语义名，如 {@code couponPrice}
     * @param value 金额，为空时忽略
     * @return 当前对象，便于链式调用
     */
    public ProductItem putPrice(String type, BigDecimal value) {
        if (notBlank(type) && value != null) {
            if (prices == null) {
                prices = new LinkedHashMap<>();
            }
            prices.put(type, value);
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
    public ProductItem putExtra(String key, String value) {
        if (notBlank(key) && notBlank(value)) {
            if (extra == null) {
                extra = new LinkedHashMap<>();
            }
            extra.put(key, value);
        }
        return this;
    }

    /**
     * 读取平台价格明细。
     *
     * @param type 语义名
     * @return 金额，不存在时返回 null
     */
    public BigDecimal priceOf(String type) {
        return prices == null || type == null ? null : prices.get(type);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
