package com.ecommerce.data.support;

import java.util.regex.Pattern;

/**
 * 把底层异常消息压成一句人能读的话。
 *
 * <p>{@code PlaywrightException} 的 {@code getMessage()} 长这样（多行、JS 对象风格，
 * 注意 {@code message} 的值本身可能以换行结束，紧接着就是下一个字段）：</p>
 * <pre>
 * Error {
 *   message='connect ECONNREFUSED 127.0.0.1:9222
 *   name='Error'
 *   stack='Error: connect ECONNREFUSED ...'
 * }
 * </pre>
 *
 * <p>取首行只能拿到 {@code Error {}；整段塞进弹窗或响应体会被托盘气泡和前端表格裁成
 * 一堆花括号。真正有用的是 {@code message='...'} 里那一条。</p>
 *
 * <p><b>为什么不用 {@code message='([^']*)'} 这种正则</b>：值以换行结尾时不会紧跟引号，
 * 正则就会一路吃到 {@code name=} 的引号上，摘出 {@code connect ECONNREFUSED 127.0.0.1:9222 name=}
 * 这种半截东西。所以按行取：引号与换行谁先到就用谁。</p>
 */
public final class ErrorMessages {

    /**
     * Playwright 存放真正原因的字段前缀。
     */
    private static final String MESSAGE_FIELD = "message='";

    /**
     * 连续空白（含换行）压成一个空格。
     */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /**
     * 摘要长度上限：弹窗气泡与前端提示都不适合再长。
     */
    private static final int MAX_LENGTH = 160;

    private ErrorMessages() {
    }

    /**
     * 提取一句话摘要。
     *
     * @param message 原始异常消息，可为空
     * @return 单行摘要，无有效内容时返回 {@code null}
     */
    public static String summarize(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String picked = pickMessageField(message);
        String collapsed = WHITESPACE.matcher(picked).replaceAll(" ").trim();
        if (collapsed.isEmpty()) {
            return null;
        }
        return collapsed.length() <= MAX_LENGTH ? collapsed : collapsed.substring(0, MAX_LENGTH) + "…";
    }

    /**
     * 取出 {@code message='...'} 的值；没有该字段时原样返回。
     *
     * @param message 原始消息
     * @return 待归一的文本
     */
    private static String pickMessageField(String message) {
        int start = message.indexOf(MESSAGE_FIELD);
        if (start < 0) {
            return message;
        }
        int from = start + MESSAGE_FIELD.length();
        int quote = message.indexOf('\'', from);
        int lineBreak = message.indexOf('\n', from);
        // 引号与换行谁先出现，就以谁为结尾：值换行结束时不能吃到下一个字段的引号
        int end = message.length();
        if (quote >= 0) {
            end = quote;
        }
        if (lineBreak >= 0 && lineBreak < end) {
            end = lineBreak;
        }
        return end > from ? message.substring(from, end) : message;
    }
}
