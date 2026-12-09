package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.adapter.AbstractSiteAdapter;
import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailParser;
import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailScripts;
import com.hzj.ecommerce.core.taobao.detector.TaobaoDetectors;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.ecommerce.domain.entity.ProductDetail;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.ecommerce.domain.entity.ProductWithDetail;
import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.ChallengeGuard;
import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import com.hzj.playwright.core.page.PlaywrightPage;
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
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 淘宝站点适配器：把淘宝搜索页 / 详情页翻译成统一商品模型 {@link ProductItem}。
 *
 * <h2>只做适配，不做绕过</h2>
 * <ul>
 *     <li>验证码、滑块只识别不破解：命中后抛 {@code HumanChallengeException}；
 *         传 {@code PlaywrightTaskOptions.humanWait(...)} 时改为「通知 → 原地等人工 → 继续」，
 *         页面与上下文保持不变，人工解开的验证票据不会丢；</li>
 *     <li>登录态失效抛 {@link TaobaoLoginRequiredException}，提示人工登录并更新 storageState；</li>
 *     <li>翻页节奏由调用方控制，本类只按页码拼地址，不并发、不加速。</li>
 * </ul>
 *
 * <h2>使用方式</h2>
 * <pre>{@code
 * TaobaoSiteAdapter taobao = new TaobaoSiteAdapter(playwrightService);
 *
 * // 单页
 * List<ProductItem> page1 = taobao.search("耳机", 1);
 *
 * // 单页 + 人工接管：弹滑块时通知并等 90 秒，人工拖完继续采集
 * List<ProductItem> guarded = taobao.search("耳机", 1,
 *         PlaywrightTaskOptions.humanWait(Duration.ofSeconds(90), wecomNotifier));
 *
 * // 分页 + 单页重试 + 人工接管，失败时用结果里的断点续采
 * PaginationResult<ProductItem> result = taobao.searchPages("耳机",
 *         PlaywrightPageTaskOptions.builder()
 *                 .startPage(1).endPage(10)
 *                 .taskOptions(PlaywrightTaskOptions.humanWait(Duration.ofMinutes(2), wecomNotifier))
 *                 .build());
 * if (result.isIncomplete()) {
 *     save(result.getItems());          // 已采到的照样落库
 *     resumeFrom(result.nextStartPage());
 * }
 * }</pre>
 *
 * <h2>字段来源</h2>
 * <p>列表页优先读淘宝挂在商品节点上的 {@code data-*}（data-nid / data-title / data-price /
 * data-sales / data-nick / data-sellerLoc / data-category / data-pic），缺失时退回 href 里的
 * 商品 ID 与 title 属性，并把链接补全为 https 绝对地址。选择器与验证码特征集中在
 * {@link TaobaoSelectors}，改版时只改配置。</p>
 *
 * <p><b>上线前务必校准选择器</b>：先用 {@code snapshot(url)} 或
 * {@code extract(url, itemSelector)} 确认命中，再跑正式采集。淘宝列表页改版频繁，
 * 选择器失效时本类会显式抛错，而不是静默返回 0 条。</p>
 */
public class TaobaoSiteAdapter extends AbstractSiteAdapter {

    /**
     * 站点短码，写入 {@code ProductItem.siteId}。
     */
    public static final String SITE_ID = "taobao";

    /**
     * 站点名称，写入 {@code ProductItem.siteName}。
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
     * 默认的两个（人机校验 + 验证码）；传空列表表示这个适配器不做任何检测，要几种校验就
     * 自己实现几个塞进来。没有额外的配置开关，也不需要注册 Bean。</p>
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
    @Override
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

    @Override
    protected String itemSelector() {
        return selectors.getItemSelector();
    }

    // ------------------------------------------------------------------
    // 列表采集
    // ------------------------------------------------------------------

    /**
     * 采集单页搜索结果，按任务选项选址与处理失败。
     *
     * <p>选项里的 {@code cdp.endpoint} 决定这次接管哪台客户机的浏览器，
     * 为空时会在建连前报错（{@code launchMode=CDP} 下它是必填的）。</p>
     *
     * @param keyword     关键词
     * @param pageNo      页码，从 1 开始
     * @param taskOptions 任务选项，可为空（为空时失败直接抛出）
     * @return 统一商品列表
     */
    @Override
    public List<ProductItem> search(String keyword, int pageNo, PlaywrightTaskOptions taskOptions) {
        Function<PlaywrightPage, List<ProductItem>> action = page -> {
            page.open(searchUrl(keyword, pageNo));
            return parseCurrentPage(page, pageNo, taskOptions);
        };
        return taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
    }

