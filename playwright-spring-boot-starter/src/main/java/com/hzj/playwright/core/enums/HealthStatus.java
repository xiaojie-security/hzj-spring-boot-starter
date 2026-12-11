package com.hzj.playwright.core.enums;

/**
 * CDP 健康探测的结果分类。
 *
 * <p>探测「端口通不通」时，失败原因比成功更有价值：连接被拒绝说明浏览器没起，
 * 端口通但拿不到版本信息说明那个端口不是 CDP（多半被别的进程占了），
 * 401/403 说明隧道代理要鉴权。混成一句「探测失败」会让排障无处下手，
 * 因此这里把失败态显式建模，调用方可直接按状态给出不同的处理建议。</p>
 */
public enum HealthStatus {

    /**
     * CDP 端点可用，且成功读到浏览器版本信息。
     */
    HEALTHY,

    /**
     * 当前是 LAUNCH 启动模式，本应用自行启动浏览器，没有 CDP 端点可探测。
     *
     * <p>这是配置语义上的「不适用」，不是故障。</p>
     */
    NOT_CDP_MODE,

    /**
     * 端口连不上：浏览器未启动、端点地址或端口写错。
     */
    CONNECTION_REFUSED,

    /**
     * 端口能连上，但返回的不是 CDP 版本信息（非 JSON 或缺 Browser 字段）。
     *
     * <p>典型场景是 9222 被其他 HTTP 服务占用。</p>
     */
    NOT_CDP_SERVICE,

    /**
     * 端点返回 401/403，需要补充 {@code cdp.headers} 鉴权信息。
     */
    AUTH_FAILED,

    /**
     * 连接或读取超时。
     */
    TIMEOUT,

    /**
     * 其他未归类异常。
     */
    ERROR
}
