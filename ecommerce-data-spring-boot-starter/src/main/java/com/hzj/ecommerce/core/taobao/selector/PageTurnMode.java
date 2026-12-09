package com.hzj.ecommerce.core.taobao.selector;

/**
 * 翻页方式。
 *
 * <p>淘宝新版搜索页把分页状态放在前端内存里：URL 上的 {@code page} 只是显示用的装饰，
 * 直接打开或导航到第 N 页会被前端重置回第 1 页（实测 47 条里 46 条与第 1 页重复），
 * 翻页后刷新页面同样会回到第 1 页。所以默认走 {@link #CLICK}。</p>
 *
 * <p>{@link #NAVIGATE} 保留给「淘宝改回服务端分页」或需要复用本适配器访问旧页面结构的情况。</p>
 */
public enum PageTurnMode {

    /**
     * 直接打开第 N 页的地址。适用于服务端分页的站点结构。
     */
    NAVIGATE,

    /**
     * 打开第 1 页后，滚动到底并点击「下一页」，等列表换新。模拟真人行为。
     */
    CLICK
}
