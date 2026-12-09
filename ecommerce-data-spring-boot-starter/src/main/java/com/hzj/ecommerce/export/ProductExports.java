package com.hzj.ecommerce.export;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductPage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品模型到 {@link ExportTable} 的映射：<b>列的唯一定义处</b>。
 *
 * <h2>关键点：值是原始类型，不是预先格式化的字符串</h2>
 * <p>金额保持 {@link BigDecimal}、销量保持 {@link Long}、时间戳在这一层就转成
 * {@code yyyy-MM-dd HH:mm:ss} 文本。这样 Excel 里的价格是可求和的数值，
 * CSV / JSON 里也不会出现 {@code 6.999E+3} 这种科学计数法。</p>
 *
 * <p>列的顺序就是导出文件的列顺序，调整顺序只改这里的常量。空值统一保留 {@code null}，
 * 由格式层决定"空单元格"怎么写（CSV 空串、Excel 空格、JSON {@code null}）。</p>
 *
 * <p>本类是纯静态工厂，不持有状态、不依赖 Spring，方便在任意场合直接调用。</p>
 */
public final class ProductExports {

    /**
     * 列表项（搜索结果卡片）的列。
     */
    private static final List<String> ITEM_COLUMNS = List.of(
            "站点", "商品ID", "标题", "到手价", "原价", "币种", "销量", "销量文案",
            "店铺", "发货地", "品牌", "类目", "标签", "链接", "主图", "页码", "采集时间");

    /**
     * 详情页的列。图集与规格参数是集合字段，压成一行单元格，保证"一个商品一行"。
     */
    private static final List<String> DETAIL_COLUMNS = List.of(
            "站点", "商品ID", "标题", "副标题", "到手价", "原价", "币种", "销量", "销量文案",
            "店铺", "品牌", "类目", "发货地", "标签", "图集", "规格参数",
            "SKU数", "最低价", "最高价", "在售SKU", "链接", "采集时间");

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final String LIST_SEPARATOR = " | ";

    private ProductExports() {
    }

    /**
     * 商品列表导出，表名固定为「商品列表」。
     *
     * @param items 商品列表，可为 null
     * @return 二维表，空列表时只有表头
     */
    public static ExportTable items(Collection<ProductItem> items) {
        return items("商品列表", items);
    }

    /**
     * 商品列表导出，自定义表名（也是默认文件名与 sheet 名）。
     *
     * @param name  表名
     * @param items 商品列表，可为 null
     * @return 二维表
     */
    public static ExportTable items(String name, Collection<ProductItem> items) {
        List<List<Object>> rows = new ArrayList<>();
        if (items != null) {
            for (ProductItem item : items) {
                if (item != null) {
                    rows.add(itemRow(item));
                }
            }
        }
        return ExportTable.of(name, ITEM_COLUMNS, rows);
    }

    /**
     * 单页结果导出：列与 {@link #items} 完全一致，表名带上关键词与页码，
     * 便于一次导出多页后按表名区分。
     *
     * @param page 单页结果，可为 null
     * @return 二维表
     */
    public static ExportTable page(ProductPage page) {
        if (page == null) {
            return ExportTable.empty("商品列表", ITEM_COLUMNS);
        }
        return items(pageName(page), page.getItems());
    }

    /**
     * 单个商品详情导出。
     *
     * @param detail 商品详情，可为 null
     * @return 二维表（0 或 1 行）
     */
    public static ExportTable detail(ProductDetail detail) {
        return details("商品详情", detail == null ? List.of() : List.of(detail));
    }

    /**
     * 多个商品详情导出。
     *
     * @param details 详情列表，可为 null
     * @return 二维表
     */
    public static ExportTable details(Collection<ProductDetail> details) {
        return details("商品详情", details);
    }

    /**
     * 多个商品详情导出，自定义表名。
     *
     * @param name    表名
     * @param details 详情列表，可为 null
     * @return 二维表
     */
    public static ExportTable details(String name, Collection<ProductDetail> details) {
        List<List<Object>> rows = new ArrayList<>();
        if (details != null) {
            for (ProductDetail detail : details) {
                if (detail != null) {
                    rows.add(detailRow(detail));
                }
            }
        }
        return ExportTable.of(name, DETAIL_COLUMNS, rows);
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

    private static List<Object> itemRow(ProductItem item) {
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
                join(item.getTags()),
                blankToNull(item.getUrl()),
                blankToNull(item.getImageUrl()),
                item.getPageNo(),
                time(item.getCrawledAt()));
    }

    private static List<Object> detailRow(ProductDetail detail) {
        List<ProductDetail.Sku> skus = detail.getSkus() == null ? List.of() : detail.getSkus();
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
                blankToNull(detail.getBrand()),
                blankToNull(detail.getCategory()),
                blankToNull(detail.getLocation()),
                join(detail.getTags()),
                join(detail.getImages()),
                flat(detail.getAttributes()),
                skus.size(),
                minSkuPrice(skus),
                maxSkuPrice(skus),
                availableSkuCount(skus),
                blankToNull(detail.getUrl()),
                time(detail.getCrawledAt()));
    }

    /**
     * 表名带关键词与页码；关键词过长时截断，避免超过 Excel sheet 名 31 字符的限制。
     */
    private static String pageName(ProductPage page) {
        String keyword = page.getKeyword();
        String suffix = page.getPageNo() == null ? "" : "-第" + page.getPageNo() + "页";
        if (keyword == null || keyword.isBlank()) {
            return "商品列表" + suffix;
        }
        String trimmed = keyword.trim();
        String safe = trimmed.length() > 20 ? trimmed.substring(0, 20) : trimmed;
        return "商品列表-" + safe + suffix;
    }

    /**
     * 集合压成单元格文本，同时去重并保持顺序（平台常给出重复的标签或同一张图的不同尺寸）。
     */
    private static String join(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                distinct.add(value.trim());
            }
        }
        return distinct.isEmpty() ? null : String.join(LIST_SEPARATOR, distinct);
    }

    /**
     * 规格参数压成 {@code 键=值 | 键=值}，保持插入顺序。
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
        return pairs.isEmpty() ? null : String.join(LIST_SEPARATOR, pairs);
    }

    private static BigDecimal minSkuPrice(List<ProductDetail.Sku> skus) {
        return skus.stream()
                .map(ProductDetail.Sku::getPrice)
                .filter(price -> price != null)
                .min(BigDecimal::compareTo)
                .orElse(null);
    }

    private static BigDecimal maxSkuPrice(List<ProductDetail.Sku> skus) {
        return skus.stream()
                .map(ProductDetail.Sku::getPrice)
                .filter(price -> price != null)
                .max(BigDecimal::compareTo)
                .orElse(null);
    }

    private static long availableSkuCount(List<ProductDetail.Sku> skus) {
        return skus.stream().filter(sku -> Boolean.TRUE.equals(sku.getAvailable())).count();
    }

    private static String time(Long epochMillis) {
        return epochMillis == null ? null : TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis));
    }

    /**
     * 空串归一为 null，让"没采到"和"采到空值"在文件里都表现为空单元格。
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
