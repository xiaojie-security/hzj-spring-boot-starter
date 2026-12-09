package com.hzj.playwright.core.pagination;

import com.hzj.playwright.core.page.PlaywrightPage;

/**
 * 翻页动作：把页面移动到目标页。
 *
 * <p>为什么需要它：分页不等于改 URL。有些站点的列表是<b>纯前端状态</b>——
 * URL 上的页码只是显示用的装饰，直接打开或导航到第 N 页会被前端重置回第 1 页，
 * 只有站内的翻页控件才真正换数据。这类站点必须把「翻页」当成一个动作来执行，
 * 而不是当成一个地址。</p>
 *
 * <p>默认实现 {@link #navigate()} 就是最朴素的做法（{@code page.open(url)}），
 * 对绝大多数站点够用；需要模拟点击的站点自行实现本接口。</p>
 */
@FunctionalInterface
public interface PageTurner {

    /**
     * 把页面移动到目标页。
     *
     * @param page   分页过程复用的页面
     * @param pageNo 目标页码，从 1 开始
     * @param url    目标页地址，由 {@code urlAt} 生成；点击翻页的实现可以只用它做兜底
     * @return {@code false} 表示已经没有下一页（正常结束，不是失败）
     */
    boolean goTo(PlaywrightPage page, int pageNo, String url);

    /**
     * 默认翻页方式：直接打开目标页地址。
     *
     * @return 永远返回 true（地址翻页没有「没有下一页」的概念）
     */
    static PageTurner navigate() {
        return (page, pageNo, url) -> {
            page.open(url);
            return true;
        };
    }
}