    /**
     * 按页码区间分页采集：单页失败按选项预算重试，失败时返回断点而不抛异常。
     *
     * <p>淘宝在超出结果集时会重复返回上一页，因此这里按 {@code siteId + itemId} 去重：
     * 某一页如果全是已采过的商品，会被当作「没有新数据」，配合
     * {@code stopOnEmptyPage=true} 自然结束遍历，不会一直翻到 {@code endPage}。</p>
     *
     * @param keyword 关键词
     * @param options 分页选项，可为空（等价于只采第 1 页）
     * @return 采集结果与断点信息
     */
    @Override
    public PaginationResult<ProductItem> searchPages(String keyword, PlaywrightPageTaskOptions options) {
        Set<String> seen = new HashSet<>();
        PlaywrightTaskOptions taskOptions = options == null ? null : options.getTaskOptions();
        PaginationResult<ProductItem> result = playwrightService.paginate(options,
                pageNo -> searchUrl(keyword, pageNo),
                (page, pageNo) -> retainNew(parseCurrentPage(page, pageNo, taskOptions), seen));
        int rawTotal = result.getPages().stream()
                .mapToInt(PaginationResult.PageStat::getItemCount)
                .sum();
        if (rawTotal > result.getItems().size()) {
            log.info("淘宝分页去重: 原始 {} 条，去重后 {} 条", rawTotal, result.getItems().size());
        }
        return result;
    }

    /**
     * 按起止页码分页采集，其余选项取默认值（页间隔 2 秒、空页停止、失败即中断）。
     *
     * @param keyword   关键词
     * @param startPage 起始页（含）
     * @param endPage   最终页（含）
     * @return 采集结果与断点信息
     */
    @Override
    public PaginationResult<ProductItem> searchPages(String keyword, int startPage, int endPage) {
        return searchPages(keyword, PlaywrightPageTaskOptions.of(startPage, endPage));
    }

    /**
     * 分页采集列表并逐项补采详情，范围取默认值（每页 10 条、不采图文详情）。
     *
     * @param keyword 关键词
     * @param options 分页选项，可为空（等价于只采第 1 页）
     * @return 带详情的采集结果与断点信息
     */
    public PaginationResult<ProductWithDetail> searchPagesWithDetail(String keyword,
                                                                     PlaywrightPageTaskOptions options) {
        return searchPagesWithDetail(keyword, options, TaobaoDetailOptions.defaults());
    }

    /**
     * 分页采集列表并逐项补采详情 —— 淘宝专属的增强方法，不在 {@code SiteAdapter} 契约里。
     *
     * <p>与 {@link #searchPages} 的唯一差异是在<b>去重后</b>的列表上再跑一遍
     * {@link #attachDetails}：翻页、断点、重试、空页停止全部沿用同一套骨架，
     * 所以详情采失败<b>不会</b>让某一页变成失败页，也不会让断点往回推。</p>
     *
     * <p>细节说明：</p>
     * <ul>
     *     <li>详情复用<b>同一个页面</b>顺序导航，不新建 page —— 翻页本来靠地址而不是点击，
     *         列表数据在离开前已解析成 {@link ProductItem}，导航走不会丢数据；</li>
     *     <li>返回条数与本页列表条数一致：没补详情的条目保留 {@code detail == null}，
     *         补失败的保留 {@code detailError}；</li>
     *     <li>默认每页只补 10 条、不采图文详情，见 {@link TaobaoDetailOptions}。</li>
     * </ul>
     *
     * @param keyword 关键词
     * @param options 分页选项，可为空（等价于只采第 1 页）
     * @param detailOptions 详情配置，为空时取默认值
     * @return 带详情的采集结果与断点信息
     */
    public PaginationResult<ProductWithDetail> searchPagesWithDetail(String keyword,
                                                                     PlaywrightPageTaskOptions options,
                                                                     TaobaoDetailOptions detailOptions) {
        TaobaoDetailOptions effective = detailOptions == null
                ? TaobaoDetailOptions.defaults()
                : detailOptions;
        Set<String> seen = new HashSet<>();
        PlaywrightTaskOptions taskOptions = options == null ? null : options.getTaskOptions();
        AtomicInteger filledTotal = new AtomicInteger();
        PaginationResult<ProductWithDetail> result = playwrightService.paginate(options,
                pageNo -> searchUrl(keyword, pageNo),
                (page, pageNo) -> attachDetails(page,
                        retainNew(parseCurrentPage(page, pageNo, taskOptions), seen),
                        taskOptions, effective, filledTotal));
        long detailRows = result.getItems().stream().filter(ProductWithDetail::hasDetail).count();
        long failedRows = result.getItems().stream().filter(ProductWithDetail::detailFailed).count();
        log.info("淘宝分页+详情完成: keyword={}, 列表 {} 条, 详情 {} 条, 失败 {} 条, 耗时 {} ms",
                keyword, result.getItems().size(), detailRows, failedRows, result.getCostMillis());
        return result;
    }

