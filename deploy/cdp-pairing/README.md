# CDP 配对接入：让客户自己把浏览器交给你

`deploy/cdp-tunnel` 解决的是**链路怎么通**（frp / ngrok / Forwarder，以及 Host 头反射）。
本文解决的是**通之前的那一步**：服务在公网、客户在自己电脑上，怎么让这条链路自动建立起来，
并且**不让客户填 IP、不让前端传 endpoint**。

状态：**方案与接口契约**，尚未实现。客户端形态待定（见「选型」一节）。

---

## 1. 结论先行

1. **前端 JS 无法校验客户机的 CDP 地址**，这不是配置问题，是浏览器安全模型的硬边界（见第 2 节）。
   所以「前端校验 → 提交 endpoint」这条路走不通，必须换。
2. 前端应该承担的只有三件事：**申请配对码、轮询上线状态、提交带 `sessionId` 的任务**。
   地址永远不出现在前端，也不出现在客户手里。
3. 真正的通道必须由客户机上的一个进程**主动出站**建立。服务器侧因此得到一个**仅回环的本地端口**，
   形如 `http://127.0.0.1:19223` —— `deploy/cdp-tunnel` 里关于 Host 头反射的全部结论继续成立。
4. 因此对 `playwright-spring-boot-starter` 几乎零改动：`CdpConfig.endpoint` 仍是唯一入口，
   `DefaultBrowserManager` 按端点的连接缓存与空闲回收照旧。**只多一个「sessionId → endpoint」的解析层。**

```
┌────────────── 客户机 ──────────────┐        ┌──────────── 服务器 ────────────┐
│  Chrome(127.0.0.1:9222)            │        │                               │
│        ▲                           │        │  /cdp/agent  (WSS 接入)        │
│        │ 本机回环                   │        │        │                      │
│  CdpAgent ───── 主动出站 WSS ──────┼───────►│        ▼                      │
│  （无入站端口）                     │        │  会话注册表 + 端口池            │
│                                    │        │        │                      │
│  前端页面 ──── HTTPS 配对/任务 ─────┼───────►│        ▼                      │
│                                    │        │  127.0.0.1:19223 (仅回环)      │
└────────────────────────────────────┘        │        ▲                      │
                                              │  connectOverCDP               │
                                              └───────────────────────────────┘
```

---

## 2. 为什么前端 JS 不能校验 CDP

这一节是立论基础，先钉死，免得后面反复讨论。

**做法 A：`fetch('http://127.0.0.1:9222/json/version')`** —— 必被 CORS 拦。
Chrome 的 DevTools HTTP 端点不返回 `Access-Control-Allow-Origin`，它压根不是给网页用的接口。
常见误解是「加了 `--remote-allow-origins=*` 就好了」：**那个开关只管 WebSocket 握手的 `Origin` 校验，
完全不影响 HTTP 响应头**。所以加了也照样被拦。

**做法 B：`mode:'no-cors'` 拿 opaque 响应** —— 请求能发出去，但读不到 body，
拿不到 `webSocketDebuggerUrl`，等于什么都没获得。

**做法 C：直接连 `ws://127.0.0.1:9222/devtools/browser/<uuid>`** —— 需要先知道 `uuid`，
而 `uuid` 只能从被 CORS 拦掉的 `/json/version` 里读。死循环。

**做法 D：`--disable-web-security`** —— 等于让客户关掉浏览器安全策略，不可接受。

**更根本的问题**：就算前端奇迹般读到了 `ws://127.0.0.1:9222/devtools/browser/xxx`，
这个地址是**客户机的回环地址**，服务器连不上。客户机在 NAT 后、没有公网 IP。
前端读得再准，也只是把「一个服务器访问不到的地址」原样转交上去 —— 这正是
`deploy/cdp-tunnel/README.md` 里那张「客户提交 → 服务端实际连到」表格所描述的全部坑。

