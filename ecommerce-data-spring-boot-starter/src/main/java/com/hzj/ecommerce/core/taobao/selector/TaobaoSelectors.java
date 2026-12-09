package com.hzj.ecommerce.core.taobao.selector;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 淘宝站点知识：URL 模板、选择器、验证码特征。
 *
 * <p>这些值全部来自页面结构，随淘宝改版而变化，因此集中在一个可替换的配置对象里，
 * 而不是散落在适配器代码中。业务侧可以在启动时 {@code new TaobaoSelectors()} 后
 * 用 setter 覆盖任意一项，再传给 {@code TaobaoSiteAdapter}，无需改代码发版。</p>
 *
 * <p><b>默认值需要在真实页面上校准：</b>淘宝列表页与详情页结构变动频繁，
 * 首次接入建议先用 {@code snapshot(url)} 或 {@code extract(url, itemSelector)}
 * 确认选择器命中，再正式跑采集。</p>
 */
@Data
public class TaobaoSelectors {

    /**
     * 搜索地址模板。占位符：{@code {keyword}} 已 URL 编码的关键词，
     * {@code {offset}} 偏移量（= (页码 - 1) × pageSize），{@code {page}} 页码。
     *
     * <p><b>为什么默认带 {@code page} 而不是 {@code s}</b>：新版搜索页是老式
     * {@code s=44} 迁移过来的地址，带 {@code s} 会被前端忽略并重置回第 1 页；
     * 而 {@code page=2} 至少是前端自己写进地址里的形态，配合
     * {@link PageTurnMode#CLICK} 时可以作为「当前停在第几页」的旁证。</p>
     */
    private String searchUrlTemplate =
            "https://s.taobao.com/search?q={keyword}&page={page}&search_type=item&tab=all&ie=utf8";

    /**
     * 每页商品数。仅用于填充 {@code {offset}} 占位符。
     *
     * <p>新版搜索页是老式 {@code s} 迁移过来的形态，点击翻页时用不到偏移量；
     * 实测一页 47 张卡片（48 个位置里有一个是广告位）。</p>
     */
    private int pageSize = 48;

    /**
     * 翻页方式，默认点击站内「下一页」。
     *
     * @see PageTurnMode
     */
    private PageTurnMode pageTurnMode = PageTurnMode.CLICK;

    /**
     * 「下一页」按钮选择器。
     *
     * <p>淘宝用 fusion（next-）组件，翻页器是 {@code button.next-next}，末页时
     * 按钮带 {@code disabled} 或 {@code next-btn-disabled}；{@code aria-label} 里
     * 还会写明「下一页，当前第 N 页」，可用于校验点击是否生效。</p>
     */
    private String nextPageSelector = "button.next-next, button[aria-label*=\"下一页\"]";

    /**
     * 点击下一页后等待列表换新的上限（毫秒）。
     *
     * <p>淘宝列表是异步渲染，点完按钮到新卡片出现之间没有可靠的事件可等，
     * 只能轮询首条商品的 itemId 是否变化。超过这个时间还不变，就认为翻页失败，
     * 交给分页骨架的重试预算处理。</p>
     */
    private long nextPageWaitMillis = 15000;

    /**
     * 商品列表项选择器。
     *
     * <p>当前淘宝搜索页（2026 版）用 CSS Modules 哈希类名，商品卡片外层是
     * {@code <a class="doubleCardWrapperAdapt--xxxx">}。哈希后缀随发版变化，
     * 用 {@code [class*=前缀--]} 属性匹配保持稳定；同时保留老版
     * {@code .items .item} 以便回退到旧页面结构。</p>
     */
    private String itemSelector = "[class*=doubleCardWrapperAdapt--], .items .item, #content_items .item";

    /**
     * 列表卡片内的子字段选择器（相对卡片节点）。
     *
     * <p>新版卡片不再挂 {@code data-nid / data-price} 等属性，标题、价格、销量、
     * 店铺、图片都放在子节点里。这里用前缀匹配哈希类名，由
     * {@code PlaywrightPage.extractNested} 在每张卡片内部逐字段取值；
     * 业务侧可在页面上核对后覆盖任意一项。</p>
     */
    private java.util.Map<String, String> cardFieldSelectors = new java.util.LinkedHashMap<>(java.util.Map.of(
            "title", "[class*=title--]",
            "priceInt", "[class*=priceInt--]",
            "priceFloat", "[class*=priceFloat--]",
            "sales", "[class*=realSales--]",
            "location", "[class*=procity--]",
            "shop", "[class*=shopName--]",
            "image", "img[class*=mainPic--]",
            "badge", "[class*=subIconWrapper--]"));

    /**
     * 等待列表项出现的超时（毫秒）。等不到视为「空页」继续翻页，避免用全局 30 秒超时卡住整轮。
     */
    private double itemWaitMillis = 8000;

    /**
     * 是否等待列表项出现。页面靠纯 JS 渲染且首屏慢时可调大 {@link #itemWaitMillis}。
     */
    private boolean waitForItems = true;

    /**
     * 「没有找到相关宝贝」这类空结果标记选择器。
     *
     * <p>用于区分「真的没有结果」和「选择器失效」：两者都是 0 条，但后者必须报错，
     * 否则分页会被误判为正常结束，静默丢数据。</p>
     */
    private String emptyResultSelector = ".search-noresult, .no-result, .noresult, .search-no-result";

