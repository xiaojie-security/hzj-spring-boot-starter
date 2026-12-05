package com.hzj.playwright.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 按选择器抓取的元素数据。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractedElement {

    /**
     * 标签名。
     */
    private String tag;

    /**
     * 元素可见文本。
     */
    private String text;

    /**
     * 元素内部 HTML。
     */
    private String html;

    /**
     * 常用属性 + 结构化 {@code data-*} 属性。
     *
     * <p>固定采集 id / class / href / title / name / type / value / placeholder / src / alt；
     * 另外采集 {@code data-*}（电商列表页常把商品 ID、价格、销量放在这里），
     * 单个值超过 200 字符丢弃，单元素最多 30 个，名字疑似凭据的键
     * （token / csrf / secret / password / session / auth 等）不采集。</p>
     *
     * <p>无论哪种情况，密码字段的 value 永远不会被采集。</p>
     */
    @Builder.Default
    private Map<String, String> attributes = new LinkedHashMap<>();
}
