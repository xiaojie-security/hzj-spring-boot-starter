package com.hzj.playwright.core.pagination;

import com.hzj.playwright.core.page.PlaywrightPage;

import java.util.List;

/**
 * 单页采集器：只负责「这一页怎么采」，翻页由框架做。
 *
 * <p>分页的机械部分（导航、页间隔、单页重试、停止判定、通知）都在
 * {@link PaginationSupport}；站点知识（选择器、字段映射）留在平台适配层。</p>
 *
 * @param <T> 单条数据模型
 */
@FunctionalInterface
public interface PageCollector<T> {

    /**
     * 采集当前页数据。
     *
     * <p>实现方可以在这里做选择器等待、人机校验断言等页面级操作；
     * 抛出的运行时异常会被当作「本页失败」，按分页选项里的重试预算处理。</p>
     *
     * @param page   已经导航到本页的页面封装
     * @param pageNo 当前页码，从 {@code startPage} 开始
     * @return 本页数据，返回 null 或空列表都按 0 条处理
     */
    List<T> collect(PlaywrightPage page, int pageNo);
}
