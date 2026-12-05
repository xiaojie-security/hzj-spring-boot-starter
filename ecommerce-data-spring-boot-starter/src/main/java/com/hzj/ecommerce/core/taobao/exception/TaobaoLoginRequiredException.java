package com.hzj.ecommerce.core.taobao.exception;

import com.hzj.playwright.exception.PlaywrightStarterException;

/**
 * 淘宝登录态失效或需要登录。
 *
 * <p>与验证码同属「必须由真人介入」的失败，但处理方式不同：验证码在有头浏览器里过掉即可，
 * 登录还需要把新的 cookie / token 落成 {@code storageState}，下一轮任务才会带上。
 * 因此单独定义异常类型，便于通知内容里区分「去过验证码」和「去重新登录」。</p>
 *
 * <p>配合 {@code PlaywrightTaskOptions.retryWait(...)} 使用时，任务会阻塞等待，
 * 运营在别处完成登录并更新 storageState 后，下一次尝试会自动加载新登录态。</p>
 */
public class TaobaoLoginRequiredException extends PlaywrightStarterException {

    public TaobaoLoginRequiredException(String message) {
        super(message);
    }

    public TaobaoLoginRequiredException(String message, Throwable cause) {
        super(message, cause);
    }
}
