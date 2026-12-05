package com.hzj.test.adapter.impl;

import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.test.adapter.AbstractSiteAdapter;
import com.hzj.test.support.FixtureUrlResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 示例站点适配器：把内置的 demo-mall.html 当作"某个网站"来适配。
 *
 * <p>真实站点（如淘宝、京东）的接入方式与此类完全一致，只是把选择器、URL 规则、
 * 字段映射换成对应站点的规则，并在需要时通过运行时 Provider 注入登录态、代理与 UA。</p>
 *
 * <p>合规提示：真实第三方站点通常有 robots.txt、服务条款、登录/验证码/风控等约束，
 * 接入前需自行确认合规性并控制访问频率；本组件只提供浏览器自动化能力，不绕过任何站点保护。</p>
 */
@Component
public class DemoMallAdapter extends AbstractSiteAdapter {

    @Value("${demo-mall.base-url:classpath:/fixtures/demo-mall.html}")
    private String baseUrl;

    private final FixtureUrlResolver urlResolver;

    public DemoMallAdapter(PlaywrightService playwrightService, FixtureUrlResolver urlResolver) {
        super(playwrightService);
        this.urlResolver = urlResolver;
    }

    @Override
    public String siteId() {
        return "demo-mall";
    }

    @Override
    public String siteName() {
        return "Demo 商城";
    }

    @Override
    protected String searchUrl(String keyword, int pageNo) {
        // 示例站点是静态页面，直接返回内置地址；真实站点在此拼关键词与页码
        return urlResolver.resolve(baseUrl);
    }

    @Override
    protected String itemSelector() {
        return ".product-item";
    }

    @Override
    protected ProductItem mapItem(ExtractedElement element) {
        return null; // 本示例覆写 search 自行组装，见下
    }

    /**
     * 演示真实站点常见做法：对不同字段用不同子选择器提取，再按下标组装成统一模型。
     */
    @Override
    public List<ProductItem> search(String keyword, int pageNo) {
        String url = searchUrl(keyword, pageNo);
        return playwrightService.execute(page -> {
            page.open(url).waitForSelector(itemSelector());
            List<ExtractedElement> titles = page.extract(".product-item .title");
            List<ExtractedElement> prices = page.extract(".product-item .price");
            List<ExtractedElement> links = page.extract(".product-item .link");

            List<ProductItem> items = new ArrayList<>();
            int size = Math.min(titles.size(), Math.min(prices.size(), links.size()));
            for (int i = 0; i < size; i++) {
                ProductItem item = new ProductItem();
                item.setSiteId(siteId());
                item.setTitle(textOf(titles.get(i)));
                item.setPrice(textOf(prices.get(i)));
                Map<String, String> attrs = links.get(i).getAttributes();
                item.setUrl(attr(attrs, "href"));
                items.add(item);
            }
            return items;
        });
    }

    private String textOf(ExtractedElement element) {
        return element == null || element.getText() == null ? "" : element.getText().trim();
    }
}
