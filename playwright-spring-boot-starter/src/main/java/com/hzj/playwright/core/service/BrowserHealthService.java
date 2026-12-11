package com.hzj.playwright.core.service;

import com.hzj.playwright.core.entity.BrowserHealthInfo;

/**
 * 浏览器健康探测服务。
 *
 * <p>回答「当前要接管的浏览器起没起来、是哪一款」这一个问题。实现走 CDP 标准端点
 * {@code GET /json/version}，只读地探测，不建立 Playwright 长连接、不改变
 * {@code BrowserManager} 的会话状态，因此在采集任务运行时调用也安全。</p>
 *
 * <p>端点与鉴权头来自启动期配置 {@code PlaywrightStaticConfig.cdp}，不另设来源。</p>
 */
public interface BrowserHealthService {

    /**
     * 按当前启动期配置探测浏览器。
     *
     * <p>LAUNCH 模式下返回 {@code NOT_CDP_MODE}（非故障）；CDP 模式下请求配置的端点。</p>
     *
     * @return 探测结果，任何失败都以返回值表达，不抛异常
     */
    BrowserHealthInfo probe();
}