> 结论：前端能做的只有「配对」和「状态」，通道必须另想办法。

---

## 3. 角色与职责边界

| 角色 | 在哪运行 | 职责 | 不做什么 |
|---|---|---|---|
| 前端页面 | 客户机浏览器（或任意后台页） | 申请配对码、展示命令、轮询状态、提交 `sessionId` 任务 | 不读 CDP、不验地址、不传 endpoint |
| 服务端 API | 公网服务器 | 发码、鉴权、会话注册、`sessionId → endpoint` 解析 | 不信任前端传来的地址 |
| 隧道接入 | 公网服务器 | 收 agent 的 WSS，开仅回环端口，字节双向搬运 | 不解析 CDP 内容 |
| CdpAgent | 客户机 | 用独立 profile 起 Chrome、主动出站、断线重连 | 不决定连哪个会话（由配对码决定） |

**唯一可以被「伪造」的东西是配对码，所以配对码必须一次性、短时效、限错次数。**
拿不到码就连不上，拿到了也只能顶替自己那一台；危害上限是「客户的数据被发到攻击者机器」，
不会是「攻击者控制客户浏览器」—— 这个方向很重要，它决定了风险等级可以接受。

---

## 4. 客户端形态选型

三种可行形态，都必须解决「主动出站 + 拿到本机 CDP」。差别在安装成本与能力上限。

| 维度 | 单文件 Java 助手 | Chrome 扩展（MV3） | 沿用 frp |
|---|---|---|---|
| 客户要做什么 | 双击 1 个文件，输入 6 位码 | 装 1 个扩展，点「连接」 | 改 3 行 toml + 手工分配端口 |
| 能否自动起 Chrome | **能**（独立 profile + 9222） | 不能（只能连已开着的 9222） | 不能（要另配 `start-chrome.bat`） |
| 能否读 `/json/version` | **能**（本机进程，无 CORS） | 能（`host_permissions` 绕过 CORS） | 不涉及 |
| 断线重连 | 自己写，指数退避 | service worker 会休眠，需 keepalive 技巧 | frpc 内置，成熟 |
| 大帧性能 | 二进制透传，只有网络 RTT | 有 JS 层拷贝，截图类大帧明显更慢 | 内核转发，最好 |
| 需不需要给客户开端口 | 不要 | 不要 | 不要 |
| 多客户 | 一码一会话，天然隔离 | 同左 | 需人工维护端口表 |
| 运维复杂度 | 低（单文件，`java X.java` 直接跑） | 中（要打包、分发、版本管理） | 低（但需人工介入） |
| 失败可诊断性 | 高（有终端日志） | 低（要客户开扩展调试面板） | 中 |

### 推荐

**主推「单文件 Java 助手」**，理由按权重排：

1. **能自动起 Chrome**。这是最大价值：客户不用记命令、不用管 `--user-data-dir`
   （日常 Chrome 已运行时，新进程会复用旧实例、调试端口根本不生效，这是最高频的踩坑点）。
2. 本机进程读 `/json/version` 没有 CORS 概念，不需要任何 hack。
3. 和你已有的 `deploy/cdp-tunnel/Forwarder.java` 同一套风格：单文件、`java CdpAgent.java` 直接跑、
   不用 maven、不用装 JDK 以外的东西，企业内网也好落地。
4. 有终端，出问题客户能截图给你，比扩展好排查一个数量级。

**frp 保留为应急通道**：客户机是 Linux 服务器、或不允许跑未知 Java 程序时用。
两者的服务端契约**完全一致**（都是「上线 → 注册 sessionId → 占一个回环端口」），
所以可以先上 frp 跑通业务，agent 就绪后切过来，接口不用改。

**Chrome 扩展不推荐做主方案**：MV3 的 service worker 会被回收，长连接要额外喂 keepalive；
且它拿不到「自动起 Chrome」这个最省客户操作的能力。可以作为「客户不愿意装 exe」时的备选。

