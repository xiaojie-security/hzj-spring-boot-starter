package com.hzj.test.adapter;

import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 站点适配器基类：把"打开页面 + 等待选择器 + 采集 + 异常包装"的样板代码收敛，
 * 子类只需要声明该站点的 URL 规则、选择器与字段映射。
 *
 * <p>这是"高级封装"的推荐落点：底层全部基于 {@link PlaywrightService} / {@link PlaywrightPage}，
 * 不直接依赖 Playwright 原生 API。</p>
 */
public abstract class AbstractSiteAdapter implements SiteAdapter {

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
     */
    protected abstract ProductItem mapItem(ExtractedElement element);

    @Override
    public List<ProductItem> search(String keyword, int pageNo) {
        String url = searchUrl(keyword, pageNo);
        return playwrightService.execute(page -> {
            page.open(url).waitForSelector(itemSelector());
            List<ExtractedElement> elements = page.extract(itemSelector());
            List<ProductItem> items = new ArrayList<>(elements.size());
            for (ExtractedElement element : elements) {
                ProductItem item = mapItem(element);
                if (item != null) {
                    item.setSiteId(siteId());
                    items.add(item);
                }
            }
            return items;
        });
    }

    @Override
    public PageSnapshot snapshot(String url) {
        return playwrightService.snapshot(url);
    }

    /**
     * 通用详情采集：读取标题与正文，子类可覆写以适配结构化字段。
     */
    @Override
    public ProductItem detail(String url) {
        return playwrightService.execute(page -> {
            PlaywrightPage opened = page.open(url);
            ProductItem item = new ProductItem();
            item.setSiteId(siteId());
            item.setUrl(opened.url());
            item.setTitle(opened.title());
            Map<String, String> first = opened.extract("h1").isEmpty()
                    ? Map.of() : attributesOf(opened.extract("h1").get(0));
            item.setExtra(first);
            return item;
        });
    }

    /**
     * 便捷方法：读取元素的常用属性。
     */
    protected Map<String, String> attributesOf(ExtractedElement element) {
        return element == null ? Map.of() : element.getAttributes();
    }

    /**
     * 便捷方法：从属性表安全取值。
     */
    protected String attr(Map<String, String> attrs, String key) {
        return attrs == null ? null : attrs.get(key);
    }
}
