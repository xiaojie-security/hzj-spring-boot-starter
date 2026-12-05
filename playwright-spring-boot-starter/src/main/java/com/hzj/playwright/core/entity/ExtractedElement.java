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
     * 常用属性（id / class / href / title / name / type / value 等）。
     * 凭据字段的 value 永远不会被采集。
     */
    @Builder.Default
    private Map<String, String> attributes = new LinkedHashMap<>();
}
