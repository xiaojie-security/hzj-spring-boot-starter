# Playwright Spring Boot Starter 系统架构说明

> 模块坐标：`com.hzj.playwright:playwright-spring-boot-starter:1.0.0`
> 基于 Spring Boot 3.2.4 / Java 17 / Playwright Java 1.64.0
> 配置模式对齐仓库内 `wechat-spring-boot-starter` 的 `StaticConfigProvider` + `RuntimeConfigProvider` 双层 Provider 范式

---

## 1. 定位与目标

本 Starter 把 Playwright Java 封装为 Spring Boot 自动装配组件，让业务侧用**类似 Python Playwright 的链式调用**完成浏览器自动化采集，同时把浏览器生命周期、配置分层、资源隔离与安全约束收敛到组件内部。

设计目标：

| 目标 | 实现方式 |
| --- | --- |
| 类 Python 的自动化体验 | `PlaywrightPage` 提供 `open → wait/click/fill → extract` 链式 API |
| 启动期 / 任务期配置分离 | 两个 Provider 分别对应浏览器级与 Context 级参数 |
| 任务间零状态污染 | 每个任务独立 `BrowserContext + Page`，用完即关 |
| 不拖慢应用启动 | `Playwright`、`BrowserManager`、`PlaywrightService` 三个 Bean 均 `@Lazy` |
| 安全红线内置 | 凭据不采集不回显、页面内容视为数据、高风险动作经 `ActionGuard` |
| 异常可观测 | 任务异常经 `TaskNotifier` 扩展点分发，通知渠道由接入方实现 |
| 失败可容错 | `PlaywrightTaskOptions` 提供中断 / 等待重试两种策略，重试重建上下文 |
| 分页可续采 | `PlaywrightPageTaskOptions` 声明起止页码，失败停在断点，`nextStartPage()` 续采 |
| 可被替换 | 所有 Bean 均有 `@ConditionalOnMissingBean`，Provider 由使用方提供 |

---

## 2. 分层架构

```mermaid
graph TB
    subgraph L1["① 业务应用层"]
        BIZ["业务服务 / 定时任务 / 控制器"]
    end

    subgraph L2["② 服务门面层"]
        SVC["PlaywrightService<br/>DefaultPlaywrightService"]
    end

    subgraph L3["③ 页面封装层"]
        PG["PlaywrightPage<br/>链式 API + 内置 JS 采集脚本"]
    end

    subgraph L4["④ 浏览器生命周期层"]
        BM["BrowserManager<br/>AbstractBrowserManager / DefaultBrowserManager"]
    end

    subgraph L5["⑤ 驱动层"]
        PW["Playwright → Browser → BrowserContext → Page"]
    end

    subgraph CFG["配置层（Provider）"]
        SP["PlaywrightStaticConfigProvider<br/>启动期读取一次"]
        RP["PlaywrightRuntimeConfigProvider<br/>每任务读取一次"]
    end

    subgraph SAFE["安全层"]
        AG["ActionGuard<br/>DefaultActionGuard"]
    end

    subgraph OBS["可观测与容错层"]
        TO["PlaywrightTaskOptions<br/>通知器 / 策略 / 重试次数 / 等待时长"]
        RT["TaskRetrySupport<br/>失败 → 通知 → 等待 → 重试"]
        NT["TaskNotifier<br/>每次任务由调用方传入"]
    end

    BIZ -->|一行式采集 / 链式编排| SVC
    BIZ -->|直接使用底层能力| PG
    BIZ -->|每次调用传入任务选项| TO
    SVC --> BM
    SVC --> PG
    PG --> AG
    PG -->|raw / context| PW
    BM -->|惰性启动 / newContext| PW
    SP -->|构建期一次| BM
    RP -->|newPage 时| BM
    RP -->|safeMode / 等待策略 / 快照上限| PG
    TO --> RT
    SVC -->|open 阶段| RT
    BM -->|execute / run| RT
    RT -->|每次失败回调| NT
    RT -->|RETRY_WAIT 重新建页面| BM
```

`PlaywrightTaskOptions` 是任务级选项：`execute(options, action)` / `run(options, action)` / `open(url, options)` 直接传入，只对本次调用生效，不引入全局配置项。它把「失败怎么办」的四件事收在一个对象里——通知器、处理策略（中断 / 等待重试）、重试次数、等待时长。`TaskRetrySupport` 是唯一执行这个策略的地方，`DefaultBrowserManager` 与 `DefaultPlaywrightService` 都委托给它。

### 各层职责

| 层 | 关键类 | 职责 | 生命周期 |
| --- | --- | --- | --- |
| 服务门面 | `PlaywrightService` / `DefaultPlaywrightService` | 对外"打开页面即采集"的一行式 API；每个方法内部走 `execute` 自动释放资源 | 单例 |
| 页面封装 | `PlaywrightPage` | 把底层 API 包装成链式调用；承载 6 段浏览器内 JS 采集脚本；绑定一个 Context | 每任务 |
| 生命周期 | `BrowserManager` / `DefaultBrowserManager` | 持有 Playwright 与**单个 Browser**，惰性启动、线程安全；创建并隔离 Context | 单例 |
| 驱动 | `com.microsoft.playwright.*` | 真实浏览器操作 | Browser 单例 / Context 每任务 |
| 配置 | 两个 Provider + 配置实体 | 提供启动期与任务级参数 | Provider 单例 / 配置对象按需 |
| 安全 | `ActionGuard` / `DefaultActionGuard` | 点击、提交前的风险判定与拦截 | 单例 |
| 容错 | `PlaywrightTaskOptions` / `TaskRetrySupport` | 任务级失败策略：通知 → 等待 → 重试，重试重建页面与上下文 | 每次任务 |
| 可观测 | `TaskNotifier` | 任务异常回调，通知实现由业务提供，按任务传入 | 每次任务 |

