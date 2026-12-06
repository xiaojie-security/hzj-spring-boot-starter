package com.hzj.playwright.core.state;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hzj.playwright.exception.PlaywrightStarterException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 登录态文件转换器：把浏览器里导出的 cookie 列表转成 Playwright 的 {@code storageState} 格式。
 *
 * <h2>为什么需要它</h2>
 * <p>Cookie-Editor、EditThisCookie、Chrome DevTools 导出的 JSON 与 Playwright 的
 * {@code storageState} 长得像但不是一回事，直接扔给 {@code storageStatePath} 通常有三种结果：
 * 加载 0 条（domain 写法不对）、抛异常（{@code sameSite} 值非法）、或者只带上一半
 * （漏了 httpOnly 的那批，而 {@code cookie2} / {@code t} / {@code _tb_token_} 恰恰都是 httpOnly）。</p>
 *
 * <h2>接受两种输入</h2>
 * <ul>
 *     <li>数组形式：{@code [{"name":"a","value":"b","domain":".taobao.com",...}]}（扩展导出）；</li>
 *     <li>对象形式：{@code {"cookies":[...]}}（已经是 storageState 或半成品）。</li>
 * </ul>
 *
 * <h2>规范化规则</h2>
 * <ul>
 *     <li>缺 {@code name} / {@code value} / {@code domain} 的条目直接丢弃，并计入 skipped；</li>
 *     <li>{@code path} 缺省为 {@code /}；</li>
 *     <li>{@code expires} 取 {@code expirationDate} 或 {@code expires}，统一转成<b>秒</b>；
 *         会话 cookie（{@code session:true} 或没有过期时间）写成 {@code -1}；</li>
 *     <li>{@code sameSite} 归一：{@code strict→Strict}、{@code lax/unspecified→Lax}、
 *         {@code no_restriction→None}，未知值直接不写该字段，让 Playwright 用默认值；</li>
 *     <li>{@code sameSite=None} 时强制 {@code secure=true}，否则浏览器层面本来就不成立；</li>
 *     <li>同 {@code name + domain + path} 重复时保留最后一条（Chrome 多 store 导出常见）。</li>
 * </ul>
 *
 * <p><b>注意</b>：转换只解决格式，不解决"这些 cookie 是否还有效"。
 * 风控凭证（例如 {@code x5sec}）通常与 IP、UA、时间强绑定，换网络或隔太久就作废。</p>
 */