---

## 5. 配对模型

### 模型 A：网页发码（推荐，无设备注册表）

```
前端 POST /cdp/pairing  ──►  服务端生成 code=482913（5 分钟、一次性）
                              返回「复制这行命令」：
                              java CdpAgent.java --code 482913 --server wss://api.example.com/cdp/agent
客户粘贴执行  ──────────────►  agent 校验本机 CDP → 打开 WSS → 带上 code
服务端校验 code ────────────►  绑定 sessionId ↔ 连接，分配 127.0.0.1:19223
前端轮询到 ONLINE  ─────────►  允许提交任务
```

优点：agent 完全无状态，每次现开现用，不需要设备注册表、不需要本地存密钥。
缺点：客户每次都要粘贴一次命令。

### 模型 B：agent 常驻 + 6 位码（类似投屏）

agent 开机自启后台常驻，托盘显示 6 位码；客户在网页里输码，服务端把绑定请求转给对应 agent。
优点：客户零命令行操作。缺点：需要设备注册表、agent 要常驻、多一层「码 ↔ 设备」映射。

**建议**：先做 A（`--code` 参数就能跑，一天能通），把 `--device-id` 留作后续扩展。
两者对服务端契约一致，只是「code 由谁生成」不同。

---

## 6. 接口契约

### 6.1 申请配对码

```http
POST /cdp/pairing
Authorization: Bearer <后台登录态>
Content-Type: application/json

{ "label": "张三的笔记本" }        // 可选，仅用于后台展示
```

```json
200 OK
{
  "sessionId": "cs_7f3a9c21",
  "code": "482913",
  "expiresAt": "2026-12-10T10:02:09+08:00",
  "expiresIn": 300,
  "agentCommand": "java CdpAgent.java --code 482913 --server wss://api.example.com/cdp/agent",
  "state": "WAITING"
}
```

要点：

- `sessionId` 给前端持有，**不含任何地址信息**，不可猜测（22 位随机）。
- `code` 只返回这一次，服务端不落明文日志。6 位数字是为了让客户能口头/手抄。
- `agentCommand` 由服务端拼，前端直接展示成「复制」按钮 —— 客户少一步出错机会。
- 同一后台账号允许同时存在多个 session（多台机器）。

### 6.2 轮询状态

```http
GET /cdp/pairing/{sessionId}
```

```json
200 OK
{
  "sessionId": "cs_7f3a9c21",
  "state": "ONLINE",
  "browser": "Chrome/158.0.0.0",
  "agentVersion": "1.0.0",
  "port": 19223,
  "lastSeenAt": "2026-12-10T09:58:41+08:00",
  "expiresAt": "2026-12-10T10:02:09+08:00"
}
```

前端建议 1s 轮询，最多到 `expiresAt`。`port` 只用于排障展示，前端**不要**拿它拼 endpoint。

### 6.3 关闭会话

```http
DELETE /cdp/pairing/{sessionId}      → 204 No Content
```

断开 agent、释放端口、清掉该端点的 `Browser` 缓存。

### 6.4 agent 接入（WebSocket）

```http
GET wss://api.example.com/cdp/agent
Authorization: Bearer <code>
X-Agent-Version: 1.0.0
Upgrade: websocket
```

用 `Authorization` 而不是 `?code=`：query 会进 nginx access log 和终端历史，
一次性凭据泄露后虽然马上失效，但没必要的暴露面就别留。

握手成功后服务端依次做四件事，任一失败就发一帧 `error` 再关闭：

1. 校验 code（存在 / 未过期 / 未使用 / 错误次数 < 5）；
2. **原子**标记 code 已用，绑定 `sessionId ↔ 连接`（防两个 agent 抢同一个码）；
3. 从端口池分配一个空闲端口，`bind 127.0.0.1`；
4. **反向探测**：通过隧道发 `GET /json/version`，拿到 200 且响应体含
   `webSocketDebuggerUrl` 才置 `ONLINE`。