---

## 3. 双层配置模型（核心设计）

### 3.1 继承关系

```
com.hzj.common.provider.ConfigProvider<T>
        ├── StaticConfigProvider<T>   → PlaywrightStaticConfigProvider  → PlaywrightStaticConfig
        └── RuntimeConfigProvider<T>  → PlaywrightRuntimeConfigProvider → PlaywrightRuntimeConfig
```

与 wechat starter 一致：`ConfigProvider` 只有 `getConfig()` 一个方法；两个子接口是**语义标记**，区分读取时机而非行为差异。

### 3.2 配置分层依据

分层的依据是 Playwright Java 1.64 的真实 API 边界：浏览器一旦启动，启动参数不可改；而 `Browser.NewContextOptions` 与页面级参数在每个新 Context 上都可以不同。

| 层级 | 读取时机 | 配置实体 | 对应底层 API | 主要字段 |
| --- | --- | --- | --- | --- |
| **静态** | `PlaywrightConfiguration` 读取**一次**，供驱动与管理器共享 | `PlaywrightStaticConfig` | `BrowserType.LaunchOptions` + 驱动环境 | `browserType`、`headless`、`channel`、`executablePath`、`browsersPath`、`downloadBrowser`、`args`、`slowMo`、`timeout`、`proxy` |
| **运行时** | 每次 `newContext()` / `newPage()` 读取 | `PlaywrightRuntimeConfig` | `Browser.NewContextOptions` + 页面参数 | `viewport`、`userAgent`、`locale`、`timezoneId`、`deviceScaleFactor`、`ignoreHTTPSErrors`、`javaScriptEnabled`、`acceptDownloads`、`storageStatePath`、`proxy`、`waitUntil`（枚举 `WaitUntil`）、`navigationTimeout`、`maxSnapshotElements`、`safeMode` |

`ProxyConfig` 为两层共用；任务级代理会覆盖浏览器级代理。`Viewport` 是 `PlaywrightRuntimeConfig` 的内部类，`enabled=false` 时不设置视口。

### 3.2.1 浏览器内核来源（全部收敛在静态配置）

`PlaywrightStaticConfig` 同时声明启动模式与接管端点：

| 模式 | 枚举值 | 静态配置参数组 | 接管参数来源 | 读取方 |
| --- | --- | --- | --- | --- |
| 普通启动 | `LAUNCH`（默认） | `launch`：`LaunchConfig` | 不接受 | `buildLaunchOptions()` / `launch()` |
| CDP 接管 | `CDP` | 不读取 `launch` 的启动字段 | `cdp`：`CdpConfig` | `connect()` |

**CDP 端点为什么放在静态配置**：单机部署下一个进程只对接一台浏览器，端点由配置文件或环境变量给出一次即可；放回请求参数只会多出第二个来源、两套默认值，还会引入「客户端填错地址、服务端静默连到自己」这类故障。多客户机场景需要的也不是「把端点透传到每个请求」，而是上层的会话表：按 `sessionId` 解析出该会话的回环端口，再构造 `CdpConfig` 交给静态配置。`CdpConfig` 始终是「接管哪台浏览器」的唯一定义。

模式与参数是否自洽，在**启动期**就由 `AbstractBrowserManager#validate` 判定，两种错配都直接失败：

- `CDP` 模式却没给 `cdp.endpoint` → 报错。若放过就会变成「在本机悄悄开一个无头浏览器」，采到的数据与目标浏览器毫无关系；
- `LAUNCH` 模式却给了 `cdp.endpoint` → 报错。若静默忽略，调用方会以为接管成功了。

普通模式的内核开关在 `LaunchConfig` 中，`assembly()` 只从这一处读取，不散落在系统属性或环境变量中：

| 字段 | 作用 | 对应驱动环境 |
| --- | --- | --- |
| `launch.channel` | 使用系统已安装的浏览器通道（chrome / msedge） | 启动参数 `setChannel` |
| `launch.executablePath` | 直接指定浏览器可执行文件 | 启动参数 `setExecutablePath` |
| `launch.browsersPath` | 指向**已下载好的内核目录**，驱动从该目录读取，不联网 | `PLAYWRIGHT_BROWSERS_PATH` |
| `launch.downloadBrowser` | 是否允许驱动联网下载内核，默认 `false` | `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`（false 时） |

三种典型用法：

```java
// 1. 系统 Chrome：无需内核，启动不下载（推荐）
PlaywrightStaticConfig.builder()
        .launch(LaunchConfig.builder().channel("chrome").build())
        .build();

// 2. 已下载内核：指定目录，清空 channel，不联网
PlaywrightStaticConfig.builder()
        .launch(LaunchConfig.builder().browsersPath("D:/ms-playwright").build())
        .build();

// 3. 让驱动自行下载内核（仅此一种情况会联网）
PlaywrightStaticConfig.builder()
        .launch(LaunchConfig.builder().downloadBrowser(true).build())
        .build();
```

> 注意：底层 Playwright 驱动的 `Playwright.create()` 在默认情况下会尝试安装约 200MB 的 Chromium。本 Starter 通过 `CreateOptions.setEnv()` 注入上述环境变量，从源头避免非预期的下载；因此使用 Starter 时无需再手动设置 `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD` 环境变量。
>
> `channel` 与 `executablePath` 互斥，同时设置会在 `buildLaunchOptions()` 阶段快速失败；CDP 模式不读取 `launch` 参数组，不受此限制。

### 3.2.2 CDP 接管模式

