package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.adapter.AbstractSiteAdapter;
import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailParser;
import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailScripts;
import com.hzj.ecommerce.core.taobao.detector.TaobaoDetectors;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItem;
import com.hzj.ecommerce.core.taobao.entity.TaobaoItemWithDetail;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.ChallengeGuard;
import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PageTurner;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 淘宝站点适配器：把淘宝搜索页 / 详情页翻译成<b>淘宝自己的</b>模型
 * （{@link TaobaoItem} / {@link TaobaoDetail} / {@link TaobaoItemWithDetail}）。
 *
 * <h2>只做适配，不做绕过</h2>
 * <ul>
 *     <li>验证码、滑块只识别不破解：命中后抛 {@code HumanChallengeException}；
 *         传 {@code PlaywrightTaskOptions.humanWait(...)} 时改为「通知 → 原地等人工 → 继续」；</li>
 *     <li>登录态失效抛 {@link TaobaoLoginRequiredException}，提示人工登录并更新 storageState；</li>
 *     <li>翻页节奏由调用方控制，本类只按页码拼地址，不并发、不加速。</li>
 * </ul>
 *
 * <h2>详情页按区域采集</h2>
 * <p>核心区（标题、价格、店铺、规格、SKU、图集、视频）来自首屏内嵌 JSON，总是采；
 * 评价 / 参数信息 / 图文详情属于三个扩展页签，由 {@link TaobaoDetailOptions} 的开关控制，
 * 默认全关。代价与实现见各字段说明。</p>
 *
 * <p><b>上线前务必校准选择器</b>：先用 {@code snapshot(url)} 确认命中，再跑正式采集。
 * 淘宝列表页改版频繁，选择器失效时本类会显式抛错，而不是静默返回 0 条。</p>
 */
public class TaobaoSiteAdapter extends AbstractSiteAdapter {

    /**
     * 站点短码，写入 {@code siteId}。
     */
    public static final String SITE_ID = "taobao";

    /**
     * 站点名称，写入 {@code siteName}。
     */
    public static final String SITE_NAME = "淘宝";

    private static final Logger log = LoggerFactory.getLogger(TaobaoSiteAdapter.class);

    /**
     * 人工处理验证码时的轮询间隔：2 秒看一眼弹层是否消失。
     */
    private static final double HUMAN_POLL_MILLIS = 2000;

    /**
     * 失败诊断里正文片段的最大长度，够定位问题又不刷屏。
     */
    private static final int DIAGNOSTIC_TEXT_LIMIT = 160;

    /**
     * 登录页域名特征，命中即认为登录态失效。
     */
    private static final List<String> LOGIN_HOSTS = List.of("login.taobao.com", "login.tmall.com");

    /**
     * 商品 ID：详情页地址里的 {@code id=} 参数。
     */
    private static final Pattern ITEM_ID_PATTERN = Pattern.compile("[?&]id=(\\d+)");

    /**
     * 从商品节点内部 HTML 里兜底找商品链接。
     */
    private static final Pattern HREF_PATTERN = Pattern.compile("href=\"([^\"]+)\"");

    private final TaobaoSelectors selectors;
    private final List<ChallengeDetector> challengeDetectors;

    /**
     * 使用默认选择器与默认检测器列表。
     *
     * @param playwrightService 通用采集服务
     */
    public TaobaoSiteAdapter(PlaywrightService playwrightService) {
        this(playwrightService, null, null);
    }

    /**
     * 自定义选择器与检测器列表。
     *
     * <p>列表顺序即执行顺序。{@code null} 表示按 {@link TaobaoSelectors} 里的站点特征构建
     * 默认的两个（人机校验 + 验证码）；传空列表表示这个适配器不做任何检测。</p>
     *
     * @param playwrightService  通用采集服务
     * @param selectors          站点选择器，为空时用 {@link TaobaoSelectors#defaults()}
     * @param challengeDetectors 检测器列表，null 时用站点默认的两个
     */
    public TaobaoSiteAdapter(PlaywrightService playwrightService,
                             TaobaoSelectors selectors,
                             List<ChallengeDetector> challengeDetectors) {
        super(playwrightService);
        this.selectors = selectors == null ? TaobaoSelectors.defaults() : selectors;
        this.challengeDetectors = challengeDetectors == null
                ? TaobaoDetectors.defaults(this.selectors)
                : List.copyOf(challengeDetectors);
    }

    @Override
    public String siteId() {
        return SITE_ID;
    }

    @Override
    public String siteName() {
        return SITE_NAME;
    }

    /**
     * 搜索地址：偏移量按「页码 - 1」乘以每页条数计算。
     */
    protected String searchUrl(String keyword, int pageNo) {
        String encoded = URLEncoder.encode(keyword == null ? "" : keyword, StandardCharsets.UTF_8)
                .replace("+", "%20");
        int safePage = Math.max(1, pageNo);
        int offset = (safePage - 1) * Math.max(1, selectors.getPageSize());
        return selectors.getSearchUrlTemplate()
                .replace("{keyword}", encoded)
                .replace("{offset}", String.valueOf(offset))
                .replace("{page}", String.valueOf(safePage));
    }

    /**
     * 商品列表项选择器。
     */
    protected String itemSelector() {
        return selectors.getItemSelector();
    }

    // ------------------------------------------------------------------
    // 列表采集
    // ------------------------------------------------------------------

    /**
     * 采集单页搜索结果，按任务选项选址与处理失败。
     *
     * @param keyword     关键词
     * @param pageNo      页码，从 1 开始
     * @param taskOptions 任务选项，可为空（为空时失败直接抛出）
     * @return 本页商品
     */
    @Override
    public List<TaobaoItem> search(String keyword, int pageNo, PlaywrightTaskOptions taskOptions) {
        Function<PlaywrightPage, List<TaobaoItem>> action = page -> {
            page.open(searchUrl(keyword, pageNo));
            return parseCurrentPage(page, pageNo, taskOptions);
        };
        return taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
    }

    /**
     * 采集单页搜索结果，不带任务选项：走静态配置、失败即抛出。
     *
     * <p>协变覆盖接口的默认方法 —— 拿到 {@code List<TaobaoItem>} 而不是 {@code List<?>}，
     * 调用方不必再强转。</p>
     *
     * @param keyword 关键词
     * @param pageNo  页码，从 1 开始
     * @return 本页商品
     */
    @Override
    public List<TaobaoItem> search(String keyword, int pageNo) {
        return search(keyword, pageNo, null);
    }

