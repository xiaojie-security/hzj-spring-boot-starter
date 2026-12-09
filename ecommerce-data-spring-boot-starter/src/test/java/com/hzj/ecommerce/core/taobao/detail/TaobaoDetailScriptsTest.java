package com.hzj.ecommerce.core.taobao.detail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 详情页脚本资源测试。
 *
 * <p>四个脚本已经迁到 {@code resources/script/taobao/detail/}，Java 侧只剩路径常量。
 * 一旦路径改名或资源漏打包，类初始化就会直接抛异常——这里顺带把「脚本内容还是那个脚本」
 * 也钉住：{@code page.evaluate} 只接受表达式，首字符必须是 {@code (}，
 * 文件顶部加一行注释就会让整条采集链失效。</p>
 */
class TaobaoDetailScriptsTest {

    @Test
    void shouldLoadAsFunctionExpression() {
        assertThat(TaobaoDetailScripts.EXTRACT_DATA).startsWith("(");
        assertThat(TaobaoDetailScripts.EXTRACT_PARAMS).startsWith("(");
        assertThat(TaobaoDetailScripts.EXTRACT_REVIEW_HEAD).startsWith("(");
        assertThat(TaobaoDetailScripts.EXTRACT_DESC_IMAGES).startsWith("(");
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
}