第 4 步不能省。agent 连上了不等于 Chrome 可用（客户可能还没起 Chrome、
或者 9222 被别的程序占了）。探测通过才算真的可接管，否则前端会看到一个「假的 ONLINE」，
任务提交上去才 ECONNREFUSED，体验更差。

### 6.5 业务任务

```http
POST /taobao/search
Authorization: Bearer <后台登录态>

{ "keyword": "耳机", "sessionId": "cs_7f3a9c21" }
```

服务端解析：`sessionId` → 状态是否 `ONLINE` → `CdpConfig.of("http://127.0.0.1:19223")`
→ `PlaywrightTaskOptions.cdp(cdp)` → 现有 `PlaywrightService`，无改动。

错误码（统一 `application/problem+json`）：

| 状态 | code | 含义 | 前端动作 |
|---|---|---|---|
| 404 | `SESSION_NOT_FOUND` | 没有这个会话 | 重新配对 |
| 409 | `SESSION_NOT_ONLINE` | 还没上线 / 已离线 | 提示重开 agent，重新轮询 |
| 410 | `SESSION_EXPIRED` | 超过 5 分钟没上线 | 重新配对 |
| 423 | `CODE_LOCKED` | 配对码错误次数超限 | 重新配对 |
| 429 | `SESSION_BUSY` | 同一会话并发超限 | 排队重试 |
| 503 | `PORT_POOL_EXHAUSTED` | 端口池用完 | 清理空闲会话 |

---

## 7. 会话状态机

```
                 POST /cdp/pairing
                        │
                        ▼
                   ┌─────────┐   agent 连上 + 探测通过   ┌────────┐
                   │ WAITING │ ───────────────────────► │ ONLINE │
                   └────┬────┘                          └───┬────┘
             5 分钟超时 │                             断线  │  ▲ 重连
                        ▼                                    ▼  │
                   ┌─────────┐                          ┌─────────┐
                   │ EXPIRED │                          │ OFFLINE │
                   └─────────┘                          └────┬────┘
                                                             │ DELETE / 空闲回收
                                                             ▼
                                                        ┌─────────┐
                                                        │ CLOSED  │
                                                        └─────────┘
```

- `OFFLINE` 是**可恢复**态：网络抖动、客户换 WiFi 都会到这里，agent 自动重连后回 `ONLINE`，
  **端口保持不变**（见 8.1），所以已缓存的 `Browser` 会自然复活。
- `EXPIRED` / `CLOSED` 不进 `ONLINE`，端口立即回收。

---

## 8. 端口分配与回收

### 8.1 端口按 sessionId 稳定复用

池子 `19200-19299`，与 `frps.toml` 的 `allowPorts` 对齐，两套隧道可以共用同一段。

关键规则：**同一 sessionId 在生命周期内端口不变**，断线重连也复用原端口。
原因在 `DefaultBrowserManager` 的连接缓存键就是 `endpoint`（归一化后的字符串）：
端口一变就等于换了端点，旧的 `Browser` 会滞留到 30 分钟空闲回收，期间白占一条 CDP 连接。
端口稳定 → agent 重连后 `getBrowser()` 发现 `isConnected()==false` → 淘汰重建 → 复活。

### 8.2 释放顺序（容易写错）

关闭会话时必须按这个顺序：

```
1. 置状态 CLOSED，让所有新任务在解析层就 409 掉（不要让它走到建连）
2. DefaultBrowserManager.evict(endpoint)   ← 先失效 Browser 缓存
3. 关 listener 与已建 socket               ← 再关端口
4. 端口归还池子
```

顺序反了会出问题：先关端口，`Browser` 的 WebSocket 会半死（`isConnected()` 可能仍为 true），
下一次任务拿到的是一条假活的连接，报错位置离根因很远。第 2 步需要一个
`DefaultBrowserManager.evict(String endpoint)` —— 这是现有代码**唯一需要新增的公开方法**。