    /**
     * 详情页标题选择器。
     *
     * <p>新版详情页（2026）没有 h1，标题在 {@code <span class="mainTitle--哈希" title="完整标题">}。
     * 用前缀匹配哈希类名，innerText 与 title 属性均为完整标题，由适配器现有的
     * {@code firstText()} 取值；同时保留老版选择器兜底。</p>
     */
    private String detailTitleSelector = "[class*=mainTitle--], .tb-main-title, h1[data-title], h1";

    /**
     * 详情页价格选择器。
     *
     * <p>新版是 {@code <div class="highlightPrice--哈希">￥6999起</div>}，价格文案形如
     * {@code ￥6999起}，由 {@code parsePrice} 提取首个数字；老版 .tm-price / .tb-rmb-num 兜底。</p>
     */
    private String detailPriceSelector = "[class*=highlightPrice--], .tm-price, .tb-rmb-num";

    /**
     * 详情页店铺名选择器。
     *
     * <p>新版店铺名在 {@code <span class="shopName--哈希">华为官方旗舰店</span>}，
     * 老版 .tb-shop-name / .slogo-shopname 兜底。</p>
     */
    private String detailShopSelector = "[class*=shopName--], .tb-shop-name a, .slogo-shopname, .shop-name-link";

    /**
     * 详情页主图选择器。
     *
     * <p>新版主图是 {@code <img class="mainPic--哈希" src="...">}（在大图区域 mainPicWrap 内）；
     * 老版 #J_ImgBooth / .tb-booth img 兜底。</p>
     */
    private String detailImageSelector = "img[class*=mainPic--], #J_ImgBooth, .tb-booth img, .main-img img";

    /**
     * 图文详情页的加载超时（毫秒）。
     *
     * <p>比普通页面给得宽：描述页图片多、常走 CDN，跨公网隧道下容易超过默认 30 秒。</p>
     */
    private double descTimeoutMillis = 45000;

    /**
     * 图文详情页打开后额外等待的渲染时间（毫秒）。
     *
     * <p>描述页的图片是懒加载的，导航完成时 {@code img} 往往还没插入；
     * 实测等 6 秒能拿到 60+ 张，等太短会只拿到首屏几张。宁可多等，也不要拿到残缺图集。</p>
     */
    private long descRenderMillis = 6000;

    /**
     * 点开「参数信息」页签后等待表格渲染的时间（毫秒）。
     *
     * <p>页签是点开后才去拉数据的，点击返回时 DOM 里还只有骨架；等太短会读到空表，
     * 表现和「这个商品没参数」完全一样，很难发现。</p>
     */
    private long paramTabWaitMillis = 1200;

    /**
     * 评价区每次滚动后额外等待加载的时间（毫秒）。
     *
     * <p>滚动加载的实际等待由 {@code extract-reviews.js} 内部的 PAUSE 控制，
     * 这里是脚本跑完后的兜底等待，留给「最后一屏图片/头像还在加载」的情况。</p>
     */
    private long reviewWaitMillis = 800;

    /**
     * 是否在采集评价前先点开「用户评价」页签（毫秒级操作，默认 true）。
     *
     * <p>有些入口进详情页时评价区是折叠的，不点开则 DOM 里只有标题没有列表。</p>
     */
    private boolean openReviewTab = true;

    /**
     * 人机校验（滑块 / 风控弹窗）容器选择器，命中任意一个即判定为人机校验。
     *
     * <p>淘宝有两代风控弹层：老的 nc 滑块（{@code #nc_1_wrapper} / {@code .nc-container}）与
     * 新的 baxia 弹窗（{@code #baxia-dialog}）。两者都可能以 iframe 形式出现，
     * 因此这里同时保留 iframe 选择器；跨 frame 的文案判定由
     * {@code HumanVerificationDetector} 负责。</p>
     *
     * <p>Starter 的内置检测器不再携带任何站点选择器，这一组是淘宝自己的站点知识。</p>
     */
    private List<String> humanVerificationSelectors = new ArrayList<>(List.of(
            "#baxia-dialog",
            ".baxia-dialog",
            "#baxia-dialog-content",
            "iframe[src*=\"punish\"]",
            "iframe[src*=\"_____tmd_____\"]",
            "#nc_1_wrapper",
            ".nc-container",
            ".nc_scale",
            "#nocaptcha"));

    /**
     * 验证码选择器：输入框、验证码图片与淘宝特有的 {@code #J_CheckCode}。
     *
     * <p>通用命名（{@code img[src*="captcha"]} 等）在这里显式列出，而不是依赖 Starter
     * 的默认列表——站点换了检测器参数是替换而非追加，显式写出来才不会因为默认值调整而漏判。</p>
     */
    private List<String> captchaSelectors = new ArrayList<>(List.of(
            "#J_CheckCode",
            "#captcha",
            "input[name*=\"captcha\"]",
            "input[id*=\"captcha\"]",
            "img[src*=\"captcha\"]",
            "img[src*=\"verifycode\"]",
            "img[src*=\"checkcode\"]",
            ".verify-code",
            "[class*=\"captcha\"]"));

    /**
     * 验证码 URL 特征（大小写不敏感的包含匹配）。
     *
     * <p>{@code _____tmd_____} 是阿里风控 punish 页的固定路径片段，
     * 出现它基本可以断定被拦到二次验证；同时用于匹配子 frame 地址与 iframe src。</p>
     */
    private List<String> captchaUrlPatterns = new ArrayList<>(List.of(
            "_____tmd_____",
            "punish",
            "x5sec",
            "sec.taobao.com",
            "captcha"));

    /**
     * 默认配置。
     *
     * @return 带默认值的选择器配置
     */
    public static TaobaoSelectors defaults() {
        return new TaobaoSelectors();
    }
}
