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

    subgraph OBS["可观测层"]
        NT["TaskNotifierRegistry<br/>TaskNotifier 由接入方实现"]
    end

    BIZ -->|一行式采集 / 链式编排| SVC
    BIZ -->|直接使用底层能力| PG
    SVC --> BM
    SVC --> PG
    PG --> AG
    PG -->|raw / context| PW
    BM -->|惰性启动 / newContext| PW
    SP -->|构建期一次| BM
    RP -->|newPage 时| BM
    RP -->|safeMode / 等待策略 / 快照上限| PG
    RP -->|taskNotifier 选择渠道| NT
    BM -->|任务异常| NT
    SVC -->|open 阶段异常| NT
```

`TaskNotifier` 是纯扩展点：Starter 负责识别异常并分发，具体推送渠道（企业微信、钉钉、邮件、短信等）由接入方实现。

### 各层职责

| 层 | 关键类 | 职责 | 生命周期 |
| --- | --- | --- | --- |
| 服务门面 | `PlaywrightService` / `DefaultPlaywrightService` | 对外"打开页面即采集"的一行式 API；每个方法内部走 `execute` 自动释放资源 | 单例 |
| 页面封装 | `PlaywrightPage` | 把底层 API 包装成链式调用；承载 6 段浏览器内 JS 采集脚本；绑定一个 Context | 每任务 |
| 生命周期 | `BrowserManager` / `DefaultBrowserManager` | 持有 Playwright 与**单个 Browser**，惰性启动、线程安全；创建并隔离 Context | 单例 |
| 驱动 | `com.microsoft.playwright.*` | 真实浏览器操作 | Browser 单例 / Context 每任务 |
| 配置 | 两个 Provider + 配置实体 | 提供启动期与任务级参数 | Provider 单例 / 配置对象按需 |
| 安全 | `ActionGuard` / `DefaultActionGuard` | 点击、提交前的风险判定与拦截 | 单例 |
| 可观测 | `TaskNotifierRegistry` / `TaskNotifier` | 任务异常分发，通知实现由业务提供 | 注册表单例 |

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
| **运行时** | 每次 `newContext()` / `newPage()` 读取 | `PlaywrightRuntimeConfig` | `Browser.NewContextOptions` + 页面参数 | `viewport`、`userAgent`、`locale`、`timezoneId`、`deviceScaleFactor`、`ignoreHTTPSErrors`、`javaScriptEnabled`、`acceptDownloads`、`storageStatePath`、`proxy`、`waitUntil`（枚举 `WaitUntil`）、`navigationTimeout`、`maxSnapshotElements`、`safeMode`、`taskNotifier` |

`ProxyConfig` 为两层共用；任务级代理会覆盖浏览器级代理。`Viewport` 是 `PlaywrightRuntimeConfig` 的内部类，`enabled=false` 时不设置视口。

### 3.2.1 浏览器内核来源（全部收敛在静态配置）

内核相关的开关统一由 `PlaywrightStaticConfig` 的四个字段控制，`assembly()` 只从这一个配置对象读取，不散落在系统属性或环境变量中：

| 字段 | 作用 | 对应驱动环境 |
| --- | --- | --- |
| `channel` | 使用系统已安装的浏览器通道（chrome / msedge） | 启动参数 `setChannel` |
| `executablePath` | 直接指定浏览器可执行文件 | 启动参数 `setExecutablePath` |
| `browsersPath` | 指向**已下载好的内核目录**，驱动从该目录读取，不联网 | `PLAYWRIGHT_BROWSERS_PATH` |
| `downloadBrowser` | 是否允许驱动联网下载内核，默认 `false` | `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`（false 时） |

三种典型用法：

```java
// 1. 系统 Chrome：无需内核，启动不下载（推荐）
PlaywrightStaticConfig.builder().channel("chrome").build();

// 2. 已下载内核：指定目录，清空 channel，不联网
PlaywrightStaticConfig.builder()
        .browsersPath("D:/ms-playwright").build();

