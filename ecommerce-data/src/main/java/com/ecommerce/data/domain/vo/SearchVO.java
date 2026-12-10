package com.ecommerce.data.domain.vo;

import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 单页搜索结果。
 *
 * <p>带 {@code keyword} 与 {@code pageNo} 回显：一次采集请求可能被重试或续采，
 * 响应里没有这两个值，前端就没法确认「这一页到底是哪一页」。</p>
 */
@Data
@Builder
public class SearchVO {

    /**
     * 本次实际使用的关键词（已去首尾空白）。
     */
    private String keyword;

    /**
     * 本次采集的页码。
     */
    private int pageNo;

    /**
     * 本页条数。
     */
    private int total;

    /**
     * 列表项。
     */
    private List<TaobaoItem> items;

    /**
     * 导出结果，未开启导出时为 {@code null}。
     */
    private ExportVO export;
}