`launchMode = CDP` 且静态配置里给了 `cdp.endpoint`（例如 `http://127.0.0.1:9222`，也可以是隧道在服务端那一侧的回环端口）时，浏览器生命周期从「Starter 自行启动」切换为「接管已登录的浏览器」。端点只在一处声明，任务调用不再携带任何选址信息：

```java
PlaywrightStaticConfig.builder()
        .launchMode(BrowserLaunchMode.CDP)
        .cdp(CdpConfig.builder().endpoint("http://127.0.0.1:9222").build())
        .build();

siteAdapter.search("耳机", 1, PlaywrightTaskOptions.defaults());
```

连接建立后缓存复用：第二次调用直接命中已有连接（实测首次握手约 8.5 秒，不缓存则每个请求都要付一次）。单机只有一个端点，缓存里最多一条连接 —— 保留它是为了拿到「空闲 30 分钟回收」与「断线后自动重建」这两件行为。回收只断 WebSocket，浏览器与其标签页保持运行。

| 维度 | 普通启动（LAUNCH） | CDP 接管（CDP） |
| --- | --- | --- |
| 浏览器进程 | `BrowserType.launch()` | 用户手动启动，框架 `connectOverCDP()` |
| 生效参数 | `launch.*`（channel / executablePath / headless / args） | `cdp`（endpoint / timeout / headers） |
| 任务上下文 | 每次任务 `newContext()` | 复用被接管浏览器的现有上下文 |
| 登录态 | `storageStatePath` 每次注入 | 来自浏览器本身，配置被忽略并告警 |
| 页面释放 | 关闭独占 Context | 只关当前标签页，不动用户窗口 |

这样人工登录和刚解开的验证票据都留在同一个真实会话里，不会因为任务重试或页面关闭而丢失；同时避开了由 Playwright 启动带来的自动化标记。适用场景是站点对浏览器指纹敏感、且允许真人介入验证的采集任务。

### 3.3 读取时机示意

```mermaid
sequenceDiagram
    participant APP as Spring 容器
    participant BM as DefaultBrowserManager
    participant SP as StaticConfigProvider
    participant RP as RuntimeConfigProvider

    APP->>BM: 构造（首次注入）
    BM->>SP: getConfig()
    Note right of BM: 全程仅此一次，缓存到 staticConfig
    SP-->>BM: PlaywrightStaticConfig

    APP->>BM: newPage() 任务 A
    BM->>RP: getConfig()
    RP-->>BM: 配置 A（如 zh-CN / storage-A.json）
    Note right of BM: 用配置 A 新建 Context

    APP->>BM: newPage() 任务 B
    BM->>RP: getConfig()
    RP-->>BM: 配置 B（如 en-US / 无登录态）
    Note right of BM: 用配置 B 新建 Context，互不影响
```

这意味着运行时 Provider 可以实现为配置中心 / 缓存 / 数据库的适配器，**不同任务可拿到不同配置**，无需重启应用或重建浏览器。

### 3.4 使用方必须提供两个 Provider

自动配置条件是 `@ConditionalOnBean({PlaywrightStaticConfigProvider.class, PlaywrightRuntimeConfigProvider.class})`——与 wechat starter 一样**不提供配置文件兜底**。缺少任一个 Provider，整条链路不装配。

```java
@Bean
PlaywrightStaticConfigProvider playwrightStaticConfigProvider() {
    PlaywrightStaticConfig staticConfig = PlaywrightStaticConfig.builder()
            .launchMode(BrowserLaunchMode.LAUNCH)
            .launch(LaunchConfig.builder()
                    .browserType(BrowserType.CHROMIUM)
                    .headless(true)
                    .channel("chrome")   // 使用系统 Chrome，避免下载内核
                    .timeout(30000)
                    .build())
            .build();
    return () -> staticConfig;
}

@Bean
PlaywrightRuntimeConfigProvider playwrightRuntimeConfigProvider() {
    return () -> PlaywrightRuntimeConfig.builder()
            .locale("zh-CN")
            .storageStatePath(configCenter.currentStatePath()) // 每任务可不同
            .waitUntil(WaitUntil.NETWORKIDLE)
            .maxSnapshotElements(300)
            .safeMode(true)
            .build();
}
```

---

## 4. 自动装配机制

- 注册入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.hzj.playwright.config.PlaywrightConfiguration`
- 装配条件：两个 Provider Bean 同时存在
- 默认 Bean（均可被自定义 Bean 覆盖）：

| Bean | 默认实现 | 覆盖条件 | 备注 |
| --- | --- | --- | --- |
| `playwright`（`Playwright`） | `AbstractBrowserManager.assembly()` | `@ConditionalOnMissingBean(Playwright.class)` | `destroyMethod=close`，`@Lazy` |
| `playwrightActionGuard`（`ActionGuard`） | `DefaultActionGuard` | `@ConditionalOnMissingBean(ActionGuard.class)` | 可接入审批流 |
| `playwrightBrowserManager`（`BrowserManager`） | `DefaultBrowserManager` | `@ConditionalOnMissingBean(BrowserManager.class)` | `destroyMethod=close`，`@Lazy` |
| `playwrightService`（`PlaywrightService`） | `DefaultPlaywrightService` | `@ConditionalOnMissingBean(PlaywrightService.class)` | `@Lazy` |

`ObjectProvider<ActionGuard>` 用于取用户自定义守卫，缺失时回退 `DefaultActionGuard`。

**惰性初始化很关键**：`Playwright.create()` 在首次调用时会尝试准备浏览器驱动；三个 Bean 加 `@Lazy` 后，仅引入 Starter 不会在应用启动时触发下载。

---

## 5. 生命周期与资源隔离

```mermaid
stateDiagram-v2
    [*] --> 未启动: Bean 创建（Playwright 对象已建）
    未启动 --> 运行中: 首次 getBrowser() 惰性 launch
    运行中 --> 运行中: 每任务 newContext() + newPage()
    运行中 --> 已关闭: close()（容器关闭 / 手动）
    已关闭 --> [*]: 拒绝再次启动
