package com.hzj.test.controller;

import com.hzj.ecommerce.core.taobao.adapter.TaobaoDetailOptions;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductWithDetail;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.ExportTable;
import com.hzj.ecommerce.export.ProductExports;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.test.dto.DetailRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 淘宝采集演示入口。
 *
 * <p>默认开启「人工接管」：出现滑块时先通知，再原地暂停等待人工在浏览器里拖动，
 * 解开后继续采集；只有等待超时才抛异常。等待期间请求线程被占用，
 * 生产应用应把任务放到独立线程池或异步执行。</p>
 */
@RestController
@RequestMapping("/taobao")
@RequiredArgsConstructor
@Slf4j
public class TaobaoController {

    /**
     * 默认人工等待时长：90 秒，够拖一次滑块。
     */
    private static final long DEFAULT_HUMAN_WAIT_SECONDS = 90;


    /**
     * 分页接口默认页间隔：2 秒，避免高频访问。
     */
    private static final long DEFAULT_PAGE_INTERVAL_MILLIS = 2000;

    /**
     * 组合采集默认每页补几条详情：详情页单条 ≈9 秒，默认值保证一次请求能在几分钟内返回。
     */
    private static final int DEFAULT_MAX_DETAIL_PER_PAGE = TaobaoDetailOptions.DEFAULT_MAX_PER_PAGE;

    /**
     * 详情页地址前缀，用于按 itemId 直接拼地址。
     */
    private static final String DETAIL_URL_PREFIX = "https://detail.tmall.com/item.htm?id=";

    /**
     * 从详情页地址里识别商品 id 的位置。
     */
    private static final Pattern ITEM_ID_IN_URL = Pattern.compile("[?&]id=\\d+");

    private final TaobaoSiteAdapter siteAdapter;

    private final TaskNotifier notifier;

    private final ExportManager exportManager;

    /**
     * 单页搜索：出现滑块时通知并原地等人工拖动，解开后继续。
     *
     * <p>{@code launchMode=CDP} 时 {@code cdpEndpoint} 必填，例如
     * {@code http://127.0.0.1:9222} 或客户机的隧道地址 {@code http://tunnel:19223}。</p>
     */
    @GetMapping("/search")
    public Object search(@RequestParam("keyword") String keyword,
                         @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
                         @RequestParam(value = "humanWaitSeconds",
                                 defaultValue = "" + DEFAULT_HUMAN_WAIT_SECONDS) long humanWaitSeconds,
                         @RequestParam(value = "cdpEndpoint", required = false) String cdpEndpoint) {
        PlaywrightTaskOptions options = taskOptions(humanWaitSeconds, cdpEndpoint);
        try {
            List<ProductItem> items = siteAdapter.search(keyword, pageNo, options);
            log.info("淘宝搜索完成: keyword={}, pageNo={}, size={}", keyword, pageNo, items.size());
            return items;
        } catch (HumanChallengeException e) {
            return needHumanBody(e);
        } catch (TaobaoLoginRequiredException e) {
            return needLoginBody(e);
        }
    }

    /**
     * 分页采集：按起止页码遍历，返回断点与每页明细，便于测试续采与去重。
     *
     * <p>失败被包成返回值而非异常：已采到的数据照常返回，{@code nextStartPage}
     * 即下次续采起点。{@code Throwable} 类型的原始异常不会直接序列化，只回传类型与消息。</p>
     */
    @GetMapping("/pages")
    public Object pages(@RequestParam("keyword") String keyword,
                        @RequestParam(value = "startPage", defaultValue = "1") int startPage,
                        @RequestParam(value = "endPage", defaultValue = "3") int endPage,
                        @RequestParam(value = "pageIntervalMs", defaultValue = "2000") long pageIntervalMs,
                        @RequestParam(value = "stopOnEmptyPage", defaultValue = "true") boolean stopOnEmptyPage,
                        @RequestParam(value = "humanWaitSeconds", defaultValue = "90") long humanWaitSeconds,
                        @RequestParam(value = "exportPath", defaultValue = "false") boolean exportPath,
                        @RequestParam(value = "exportDir", required = false) String exportDir,
                        @RequestParam(value = "cdpEndpoint", required = false) String cdpEndpoint
                        ) {
        PlaywrightPageTaskOptions pageOptions = PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .pageInterval(pageIntervalMs)
                .stopOnEmptyPage(stopOnEmptyPage)
                .taskOptions(taskOptions(humanWaitSeconds, cdpEndpoint))
                .build();
        PaginationResult<ProductItem> result = siteAdapter.searchPages(keyword, pageOptions);
        log.info("淘宝分页完成: keyword={}, {}~{}, completed={}, size={}, 断点={}",
                keyword, result.getStartPage(), result.getEndPage(), result.isCompleted(),
                result.getItems().size(), result.nextStartPage());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.isCompleted());
        body.put("taskId", result.getTaskId());
        body.put("startPage", result.getStartPage());
        body.put("endPage", result.getEndPage());
        body.put("lastSuccessPage", result.getLastSuccessPage());
        body.put("nextStartPage", result.nextStartPage());
        body.put("completed", result.isCompleted());
        body.put("incomplete", result.isIncomplete());
        body.put("pagesAttempted", result.getPagesAttempted());
        body.put("costMillis", result.getCostMillis());
        body.put("totalItems", result.getItems().size());
        body.put("errorType", result.getErrorType());
        body.put("errorMessage", result.getErrorMessage());
        body.put("pages", result.getPages());
        body.put("items", result.getItems());

