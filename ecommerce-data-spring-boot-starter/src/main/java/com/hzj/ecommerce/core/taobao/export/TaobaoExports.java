package com.hzj.ecommerce.core.taobao.export;

import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.ExportTable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 淘宝模型到 {@link ExportTable} 的映射：<b>淘宝导出列的唯一定义处</b>。
 *
 * <h2>关键点：值是原始类型，不是预先格式化的字符串</h2>
 * <p>金额保持 {@link BigDecimal}、销量保持 {@link Long}、时间戳在这一层就转成
 * {@code yyyy-MM-dd HH:mm:ss} 文本。这样 Excel 里的价格是可求和的数值，
 * CSV / JSON 里也不会出现 {@code 6.999E+3} 这种科学计数法。</p>
 *
 * <h2>单元格里的多值怎么拼</h2>
 * <ul>
 *     <li><b>结构化段用【】包裹</b>（标签、规格维度、规格参数、SKU 明细、店铺评分、评价标签、评价明细）：
 *         {@code 【包邮】【自营】}。这些值内部常含空格、{@code /}、{@code =}、{@code (库存200)}，
 *         靠分隔符划边界时肉眼和脚本都得猜"分隔符有没有出现在值里"；包裹式每段自带起止。</li>
 *     <li><b>URL 列表用 {@code |} 分隔</b>（图集、图文详情图、视频）：单元格里是纯地址时
 *         Excel 才会自动识别成可点击链接，套上【】就点不动了。</li>
 * </ul>
 *
 * <h2>列是固定的，不随采集开关变化</h2>
 * <p>评价 / 参数 / 图文三个开关只影响<b>内容</b>，不影响列。同一个关键词今天开参数、明天不开，
 * 两次导出的表头一致，才能直接追加或做透视；列数随开关抖动会让下游脚本每次都要改。</p>
 *
 * <p>本类是纯静态工厂，不持有状态、不依赖 Spring，方便在任意场合直接调用。</p>
 */
public final class TaobaoExports {

    /**
     * 列表项的列（搜索结果卡片）。
     */
    private static final List<String> ITEM_COLUMNS = List.of(
            "站点", "商品ID", "标题", "到手价", "原价", "币种", "销量", "销量文案",
            "店铺", "发货地", "品牌", "类目", "标签", "链接", "主图", "页码", "采集时间");

    /**
     * 详情的列。集合字段全部压成一行单元格，保证「一个商品一行」——多行会破坏排序、筛选和透视。
     *
     * <p>列分四组：身份与价格 → 规格 → 评价 → 素材。<b>参数条数 / 评价条数 / 评价明细</b>
     * 三列是给三个开关用的：开关关掉时它们为 0 或空，能一眼看出「没采」而不是「采了但没有」。</p>
     */
    private static final List<String> DETAIL_COLUMNS = List.of(
            "站点", "商品ID", "标题", "副标题", "到手价", "原价", "币种", "销量", "销量文案",
            "店铺", "店铺评分", "品牌", "类目", "发货地", "运费", "标签",
            "规格维度", "规格参数", "参数条数", "SKU数", "SKU明细", "最低价", "最高价", "在售SKU", "总库存",
            "评价数量", "评价数量文案", "好评率", "评价标签", "评价条数", "评价明细",
            "图集", "图文详情图", "图文详情图数", "视频", "链接", "采集时间");

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    /**
     * 单元格内多值之间的分隔符，<b>只用于 URL 列表</b>（图集、图文详情图、视频）。
     *
     * <p>这里刻意不用【】：单个 URL 时要保持单元格本身是纯地址，Excel 才会自动识别成
     * 可点击链接，复制出来也不带多余字符。</p>
     */
    private static final String LIST_SEPARATOR = " | ";

    /**
     * 结构化段的左边界。
     */
    private static final String SEGMENT_START = "【";

    /**
     * 结构化段的右边界。
     */
    private static final String SEGMENT_END = "】";