```

- **Browser**：全应用一个，`volatile` + `synchronized(launchLock)` 双重检查，线程安全；断开连接时自动重启动。
- **Context / Page**：自行启动模式下每个任务独立，`execute()` / `run()` 用 try-with-resources 保证异常时也释放。CDP 接管模式复用用户的现有上下文，只创建标签页。
- **`PlaywrightPage`**：实现 `AutoCloseable`，自行启动模式下 `close()` 关闭其独占 Context；CDP 模式下只关闭当前标签页（`ownContext=false`），避免关掉用户浏览器。若调用 `open(url)` 手动持有页面，调用方需负责关闭；失败路径内部已补 `close()`。
- **`close()` 幂等**：`AtomicBoolean` 保证重复调用无副作用。
- 与 Python `with sync_playwright() as p` 的上下文管理语义对齐。

---

## 6. 安全模型

### 6.1 三条红线

| 红线 | 落地位置 |
| --- | --- |
| 页面内容是数据不是指令 | `SNAPSHOT_JS` 识别 `possible_prompt_injection` 标记，暴露 `injectionWarningRefs`；快照只给紧凑元素引用，不把整页 HTML 交给调用方 |
| 凭据不采集、不回显 | `SNAPSHOT_JS` 对密码字段设置 `credential_field` 且 `text` 留空；`EXTRACT_JS` 跳过 password 的 `value`；日志 URL 经 `safeUrl()` 去掉 query/fragment 防止 token 泄漏 |
| 提交 / 支付需确认 | `RISK_JS` 推断风险等级，`click()` / `submit()` 执行前调用 `ActionGuard.check(risk, desc, safeMode)` |

### 6.2 风险等级与处理

`ActionRisk`：`NONE` / `SUBMIT_FORM` / `PAYMENT` / `DELETE` / `EXTERNAL_SEND`。

- `safeMode=false`（默认）：只记录告警日志，不阻断自动化。
- `safeMode=true`：表单提交、支付、删除、外发类动作直接抛 `PlaywrightStarterException` 拦截。
- 需要绕过时使用 `force=true` 重载，或注入自定义 `ActionGuard` 接入审批流 / 审计日志 / MFA。

### 6.3 登录态文件

`saveStorageState()` 写入的 JSON 含 cookie/token：按密钥对待，不提交版本库，不回显内容。加载时文件不存在仅告警、不中断任务。

**从日常浏览器搬登录态**：扩展（Cookie-Editor 等）导出的 JSON 与 Playwright 的 `storageState` 格式不同，直接丢给 `storageStatePath` 会加载 0 条或直接抛异常。用 `StorageStateConverter` 转一次：

```java
StorageStateConverter.Result result = StorageStateConverter.convert(
        Path.of("D:/cookies.json"), Path.of("D:/state/taobao.json"));
result.cookies().size();   // 规范化后条数（name/domain/path 去重）
result.skipped();          // 字段缺失被丢弃的条数
result.hasSessionCookie(); // 是否带上 cookie2 / t / _tb_token_ 等关键项
```

规范化的几个关键点：`expires` 统一成**秒**（会话 cookie 写 -1）、`sameSite` 归一为 `Strict/Lax/None`（`None` 强制 `secure`）、同 `name+domain+path` 去重并补齐属性。

**预期要对齐**：cookie 解决「你是谁」，不解决「你像不像人」。若带 cookie 后页面仍要求人机校验，说明是浏览器指纹（CDP 痕迹、全新 profile、UA 与 cookie 不匹配）被判成自动化，继续加 cookie 没有意义——此时换真实浏览器配置（持久化 profile）或走官方接口。

### 6.4 任务级选项：失败通知 + 等待重试

「失败怎么办」的四件事收在一个对象里，一次调用一份，互不影响：

```java
PlaywrightTaskOptions options = PlaywrightTaskOptions.builder()
        .notifier(wecomNotifier)                      // 失败回调，可为空
        .failureStrategy(FailureStrategy.RETRY_WAIT)  // ABORT（默认）/ RETRY_WAIT
        .maxRetries(3)                                // 重试次数，不含首次执行
        .retryInterval(60_000)                        // 每次重试前等待 60 秒
        .build();

service.execute(options, page -> page.open(url).text());