    /**
     * 对一页列表逐条补采详情。包内可见，便于用 Mock 页面做单测。
     *
     * <p><b>三条硬约束：</b></p>
     * <ol>
     *     <li><b>异常一律不外抛</b>：分页骨架把 collector 的异常当作整页失败并重试，
     *         详情失败若抛出去，会导致重复采列表页、断点回退。失败只写进 {@code detailError}；</li>
     *     <li><b>返回条数与入参条数一致</b>：没采详情的条目也保留（{@code detail == null}），
     *         否则调用方无法区分「这页只有 3 件」和「这页 10 件里补了 3 件」；</li>
     *     <li><b>命中人机校验 / 登录失效默认停本页剩余条目</b>：逐条硬等人工会雪崩、
     *         每条撞登录页只是重复白等，停掉后由调用方按 itemId 事后补采更可控。</li>
     * </ol>
     *
     * @param page        当前页面（列表页已解析完毕，可安全导航走）
     * @param items       本页列表数据
     * @param taskOptions 任务选项，可为空
     * @param options     详情配置
     * @param filledTotal 跨页累计的已补条数，由调用方持有
     * @return 与 {@code items} 等长的组合结果
     */
    List<ProductWithDetail> attachDetails(PlaywrightPage page, List<ProductItem> items,
                                          PlaywrightTaskOptions taskOptions,
                                          TaobaoDetailOptions options, AtomicInteger filledTotal) {
        List<ProductWithDetail> rows = new ArrayList<>(items.size());
        int attemptedInPage = 0;
        int successInPage = 0;
        boolean stopRest = false;
        for (ProductItem item : items) {
            ProductWithDetail row = new ProductWithDetail(item);
            rows.add(row);
            String url = item == null ? null : item.getUrl();
            if (url == null || url.isBlank() || stopRest
                    || !options.allowsMore(attemptedInPage, filledTotal.get())) {
                continue;
            }
            if (attemptedInPage > 0 && !sleep(options.getIntervalMillis())) {
                Thread.currentThread().interrupt();
                row.setDetailError("interrupted: 等待详情采集间隔时线程被中断");
                stopRest = true;
                continue;
            }
            long startedAt = System.currentTimeMillis();
            try {
                stopRest = collectOneDetail(page, url, taskOptions, options, row);
            } finally {
                row.setDetailCostMillis(System.currentTimeMillis() - startedAt);
            }
            // 额度按「尝试」计数：失败也占一次，否则一页全失败时会一路打到第 44 条
            attemptedInPage++;
            filledTotal.incrementAndGet();
            if (row.hasDetail()) {
                successInPage++;
            }
        }
        if (attemptedInPage < rows.size()) {
            log.info("本页详情补采: 尝试 {}/{} 条，成功 {} 条（maxPerPage={}, maxTotal={}）",
                    attemptedInPage, rows.size(), successInPage,
                    options.getMaxPerPage(), options.getMaxTotal());
        }
        return rows;
    }

