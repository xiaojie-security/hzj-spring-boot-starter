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
 * 淘宝搜索结果卡片（列表项）。
 *
 * <p><b>为什么不复用公共商品模型</b>：淘宝列表卡片有自己的口径——{@code realSales} 是「300+人付款」、
 * {@code procity} 是「广东 广州」、{@code nick} 是店铺昵称，硬塞进跨平台模型要么丢字段，
 * 要么为别的平台加一堆用不上的空列。这里只按淘宝的口径定义，字段名能对上页面文案。</p>
 *
 * <h2>字段来源</h2>
 * <p>新版卡片（{@code doubleCardWrapperAdapt--}）没有 {@code data-*} 商品字段，字段在子节点里：
 * {@code title--} / {@code priceInt--+priceFloat--} / {@code realSales--} / {@code procity--} /
 * {@code shopName--} / {@code mainPic--}。老版页面的 {@code data-nid / data-price} 仍然兜底。</p>
 *
 * <p>金额一律 {@link BigDecimal}，不用 double：比价时 0.1 + 0.2 的精度问题会直接体现在导出的报表里。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaobaoItem {

    /**
     * 站点短码，固定 {@code taobao}，由适配器写入。
     */
    private String siteId;

    /**
     * 站点名称，固定 {@code 淘宝}，由适配器写入。
     */
    private String siteName;

    /**
     * 商品 ID（淘宝的 {@code nid}），从卡片链接的 {@code id=} 或 {@code item_id_xxx} 属性里取。
     */
    private String itemId;

    /**
     * 标题。
     */
    private String title;

    /**
     * 详情页地址，已补全为 https 绝对地址。
     */
    private String url;

    /**
     * 主图地址（{@code mainPic--}），已补全为 https 绝对地址。
     */
    private String imageUrl;

    /**
     * 展示价 / 到手价。卡片上可能有「券后」字样，取的是页面显示的第一个价格。
     */
    private BigDecimal price;

    /**
     * 划线价（原价）。卡片上通常不展示，留字段是为了详情补齐后能与列表对齐。
     */
    private BigDecimal originalPrice;

    /**
     * 币种，固定 CNY，保留字段是为了导出时列齐全。
     */
    @Builder.Default
    private String currency = "CNY";

    /**
     * 价格明细（如 {@code couponPrice}），卡片解析不出时为空。
     */
    @Builder.Default
    private Map<String, BigDecimal> prices = new LinkedHashMap<>();

    /**
     * 付款人数 / 销量数值，由 {@code realSales} 文案解析（「300+人付款」→ 300）。
     */
    private Long salesCount;

    /**
     * 销量原文，如「300+人付款」「月销 1.2万+」。
     *
     * <p>淘宝在不同入口给的文案口径不同，数值不可横向比较，原文必须保留。</p>
     */
    private String salesCountText;

    /**
     * 店铺昵称（{@code nick} / {@code shopName--}）。
     */
    private String shopName;

    /**
     * 发货地（{@code procity}），如「广东 广州」。
     */
    private String location;

    /**
     * 品牌，卡片上一般没有，详情补齐后可能有。
     */
    private String brand;

    /**
     * 类目，仅老版页面能取到。
     */
    private String category;

    /**
     * 标签（包邮 / 天猫 / 旗舰店），由卡片文案关键字识别。
     */
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    /**
     * 来源页码，从 1 开始；详情采集的条目也保留它，便于回溯。
     */
    private Integer pageNo;

    /**
     * 采集时间（epoch 毫秒）。
     */
    private Long crawledAt;

    /**
     * 淘宝原始字段兜底，key 用页面上的属性名。
     *
     * <p>价格解析失败时会把 {@code data-price} 原文放进来 —— 这种情况多半是页面换了文案格式，
     * 留着原文才能判断是「没采到」还是「格式变了」。</p>
     */
    @Builder.Default
    private Map<String, String> extra = new LinkedHashMap<>();

    /**
     * 跨页去重键：优先「站点 + 商品 ID」，其次「站点 + URL」，最后「站点 + 标题 + 价格」。
     *
     * <p>淘宝超出结果集时会重复返回上一页，分页必须靠它去重，不能按下标。</p>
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
     * 写入一条价格明细。
     *
     * @param type  语义名，如 {@code couponPrice}
     * @param value 金额，为空时忽略
     * @return 当前对象，便于链式调用
     */
    public TaobaoItem putPrice(String type, BigDecimal value) {
        if (notBlank(type) && value != null) {
            if (prices == null) {
                prices = new LinkedHashMap<>();
            }
            prices.put(type, value);
        }
        return this;
    }

    /**
     * 写入一条原始字段。
     *
     * @param key   页面属性名
     * @param value 字段值，空值忽略
     * @return 当前对象，便于链式调用
     */
    public TaobaoItem putExtra(String key, String value) {
        if (notBlank(key) && notBlank(value)) {
            if (extra == null) {
                extra = new LinkedHashMap<>();
            }
            extra.put(key, value);
        }
        return this;
    }

    /**
     * 读取价格明细。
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