// 等价简化写法
service.execute(PlaywrightTaskOptions.retryWait(3, Duration.ofMinutes(1), wecomNotifier), action);
```

执行语义由 `TaskRetrySupport` 统一实现：

1. 执行任务；
2. 失败 → 回调通知器，消息里带 `attempt` / `maxAttempts` / `willRetry` / `retryDelayMillis`；
3. `ABORT` 或重试预算耗尽 → 抛出**最后一次的原始异常**；
4. `RETRY_WAIT` 且仍有预算 → 等待 `retryInterval` → 新建页面与上下文、**重新读取运行时配置** → 重跑整个任务；
5. 等待期间线程被中断 → 立即放弃重试，抛原异常并恢复中断标志。

| 参数 | 含义 | 默认 |
| --- | --- | --- |
| `notifier` | 失败回调，通知渠道由接入方实现 | 空，不通知 |
| `failureStrategy` | `ABORT` 中断 / `RETRY_WAIT` 等待重试 | `ABORT` |
| `maxRetries` | 重试次数（不含首次），负数归一为 0 | 0 |
| `retryInterval` | 两次尝试之间的等待毫秒数，负数归一为 0 | 5000 |
| `humanWaitMillis` | 出现人机校验时原地等待人工处理的毫秒数，0 表示直接抛异常 | 0 |

重试的三个前提：

- **任务必须可重复执行**：重试是从头再跑一遍 lambda，不是断点续跑。有副作用的流程（下单、提交表单）要么自己做幂等，要么用 `ABORT`。
- **等待是阻塞的**：`RETRY_WAIT` 会占住当前线程，必须放到专用任务线程池，不要挂在 Web 请求线程上；HTTP 接口只负责投递任务和查询状态。
- **人工更新要能被下一次读到**：登录态走 `storageStatePath`，每次重试重新读取运行时配置，所以人工更新文件后下一次尝试立即生效。

`TaskNotification` 携带任务 ID、失败阶段、脱敏 URL（去掉 query/fragment）、异常类型与消息、尝试序号与重试预算、时间戳。**同一次任务的所有重试共享同一个 `taskId`**，通知渠道可以把「第 1 次失败 → 第 2 次失败 → 最终失败」串成一条轨迹。通知是 **best-effort**：实现抛异常会被捕获并记录日志，绝不覆盖原任务异常，也不会把通知失败变成新的业务失败。耗时推送（HTTP、邮件）应由实现方自行异步化。

接入示例：

```java
public class WecomTaskNotifier implements TaskNotifier {
    @Override
    public void notify(TaskNotification notification) {
        // notification.getAttempt() / getMaxAttempts() / isWillRetry()
        // 推送到企业微信 / 钉钉 / 邮件
    }
}
```

同一个通知器实例可以复用于多个任务，也可以按业务给不同任务传不同实现；Starter 不持有、不缓存任何通知器。

### 6.5 人机校验：检测器由调用方持有，只检测不绕过

识别能力按「策略接口 + 调用方组装列表」组织在 `core/detector`：

| 角色 | 职责 |
| --- | --- |
| `ChallengeDetector` | 检测器接口：`name()` / `order()` / `enabled()` / `detect(page)`，返回 `ChallengeHit` 或 `null`；扩展的唯一契约 |
| `HumanVerificationDetector` | 人机校验（滑块 / 点选 / punish 风控页），跨 frame 判定；内置只有跨站点文案，**不含任何站点选择器** |
| `CaptchaDetector` | 验证码（图形 / 短信 / 报错提示）；同上，选择器只留跨站点命名 |
| `ChallengeGuard` | 页面之外的执行入口：`detect` / `assertNone` / `await`，负责轮询等人工。**`PlaywrightPage` 不参与检测** |
| `ChallengeHit` | 命中结果：`type` + `detector` + `reason` + `frameUrl`（已去 query） |

**没有管理器，也没有容器收集**。检测器就是一个普通列表，调用方自己持有：
要加一种校验形态，往列表里加一个实现；要多个检测器一起判断，按顺序多调几次
`ChallengeGuard.detect`，或把整组交给 `ChallengeGuard.await`。

**特征归属**：`#nc_1_wrapper` / `#baxia-dialog` / `iframe[src*="punish"]` / `#J_CheckCode` 这类
是站点风控组件的命名，属于站点知识，由站点层（如 `TaobaoSelectors`）注入。Starter 只提供
「扫描机制 + payload」两部分：跨站点文案（`请完成安全验证` / `verify you are human` /
`unusual traffic`）与 frame 遍历、可见性过滤、判定顺序。这样新增站点时只需写一份选择器表，
不必重抄 200 行扫描逻辑。

```java
// 站点定制：选择器与 URL 特征全部来自站点层
ChallengeDetector siteHuman = HumanVerificationDetector.builder()
        .selectors(List.of("#nc_1_wrapper", "#baxia-dialog"))
        .urlPatterns(List.of("_____tmd_____", "punish", "x5sec"))
        .build();
ChallengeDetector siteCaptcha = CaptchaDetector.builder()
        .selectors(List.of("#J_CheckCode"))
        .build();

// 只有列表，没有管理器、没有装配器；顺序即执行顺序
List<ChallengeDetector> detectors = List.of(siteHuman, siteCaptcha);

ChallengeHit hit = ChallengeGuard.detect(page.raw(), detectors.get(0));  // 单个：只要结果，不抛
ChallengeGuard.assertNone(page.raw(), siteHuman);                        // 命中抛 HumanChallengeException
ChallengeGuard.await(page.raw(), detectors, 120_000, 2_000);             // 整组一起等，超时抛异常
```

`PlaywrightPage` **不认识任何检测器**：它只负责导航、交互、采集、截图与 `storageState`，
通过 `raw()` 交出原生 `Page`。检测的触发时机、等待时长、命中后的动作全部由业务层决定。

`PlaywrightConfiguration` **不注册任何检测器 Bean**，`PlaywrightStaticConfig` 里**也没有检测器开关**——
启动期配置只回答「浏览器怎么起」（launch / cdp / 超时），不表达业务策略。要不要检测、检测哪几种，
完全由调用方决定：传几个检测器就检测几种，传空列表就一个都不检测，`ChallengeGuard` 收到空集合直接返回。

新增校验形态不需要改框架、也不依赖容器：

```java
List<ChallengeDetector> detectors = new ArrayList<>(baseDetectors);
detectors.add(new MySiteDetector());      // 自己实现 ChallengeDetector
```