    /**
     * 采一条详情，把结果写进 {@code row}，并返回「是否要停掉本页剩余条目」。
     *
     * <p>三类失败的处置不同，这是本方法存在的理由：</p>
     * <ul>
     *     <li><b>登录失效</b>：后面每条都会重定向到登录页，重试无意义，按配置整体停；</li>
     *     <li><b>人机校验</b>：人工等待是每条 90 秒，按配置整体停，人工解开后按 itemId 补采；</li>
     *     <li><b>其它异常</b>（{@code ERR_ABORTED}、瞬时白屏）：可重试，次数由
     *         {@link TaobaoDetailOptions#getDetailRetries()} 控制。</li>
     * </ul>
     *
     * @return true 表示本页剩余条目应跳过详情采集
     */
    private boolean collectOneDetail(PlaywrightPage page, String url, PlaywrightTaskOptions taskOptions,
                                     TaobaoDetailOptions options, ProductWithDetail row) {
        int attempts = 1;
        while (true) {
            try {
                row.setDetail(fillDetail(page, url, taskOptions, options.isFetchDescImages()));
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
     * <p>包内可见，便于用 Mock 页面验证映射与字段来源；子类也可复用。</p>
     *
     * @param page   已导航到列表页的页面
     * @param pageNo 当前页码
     * @return 本页商品；确实没有结果时返回空列表
     */
    protected List<ProductItem> parseCurrentPage(PlaywrightPage page, int pageNo) {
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
    protected List<ProductItem> parseCurrentPage(PlaywrightPage page, int pageNo,
                                                 PlaywrightTaskOptions taskOptions) {
        assertHumanGate(page, taskOptions);
        List<ExtractedElement> elements = waitItems(page, taskOptions);
        List<ProductItem> items = mapElements(page, elements, pageNo);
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
    private List<ProductItem> mapElements(PlaywrightPage page, List<ExtractedElement> elements, int pageNo) {
        List<Map<String, String>> rows = List.of();
        if (page != null && !elements.isEmpty()) {
            List<Map<String, String>> nested = page.extractNested(
                    selectors.getItemSelector(), selectors.getCardFieldSelectors());
            if (nested != null) {
                rows = nested;
            }
        }
        List<ProductItem> items = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (Map<String, String> row : rows) {
                ProductItem item = mapCard(row);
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
            ProductItem item = mapItem(element);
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
     * 把一行结构化字段映射为统一商品模型（新版淘宝卡片）。
     *
     * <p>字段来自 {@code PlaywrightPage.extractNested}：普通 key 是子节点文本，
     * {@code 字段@属性} 是子节点属性，{@code @id/@href} 是卡片自身属性。</p>
     */
    protected ProductItem mapCard(Map<String, String> row) {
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

        ProductItem item = ProductItem.builder()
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
    private void collectTagsFromRow(Map<String, String> row, ProductItem item) {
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
     * 把列表项元素映射为统一商品模型（老版页面属性结构）。
     */
    @Override
    protected ProductItem mapItem(ExtractedElement element) {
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

        ProductItem item = ProductItem.builder()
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
     * 采集商品详情，按任务选项选址与处理失败。
     *
     * <p>分四段采集，优先级从稳定到易变：</p>
     * <ol>
     *     <li><b>内嵌数据</b>：首屏 HTML 里的 JSON，SKU 组合、价格库存、规格维度、
     *         评价数量、店铺评分都在这里，字段名稳定，是主要来源；</li>
     *     <li><b>DOM 兜底</b>：内嵌数据缺失（老版页面 / 被拦到中间页）时，用选择器取
     *         标题、价格、店铺、主图；</li>
     *     <li><b>参数信息</b>：这类数据不在内嵌 JSON 里，只能读「参数信息」页签的 DOM；</li>
     *     <li><b>图文详情</b>：需要另开标签页加载描述应用，耗时最长，可配置关闭。</li>
     * </ol>
     *
     * @param url         商品详情页地址
     * @param taskOptions 任务选项，可为空
     * @return 商品详情
     */
    @Override
    public ProductDetail detail(String url, PlaywrightTaskOptions taskOptions) {
        // 单条采集沿用站点配置：descImages 跟随 selectors，行为与改造前一致
        Function<PlaywrightPage, ProductDetail> action =
                page -> fillDetail(page, url, taskOptions, selectors.isFetchDescImages());
        return taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
    }

    /**
     * 在调用方持有的页面上打开详情页并采集 —— 单条采集与批量补采共用这一段。
     *
     * <p>抽出来的目的只是复用：{@code detail()} 负责建页面，批量补采复用分页页面的那个 page，
     * 解析逻辑必须完全一致，否则「列表里补的详情」和「单独查的详情」会给出不同结果。</p>
     *
     * @param page            调用方持有的页面（会被导航到详情页）
     * @param url             详情页地址
     * @param taskOptions     任务选项，可为空
     * @param fetchDescImages 是否采集图文详情（描述页图片，另开标签页 + 等渲染）
     * @return 商品详情
     */
    private ProductDetail fillDetail(PlaywrightPage page, String url, PlaywrightTaskOptions taskOptions,
                                     boolean fetchDescImages) {
        page.open(url);
        // 详情页同样要遵守任务级人工接管选项，否则带 humanWait 的调用仍会在滑块前直接失败
        assertHumanGate(page, taskOptions);
        ProductDetail detail = new ProductDetail();
        applySource(detail, null);
        detail.setUrl(page.url());
        detail.setItemId(itemIdFromUrl(page.url()));

        TaobaoDetailParser.Parsed parsed = TaobaoDetailParser.enrich(
                jsString(page, TaobaoDetailScripts.EXTRACT_DATA), detail);

        fillFromDom(page, detail);

        TaobaoDetailParser.fillAttributes(
                jsString(page, TaobaoDetailScripts.EXTRACT_PARAMS), detail);

        if (detail.getReviewCountText() == null) {
            TaobaoDetailParser.fillReviewHead(
                    jsString(page, TaobaoDetailScripts.EXTRACT_REVIEW_HEAD), detail);
        }

        if (fetchDescImages && parsed.descUrl() != null) {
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
    private void fillFromDom(PlaywrightPage page, ProductDetail detail) {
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
     * 另开标签页加载图文详情并收集图片。
     *
     * <p>用同一个 BrowserContext 而不是新开上下文：描述页要校验登录态与来源，
     * 换上下文会退回未登录状态、图片直接加载不出来。</p>
     *
     * <p>失败只记日志并返回空集合：图文详情是附加信息，采不到不该影响价格库存这些主数据。</p>
     */
    private List<String> loadDescImages(PlaywrightPage page, String descUrl) {
        Page raw = null;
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
            log.info("图文详情采集完成: 图片 {} 张", images.size());
            return images;
        } catch (RuntimeException e) {
            log.warn("图文详情采集失败，已跳过: {}", e.getMessage());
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
     * <p>没有管理器参与：列表是构造时定下来的，顺序就是调用顺序。要多加一种校验形态，
     * 往列表里加一个实现即可，不需要注册 Bean，也不需要容器配合。</p>
     *
     * @param page 页面
     * @return 首个命中；全部未命中返回 {@code null}
     */
    private ChallengeHit detectChallenge(PlaywrightPage page) {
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
     * 但页面里已有滑块 iframe。这里在等待超时后补一次校验判定，
     * 命中且允许人工接管时暂停等待，人工解决后再等一次列表。</p>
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
     *
     * <p>淘宝拦到风控时既没有商品也没有空结果标记，为避免把拦截误报成选择器问题，
     * 这里把标题、地址、frame 地址、iframe src、正文片段都带进异常信息，
     * 一眼就能看出页面到底是什么。</p>
     *
     * @param page 页面
     * @return 待抛出的异常
     */
    private PlaywrightStarterException selectorFailure(PlaywrightPage page) {
        return new PlaywrightStarterException("淘宝列表页未匹配到商品元素，选择器可能已失效: "
                + selectors.getItemSelector() + "；" + describePage(page));
    }

    /**
     * 页面诊断：把定位问题所需的最小信息拼成一行。
     *
     * @param page 页面
     * @return 诊断文本，永不为 null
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
    private List<ProductItem> retainNew(List<ProductItem> items, Set<String> seen) {
        if (items.isEmpty()) {
            return items;
        }
        List<ProductItem> fresh = new ArrayList<>(items.size());
        for (ProductItem item : items) {
            if (seen.add(item.dedupeKey())) {
                fresh.add(item);
            }
        }
        return fresh;
    }

    /**
     * 按商品标签关键词补充 tags。
     */
    private void collectTags(ExtractedElement element, ProductItem item) {
        String source = (element.getText() == null ? "" : element.getText())
                + (element.getHtml() == null ? "" : element.getHtml());
        addTagIfContains(item, source, "包邮", "包邮");
        addTagIfContains(item, source, "天猫", "天猫");
        addTagIfContains(item, source, "tmall", "天猫");
        addTagIfContains(item, source, "旗舰店", "旗舰店");
    }

    private void addTagIfContains(ProductItem item, String source, String keyword, String tag) {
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
