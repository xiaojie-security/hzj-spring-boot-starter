# test-starter 使用示例

本工程演示如何配置与使用 `playwright-spring-boot-starter`，并展示「通用采集能力」与「站点专门适配」的分层关系。

## 一、依赖与前置条件

`pom.xml` 依赖：

```xml
<dependency>
    <groupId>com.hzj.playwright</groupId>
    <artifactId>playwright-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

前置：本地 `hzj-common` 与 `playwright-spring-boot-starter` 需先安装到本地仓库：

```bash
mvn -f hzj-common/pom.xml install -DskipTests
mvn -f playwright-spring-boot-starter/pom.xml install -DskipTests
```

## 二、配置：必须提供两个 Provider Bean

Starter 采用纯 Provider 模式，**不读取 `application.yml` 自动装配**。缺少任一 Provider 则整条链路不装配。

示例实现见 `config/PlaywrightProviderConfig.java`：

- `PlaywrightStaticConfigProvider`：**构造时读取一次**。先用 `launchMode` 选择启动模式，两种模式各带一组参数——`LAUNCH` 读 `launch`（内核、通道、内核目录、是否下载、无头、超时），`CDP` 读 `cdp`（调试地址、连接超时、附加头）。内核来源全部在这一处配置，无需任何环境变量。
- `PlaywrightRuntimeConfigProvider`：视口、语言、登录态、等待策略、安全模式——**每次 `newPage()` 读取**，可运行时刷新。

示例把运行时配置放在 `AtomicReference` 中，`refreshRuntimeConfig()` 可让下一次任务立即生效，无需重启或重建浏览器。真实项目可改为监听配置中心推送。

`application.yml` 里的 `playwright.*` 只被本示例的 Provider 手动读取，Starter 本身不绑定。

### CDP 接管模式：用真实浏览器会话应对风控

淘宝一类站点的滑块若返回 `error:kng6`，属于环境级拒绝：浏览器被判定为自动化，滑对也不会放过。此时换 cookie 无效——cookie 解决「你是谁」，解决不了「你像不像人」。

Starter 支持直接接管用户手动打开的 Chrome：

```bash
chrome.exe --remote-debugging-port=9222 --user-data-dir=C:\tmp\chrome-cdp
```

在弹出的窗口里人工登录淘宝，然后在 `application.yml` 里把启动模式切到 CDP，并把端点写进去：

```yaml
playwright:
  launch-mode: CDP
  cdp:
    endpoint: http://127.0.0.1:9222
    timeout: 30000
```

端点属于**启动期配置**，请求里不再传：

```bash
curl "http://127.0.0.1:8088/taobao/search?keyword=耳机"
```

`launch-mode` 是唯一模式开关，参数与模式错配一律**启动即失败**（`AbstractBrowserManager#validate`）：

- `launch-mode: CDP`：必须给 `cdp.endpoint`，没给直接启动失败，不会退化成在本机悄悄开一个浏览器；
- `launch-mode: LAUNCH`（默认）：自行启动浏览器，此时给了 `cdp.endpoint` 会被拒绝，而不是静默忽略。

端点只在一处声明的好处是它永远只有一个来源。多客户机（每台一个隧道端口）需要的是上层会话表——按 `sessionId` 解析出该会话的回环端口，再构造 `CdpConfig` 交给启动期配置，而不是把端点塞回每个请求。

几点关键语义：

- 浏览器进程由用户启动，没有 Playwright 的自动化启动标记；`launch` 下的 `channel` / `headless` / `args` 全部忽略。
- Starter 复用该浏览器的现有上下文（默认上下文），因此人工登录的 cookie 和刚解开的验证票据都在，不会因为任务重试而丢失。
- 任务结束只关闭当前标签页，不会关掉用户的浏览器窗口；`storageStatePath` 在 CDP 模式下被忽略并给出警告。
- 验证仍由真人完成，框架只负责检测、通知与等待，不做任何识别或绕过。

## 三、使用的三个层次

### 层次一：通用能力层（PlaywrightService）——一行式采集

```java
String text = playwrightService.text(url);
List<LinkInfo> links = playwrightService.links(url);
List<Map<String,String>> rows = playwrightService.table(url, "table#prices");
PageSnapshot snapshot = playwrightService.snapshot(url);
byte[] png = playwrightService.screenshot(url, path, true);
```