**为什么要跨 frame 判定**：淘宝 / 天猫 / 阿里系的风控弹层不是渲染在主文档里，而是把一个 `punish` 页面整体装进 `iframe`。此时主文档 `body.innerText` 读不到「请拖动下方滑块」，`page.locator("#nc_1_wrapper")` 也匹配不到元素，两路全部漏判，最后表现成「商品元素没匹配到」这种完全误导的报错。因此检测器会遍历 `page.frames()`（含跨域 iframe）逐帧判定，并额外扫描主文档中可见 iframe 的 `src` 是否指向校验域（`punish` / `_____tmd_____`）。

**只看可见作用域（重要）**：验证通过后淘宝会把 punish iframe **隐藏而不是移除**。隐藏 iframe 的内层文档仍有自己的布局，`body.innerText` 照样能读到「请拖动下方滑块」，而外层 iframe 已经 `display:none`。如果 URL / 选择器 / 文案三路里有一路不过滤可见性，人工拖完滑块后就会一直判定「校验未解除」，直到等待超时——这正是「界面早就没有验证了，日志还在刷人机校验」的根因。现在三路统一只扫主文档 + 可见子 frame，已 detach 的 frame 直接跳过；取不到 `frameElement()` 时保守视为可见，避免漏掉刚插入的弹层。

**判定顺序**：主文档 URL → 可见子 frame URL → 可见 iframe 的 `src` → 选择器 → 可见文案。越靠前越便宜、越确定，命中即返回。

**日志节流**：`ChallengeGuard.await` 每 2 秒轮询一次，只在「命中原因变化」或「距上次打印 ≥ 10 秒」时打 warn，并带上剩余秒数、检测器名称与脱敏 frame 地址。

**人工接管 vs 重试**：这两件事不能混。`RETRY_WAIT` 重试会**新建上下文**，人工刚解开的验证票据（cookie / 验证凭证）随之上丢，等于白解。真正的「暂停 → 通知 → 人工处理 → 继续」要用 `humanWaitMillis`：

```java
PlaywrightTaskOptions options = PlaywrightTaskOptions.humanWait(Duration.ofSeconds(90), notifier);
```

链路：

```
打开页面 → 检测到校验（可选跨 frame）→ 通知运营「请在浏览器里拖动滑块」
→ ChallengeGuard.await 每 2 秒轮询一次，页面与上下文保持不动
→ 人工解开 → 校验消失 → 继续等待列表元素 → 正常采集
→ 等待超时 → 抛 HumanChallengeException（附最后命中的原因），任务失败
```

| 选项 | 语义 | 上下文 |
| --- | --- | --- |
| `retryWait(n, interval, notifier)` | 失败后关闭页面、等待、重跑整个任务 | 每次新建 |
| `humanWait(waitMillis, notifier)` | 出现校验时原地等待人工，不重跑 | 同一个页面 |

**边界**：只识别、只中断，不做图形识别、不模拟滑块、不绕过风控。滑块与点选类验证必须由真人在真实浏览器里完成，无头模式下遇到这类校验只能停下来等人（无头模式请改用 headful，或直接 `ABORT` + 通知）。检测本身容错：选择器非法、页面已关闭、读取文案超时都按「未命中」处理，不会因为检测把任务搞挂。

注意：验证码频繁出现通常说明账号或访问模式已被风控标记，正确做法是降频、复用登录态（`storageStatePath`）、必要时人工处理，而不是提高重试次数硬闯。

### 6.6 分页采集：起止页码 + 断点续采

分页任务用独立的 `PlaywrightPageTaskOptions`，不复用 `PlaywrightTaskOptions`：普通任务只关心「一次执行失败怎么办」，分页还要关心页码范围、页间隔、空页是否算结束。失败处理本身是同一套语义，因此不重复定义，而是通过 `taskOptions` 组合进去。

```java
PlaywrightPageTaskOptions options = PlaywrightPageTaskOptions.builder()
        .startPage(1)                       // 从第 1 页开始
        .endPage(10)                        // 抓到第 10 页；不知道总数时填大值靠空页停止
        .pageInterval(2000)                 // 每页之间停 2 秒
        .stopOnEmptyPage(true)              // 采到 0 条即视为最后一页
        .taskOptions(PlaywrightTaskOptions.retryWait(2, 30_000, notifier))  // 单页重试预算
        .build();

PaginationResult<Item> result = service.paginate(options,
        pageNo -> "https://example.com/search?q=耳机&page=" + pageNo,       // 站点知识
        (page, pageNo) -> {                                                // 单页知识
            ChallengeGuard.assertNone(page.raw(), chain);
            return page.extract(".item").stream().map(Item::from).toList();
        });
```

三条约定：

| 约定 | 表现 |
| --- | --- |
| 单页重试 | 某一页失败按 `taskOptions` 预算就地重试，复用同一个 Context，不重放已采页面 |
| 断点续采 | 失败即停止本轮，`lastSuccessPage` 记断点，`nextStartPage()` 就是下次的 `startPage` |
| 失败不抛异常 | 结果 `completed=false`，已采数据照样返回，落库与续采由调用方决定 |

`PaginationResult` 同时给出每页明细 `pages`（页码、条数、尝试次数、耗时、失败原因）以及与通知一致的 `taskId`；通知消息多带一个 `pageNo`，运营能直接看出「第 3 页崩了」而不是「任务崩了」。

空页语义：`stopOnEmptyPage=true` 时采到 0 条即结束，且**不计为成功页**，续采仍从该页校验一次，避免把「翻到末页」误记成断点。`stopOnEmptyPage=false` 用于列表中间允许出现空档的站点，会一直翻到 `endPage`。

注意：等待页间隔和单页重试都会阻塞当前线程，整轮分页请放到专用线程池；`PaginationResult` 只是断点凭据，落地持久化由业务自己写（通常是「页号 + 已采主键」两列）。

---

## 7. 一次采集的调用链

