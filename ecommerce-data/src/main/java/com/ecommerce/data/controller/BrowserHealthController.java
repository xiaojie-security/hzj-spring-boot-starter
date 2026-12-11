package com.ecommerce.data.controller;

import com.hzj.playwright.core.entity.BrowserHealthInfo;
import com.hzj.playwright.core.service.BrowserHealthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 浏览器健康检查入口。
 *
 * <p><b>这里没有业务</b>：探测逻辑全在底层 {@code BrowserHealthService}，
 * Controller 只负责把结果交出去，响应外壳由 {@code ResultResponseBodyAdvice} 统一包装。</p>
 *
 * <p><b>为什么单独用 GET /health</b>：探测无入参、是查询语义，不像采集接口那样要传地址与
 * 中文关键词，没必要为了「统一 POST」而让调用方构造空 JSON body。
 * 完整路径是 {@code /api/v1/ecommerce/health}。</p>
 *
 * <p><b>失败也返回 200</b>：端口没开、模式不匹配等都以 {@code data.healthy=false} +
 * {@code data.status} 表达，而不是抛异常。这样监控探针能直接读到结构化状态，
 * 不会被全局异常处理器包成 503 而丢失 status 分类。</p>
 */
@RestController
@RequiredArgsConstructor
public class BrowserHealthController {

    private final BrowserHealthService browserHealthService;

    /**
     * 探测当前要接管的浏览器是否可用，并返回浏览器信息。
     *
     * @return 健康状态与浏览器版本信息，失败时带分类状态与排查建议
     */
    @GetMapping("/health")
    public BrowserHealthInfo health() {
        return browserHealthService.probe();
    }
}
