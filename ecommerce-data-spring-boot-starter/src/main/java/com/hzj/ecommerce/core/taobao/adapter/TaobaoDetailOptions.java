package com.hzj.ecommerce.core.taobao.adapter;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 淘宝详情采集配置：决定<b>采详情页的哪些区域</b>。
 *
 * <p><b>为什么没有「采几条」的限额了</b>：{@link TaobaoSiteAdapter#searchPagesWithDetail}
 * 的语义就是「列表里每一个商品配一份详情」，一对一是它的定义，不是参数。
 * 限额其实是「只要前 N 条」的业务筛选，该由调用方拿到结果后自己截断 ——
 * 采一半再返回一半详情，看起来像成功，实际是静默丢数据。</p>
 *
 * <h2>三个区域开关，默认全关</h2>
 * <p>详情页可以分成「核心区」和三个扩展页签。核心区（标题、价格、店铺、规格、SKU、图集、
 * 视频）全部来自首屏内嵌 JSON，采与不采成本一样，所以没有开关；下面三块要额外动作，
 * 因此各有开关，且<b>默认全部关闭</b>，即只采核心区：</p>
 *
 * <table border="1">
 *     <caption>开关与代价</caption>
 *     <tr><th>开关</th><th>采什么</th><th>额外代价</th></tr>
 *     <tr><td>{@code fetchReviews}</td><td>评价总数、好评率、评价标签、评价正文（条数由
 *         {@code reviewLimit} 控制）</td><td>要滚动并等评价列表渲染，约 +2~4 秒</td></tr>
 *     <tr><td>{@code fetchParams}</td><td>参数信息页签（品牌、型号、操作系统…）</td>
 *         <td>页签未展开时要先点一次，约 +1~2 秒</td></tr>
 *     <tr><td>{@code fetchDescImages}</td><td>图文详情长图</td>
 *         <td>另开标签页并等懒加载，<b>固定 +6 秒以上</b></td></tr>
 * </table>
 *
 * <h2>仍然保留的失败策略</h2>
 * <p>命中滑块 / 登录失效是否停掉本页剩余条目、单条失败重试几次、两条之间的间隔 ——
 * 这些不是「采什么」，而是「出错怎么办」，与区域开关无关，继续留在本类。</p>
 *
 * <p>典型用法：</p>
 * <pre>{@code
 * // 默认：只要核心区
 * taobao.searchPagesWithDetail("洗碗海绵", options);
 *
 * // 加参数信息与 20 条评价，不采图文详情
 * taobao.searchPagesWithDetail("洗碗海绵", options, TaobaoDetailOptions.builder()
 *         .fetchParams(true)
 *         .fetchReviews(true)
 *         .reviewLimit(20)
 *         .build());
 * }</pre>
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class TaobaoDetailOptions {

    /**
     * 评价正文的默认条数：20 条够看出口碑走向，又不会让一次请求等太久。
     */
    public static final int DEFAULT_REVIEW_LIMIT = 20;

    /**
     * 是否采集用户评价。
     *
     * <p>包括评价总数、好评率、评价标签与评价正文 —— 它们在页面上同属「用户评价」区域，
     * 也只该由一个开关控制：只取总数不要正文、或只要标签不要总数，都是半块数据，
     * 用它算出来的指标没人敢信。</p>
     */
    @Builder.Default
    private final boolean fetchReviews = false;

    /**
     * 评价正文最多采几条，小于等于 0 表示不限（采到页面能滚出来的全部）。
     *
     * <p>只在 {@link #fetchReviews} 打开时生效。评价是滚动加载的，不限条数会一直往下滚，
     * 单条详情可能变成几十秒。</p>
     */
    @Builder.Default
    private final int reviewLimit = DEFAULT_REVIEW_LIMIT;

    /**
     * 是否采集参数信息页签（品牌、型号、操作系统、材质…）。
     *
     * <p>这块数据不在首屏 JSON 里，只能读页签的 DOM；页签未展开时需要先点一次。</p>
     */
    @Builder.Default
    private final boolean fetchParams = false;

    /**
     * 是否采集图文详情（描述页长图）。
     *
     * <p><b>最贵的一项</b>：要另开标签页加载 {@code item.pcADescUrl}（独立应用），
     * 再固定等 {@code descRenderMillis}（默认 6 秒）让懒加载的图写入 DOM。</p>
     */
    @Builder.Default
    private final boolean fetchDescImages = false;

    /**
     * 命中人机校验后，是否停止本页剩余条目的详情采集。
     *
     * <p>默认 true。人工等待是「每条等 90 秒」，一页 44 条能把一次请求拖到几小时。
     * 命中即停、把原因写进结果，人工解开后按 itemId 单独补采更可控。</p>
     */
    @Builder.Default
    private final boolean stopOnChallenge = true;

    /**
     * 命中登录失效后，是否停止本页剩余条目的详情采集。
     *
     * <p>默认 true。登录态失效时每条详情都会被重定向到登录页，继续跑只是把同样的失败
     * 重复 44 次。停下并标记 {@code login-required}，由调用方更新 storageState 后重来。</p>
     */
    @Builder.Default
    private final boolean stopOnLoginRequired = true;

    /**
     * 单条详情失败后的重试次数，0 表示不重试（默认）。
     *
     * <p>只对<b>非</b>人机校验、<b>非</b>登录失效的失败生效（如偶发 {@code ERR_ABORTED}、
     * 详情页瞬时白屏）——这两类重试没有意义，只会重复撞同一堵墙。</p>
     */
    @Builder.Default
    private final int detailRetries = 0;

    /**
     * 两条详情之间的间隔（毫秒），0 表示不等待。
     *
     * <p>淘宝对高频访问敏感，逐条连打更容易触发风控；需要放慢时调这里。</p>
     */
    @Builder.Default
    private final long intervalMillis = 0;

    private static final TaobaoDetailOptions DEFAULTS = TaobaoDetailOptions.builder().build();

    /**
     * 默认配置：只采核心区，三个扩展开关全关，命中校验/登录即停，不重试。
     *
     * @return 默认配置
     */
    public static TaobaoDetailOptions defaults() {
        return DEFAULTS;
    }

    /**
     * 打开全部三个扩展区域，其余取默认值。
     *
     * <p>方便验证链路是否都能跑通；正式批量采集不建议直接用，单条耗时会到 20 秒级。</p>
     *
     * @return 详情配置
     */
    public static TaobaoDetailOptions all() {
        return DEFAULTS.toBuilder()
                .fetchReviews(true)
                .fetchParams(true)
                .fetchDescImages(true)
                .build();
    }

    /**
     * 单条详情最多尝试几次（首次 + 重试）。
     *
     * @return 尝试次数，最小为 1
     */
    public int maxAttemptsPerItem() {
        return Math.max(1, detailRetries + 1);
    }

    /**
     * 是否需要为评价区做滚动加载。
     *
     * @return true 表示打开了评价采集且限定了条数或需要滚到底
     */
    public boolean needScroll() {
        return fetchReviews;
    }
}