    /**
     * 评价明细里「日期｜昵称｜正文」之间的分隔符。
     *
     * <p>用全角竖线而不是半角：评价正文里出现半角 {@code |} 的概率远高于全角。</p>
     */
    private static final String REVIEW_SEPARATOR = "｜";

    /**
     * 列表字段的前缀，用于在宽表里标明这一列来自搜索结果卡片。
     */
    private static final String LIST_PREFIX = "列表-";

    /**
     * 详情字段的前缀，用于在宽表里标明这一列来自详情页。
     */
    private static final String DETAIL_PREFIX = "详情-";

    /**
     * 详情采集成功。
     */
    public static final String DETAIL_STATUS_OK = "成功";

    /**
     * 本次没采详情（该条没有详情地址），详情列整段为空。
     */
    public static final String DETAIL_STATUS_SKIPPED = "未采集";

    /**
     * 尝试采过但失败，失败原因在「详情-错误」列。
     */
    public static final String DETAIL_STATUS_FAILED = "失败";

    /**
     * 详情采集的元信息列，放在列表段与详情段之间。
     *
     * <p>位置是刻意选的：读到这一列就能判断右边那 30 多列为什么是空的，
     * 不用回头翻日志。命名也带前缀，保证「所有详情相关列都在详情段」这条规则不破例。</p>
     */
    private static final List<String> DETAIL_STATUS_COLUMNS = List.of(
            DETAIL_PREFIX + "状态", DETAIL_PREFIX + "错误", DETAIL_PREFIX + "耗时");

    /**
     * 组合采集的列：{@code 列表-*} + 详情状态三列 + {@code 详情-*}。
     *
     * <p>由 {@link #ITEM_COLUMNS} 与 {@link #DETAIL_COLUMNS} 程序化拼出来，而不是再手写
     * 一份 50 多列的清单 —— 后者一旦漏改，列名与取值就会错位，而错位的表格看起来是"有数据"的，
     * 比缺列更难发现。</p>
     */
    private static final List<String> WITH_DETAIL_COLUMNS = buildWithDetailColumns();

    private TaobaoExports() {
    }

    /**
     * 商品列表导出，表名固定为「商品列表」。
     *
     * @param items 商品列表，可为 null
     * @return 二维表，空列表时只有表头
     */
    public static ExportTable items(Collection<TaobaoItem> items) {
        return items("商品列表", items);
    }

    /**
     * 商品列表导出，自定义表名（也是默认文件名与 sheet 名）。
     *
     * @param name  表名
     * @param items 商品列表，可为 null
     * @return 二维表
     */
    public static ExportTable items(String name, Collection<TaobaoItem> items) {
        List<List<Object>> rows = new ArrayList<>();
        if (items != null) {
            for (TaobaoItem item : items) {
                if (item != null) {
                    rows.add(checkWidth(itemRow(item), ITEM_COLUMNS));
                }
            }
        }
        return ExportTable.of(name, ITEM_COLUMNS, rows);
    }

    /**
     * 单个商品详情导出。
     *
     * @param detail 商品详情，可为 null
     * @return 二维表（0 或 1 行）
     */
    public static ExportTable detail(TaobaoDetail detail) {
        return details("商品详情", detail == null ? List.of() : List.of(detail));
    }

    /**
     * 多个商品详情导出。
     *
     * @param details 详情列表，可为 null
     * @return 二维表
     */
    public static ExportTable details(Collection<TaobaoDetail> details) {
        return details("商品详情", details);
    }

    /**
     * 多个商品详情导出，自定义表名。
     *
     * @param name    表名
     * @param details 详情列表，可为 null
     * @return 二维表
     */
    public static ExportTable details(String name, Collection<TaobaoDetail> details) {
        List<List<Object>> rows = new ArrayList<>();
        if (details != null) {
            for (TaobaoDetail detail : details) {
                if (detail != null) {
                    rows.add(checkWidth(detailRow(detail), DETAIL_COLUMNS));
                }
            }
        }
        return ExportTable.of(name, DETAIL_COLUMNS, rows);
    }

