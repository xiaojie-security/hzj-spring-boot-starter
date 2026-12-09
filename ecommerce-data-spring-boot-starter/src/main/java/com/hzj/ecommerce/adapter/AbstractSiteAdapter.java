package com.hzj.ecommerce.adapter;

import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 站点适配器基类：只保留<b>与商品模型无关</b>的东西 —— 注入 {@code PlaywrightService}、
 * 页面快照、以及各站点都会用到的取值与解析工具。
 *
 * <h2>为什么把模板方法都删掉了</h2>
 * <p>以前这里有一套 {@code searchUrl / itemSelector / mapItem / mapElements / applySource}
 * 的模板流程，前提是「所有站点都产出同一个 {@code ProductItem}」。模型拆成各站点专属之后，
 * 这套模板的每个钩子都要带站点模型类型，抽象反而比直接写更绕；而且列表页结构差异很大
 * （淘宝要 extractNested 按卡片子节点取，别家可能一个 data-* 就够），模板里的固定流程
 * 只会迫使子类去覆写一半的方法。</p>
 *
 * <p>现在子类直接实现 {@link SiteAdapter} 的方法，用不用这些工具由子类决定。
 * 基类的价值只剩「少写三行注入代码 + 金额解析不要每个站点各写一遍」。</p>
 */
public abstract class AbstractSiteAdapter implements SiteAdapter {

    /**
     * 金额中的「万 / 亿 / w」，用于把「1.2万」还原成 12000。
     */
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([万亿wW]?)");

    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000);

    protected final PlaywrightService playwrightService;

    protected AbstractSiteAdapter(PlaywrightService playwrightService) {
        this.playwrightService = Objects.requireNonNull(playwrightService, "PlaywrightService 不能为空");
    }

    @Override
    public PageSnapshot snapshot(String url) {
        return playwrightService.snapshot(url);
    }

    /**
     * 取选择器匹配到的第一个元素的文本，不等待、不抛异常。
     *
     * @param page     页面
     * @param selector 选择器
     * @return 文本，未命中返回 null
     */
    protected String firstText(PlaywrightPage page, String selector) {
        List<ExtractedElement> elements = page.extract(selector);
        return elements.isEmpty() ? null : trimToNull(elements.get(0).getText());
    }

    /**
     * 从元素属性中安全取值。
     *
     * @param element 元素
     * @param key     属性名
     * @return 属性值，不存在返回 null
     */
    protected String attr(ExtractedElement element, String key) {
        if (element == null || element.getAttributes() == null) {
            return null;
        }
        return trimToNull(element.getAttributes().get(key));
    }

    /**
     * 读取元素的常用属性表。
     *
     * @param element 元素
     * @return 属性表，永不为 null
     */
    protected Map<String, String> attributesOf(ExtractedElement element) {
        return element == null || element.getAttributes() == null ? Map.of() : element.getAttributes();
    }

    /**
     * 解析页面金额文本，兼容 {@code ¥1,299.00}、{@code ￥299}、{@code 1.2万}、{@code 299-399}（取最低价）。
     *
     * @param raw 页面原始文案
     * @return 金额，解析失败返回 null
     */
    protected BigDecimal parsePrice(String raw) {
        BigDecimal value = parseNumber(raw);
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 解析销量文本，兼容 {@code 月销 2万+}、{@code 300+人付款}、{@code 1,234}。
     *
     * @param raw 页面原始文案
     * @return 数量，解析失败返回 null
     */
    protected Long parseCount(String raw) {
        BigDecimal value = parseNumber(raw);
        return value == null ? null : value.setScale(0, RoundingMode.DOWN).longValue();
    }

    /**
     * 把文案中的第一个数字提取出来，「万 / 亿 / w」按量级还原。
     */
    private BigDecimal parseNumber(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.replace(",", "").replace("，", "").trim();
        Matcher matcher = NUMBER_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(matcher.group(1));
            String unit = matcher.group(2);
            if ("万".equals(unit) || "w".equalsIgnoreCase(unit)) {
                value = value.multiply(TEN_THOUSAND);
            } else if ("亿".equals(unit)) {
                value = value.multiply(TEN_THOUSAND).multiply(BigDecimal.valueOf(10_000));
            }
            return value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 去掉首尾空白，空串归一为 null。
     *
     * @param value 原始值
     * @return 归一化结果
     */
    protected String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
