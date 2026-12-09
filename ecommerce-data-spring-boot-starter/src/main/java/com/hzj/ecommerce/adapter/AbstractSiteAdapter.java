package com.hzj.ecommerce.adapter;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 站点适配器基类：把"打开页面 + 等待选择器 + 采集 + 映射 + 补来源信息"的样板代码收敛，
 * 子类只需声明该站点的 URL 规则、选择器与字段映射。
 *
 * <p>这是"高级封装"的推荐落点：底层全部基于 {@link PlaywrightService} / {@link PlaywrightPage}，
 * 不直接依赖 Playwright 原生 API。</p>
 *
 * <p>子类职责边界：</p>
 * <ul>
 *     <li>{@link #searchUrl} / {@link #itemSelector} / {@link #mapItem} —— 站点页面知识；</li>
 *     <li>{@link #mapItem} 里只做字段搬运，不要写循环、重试、翻页、通知；</li>
 *     <li>翻页交给 {@code PlaywrightService.paginate(...)}，重试与通知交给任务级选项。</li>
 * </ul>
 */
public abstract class AbstractSiteAdapter implements SiteAdapter {

    /**
     * 金额中的「万」或「w」，用于把「1.2万」还原成 12000。
     */
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([万亿wW]?)");

    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000);

    protected final PlaywrightService playwrightService;

    protected AbstractSiteAdapter(PlaywrightService playwrightService) {
        this.playwrightService = Objects.requireNonNull(playwrightService, "PlaywrightService 不能为空");
    }

    /**
     * 该站点的搜索 URL 模板。子类实现，例如 {@code https://example.com/search?q=%s&page=%d}。
     */
    protected abstract String searchUrl(String keyword, int pageNo);

    /**
     * 商品列表项的选择器。子类实现。
     */
    protected abstract String itemSelector();

    /**
     * 把采集到的元素映射为统一商品模型。子类实现。
     *
     * <p>返回 null 表示这条元素不是有效商品（例如置顶广告位），会被自动跳过。
     * 不需要在子类里设置 {@code siteId / siteName / pageNo / crawledAt}，基类会补齐。</p>
     *
     * @param element 列表项元素
     * @return 统一商品模型，可为 null
     */
    protected abstract ProductItem mapItem(ExtractedElement element);

    /**
     * 通用单页采集：打开搜索地址、等待列表选择器，再交给 {@link #mapElements} 映射。
     *
     * <p>选项非空时走 {@code execute(options, ...)}，端点与失败策略随之下沉到浏览器管理层；
     * 为空时行为与从前一致（静态配置、失败即抛）。</p>
     */
    @Override
    public List<ProductItem> search(String keyword, int pageNo, PlaywrightTaskOptions options) {
        String url = searchUrl(keyword, pageNo);
        Function<PlaywrightPage, List<ProductItem>> action = page -> {
            page.open(url).waitForSelector(itemSelector());
            return mapElements(page, pageNo);
        };
        return options == null
                ? playwrightService.execute(action)
                : playwrightService.execute(options, action);
    }

    /**
     * 通用分页采集：每页新建页面打开地址，再交给 {@link #mapElements} 映射。
     *
     * <p>断点、重试、页间隔、空页停止全部由 {@code PlaywrightService.paginate} 负责，
     * 子类只有在需要站点特有的「校验 / 去重 / 补采」时才覆写本方法（淘宝就是这种情况）。</p>
     */
    @Override
    public PaginationResult<ProductItem> searchPages(String keyword, PlaywrightPageTaskOptions options) {
        return playwrightService.paginate(options,
                pageNo -> searchUrl(keyword, pageNo),
                (page, pageNo) -> mapElements(page, pageNo));
    }

    /**
     * 把当前页已渲染的元素映射成商品列表，并补齐来源信息。
     *
     * @param page   已打开并渲染完成的列表页
     * @param pageNo 当前页码
     * @return 本页商品
     */
    protected List<ProductItem> mapElements(PlaywrightPage page, int pageNo) {
        List<ExtractedElement> elements = page.extract(itemSelector());
        List<ProductItem> items = new ArrayList<>(elements.size());
        for (ExtractedElement element : elements) {
            ProductItem item = mapItem(element);
            if (item == null) {
                continue;
            }
            applySource(item, pageNo);
            if (item.isValid()) {
                items.add(item);
            }
        }
        return items;
    }

    @Override
    public PageSnapshot snapshot(String url) {
        return playwrightService.snapshot(url);
    }

    /**
     * 通用详情采集：读取标题与地址后交给 {@link #enrichDetail} 补充结构化字段。
     *
     * <p>选项非空时按任务选项选址并处理失败；为空时走静态配置。</p>
     */
    @Override
    public ProductDetail detail(String url, PlaywrightTaskOptions options) {
        Function<PlaywrightPage, ProductDetail> action = page -> {
            PlaywrightPage opened = page.open(url);
            ProductDetail detail = new ProductDetail();
            applySource(detail, null);
            detail.setUrl(opened.url());
            String title = firstText(opened, detailTitleSelector());
            detail.setTitle(title != null ? title : trimToNull(opened.title()));
            enrichDetail(opened, detail);
            return detail;
        };
        return options == null
                ? playwrightService.execute(action)
                : playwrightService.execute(options, action);
    }

    /**
     * 详情页标题选择器，默认 {@code h1}。子类可按站点覆写。
     *
     * @return CSS 选择器
     */
    protected String detailTitleSelector() {
        return "h1";
    }

    /**
     * 详情页字段补充钩子。子类覆写以采集价格、店铺、图集、规格参数等结构化字段。
     *
     * @param page   已打开的详情页
     * @param detail 待补充的详情模型
     */
    protected void enrichDetail(PlaywrightPage page, ProductDetail detail) {
        // 默认不额外采集
    }

    /**
     * 补齐来源信息：站点标识、站点名称、采集时间。子类无需重复设置。
     *
     * @param detail 详情模型
     * @param pageNo 页码，详情页传 null（详情模型没有页码字段，保留参数是为了与列表项版本对齐）
     */
    protected void applySource(ProductDetail detail, Integer pageNo) {
        detail.setSiteId(siteId());
        detail.setSiteName(siteName());
        detail.setCrawledAt(System.currentTimeMillis());
    }

    /**
     * 补齐来源信息：站点标识、站点名称、页码、采集时间。子类无需重复设置。
     *
     * @param item   列表项模型
     * @param pageNo 页码，详情页传 null
     */
    protected void applySource(ProductItem item, Integer pageNo) {
        item.setSiteId(siteId());
        item.setSiteName(siteName());
        item.setPageNo(pageNo);
        item.setCrawledAt(System.currentTimeMillis());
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
     * 解析销量文本，兼容 {@code 月销 2万+}、{@code 已拼 10万+ 件}、{@code 1,234}。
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
