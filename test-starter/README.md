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

- `PlaywrightStaticConfigProvider`：浏览器内核、通道、内核目录（browsersPath）、是否下载（downloadBrowser）、无头模式、超时——**构造时读取一次**。内核来源全部在这一处配置，无需任何环境变量。
- `PlaywrightRuntimeConfigProvider`：视口、语言、登录态、等待策略、安全模式、异常通知器名称——**每次 `newPage()` 读取**，可运行时刷新。

示例把运行时配置放在 `AtomicReference` 中，`refreshRuntimeConfig()` 可让下一次任务立即生效，无需重启或重建浏览器。真实项目可改为监听配置中心推送。

`application.yml` 里的 `playwright.*` 只被本示例的 Provider 手动读取，Starter 本身不绑定。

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

### 任务异常通知

任务边界（`newPage` / `execute` / `run` / `open`）发生异常时，Starter 会按运行时配置的 `taskNotifier` 分发通知。示例中的 `notifier/DemoTaskNotifier.java` 只把异常打印到日志并保存在内存，真实项目替换为自己的渠道即可：

```java
@Component
public class WecomTaskNotifier implements TaskNotifier {
    @Override
    public String name() { return "wecom"; }

    @Override
    public void notify(TaskNotification notification) {
        // 推送企业微信 / 钉钉 / 邮件
    }
}
```

```java
PlaywrightRuntimeConfig.builder().taskNotifier("wecom").build(); // 只通知 wecom
PlaywrightRuntimeConfig.builder().taskNotifier("*").build();     // 广播所有通知器
```

通知是 best-effort：推送失败只记日志，不会覆盖原始任务异常。通知内容中的页面 URL 已去掉 query/fragment，不会把 token 带出去。

### 层次三：站点业务层（SiteAdapter）——针对某个网站的专门适配

这是「爬取淘宝 / 京东这类平台」的正确落点。

- `SiteAdapter`：定义统一商品模型与 `search/detail/snapshot` 接口，业务代码只依赖它。
- `AbstractSiteAdapter`：收敛「打开页面 + 等待选择器 + 采集 + 异常包装」的样板代码。
- `DemoMallAdapter`：具体站点实现，只需声明 URL 规则、选择器、字段映射。

新增一个站点时，新增一个 `XxxAdapter extends AbstractSiteAdapter` 即可，不改采集引擎、不改业务调用方。

```java
List<SiteAdapter.ProductItem> items = demoMallAdapter.search("耳机", 1);
```

## 四、启动与验证

```bash
mvn -f test-starter/pom.xml spring-boot:run
```

无需任何环境变量。当前配置 `channel: chrome` + 默认 `downloadBrowser: false`，启动时日志会打印 `assembly 按配置跳过内核下载`，不会下载 Chromium。

如需改用已下载好的内核，在 `application.yml` 中清空 `channel` 并指定目录：

```yaml
playwright:
  channel: ""
  browsers-path: D:/ms-playwright
```

驱动会从该目录读取内核，不联网下载。只有确实要驱动自行下载时才设 `download-browser: true`。

接口（端口 8088）：

| 接口 | 说明 |
| --- | --- |
| `GET /demo/chain` | 链式编排：打开本地 fixture，等待元素，取标题 |
| `GET /demo/search?keyword=耳机&pageNo=1` | 站点适配器：返回统一商品列表 |
| `GET /demo/snapshot?url=...` | 生成结构化元素引用快照 |
| `GET /demo/text?url=...` | 一行式采集标题与正文 |
| `GET /demo/safe-mode?enabled=true` | 运行时刷新安全模式配置 |
| `GET /demo/notify-fail` | 开启示例通知器并主动抛错，验证异常通知链路 |
| `GET /demo/notifications` | 查看示例通知器收到的通知摘要 |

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
2. **动态选择器**：站点改版时只改适配器中的选择器常量。
3. **分页与翻页**：在适配器的 `search()` 中编排页码 URL 或点击「下一页」。
4. **风控与频率**：控制访问频率，避免高频请求；不要绕过验证码、滑块等站点保护机制。遇到风控时可以用 `TaskNotifier` 把异常推给运营，由真人登录/处理后更新登录态，再继续下一轮任务。
5. **合规性**：遵守目标站点的 `robots.txt`、服务条款与相关法律法规；本组件只提供浏览器自动化能力，不对抓取行为的合规性负责。

安全提醒：处理不可信页面时建议开启运行时配置的 `safeMode=true`，提交、支付、删除类动作会被 `ActionGuard` 拦截；凭据字段的值不会被采集或回显。
