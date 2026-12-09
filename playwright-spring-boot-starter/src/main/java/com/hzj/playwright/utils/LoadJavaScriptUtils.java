package com.hzj.playwright.utils;

import com.hzj.common.utils.ConfigStringLoader;

/**
 * classpath 下 JavaScript 脚本的统一加载入口。
 *
 * <p>所有内置采集脚本都以 {@code .js} 资源文件的形式放在各模块的
 * {@code src/main/resources/script} 下，Java 侧只保留路径常量，不再用字符串块内联：
 * 内联脚本没有语法高亮、无法被 IDE / ESLint 检查，改一个引号就要重新数转义，
 * 是维护成本最高的一类代码。</p>
 *
 * <p>资源路径约定为 classpath 相对路径（可省略前导 {@code /}），
 * 例如 {@code script/clean-text.js}、{@code script/taobao/detail/extract-data.js}。
 * 加载失败会直接抛异常，避免把「脚本为空」这种问题拖到运行期页面里才暴露。</p>
 */
public final class LoadJavaScriptUtils {

    private LoadJavaScriptUtils() {
    }

    /**
     * 从 classpath 加载脚本文件为字符串（UTF-8）。
     *
     * @param path classpath 相对路径，例如 {@code script/clean-text.js}
     * @return 脚本全文
     * @throws IllegalArgumentException 路径为空或资源不存在
     */
    public static String classpathScript(String path) {
        if (path == null || path.trim().isEmpty()) {
            throw new IllegalArgumentException("脚本路径不能为空");
        }
        String location = path.trim();
        // 去掉前导斜杠：classpath:script/x.js 在 IDE 与 jar 内都能命中，少一层差异
        while (location.startsWith("/")) {
            location = location.substring(1);
        }
        return ConfigStringLoader.load("classpath:" + location);
    }
}
