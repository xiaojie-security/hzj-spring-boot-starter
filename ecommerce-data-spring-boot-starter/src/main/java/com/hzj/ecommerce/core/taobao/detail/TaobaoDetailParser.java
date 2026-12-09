package com.hzj.ecommerce.core.taobao.detail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 淘宝 / 天猫详情页数据的解析器：把 {@link TaobaoDetailScripts} 取到的 JSON
 * 映射成 {@link TaobaoDetail}。
 *
 * <p>纯静态、无状态、不需要浏览器，可以直接拿一段真实 JSON 写单测——
 * 这是把「抽取」和「映射」拆开的全部意义。</p>
 *
 * <h2>数据结构</h2>
 * <p>详情页首屏数据挂在 {@code loaderData.*.data.res} 下，本类不写死路径，
 * 而是递归找<b>同时含有 {@code skuBase} 与 {@code skuCore} 的对象</b>——
 * 天猫与淘宝、新版与旧版的路径层级并不一致，写死路径会在换页面类型时静默返空。</p>
 *
 * <table border="1">
 *     <caption>字段来源</caption>
 *     <tr><th>res 下的节点</th><th>映射到</th></tr>
 *     <tr><td>{@code item}</td><td>title / itemId / images / videos / descUrl</td></tr>
 *     <tr><td>{@code seller}</td><td>shopName / shopId / shopUrl / shopScores</td></tr>
 *     <tr><td>{@code skuBase.props}</td><td>specDimensions（颜色、容量等维度与可选值）</td></tr>
 *     <tr><td>{@code skuBase.skus} + {@code skuCore.sku2info}</td><td>skus（组合、价格、库存）</td></tr>
 *     <tr><td>{@code componentsVO.rateVO}</td><td>reviewSummary（总数 / 好评率 / 标签）</td></tr>
 *     <tr><td>{@code componentsVO.deliveryVO}</td><td>freight / location</td></tr>
 * </table>
 *
 * <h2>开关与解析的关系</h2>
 * <p>{@code rateVO} 虽然在同一个 JSON 里，但它属于「用户评价」区域，因此
 * {@link #enrich(String, TaobaoDetail, boolean)} 用一个布尔参数控制解不解析 ——
 * 传 false 时 {@code reviewSummary} 保持 null，与「这个商品没有评价」区分得开。</p>
 */
public final class TaobaoDetailParser {

    /**
     * 从「1.2万+」这类文案里取数量与量级单位。
     */
    private static final Pattern COUNT_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([万亿wW]?)");

    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TaobaoDetailParser() {
    }

    /**
     * 解析结果。
     *
     * @param found   是否找到了内嵌数据；false 表示页面结构不符，调用方应回落到纯 DOM 采集
     * @param descUrl 图文详情页地址，页面未提供时为 null
     */
    public record Parsed(boolean found, String descUrl) {

        /**
         * 未找到内嵌数据。
         *
         * @return 空结果
         */
        public static Parsed missing() {
            return new Parsed(false, null);
        }
    }

    /**
     * 把内嵌数据解析进详情模型（不含评价区）。
     *
     * @param rootJson 内嵌数据 JSON，可为空
     * @param detail   待填充的详情模型
     * @return 解析结果
     */
    public static Parsed enrich(String rootJson, TaobaoDetail detail) {
        return enrich(rootJson, detail, false);
    }

    /**
     * 把内嵌数据解析进详情模型。
     *
     * <p>只<b>补充</b>不覆盖：调用方已经从 DOM 拿到的字段（标题、价格）优先保留，
     * 这里只填 null。原因是 DOM 展示价才是用户看到的实时价，内嵌数据可能带缓存。</p>
     *
     * @param rootJson       内嵌数据 JSON，可为空
     * @param detail         待填充的详情模型
     * @param includeReviews 是否解析评价概要（对应 {@code TaobaoDetailOptions.fetchReviews}）
     * @return 解析结果
     */
    public static Parsed enrich(String rootJson, TaobaoDetail detail, boolean includeReviews) {
        if (detail == null) {
            return Parsed.missing();
        }
        JsonNode res = locate(rootJson);
        if (res == null) {
            return Parsed.missing();
        }
        fillItem(res.path("item"), detail);
        fillSeller(res.path("seller"), detail);

        JsonNode skuBase = res.path("skuBase");
        JsonNode sku2info = res.path("skuCore").path("sku2info");
        Map<String, String> valueNames = fillSpecDimensions(skuBase.path("props"), detail);
        fillSkus(skuBase.path("skus"), sku2info, valueNames, detail);

        if (includeReviews) {
            fillReviewSummary(res.path("componentsVO").path("rateVO"), detail);
        }
        fillDelivery(res.path("componentsVO").path("deliveryVO"), detail);
        fillSubTitle(res.path("componentsVO").path("titleVO"), detail);

        return new Parsed(true, absoluteUrl(text(res.path("item"), "pcADescUrl")));
    }

    /**
     * 解析字符串数组 JSON，用于图文详情图片这类「已经是最终结果」的返回。
     *
     * <p>解析失败返回空列表而不是抛异常：图文详情属于附加信息，
     * 拿不到就留空，不该让一次已经采到价格的请求因为附图失败而整体失败。</p>
     *
     * @param json JSON 字符串，可为空
     * @return 字符串列表，不为 null
     */
    public static List<String> parseStringList(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return new ArrayList<>();
        }
        try {
            JsonNode array = MAPPER.readTree(json);
            return array.isArray() ? stringList(array) : new ArrayList<>();
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /**
     * 解析评价正文 JSON（{@link TaobaoDetailScripts#EXTRACT_REVIEWS} 的返回）。
     *
     * <p>解析失败返回空列表：评价是扩展信息，脚本结构变了不该让整次详情采集失败。</p>
     *
     * @param json JSON 字符串，可为空
     * @return 评价列表，不为 null
     */
    public static List<TaobaoDetail.Review> parseReviews(String json) {
        return parseReviewPayload(json).reviews();
    }

    /**
     * 解析评价脚本的完整返回，除了评价本身还带上「展开动作」和「命中总数」。
     *
     * <p>脚本返回 {@code {opened, total, reviews:[...]}}。这两项是排障的关键：
     * {@code opened} 说明「查看全部评价」到底点到了没有，{@code total} 说明滚动加载
     * 一共看到多少条 —— 只有条数为 0 时，才分得清是「没展开」还是「页面改版」。</p>
     *
     * <p>为兼容只返回数组的老脚本，{@code array} 形态仍然接受，此时
     * {@code opened} 为 null、{@code total} 取数组长度。</p>
     *
     * @param json JSON 字符串，可为空
     * @return 解析结果，永不为 null
     */
    public static ReviewPayload parseReviewPayload(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return new ReviewPayload(null, 0, new ArrayList<>());
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode array = root;
            String opened = null;
            int total;
            if (root.isObject()) {
                opened = text(root, "opened");
                array = root.path("reviews");
                total = root.path("total").asInt(0);
            } else {
                total = array.isArray() ? array.size() : 0;
            }
            List<TaobaoDetail.Review> reviews = new ArrayList<>();
            if (array.isArray()) {
                for (JsonNode node : array) {
                    String content = text(node, "content");
                    if (content == null) {
                        continue;
                    }
                    reviews.add(TaobaoDetail.Review.builder()
                            .nick(text(node, "nick"))
                            .date(text(node, "date"))
                            .content(content)
                            .spec(text(node, "spec"))
                            .likes(text(node, "likes"))
                            .build());
                }
            }
            return new ReviewPayload(opened, Math.max(total, reviews.size()), reviews);
        } catch (IOException e) {
            // 结构不符时按「没采到评价」处理，不影响核心字段
            return new ReviewPayload(null, 0, new ArrayList<>());
        }
    }

    /**
     * 评价脚本的解析结果。
     *
     * @param opened   展开动作，{@code already-open / show-button / text-button / no-button}
     * @param total    滚动过程中命中的评价条数（未按 limit 截断前的数量）
     * @param reviews  按 limit 截断后的评价列表
     */
    public record ReviewPayload(String opened, int total, List<TaobaoDetail.Review> reviews) {
    }

    /**
     * 在整棵 JSON 里定位详情数据节点：同时含 {@code skuBase} 与 {@code skuCore} 才算命中。
     *
     * @param rootJson JSON 字符串
     * @return 数据节点，未找到返回 null
     */
    public static JsonNode locate(String rootJson) {
        if (rootJson == null || rootJson.isBlank()) {
            return null;
        }
        try {
            return locate(MAPPER.readTree(rootJson), 0);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 解析 DOM 兜底取到的评价头部 JSON，写入 {@link TaobaoDetail#getReviewSummary()}。
     *
     * <p>只有内嵌数据缺失（{@code rateVO} 为空）时才调用，因此单独暴露：
     * 两个来源优先级不同，混在一个方法里会让「到底以谁为准」变得不可见。</p>
     *
     * @param headJson {@link TaobaoDetailScripts#EXTRACT_REVIEW_HEAD} 的返回
     * @param detail   待填充的详情模型
     */
    public static void fillReviewHead(String headJson, TaobaoDetail detail) {
        if (detail == null || headJson == null || headJson.isBlank() || "null".equals(headJson)) {
            return;
        }
        try {
            JsonNode node = MAPPER.readTree(headJson);
            String countText = text(node, "countText");
            String favorableRate = text(node, "favorableRate");
            if (countText == null && favorableRate == null) {
                return;
            }
            TaobaoDetail.ReviewSummary summary = detail.getReviewSummary();
            if (summary == null) {
                summary = TaobaoDetail.ReviewSummary.builder().build();
                detail.setReviewSummary(summary);
            }
            if (summary.getTotalText() == null && countText != null) {
                summary.setTotalText(countText);
                summary.setTotal(count(countText));
            }
            if (summary.getFavorableRate() == null && favorableRate != null) {
                summary.setFavorableRate(favorableRate);
            }
        } catch (IOException e) {
            // 兜底数据解析失败不影响主流程，保持未填充状态
        }
    }

    /**
     * 解析参数表 JSON（{@code [[名, 值], ...]}）并写入 {@link TaobaoDetail#getParams()}。
     *
     * @param paramsJson {@link TaobaoDetailScripts#EXTRACT_PARAMS} 的返回
     * @param detail     待填充的详情模型
     * @return 写入条数
     */
    public static int fillParams(String paramsJson, TaobaoDetail detail) {
        if (detail == null || paramsJson == null || paramsJson.isBlank() || "null".equals(paramsJson)) {
            return 0;
        }
        try {
            JsonNode array = MAPPER.readTree(paramsJson);
            if (!array.isArray()) {
                return 0;
            }
            int before = detail.paramCount();
            for (JsonNode pair : array) {
                if (pair.isArray() && pair.size() >= 2) {
                    detail.putParam(pair.get(0).asText(), pair.get(1).asText());
                }
            }
            return detail.paramCount() - before;
        } catch (IOException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // 各区块映射
    // ------------------------------------------------------------------

    private static JsonNode locate(JsonNode node, int depth) {
        if (node == null || depth > 16) {
            return null;
        }
        if (node.isObject() && node.has("skuBase") && node.has("skuCore")) {
            return node;
        }
        for (JsonNode child : node) {
            JsonNode hit = locate(child, depth + 1);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static void fillItem(JsonNode item, TaobaoDetail detail) {
        if (item.isMissingNode() || item.isNull()) {
            return;
        }
        if (detail.getItemId() == null) {
            detail.setItemId(text(item, "itemId"));
        }
        if (detail.getTitle() == null) {
            detail.setTitle(text(item, "title"));
        }
        List<String> images = stringList(item.path("images"));
        if (!images.isEmpty()) {
            detail.setImages(images);
        }
        List<String> videos = videoList(item.path("videos"));
        if (!videos.isEmpty()) {
            detail.setVideos(videos);
        }
    }

    private static void fillSeller(JsonNode seller, TaobaoDetail detail) {
        if (seller.isMissingNode() || seller.isNull()) {
            return;
        }
        if (detail.getShopName() == null) {
            detail.setShopName(firstText(seller, "shopName", "sellerNick"));
        }
        detail.setShopId(firstText(seller, "shopId", "userId", "sellerId"));
        detail.setShopUrl(absoluteUrl(text(seller, "pcShopUrl")));

        JsonNode evaluates = seller.path("evaluates");
        if (evaluates.isArray() && detail.getShopScores().isEmpty()) {
            List<TaobaoDetail.ShopScore> scores = new ArrayList<>(evaluates.size());
            for (JsonNode node : evaluates) {
                String title = text(node, "title");
                if (title == null) {
                    continue;
                }
                scores.add(TaobaoDetail.ShopScore.builder()
                        .title(title)
                        .score(trim(text(node, "score")))
                        .level(text(node, "levelText"))
                        .build());
            }
            detail.setShopScores(scores);
        }
    }

    /**
     * 写入规格维度，同时返回「pid:vid → 值名」索引，供 SKU 拼规格用。
     */
    private static Map<String, String> fillSpecDimensions(JsonNode props, TaobaoDetail detail) {
        Map<String, String> valueNames = new LinkedHashMap<>();
        if (!props.isArray()) {
            return valueNames;
        }
        List<TaobaoDetail.SpecDimension> dimensions = new ArrayList<>(props.size());
        for (JsonNode prop : props) {
            String pid = text(prop, "pid");
            String name = text(prop, "name");
            List<TaobaoDetail.SpecValue> values = new ArrayList<>();
            for (JsonNode value : prop.path("values")) {
                String vid = text(value, "vid");
                String valueName = text(value, "name");
                if (vid == null || valueName == null) {
                    continue;
                }
                values.add(TaobaoDetail.SpecValue.builder()
                        .vid(vid)
                        .name(valueName)
                        .image(absoluteUrl(text(value, "image")))
                        .build());
                if (pid != null) {
                    valueNames.put(pid + ":" + vid, valueName);
                }
            }
            dimensions.add(TaobaoDetail.SpecDimension.builder()
                    .pid(pid)
                    .name(name)
                    .values(values)
                    .build());
        }
        if (!dimensions.isEmpty()) {
            detail.setSpecDimensions(dimensions);
        }
        return valueNames;
    }

    /**
     * 写入 SKU 组合。
     *
     * <p>价格与库存不在 {@code skuBase.skus} 里，得用 skuId 去 {@code skuCore.sku2info}
     * 关联——两张表分开是淘宝自己的结构，少关联一次就只有规格没有价格。</p>
     */
    private static void fillSkus(JsonNode skus, JsonNode sku2info,
                                 Map<String, String> valueNames, TaobaoDetail detail) {
        if (!skus.isArray() || skus.isEmpty()) {
            return;
        }
        List<TaobaoDetail.Sku> result = new ArrayList<>(skus.size());
        BigDecimal lowest = null;
        BigDecimal highest = null;
        long totalStock = 0L;
        boolean anyStock = false;

        for (JsonNode sku : skus) {
            String skuId = text(sku, "skuId");
            String propPath = text(sku, "propPath");
            JsonNode info = skuId == null ? null : sku2info.get(skuId);

            BigDecimal price = info == null ? null
                    : decimal(info.path("price").path("priceText").asText(null));
            Long stock = info == null || info.path("quantity").isMissingNode()
                    ? null : info.path("quantity").asLong();
            String stockText = info == null ? null : text(info, "quantityText");

            if (price != null) {
                lowest = lowest == null || price.compareTo(lowest) < 0 ? price : lowest;
                highest = highest == null || price.compareTo(highest) > 0 ? price : highest;
            }
            if (stock != null) {
                totalStock += stock;
                anyStock = true;
            }

            result.add(TaobaoDetail.Sku.builder()
                    .skuId(skuId)
                    .spec(specOf(propPath, valueNames))
                    .propPath(propPath)
                    .price(price)
                    .stock(stock)
                    .stockText(stockText)
                    .available(resolveAvailable(stock, stockText))
                    .image(firstOf(sku.path("skuImages")))
                    .build());
        }

        if (!result.isEmpty()) {
            detail.setSkus(result);
        }
        if (anyStock) {
            detail.setTotalStock(totalStock);
        }
        if (detail.getPrice() == null && lowest != null) {
            detail.setPrice(lowest);
        }
        // 区间价才有「原价」的意义：只有一个价时最低=最高，写了反而误导
        if (lowest != null && highest != null && lowest.compareTo(highest) != 0
                && detail.getOriginalPrice() == null) {
            detail.setOriginalPrice(highest);
        }
    }

    /**
     * 写入评价概要（总数 / 好评率 / 标签）。
     *
     * <p>三个字段一起写：它们同属「用户评价」区域，只填一半会让人无法判断
     * 是「没评价」还是「只采了总数」。</p>
     */
    private static void fillReviewSummary(JsonNode rate, TaobaoDetail detail) {
        if (rate.isMissingNode() || rate.isNull()) {
            return;
        }
        TaobaoDetail.ReviewSummary summary = detail.getReviewSummary();
        if (summary == null) {
            summary = TaobaoDetail.ReviewSummary.builder().build();
            detail.setReviewSummary(summary);
        }
        String countText = text(rate, "totalCount");
        if (countText != null) {
            summary.setTotalText(countText);
            summary.setTotal(count(countText));
        }
        String favorable = text(rate.path("favorableRate"), "rateText");
        if (favorable != null) {
            summary.setFavorableRate(favorable);
        }
        JsonNode keywords = rate.path("keywords");
        if (keywords.isArray() && summary.getTags().isEmpty()) {
            List<TaobaoDetail.ReviewTag> tags = new ArrayList<>(keywords.size());
            for (JsonNode keyword : keywords) {
                String title = text(keyword, "title");
                if (title == null) {
                    continue;
                }
                tags.add(TaobaoDetail.ReviewTag.builder()
                        .name(title)
                        .count(count(text(keyword, "count")))
                        .build());
            }
            summary.setTags(tags);
        }
    }

    private static void fillDelivery(JsonNode delivery, TaobaoDetail detail) {
        if (delivery.isMissingNode() || delivery.isNull()) {
            return;
        }
        if (detail.getFreight() == null) {
            detail.setFreight(text(delivery, "freight"));
        }
        if (detail.getLocation() == null) {
            detail.setLocation(text(delivery, "deliveryFromAddr"));
        }
    }

    private static void fillSubTitle(JsonNode titleVO, TaobaoDetail detail) {
        if (titleVO.isMissingNode() || titleVO.isNull()) {
            return;
        }
        if (detail.getTitle() == null) {
            detail.setTitle(text(titleVO.path("title"), "title"));
        }
        if (detail.getSubTitle() != null) {
            return;
        }
        JsonNode subTitles = titleVO.path("subTitles");
        if (subTitles.isArray()) {
            for (JsonNode node : subTitles) {
                String value = text(node, "title");
                if (value != null) {
                    detail.setSubTitle(value);
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 工具方法
    // ------------------------------------------------------------------

    /**
     * 把 {@code propPath}（{@code pid:vid;pid:vid}）翻译成「亚麻灰 / 12GB+512GB」。
     *
     * <p>找不到的值直接跳过而不是留占位符：维度值与 SKU 组合偶尔不同步，
     * 留个空段会让规格描述变成「亚麻灰 / 」这种看起来像 bug 的样子。</p>
     */
    private static String specOf(String propPath, Map<String, String> valueNames) {
        if (propPath == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (String pair : propPath.split(";")) {
            String name = valueNames.get(pair.trim());
            if (name != null && !name.isBlank()) {
                names.add(name);
            }
        }
        return names.isEmpty() ? null : String.join(" / ", names);
    }

    /**
     * 是否可售：优先看库存数，其次看文案里是否含「无货 / 售罄」。
     *
     * <p>淘宝把「限购」也写进 quantityText，所以不能简单用「文案含关键词」判有货，
     * 必须把无货类关键词列出来反向判断。</p>
     */
    private static Boolean resolveAvailable(Long stock, String stockText) {
        if (stock != null) {
            return stock > 0;
        }
        if (stockText == null) {
            return null;
        }
        return !stockText.contains("无货") && !stockText.contains("售罄") && !stockText.contains("缺货");
    }

    /**
     * 解析数量文案，「1.2万+」还原成 12000；取不到返回 null。
     */
    static Long count(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = COUNT_PATTERN.matcher(raw.replace(",", ""));
        if (!matcher.find()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(matcher.group(1));
            String unit = matcher.group(2);
            if ("万".equals(unit) || "w".equalsIgnoreCase(unit)) {
                value = value.multiply(TEN_THOUSAND);
            } else if ("亿".equals(unit)) {
                value = value.multiply(TEN_THOUSAND).multiply(TEN_THOUSAND);
            }
            return value.setScale(0, RoundingMode.DOWN).longValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal decimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Matcher matcher = COUNT_PATTERN.matcher(raw.replace(",", "").trim());
        if (!matcher.find()) {
            return null;
        }
        try {
            return new BigDecimal(matcher.group(1)).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return null;
        }
        String raw = value.asText();
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static List<String> stringList(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (!array.isArray()) {
            return values;
        }
        for (JsonNode node : array) {
            if (node.isTextual()) {
                String url = absoluteUrl(node.asText());
                if (url != null) {
                    values.add(url);
                }
            }
        }
        return values;
    }

    /**
     * 主图视频地址。
     *
     * <p>视频在数组里可能是字符串，也可能是对象（带 url / videoUrl / playUrl），
     * 逐个字段试探——这类「平台内部结构」没有公开文档，只能按候选键兜。</p>
     */
    private static List<String> videoList(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (!array.isArray()) {
            return values;
        }
        for (JsonNode node : array) {
            if (node.isTextual()) {
                String url = absoluteUrl(node.asText());
                if (url != null) {
                    values.add(url);
                }
                continue;
            }
            for (String key : new String[]{"url", "videoUrl", "playUrl", "mp4Url"}) {
                String url = absoluteUrl(text(node, key));
                if (url != null) {
                    values.add(url);
                    break;
                }
            }
        }
        return values;
    }

    private static String firstOf(JsonNode array) {
        if (!array.isArray() || array.isEmpty()) {
            return null;
        }
        return absoluteUrl(array.get(0).asText());
    }

    /**
     * 补全协议相对地址：淘宝的图片与店铺地址大量写成 {@code //gw.alicdn.com/...}，
     * 原样返回在 HTML 里能用，在 JSON / Excel 里就是个坏地址。
     */
    private static String absoluteUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String value = url.trim();
        return value.startsWith("//") ? "https:" + value : value;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
