package com.hzj.ecommerce.core.taobao.list;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 列表页脚本资源测试。
 *
 * <p>翻页脚本是整个分页链路的单点：它一旦不是函数表达式、或者占位符被改名，
 * 现象是「第一页有数据、后面每页都只剩几条」这类极难定位的静默错误，
 * 因此这里把「形态」和「占位符」都钉住。</p>
 */
class TaobaoListScriptsTest {

    @Test
    void shouldLoadAsAsyncFunctionExpression() {
        // 脚本内部要滚动、点按钮、轮询列表变化，必须 async 自执行
        assertThat(TaobaoListScripts.NEXT_PAGE)
                .as("脚本必须是函数表达式，page.evaluate 才能直接执行")
                .matches("(?s)^\\(\\s*async\\s*\\(.*");
    }

    @Test
    void shouldKeepAllThreePlaceholders() {
        // 占位符被改名后 replace 静默失效，脚本里会留下非法标识符直接报语法错
        assertThat(TaobaoListScripts.NEXT_PAGE)
                .contains(TaobaoListScripts.CARD_SELECTOR_PLACEHOLDER)
                .contains(TaobaoListScripts.NEXT_SELECTOR_PLACEHOLDER)
                .contains(TaobaoListScripts.WAIT_PLACEHOLDER);
        assertThat(TaobaoListScripts.CARD_SELECTOR_PLACEHOLDER).isEqualTo("__CARD_SELECTOR__");
        assertThat(TaobaoListScripts.NEXT_SELECTOR_PLACEHOLDER).isEqualTo("__NEXT_SELECTOR__");
        assertThat(TaobaoListScripts.WAIT_PLACEHOLDER).isEqualTo("__WAIT_MS__");
    }

    @Test
    void shouldKeepTheAgreedReturnProtocol() {
        // Java 侧按这几个前缀分支，改了文案就是静默失效
        assertThat(TaobaoListScripts.NEXT_PAGE)
                .contains("'ok:'")
                .contains("'last-page'")
                .contains("'no-button'")
                .contains("'timeout:'");
    }

    @Test
    void shouldRollToBottomBeforeClicking() {
        // 分页器在页面底部，不滚动就点不到；顺带触发可能存在的懒加载
        assertThat(TaobaoListScripts.NEXT_PAGE).contains("scrollTo");
        assertThat(TaobaoListScripts.NEXT_PAGE).contains("scrollIntoView");
        // 末页要能识别禁用态，否则会一直点一个点不动的按钮
        assertThat(TaobaoListScripts.NEXT_PAGE).contains("next-btn-disabled");
    }
}
