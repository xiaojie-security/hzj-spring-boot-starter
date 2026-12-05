package com.hzj.playwright.provider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 代理配置，启动期与运行时配置共用。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProxyConfig {

    /**
     * 代理地址，例如 http://127.0.0.1:7890。
     */
    private String server;

    /**
     * 代理用户名。
     */
    private String username;

    /**
     * 代理密码。
     */
    private String password;

    /**
     * 不走代理的地址列表，逗号分隔。
     */
    private String bypass;
}
