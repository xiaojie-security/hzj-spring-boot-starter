package com.hzj.playwright.provider.entity;

/**
 * 浏览器启动模式。
 *
 * <p>决定框架的浏览器生命周期策略：自行启动，还是接管用户已打开的浏览器。
 * 两种模式的参数分别放在 {@link LaunchConfig} 与 {@link CdpConfig}，互不混用。</p>
 */
public enum BrowserLaunchMode {

    /**
     * 普通模式：由 Starter 自行启动浏览器，参数见 {@link LaunchConfig}。
     */
    LAUNCH,

    /**
     * CDP 模式：接管用户已启动并登录的浏览器，参数见 {@link CdpConfig}。
     */
    CDP
}
