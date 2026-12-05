package com.hzj.test.controller;

import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.test.adapter.SiteAdapter;
import com.hzj.test.adapter.impl.DemoMallAdapter;
import com.hzj.test.config.PlaywrightProviderConfig;
import com.hzj.test.notifier.DemoTaskNotifier;
import com.hzj.test.support.FixtureUrlResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示三个层次的使用方式：
 * <ol>
 *     <li>直接用 PlaywrightService 一行式采集（通用能力层）；</li>
 *     <li>用 PlaywrightService.execute 做链式编排（通用能力层）；</li>
 *     <li>通过 SiteAdapter 做站点专门适配（业务封装层）。</li>
 * </ol>
 */
@RestController
@RequestMapping("/demo")
public class PlaywrightDemoController {

    private final PlaywrightService playwrightService;
    private final DemoMallAdapter demoMallAdapter;
    private final PlaywrightProviderConfig providerConfig;
    private final FixtureUrlResolver urlResolver;
    private final DemoTaskNotifier demoTaskNotifier;

    public PlaywrightDemoController(PlaywrightService playwrightService,
                                    DemoMallAdapter demoMallAdapter,
                                    PlaywrightProviderConfig providerConfig,
                                    FixtureUrlResolver urlResolver,
                                    DemoTaskNotifier demoTaskNotifier) {
        this.playwrightService = playwrightService;
        this.demoMallAdapter = demoMallAdapter;
        this.providerConfig = providerConfig;
        this.urlResolver = urlResolver;
        this.demoTaskNotifier = demoTaskNotifier;
    }

    /**
     * 层次一：一行式采集。GET /demo/text?url=https://example.com
     */
    @GetMapping("/text")
    public Map<String, Object> text(@RequestParam("url") String url) {
        return Map.of(
                "title", playwrightService.execute(page -> {
                    PlaywrightPage opened = page.open(url);
                    return opened.title();
                }),
                "text", playwrightService.text(url)
        );
    }

    /**
     * 层次一：结构化采集。GET /demo/snapshot?url=https://example.com
     */
    @GetMapping("/snapshot")
    public PageSnapshot snapshot(@RequestParam("url") String url) {
        return playwrightService.snapshot(url);
    }

    /**
     * 层次二：链式编排——打开页面、等待元素、填表、点击、取结果。
     * 这里用本地 fixture，避免对外部站点发起请求。
     */
    @GetMapping("/chain")
    public String chain() {
        String url = urlResolver.resolve("classpath:/fixtures/demo-mall.html");
        return playwrightService.execute(page -> page
                .open(url)
                .waitForSelector(".product-item")
                .text("h1"));
    }

    /**
     * 层次三：通过站点适配器采集，业务侧只依赖 SiteAdapter 接口。
     * GET /demo/search?keyword=耳机&pageNo=1
     */
    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam(name = "keyword", defaultValue = "耳机") String keyword,
                                      @RequestParam(name = "pageNo", defaultValue = "1") int pageNo) {
        List<SiteAdapter.ProductItem> items = demoMallAdapter.search(keyword, pageNo);
        Map<String, Object> result = new HashMap<>();
        result.put("siteId", demoMallAdapter.siteId());
        result.put("count", items.size());
        result.put("items", items);
        return result;
    }

    /**
     * 演示运行时刷新配置：下一次任务即生效，无需重启或重建浏览器。
     * GET /demo/safe-mode?enabled=true
     */
    @GetMapping("/safe-mode")
    public Map<String, Object> toggleSafeMode(@RequestParam("enabled") boolean enabled) {
        providerConfig.refreshRuntimeConfig(current ->
                com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig.builder()
                        .locale("zh-CN")
                        .waitUntil(com.hzj.playwright.provider.entity.WaitUntil.DOMCONTENTLOADED)
                        .safeMode(enabled)
                        .maxSnapshotElements(current.getMaxSnapshotElements())
                        .build());
        return Map.of("safeMode", enabled, "message", "下一次 newPage() 生效");
    }

    /**
     * 演示任务异常通知：下一次任务开启 demoNotifier，然后主动抛错触发通知。
     * GET /demo/notify-fail
     */
    @GetMapping("/notify-fail")
    public Map<String, Object> notifyFail() {
        providerConfig.refreshRuntimeConfig(current ->
                com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig.builder()
                        .locale("zh-CN")
                        .waitUntil(com.hzj.playwright.provider.entity.WaitUntil.DOMCONTENTLOADED)
                        .safeMode(current.isSafeMode())
                        .maxSnapshotElements(current.getMaxSnapshotElements())
                        .taskNotifier("demoNotifier")
                        .build());
        try {
            playwrightService.execute(page -> {
                throw new IllegalStateException("演示：任务异常");
            });
            return Map.of("message", "未触发异常");
        } catch (IllegalStateException e) {
            List<Map<String, Object>> summaries = demoTaskNotifier.summaries();
            return Map.of(
                    "error", e.getMessage(),
                    "notified", !summaries.isEmpty(),
                    "last", summaries.isEmpty() ? Map.of() : summaries.get(summaries.size() - 1));
        }
    }

    /**
     * 查看示例通知器已收到的通知摘要。
     * GET /demo/notifications
     */
    @GetMapping("/notifications")
    public List<Map<String, Object>> notifications() {
        return demoTaskNotifier.summaries();
    }
}