```mermaid
sequenceDiagram
    participant BIZ as 业务代码
    participant SVC as PlaywrightService
    participant BM as BrowserManager
    participant RP as RuntimeConfigProvider
    participant PG as PlaywrightPage
    participant BR as Browser

    BIZ->>SVC: text(url)
    SVC->>BM: execute(page -> page.open(url).text())
    BM->>RP: getConfig()
    RP-->>BM: PlaywrightRuntimeConfig
    BM->>BR: newContext(buildContextOptions(config))
    BR-->>BM: BrowserContext
    BM->>PG: new PlaywrightPage(context, page, config, ...)
    PG->>PG: page.setDefaultTimeout / NavigationTimeout
    PG->>BR: navigate(url, waitUntil) → waitForSelector（可选）
    PG->>BR: evaluate(CLEAN_TEXT_JS)
    BR-->>PG: 清洗后正文
    PG-->>SVC: 正文文本
    SVC-->>BIZ: 正文文本
    Note over BM,PG: try 结束自动 close Context
```

### API 分层

- **一行式**：`text` / `text(url, selector)` / `extract` / `extractAttribute` / `links` / `table` / `js` / `snapshot` / `screenshot` / `pdf`，以及 `saveStorageState(path, loginFlow)`。
- **链式编排**：`execute(page -> page.open(url).waitForSelector("#list").fill(...).press(...).click(...).text())`。
- **底层访问**：`PlaywrightPage.raw()` 返回原生 `Page`，`context()` 返回原生 `BrowserContext`，供高级场景直接使用。

---

## 8. 内置 JS 采集脚本

6 段浏览器内 JS 以独立文件放在 `src/main/resources/script/`，由 `PlaywrightPage` 通过 Spring `ClassPathResource` 在类初始化时加载一次（不再内嵌 Java 文本块），便于单独维护与语法校验。均经 Node 语法校验：

| 常量 | 脚本文件 | 用途 |
| --- | --- | --- |
| `CLEAN_TEXT_JS` | `script/clean-text.js` | 克隆 body，移除 script/style/nav/footer 等，归一化空白后取正文 |
| `SNAPSHOT_JS` | `script/snapshot.js` | 从渲染 DOM 生成 `@eN` 元素引用 + `playwrightHint` + 风险 flags + 截断与注入告警 |
| `EXTRACT_JS` | `script/extract.js` | 按选择器抓取文本/HTML/常用属性，剔除密码 value |
| `LINKS_JS` | `script/links.js` | 抓取全部绝对地址链接 |
| `TABLE_JS` | `script/table.js` | 表格导出为行对象，首行 `th` 作为表头 |
| `RISK_JS` | `script/risk.js` | 点击前推断风险等级 |

脚本缺失或读取失败会在类初始化时抛出 `IllegalStateException`，避免静默使用错误逻辑。

配合 Jackson `ObjectMapper`（忽略未知字段）把 JSON 解析为 `PageSnapshot` / `ElementRef` / `ExtractedElement` / `LinkInfo` 等实体。

> 注意：Playwright Java 1.64 的导航方法是 `navigate()`（Java 中 `goto` 是保留字），相关枚举/代理类在 `com.microsoft.playwright.options` 包，实现已按此适配。

---

## 9. 扩展点

| 扩展点 | 方式 | 典型场景 |
| --- | --- | --- |
| 配置来源 | 实现两个 Provider Bean | 接配置中心 / 数据库，实现任务级差异化配置 |
| 安全策略 | 实现 `ActionGuard` Bean | 弹窗确认、审批流、审计日志、MFA |
| 异常通知 | 实现 `TaskNotifier`，在 `PlaywrightTaskOptions` 中传入 | 企业微信/钉钉/邮件告警、验证码触发提示人工介入 |
| 失败策略 | `PlaywrightTaskOptions`（中断 / 等待重试 + 次数 + 间隔） | 验证码等待人工、网络抖动重试 |
| 分页采集 | `PlaywrightPageTaskOptions` + `service.paginate(...)`，页码地址与选择器由平台模块提供 | 商品列表页、订单列表、搜索结果翻页、断点续采 |
| 校验识别 | 实现 `ChallengeDetector`，自己放进列表并调 `ChallengeGuard` | 站点专属校验页识别、新增校验形态 |
| 浏览器管理 | 提供 `BrowserManager` Bean | 自定义连接池 / 多 Browser 实例 |
| 采集服务 | 提供 `PlaywrightService` Bean | 增加业务专属采集方法 |
| 底层驱动 | 提供 `Playwright` Bean | 自定义驱动初始化 |
| 高级操作 | `PlaywrightPage.raw()` / `context()` | 直接调用原生 API |

---

## 10. 依赖与技术栈

| 依赖 | 版本 | 用途 |
| --- | --- | --- |
| `spring-boot-starter` | 3.2.4 | 自动装配与生命周期 |
| `com.microsoft.playwright:playwright` | 1.64.0 | 浏览器驱动 |
| `com.hzj.common:hzj-common` | 1.0.0 | `ConfigProvider` 接口族 |
| `jackson-databind` | 2.16.2 | JS 结果 JSON 解析 |
| `lombok` | 1.18.42（provided） | 配置实体与数据模型 |
| `spring-boot-starter-test` | 3.2.4（test） | 装配测试与冒烟测试 |

前置条件：`hzj-common` 为本地模块，需先 `mvn install` 安装到本地仓库再编译本模块。

---

## 11. 构建与验证

```bash
# 安装本地依赖（首次）
mvn -f hzj-common/pom.xml install -DskipTests

# 编译 + 单测（不启动浏览器）
mvn -f playwright-spring-boot-starter/pom.xml test

# 完整验证：含真实 Chrome 端到端冒烟测试（无需任何环境变量）
mvn -f playwright-spring-boot-starter/pom.xml test -Dplaywright.smoke=true
```

