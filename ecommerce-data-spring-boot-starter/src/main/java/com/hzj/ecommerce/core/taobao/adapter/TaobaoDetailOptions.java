package com.hzj.ecommerce.core.taobao.adapter;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 淘宝「列表 + 逐项详情」组合采集的详情配置。
 *
 * <p><b>为什么放在淘宝适配器包里</b>：这是 {@link TaobaoSiteAdapter#searchPagesWithDetail}
 * 的参数，属于淘宝侧的增强能力，不进 {@code SiteAdapter} 契约 —— 别家站点没有「列表页 + 详情页
 * 分两次导航」这种同构结构，硬塞进通用接口反而逼所有实现跟进。</p>
 *
 * <p><b>为什么要有这一组开关</b>：详情页是列表页之外的整次导航，淘宝实测 ≈9 秒/条，
 * 一页 44 条就是 6 分钟。批量补详情一旦没有闸门，一次请求能跑到几小时；
 * 中途撞上滑块或登录失效更是每条都要白等。所以默认值一律取「保守」：
 * 每页只补 {@value #DEFAULT_MAX_PER_PAGE} 条、不采图文详情、命中校验/登录即停、
 * 不额外重试。</p>
 *
 * <p>典型用法：</p>
 * <pre>{@code
 * // 默认：每页 10 条，够跑通链路
 * taobao.searchPagesWithDetail("耳机", options);
 *
 * // 全量 + 图文详情，容忍偶发失败重试一次
 * taobao.searchPagesWithDetail("耳机", options, TaobaoDetailOptions.builder()
 *         .maxPerPage(0)              // 0 = 本页不限
 *         .maxTotal(50)               // 但整轮最多 50 条
 *         .fetchDescImages(true)      // 单条 +6 秒
 *         .detailRetries(1)
 *         .build());
 * }</pre>
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class TaobaoDetailOptions {

    /**
     * 每页默认补采详情的条数上限。
     */
    public static final int DEFAULT_MAX_PER_PAGE = 10;

    /**
     * 每页最多补多少条详情，小于等于 0 表示本页不限。
     *
     * <p>与 {@link #maxTotal} 是两把锁：这一把管单页节奏，那一把管整轮总量。</p>
     */
    @Builder.Default
    private final int maxPerPage = DEFAULT_MAX_PER_PAGE;

    /**
     * 整个分页任务最多补多少条详情，小于等于 0 表示不限。
     *
     * <p>跨页累计，用来给「20 页 × 每页 10 条 = 200 条」兜一个总闸。</p>
     */
    @Builder.Default
    private final int maxTotal = 0;

    /**
     * 是否采集图文详情（描述页图片）。
     *
     * <p><b>批量采集默认关闭</b>：描述页要另开标签页并等渲染（{@code descRenderMillis} 默认 6 秒），
     * 单条耗时从 9 秒涨到 15 秒以上。单条 {@code detail()} 仍按站点 {@code fetchDescImages} 配置走，
     * 不受这里影响。</p>
     */
    @Builder.Default
    private final boolean fetchDescImages = false;

    /**
     * 命中人机校验后，是否停止本页剩余条目的详情采集。
     *
     * <p>默认 true。逐条采详情时每条都可能弹滑块，而人工等待是「每条等 90 秒」，
     * 一页 44 条能把一次请求拖到几小时。命中即停、把原因写进结果，
     * 人工解开后按 itemId 单独补采更可控。</p>
     */
    @Builder.Default
    private final boolean stopOnChallenge = true;

    /**
     * 命中登录失效后，是否停止本页剩余条目的详情采集。
     *
     * <p>默认 true。登录态失效时每条详情都会被重定向到登录页，
     * 继续跑只是把同样的失败重复 44 次、每条白等一次导航。停下并标记
     * {@code login-required}，由调用方更新 storageState 后重来。</p>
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
     * 默认配置：每页 10 条、不限总量、不采图文详情、命中校验/登录即停、不重试。
     *
     * @return 默认配置
     */
    public static TaobaoDetailOptions defaults() {
        return DEFAULTS;
    }

    /**
     * 只要详情条数上限的便捷写法，其余取默认值。
     *
     * @param maxPerPage 每页上限，0 表示不限
     * @return 详情配置
     */
    public static TaobaoDetailOptions perPage(int maxPerPage) {
        return DEFAULTS.toBuilder().maxPerPage(maxPerPage).build();
    }

    /**
     * 是否还有详情采集额度。
     *
     * @param filledInPage  本页已补条数
     * @param filledInTotal 整个任务已补条数
     * @return true 表示可以继续补
     */
    public boolean allowsMore(int filledInPage, int filledInTotal) {
        boolean pageQuota = maxPerPage <= 0 || filledInPage < maxPerPage;
        boolean totalQuota = maxTotal <= 0 || filledInTotal < maxTotal;
        return pageQuota && totalQuota;
    }

    /**
     * 单条详情最多尝试几次（首次 + 重试）。
     *
     * @return 尝试次数，最小为 1
     */
    public int maxAttemptsPerItem() {
        return Math.max(1, detailRetries + 1);
    }
}