    /**
     * 按页码区间分页采集：单页失败按选项预算重试，失败时返回断点而不抛异常。
     *
     * <p><b>翻页靠点击，不靠地址。</b>新版搜索页的分页状态只活在前端内存里，
     * 直接打开 {@code ?page=2} 会被重置回第 1 页（实测 47 条里 46 条与第 1 页重复），
     * 所以这里交给 {@link TaobaoPageTurner}：第 1 页正常打开，之后滚动到底点「下一页」。
     * 想改回地址分页，把 {@code TaobaoSelectors#pageTurnMode} 设为
     * {@link com.hzj.ecommerce.core.taobao.selector.PageTurnMode#NAVIGATE} 即可。</p>
     *
     * <p>去重按 {@code siteId + itemId}：淘宝翻到结果集末尾会循环回前面的商品，
     * 某一页全是已采过的商品时会被当作「没有新数据」，配合
     * {@code stopOnEmptyPage=true} 自然结束遍历，不会一直翻到 {@code endPage}。</p>
     *
     * @param keyword 关键词
     * @param options 分页选项，可为空（等价于只采第 1 页）
     * @return 采集结果与断点信息
     */
    @Override
    public PaginationResult<TaobaoItem> searchPages(String keyword, PlaywrightPageTaskOptions options) {
        Set<String> seen = new HashSet<>();
        PlaywrightTaskOptions taskOptions = options == null ? null : options.getTaskOptions();
        int startPage = options == null ? 1 : options.getStartPage();
        int endPage = options == null ? startPage : options.getEndPage();
        int[] rawTotal = {0};
        long startedAt = System.currentTimeMillis();
        log.info("列表采集开始: keyword=\"{}\", 页码 {}→{}, 首页地址={}",
                keyword, startPage, endPage, searchUrl(keyword, startPage));
        PaginationResult<TaobaoItem> result = playwrightService.paginate(options,
                pageNo -> searchUrl(keyword, pageNo),
                pageTurner(keyword),
                (page, pageNo) -> {
                    List<TaobaoItem> parsed = parseCurrentPage(page, pageNo, taskOptions);
                    List<TaobaoItem> fresh = retainNew(parsed, seen);
                    rawTotal[0] += parsed.size();
                    // 每页都报一次：翻页靠点击，一旦点击没生效，这里会连续几页「新增 0 条」，
                    // 比等到最后看总数更好定位
                    log.info("第 {} 页: 解析 {} 条, 新增 {} 条, 累计 {} 条",
                            pageNo, parsed.size(), fresh.size(), seen.size());
                    return fresh;
                });
        int deduped = result.getItems().size();
        if (rawTotal[0] > deduped) {
            log.info("列表去重: 原始 {} 条, 去重后 {} 条, 剔除重复 {} 条",
                    rawTotal[0], deduped, rawTotal[0] - deduped);
        }
        log.info("列表采集结束: 页码 {}-{}, 尝试 {} 页, 完成={}, 共 {} 条, 耗时 {} ms",
                result.getStartPage(), result.getEndPage(), result.getPagesAttempted(),
                result.isCompleted(), deduped, System.currentTimeMillis() - startedAt);
        if (!result.isCompleted() && result.getErrorMessage() != null) {
            log.warn("列表采集中断: 停在 {} 页, 原因: {}", result.getLastSuccessPage(), result.getErrorMessage());
        }
        return result;
    }

    /**
     * 创建本次分页用的翻页动作。
     *
     * <p>每次分页都要新建一个：它内部记着「当前停在第几页」，跨任务复用会把游标带串。</p>
     */
    private PageTurner pageTurner(String keyword) {
        return new TaobaoPageTurner(searchUrl(keyword, 1), selectors);
    }

    /**
     * 分页采集列表并逐项补采详情，详情配置取默认值（只采核心区）。
     *
     * @param keyword 关键词
     * @param options 分页选项，可为空（等价于只采第 1 页）
     * @return 带详情的采集结果与断点信息
     */
    public PaginationResult<TaobaoItemWithDetail> searchPagesWithDetail(String keyword,
                                                                        PlaywrightPageTaskOptions options) {
        return searchPagesWithDetail(keyword, options, TaobaoDetailOptions.defaults());
    }

    /**
     * 分页采集列表并逐项补采详情 —— 淘宝专属的增强方法，不在 {@code SiteAdapter} 契约里。
     *
     * <p><b>列表里每个商品配一份详情，一条不多一条不少</b>：这就是方法本身的语义，
     * 所以不再有「每页补 N 条」的限额。要少采，由调用方拿到结果后自己筛 ——
     * 采一半再返回一半，看起来是成功，实际是静默丢数据。</p>
     *
     * <p>其余行为：</p>
     * <ul>
     *     <li><b>分两个阶段</b>：先把列表全部翻完，再单独开一个页面逐条采详情。
     *         原因是翻页靠点击，分页状态活在列表页的内存里 —— 采详情时导航走，
     *         回来分页就重置到第 1 页了。两阶段把「翻页」和「采详情」彻底解耦；</li>
     *     <li>详情采失败<b>不会</b>让某一页变成失败页：异常一律不外抛，只写进 {@code detailError}，
     *         否则分页骨架会把 collector 异常当整页失败并重试，导致重复采列表页、断点回退；</li>
     *     <li>采哪些区域由 {@link TaobaoDetailOptions} 决定，默认只采核心区。</li>
     * </ul>
     *
     * @param keyword       关键词
     * @param options       分页选项，可为空（等价于只采第 1 页）
     * @param detailOptions 详情配置，为空时取默认值
     * @return 带详情的采集结果与断点信息
     */
    public PaginationResult<TaobaoItemWithDetail> searchPagesWithDetail(String keyword,
                                                                        PlaywrightPageTaskOptions options,
                                                                        TaobaoDetailOptions detailOptions) {
        TaobaoDetailOptions effective = detailOptions == null
                ? TaobaoDetailOptions.defaults()
                : detailOptions;
        PlaywrightTaskOptions taskOptions = options == null ? null : options.getTaskOptions();

        log.info("组合采集开始: keyword=\"{}\", 详情区域[参数={}, 评价={}{}, 图文={}], 单条重试={}, 详情间隔={} ms",
                keyword, effective.isFetchParams(),
                effective.isFetchReviews(),
                effective.isFetchReviews() ? "(上限 " + effective.getReviewLimit() + " 条)" : "",
                effective.isFetchDescImages(),
                effective.getDetailRetries(), effective.getIntervalMillis());

        // 阶段一：翻完列表。这一步独占页面，中途绝不能导航走，否则分页状态会丢。
        PaginationResult<TaobaoItem> listResult = searchPages(keyword, options);

        // 阶段二：列表页已关闭，另起页面逐条采详情，不回写列表页任何状态。
        long detailStartedAt = System.currentTimeMillis();
        List<TaobaoItemWithDetail> rows = attachDetailsInFreshPage(
                listResult.getItems(), taskOptions, effective);
        long detailCostMillis = System.currentTimeMillis() - detailStartedAt;

        PaginationResult<TaobaoItemWithDetail> result = PaginationResult.<TaobaoItemWithDetail>builder()
                .taskId(listResult.getTaskId())
                .startPage(listResult.getStartPage())
                .endPage(listResult.getEndPage())
                .lastSuccessPage(listResult.getLastSuccessPage())
                .completed(listResult.isCompleted())
                .pagesAttempted(listResult.getPagesAttempted())
                .items(rows)
                .pages(listResult.getPages())
                .errorType(listResult.getErrorType())
                .errorMessage(listResult.getErrorMessage())
                .error(listResult.getError())
                .costMillis(listResult.getCostMillis() + detailCostMillis)
                .build();
        long detailRows = result.getItems().stream().filter(TaobaoItemWithDetail::hasDetail).count();
        long failedRows = result.getItems().stream().filter(TaobaoItemWithDetail::detailFailed).count();
        log.info("淘宝分页+详情完成: keyword={}, 列表 {} 条, 详情 {} 条, 失败 {} 条, "
                        + "列表耗时 {} ms, 详情耗时 {} ms",
                keyword, result.getItems().size(), detailRows, failedRows,
                listResult.getCostMillis(), detailCostMillis);
        return result;
    }

