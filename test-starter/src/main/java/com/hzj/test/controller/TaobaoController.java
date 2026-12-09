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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    private final TaobaoSiteAdapter siteAdapter;

    private final TaskNotifier notifier;

    private final ExportManager exportManager;

    /**
     * 单页搜索：出现滑块时通知并原地等人工拖动，解开后继续。
     */
    @GetMapping("/search")
    public Object search(@RequestParam("keyword") String keyword,
                         @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
                         @RequestParam(value = "humanWaitSeconds",
                                 defaultValue = "" + DEFAULT_HUMAN_WAIT_SECONDS) long humanWaitSeconds) {
        PlaywrightTaskOptions options = taskOptions(humanWaitSeconds);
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
                        @RequestParam(value = "exportDir", required = false) String exportDir
                        ) {
        PlaywrightPageTaskOptions pageOptions = PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .pageInterval(pageIntervalMs)
                .stopOnEmptyPage(stopOnEmptyPage)
                .taskOptions(taskOptions(humanWaitSeconds))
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
     * 商品详情采集：传入商品详情页地址，出现滑块时同样可等待人工处理。
     */
    @GetMapping("/detail")
    public Object detail(@RequestParam("url") String url,
                         @RequestParam(value = "humanWaitSeconds",
                                 defaultValue = "" + DEFAULT_HUMAN_WAIT_SECONDS) long humanWaitSeconds) {
        try {
            ProductDetail item = siteAdapter.detail(url, taskOptions(humanWaitSeconds));
            log.info("淘宝详情完成: url={}, title={}", url, item == null ? null : item.getTitle());
            return item;
        } catch (HumanChallengeException e) {
            return needHumanBody(e);
        } catch (TaobaoLoginRequiredException e) {
            return needLoginBody(e);
        }
    }

    /**
     * 构造本次任务选项：humanWaitSeconds 大于 0 时走人工接管，否则不等待。
     */
    private PlaywrightTaskOptions taskOptions(long humanWaitSeconds) {
        return humanWaitSeconds > 0
                ? PlaywrightTaskOptions.humanWait(Duration.ofSeconds(humanWaitSeconds), notifier)
                : PlaywrightTaskOptions.defaults();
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
}
