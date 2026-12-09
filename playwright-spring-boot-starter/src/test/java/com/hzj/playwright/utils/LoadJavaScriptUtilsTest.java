package com.hzj.playwright.utils;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * classpath 脚本加载测试。
 *
 * <p>脚本正文从 Java 字符串块迁到 {@code resources/script/*.js} 后，出错方式变了：
 * 以前是编译不过，现在是「路径写错 / 文件漏打包 / 首行多了注释」——只有运行时才炸，
 * 而且炸在真实页面上。这里把这类问题挡在单测里。</p>
 */
class LoadJavaScriptUtilsTest {

    @Test
    void shouldLoadScriptAsFunctionExpression() {
        String script = LoadJavaScriptUtils.classpathScript("script/clean-text.js");

        assertThat(script).isNotBlank();
        // page.evaluate 直接执行该字符串，必须是表达式而不是语句
        assertThat(script.trim()).startsWith("(");
    }

    @Test
    void shouldTolerateLeadingSlash() {
        assertThat(LoadJavaScriptUtils.classpathScript("/script/clean-text.js"))
                .isEqualTo(LoadJavaScriptUtils.classpathScript("script/clean-text.js"));
    }

    @Test
    void shouldFailFastWhenScriptMissing() {
        assertThatThrownBy(() -> LoadJavaScriptUtils.classpathScript("script/not-exists.js"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("not-exists.js");
    }

    @Test
    void shouldRejectBlankPath() {
        assertThatThrownBy(() -> LoadJavaScriptUtils.classpathScript("  "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * {@link com.hzj.playwright.core.page.PlaywrightPage} 在静态初始化时加载全部内置脚本，
     * 这里触发一次类初始化，保证 7 个脚本文件在打包后都能被找到。
     */
    @Test
    void shouldLoadAllBuiltInScriptsOnPageInitialization() throws Exception {
        assertThat(Class.forName("com.hzj.playwright.core.page.PlaywrightPage")).isNotNull();
    }
}
