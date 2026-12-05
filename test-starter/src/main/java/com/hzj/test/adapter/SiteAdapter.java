package com.hzj.test.adapter;

import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;

import java.util.List;
import java.util.Map;

/**
 * 站点适配器抽象：PlaywrightService 是通用采集能力，SiteAdapter 负责"针对某个网站的专门适配"。
 *
 * <p>关系：</p>
 * <ul>
 *     <li>{@link PlaywrightService} = 通用能力层（打开页面、点击、采集、快照、登录态），与站点无关；</li>
 *     <li>{@link SiteAdapter} = 站点业务层，封装某个网站的 URL 规则、选择器、字段映射、
 *         登录/风控处理、分页逻辑，把"页面结构"翻译成"业务数据"。</li>
 * </ul>
 *
 * <p>把站点差异收敛在适配器内，业务代码只依赖本接口；换站点只换实现，不碰采集引擎。</p>
 */
public interface SiteAdapter {

    /**
     * 站点标识，例如 demo-mall / site-a。
     */
    String siteId();

    /**
     * 站点名称。
     */
    String siteName();

    /**
     * 搜索：把关键词翻译为该站点的 URL 与选择器，返回统一结构的商品列表。
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @return 统一字段的商品列表
     */
    List<ProductItem> search(String keyword, int pageNo);

    /**
     * 采集商品详情。
     *
     * @param url 商品详情页地址
     * @return 商品详情
     */
    ProductItem detail(String url);

    /**
     * 抓取页面快照，用于调试选择器或排查页面结构变化。
     *
     * @param url 目标地址
     * @return 快照
     */
    PageSnapshot snapshot(String url);

    /**
     * 统一商品模型：屏蔽各站点字段名差异。
     */
    class ProductItem {
        private String siteId;
        private String title;
        private String price;
        private String url;
        private String image;
        private Map<String, String> extra;

        public String getSiteId() { return siteId; }
        public void setSiteId(String siteId) { this.siteId = siteId; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getPrice() { return price; }
        public void setPrice(String price) { this.price = price; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
        public Map<String, String> getExtra() { return extra; }
        public void setExtra(Map<String, String> extra) { this.extra = extra; }

        @Override
        public String toString() {
            return "ProductItem{" +
                    "siteId='" + siteId + '\'' +
                    ", title='" + title + '\'' +
                    ", price='" + price + '\'' +
                    ", url='" + url + '\'' +
                    '}';
        }
    }
}