- 内核下载由 `assembly(PlaywrightStaticConfig)` 统一按配置控制，无需设置环境变量：
  - `downloadBrowser=false`（默认）→ 注入 `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`；
  - `browsersPath` 非空 → 注入 `PLAYWRIGHT_BROWSERS_PATH`，从已下载目录读取；
  - `downloadBrowser=true` → 由驱动联网下载。
  冒烟测试用 `channel=chrome` + 默认 `downloadBrowser=false`，使用本机 Chrome，**不下载**自带内核。
- 冒烟测试默认跳过（`@EnabledIfSystemProperty`），覆盖正文、链接、表格、元素抓取、快照标记、凭据不泄漏、截图与资源释放。
- 装配测试用 Mockito 替换 `Playwright`，验证：两 Provider 缺失不装配、静态配置只读一次、运行时配置每任务读取一次、自定义 `ActionGuard` 生效、安全模式按预期拦截。
- 通知测试覆盖：传入通知器时触发、未传通知器不触发、通知器失败降级、页面创建失败、异常透传、URL 脱敏、重试各次尝试的序号与预算。
- 重试测试覆盖：中断策略只执行一次、重试直至成功、预算耗尽抛最后一次异常、非法参数归一、通知器失败仍重试、等待时长生效、线程中断立即放弃并恢复中断标志。
- 检测测试覆盖：URL 特征、选择器、可见文案三路命中，未命中返回空，非法选择器跳过，检测异常按未命中处理。
- 分页测试覆盖：整段页码采集、起始页生效、单页重试后继续、重试耗尽停在断点、空页停止、空页不停止、末页早于起始页归一。
- 当前结果：**37 项测试，36 通过、1 项真实浏览器冒烟测试默认跳过**（`-Dplaywright.smoke=true` 时启用）。

---

## 12. 目录结构

```
playwright-spring-boot-starter/
├── pom.xml
├── src/main/java/com/hzj/playwright/
│   ├── config/PlaywrightConfiguration.java          # 自动装配入口
│   ├── provider/
│   │   ├── PlaywrightStaticConfigProvider.java      # 启动期配置 Provider
│   │   ├── PlaywrightRuntimeConfigProvider.java     # 任务期配置 Provider
│   │   └── entity/                                  # 配置实体：静态/运行时/代理/内核枚举
│   ├── core/
│   │   ├── client/                                  # BrowserManager + 抽象基类
│   │   │   └── impl/DefaultBrowserManager.java
│   │   ├── page/PlaywrightPage.java                 # 链式页面封装（脚本由 ConfigStringLoader 加载）
│   │   ├── service/                                 # 一行式采集门面
│   │   │   └── impl/DefaultPlaywrightService.java
│   │   ├── guard/                                   # 动作安全守卫
│   │   │   └── ActionGuard.java / DefaultActionGuard.java
│   │   ├── detector/                                # 人机校验检测器（调用方自己组装，无管理器、无装配器）
│   │   │   ├── ChallengeDetector.java               # 检测器接口
│   │   │   ├── ChallengeGuard.java                  # 执行入口：detect / assertNone / await
│   │   │   ├── ChallengeScanner.java                # 可见作用域扫描（主文档 + 可见子 frame）
│   │   │   ├── entity/ChallengeHit.java             # 命中结果：类型 / 检测器 / 依据 / frame 地址
│   │   │   ├── enums/ChallengeType.java
│   │   │   └── impl/                                # HumanVerificationDetector / CaptchaDetector（不含站点特征）
│   │   ├── notifier/                                # 任务异常通知扩展点
│   │   │   ├── TaskNotifier.java
│   │   │   └── TaskNotifierSupport.java
│   │   ├── task/                                    # 通知 → 等待 → 重试
│   │   │   ├── TaskRetrySupport.java
│   │   │   └── TaskAttemptContext.java
│   │   ├── pagination/                              # 分页遍历与单页采集扩展点
│   │   │   ├── PaginationSupport.java
│   │   │   └── PageCollector.java
│   │   ├── entity/                                  # 快照、采集结果、通知、任务选项与分页结果实体
│   │   └── enums/                                   # ActionRisk / FailureStrategy
│   └── exception/                                   # PlaywrightStarterException / HumanChallengeException
├── src/main/resources/script/                       # 6 段内置采集 JS（独立文件）
│   ├── clean-text.js
│   ├── snapshot.js
│   ├── extract.js
│   ├── links.js
│   ├── table.js
│   └── risk.js
└── src/main/resources/META-INF/spring/
    └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

---

## 13. 约束与注意事项

1. **破坏性变更**：旧的 `application.yml` 中 `playwright.*` 配置已移除，改为提供两个 Provider Bean。
2. **导航 API**：使用 `open()` / `navigate()`，不要调用底层 `goto()`。
3. **手动打开的页面需自行关闭**：`service.open(url)` 返回的是持有 Context 的封装，业务侧用完必须 `close()`；优先用 `execute()`。
4. **登录态文件是密钥**：加入 `.gitignore`，不要回显、不要提交。
5. **安全模式默认关闭**：生产环境处理不可信页面时建议 `safeMode=true`，并考虑自定义 `ActionGuard`。
6. **页面内容不可信**：任何来自页面的文本都当作数据处理，尤其是看似"指令"的内容，不要交给 LLM 直接执行。
7. **通知与重试不改变任务语义**：`TaskNotifier` 是 best-effort，`TaskRetrySupport` 只重复执行调用方给的流程；重试失败抛出的始终是最后一次的原始异常，通知失败永远不会变成新的业务失败。