public final class StorageStateConverter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private StorageStateConverter() {
    }

    /**
     * 转换结果。
     *
     * @param cookies 规范化后的 cookie 列表（按 {@code name|domain|path} 去重）
     * @param skipped 因字段缺失被丢弃的条目数
     */
    public record Result(List<Map<String, Object>> cookies, int skipped) {

        /**
         * 转换后的 storageState JSON：{@code {"cookies":[...],"origins":[]}}。
         *
         * @return JSON 字符串
         */
        public String toJson() {
            try {
                ObjectNode root = MAPPER.createObjectNode();
                ArrayNode array = root.putArray("cookies");
                for (Map<String, Object> cookie : cookies) {
                    ObjectNode node = array.addObject();
                    cookie.forEach((key, value) -> {
                        switch (key) {
                            case "expires" -> node.put(key, value == null ? -1L : ((Number) value).longValue());
                            case "httpOnly", "secure" -> node.put(key, Boolean.TRUE.equals(value));
                            default -> node.put(key, value == null ? null : value.toString());
                        }
                    });
                }
                root.putArray("origins");
                return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root);
            } catch (IOException e) {
                throw new PlaywrightStarterException("storageState 序列化失败", e);
            }
        }

        /**
         * 涉及的域名集合，用于人工核对"是不是导对了站点"。
         *
         * @return 去重后的域名列表
         */
        public List<String> domains() {
            List<String> domains = new ArrayList<>();
            for (Map<String, Object> cookie : cookies) {
                Object domain = cookie.get("domain");
                if (domain != null && !domains.contains(domain.toString())) {
                    domains.add(domain.toString());
                }
            }
            return domains;
        }

        /**
         * 是否包含常见的登录/风控凭证，用来粗判"这份 cookie 有没有带上关键项"。
         *
         * @return true 表示至少命中一个已知关键 cookie
         */
        public boolean hasSessionCookie() {
            List<String> keys = List.of("cookie2", "t", "_tb_token_", "cna", "sgcookie", "_m_h5_tk");
            for (Map<String, Object> cookie : cookies) {
                Object name = cookie.get("name");
                if (name != null && keys.contains(name.toString())) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * 规范化 cookie JSON。
     *
     * @param rawJson 扩展导出的 JSON 文本，数组或 {@code {"cookies":[...]}} 均可
     * @return 转换结果
     */
    public static Result normalize(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new PlaywrightStarterException("cookie JSON 为空");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(rawJson);
        } catch (IOException e) {
            throw new PlaywrightStarterException("cookie JSON 解析失败，请确认是合法 JSON", e);
        }
        JsonNode array = root != null && root.isArray() ? root : root == null ? null : root.path("cookies");
        if (array == null || !array.isArray()) {
            throw new PlaywrightStarterException("cookie JSON 既不是数组，也没有 cookies 字段");
        }

        Map<String, Map<String, Object>> deduped = new LinkedHashMap<>();
        int skipped = 0;
        for (JsonNode node : array) {
            Map<String, Object> cookie = toCookie(node);
            if (cookie == null) {
                skipped++;
                continue;
            }
            String key = cookie.get("name") + "|" + cookie.get("domain") + "|" + cookie.get("path");
            Map<String, Object> previous = deduped.get(key);
            deduped.put(key, previous == null ? cookie : merge(previous, cookie));
        }
        return new Result(new ArrayList<>(deduped.values()), skipped);
    }

    /**
     * 同一条 cookie 出现多次时以最后一条为准，但把前一条有、后一条缺的属性补齐。
     *
     * <p>扩展导出里同名条目有时是"一条带属性、一条只有值"的两份记录，
     * 直接覆盖会把 {@code httpOnly} / {@code sameSite} 丢掉，而这几项恰恰决定 cookie 会不会被带上。</p>
     */
    private static Map<String, Object> merge(Map<String, Object> previous, Map<String, Object> latest) {
        Map<String, Object> merged = new LinkedHashMap<>(latest);
        if (!latest.containsKey("sameSite") && previous.containsKey("sameSite")) {
            merged.put("sameSite", previous.get("sameSite"));
        }
        Object latestExpires = latest.get("expires");
        Object previousExpires = previous.get("expires");
        if (latestExpires instanceof Number number && number.longValue() == -1L
                && previousExpires instanceof Number fallback && fallback.longValue() != -1L) {
            merged.put("expires", fallback.longValue());
        }
        if (Boolean.TRUE.equals(previous.get("httpOnly"))) {
            merged.put("httpOnly", true);
        }
        if (Boolean.TRUE.equals(previous.get("secure"))) {
            merged.put("secure", true);
        }
        return merged;
    }

    /**
     * 读取源文件、规范化后写入目标文件。
     *
     * @param source 扩展导出的 cookie 文件
     * @param target 输出的 storageState 文件（父目录会自动创建）
     * @return 转换结果
     */
    public static Result convert(Path source, Path target) {
        if (source == null || !Files.exists(source)) {
            throw new PlaywrightStarterException("cookie 源文件不存在: " + source);
        }
        try {
            Result result = normalize(Files.readString(source, StandardCharsets.UTF_8));
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(target, result.toJson(), StandardCharsets.UTF_8);
            return result;
        } catch (IOException e) {
            throw new PlaywrightStarterException("读写 cookie 文件失败: " + source, e);
        }
    }

    /**
     * 单条 cookie 规范化；字段不足时返回 {@code null} 由调用方计为 skipped。
     */
    private static Map<String, Object> toCookie(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String name = text(node, "name");
        String value = text(node, "value");
        String domain = normalizeDomain(text(node, "domain"));
        if (name == null || value == null || domain == null) {
            return null;
        }
        Map<String, Object> cookie = new LinkedHashMap<>();
        cookie.put("name", name);
        cookie.put("value", value);
        cookie.put("domain", domain);
        String path = text(node, "path");
        cookie.put("path", path == null ? "/" : path);
        cookie.put("expires", expiresOf(node));
        boolean secure = bool(node, "secure");
        String sameSite = sameSiteOf(text(node, "sameSite"));
        if ("None".equals(sameSite)) {
            // 浏览器不接受 SameSite=None 且非 Secure 的 cookie，这里对齐常识而不是照抄错误输入
            secure = true;
        }
        cookie.put("httpOnly", bool(node, "httpOnly"));
        cookie.put("secure", secure);
        if (sameSite != null) {
            cookie.put("sameSite", sameSite);
        }
        return cookie;
    }

    /**
     * 过期时间统一成秒：{@code expirationDate}（Chrome 扩展，浮点秒）优先，
     * {@code expires}（毫秒时间戳或秒）其次，会话 cookie 写 -1。
     */
    private static long expiresOf(JsonNode node) {
        if (node.path("session").asBoolean(false)) {
            return -1L;
        }
        JsonNode expirationDate = node.path("expirationDate");
        if (expirationDate.isNumber()) {
            return (long) expirationDate.asDouble();
        }
        JsonNode expires = node.path("expires");
        if (expires.isNumber()) {
            long value = (long) expires.asDouble();
            // 大于 1e12 认为是毫秒，统一转秒
            return value > 1_000_000_000_000L ? value / 1000 : value;
        }
        String text = expires.isTextual() ? expires.asText() : null;
        if (text != null && !text.isBlank()) {
            try {
                long value = Long.parseLong(text.trim());
                return value > 1_000_000_000_000L ? value / 1000 : value;
            } catch (NumberFormatException ignored) {
                return -1L;
            }
        }
        return -1L;
    }

    private static String sameSiteOf(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "strict" -> "Strict";
            case "lax", "unspecified" -> "Lax";
            case "none", "no_restriction" -> "None";
            default -> null;
        };
    }

    /**
     * 域名归一：去掉协议与路径，其余原样保留（是否带前导点都能被浏览器接受）。
     */
    private static String normalizeDomain(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        int scheme = value.indexOf("://");
        if (scheme >= 0) {
            value = value.substring(scheme + 3);
        }
        int slash = value.indexOf('/');
        if (slash >= 0) {
            value = value.substring(0, slash);
        }
        return value.isBlank() ? null : value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private static boolean bool(JsonNode node, String field) {
        return node.path(field).asBoolean(false);
    }
}
