package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.adapter.AbstractSiteAdapter;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.detector.ChallengeDetector;
import com.hzj.playwright.core.detector.ChallengeGuard;
import com.hzj.playwright.core.detector.DetectorChains;
import com.hzj.playwright.core.detector.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.impl.HumanVerificationDetector;
import com.hzj.playwright.core.notifier.TaskNotifierSupport;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.hzj.playwright.provider.entity.DetectorConfig;
import com.microsoft.playwright.Frame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
        this(playwrightService, null, null, null);
    }

    /**
     * 自定义选择器与单个检测器。
     *
     * @param playwrightService 通用采集服务
     * @param selectors         站点选择器，为空时用 {@link TaobaoSelectors#defaults()}
     * @param challengeDetector 检测器，为空时按选择器里的特征构建
     */
    public TaobaoSiteAdapter(PlaywrightService playwrightService,
                             TaobaoSelectors selectors,
                             ChallengeDetector challengeDetector) {
        this(playwrightService, selectors,
                challengeDetector == null ? null : List.of(challengeDetector), null);
    }

    /**
     * 完整构造器：显式传入检测器列表与开关。
     *
     * <p>列表顺序即执行顺序；为空时按 {@link TaobaoSelectors} 里的站点特征构建
     * （人机校验 + 验证码），开关来自 Starter 的静态配置。</p>
     *
     * @param detectorConfig 检测器开关，为空时按全开处理
     */
    public TaobaoSiteAdapter(PlaywrightService playwrightService,
                             TaobaoSelectors selectors,
                             List<ChallengeDetector> challengeDetectors,
                             DetectorConfig detectorConfig) {
        super(playwrightService);
        this.selectors = selectors == null ? TaobaoSelectors.defaults() : selectors;
        this.challengeDetectors = (challengeDetectors == null || challengeDetectors.isEmpty())
                ? buildDetectors(this.selectors, detectorConfig)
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
     * 采集单页搜索结果。
     *
     * @param keyword 关键词
     * @param pageNo  页码，从 1 开始
     * @return 统一商品列表
     */
    @Override
    public List<ProductItem> search(String keyword, int pageNo) {
        return search(keyword, pageNo, null);
    }

    /**
     * 采集单页搜索结果，失败时按任务选项通知 / 等待 / 重试。
     *
     * @param keyword     关键词
     * @param pageNo      页码，从 1 开始
     * @param taskOptions 任务选项，可为空（为空时失败直接抛出）
     * @return 统一商品列表
     */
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
    public PaginationResult<ProductItem> searchPages(String keyword, int startPage, int endPage) {
        return searchPages(keyword, PlaywrightPageTaskOptions.of(startPage, endPage));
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
     * 采集商品详情。
     *
     * @param url 商品详情页地址
     * @return 商品详情
     */
    @Override
    public ProductItem detail(String url) {
        return detail(url, null);
    }

    /**
     * 采集商品详情，失败时按任务选项通知 / 等待 / 重试。
     *
     * @param url         商品详情页地址
     * @param taskOptions 任务选项，可为空
     * @return 商品详情
     */
    public ProductItem detail(String url, PlaywrightTaskOptions taskOptions) {
        Function<PlaywrightPage, ProductItem> action = page -> {
            page.open(url);
            // 详情页同样要遵守任务级人工接管选项，否则带 humanWait 的调用仍会在滑块前直接失败
            assertHumanGate(page, taskOptions);
            ProductItem item = new ProductItem();
            applySource(item, null);
            item.setUrl(page.url());
            item.setItemId(itemIdFromUrl(page.url()));
            String title = firstText(page, selectors.getDetailTitleSelector());
            item.setTitle(title != null ? title : trimToNull(page.title()));
            item.setPrice(parsePrice(firstText(page, selectors.getDetailPriceSelector())));
            item.setShopName(firstText(page, selectors.getDetailShopSelector()));
            item.setImageUrl(imageSrc(page, selectors.getDetailImageSelector()));
            return item;
        };
        return taskOptions == null
                ? playwrightService.execute(action)
                : playwrightService.execute(taskOptions, action);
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
     * 详情页主图地址。
     */
    private String imageSrc(PlaywrightPage page, String selector) {
        List<ExtractedElement> elements = page.extract(selector);
        return elements.isEmpty() ? null : absoluteUrl(attr(elements.get(0), "src"));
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

    /**
     * 按淘宝选择器里的校验特征组装检测器列表。
     *
     * <p>站点自己提供人机校验与验证码两个实现，交给 {@link DetectorChains} 按开关合并；
     * 返回值就是普通的 {@code List}，没有管理器、没有容器收集，执行由
     * {@link #detectChallenge} 与 {@link ChallengeGuard#await} 直接遍历。</p>
     *
     * <p>顺序由检测器自身的 {@code order()} 决定：人机校验（10）优先，淘宝绝大多数拦截
     * 是滑块 / punish 页；验证码（20）作为兜底，避免图形验证码页漏判成「选择器失效」。</p>
     */
    private static List<ChallengeDetector> buildDetectors(TaobaoSelectors selectors, DetectorConfig config) {
        ChallengeDetector siteHumanVerification = HumanVerificationDetector.builder()
                .selectors(selectors.getHumanVerificationSelectors())
                .urlPatterns(selectors.getCaptchaUrlPatterns())
                .build();
        ChallengeDetector siteCaptcha = CaptchaDetector.builder()
                .selectors(selectors.getCaptchaSelectors())
                .build();
        return DetectorChains.build(config, List.of(siteHumanVerification, siteCaptcha));
    }
}
