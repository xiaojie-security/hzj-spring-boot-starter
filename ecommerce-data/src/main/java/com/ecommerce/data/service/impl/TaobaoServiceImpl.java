package com.ecommerce.data.service.impl;

import com.ecommerce.data.domain.dto.DetailRequest;
import com.ecommerce.data.domain.dto.PagesDetailRequest;
import com.ecommerce.data.domain.dto.PagesRequest;
import com.ecommerce.data.domain.dto.SearchRequest;
import com.ecommerce.data.service.TaobaoService;
import com.ecommerce.data.support.ExportSupport;
import com.ecommerce.data.domain.vo.DetailVO;
import com.ecommerce.data.domain.vo.PagesDetailVO;
import com.ecommerce.data.domain.vo.PagesVO;
import com.ecommerce.data.domain.vo.SearchVO;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoDetailOptions;
import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.core.taobao.export.TaobaoExports;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 淘宝采集业务实现。
 *
 * <p>这一层做四件事：校验入参、把 DTO 翻成 Starter 的选项对象、调用适配器、
 * 把结果映射成 VO 并按需导出。采集逻辑（选择器、翻页、风控识别）全在
 * {@link TaobaoSiteAdapter} 里，本类不含任何页面知识 —— 否则站点改版时要改两处。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaobaoServiceImpl implements TaobaoService {

    /**
     * 详情页地址前缀，用于按 itemId 直接拼地址。
     */
    private static final String DETAIL_URL_PREFIX = "https://detail.tmall.com/item.htm?id=";

    /**
     * 从详情页地址里识别商品 id 的位置。
     */
    private static final Pattern ITEM_ID_IN_URL = Pattern.compile("[?&]id=\\d+");

    /**
     * itemId 的合法形状：纯数字，长度上限按淘宝现有 id 量级留足余量。
     */
    private static final Pattern ITEM_ID_PATTERN = Pattern.compile("\\d{1,20}");

    private final TaobaoSiteAdapter siteAdapter;

    private final TaskNotifier notifier;

    private final ExportSupport exportSupport;

    @Override
    public SearchVO search(SearchRequest request) {
        // 导出格式先校验：写错了要在进浏览器之前失败，不能采完才发现
        exportSupport.validate(request.getExport());
        String keyword = requireKeyword(request.getKeyword());
        List<TaobaoItem> items = siteAdapter.search(keyword, request.getPageNo(),
                taskOptions(request.getHumanWaitSeconds()));
        log.info("淘宝搜索完成: keyword={}, pageNo={}, size={}", keyword, request.getPageNo(), items.size());
        return SearchVO.builder()
                .keyword(keyword)
                .pageNo(request.getPageNo())
                .total(items.size())
                .items(items)
                .export(exportSupport.write(TaobaoExports.items(keyword, items), request.getExport()))
                .build();
    }

    @Override
    public PagesVO pages(PagesRequest request) {
        exportSupport.validate(request.getExport());
        String keyword = requireKeyword(request.getKeyword());
        PaginationResult<TaobaoItem> result = siteAdapter.searchPages(keyword, pageOptions(
                request.getStartPage(), request.getEndPage(),
                request.getPageIntervalMs(), request.isStopOnEmptyPage(),
                request.getHumanWaitSeconds()));
        log.info("淘宝分页完成: keyword={}, {}~{}, completed={}, size={}, 断点={}",
                keyword, result.getStartPage(), result.getEndPage(), result.isCompleted(),
                result.getItems().size(), result.nextStartPage());
        return PagesVO.builder()
                .taskId(result.getTaskId())
                .startPage(result.getStartPage())
                .endPage(result.getEndPage())
                .lastSuccessPage(result.getLastSuccessPage())
                .nextStartPage(result.nextStartPage())
                .completed(result.isCompleted())
                .incomplete(result.isIncomplete())
                .pagesAttempted(result.getPagesAttempted())
                .costMillis(result.getCostMillis())
                .totalItems(result.getItems().size())
                .errorType(result.getErrorType())
                .errorMessage(result.getErrorMessage())
                .pages(result.getPages())
                .items(result.getItems())
                .export(exportSupport.write(TaobaoExports.items(keyword, result.getItems()),
                        request.getExport()))
                .build();
    }

    @Override
    public PagesDetailVO pagesWithDetail(PagesDetailRequest request) {
        exportSupport.validate(request.getExport());
        String keyword = requireKeyword(request.getKeyword());
        PaginationResult<TaobaoItemWithDetail> result = siteAdapter.searchPagesWithDetail(
                keyword,
                pageOptions(request.getStartPage(), request.getEndPage(),
                        request.getPageIntervalMs(), request.isStopOnEmptyPage(),
                        request.getHumanWaitSeconds()),
                detailOptions(request));
        long filled = result.getItems().stream().filter(TaobaoItemWithDetail::hasDetail).count();
        long failed = result.getItems().stream().filter(TaobaoItemWithDetail::detailFailed).count();
        long needHuman = result.getItems().stream().filter(TaobaoItemWithDetail::needsHuman).count();
        long needLogin = result.getItems().stream().filter(TaobaoItemWithDetail::needsLogin).count();
        log.info("淘宝分页+详情完成: keyword={}, {}~{}, 列表 {} 条, 详情 {} 条, 失败 {} 条",
                keyword, result.getStartPage(), result.getEndPage(),
                result.getItems().size(), filled, failed);
        return PagesDetailVO.builder()
                .taskId(result.getTaskId())
                .startPage(result.getStartPage())
                .endPage(result.getEndPage())
                .lastSuccessPage(result.getLastSuccessPage())
                .nextStartPage(result.nextStartPage())
                .completed(result.isCompleted())
                .incomplete(result.isIncomplete())
                .pagesAttempted(result.getPagesAttempted())
                .costMillis(result.getCostMillis())
                .totalItems(result.getItems().size())
                .detailFilled(filled)
                .detailFailed(failed)
                .detailNeedsHuman(needHuman)
                .detailNeedsLogin(needLogin)
                .errorType(result.getErrorType())
                .errorMessage(result.getErrorMessage())
                .pages(result.getPages())
                .items(result.getItems())
                .export(exportSupport.write(TaobaoExports.withDetailsOf(keyword, result.getItems()),
                        request.getExport()))
                .build();
    }

    @Override
    public DetailVO detail(DetailRequest request) {
        exportSupport.validate(request.getExport());
        String target = resolveDetailUrl(request.getUrl(), request.getItemId());
        TaobaoDetail detail = siteAdapter.detail(target,
                taskOptions(request.getHumanWaitSeconds()),
                TaobaoDetailOptions.builder()
                        .fetchReviews(request.isFetchReviews())
                        .reviewLimit(request.getReviewLimit())
                        .fetchParams(request.isFetchParams())
                        .fetchDescImages(request.isFetchDescImages())
                        .build());
        log.info("淘宝详情完成: url={}, title={}", target, detail == null ? null : detail.getTitle());
        return DetailVO.builder()
                .detail(detail)
                .export(exportSupport.write(detail == null ? null : TaobaoExports.detail(detail),
                        request.getExport()))
                .build();
    }

    /**
     * 归一化详情页地址：优先按 itemId 拼地址，其次校验 url 里确实带着商品 id。
     *
     * <p>刻意做成快速失败。丢参后的表现是 {@code ERR_ABORTED} 或一个空白页，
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
            if (!ITEM_ID_PATTERN.matcher(trimmed).matches()) {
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
     * 校验关键词非空。
     *
     * <p>{@code @NotBlank} 已经挡了一层，这里再挡一次是因为
     * {@code TaobaoServiceImpl} 也可能被定时任务直接调用，绕过 Controller 就绕过了校验。
     * 空白关键词发到淘宝只会得到一页推荐商品，采回来的是垃圾数据。</p>
     *
     * @param keyword 原始关键词
     * @return 去首尾空白后的关键词
     * @throws IllegalArgumentException 关键词为空
     */
    private String requireKeyword(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            throw new IllegalArgumentException("keyword 不能为空");
        }
        return keyword.trim();
    }

    /**
     * 组装分页选项。
     *
     * @param startPage       起始页
     * @param endPage         结束页
     * @param pageIntervalMs  页间隔（毫秒）
     * @param stopOnEmptyPage 空页是否提前结束
     * @param humanWaitSeconds 人工等待秒数
     * @return 分页任务选项
     */
    private PlaywrightPageTaskOptions pageOptions(int startPage, int endPage, long pageIntervalMs,
                                                 boolean stopOnEmptyPage, long humanWaitSeconds) {
        return PlaywrightPageTaskOptions.builder()
                .startPage(startPage)
                .endPage(endPage)
                .pageInterval(pageIntervalMs)
                .stopOnEmptyPage(stopOnEmptyPage)
                .taskOptions(taskOptions(humanWaitSeconds))
                .build();
    }

    /**
     * 组装详情选项。
     *
     * @param request 组合采集请求
     * @return 详情采集选项
     */
    private TaobaoDetailOptions detailOptions(PagesDetailRequest request) {
        return TaobaoDetailOptions.builder()
                .fetchReviews(request.isFetchReviews())
                .reviewLimit(request.getReviewLimit())
                .fetchParams(request.isFetchParams())
                .fetchDescImages(request.isFetchDescImages())
                .detailRetries(request.getDetailRetries())
                .intervalMillis(request.getDetailIntervalMs())
                .stopOnChallenge(request.isStopOnChallenge())
                .stopOnLoginRequired(request.isStopOnLoginRequired())
                .build();
    }

    /**
     * 构造任务选项：只剩人工等待。
     *
     * <p>接管端点已归启动期配置，这里不再携带任何选址信息。</p>
     *
     * @param humanWaitSeconds 人工等待秒数，小于等于 0 表示不等待
     * @return 任务选项
     */
    private PlaywrightTaskOptions taskOptions(long humanWaitSeconds) {
        return humanWaitSeconds > 0
                ? PlaywrightTaskOptions.humanWait(Duration.ofSeconds(humanWaitSeconds), notifier)
                : PlaywrightTaskOptions.defaults();
    }
}
