package com.hzj.ecommerce.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 列表项 + 详情页的组合结果：分页采列表、逐项补详情时，一条商品对应一个本对象。
 *
 * <p><b>为什么不把 detail 挂到 {@link ProductItem} 上</b>：{@code ProductItem} 是跨平台统一模型，
 * 详情（{@code ProductDetail}）与小节字段大面积重叠（价格、店铺、标签、图片），
 * 塞进去会让统一模型长出站点专属结构，导出表也会翻倍变宽。
 * 用一层包装把「列表数据」与「详情数据」分开，两个模型都不用动。</p>
 *
 * <p><b>为什么不直接返回 {@code PaginationResult<ProductDetail>}</b>：详情里有列表没有的字段，
 * 但列表里的 {@code pageNo}（这条来自第几页）在详情侧没有对应字段，丢了就没法回溯分页；
 * 而且详情可能采失败——失败时列表数据仍然有效，需要两者同时返回。</p>
 *
 * <p>一条记录的三种状态：</p>
 * <ul>
 *     <li>{@code detail != null}：详情采集成功；</li>
 *     <li>{@code detail == null && detailError == null}：本次没采详情（额度用完 / 没有详情地址）；</li>
 *     <li>{@code detailError != null}：尝试过但失败，原因保留在字段里，不影响其它条目。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductWithDetail {

    /**
     * 列表页采到的商品（永不为 null）。
     */
    private ProductItem item;

    /**
     * 详情页采集结果，未采集或失败时为 null。
     */
    private ProductDetail detail;

    /**
     * 详情采集失败原因，未失败时为 null。
     *
     * <p>命中人机校验时以 {@code challenge: } 开头，便于调用方批量筛出「需要人工处理后补采」的条目。</p>
     */
    private String detailError;

    /**
     * 详情采集耗时（毫秒），未尝试采集时为 null。
     */
    private Long detailCostMillis;

    /**
     * 只带列表数据构造，详情留空。
     *
     * @param item 列表项
     */
    public ProductWithDetail(ProductItem item) {
        this.item = item;
    }

    /**
     * 是否采到了详情。
     *
     * @return true 表示 detail 可用
     */
    public boolean hasDetail() {
        return detail != null;
    }

    /**
     * 是否尝试过采详情但失败。
     *
     * @return true 表示 detailError 非空
     */
    public boolean detailFailed() {
        return detailError != null;
    }

    /**
     * 失败是否由人机校验引起，这类条目建议人工解开后按 itemId 补采。
     *
     * @return true 表示需要人工介入
     */
    public boolean needsHuman() {
        return detailError != null && detailError.startsWith("challenge:");
    }

    /**
     * 失败是否由登录态失效引起，这类条目需要先更新 storageState 再补采。
     *
     * @return true 表示需要重新登录
     */
    public boolean needsLogin() {
        return detailError != null && detailError.startsWith("login-required:");
    }

    /**
     * 商品标识，优先详情侧（详情会跟随后续规格跳转），其次列表侧。
     *
     * @return 商品 ID，可能为 null
     */
    public String itemId() {
        if (detail != null && detail.getItemId() != null) {
            return detail.getItemId();
        }
        return item == null ? null : item.getItemId();
    }
}
