package com.ecommerce.data.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 异常消息摘要。
 *
 * <p>这段逻辑同时被弹窗和 503 响应体复用，坏掉的症状很具体：托盘气泡里显示
 * {@code Error {} 或者前端表格里塞进一整段堆栈。所以边界都要钉住。</p>
 */
class ErrorMessagesTest {

    @Test
    @DisplayName("从 Playwright 的多行 JS 对象里抽出 message 字段")
    void extractsPlaywrightMessage() {
        String raw = """
                Error {
                  message='net::ERR_CONNECTION_REFUSED at http://127.0.0.1:9222/json/version'
                  name='Error'
                  stack='Error: net::ERR_CONNECTION_REFUSED'
                }""";
        assertEquals("net::ERR_CONNECTION_REFUSED at http://127.0.0.1:9222/json/version",
                ErrorMessages.summarize(raw));
    }

    @Test
    @DisplayName("message 值本身换行结尾时，不能把下一个字段 name= 带进来")
    void stopsAtLineBreakWhenValueHasNoClosingQuote() {
        String raw = """
                Error {
                  message='connect ECONNREFUSED 127.0.0.1:9222
                  name='Error'
                  stack='Error: connect ECONNREFUSED 127.0.0.1:9222'
                }""";
        assertEquals("connect ECONNREFUSED 127.0.0.1:9222", ErrorMessages.summarize(raw));
    }

    @Test
    @DisplayName("普通消息压成单行")
    void collapsesWhitespace() {
        assertEquals("第一行 第二行", ErrorMessages.summarize("第一行\n\n  第二行"));
    }

    @Test
    @DisplayName("空消息返回 null，调用方据此用通用文案")
    void blankReturnsNull() {
        assertNull(ErrorMessages.summarize(null));
        assertNull(ErrorMessages.summarize("   "));
    }

    @Test
    @DisplayName("超长消息截断并保留省略号")
    void truncatesLongMessage() {
        String summary = ErrorMessages.summarize("x".repeat(500));
        assertTrue(summary.endsWith("…"));
        assertEquals(161, summary.length());
    }
}