    /**
     * 组合采集结果导出：一行一个商品，列表段与详情段并排。
     *
     * <h2>列名带前缀，不做字段合并</h2>
     * <p>列表与详情有 9 个同义字段（价格、原价、销量、店铺、品牌、类目、发货地、标签、链接）。
     * 这里<b>按前缀分列、不合并</b>：列表的「到手价」是搜索卡片上的活动价，
     * 详情的是点进去后的 SKU 起始价，两者本来就可能不同。合并成一个「到手价」等于
     * 在导出层替调用方选值，事后也无法回溯 —— 保留两列，差异本身就是信息。</p>
     *
     * <h2>行数恒等于采集条数</h2>
     * <p>没有详情地址的行也照常输出，详情段整段为空，「详情-状态」标明属于哪种情况。
     * 这样导出的行数与 {@code TaobaoItemWithDetail} 列表严格对齐，
     * 统计「采了多少条」不会因为筛选而失准。</p>
     *
     * @param rows 组合结果，可为 null
     * @return 二维表，表名固定为「商品列表+详情」
     */
    public static ExportTable withDetails(Collection<TaobaoItemWithDetail> rows) {
        return withDetails("商品列表+详情", rows);
    }

    /**
     * 组合采集结果导出，自定义表名。
     *
     * @param name 表名（也是默认文件名与 sheet 名，Excel 限 31 字符）
     * @param rows 组合结果，可为 null
     * @return 二维表
     */
    public static ExportTable withDetails(String name, Collection<TaobaoItemWithDetail> rows) {
        List<List<Object>> values = new ArrayList<>();
        if (rows != null) {
            for (TaobaoItemWithDetail row : rows) {
                if (row != null) {
                    values.add(checkWidth(withDetailRow(row), WITH_DETAIL_COLUMNS));
                }
            }
        }
        return ExportTable.of(name, WITH_DETAIL_COLUMNS, values);
    }

    /**
     * 组合采集结果导出，表名带上关键词。
     *
     * <p>存在的理由很实际：{@link ExportManager} 同名文件是<b>覆盖</b>的，
     * 连着导两个关键词时，不带关键词的表名会让前一次结果悄悄消失。</p>
     *
     * @param keyword 搜索关键词，可为空
     * @param rows    组合结果，可为 null
     * @return 二维表
     */
    public static ExportTable withDetailsOf(String keyword, Collection<TaobaoItemWithDetail> rows) {
        return withDetails(withDetailName(keyword), rows);
    }

    /**
     * 列表项可用的列名，便于前端做"自定义列"。
     *
     * @return 不可变列名列表
     */
    public static List<String> itemColumns() {
        return ITEM_COLUMNS;
    }

    /**
     * 详情可用的列名。
     *
     * @return 不可变列名列表
     */
    public static List<String> detailColumns() {
        return DETAIL_COLUMNS;
    }

    /**
     * 组合采集可用的列名。
     *
     * @return 不可变列名列表
     */
    public static List<String> withDetailColumns() {
        return WITH_DETAIL_COLUMNS;
    }

    /**
     * 拼出组合采集的列名：{@code 列表-*} → 详情状态三列 → {@code 详情-*}。
     */
    private static List<String> buildWithDetailColumns() {
        List<String> columns = new ArrayList<>(
                ITEM_COLUMNS.size() + DETAIL_STATUS_COLUMNS.size() + DETAIL_COLUMNS.size());
        for (String column : ITEM_COLUMNS) {
            columns.add(LIST_PREFIX + column);
        }
        columns.addAll(DETAIL_STATUS_COLUMNS);
        for (String column : DETAIL_COLUMNS) {
            columns.add(DETAIL_PREFIX + column);
        }
        return List.copyOf(columns);
    }

