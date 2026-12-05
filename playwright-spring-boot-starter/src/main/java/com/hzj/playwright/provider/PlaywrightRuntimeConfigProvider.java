package com.hzj.playwright.provider;

import com.hzj.common.provider.RuntimeConfigProvider;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;

/**
 * Playwright 运行时任务配置提供者。
 *
 * <p>{@link #getConfig()} 在每次创建任务 Context 时调用，实现方可返回配置中心、
 * 缓存或数据库中的当前配置，使不同任务使用不同的视口、登录态、等待策略与安全模式。</p>
 */
public interface PlaywrightRuntimeConfigProvider extends RuntimeConfigProvider<PlaywrightRuntimeConfig> {
}
