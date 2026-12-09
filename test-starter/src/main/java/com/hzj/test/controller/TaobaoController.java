package com.hzj.test.controller;

import com.hzj.ecommerce.core.taobao.adapter.TaobaoDetailOptions;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.core.taobao.export.TaobaoExports;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.ExportTable;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.test.dto.DetailRequest;
import com.hzj.test.dto.PagesDetailRequest;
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
            List<TaobaoItem> items = siteAdapter.search(keyword, pageNo, options);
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
        PaginationResult<TaobaoItem> result = siteAdapter.searchPages(keyword, pageOptions);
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
            exportTo(TaobaoExports.items(result.getItems()), exportDir, body);
        }

        return body;
    }

    /**
     * 分页采集列表，并对每项补采详情（一次调用拿到「列表 + 详情」）。
     *
     * <p><b>为什么是 POST + JSON body</b>：这里一开详情就有十几个开关，且
     * {@code cdpEndpoint} 带 {@code ://}、{@code keyword} 还可能含空格与中文，
     * 塞进 query string 需要逐层编码，每加一个开关都得改接口签名。放进 body 后
     * 这些都是普通字符，未传的字段自动取 {@link PagesDetailRequest} 上的默认值。</p>
     *
     * <p><b>默认只采详情页核心区</b>：标题、价格、店铺、规格、SKU、图集这些首屏就有的字段，
     * 成本为零。评价 / 参数信息 / 图文详情属于三个扩展页签，各有开关、默认全关：
     * {@code fetchReviews}（+2~4 秒）、{@code fetchParams}（+1~2 秒）、
     * {@code fetchDescImages}（固定 +6 秒以上）。</p>
     *
     * <p><b>没有「每页补几条」的参数</b>：这个接口的语义就是「列表里每个商品配一份详情」，
     * 一对一是定义不是参数。只想要前 N 条，拿到结果后自己截断。</p>
     *
     * <p>其余可调项：{@code detailRetries}（单条失败重试次数）、{@code detailIntervalMs}
     * （两条详情之间的间隔）、{@code stopOnChallenge} / {@code stopOnLoginRequired}
     * （命中校验/登录失效时是否停掉本页剩余详情）。</p>
     *
     * <p>命中人机校验时详情会被跳过并标 {@code detailError=challenge:...}，
     * 列表数据照常返回；人工解开后用 {@code /taobao/detail} 按 itemId 补即可。</p>
     *
     * <p>传 {@code exportPath=true} 可把结果导成 Excel：一行一个商品，
     * 列表字段与详情字段分别带 {@code 列表-} / {@code 详情-} 前缀并排，
     * 中间三列（{@code 详情-状态/错误/耗时}）用来说明详情段为什么是空的。</p>
     *
     * @param request 组合采集请求体，{@code keyword} 必填
     * @return 采集结果、断点信息与每条列表项及其详情
     */
    @PostMapping("/pages-detail")
    public Object pagesWithDetail(@RequestBody PagesDetailRequest request) {
        String keyword = request.getKeyword();
        if (!StringUtils.hasText(keyword)) {
            log.warn("淘宝分页+详情参数不合法: keyword 为空");
            return invalidRequestBody("keyword 不能为空");
        }
        PlaywrightPageTaskOptions pageOptions = PlaywrightPageTaskOptions.builder()
                .startPage(request.getStartPage())
                .endPage(request.getEndPage())
                .pageInterval(request.getPageIntervalMs())
                .stopOnEmptyPage(request.isStopOnEmptyPage())
                .taskOptions(taskOptions(request.getHumanWaitSeconds(), request.getCdpEndpoint()))
                .build();
        TaobaoDetailOptions detailOptions = TaobaoDetailOptions.builder()
                .fetchReviews(request.isFetchReviews())
                .reviewLimit(request.getReviewLimit())
                .fetchParams(request.isFetchParams())
                .fetchDescImages(request.isFetchDescImages())
                .detailRetries(request.getDetailRetries())
                .stopOnChallenge(request.isStopOnChallenge())
                .stopOnLoginRequired(request.isStopOnLoginRequired())
                .intervalMillis(request.getDetailIntervalMs())
                .build();
        PaginationResult<TaobaoItemWithDetail> result =
                siteAdapter.searchPagesWithDetail(keyword, pageOptions, detailOptions);
        long withDetail = result.getItems().stream().filter(TaobaoItemWithDetail::hasDetail).count();
        long failed = result.getItems().stream().filter(TaobaoItemWithDetail::detailFailed).count();
        long needHuman = result.getItems().stream().filter(TaobaoItemWithDetail::needsHuman).count();
        long needLogin = result.getItems().stream().filter(TaobaoItemWithDetail::needsLogin).count();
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
        body.put("fetchReviews", request.isFetchReviews());
        body.put("fetchParams", request.isFetchParams());
        body.put("fetchDescImages", request.isFetchDescImages());
        body.put("errorType", result.getErrorType());
        body.put("errorMessage", result.getErrorMessage());
        body.put("pages", result.getPages());
        body.put("items", result.getItems());

        if (request.isExportPath()) {
            exportTo(TaobaoExports.withDetailsOf(keyword, result.getItems()),
                    request.getExportDir(), body);
        }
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
     * <p>默认只采核心区（标题、价格、店铺、规格、SKU、图集、视频，来自首屏内嵌 JSON）。
     * 评价 / 参数信息 / 图文详情三个扩展页签各有开关、默认全关：
     * {@code fetchReviews}（+2~4 秒，条数由 {@code reviewLimit} 控制）、
     * {@code fetchParams}（+1~2 秒）、{@code fetchDescImages}（固定 +6 秒以上）。</p>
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
        TaobaoDetail item;
        try {
            item = siteAdapter.detail(target,
                    taskOptions(request.getHumanWaitSeconds(), request.getCdpEndpoint()),
                    TaobaoDetailOptions.builder()
                            .fetchReviews(request.isFetchReviews())
                            .reviewLimit(request.getReviewLimit())
                            .fetchParams(request.isFetchParams())
                            .fetchDescImages(request.isFetchDescImages())
                            .build());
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
        exportTo(TaobaoExports.detail(item), request.getExportDir(), body);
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
            Path file = exportManager.write(table, ExportFormat.JSON, directory);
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
