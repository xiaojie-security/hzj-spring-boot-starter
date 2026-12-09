package com.hzj.ecommerce.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 单页采集结果：一次搜索请求对应的一页商品，连同「这一页是怎么来的」一起返回。
 *
 * <p>为什么需要它：{@code search()} 只回 {@code List<ProductItem>}，关键词、页码、
 * 抓取时间、这一页是不是空的全都丢了。事后要回答「第 7 页为什么 0 条」只能翻日志。
 * 本类把这些上下文和数据放在一起，调用方一次拿到完整结果。</p>
 *
 * <p>与 {@code PaginationResult} 的分工：</p>
 * <ul>
 *     <li>{@code ProductPage} = <b>一页</b>的数据与上下文；</li>
 *     <li>{@code PaginationResult<ProductItem>} = <b>多页</b>汇总，外加断点续采凭据
 *         （{@code lastSuccessPage} / {@code nextStartPage()} / {@code completed}）。</li>
 * </ul>
 *
 * <p>本类只描述结果，不含翻页逻辑；翻页由 {@code PlaywrightService.paginate} 负责。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductPage {

    /**
     * 站点标识，如 {@code taobao}。
     */
    private String siteId;

    /**
     * 站点名称，仅用于展示与日志。
     */
    private String siteName;

    /**
     * 本次搜索关键词，原样保存未编码的输入。
     */
    private String keyword;

    /**
     * 页码，从 1 开始。
     */
    private Integer pageNo;

    /**
     * 本页商品；确实没有结果时为空列表，不会返回 null。
     */
    @Builder.Default
    private List<ProductItem> items = new ArrayList<>();

    /**
     * 采集时间（epoch 毫秒）。
     */
    private Long crawledAt;

    /**
     * 组装一页结果，并把 {@code null} 商品列表归一为空列表。
     *
     * @param siteId   站点标识
     * @param siteName 站点名称
     * @param keyword  搜索关键词
     * @param pageNo   页码
     * @param items    本页商品，可为 null
     * @return 单页结果
     */
    public static ProductPage of(String siteId, String siteName, String keyword,
                                 int pageNo, List<ProductItem> items) {
        return ProductPage.builder()
                .siteId(siteId)
                .siteName(siteName)
                .keyword(keyword)
                .pageNo(pageNo)
                .items(items == null ? new ArrayList<>() : new ArrayList<>(items))
                .crawledAt(System.currentTimeMillis())
                .build();
    }

    /**
     * 本页条数。
     *
     * @return 商品条数
     */
    public int size() {
        return items == null ? 0 : items.size();
    }

    /**
     * 本页是否没有商品。
     *
     * @return true 表示空页
     */
    public boolean isEmpty() {
        return size() == 0;
    }
}