### 8.3 端口可用性检测

只靠「不在占用表里」不够：`TIME_WAIT` 状态、别的进程偶然占用都会让 `bind` 失败。
分配时同时做两件事：

1. 查占用表（快）；
2. 实际 `new ServerSocket()` + `setReuseAddress(true)` 试绑，失败就跳过下一个。

---

## 9. 隧道帧协议

WS 上跑两种帧，不引入额外封装层：

| 帧 | 内容 | 用途 |
|---|---|---|
| Binary | 原始 TCP 字节，≤16KB 一片 | CDP 的 HTTP / WebSocket 数据 |
| Text | `{"type":"..."}` | 控制：`ready` / `error` / `eof` / `ping` / `pong` |

- **二进制透传而不是 base64**：CDP 截图能到几 MB，base64 白涨 33%。
- **半关闭要自己补**：`Forwarder.java` 用 `shutdownOutput()` 传 FIN，WebSocket 没有半关闭语义，
  所以用 `{"type":"eof","dir":"up"}` 控制帧代替。少这一条，`/json/version` 这类
  「请求完就半关」的短连接会在某些实现下卡住等响应。
- **心跳**：agent 每 20s 发 `ping`；服务端 45s 无任何帧判掉线。
  nginx 默认 `proxy_read_timeout 60s` 会掐断空闲长连接，必须调大，否则客户挂机一会儿就掉。

### 为什么服务端要开真 TCP 端口，而不是把 `ws://` 直接给药 Playwright

`connectOverCDP` 确实同时接受 `http://` 和 `ws://`，所以理论上可以只做 WS 中继。
但真 TCP 端口更划算：

1. Playwright 用 `http://` 端点时会自己做 `/json/version` 发现，**天然复用**已经验证过的链路；
2. 走 WS 中继就得自己实现 `/json/version`、`/json/list` 的 HTTP 响应，还要处理 Chrome 的 Host 校验，
   代码更多、兼容性更差；
3. 真端口可以直接 `curl` 排障，客户报障时一条命令就能定位是哪一段断了。

---

## 10. 安全清单

- [x] 配对码 6 位、一次性、5 分钟、错误 5 次锁定；不落明文日志
- [x] 回环端口只 `bind 127.0.0.1`（照抄 `Forwarder.java` 的写法），19200-19299 不对公网开放
- [x] agent → 服务端必须 `wss://`，凭据走 `Authorization`，不进 query
- [x] `sessionId` 归属校验：A 账号不能拿 B 的 sessionId 操作 B 的浏览器
- [x] 一个 agent 只能绑一个 session，一个 session 只接一个 agent
- [x] 不回显 endpoint 给前端（前端拿到了也没用，但少一个误导来源）
- [x] 客户机 Chrome 用独立 `--user-data-dir`（`start-chrome.bat` 已有），不碰客户日常 profile
- [ ] 待定：单账号同时在线会话上限（建议 3），防端口池被一个人占满
- [ ] 待定：审计日志（谁在什么时间接管了哪个 session，保留 30 天）

> 拿到 9222 等于完全控制那个浏览器：能读全部 cookie、以客户账号发请求。
> 所以端口绝不出回环、agent 绝不监听入站，这两条是底线。

---

## 11. 失败与降级矩阵

