package com.ecommerce.data.domain.vo;

import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import lombok.Builder;
import lombok.Data;

/**
 * 商品详情采集结果。
 */
@Data
@Builder
public class DetailVO {

    /**
     * 商品详情；极端情况下为空表示页面结构与预期不符。
     */
    private TaobaoDetail detail;

    /**
     * 导出结果，未开启导出时为 {@code null}。
     */
    private ExportVO export;
}