    /**
     * 组合采集的一行：列表段 + 状态三列 + 详情段。
     *
     * <p>详情缺失时用等量的 null 占位，而不是把行截短 —— 截短会让后面的行整体左移，
     * 导出的表格看起来仍然"有数据"，但每一列都对不上。</p>
     */
    private static List<Object> withDetailRow(TaobaoItemWithDetail row) {
        List<Object> values = new ArrayList<>(WITH_DETAIL_COLUMNS.size());
        TaobaoItem item = row.getItem();
        values.addAll(item == null ? nulls(ITEM_COLUMNS.size()) : itemRow(item));

        TaobaoDetail detail = row.getDetail();
        values.add(detailStatus(row));
        values.add(blankToNull(row.getDetailError()));
        values.add(row.getDetailCostMillis());
        values.addAll(detail == null ? nulls(DETAIL_COLUMNS.size()) : detailRow(detail));
        return values;
    }

    /**
     * 详情状态：成功 / 失败 / 未采集。
     */
    private static String detailStatus(TaobaoItemWithDetail row) {
        if (row.hasDetail()) {
            return DETAIL_STATUS_OK;
        }
        return row.detailFailed() ? DETAIL_STATUS_FAILED : DETAIL_STATUS_SKIPPED;
    }

    /**
     * 指定长度的全 null 列表，用于整段缺失的占位。
     */
    private static List<Object> nulls(int size) {
        return Collections.nCopies(size, null);
    }

    /**
     * 校验取值个数与列数一致，防止有人只改了列定义却忘了改 row 构造。
     *
     * @throws IllegalStateException 列数与取值数不一致
     */
    private static List<Object> checkWidth(List<Object> values, List<String> columns) {
        if (values.size() != columns.size()) {
            throw new IllegalStateException("导出列与取值数量不一致: 列 " + columns.size()
                    + " 个, 取值 " + values.size() + " 个");
        }
        return values;
    }

    private static List<Object> itemRow(TaobaoItem item) {
        // 用 Arrays.asList 而不是 List.of：未采到的字段就是 null，List.of 遇到 null 会直接抛 NPE
        return Arrays.asList(
                blankToNull(item.getSiteId()),
                blankToNull(item.getItemId()),
                blankToNull(item.getTitle()),
                item.getPrice(),
                item.getOriginalPrice(),
                blankToNull(item.getCurrency()),
                item.getSalesCount(),
                blankToNull(item.getSalesCountText()),
                blankToNull(item.getShopName()),
                blankToNull(item.getLocation()),
                blankToNull(item.getBrand()),
                blankToNull(item.getCategory()),
                joinSegments(item.getTags()),
                blankToNull(item.getUrl()),
                blankToNull(item.getImageUrl()),
                item.getPageNo(),
                time(item.getCrawledAt()));
    }

    private static List<Object> detailRow(TaobaoDetail detail) {
        List<TaobaoDetail.Sku> skus = detail.getSkus() == null ? List.of() : detail.getSkus();
        List<String> descImages = detail.getDescImages() == null ? List.of() : detail.getDescImages();
        TaobaoDetail.ReviewSummary review = detail.getReviewSummary();
        return Arrays.asList(
                blankToNull(detail.getSiteId()),
                blankToNull(detail.getItemId()),
                blankToNull(detail.getTitle()),
                blankToNull(detail.getSubTitle()),
                detail.getPrice(),
                detail.getOriginalPrice(),
                blankToNull(detail.getCurrency()),
                detail.getSalesCount(),
                blankToNull(detail.getSalesCountText()),
                blankToNull(detail.getShopName()),
                shopScores(detail.getShopScores()),
                blankToNull(detail.getBrand()),
                blankToNull(detail.getCategory()),
                blankToNull(detail.getLocation()),
                blankToNull(detail.getFreight()),
                joinSegments(detail.getTags()),
                specDimensions(detail.getSpecDimensions()),
                flat(detail.getParams()),
                detail.paramCount(),
                skus.size(),
                skuDetails(skus),
                minSkuPrice(skus),
                maxSkuPrice(skus),
                availableSkuCount(skus),
                detail.getTotalStock(),
                review == null ? null : review.getTotal(),
                review == null ? null : blankToNull(review.getTotalText()),
                review == null ? null : blankToNull(review.getFavorableRate()),
                review == null ? null : reviewTags(review.getTags()),
                detail.reviewCount(),
                reviews(detail.getReviews()),
                joinUrls(detail.getImages()),
                joinUrls(descImages),
                descImages.size(),
                joinUrls(detail.getVideos()),
                blankToNull(detail.getUrl()),
                time(detail.getCrawledAt()));
    }

