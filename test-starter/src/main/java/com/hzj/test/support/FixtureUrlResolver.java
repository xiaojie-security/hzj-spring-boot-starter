package com.hzj.test.support;

import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 把 classpath: 前缀的示例地址解析为 Playwright 可识别的 file: URL。
 * 真实站点使用 http(s) 地址时，本组件原样返回。
 */
@Component
public class FixtureUrlResolver {

    private final ResourceLoader resourceLoader;

    public FixtureUrlResolver(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    public String resolve(String url) {
        if (url == null || !url.startsWith("classpath:")) {
            return url;
        }
        Resource resource = resourceLoader.getResource(url);
        try {
            return resource.getURL().toExternalForm();
        } catch (IOException e) {
            throw new IllegalStateException("无法解析示例地址: " + url, e);
        }
    }
}
