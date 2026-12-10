package com.hzj.ecommerce.core.taobao.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 淘宝「列表项 + 详情」的聚合结果：分页采列表、逐项补详情时，一条商品对应一个本对象。
 *
 * <p><b>为什么不把详情挂到 {@link TaobaoItem} 上</b>：两者字段大面积重叠（价格、店铺、标签、图片），
 * 合并后「这个价格是卡片上的还是详情页的」就永远说不清；而且详情可能采失败，
 * 失败时列表数据仍然有效，必须能分别判断。用一层包装把两段数据隔开。</p>
 *
 * <p>一条记录的三种状态：</p>
 * <ul>
 *     <li>{@code detail != null}：详情采集成功；</li>
 *     <li>{@code detail == null && detailError == null}：该条没有详情地址，跳过了；</li>
 *     <li>{@code detailError != null}：尝试过但失败，原因保留在字段里，不影响其它条目。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaobaoItemWithDetail {

    /**
     * 列表页采到的商品（永不为 null）。
     */
    private TaobaoItem item;

    /**
     * 详情页采集结果，未采集或失败时为 null。
     */
    private TaobaoDetail detail;

    /**
     * 详情采集失败原因，未失败时为 null。
     *
     * <p>前缀可直接分流：{@code challenge:} 需要人工解滑块后按 itemId 补采，
     * {@code login-required:} 需要更新登录态。</p>
     */
    private String detailError;

    /**
     * 详情采集耗时（毫秒），跳过时为 null。
     */
    private Long detailCostMillis;

    /**
     * 只带列表数据构造，详情留空。
     *
     * @param item 列表项
     */
    public TaobaoItemWithDetail(TaobaoItem item) {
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
     * 失败是否由人机校验引起。
     *
     * @return true 表示需要人工介入后按 itemId 补采
     */
    public boolean needsHuman() {
        return detailError != null && detailError.startsWith("challenge:");
    }

    /**
     * 失败是否由登录态失效引起。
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

    /**
     * 标题，优先详情侧，其次列表侧。
     *
     * @return 标题，可能为 null
     */
    public String title() {
        if (detail != null && detail.getTitle() != null) {
            return detail.getTitle();
        }
        return item == null ? null : item.getTitle();
    }
}