    /**
     * 规格维度压成 {@code 【机身颜色=亚麻灰/零度白】【存储容量=12GB+512GB/1TB】}。
     *
     * <p>维度内取值用 {@code /} 分隔、每个维度用【】包裹：值本身常含空格
     * （{@code 12GB+512GB}）和 {@code /}，靠分隔符划边界会读不准。</p>
     */
    private static String specDimensions(List<TaobaoDetail.SpecDimension> dimensions) {
        if (dimensions == null || dimensions.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (TaobaoDetail.SpecDimension dimension : dimensions) {
            if (dimension == null || dimension.getName() == null) {
                continue;
            }
            List<String> values = new ArrayList<>();
            if (dimension.getValues() != null) {
                for (TaobaoDetail.SpecValue value : dimension.getValues()) {
                    if (value != null && value.getName() != null) {
                        values.add(value.getName().trim());
                    }
                }
            }
            parts.add(dimension.getName().trim() + "=" + String.join("/", values));
        }
        return segments(parts);
    }

    /**
     * SKU 明细压成 {@code 【亚麻灰/512GB=6999(库存200)】【零度白/512GB=6999(无货)】}。
     *
     * <p>无货的 SKU 在规格后标「无货」而不是省略库存数字——省略之后
     * 与「页面没给库存」无法区分。</p>
     */
    private static String skuDetails(List<TaobaoDetail.Sku> skus) {
        if (skus == null || skus.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(skus.size());
        for (TaobaoDetail.Sku sku : skus) {
            if (sku == null) {
                continue;
            }
            StringBuilder line = new StringBuilder();
            line.append(sku.getSpec() == null || sku.getSpec().isBlank() ? "默认" : sku.getSpec().trim());
            if (sku.getPrice() != null) {
                line.append('=').append(sku.getPrice().toPlainString());
            }
            if (sku.getStock() != null) {
                line.append("(库存").append(sku.getStock()).append(')');
            } else if (Boolean.FALSE.equals(sku.getAvailable())) {
                line.append("(无货)");
            }
            parts.add(line.toString());
        }
        return segments(parts);
    }

    /**
     * 店铺评分压成 {@code 【宝贝描述=4.8】【卖家服务=4.8】【物流服务=4.9】}。
     */
    private static String shopScores(List<TaobaoDetail.ShopScore> scores) {
        if (scores == null || scores.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(scores.size());
        for (TaobaoDetail.ShopScore score : scores) {
            if (score == null || score.getTitle() == null) {
                continue;
            }
            parts.add(score.getTitle().trim() + "=" + (score.getScore() == null ? "" : score.getScore()));
        }
        return segments(parts);
    }

    /**
     * 评价标签压成 {@code 【使用体验很棒883】【外形外观好看620】}。
     */
    private static String reviewTags(List<TaobaoDetail.ReviewTag> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(tags.size());
        for (TaobaoDetail.ReviewTag tag : tags) {
            if (tag == null || tag.getName() == null) {
                continue;
            }
            parts.add(tag.getCount() == null
                    ? tag.getName().trim()
                    : tag.getName().trim() + tag.getCount());
        }
        return segments(parts);
    }

    /**
     * 评价正文压成 {@code 【2026-10-01｜爱吃虾米｜出油量少，去油力很强】}。
     *
     * <p>顺序是「日期｜昵称｜正文」而不是「昵称｜正文｜日期」：运营看导出的第一诉求是
     * 「最近有没有差评」，日期在最前面才好扫。正文太长时截断，避免单元格被撑爆
     * （Excel 单元格上限 32767 字符，几十条评价就能顶到）。</p>
     */
    private static String reviews(List<TaobaoDetail.Review> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(reviews.size());
        for (TaobaoDetail.Review review : reviews) {
            if (review == null || review.getContent() == null) {
                continue;
            }
            List<String> fields = new ArrayList<>(3);
            if (review.getDate() != null && !review.getDate().isBlank()) {
                fields.add(review.getDate().trim());
            }
            if (review.getNick() != null && !review.getNick().isBlank()) {
                fields.add(review.getNick().trim());
            }
            fields.add(truncate(review.getContent(), REVIEW_CONTENT_LIMIT));
            parts.add(String.join(REVIEW_SEPARATOR, fields));
        }
        return segments(parts);
    }

    /**
     * 单条评价正文在单元格里的最大长度。
     */
    private static final int REVIEW_CONTENT_LIMIT = 120;

    /**
     * 表名带关键词与页码；关键词过长时截断，避免超过 Excel sheet 名 31 字符的限制。
     */
    private static String withDetailName(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return "商品列表+详情";
        }
        String trimmed = keyword.trim();
        String safe = trimmed.length() > 20 ? trimmed.substring(0, 20) : trimmed;
        return "商品+详情-" + safe;
    }

    /**
     * 把若干片段拼成单元格文本，每段用【】包住：{@code 【包邮】【自营】}。
     *
     * <p>为什么不用分隔符而用包裹：值里本来就常出现空格、{@code /}、{@code =}、
     * {@code (库存200)} 这类字符，靠 {@code  |  } 划边界时，肉眼和脚本都得先猜
     * "分隔符有没有出现在值里"。包裹式的好处是<b>每段自带起止</b>。</p>
     */
    private static String segments(List<String> parts) {
        if (parts == null || parts.isEmpty()) {
            return null;
        }
        StringBuilder text = new StringBuilder(parts.size() * 16);
        for (String part : parts) {
            text.append(SEGMENT_START).append(part).append(SEGMENT_END);
        }
        return text.toString();
    }

    /**
     * 集合压成【】包裹的段，同时去重并保持顺序（平台常给出重复的标签）。
     */
    private static String joinSegments(Collection<String> values) {
        return segments(distinct(values));
    }

    /**
     * 集合压成以 {@code |} 分隔的文本，用于 URL 列表。
     */
    private static String joinUrls(Collection<String> values) {
        List<String> parts = distinct(values);
        return parts.isEmpty() ? null : String.join(LIST_SEPARATOR, parts);
    }

    /**
     * 去空白、去重、保持首次出现顺序。
     */
    private static List<String> distinct(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                distinct.add(value.trim());
            }
        }
        return new ArrayList<>(distinct);
    }

