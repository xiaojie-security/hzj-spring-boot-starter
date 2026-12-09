package com.hzj.ecommerce.core.taobao.detail;

import com.hzj.playwright.utils.LoadJavaScriptUtils;

/**
 * 详情页采集用的 JavaScript 脚本常量。
 *
 * <p>脚本正文放在 {@code src/main/resources/script/taobao/detail/} 下，这里只声明路径常量：
 * 内联字符串块没有语法高亮、无法被 IDE / ESLint 检查，改一个引号就要重新数转义
 * （本类原来的正则里有 {@code \\\\s} 这类四重转义），迁移到独立文件后这些坑全部消失。</p>
 *
 * <p>脚本只负责<b>把数据从页面里取出来</b>，一律返回 JSON 字符串，
 * 由 {@link TaobaoDetailParser} 在 Java 侧解析。这样做的原因是可测试性：
 * 映射规则（哪个字段叫什么、怎么拼规格、怎么解析「3万+」）全部落在 Java 里，
 * 可以脱离浏览器写单测；JS 只剩下「定位节点 + 序列化」这点不可避免的浏览器依赖。</p>
 *
 * <p><b>为什么优先扒内嵌数据而不是 DOM：</b>详情页的类名是 CSS Modules 哈希
 * （{@code skuItem--Z2AJB9Ew}），淘宝每次发版都会变；而首屏数据是服务端渲染的
 * 一份 JSON，字段名稳定、还带 DOM 上没有的价格库存对应关系。DOM 只在两处仍然必要：
 * 参数信息表（未放进 JSON）与评价数量的兜底。</p>
 */
public final class TaobaoDetailScripts {

    /**
     * 本模块脚本的 classpath 目录，末尾保留 '/'。
     */
    private static final String SCRIPT_DIR = "script/taobao/detail/";

    /**
     * 抽出详情页首屏内嵌数据（ICES 数据），返回整段 JSON 字符串。
     *
     * <p>用花括号配平而不是正则：这段数据形如
     * {@code !(function () {var a = window.__ICE_APP_CONTEXT__ || {};var b = {"appData":null,...}}
     * ，没有固定变量名可读，且内部含大量转义引号与嵌套对象，任何正则都会截错。</p>
     *
     * <p>返回 {@code null} 表示页面没有这段数据（例如老版详情页或被风控拦到中间页），
     * 调用方应回落到纯 DOM 采集。</p>
     */
    public static final String EXTRACT_DATA = LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "extract-data.js");

    /**
     * 采集「参数信息」表，返回 {@code [[参数名, 参数值], ...]} 的 JSON。
     *
     * <p>两类节点的语义是相反的：{@code generalParamsInfoItem--}（完整参数表）大号字是
     * 参数名、小字是值；{@code emphasisParamsInfoItem--}（顶部核心参数）大号字是值、
     * 小字才是名。当成同一种结构处理会让核心参数的键值整体颠倒，
     * 因此脚本里分开取、统一成「名在前」再返回。</p>
     *
     * <p>老版页面（{@code .attributes-list li}）的「名：值」写在同一个文本节点里，
     * 按冒号切分兜底。</p>
     */
    public static final String EXTRACT_PARAMS = LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "extract-params.js");

    /**
     * 采集「用户评价」头部的数量与好评率，返回 {@code {countText, favorableRate}} 的 JSON。
     *
     * <p>只在内嵌数据里拿不到 {@code rateVO} 时才用，属于兜底：文本口径随文案改版会变，
     * 因此只做宽松匹配，拿不到就返回 null，不猜。</p>
     */
    public static final String EXTRACT_REVIEW_HEAD =
            LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "extract-review-head.js");

    /**
     * 采集图文详情页的图片地址，返回字符串数组的 JSON。
     *
     * <p>在<b>独立的描述页</b>（{@code item.pcADescUrl}）里执行，不是在详情主页：
     * 描述页是一个独立应用，图片由 JS 渲染出来，需要先打开再等一会儿。</p>
     *
     * <p><b>必须优先读 {@code data-src}，不能只读 {@code src}</b>：实测 62 个 {@code img} 里，
     * 只有 5 个的 {@code src} 是真图，其余 57 个是 {@code //g.alicdn.com/s.gif}（站内占位图），
     * 真实地址在 {@code data-src} 上。只读 {@code src} 会得到「62 个元素、去重后 6 张」的结果
     * ——看着成功，实际丢了 90% 的图。同样不能用 {@code naturalWidth} 判有效：
     * 懒加载的图 {@code naturalWidth} 为 0，会被全部丢掉。</p>
     */
    public static final String EXTRACT_DESC_IMAGES =
            LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "extract-desc-images.js");

    /**
     * 采集「用户评价」页签的评价正文，返回 {@code [{nick,date,content,spec,likes}]} 的 JSON。
     *
     * <p>这是一个 <b>async</b> 脚本：评价是滚动加载的，脚本内部自己滚动、等待、再收集，
     * 直到够数或滚到底。放在一次 evaluate 里跑完，比 Java 侧来回调用省 N 次往返。</p>
     *
     * <p>条数上限写在脚本里的 {@value #REVIEW_LIMIT_PLACEHOLDER} 占位符上，
     * 调用前由 Java 侧替换成具体数字 —— {@code page.evaluate(String)} 不接受入参，
     * 用占位符替换比塞全局变量干净，也便于单测里直接断言替换结果。</p>
     */
    public static final String EXTRACT_REVIEWS = LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "extract-reviews.js");

    /**
     * 评价条数上限的占位符。
     */
    public static final String REVIEW_LIMIT_PLACEHOLDER = "__LIMIT__";

    /**
     * 点开「参数信息」页签，返回是否点到。
     *
     * <p>参数表在页签里，未展开时 DOM 里没有 {@code generalParamsInfoItem--} 节点，
     * 直接抽取会得到空表 —— 看起来像"这个商品没参数"，所以要先点一次。</p>
     */
    public static final String OPEN_PARAMS_TAB =
            LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "open-params-tab.js");

    /**
     * 点开「用户评价」页签，返回是否点到。
     *
     * <p>只在页面上<b>没有</b>评价列表节点时才点：默认页签就是用户评价，多此一点
     * 反而可能把已展开的区域收起来。</p>
     */
    public static final String OPEN_REVIEW_TAB =
            LoadJavaScriptUtils.classpathScript(SCRIPT_DIR + "open-review-tab.js");

    private TaobaoDetailScripts() {
    }
}
