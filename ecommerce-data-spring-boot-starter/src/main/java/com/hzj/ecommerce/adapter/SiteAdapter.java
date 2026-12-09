package com.hzj.ecommerce.adapter;

import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductPage;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.service.PlaywrightService;

import java.util.List;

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
     * <p>不带任务选项的写法，等价于 {@code search(keyword, pageNo, null)}：
     * 走启动期静态配置里的浏览器，失败即抛出。</p>
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @return 统一字段的商品列表
     */
    default List<ProductItem> search(String keyword, int pageNo) {
        return search(keyword, pageNo, null);
    }

    /**
     * 搜索一页，按任务选项选址与处理失败。
     *
     * <p><b>为什么是抽象方法而不是带默认实现</b>：任务选项里带着 {@code cdpEndpoint}，
     * 决定这次采集接管哪台客户机。若给一个「忽略选项、照旧执行」的默认实现，
     * 传了端点却连到静态配置的另一个浏览器（甚至是本机新开的无头浏览器）也不会报错，
     * 只会采到错的数据 —— 这种静默降级比编译期报错代价高得多。所以强制实现方处理。</p>
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @param options 任务选项，可为空（为空等价于走静态配置、失败即抛出）
     * @return 统一字段的商品列表
     */
    List<ProductItem> search(String keyword, int pageNo, PlaywrightTaskOptions options);

    /**
     * 搜索一页，连关键词 / 页码 / 抓取时间一起返回。
     *
     * <p>等价于 {@code searchPage(keyword, pageNo, null)}。</p>
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @return 单页结果，items 永不为 null
     */
    default ProductPage searchPage(String keyword, int pageNo) {
        return searchPage(keyword, pageNo, null);
    }

    /**
     * 搜索一页并带上任务选项，站点需要额外上下文（比如是否命中风控、结果总数）时可以覆写。
     *
     * <p>默认实现包一层 {@link #search(String, int, PlaywrightTaskOptions)}，
     * 端点与失败策略随选项一起生效。</p>
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @param options 任务选项，可为空
     * @return 单页结果，items 永不为 null
     */
    default ProductPage searchPage(String keyword, int pageNo, PlaywrightTaskOptions options) {
        return ProductPage.of(siteId(), siteName(), keyword, pageNo,
                search(keyword, pageNo, options));
    }

    /**
     * 采集商品详情，不带任务选项：走静态配置、失败即抛出。
     *
     * @param url 商品详情页地址
     * @return 商品详情
     */
    default ProductDetail detail(String url) {
        return detail(url, null);
    }

    /**
     * 采集商品详情，按任务选项选址与处理失败。
     *
     * <p>抽象而非默认实现的原因同 {@link #search(String, int, PlaywrightTaskOptions)}：
     * 端点必须真的被用上。</p>
     *
     * @param url     商品详情页地址
     * @param options 任务选项，可为空
     * @return 商品详情
     */
    ProductDetail detail(String url, PlaywrightTaskOptions options);

    /**
     * 分页采集：从 {@code startPage} 抓到 {@code endPage}，失败时返回断点而不是抛异常。
     *
     * <p>结果里带 {@code lastSuccessPage} / {@code nextStartPage()} / {@code completed}，
     * 中途被打断时把 {@code nextStartPage()} 写回下一次的 {@code startPage} 即可续采，
     * 前面已采到的数据不会丢。</p>
     *
     * @param keyword 搜索关键词
     * @param options 分页选项（起止页、页间隔、失败策略），为空时按只采第 1 页处理
     * @return 采集结果与断点信息
     */
    PaginationResult<ProductItem> searchPages(String keyword, PlaywrightPageTaskOptions options);

    /**
     * 分页采集的便捷写法：只给起止页码，其余选项取默认值。
     *
     * @param keyword   搜索关键词
     * @param startPage 起始页（含）
     * @param endPage   最终页（含）
     * @return 采集结果与断点信息
     */
    default PaginationResult<ProductItem> searchPages(String keyword, int startPage, int endPage) {
        return searchPages(keyword, PlaywrightPageTaskOptions.of(startPage, endPage));
    }

    /**
     * 抓取页面快照，用于调试选择器或排查页面结构变化。
     *
     * @param url 目标地址
     * @return 快照
     */
    PageSnapshot snapshot(String url);
}