    /**
     * 在一个新页面上顺序补采详情。
     *
     * <p>列表为空时干脆不开页面 —— 空结果通常是关键词没命中，开一次浏览器毫无收益。</p>
     */
    private List<TaobaoItemWithDetail> attachDetailsInFreshPage(List<TaobaoItem> items,
                                                               PlaywrightTaskOptions taskOptions,
                                                               TaobaoDetailOptions options) {
        if (items.isEmpty()) {
            return List.of();
        }
        Function<PlaywrightPage, List<TaobaoItemWithDetail>> action =
                page -> attachDetails(page, items, taskOptions, options);
        return taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
    }

    /**
     * 对一页列表逐条补采详情。包内可见，便于用 Mock 页面做单测。
     *
     * <p>三条硬约束（与改造前一致，只是不再有额度）：</p>
     * <ol>
     *     <li><b>异常一律不外抛</b>：分页骨架把 collector 的异常当作整页失败并重试；</li>
     *     <li><b>返回条数与入参条数一致</b>：没有详情地址的条目也保留，避免调用方无法区分
     *         「这页只有 3 件」和「这页 10 件里只采到 3 件」；</li>
     *     <li><b>命中人机校验 / 登录失效默认停本页剩余条目</b>：逐条硬等人工会雪崩。</li>
     * </ol>
     *
     * @param page        当前页面（列表页已解析完毕，可安全导航走）
     * @param items       本页列表数据
     * @param taskOptions 任务选项，可为空
     * @param options     详情配置
     * @return 与 {@code items} 等长的组合结果
     */
    List<TaobaoItemWithDetail> attachDetails(PlaywrightPage page, List<TaobaoItem> items,
                                             PlaywrightTaskOptions taskOptions,
                                             TaobaoDetailOptions options) {
        List<TaobaoItemWithDetail> rows = new ArrayList<>(items.size());
        int total = items.size();
        int attempted = 0;
        int success = 0;
        boolean stopRest = false;
        long startedAt = System.currentTimeMillis();
        log.info("详情补采开始: 共 {} 条, 逐条串行采集", total);
        for (int i = 0; i < total; i++) {
            TaobaoItem item = items.get(i);
            TaobaoItemWithDetail row = new TaobaoItemWithDetail(item);
            rows.add(row);
            String url = item == null ? null : item.getUrl();
            if (url == null || url.isBlank() || stopRest) {
                log.info("[{}/{}] id={} 跳过: {}", i + 1, total, itemIdOf(item),
                        stopRest ? "本批已停止（校验/登录）" : "无详情地址");
                continue;
            }
            if (attempted > 0 && !sleep(options.getIntervalMillis())) {
                Thread.currentThread().interrupt();
                row.setDetailError("interrupted: 等待详情采集间隔时线程被中断");
                stopRest = true;
                continue;
            }
            long itemStartedAt = System.currentTimeMillis();
            try {
                stopRest = collectOneDetail(page, url, taskOptions, options, row);
            } finally {
                row.setDetailCostMillis(System.currentTimeMillis() - itemStartedAt);
            }
            attempted++;
            if (row.hasDetail()) {
                success++;
            }
            log.info("[{}/{}] id={} {} 耗时 {} ms", i + 1, total, itemIdOf(item),
                    describeRow(row), row.getDetailCostMillis());
        }
        long cost = System.currentTimeMillis() - startedAt;
        int failed = (int) rows.stream().filter(TaobaoItemWithDetail::detailFailed).count();
        log.info("详情补采结束: 共 {} 条, 尝试 {} 条, 成功 {} 条, 失败 {} 条, 跳过 {} 条, "
                        + "平均 {} ms/条, 总耗时 {} ms",
                total, attempted, success, failed, total - attempted,
                attempted == 0 ? 0 : cost / attempted, cost);
        return rows;
    }

    /**
     * 一行说明某条详情采到了什么，用于逐条进度日志。
     *
     * <p>只报「有没有、多少条」，不打印标题正文 —— 日志是给人扫的，不是数据副本。</p>
     */
    private static String describeRow(TaobaoItemWithDetail row) {
        if (row.detailFailed()) {
            return "失败(" + row.getDetailError() + ")";
        }
        TaobaoDetail detail = row.getDetail();
        return detail == null ? "无详情" : describeDetail(detail);
    }

    /**
     * 一份详情采到了什么：核心区是否拿到 + 三个扩展区域各多少条。
     */
    private static String describeDetail(TaobaoDetail detail) {
        return "核心区[标题" + (detail.getTitle() == null ? "✗" : "✓")
                + " 价格" + (detail.getPrice() == null ? "✗" : "✓")
                + " SKU " + sizeOf(detail.getSkus())
                + " 图 " + sizeOf(detail.getImages())
                + "] 参数 " + detail.paramCount()
                + " 评价 " + detail.reviewCount()
                + " 图文 " + detail.descImageCount();
    }

    /**
     * 列表项 ID，日志用；列表项可能为空（兜底行）。
     */
    private static String itemIdOf(TaobaoItem item) {
        return item == null || item.getItemId() == null ? "?" : item.getItemId();
    }

    /**
     * 集合大小，null 当 0。
     */
    private static int sizeOf(List<?> values) {
        return values == null ? 0 : values.size();
    }

    /**
     * 采一条详情，把结果写进 {@code row}，并返回「是否要停掉本页剩余条目」。
     *
     * <p>三类失败的处置不同，这是本方法存在的理由：</p>
     * <ul>
     *     <li><b>登录失效</b>：后面每条都会重定向到登录页，重试无意义，按配置整体停；</li>
     *     <li><b>人机校验</b>：人工等待是每条 90 秒，按配置整体停，事后按 itemId 补采；</li>
     *     <li><b>其它异常</b>（{@code ERR_ABORTED}、瞬时白屏）：可重试，次数由
     *         {@link TaobaoDetailOptions#getDetailRetries()} 控制。</li>
     * </ul>
     *
     * @return true 表示本页剩余条目应跳过详情采集
     */
    private boolean collectOneDetail(PlaywrightPage page, String url, PlaywrightTaskOptions taskOptions,
                                     TaobaoDetailOptions options, TaobaoItemWithDetail row) {
        int attempts = 1;
        while (true) {
            try {
                row.setDetail(fillDetail(page, url, taskOptions, options));
                row.setDetailError(null);
                return false;
            } catch (TaobaoLoginRequiredException e) {
                row.setDetailError("login-required: " + e.getMessage());
                log.warn("详情采集命中登录失效，url={}", maskUrl(url));
                return options.isStopOnLoginRequired();
            } catch (HumanChallengeException e) {
                row.setDetailError("challenge: " + e.getReason());
                log.warn("详情采集命中人机校验，url={}: {}", maskUrl(url), e.getReason());
                return options.isStopOnChallenge();
            } catch (RuntimeException e) {
                if (attempts >= options.maxAttemptsPerItem()) {
                    row.setDetailError(e.getClass().getSimpleName() + ": " + e.getMessage());
                    log.warn("详情采集失败（第 {} 次，不再重试），url={}: {}",
                            attempts, maskUrl(url), e.getMessage());
                    return false;
                }
                log.warn("详情采集失败（第 {}/{} 次），{} ms 后重试: url={}, {}",
                        attempts, options.maxAttemptsPerItem(), options.getIntervalMillis(),
                        maskUrl(url), e.getMessage());
                attempts++;
                if (!sleep(options.getIntervalMillis())) {
                    Thread.currentThread().interrupt();
                    row.setDetailError("interrupted: 等待详情重试间隔时线程被中断");
                    return true;
                }
            }
        }
    }

