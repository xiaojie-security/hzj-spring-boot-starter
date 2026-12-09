package com.hzj.ecommerce.core.taobao.detail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 详情页脚本资源测试。
 *
 * <p>七个脚本放在 {@code resources/script/taobao/detail/}，Java 侧只剩路径常量。
 * 一旦路径改名或资源漏打包，类初始化就会直接抛异常 —— 这里顺带把「脚本内容还是那个脚本」
 * 也钉住：{@code page.evaluate} 只接受<b>函数表达式</b>，文件顶部加一行注释就会让整条
 * 采集链失效（{@code return // 注释} 之后是空），而报错信息通常是难懂的语法错误。</p>
 */
class TaobaoDetailScriptsTest {

    @Test
    void shouldLoadAsFunctionExpression() {
        assertIsFunction(TaobaoDetailScripts.EXTRACT_DATA);
        assertIsFunction(TaobaoDetailScripts.EXTRACT_PARAMS);
        assertIsFunction(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD);
        assertIsFunction(TaobaoDetailScripts.EXTRACT_DESC_IMAGES);
        // 评价脚本是 async：它要自己滚动、等网络回来，只能在一次 evaluate 里跑完
        assertIsFunction(TaobaoDetailScripts.EXTRACT_REVIEWS);
        assertThat(TaobaoDetailScripts.EXTRACT_REVIEWS).startsWith("async");
        assertIsFunction(TaobaoDetailScripts.OPEN_PARAMS_TAB);
        assertIsFunction(TaobaoDetailScripts.OPEN_REVIEW_TAB);
    }

    @Test
    void shouldKeepKeySelectorsInScripts() {
        // 内嵌数据的定位锚点：一旦换成别的关键字，说明脚本被误改
        assertThat(TaobaoDetailScripts.EXTRACT_DATA).contains("skuBase", "appData");

        // 核心参数与完整参数的语义相反，两个类名都不能少
        assertThat(TaobaoDetailScripts.EXTRACT_PARAMS)
                .contains("emphasisParamsInfoItem--", "generalParamsInfoItem--", "attributes-list");

        assertThat(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD)
                .contains("Comments--", "titleWrapper--", "好评率");

        // 只读 src 会丢 90% 的图，data-src 必须优先
        assertThat(TaobaoDetailScripts.EXTRACT_DESC_IMAGES)
                .contains("data-src", "data-lazyload", "naturalWidth");
    }

    /**
     * 占位符必须还在：Java 侧靠 {@code replace} 注入条数，占位符被改名后
     * {@code const LIMIT = __LIMIT__} 会直接抛 ReferenceError。
     */
    @Test
    void reviewsScriptShouldKeepLimitPlaceholder() {
        assertThat(TaobaoDetailScripts.EXTRACT_REVIEWS)
                .contains(TaobaoDetailScripts.REVIEW_LIMIT_PLACEHOLDER)
                .contains("async");
        assertThat(TaobaoDetailScripts.REVIEW_LIMIT_PLACEHOLDER).isEqualTo("__LIMIT__");
    }

    /**
     * 评价页签脚本的关键约束：只在没有评价列表时才点，否则会把已展开的区域收起来。
     */
    @Test
    void openTabsScriptsShouldKeepTheirGuards() {
        assertThat(TaobaoDetailScripts.OPEN_PARAMS_TAB).contains("参数信息");
        assertThat(TaobaoDetailScripts.OPEN_REVIEW_TAB).contains("用户评价");
        // 点之前先判「列表是否已存在」，避免收起已展开区域
        assertThat(TaobaoDetailScripts.OPEN_REVIEW_TAB).contains("querySelector");
    }

    /**
     * 评价正文脚本的四个锚点，少一个就采不到数据：
     *
     * <ul>
     *     <li>{@code ShowButton--}：详情页只渲染 2 条预览，不点它就没有完整列表；</li>
     *     <li>{@code Comment--}：单条评价的类名。写成 {@code Comment--item} 会一条都匹配不上
     *         （实测 0 条，而页面上明明有 20 条）；</li>
     *     <li>{@code comments--}：浮层容器，且必须按 overflow 选可滚的那个，否则滚的是预览容器；</li>
     *     <li>{@code meta--}：日期在这里，旧脚本找的是 {@code date--}，取不到日期。</li>
     * </ul>
     */
    @Test
    void reviewsScriptShouldKeepTheSelectorsThatActuallyWork() {
        assertThat(TaobaoDetailScripts.EXTRACT_REVIEWS)
                .contains("ShowButton--")
                .contains("[class*=Comment--]")
                .contains("comments--")
                .contains("meta--")
                .contains("已购");
        // 返回值变成 {opened,total,reviews}，Java 侧靠这两个字段解释「为什么是 0 条」
        assertThat(TaobaoDetailScripts.EXTRACT_REVIEWS)
                .contains("opened")
                .contains("reviews");
    }

    private static void assertIsFunction(String script) {
        assertThat(script).as("脚本必须是函数表达式，page.evaluate 才能直接执行")
                .matches("(?s)^(async\\s*)?\\(.*");
    }
}