### 层次二：通用能力层（PlaywrightService）——链式编排

```java
String result = playwrightService.execute(page -> page
        .open(url)
        .waitForSelector("#list")
        .fill("input[name=q]", "关键词")
        .press("input[name=q]", "Enter")
        .click("a.next")
        .text());
```

`execute()` / `run()` 用 try-with-resources 自动关闭页面与 Context，异常时同样释放。

### 任务级选项：异常通知 + 等待重试

「失败怎么办」收在一个 `PlaywrightTaskOptions` 里，只对那一次调用生效；不传就按默认（中断、不通知）。示例中的 `notifier/DemoTaskNotifier.java` 只把异常打印到日志并保存在内存，真实项目替换为自己的渠道即可：

```java
public class WecomTaskNotifier implements TaskNotifier {
    @Override
    public void notify(TaskNotification notification) {
        // notification.getAttempt() / getMaxAttempts() / isWillRetry()
        // 推送企业微信 / 钉钉 / 邮件
    }
}
```

```java
PlaywrightTaskOptions options = PlaywrightTaskOptions.builder()
        .notifier(wecomNotifier)                      // 失败回调，可为空
        .failureStrategy(FailureStrategy.RETRY_WAIT)  // ABORT（默认）/ RETRY_WAIT
        .maxRetries(3)                                // 重试次数，不含首次
        .retryInterval(60_000)                        // 每次重试前等待 60 秒
        .build();

service.execute(options, page -> page.open(url).text());
service.run(options, page -> page.click("#next"));
PlaywrightPage page = service.open(url, options);
```

等价简写：`PlaywrightTaskOptions.retryWait(3, Duration.ofMinutes(1), wecomNotifier)`。

执行顺序是：**失败 → 通知 → 等待 → 重试整个任务**。重试会新建 Context、重新读取运行时配置，所以人工更新 `storageState` 后下一次尝试就能带上新登录态；重试预算耗尽则抛出最后一次的原始异常。同一次任务的多次通知共享一个 `taskId`，通知里带 `attempt` / `maxAttempts`，人工据此判断还剩几次机会。

三点必须注意：

- 重试是**从头再跑**，不是断点续跑；有副作用的流程（下单、提交）要么幂等，要么用 `ABORT`。
- 等待是**阻塞**的，`RETRY_WAIT` 会占住线程，请放到专用任务线程池，别挂在 Web 请求线程上。
- 通知是 best-effort：推送失败只记日志，不会覆盖原始任务异常；URL 已去掉 query/fragment，不会把 token 带出去。

### 人机校验：检测器由调用方持有，只检测不绕过

检测能力在 `core/detector` 下按策略接口拆分：`ChallengeDetector` + `HumanVerificationDetector`（滑块 / punish 风控页）+ `CaptchaDetector`（图形 / 短信验证码）。**没有管理器，也没有容器自动收集**：检测器是一个普通列表，调用方自己持有、自己按顺序执行。

**特征归属**：内置的两个检测器只带跨站点文案（`请完成安全验证`、`verify you are human`、`unusual traffic`），`#nc_1_wrapper`、`#baxia-dialog`、`#J_CheckCode` 这类选择器属于站点知识，由站点层注入——所以下面「站点定制」那段不是可选项，而是接入站点时必做的一步。

```java
// 站点定制：把淘宝的选择器与 URL 特征补齐（实际由 TaobaoSelectors 提供）
ChallengeDetector siteHuman = HumanVerificationDetector.builder()
        .selectors(List.of("#nc_1_wrapper", "#baxia-dialog"))
        .urlPatterns(List.of("_____tmd_____", "punish"))
        .build();
ChallengeDetector siteCaptcha = CaptchaDetector.builder()
        .selectors(List.of("#J_CheckCode"))
        .build();

// 列表顺序就是执行顺序
List<ChallengeDetector> detectors = List.of(siteHuman, siteCaptcha);

ChallengeHit hit = ChallengeGuard.detect(page.raw(), siteHuman);   // 单个：只要结果（type / reason / frameUrl），不抛
ChallengeGuard.assertNone(page.raw(), siteHuman);                  // 命中抛 HumanChallengeException
ChallengeGuard.await(page.raw(), detectors, 120_000, 2_000);       // 整组一起等，超时才抛
```

