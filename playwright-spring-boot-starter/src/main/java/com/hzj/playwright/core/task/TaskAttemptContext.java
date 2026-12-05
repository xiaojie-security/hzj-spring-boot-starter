package com.hzj.playwright.core.task;

import com.hzj.playwright.core.page.PlaywrightPage;

/**
 * 单次尝试的上下文：由任务实现把当次使用的页面登记进来，
 * 便于失败时读取页面地址并写进通知。
 *
 * <p>每次尝试都会新建一个实例，不跨尝试复用。</p>
 */
public final class TaskAttemptContext {

    private PlaywrightPage page;

    /**
     * 登记本次尝试使用的页面。
     *
     * @param page 页面封装，可为空
     */
    public void bindPage(PlaywrightPage page) {
        this.page = page;
    }

    /**
     * 获取本次尝试登记的页面。
     *
     * @return 页面封装，可能为空
     */
    public PlaywrightPage page() {
        return page;
    }

    /**
     * 读取本次尝试的页面地址；读取失败按空处理，绝不影响原始异常。
     *
     * @return 页面地址，可能为空
     */
    public String pageUrl() {
        PlaywrightPage current = page;
        if (current == null) {
            return null;
        }
        try {
            return current.url();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
