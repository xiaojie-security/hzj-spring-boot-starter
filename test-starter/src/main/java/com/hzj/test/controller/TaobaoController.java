package com.hzj.test.controller;

import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.guard.CaptchaDetector;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.HumanChallengeException;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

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
     * 演示任务异常通知：只在本次 execute 调用上传入 demoNotifier，然后主动抛错触发通知。
     * GET /demo/notify-fail
     */
    @GetMapping("/notify-fail")
    public Map<String, Object> notifyFail() {
        try {
            playwrightService.execute(demoTaskNotifier, page -> {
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
     * 演示分页采集：从 start 抓到 end，页码由适配层拼进地址。
     *
     * <p>本地 fixture 只有 3 页数据，第 4 页开始返回空列表，按「已到最后一页」结束；
     * {@code breakPage} 指定的页码会导航到不存在的文件，用来演示断点续采。</p>
     *
     * <p>GET /demo/paginate?start=1&amp;end=6</p>
     * <p>GET /demo/paginate?start=1&amp;end=6&amp;breakPage=2&amp;retries=1</p>
     *
     * @param start            起始页码
     * @param end              最终页码
     * @param breakPage        模拟失败的页码，0 表示不模拟
     * @param retries          单页重试次数
     * @param retryIntervalMs  单页重试等待时长（毫秒）
     * @param pageIntervalMs   页与页之间的等待时长（毫秒）
     * @return 采集结果、断点与通知摘要
     */
    @GetMapping("/paginate")
    public Map<String, Object> paginate(@RequestParam(name = "start", defaultValue = "1") int start,
                                        @RequestParam(name = "end", defaultValue = "6") int end,
                                        @RequestParam(name = "breakPage", defaultValue = "0") int breakPage,
                                        @RequestParam(name = "retries", defaultValue = "1") int retries,
                                        @RequestParam(name = "retryIntervalMs", defaultValue = "100") long retryIntervalMs,
                                        @RequestParam(name = "pageIntervalMs", defaultValue = "0") long pageIntervalMs) {
        String base = urlResolver.resolve("classpath:/fixtures/paged.html");
        String broken = base.replace("paged.html", "missing-page.html");

        PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
                .startPage(start)
                .endPage(end)
                .pageInterval(pageIntervalMs)
                .taskOptions(PlaywrightTaskOptions.retryWait(retries, retryIntervalMs, demoTaskNotifier))
                .build();

        PaginationResult<Map<String, String>> result = playwrightService.paginate(options,
                pageNo -> (breakPage != 0 && pageNo == breakPage ? broken : base) + "?page=" + pageNo,
                (page, pageNo) -> page.extract(".item").stream()
                        .map(item -> Map.of(
                                "id", item.getAttributes().getOrDefault("id", ""),
                                "text", item.getText()))
                        .toList());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("completed", result.isCompleted());
        response.put("startPage", result.getStartPage());
        response.put("endPage", result.getEndPage());
        response.put("pagesAttempted", result.getPagesAttempted());
        response.put("lastSuccessPage", result.getLastSuccessPage());
        response.put("nextStartPage", result.nextStartPage());
        response.put("itemCount", result.getItems().size());
        response.put("items", result.getItems());
        response.put("pages", result.getPages());
        response.put("error", result.getErrorMessage());
        response.put("notifications", demoTaskNotifier.summaries());
        return response;
    }

    /**
     * 查看示例通知器已收到的通知摘要。
     * GET /demo/notifications
     */
    @GetMapping("/notifications")
    public List<Map<String, Object>> notifications() {
        return demoTaskNotifier.summaries();
    }

    /**
     * 演示任务级选项：失败先通知，等待后重试。
     *
     * <p>前 {@code failTimes} 次尝试模拟「遇到验证码」，每次失败都会回调通知器；
     * 人工在重试预算内解决问题后（这里用计数模拟），下一次尝试直接成功。</p>
     *
     * <p>GET /demo/retry-task?failTimes=2&amp;retries=3&amp;intervalMs=300</p>
     *
     * @param failTimes  模拟失败的次数
     * @param retries    重试次数（不含首次执行）
     * @param intervalMs 每次重试前的等待时长（毫秒）
     * @return 执行结果、实际尝试次数与通知摘要
     */
    @GetMapping("/retry-task")
    public Map<String, Object> retryTask(@RequestParam(name = "failTimes", defaultValue = "2") int failTimes,
                                         @RequestParam(name = "retries", defaultValue = "3") int retries,
                                         @RequestParam(name = "intervalMs", defaultValue = "300") long intervalMs) {
        String url = urlResolver.resolve("classpath:/fixtures/demo-mall.html");
        AtomicInteger attempts = new AtomicInteger();
        PlaywrightTaskOptions options = PlaywrightTaskOptions.retryWait(retries, intervalMs, demoTaskNotifier);
        Map<String, Object> result = new HashMap<>();
        try {
            String title = playwrightService.execute(options, page -> {
                int attempt = attempts.incrementAndGet();
                page.open(url);
                if (attempt <= failTimes) {
                    throw new HumanChallengeException("演示：第 " + attempt + " 次遇到验证码");
                }
                return page.title();
            });
            result.put("success", true);
            result.put("title", title);
        } catch (HumanChallengeException e) {
            result.put("success", false);
            result.put("error", e.getMessage());
        }
        result.put("attempts", attempts.get());
        result.put("notifications", demoTaskNotifier.summaries());
        return result;
    }

    /**
     * 演示人机校验检测：默认用本地 fixture 模拟验证码页，只识别不绕过。
     * GET /demo/captcha-check?url=...
     *
     * @param url 目标地址，为空时使用本地 challenge.html
     * @return 是否命中与命中原因
     */
    @GetMapping("/captcha-check")
    public Map<String, Object> captchaCheck(@RequestParam(name = "url", required = false) String url) {
        String target = url == null || url.isBlank()
                ? urlResolver.resolve("classpath:/fixtures/challenge.html")
                : url;
        CaptchaDetector detector = CaptchaDetector.builder()
                .selectors(List.of("#nc_1_wrapper"))
                .build();
        String hit = playwrightService.execute(page -> page.open(target).detectCaptcha(detector));
        Map<String, Object> result = new HashMap<>();
        result.put("url", target);
        result.put("captcha", hit != null);
        result.put("reason", hit == null ? "" : hit);
        return result;
    }
}