淘宝 / 阿里系的滑块不是渲染在主文档里，而是把 `punish` 页面装进 `iframe`，所以只查主文档会漏判（最后报成「商品元素没匹配到」）。检测器会遍历所有 frame 逐帧判定，**但只认可见 frame**：验证通过后淘宝把 punish iframe 隐藏而非移除，隐藏 frame 的 `body.innerText` 仍能读到「请拖动下方滑块」，不过滤可见性就会在人工过完滑块后一直判「校验未解除」直到超时。

新增校验形态不用改框架：实现 `ChallengeDetector`，加进自己的列表即可。**没有装配器，也没有配置开关**——starter 的 `PlaywrightStaticConfig` 只管浏览器怎么起（launch / cdp / 超时），检测器传几个就检测几种，传空列表就是一个都不检测。

只识别、不破解：滑块和点选必须真人在真实浏览器里完成。示例工程里 `/demo/captcha-check` 用本地 `fixtures/challenge.html` 演示命中，`/demo/retry-task` 用抛 `HumanChallengeException` 的方式模拟「人工在重试预算内解决了验证码」。

**人工接管用 `humanWait`，不要用 `retryWait`**：重试会新建上下文，人工刚解开的验证票据会丢。

```java
// 暂停 → 通知 → 人工在同一个窗口里拖滑块 → 继续采集
PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(Duration.ofSeconds(90), notifier);
List<ProductItem> items = taobaoSiteAdapter.search("华为手机", 1, options);
```

### 分页任务：起止页码 + 断点续采

分页任务用独立的 `PlaywrightPageTaskOptions`，不复用普通任务的 `PlaywrightTaskOptions`：普通任务只关心失败怎么办，分页还要关心从第几页抓到第几页。失败处理通过 `taskOptions` 组合进去，不重复定义。

```java
PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
        .startPage(1)                 // 从第 1 页开始（续采时填断点页）
        .endPage(10)                  // 抓到第 10 页；不知总数时填大值，靠空页停止
        .pageInterval(2000)           // 每页之间停 2 秒
        .stopOnEmptyPage(true)        // 采到 0 条视为最后一页
        .taskOptions(PlaywrightTaskOptions.retryWait(2, 30_000, notifier))  // 单页重试预算
        .build();

PaginationResult<Item> result = playwrightService.paginate(options,
        pageNo -> "https://example.com/search?q=耳机&page=" + pageNo,   // 站点知识：地址怎么拼
        (page, pageNo) -> page.extract(".item").stream().map(Item::from).toList());  // 单页怎么采
```

失败不是异常，是返回值：

```java
if (result.isIncomplete()) {
    // 已采到的数据照样在 result.getItems() 里，先落库
    save(result.getItems());
    // 下次把断点页写回 startPage 继续，不会从头重抓
    resumeFrom(result.nextStartPage());
}
```

- 单页重试：某一页失败按 `taskOptions` 预算就地重试，不重放已采页面；预算耗尽才停整轮。
- 断点续采：`lastSuccessPage` 是最后一个采到数据的页，`nextStartPage()` 即下次起点。
- 每页明细在 `result.getPages()`（页码、条数、尝试次数、耗时、失败原因），通知里额外带 `pageNo`。

示例：`/demo/paginate?start=1&end=6` 会抓到第 3 页、第 4 页发现空数据即结束；`/demo/paginate?start=1&end=6&breakPage=2&retries=1` 模拟第 2 页加载失败，返回 `lastSuccessPage=1`、`nextStartPage=2`，再用 `start=2` 调用即可接着采。

淘宝真实接口：

```
GET /taobao/pages?keyword=华为&startPage=1&endPage=3&pageIntervalMs=2000
→ {"ok":true,"totalItems":120,"lastSuccessPage":3,"nextStartPage":4,
   "pages":[{"pageNo":1,"itemCount":47,"success":true,...}],"items":[...]}

# 某页失败中断时，用断点续采（不必从头抓）
GET /taobao/pages?keyword=华为&startPage=2&endPage=3
```

### 层次三：站点业务层（SiteAdapter）——针对某个网站的专门适配

这是「爬取淘宝 / 京东这类平台」的正确落点。