| 现象 | 定位 | 处理 |
|---|---|---|
| 前端一直 `WAITING` 到超时 | agent 没启动 / 码输错 | 提示重新复制命令；码错 5 次转 `CODE_LOCKED` |
| agent 连上但探测失败 | Chrome 没起 / 9222 被占 | agent 侧报「请先点 start-chrome.bat」；服务端置 `OFFLINE` 不发 ONLINE |
| `ONLINE` 后任务 502 | 客户中途关了 Chrome | Playwright 抛 `BrowserClosed` → 映射 `SESSION_NOT_ONLINE` |
| 客户重启电脑 | agent 未设自启 | 前端轮询到 `OFFLINE` 提示重开；建议 agent 装成开机自启 |
| 网络抖动掉线 | WS 断 | agent 指数退避重连（1s→2s→4s→…→30s 封顶），端口复用，状态回 `ONLINE` |
| 挂机几分钟就断 | nginx `proxy_read_timeout` 掐断 | 调大到 3600s + 20s 心跳 |
| `PORT_POOL_EXHAUSTED` | 100 个会话都占着 | 回收 `OFFLINE` 超过 10 分钟的会话；长期方案是扩大池子或按租户隔离 |
| 任务连到了别的客户机 | 老方案里客户填错 IP | **本方案结构性消除**：地址由服务端分配，客户无从填起 |

---

## 12. 对现有代码的改动

| 文件 | 改动 | 规模 |
|---|---|---|
| `provider/entity/CdpConfig.java` | 不动 | 0 |
| `core/client/AbstractBrowserManager.connect()` | 不动 | 0 |
| `core/client/impl/DefaultBrowserManager.java` | 新增 `evict(String endpoint)`，供会话关闭/回收使用 | ~15 行 |
| 新增 `core/session/CdpSessionRegistry` | sessionId → {state, endpoint, port, agentConn}，端口池 | 新类 |
| 新增 `core/session/CdpEndpointResolver` | `sessionId → CdpConfig`，不可用即抛 409 | 新类 |
| 新增 `autoconfigure` + `controller` | 4 个 HTTP 接口 + 1 个 WS 端点 | 新类 |
| `ecommerce` / `test-starter` 入口 | `cdpEndpoint` 参数换成 `sessionId`（保留直传用于联调） | 小 |

`DefaultBrowserManager` 的 `evict` 建议签名：

```java
/**
 * 淘汰某个端点的连接缓存，但不关端口。
 *
 * <p>会话关闭时先调它再关端口：顺序反了会留下一条「假活」的 Browser，
 * 下一次任务拿到它才报错，错误位置离根因很远。</p>
 *
 * @param endpoint CDP 端点，内部按 {@link CdpConfig#normalizedEndpoint()} 归一
 */
public void evict(String endpoint)
```

---

## 13. 前端调用示例

```js
async function connectBrowser() {
  const { sessionId, agentCommand, expiresAt } =
      await api.post('/cdp/pairing', { label: '我的电脑' });

  showCommand(agentCommand);            // 展示成「复制」按钮

  const timer = setInterval(async () => {
    const s = await api.get(`/cdp/pairing/${sessionId}`);
    if (s.state === 'ONLINE') {
      clearInterval(timer);
      enableCollect(sessionId);         // 拿到 sessionId 就够了，不需要地址
    } else if (s.state === 'OFFLINE') {
      showTip('浏览器已断开，请重新打开 Chrome');
    } else if (Date.now() > new Date(expiresAt)) {
      clearInterval(timer);
      showTip('配对码已过期，请重新生成');
    }
  }, 1000);
}

async function collect(sessionId, keyword) {
  // 注意：body 里没有 endpoint，也没有 port
  return api.post('/taobao/search', { sessionId, keyword });
}
```

---

## 14. 待决策

1. **客户端形态**：单文件 Java 助手（推荐）/ Chrome 扩展 / 沿用 frp。定了我再动手。
2. **配对模型**：A「网页发码」一步到位，还是直接上 B「agent 常驻 + 托盘码」？
3. **会话是否持久化**：建议**不持久化**，重启全清、前端重新配对。理由是一条内存里的会话表
   比一张要维护过期与一致性的表安全得多，重启丢失的代价只是客户重开一次 agent。
4. **单账号会话上限**：先定 3？这决定端口池要多大（100 个端口 ≈ 33 个账号同时在采集）。
