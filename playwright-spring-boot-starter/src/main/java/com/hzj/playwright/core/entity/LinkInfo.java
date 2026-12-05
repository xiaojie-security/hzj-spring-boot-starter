package com.hzj.playwright.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 页面链接信息。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LinkInfo {

    /**
     * 链接文本。
     */
    private String text;

    /**
     * 链接地址（已由浏览器解析为绝对地址）。
     */
    private String href;

    /**
     * title 属性，可为空。
     */
    private String title;
}
