package com.hzj.ecommerce.adapter;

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
 * <h2>为什么返回值是 {@code Object} / 通配符，而不是统一模型</h2>
 * <p>每个站点的字段口径本来就不同：淘宝列表卡片给的是「300+人付款」「广东 广州」，
 * 京东给的是评价数与自营标。以前用一个 {@code ProductItem} 兜住所有站点，结果是
 * 要么丢字段、要么为某个平台加一堆别人用不上的空字段，导出表里一半列是空的。</p>
 *
 * <p>现在模型归各站点自己（淘宝在 {@code com.hzj.ecommerce.core.taobao.entity}），
 * 接口只承诺<b>形状</b>：列表是一串对象、详情是一个对象、分页带断点。三参数泛型
 * （{@code SiteAdapter<ITEM, DETAIL, AGG>}）在这里不划算 —— 它会把每个新站点都变成
 * 一次泛型声明 + 一堆通配符，而调用方实际持有的几乎总是<b>具体适配器</b>
 * （{@code TaobaoSiteAdapter}），拿到的本来就是强类型。</p>
 *
 * <p>实现方用协变返回即可保持对外强类型：{@code List<TaobaoItem>} 覆盖 {@code List<?>}、
 * {@code TaobaoDetail} 覆盖 {@code Object}、{@code PaginationResult<TaobaoItem>} 覆盖
 * {@code PaginationResult<?>}。只有在按接口类型持有适配器时才需要强转，那本来就是
 * 「我不关心是哪个站点」的语义。</p>
 */
public interface SiteAdapter {

    /**
     * 站点标识，例如 {@code taobao}。
     */
    String siteId();

    /**
     * 站点名称，例如 {@code 淘宝}。
     */
    String siteName();

    /**
     * 搜索一页。
     *
     * <p><b>为什么是抽象方法而不是带默认实现</b>：任务选项里带着 {@code cdp} 配置，
     * 决定这次采集接管哪台客户机。若给一个「忽略选项、照旧执行」的默认实现，
     * 传了端点却连到静态配置的另一个浏览器也不会报错，只会采到错的数据 ——
     * 这种静默降级比编译期报错代价高得多。所以强制实现方处理。</p>
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @param options 任务选项，可为空（为空等价于走静态配置、失败即抛出）
     * @return 该站点自己的列表项模型
     */
    List<?> search(String keyword, int pageNo, PlaywrightTaskOptions options);

    /**
     * 搜索一页，不带任务选项：走静态配置、失败即抛出。
     *
     * @param keyword 搜索关键词
     * @param pageNo  页码，从 1 开始
     * @return 列表项模型集合
     */
    default List<?> search(String keyword, int pageNo) {
        return search(keyword, pageNo, null);
    }

    /**
     * 采集商品详情，按任务选项选址与处理失败。
     *
     * <p>抽象而非默认实现的原因同 {@link #search(String, int, PlaywrightTaskOptions)}：端点必须真的被用上。</p>
     *
     * @param url     商品详情页地址
     * @param options 任务选项，可为空
     * @return 该站点自己的详情模型
     */
    Object detail(String url, PlaywrightTaskOptions options);

    /**
     * 采集商品详情，不带任务选项。
     *
     * @param url 商品详情页地址
     * @return 详情模型
     */
    default Object detail(String url) {
        return detail(url, null);
    }

    /**
     * 分页采集：从 {@code startPage} 抓到 {@code endPage}，失败时返回断点而不是抛异常。
     *
     * <p>结果里带 {@code lastSuccessPage} / {@code nextStartPage()} / {@code completed}，
     * 中途被打断时把 {@code nextStartPage()} 写回下一次的 {@code startPage} 即可续采。</p>
     *
     * @param keyword 搜索关键词
     * @param options 分页选项（起止页、页间隔、失败策略），为空时按只采第 1 页处理
     * @return 采集结果与断点信息，元素类型由实现决定
     */
    PaginationResult<?> searchPages(String keyword, PlaywrightPageTaskOptions options);

    /**
     * 分页采集的便捷写法：只给起止页码，其余选项取默认值。
     *
     * @param keyword   搜索关键词
     * @param startPage 起始页（含）
     * @param endPage   最终页（含）
     * @return 采集结果与断点信息
     */
    default PaginationResult<?> searchPages(String keyword, int startPage, int endPage) {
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