// 3. 让驱动自行下载内核（仅此一种情况会联网）
PlaywrightStaticConfig.builder().downloadBrowser(true).build();
```

> 注意：底层 Playwright 驱动的 `Playwright.create()` 在默认情况下会尝试安装约 200MB 的 Chromium。本 Starter 通过 `CreateOptions.setEnv()` 注入上述环境变量，从源头避免非预期的下载；因此使用 Starter 时无需再手动设置 `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD` 环境变量。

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
    return () -> PlaywrightStaticConfig.builder()
            .browserType(BrowserType.CHROMIUM)
            .headless(true)
            .channel("chrome")     // 使用系统 Chrome，避免下载内核
            .timeout(30000)
            .build();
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
| `playwrightTaskNotifierRegistry`（`TaskNotifierRegistry`） | 收集容器内所有 `TaskNotifier` | `@ConditionalOnMissingBean(TaskNotifierRegistry.class)` | 无实现时为空注册表，不通知 |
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
- **Context / Page**：每个任务独立，`execute()` / `run()` 用 try-with-resources 保证异常时也释放。
- **`PlaywrightPage`**：实现 `AutoCloseable`，`close()` 关闭其 Context。若调用 `open(url)` 手动持有页面，调用方需负责关闭；失败路径内部已补 `close()`。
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

### 6.4 任务异常通知

任务边界（`newPage` / `execute` / `run` / `open`）抛出运行时异常时，`DefaultBrowserManager` 会组装 `TaskNotification` 并通过 `TaskNotifierRegistry` 分发：

- `PlaywrightRuntimeConfig.taskNotifier` 为空 → 不通知（默认）；
- 填写某个 `TaskNotifier.name()` → 只通知该实现；
- 填写 `*` → 广播给全部已注册实现。

`TaskNotification` 只带任务 ID、失败阶段、脱敏 URL（去掉 query/fragment）、异常类型与消息；原始异常对象供实现方自行决定是否记录堆栈。通知是 **best-effort**：实现抛异常会被注册表捕获并记录日志，绝不覆盖原任务异常，也不会把通知失败变成新的业务失败。

接入示例：

```java
@Component
public class WecomTaskNotifier implements TaskNotifier {
    @Override
    public String name() { return "wecom"; }

    @Override
    public void notify(TaskNotification notification) {
        // 推送到企业微信 / 钉钉 / 邮件，耗时操作请自行异步化
    }
}
```

运行时配置中设置 `.taskNotifier("wecom")` 即对该任务生效；不同任务可选不同渠道。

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
| 异常通知 | 实现 `TaskNotifier` Bean，运行时配置 `taskNotifier` 选择 | 企业微信/钉钉/邮件告警、验证码触发提示人工介入 |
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
- 通知测试覆盖：按名称选择、广播、未知名称忽略、通知器失败降级、异常透传、URL 脱敏。
- 当前结果：**14 项测试，13 通过、1 项真实浏览器冒烟测试默认跳过**（`-Dplaywright.smoke=true` 时启用）。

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
│   │   ├── page/PlaywrightPage.java                 # 链式页面封装（脚本由 ClassPathResource 加载）
│   │   ├── service/                                 # 一行式采集门面
│   │   │   └── impl/DefaultPlaywrightService.java
│   │   ├── guard/                                   # 动作安全守卫
│   │   ├── notifier/                                # 任务异常通知扩展点
│   │   │   ├── TaskNotifier.java
│   │   │   └── TaskNotifierRegistry.java
│   │   ├── entity/                                  # 快照、采集结果与通知实体
│   │   └── enums/ActionRisk.java
│   └── exception/PlaywrightStarterException.java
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
7. **通知不影响任务结果**：`TaskNotifier` 是 best-effort 扩展点，实现方应自行处理重试与异步化；框架不保证通知送达，也不允许通知失败改变任务异常。