- `SiteAdapter`：定义统一商品模型与 `search / searchPage / searchPages / detail / snapshot` 接口，业务代码只依赖它。
- `AbstractSiteAdapter`：收敛「打开页面 + 等待选择器 + 采集 + 映射 + 通用分页」的样板代码。
- `DemoMallAdapter`：具体站点实现，只需声明 URL 规则、选择器、字段映射。

三种商品模型各司其职：`ProductItem`（列表卡片行）、`ProductDetail`（详情页：图集 / 规格参数 / SKU）、`ProductPage`（单页结果：关键词 + 页码 + 商品）。多页汇总与断点续采用 `PaginationResult<ProductItem>`。

新增一个站点时，新增一个 `XxxAdapter extends AbstractSiteAdapter` 即可，不改采集引擎、不改业务调用方。

```java
// 单页（带关键词 / 页码 / 抓取时间）
ProductPage page = demoMallAdapter.searchPage("耳机", 1);

// 多页 + 断点续采
PaginationResult<ProductItem> result = demoMallAdapter.searchPages("耳机", 1, 10);
if (result.isIncomplete()) {
    resumeFrom(result.nextStartPage());
}
```

## 四、启动与验证

```bash
mvn -f test-starter/pom.xml spring-boot:run
```

无需任何环境变量。当前配置为 `launch-mode: CDP`（接管 `http://127.0.0.1:9222`），启动前需先按「二、CDP 接管模式」手动打开带调试端口的 Chrome 并登录淘宝。

如需切回普通启动模式，在 `application.yml` 中改用 `launch` 段参数：

```yaml
playwright:
  launch-mode: LAUNCH
  launch:
    channel: chrome          # 使用系统 Chrome，不下载内核
    headless: false
```

`channel` 与 `executable-path` 互斥，二选一；也可清空 `channel` 改用 `browsers-path: D:/ms-playwright` 指定已下载内核目录。只有确实要驱动自行下载时才设 `download-browser: true`。

接口（端口 8088）：

| 接口 | 说明 |
| --- | --- |
| `GET /demo/chain` | 链式编排：打开本地 fixture，等待元素，取标题 |
| `GET /demo/search?keyword=耳机&pageNo=1` | 站点适配器：返回统一商品列表 |
| `GET /demo/snapshot?url=...` | 生成结构化元素引用快照 |
| `GET /demo/text?url=...` | 一行式采集标题与正文 |
| `GET /demo/safe-mode?enabled=true` | 运行时刷新安全模式配置 |
| `GET /demo/notify-fail` | 传入示例通知器并主动抛错，验证任务级异常通知 |
| `GET /demo/retry-task?failTimes=2&retries=3&intervalMs=300` | 任务选项：失败通知 + 等待重试，人工"解决"后继续 |
| `GET /demo/captcha-check?url=...` | 人机校验检测，默认用本地 challenge.html |
| `GET /demo/paginate?start=1&end=6` | 分页采集：抓到空页自动结束，返回断点页 |
| `GET /demo/paginate?start=1&end=6&breakPage=2&retries=1` | 分页中途失败：停在断点，再用 `start=2` 续采 |
| `GET /demo/notifications` | 查看示例通知器收到的通知摘要 |
| `GET /taobao/search?keyword=华为手机&pageNo=1&humanWaitSeconds=90` | 单页搜索：出现滑块时通知并原地等人工拖动，解开后继续；超时返回 `needHuman` |
| `GET /taobao/pages?keyword=华为&startPage=1&endPage=3&pageIntervalMs=2000&stopOnEmptyPage=true&humanWaitSeconds=90` | 分页采集：返回 `items`、`pages`（每页条数/耗时/失败原因）、`nextStartPage`（续采断点）；空页或失败提前结束 |
| `POST /taobao/detail` | 商品详情采集：标题/价格/店铺/主图；出现滑块同样可等人工处理。请求体见下方示例，`exportPath=true` 时额外导出 `商品详情.xlsx` |
| `GET /taobao/state/import?src=D:/cookies.json&dst=D:/state/taobao.json` | 把浏览器扩展导出的 cookie 转成 Playwright storageState，并校验关键 cookie 是否带上 |
| `GET /taobao/state/activate?path=D:/state/taobao.json` | 让后续任务使用已导入的登录态；下一次 `newPage()` 生效，无需重启。传空路径表示停用 |
| `GET /taobao/state/current` | 查看当前生效的登录态文件路径 |
| `GET /taobao/state/verify?path=D:/state/taobao.json` | 用指定登录态单独开一个浏览器验证：cookie 是否生效、是否仍要过滑块、能否拿到商品 |