    /**
     * 规格参数压成 {@code 【品牌=华为】【型号=Mate 90 Pro】}，保持插入顺序。
     */
    private static String flat(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<String> pairs = new ArrayList<>(values.size());
        values.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null && !value.isBlank()) {
                pairs.add(key.trim() + "=" + value.trim());
            }
        });
        return segments(pairs);
    }

    private static BigDecimal minSkuPrice(List<TaobaoDetail.Sku> skus) {
        return skus.stream()
                .map(TaobaoDetail.Sku::getPrice)
                .filter(price -> price != null)
                .min(BigDecimal::compareTo)
                .orElse(null);
    }

    private static BigDecimal maxSkuPrice(List<TaobaoDetail.Sku> skus) {
        return skus.stream()
                .map(TaobaoDetail.Sku::getPrice)
                .filter(price -> price != null)
                .max(BigDecimal::compareTo)
                .orElse(null);
    }

    private static long availableSkuCount(List<TaobaoDetail.Sku> skus) {
        return skus.stream().filter(sku -> Boolean.TRUE.equals(sku.getAvailable())).count();
    }

    private static String time(Long epochMillis) {
        return epochMillis == null ? null : TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis));
    }

    private static String truncate(String value, int limit) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= limit ? trimmed : trimmed.substring(0, limit) + "…";
    }

    /**
     * 空串归一为 null，让"没采到"和"采到空值"在文件里都表现为空单元格。
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