    /**
     * 等待指定毫秒；线程被中断时返回 false，由调用方恢复中断标志。
     */
    private static boolean sleep(long millis) {
        if (millis <= 0) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            log.warn("等待详情采集间隔期间线程被中断，停止本页剩余详情采集");
            return false;
        }
    }

    /**
     * 去掉 query，日志里不带 token 与跟踪参数。
     */
    private static String maskUrl(String url) {
        if (url == null) {
            return "未知地址";
        }
        int index = url.indexOf('?');
        return index < 0 ? url : url.substring(0, index) + "?…";
    }

    /**
     * 解析当前已打开的列表页（不在校验/登录拦截前等待人工）。
     *
     * @param page   已导航到列表页的页面
     * @param pageNo 当前页码
     * @return 本页商品；确实没有结果时返回空列表
     */
    protected List<TaobaoItem> parseCurrentPage(PlaywrightPage page, int pageNo) {
        return parseCurrentPage(page, pageNo, null);
    }

    /**
     * 解析当前已打开的列表页，出现人机校验时按任务选项决定「等待人工」还是「直接中断」。
     *
     * <p>判定顺序：登录态失效 → 人机校验（可等待人工）→ 等待列表元素 → 空页 / 选择器失效。
     * 三步都命中不了才会报「选择器可能已失效」，并在异常信息里带上页面诊断，
     * 避免把风控拦截误报成选择器问题。</p>
     *
     * @param page        已导航到列表页的页面
     * @param pageNo      当前页码
     * @param taskOptions 任务选项，可为空（为空时命中校验直接抛异常）
     * @return 本页商品；确实没有结果时返回空列表
     */
    protected List<TaobaoItem> parseCurrentPage(PlaywrightPage page, int pageNo,
                                                PlaywrightTaskOptions taskOptions) {
        assertHumanGate(page, taskOptions);
        List<ExtractedElement> elements = waitItems(page, taskOptions);
        List<TaobaoItem> items = mapElements(page, elements, pageNo);
        if (items.isEmpty() && !isEmptyResultPage(page)) {
            throw selectorFailure(page);
        }
        return items;
    }

    /**
     * 把卡片元素集合映射为商品列表。
     *
     * <p>优先走「卡片内子选择器」结构化提取：新版淘宝把标题/价格放在卡片子节点里，
     * 卡片自身已没有 data-* 商品字段。结构化结果为空（例如业务侧换回了老版页面）
     * 时自动回退到旧的逐属性映射。</p>
     */
    private List<TaobaoItem> mapElements(PlaywrightPage page, List<ExtractedElement> elements, int pageNo) {
        List<Map<String, String>> rows = List.of();
        if (page != null && !elements.isEmpty()) {
            List<Map<String, String>> nested = page.extractNested(
                    selectors.getItemSelector(), selectors.getCardFieldSelectors());
            if (nested != null) {
                rows = nested;
            }
        }
        List<TaobaoItem> items = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (Map<String, String> row : rows) {
                TaobaoItem item = mapCard(row);
                if (item == null) {
                    continue;
                }
                applySource(item, pageNo);
                if (item.isValid()) {
                    items.add(item);
                }
            }
            if (!items.isEmpty()) {
                return items;
            }
        }
        for (ExtractedElement element : elements) {
            TaobaoItem item = mapItem(element);
            if (item == null) {
                continue;
            }
            applySource(item, pageNo);
            if (item.isValid()) {
                items.add(item);
            }
        }
        return items;
    }

    /**
     * 把一行结构化字段映射为商品模型（新版淘宝卡片）。
     *
     * <p>字段来自 {@code PlaywrightPage.extractNested}：普通 key 是子节点文本，
     * {@code 字段@属性} 是子节点属性，{@code @id/@href} 是卡片自身属性。</p>
     */
    protected TaobaoItem mapCard(Map<String, String> row) {
        if (row == null || row.isEmpty()) {
            return null;
        }
        String href = firstNotBlank(row.get("@href"), row.get("href"));
        String url = absoluteUrl(href);
        String itemId = firstNotBlank(itemIdFromCardId(row.get("@id")), itemIdFromUrl(url));
        String title = firstNotBlank(row.get("title@title"), row.get("title"));
        if (itemId == null && url == null && title == null) {
            return null;
        }

        String priceText = firstNotBlank(
                row.get("priceInt@title"), row.get("priceInt"), row.get("price"));
        String floatPart = firstNotBlank(row.get("priceFloat"));
        if (priceText != null && floatPart != null && !priceText.contains(".")) {
            priceText = priceText + "." + floatPart;
        }
        String salesText = firstNotBlank(row.get("sales"), row.get("sales@title"));
        String image = firstNotBlank(row.get("image@src"), row.get("image"));
        String shop = firstNotBlank(row.get("shop"), row.get("shop@title"));

        TaobaoItem item = TaobaoItem.builder()
                .itemId(itemId)
                .title(normalizeSpace(title))
                .url(url)
                .imageUrl(absoluteUrl(image))
                .price(parsePrice(priceText))
                .salesCount(parseCount(salesText))
                .salesCountText(normalizeSpace(salesText))
                .shopName(normalizeSpace(shop))
                .location(normalizeSpace(row.get("location")))
                .build();
        if (item.getPrice() == null) {
            item.putExtra("data-price", trimToNull(priceText));
        }
        collectTagsFromRow(row, item);
        return item;
    }

    /**
     * 归一化空白：把换行、连续空格压成单个空格，避免 innerText 里的换行污染字段。
     */
    private String normalizeSpace(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.replaceAll("\\s+", " ");
    }

    /**
     * 从卡片 id 属性（如 {@code item_id_790408217434}）里提取商品 ID。
     */
    private String itemIdFromCardId(String cardId) {
        if (cardId == null) {
            return null;
        }
        int index = cardId.lastIndexOf('_');
        String candidate = index >= 0 ? cardId.substring(index + 1) : cardId;
        return candidate.matches("\\d+") ? candidate : null;
    }

    /**
     * 从结构化行里的徽标 / 店铺等文案补充标签。
     */
    private void collectTagsFromRow(Map<String, String> row, TaobaoItem item) {
        StringBuilder source = new StringBuilder();
        for (String value : row.values()) {
            if (value != null) {
                source.append(value).append(' ');
            }
        }
        String text = source.toString();
        addTagIfContains(item, text, "包邮", "包邮");
        addTagIfContains(item, text, "天猫", "天猫");
        addTagIfContains(item, text, "tmall", "天猫");
        addTagIfContains(item, text, "旗舰店", "旗舰店");
    }

    /**
     * 把列表项元素映射为商品模型（老版页面属性结构）。
     */
    protected TaobaoItem mapItem(ExtractedElement element) {
        if (element == null) {
            return null;
        }
        String href = firstNotBlank(attr(element, "href"), hrefFromHtml(element.getHtml()));
        String url = absoluteUrl(href);
        String itemId = firstNotBlank(attr(element, "data-nid"), itemIdFromUrl(url));
        String title = firstNotBlank(attr(element, "data-title"), attr(element, "title"));
        if (itemId == null && url == null && title == null) {
            return null;
        }

        String priceText = attr(element, "data-price");
        String salesText = attr(element, "data-sales");

        TaobaoItem item = TaobaoItem.builder()
                .itemId(itemId)
                .title(title)
                .url(url)
                .imageUrl(absoluteUrl(firstNotBlank(attr(element, "data-pic"), attr(element, "src"))))
                .price(parsePrice(priceText))
                .salesCount(parseCount(salesText))
                .salesCountText(trimToNull(salesText))
                .shopName(trimToNull(attr(element, "data-nick")))
                .location(trimToNull(attr(element, "data-sellerLoc")))
                .category(trimToNull(attr(element, "data-category")))
                .build();
        if (item.getPrice() == null) {
            item.putExtra("data-price", trimToNull(priceText));
        }
        collectTags(element, item);
        return item;
    }

    // ------------------------------------------------------------------
    // 详情采集
    // ------------------------------------------------------------------

    /**
     * 采集商品详情，不带任务选项：走静态配置、失败即抛出，详情区域取默认值（只采核心区）。
     *
     * <p>协变覆盖接口的默认方法，持有具体适配器时直接拿到 {@link TaobaoDetail}。</p>
     *
     * @param url 商品详情页地址
     * @return 商品详情
     */
    @Override
    public TaobaoDetail detail(String url) {
        return detail(url, null, TaobaoDetailOptions.defaults());
    }

    /**
     * 采集商品详情，按任务选项选址，详情区域取默认值（只采核心区）。
     *
     * @param url         商品详情页地址
     * @param taskOptions 任务选项，可为空
     * @return 商品详情
     */
    @Override
    public TaobaoDetail detail(String url, PlaywrightTaskOptions taskOptions) {
        return detail(url, taskOptions, TaobaoDetailOptions.defaults());
    }

    /**
     * 采集商品详情，指定要采哪些扩展区域。
     *
     * @param url          商品详情页地址
     * @param taskOptions  任务选项，可为空
     * @param detailOptions 详情配置，为空时取默认值
     * @return 商品详情
     */
    public TaobaoDetail detail(String url, PlaywrightTaskOptions taskOptions,
                               TaobaoDetailOptions detailOptions) {
        TaobaoDetailOptions effective = detailOptions == null
                ? TaobaoDetailOptions.defaults()
                : detailOptions;
        log.info("单条详情开始: url={}, 区域[参数={}, 评价={}{}, 图文={}]",
                maskUrl(url), effective.isFetchParams(),
                effective.isFetchReviews(),
                effective.isFetchReviews() ? "(上限 " + effective.getReviewLimit() + " 条)" : "",
                effective.isFetchDescImages());
        long startedAt = System.currentTimeMillis();
        Function<PlaywrightPage, TaobaoDetail> action =
                page -> fillDetail(page, url, taskOptions, effective);
        TaobaoDetail detail = taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
        log.info("单条详情完成: id={}, {}, 耗时 {} ms",
                detail.getItemId(), describeDetail(detail), System.currentTimeMillis() - startedAt);
        return detail;
    }

    /**
     * 在调用方持有的页面上打开详情页并采集 —— 单条采集与批量补采共用这一段。
     *
     * <p>解析逻辑必须完全一致，否则「列表里补的详情」和「单独查的详情」会给出不同结果。</p>
     *
     * <h2>采集顺序是有讲究的</h2>
     * <ol>
     *     <li>核心区先采：内嵌 JSON 一进来就有，后面的动作再失败也不影响它；</li>
     *     <li>参数信息（便宜）：点页签 + 读表，只滚动一小段；</li>
     *     <li>评价（贵）：要反复滚动加载，会把页面滚到很下面；</li>
     *     <li>图文详情（最贵）：另开标签页，放到最后，前面都失败也轮不到它拖时间。</li>
     * </ol>
     *
     * @param page        调用方持有的页面（会被导航到详情页）
     * @param url         详情页地址
     * @param taskOptions 任务选项，可为空
     * @param options     详情配置
     * @return 商品详情
     */
    private TaobaoDetail fillDetail(PlaywrightPage page, String url, PlaywrightTaskOptions taskOptions,
                                    TaobaoDetailOptions options) {
        page.open(url);
        // 详情页同样要遵守任务级人工接管选项，否则带 humanWait 的调用仍会在滑块前直接失败
        assertHumanGate(page, taskOptions);

        TaobaoDetail detail = new TaobaoDetail();
        applySource(detail);
        detail.setUrl(page.url());
        detail.setItemId(itemIdFromUrl(page.url()));

        TaobaoDetailParser.Parsed parsed = TaobaoDetailParser.enrich(
                jsString(page, TaobaoDetailScripts.EXTRACT_DATA), detail, options.isFetchReviews());

        fillFromDom(page, detail);

        if (options.isFetchParams()) {
            collectParams(page, detail);
        }
        if (options.isFetchReviews()) {
            collectReviews(page, detail, options.getReviewLimit(), taskOptions);
        }
        if (options.isFetchDescImages() && parsed.descUrl() != null) {
            detail.setDescImages(loadDescImages(page, parsed.descUrl()));
        }
        return detail;
    }

    /**
     * DOM 兜底：只填内嵌数据没给出的字段。
     *
     * <p>刻意只补 null，不覆盖。内嵌数据里的价格带「起」字、图集带色卡对照，
     * 与页面展示顺序一致；DOM 取值受渲染时序影响更大，两者冲突时以内嵌数据为准。</p>
     */
    private void fillFromDom(PlaywrightPage page, TaobaoDetail detail) {
        if (detail.getTitle() == null) {
            String title = firstText(page, selectors.getDetailTitleSelector());
            detail.setTitle(title != null ? title : trimToNull(page.title()));
        }
        if (detail.getPrice() == null) {
            detail.setPrice(parsePrice(firstText(page, selectors.getDetailPriceSelector())));
        }
        if (detail.getShopName() == null) {
            detail.setShopName(firstText(page, selectors.getDetailShopSelector()));
        }
        if (detail.getImages() == null || detail.getImages().isEmpty()) {
            detail.setImages(imageSrcs(page, selectors.getDetailImageSelector()));
        }
    }

    /**
     * 采集「参数信息」页签。
     *
     * <p>先直接抽一次：有些入口进详情页时页签是默认展开的，这时不必点。
     * 抽不到才去点页签 —— 因为点一次会把页面滚走，而滚动本身可能触发懒加载，
     * 对评价采集不是坏事，但对「只要参数」的场景是纯粹的额外开销。</p>
     */
    private void collectParams(PlaywrightPage page, TaobaoDetail detail) {
        long startedAt = System.currentTimeMillis();
        int added = TaobaoDetailParser.fillParams(jsString(page, TaobaoDetailScripts.EXTRACT_PARAMS), detail);
        if (added > 0) {
            log.info("参数信息采集完成: {} 条（默认展开，耗时 {} ms）",
                    added, System.currentTimeMillis() - startedAt);
            return;
        }
        Boolean clicked = jsBoolean(page, TaobaoDetailScripts.OPEN_PARAMS_TAB);
        if (!Boolean.TRUE.equals(clicked)) {
            log.info("参数信息为空且未找到页签入口，跳过（耗时 {} ms）",
                    System.currentTimeMillis() - startedAt);
            return;
        }
        sleepQuietly(selectors.getParamTabWaitMillis());
        added = TaobaoDetailParser.fillParams(jsString(page, TaobaoDetailScripts.EXTRACT_PARAMS), detail);
        log.info("参数信息采集完成: {} 条（点开页签后，耗时 {} ms）",
                added, System.currentTimeMillis() - startedAt);
    }

    /**
     * 采集「用户评价」页签：概要是兜底补的，正文由脚本滚动加载。
     *
     * <p>概要在内嵌数据里通常已有（{@code rateVO}），这里只在缺失时用 DOM 兜底 ——
     * 两处都填会掩盖「到底哪个来源生效」的问题。</p>
     *
     * <p>包内可见，便于用 Mock 页面单测「展开成功却只拿到个位数」的校验态分支。</p>
     */
    void collectReviews(PlaywrightPage page, TaobaoDetail detail, int limit,
                        PlaywrightTaskOptions taskOptions) {
        collectReviews(page, detail, limit, taskOptions, false);
    }

    /**
     * 判定「展开成功却只有个位数」是不是可疑的校验态。
     *
     * <p>脚本正常展开后不应只有 2 条预览：这通常是人机校验弹层挡住了评价浮层，
     * 脚本把「两轮滚动无增长」误判成了到底。{@code no-button} 表示页面上压根没有
     * 「查看全部评价」入口（老版页面或确实没有评价），此时不怀疑校验。</p>
     *
     * @param payload 评价脚本返回值，可为空
     * @return true 表示需要复查检测器
     */
    static boolean suspiciousReviewCount(TaobaoDetailParser.ReviewPayload payload) {
        if (payload == null) {
            return false;
        }
        return payload.total() <= 2 && !"no-button".equals(payload.opened());
    }

    /**
     * 实际采集逻辑。{@code retried} 保证重采只有一次：人工解除后校验若仍在，
     * 不再递归，按原样返回并把异常条数 warn 出来。
     */
    private void collectReviews(PlaywrightPage page, TaobaoDetail detail, int limit,
                                PlaywrightTaskOptions taskOptions, boolean retried) {
        long startedAt = System.currentTimeMillis();
        if (detail.getReviewSummary() == null) {
            TaobaoDetailParser.fillReviewHead(jsString(page, TaobaoDetailScripts.EXTRACT_REVIEW_HEAD), detail);
        }
        try {
            if (selectors.isOpenReviewTab()) {
                jsBoolean(page, TaobaoDetailScripts.OPEN_REVIEW_TAB);
            }
            sleepQuietly(selectors.getReviewWaitMillis());
            String script = TaobaoDetailScripts.EXTRACT_REVIEWS
                    .replace(TaobaoDetailScripts.REVIEW_LIMIT_PLACEHOLDER, String.valueOf(limit));
            Object value = page.js(script);
            TaobaoDetailParser.ReviewPayload payload =
                    TaobaoDetailParser.parseReviewPayload(value == null ? null : String.valueOf(value));
            List<TaobaoDetail.Review> reviews = payload.reviews();

            // 必须在写入 detail 之前复查：页面打开时的检测早于点「查看全部评价」，
            // 校验正是这个交互触发的；不能把校验态的 2 条预览当成正常结果留下。
            boolean suspicious = suspiciousReviewCount(payload);
            if (suspicious && !retried) {
                ChallengeHit hit = detectChallenge(page);
                if (hit != null) {
                    log.warn("评价采集疑似命中{}（展开动作={}, 仅 {} 条），等待人工处理后重采一次: {}",
                            hit.type().label(), payload.opened(), payload.total(), safeUrl(page.url()));
                    handleHumanChallenge(page, hit, taskOptions);
                    collectReviews(page, detail, limit, taskOptions, true);
                    return;
                }
            }

            if (!reviews.isEmpty()) {
                detail.setReviews(reviews);
            }
            if (detail.getReviewSummary() == null) {
                TaobaoDetailParser.fillReviewHead(jsString(page, TaobaoDetailScripts.EXTRACT_REVIEW_HEAD), detail);
            }
            long cost = System.currentTimeMillis() - startedAt;
            if (reviews.isEmpty()) {
                // 0 条有三种原因，日志必须能区分：没展开、页面真的没评价、选择器改版
                log.warn("评价采集为空: 展开动作={}, 命中 {} 条 (limit={}), 耗时 {} ms。"
                                + "若其它商品也是 0，多半是评价区类名改版，需重新校准 extract-reviews.js",
                        payload.opened(), payload.total(), limit, cost);
                return;
            }
            if (suspicious) {
                // 展开成功却只有个位数：不是成功，别再打 info 让人误以为采全了
                log.warn("评价采集条数异常偏少: 取 {} 条 / 命中 {} 条（展开动作={}, limit={}, 耗时 {} ms）。"
                                + "若人工解除校验后依旧如此，需重新校准 extract-reviews.js 的容器选择器",
                        reviews.size(), payload.total(), payload.opened(), limit, cost);
                return;
            }
            log.info("评价采集完成: 取 {} 条 / 命中 {} 条（展开动作={}, limit={}, 耗时 {} ms）",
                    reviews.size(), payload.total(), payload.opened(), limit, cost);
        } catch (RuntimeException e) {
            // 评价是扩展信息，采不到不该影响核心字段；脚本里已含滚动等待，这里不再重试
            log.warn("评价采集失败，已跳过（耗时 {} ms）: {}",
                    System.currentTimeMillis() - startedAt, e.getMessage());
        }
    }

    /**
     * 执行返回字符串的 JS，失败时降级为 null。
     *
     * <p>详情采集是多段拼起来的，单段脚本报错（页面改版、元素不存在）不应该让
     * 整次采集作废——已经拿到的字段仍然有价值，缺的部分留空即可。</p>
     */
    private String jsString(PlaywrightPage page, String expression) {
        try {
            Object value = page.js(expression);
            return value == null ? null : String.valueOf(value);
        } catch (RuntimeException e) {
            log.warn("详情采集脚本执行失败，已跳过该段: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 执行返回布尔值的 JS，失败或返回非布尔时给 null。
     */
    private Boolean jsBoolean(PlaywrightPage page, String expression) {
        try {
            Object value = page.js(expression);
            return value instanceof Boolean flag ? flag : null;
        } catch (RuntimeException e) {
            log.debug("详情页辅助脚本执行失败，已跳过: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 等待若干毫秒，中断时恢复标志但不打断主流程。
     */
    private void sleepQuietly(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("等待页面渲染时线程被中断");
        }
    }

    /**
     * 另开标签页加载图文详情并收集图片。
     *
     * <p>用同一个 BrowserContext 而不是新开上下文：描述页要校验登录态与来源，
     * 换上下文会退回未登录状态、图片直接加载不出来。</p>
     *
     * <p>失败只记日志并返回空集合：图文详情是附加信息，采不到不该影响价格库存这些主数据。</p>
     */
    private List<String> loadDescImages(PlaywrightPage page, String descUrl) {
        Page raw = null;
        long startedAt = System.currentTimeMillis();
        try {
            raw = page.context().newPage();
            // 后台标签页会被 Chrome 降低渲染优先级，描述页的图要等更久才写入 img
            raw.bringToFront();
            raw.navigate(descUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(selectors.getDescTimeoutMillis()));
            raw.waitForTimeout(selectors.getDescRenderMillis());
            Object value = raw.evaluate(TaobaoDetailScripts.EXTRACT_DESC_IMAGES);
            List<String> images = TaobaoDetailParser.parseStringList(
                    value == null ? null : String.valueOf(value));
            log.info("图文详情采集完成: 图片 {} 张（等渲染 {} ms，总耗时 {} ms）",
                    images.size(), selectors.getDescRenderMillis(),
                    System.currentTimeMillis() - startedAt);
            return images;
        } catch (RuntimeException e) {
            log.warn("图文详情采集失败，已跳过（耗时 {} ms）: {}",
                    System.currentTimeMillis() - startedAt, e.getMessage());
            return new ArrayList<>();
        } finally {
            if (raw != null) {
                try {
                    raw.close();
                } catch (RuntimeException ignored) {
                    // 页面已随用户浏览器关闭而消失时 close 会抛异常，忽略即可
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 人机校验与登录
    // ------------------------------------------------------------------

    /**
     * 按顺序跑一遍站点自己的检测器，命中即返回。
     *
     * @param page 页面
     * @return 首个命中；全部未命中返回 {@code null}
     */
    protected ChallengeHit detectChallenge(PlaywrightPage page) {
        for (ChallengeDetector detector : challengeDetectors) {
            ChallengeHit hit = ChallengeGuard.detect(page.raw(), detector);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * 人机校验前置断言：先判登录失效，再跑检测器链。
     *
     * @param page 页面
     */
    protected void assertHumanGate(PlaywrightPage page) {
        assertHumanGate(page, null);
    }

    /**
     * 人机校验前置断言，命中校验时按任务选项决定等待人工还是中断。
     *
     * @param page        页面
     * @param taskOptions 任务选项，可为空
     */
    protected void assertHumanGate(PlaywrightPage page, PlaywrightTaskOptions taskOptions) {
        String url = page.url();
        if (isLoginUrl(url)) {
            throw new TaobaoLoginRequiredException(
                    "淘宝登录态失效或未登录，请人工完成登录并更新 storageState，当前地址: "
                            + safeUrl(url));
        }
        ChallengeHit hit = detectChallenge(page);
        if (hit != null) {
            handleHumanChallenge(page, hit, taskOptions);
        }
    }

    /**
     * 处理人机校验：能等人工就原地等，不能等就抛异常。
     *
     * <p>关键点是<b>不关闭页面</b>：人工在同一个窗口里拖完滑块后，验证票据留在当前上下文，
     * 紧接着的采集可以继续；若改成关闭再重试，新上下文会重新弹一次滑块。</p>
     *
     * @param page    页面
     * @param hit     命中的检测结果
     * @param options 任务选项，可为空
     */
    protected void handleHumanChallenge(PlaywrightPage page, ChallengeHit hit,
                                        PlaywrightTaskOptions options) {
        if (options == null || !options.canWaitHuman()) {
            throw new HumanChallengeException(hit.describe());
        }
        long waitMillis = options.getHumanWaitMillis();
        log.warn("淘宝命中{}（{}），已暂停，通知人工处理，最长等待 {} 秒: {}",
                hit.type().label(), hit.describe(), waitMillis / 1000, safeUrl(page.url()));
        notifyHumanNeeded(page, hit, waitMillis, options);
        try {
            ChallengeGuard.await(page.raw(), challengeDetectors, waitMillis, HUMAN_POLL_MILLIS);
        } catch (HumanChallengeException e) {
            notifyHumanTimeout(page, e, waitMillis, options);
            throw e;
        }
        log.info("淘宝{}已由人工解除，继续采集: {}", hit.type().label(), safeUrl(page.url()));
    }

    /**
     * 通知「需要人工处理验证」；通知失败不影响主流程。
     */
    private void notifyHumanNeeded(PlaywrightPage page, ChallengeHit hit, long waitMillis,
                                   PlaywrightTaskOptions options) {
        TaskNotifierSupport.notifyQuietly(options.getNotifier(), "captcha",
                new HumanChallengeException("淘宝需要人工完成" + hit.type().label() + "（" + hit.describe()
                        + "），请在浏览器窗口中完成验证，最长等待 " + (waitMillis / 1000) + " 秒"),
                page.url());
    }

    /**
     * 通知「人工等待已超时」。
     */
    private void notifyHumanTimeout(PlaywrightPage page, HumanChallengeException error, long waitMillis,
                                    PlaywrightTaskOptions options) {
        TaskNotifierSupport.notifyQuietly(options.getNotifier(), "captcha-timeout",
                new HumanChallengeException("等待人工处理验证码超时（" + (waitMillis / 1000)
                        + " 秒），本次采集中断: " + error.getReason()),
                page.url());
    }

    /**
     * 是否为登录页地址。
     *
     * @param url 页面地址
     * @return true 表示需要重新登录
     */
    protected boolean isLoginUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        for (String host : LOGIN_HOSTS) {
            if (lower.contains(host)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    /**
     * 等待列表项出现；等不到时先复查人机校验，再按空页处理。
     *
     * <p>淘宝的风控弹层经常「先弹层后渲染列表」：列表元素始终不出现，
     * 但页面里已有滑块 iframe。这里在等待超时后补一次校验判定。</p>
     *
     * @param page    页面
     * @param options 任务选项，可为空
     * @return 列表元素；确实等不到时返回空列表
     */
    private List<ExtractedElement> waitItems(PlaywrightPage page, PlaywrightTaskOptions options) {
        if (!selectors.isWaitForItems()) {
            return page.extract(selectors.getItemSelector());
        }
        if (waitItemsOnce(page)) {
            return page.extract(selectors.getItemSelector());
        }
        ChallengeHit hit = detectChallenge(page);
        if (hit != null) {
            handleHumanChallenge(page, hit, options);
            // 人工解决后淘宝会重定向到原本要打开的搜索页，重新等一次列表
            waitItemsOnce(page);
            return page.extract(selectors.getItemSelector());
        }
        log.debug("等待淘宝列表项超时且未命中人机校验，按空页处理: {}", selectors.getItemSelector());
        return List.of();
    }

    /**
     * 等待一次列表项可见，超时返回 false 而不是抛异常。
     */
    private boolean waitItemsOnce(PlaywrightPage page) {
        try {
            page.waitForSelector(selectors.getItemSelector(), selectors.getItemWaitMillis());
            return true;
        } catch (RuntimeException e) {
            log.debug("等待淘宝列表项超时: {}", selectors.getItemSelector());
            return false;
        }
    }

    /**
     * 构建「选择器失效」异常，并附上页面诊断信息。
     */
    private PlaywrightStarterException selectorFailure(PlaywrightPage page) {
        return new PlaywrightStarterException("淘宝列表页未匹配到商品元素，选择器可能已失效: "
                + selectors.getItemSelector() + "；" + describePage(page));
    }

    /**
     * 页面诊断：把定位问题所需的最小信息拼成一行。
     */
    protected String describePage(PlaywrightPage page) {
        StringBuilder sb = new StringBuilder("页面诊断: url=");
        sb.append(safeUrl(safeUrlOf(page)));
        try {
            sb.append(", title=").append(page.title());
        } catch (RuntimeException e) {
            sb.append(", title=<读取失败>");
        }
        List<String> frameUrls = frameUrls(page);
        if (!frameUrls.isEmpty()) {
            sb.append(", frames=").append(frameUrls);
        }
        List<String> iframeSources = visibleIframeSources(page);
        if (!iframeSources.isEmpty()) {
            sb.append(", iframe=").append(iframeSources);
        }
        if (frameUrls.stream().anyMatch(TaobaoSiteAdapter::looksLikeChallenge)
                || iframeSources.stream().anyMatch(TaobaoSiteAdapter::looksLikeChallenge)) {
            sb.append("（疑似风控校验弹层，请检查 captchaSelectors / captchaUrlPatterns）");
        }
        try {
            String text = page.text();
            if (text != null && !text.isBlank()) {
                String compact = text.replaceAll("\\s+", " ").trim();
                sb.append(", text=")
                        .append(compact.length() > DIAGNOSTIC_TEXT_LIMIT
                                ? compact.substring(0, DIAGNOSTIC_TEXT_LIMIT) + "…"
                                : compact);
            }
        } catch (RuntimeException e) {
            sb.append(", text=<读取失败>");
        }
        return sb.toString();
    }

    private static boolean looksLikeChallenge(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("punish") || lower.contains("_____tmd_____") || lower.contains("captcha");
    }

    private String safeUrlOf(PlaywrightPage page) {
        try {
            return page.url();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 各 frame 的地址（含主 frame），取不到时返回空列表。
     */
    private List<String> frameUrls(PlaywrightPage page) {
        try {
            List<Frame> frames = framesOf(page);
            List<String> urls = new ArrayList<>(frames.size());
            for (Frame frame : frames) {
                String url = frame == null ? null : safeFrameUrl(frame);
                if (url != null && !url.isBlank()) {
                    urls.add(safeUrl(url));
                }
            }
            return urls;
        } catch (RuntimeException e) {
            log.debug("读取 frame 地址失败，诊断信息跳过该部分", e);
            return List.of();
        }
    }

    private List<Frame> framesOf(PlaywrightPage page) {
        if (page.raw() == null) {
            return List.of();
        }
        List<Frame> frames = page.raw().frames();
        return frames == null ? List.of() : frames;
    }

    private String safeFrameUrl(Frame frame) {
        try {
            return frame.url();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 主文档中可见 iframe 的 src，取不到时返回空列表。
     */
    private List<String> visibleIframeSources(PlaywrightPage page) {
        try {
            if (page.raw() == null) {
                return List.of();
            }
            Object value = page.raw().evaluate(
                    "() => Array.from(document.querySelectorAll('iframe'))"
                            + ".filter(f => f.offsetWidth || f.offsetHeight || f.getClientRects().length)"
                            + ".map(f => f.src || '')");
            if (!(value instanceof List<?> sources)) {
                return List.of();
            }
            List<String> result = new ArrayList<>(sources.size());
            for (Object source : sources) {
                if (source != null && !source.toString().isBlank()) {
                    result.add(safeUrl(source.toString()));
                }
            }
            return result;
        } catch (RuntimeException e) {
            log.debug("读取 visible iframe src 失败，诊断信息跳过该部分", e);
            return List.of();
        }
    }

    /**
     * 是否真的是「没有结果」页：有标记节点，或正文明确提示没找到。
     */
    private boolean isEmptyResultPage(PlaywrightPage page) {
        if (!page.extract(selectors.getEmptyResultSelector()).isEmpty()) {
            return true;
        }
        try {
            String body = page.text();
            return body != null && (body.contains("没有找到") || body.contains("抱歉，没有"));
        } catch (RuntimeException e) {
            log.debug("判断淘宝空结果页失败", e);
            return false;
        }
    }

    /**
     * 只保留本页新出现的商品，跨页重复的直接丢弃。
     */
    private List<TaobaoItem> retainNew(List<TaobaoItem> items, Set<String> seen) {
        if (items.isEmpty()) {
            return items;
        }
        List<TaobaoItem> fresh = new ArrayList<>(items.size());
        for (TaobaoItem item : items) {
            if (seen.add(item.dedupeKey())) {
                fresh.add(item);
            }
        }
        return fresh;
    }

    /**
     * 按商品标签关键词补充 tags。
     */
    private void collectTags(ExtractedElement element, TaobaoItem item) {
        String source = (element.getText() == null ? "" : element.getText())
                + (element.getHtml() == null ? "" : element.getHtml());
        addTagIfContains(item, source, "包邮", "包邮");
        addTagIfContains(item, source, "天猫", "天猫");
        addTagIfContains(item, source, "tmall", "天猫");
        addTagIfContains(item, source, "旗舰店", "旗舰店");
    }

    private void addTagIfContains(TaobaoItem item, String source, String keyword, String tag) {
        if (source.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT))
                && !item.getTags().contains(tag)) {
            item.getTags().add(tag);
        }
    }

    /**
     * 详情页图集：按页面顺序收集图片地址，去重后返回，第一张即主图。
     *
     * <p>淘宝详情页大量图片是懒加载，{@code src} 可能还是占位图，真实地址在
     * {@code data-src} / {@code data-ks-lazyload} 上，这里按顺序兜底；{@code data:} 内联占位图直接丢弃。</p>
     */
    private List<String> imageSrcs(PlaywrightPage page, String selector) {
        List<ExtractedElement> elements = page.extract(selector);
        if (elements.isEmpty()) {
            return List.of();
        }
        Set<String> urls = new LinkedHashSet<>();
        for (ExtractedElement element : elements) {
            String raw = firstNotBlank(attr(element, "src"),
                    attr(element, "data-src"), attr(element, "data-ks-lazyload"));
            if (raw != null && !raw.startsWith("data:")) {
                urls.add(absoluteUrl(raw));
            }
        }
        return List.copyOf(urls);
    }

    /**
     * 商品节点本身没有 href 时，从内部 HTML 里兜底找详情链接。
     *
     * @param html 商品节点内部 HTML
     * @return 详情链接，未找到返回 null
     */
    protected String hrefFromHtml(String html) {
        if (html == null || html.isEmpty()) {
            return null;
        }
        Matcher matcher = HREF_PATTERN.matcher(html);
        String fallback = null;
        while (matcher.find()) {
            String href = matcher.group(1).replace("&amp;", "&");
            if (href.contains("item.taobao.com") || href.contains("detail.tmall.com")) {
                return href;
            }
            if (fallback == null && href.contains("id=")) {
                fallback = href;
            }
        }
        return fallback;
    }

    /**
     * 从详情地址提取商品 ID。
     *
     * @param url 详情地址
     * @return 商品 ID，未匹配返回 null
     */
    protected String itemIdFromUrl(String url) {
        if (url == null) {
            return null;
        }
        Matcher matcher = ITEM_ID_PATTERN.matcher(url);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * 协议相对地址与站内相对地址补全为 https 绝对地址。
     *
     * @param raw 原始地址
     * @return 绝对地址，空值返回 null
     */
    protected String absoluteUrl(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        if (value.startsWith("//")) {
            return "https:" + value;
        }
        if (value.startsWith("/")) {
            return "https://item.taobao.com" + value;
        }
        return value;
    }

    /**
     * 补齐列表项来源信息：站点标识、站点名称、页码、采集时间。
     *
     * @param item   列表项
     * @param pageNo 页码
     */
    private void applySource(TaobaoItem item, Integer pageNo) {
        item.setSiteId(siteId());
        item.setSiteName(siteName());
        item.setPageNo(pageNo);
        item.setCrawledAt(System.currentTimeMillis());
    }

    /**
     * 补齐详情来源信息：站点标识、站点名称、采集时间。
     *
     * @param detail 详情
     */
    private void applySource(TaobaoDetail detail) {
        detail.setSiteId(siteId());
        detail.setSiteName(siteName());
        detail.setCrawledAt(System.currentTimeMillis());
    }

    /**
     * 返回第一个非空白字符串，全部为空时返回 null。
     */
    private static String firstNotBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    /**
     * 去掉 query，异常信息里不带 token / 跟踪参数。
     */
    private static String safeUrl(String url) {
        if (url == null) {
            return "未知地址";
        }
        int index = url.indexOf('?');
        return index < 0 ? url : url.substring(0, index);
    }
}