        if (exportPath) {
            exportTo(ProductExports.items(result.getItems()), exportDir, body);
        }

        return body;
    }

    /**
     * 分页采集列表，并对每项补采详情（一次调用拿到「列表 + 详情」）。
     *
     * <p><b>默认只补前 10 条详情、且不采图文详情</b>：详情页每条实测 ≈9 秒，
     * 44 条/页就是 6 分钟以上，全量补采会把一次 HTTP 请求拖到几小时。
     * 要全量就传 {@code maxDetailPerPage=0}，要图文详情传 {@code fetchDescImages=true}（每条再 +6 秒）。</p>
     *
     * <p>其余可调项：{@code detailRetries}（单条失败重试次数）、{@code detailIntervalMs}
     * （两条详情之间的间隔）、{@code stopOnChallenge} / {@code stopOnLoginRequired}
     * （命中校验/登录失效时是否停掉本页剩余详情）。</p>
     *
     * <p>命中人机校验时详情会被跳过并标 {@code detailError=challenge:...}，
     * 列表数据照常返回；人工解开后用 {@code /taobao/detail} 按 itemId 补即可。</p>
     */
    @GetMapping("/pages-detail")
    public Object pagesWithDetail(@RequestParam("keyword") String keyword,
                                  @RequestParam(value = "startPage", defaultValue = "1") int startPage,
                                  @RequestParam(value = "endPage", defaultValue = "2") int endPage,
                                  @RequestParam(value = "pageIntervalMs", defaultValue = "2000")
                                  long pageIntervalMs,
                                  @RequestParam(value = "stopOnEmptyPage", defaultValue = "true")
                                  boolean stopOnEmptyPage,
                                  @RequestParam(value = "maxDetailPerPage",
                                          defaultValue = "" + DEFAULT_MAX_DETAIL_PER_PAGE)
                                  int maxDetailPerPage,
                                  @RequestParam(value = "maxDetailTotal", defaultValue = "0")
                                  int maxDetailTotal,
                                  @RequestParam(value = "fetchDescImages", defaultValue = "false")
                                  boolean fetchDescImages,
                                  @RequestParam(value = "detailRetries", defaultValue = "0")
                                  int detailRetries,
                                  @RequestParam(value = "stopOnChallenge", defaultValue = "true")
                                  boolean stopOnChallenge,
                                  @RequestParam(value = "stopOnLoginRequired", defaultValue = "true")
                                  boolean stopOnLoginRequired,
                                  @RequestParam(value = "detailIntervalMs", defaultValue = "0")
                                  long detailIntervalMs,
                                  @RequestParam(value = "humanWaitSeconds", defaultValue = "90")
                                  long humanWaitSeconds,
                                  @RequestParam(value = "cdpEndpoint", required = false) String cdpEndpoint) {
        PlaywrightPageTaskOptions pageOptions = PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .pageInterval(pageIntervalMs)
                .stopOnEmptyPage(stopOnEmptyPage)
                .taskOptions(taskOptions(humanWaitSeconds, cdpEndpoint))
                .build();
        TaobaoDetailOptions detailOptions = TaobaoDetailOptions.builder()
                .maxPerPage(maxDetailPerPage)
                .maxTotal(maxDetailTotal)
                .fetchDescImages(fetchDescImages)
                .detailRetries(detailRetries)
                .stopOnChallenge(stopOnChallenge)
                .stopOnLoginRequired(stopOnLoginRequired)
                .intervalMillis(detailIntervalMs)
                .build();
        PaginationResult<ProductWithDetail> result =
                siteAdapter.searchPagesWithDetail(keyword, pageOptions, detailOptions);
        long withDetail = result.getItems().stream().filter(ProductWithDetail::hasDetail).count();
        long failed = result.getItems().stream().filter(ProductWithDetail::detailFailed).count();
        long needHuman = result.getItems().stream().filter(ProductWithDetail::needsHuman).count();
        long needLogin = result.getItems().stream().filter(ProductWithDetail::needsLogin).count();
        log.info("淘宝分页+详情完成: keyword={}, {}~{}, 列表 {} 条, 详情 {} 条, 失败 {} 条",
                keyword, result.getStartPage(), result.getEndPage(),
                result.getItems().size(), withDetail, failed);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.isCompleted());
        body.put("taskId", result.getTaskId());
        body.put("startPage", result.getStartPage());
        body.put("endPage", result.getEndPage());
        body.put("lastSuccessPage", result.getLastSuccessPage());
        body.put("nextStartPage", result.nextStartPage());
        body.put("completed", result.isCompleted());
        body.put("pagesAttempted", result.getPagesAttempted());
        body.put("costMillis", result.getCostMillis());
        body.put("totalItems", result.getItems().size());
        body.put("detailFilled", withDetail);
        body.put("detailFailed", failed);
        body.put("detailNeedsHuman", needHuman);
        body.put("detailNeedsLogin", needLogin);
        body.put("maxDetailPerPage", maxDetailPerPage);
        body.put("errorType", result.getErrorType());
        body.put("errorMessage", result.getErrorMessage());
        body.put("pages", result.getPages());
        body.put("items", result.getItems());
        return body;
    }

    /**
     * 商品详情采集：请求体传入商品详情页地址或商品 id，出现滑块时同样可等待人工处理。
     *
     * <p><b>为什么是 POST + JSON body</b>：详情页地址一般是从别处整条复制的，带一堆
     * 埋点与推广参数。放进 query string 时 {@code &} 会被当成参数分隔符，后面的
     * {@code id} 直接丢失；天猫对没有 id 的详情页返回 {@code 204 No Content}，
     * Chromium 把主文档 204 视为导航取消，Playwright 侧只看到
     * {@code net::ERR_ABORTED}，完全看不出是丢参。搬进 body 后 {@code &} 只是普通字符，
     * 不存在编码陷阱，也不受代理 URL 长度限制。</p>
     *
     * @param request 详情请求体，{@code url} 与 {@code itemId} 二选一
     * @return 未开启导出时直接返回商品详情；开启后返回详情与导出结果
     */
    @PostMapping("/detail")
    public Object detail(@RequestBody DetailRequest request) {
        String target;
        try {
            target = resolveDetailUrl(request.getUrl(), request.getItemId());
        } catch (IllegalArgumentException e) {
            log.warn("淘宝详情参数不合法: {}", e.getMessage());
            return invalidRequestBody(e.getMessage());
        }
        ProductDetail item;
        try {
            item = siteAdapter.detail(target,
                    taskOptions(request.getHumanWaitSeconds(), request.getCdpEndpoint()));
        } catch (HumanChallengeException e) {
            return needHumanBody(e);
        } catch (TaobaoLoginRequiredException e) {
            return needLoginBody(e);
        }
        log.info("淘宝详情完成: url={}, title={}", target, item == null ? null : item.getTitle());
        if (!request.isExportPath()) {
            return item;
        }
        // 导出与采集解耦：导出失败时详情照常返回，失败原因放在 exportError 里
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("detail", item);
        exportTo(ProductExports.detail(item), request.getExportDir(), body);
        return body;
    }

    /**
     * 归一化详情页地址：优先按 itemId 拼地址，其次校验 url 里确实带着商品 id。
     *
     * <p>这里刻意做成快速失败。丢参后的表现是 {@code ERR_ABORTED} 或一个空白页，
     * 排查成本极高；在入口处挡掉并说明原因，比让浏览器去撞风控便宜得多。</p>
     *
     * @param url    详情页地址，可为空
     * @param itemId 商品 id，可为空
     * @return 可直接导航的地址
     * @throws IllegalArgumentException 两个参数都为空，或 url 里找不到商品 id
     */
    private String resolveDetailUrl(String url, String itemId) {
        if (StringUtils.hasText(itemId)) {
            String trimmed = itemId.trim();
            if (!trimmed.matches("\\d{1,20}")) {
                throw new IllegalArgumentException("itemId 必须是纯数字，当前值: " + trimmed);
            }
            return DETAIL_URL_PREFIX + trimmed;
        }
        if (!StringUtils.hasText(url)) {
            throw new IllegalArgumentException("必须提供 url 或 itemId 之一");
        }
        String target = url.trim();
        if (!ITEM_ID_IN_URL.matcher(target).find()) {
            throw new IllegalArgumentException(
                    "url 里找不到商品 id（应包含形如 ?id=123 的参数）。"
                            + "请确认这是商品详情页地址，而不是店铺页或搜索页；"
                            + "或直接改传 itemId。当前收到的地址: " + target);
        }
        return target;
    }

    /**
     * 构造本次任务选项：人工等待 + CDP 端点。
     *
     * <p>端点是任务级参数，用 {@code toBuilder()} 叠在人工接管选项上，
     * 这样两个设置互不覆盖。为空表示不接管 —— {@code launchMode=CDP} 时会在建连前报错。</p>
     *
     * @param humanWaitSeconds 人工等待秒数，小于等于 0 表示不等待
     * @param cdpEndpoint      CDP 端点，可为空
     * @return 任务选项
     */
    private PlaywrightTaskOptions taskOptions(long humanWaitSeconds, String cdpEndpoint) {
        PlaywrightTaskOptions options = humanWaitSeconds > 0
                ? PlaywrightTaskOptions.humanWait(Duration.ofSeconds(humanWaitSeconds), notifier)
                : PlaywrightTaskOptions.defaults();
        return StringUtils.hasText(cdpEndpoint)
                ? options.toBuilder().cdp(CdpConfig.of(cdpEndpoint.trim())).build()
                : options;
    }

    /**
     * 人工未在窗口内完成验证：返回结构化提示，不把堆栈抛给调用方。
     */
    private Map<String, Object> needHumanBody(HumanChallengeException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", false);
        body.put("needHuman", true);
        body.put("reason", e.getReason());
        body.put("message", "淘宝要求人机校验，请在浏览器窗口中完成验证后重试，"
                + "或调大 humanWaitSeconds");
        return body;
    }

    /**
     * 登录态失效：提示人工登录。
     */
    private Map<String, Object> needLoginBody(TaobaoLoginRequiredException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", false);
        body.put("needLogin", true);
        body.put("message", e.getMessage());
        return body;
    }

    /**
     * 把二维表写到磁盘，结果并入响应体。
     *
     * <p>成功给文件路径与行数，失败给原因，<b>两者都不影响已采到的数据</b>——
     * 导出只是附加动作，不该让一次成功的采集变成失败响应。</p>
     *
     * <p>目录可直接传：{@code ExportManager} 会判断是目录还是文件，
     * 是目录时自动拼上「表名.xlsx」。</p>
     *
     * @param table     待导出的二维表
     * @param exportDir 导出目录或文件路径，为空时写桌面
     * @param body      响应体，导出结果写进这里
     */
    private void exportTo(ExportTable table, String exportDir, Map<String, Object> body) {
        Path directory = (exportDir == null || exportDir.isBlank())
                ? Path.of(System.getProperty("user.home"), "Desktop")
                : Path.of(exportDir);
        try {
            Path file = exportManager.write(table, ExportFormat.EXCEL, directory);
            log.info("导出完成: file={}, rows={}", file, table.rowCount());
            body.put("exportFile", file.toString());
            body.put("exportRows", table.rowCount());
        } catch (RuntimeException e) {
            log.warn("导出失败: dir={}, {}", directory, e.getMessage());
            body.put("exportError", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /**
     * 入参不合法：直接说明原因，不进入浏览器。
     */
    private Map<String, Object> invalidRequestBody(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", false);
        body.put("invalidRequest", true);
        body.put("message", message);
        return body;
    }
}
