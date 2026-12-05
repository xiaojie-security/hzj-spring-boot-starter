package com.hzj.playwright.provider;

import com.hzj.common.provider.StaticConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;

/**
 * Playwright 启动期静态配置提供者。
 *
 * <p>实现方在应用启动阶段提供浏览器内核、通道、启动参数等配置，
 * 服务创建后不再变化。</p>
 */
public interface PlaywrightStaticConfigProvider extends StaticConfigProvider<PlaywrightStaticConfig> {
}