`/taobao/detail` 用 POST + JSON body，因为商品详情页地址带一堆埋点与推广参数，
里面的 `&` 一旦出现在 query string 就会被当成参数分隔符，后面的 `id` 直接丢失
（天猫对无 id 的详情页返回 `204 No Content`，浏览器只报 `net::ERR_ABORTED`）。

```bash
curl -X POST http://localhost:8088/taobao/detail \
  -H "Content-Type: application/json" \
  -d '{"itemId":"1077813198009","exportPath":true,"exportDir":"D:/导出"}'
```

- `url` 与 `itemId` 二选一，`itemId` 优先；`url` 必须含 `id=数字`，否则入口直接拒绝
- `exportPath=true` 时响应变成 `{ok, detail, exportFile, exportRows, exportError}`，
  导出失败不影响已采到的详情

实测结果：

```
/demo/chain      → 搜索结果
/demo/search     → {"count":3,"siteId":"demo-mall","items":[...]}
/demo/safe-mode  → {"safeMode":true,"message":"下一次 newPage() 生效"}
/demo/notify-fail → {"error":"演示：任务异常","notified":true,"last":{...}}
```

## 五、关于适配真实电商平台的说明

`PlaywrightService` 是**通用聚合能力层**，负责浏览器自动化与数据提取，与具体站点无关；它本身不会、也不应该内置淘宝、京东等站点的选择器与业务流程。平台适配属于业务层职责，按层次三的方式实现。

接入真实站点时需在适配器内额外处理：

1. **登录态**：通过运行时 Provider 的 `storageStatePath` 复用登录态，或实现登录流程后 `saveStorageState()`。

   **自己提供 cookie / UA 的做法**（推荐先这样试，成本最低）：

   ```java
   @Bean
   public PlaywrightRuntimeConfigProvider playwrightRuntimeConfigProvider(
           @Value("${playwright.storage-state:}") String storageState,
           @Value("${playwright.user-agent:}") String userAgent) {
       return () -> PlaywrightRuntimeConfig.builder()
               .storageStatePath(storageState.isBlank() ? null : storageState)
               .userAgent(userAgent.isBlank() ? null : userAgent)
               .locale("zh-CN")                 // 与导出 cookie 的浏览器对齐
               .timezoneId("Asia/Shanghai")
               .build();
   }
   ```

   导出与转换：在**日常 Chrome** 里登录/通过一次验证 → 用 Cookie-Editor 之类扩展导出 JSON（必须包含 httpOnly，`cookie2`/`t`/`_tb_token_` 都在 httpOnly 里）→ `GET /taobao/state/import` 转成 storageState → `GET /taobao/state/verify` 确认能拿到商品。

   两个必须知道的坑：

   - **cookie 解决的是「你是谁」，不解决「你像不像人」**。若 `verify` 显示 cookie 已加载但仍要过滑块，说明浏览器指纹被判成自动化，换 cookie 无效。优先改用上文的 **CDP 接管模式**；持久化 profile 仍由 Playwright 启动，指纹问题不一定能解决；长期稳定则走官方接口。
   - UA 要么不填（用浏览器真实 UA），要么与导出 cookie 的浏览器完全一致；UA 与 cookie 的 `sgcookie` 不匹配会直接被判失败。

2. **动态选择器**：站点改版时只改适配器中的选择器常量。
3. **分页与翻页**：在适配器的 `search()` 中编排页码 URL 或点击「下一页」。
4. **风控与频率**：控制访问频率，避免高频请求；不要绕过验证码、滑块等站点保护机制。遇到风控时可以用 `TaskNotifier` 把异常推给运营，由真人登录/处理后更新登录态，再继续下一轮任务。
5. **合规性**：遵守目标站点的 `robots.txt`、服务条款与相关法律法规；本组件只提供浏览器自动化能力，不对抓取行为的合规性负责。

安全提醒：处理不可信页面时建议开启运行时配置的 `safeMode=true`，提交、支付、删除类动作会被 `ActionGuard` 拦截；凭据字段的值不会被采集或回显。
