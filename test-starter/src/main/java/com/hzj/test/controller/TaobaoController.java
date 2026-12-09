package com.hzj.test.controller;

import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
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
            // 目录可直接传给 write：ExportManager 会判断是目录还是文件，并自动拼上「商品列表.xlsx」
            ExportTable table = ProductExports.items(result.getItems());
            Path directory = (exportDir == null || exportDir.isBlank())
                    ? Path.of(System.getProperty("user.home"), "Desktop")
                    : Path.of(exportDir);
            try {
                Path file = exportManager.write(table, ExportFormat.EXCEL, directory);
                log.info("导出完成: file={}, rows={}", file, table.rowCount());
                body.put("exportFile", file.toString());
                body.put("exportRows", table.rowCount());
            } catch (RuntimeException e) {
                // 导出失败不影响已采到的数据，按本接口约定放进返回值
                log.warn("导出失败: dir={}, {}", directory, e.getMessage());
                body.put("exportError", e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }

        return body;
    }

    /**
     * 商品详情采集：传入商品详情页地址或商品 id，出现滑块时同样可等待人工处理。
     *
     * <p><b>推荐传 {@code itemId}</b>。详情页地址里通常带好几个 {@code &}，一旦作为 query
     * 参数传入而没有整体 URL 编码，{@code &} 会被当成参数分隔符，后面的 {@code id}
     * 就丢了；天猫对没有 id 的详情页返回 {@code 204 No Content}，Chromium 把主文档 204
     * 视为导航取消，Playwright 侧只看到 {@code net::ERR_ABORTED}，完全看不出是丢参。</p>
     *
     * @param url      详情页完整地址，与 itemId 二选一
     * @param itemId   商品 id（纯数字），优先级高于 url
     * @param humanWaitSeconds 出现人机校验时的等待秒数
     * @param cdpEndpoint      本次任务要接管的 CDP 端点
     * @return 商品详情，或结构化的失败原因
     */
    @GetMapping("/detail")
    public Object detail(@RequestParam(value = "url", required = false) String url,
                         @RequestParam(value = "itemId", required = false) String itemId,
                         @RequestParam(value = "humanWaitSeconds",
                                 defaultValue = "" + DEFAULT_HUMAN_WAIT_SECONDS) long humanWaitSeconds,
                         @RequestParam(value = "cdpEndpoint", required = false) String cdpEndpoint) {
        String target;
        try {
            target = resolveDetailUrl(url, itemId);
        } catch (IllegalArgumentException e) {
            log.warn("淘宝详情参数不合法: {}", e.getMessage());
            return invalidRequestBody(e.getMessage());
        }
        try {
            ProductDetail item = siteAdapter.detail(target, taskOptions(humanWaitSeconds, cdpEndpoint));
            log.info("淘宝详情完成: url={}, title={}", target, item == null ? null : item.getTitle());
            return item;
        } catch (HumanChallengeException e) {
            return needHumanBody(e);
        } catch (TaobaoLoginRequiredException e) {
            return needLoginBody(e);
        }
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
                    "url 里找不到商品 id。最可能的原因是把完整详情页地址作为 query 参数传入时"
                            + "没有整体 URL 编码，& 被当成了参数分隔符，id 及之后的参数全部丢失。"
                            + "正确做法：用 curl --data-urlencode 传 url，或直接改传 itemId。"
                            + "当前收到的地址: " + target);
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
