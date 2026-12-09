# CDP 反向隧道：服务器接管客户机浏览器

Spring Boot 部署在服务器，但要操作**客户自己电脑上的浏览器**（客户已登录的淘宝账号、客户出口 IP）。
客户机没有公网 IP、不能开路由端口，因此用 frp 建一条**反向隧道**：客户机主动出站连服务器，
服务器在自己这边得到一个本地端口，Playwright 通过它 `connectOverCDP`。

## 拓扑

```
客户机 Chrome 127.0.0.1:9222
      │  本机回环，不对外
    frpc（客户机，主动出站）
      │  → 7000，token 鉴权
    frps（服务器）
      │  映射到 19200-19299 端口池
Spring Boot  connectOverCDP → http://127.0.0.1:19223
```

| 位置 | 组件 | 端口 | 谁访问 |
|---|---|---|---|
| 客户机 | Chrome 调试端口 | 9222 | 仅本机 frpc |
| 客户机 | frpc | 无入站 | 主动出站到服务器 7000 |
| 服务器 | frps 控制端口 | 7000 | 客户机 frpc |
| 服务器 | 隧道映射端口 | 19200-19299 | 仅 Spring Boot |

## 服务器侧

1. 下载 frp（v0.52.0+，`frp_*_linux_amd64.tar.gz`），解压到 `/opt/frp`。
2. 把 `frps.toml` 放进去，替换两处 `REPLACE_*`：
   - `auth.token` 换成长随机串（`openssl rand -hex 32`）
   - `webServer.password`
3. 防火墙：**只放行 7000**。19200-19299 不要对公网开放，应用与 frps 同机时天然只有回环可达。
4. 启动：

```ini
# /etc/systemd/system/frps.service
[Unit]
Description=frp server
After=network.target

[Service]
ExecStart=/opt/frp/frps -c /opt/frp/frps.toml
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
```

```bash
systemctl enable --now frps
```

## 客户机侧

只需要三个文件，放在同一个目录：

1. **`start-chrome.bat`** —— 一键用独立配置目录启动 Chrome，带
   `--remote-debugging-port=9222 --remote-allow-origins=*`。
2. **`frpc.exe`** 与 **`frpc.toml`**（由 `frpc.toml.example` 复制修改）。

客户操作就四步：

1. 双击 `start-chrome.bat`，在弹出的 Chrome 里登录淘宝；
2. 改 `frpc.toml` 三处：`serverAddr`、`auth.token`、`remotePort`（服务端分配的，不能重复）；
3. 双击 `frpc.exe -c frpc.toml`（或写成 Windows 服务，见下）；
4. 保持 Chrome 窗口不关。

做成开机自启（客户不用每次手动点）：

```cmd
sc create frpc binPath= "C:\cdp-tunnel\frpc.exe -c C:\cdp-tunnel\frpc.toml" start= auto
sc start frpc
```

## 验证

服务器上：

```bash
curl -s http://127.0.0.1:19223/json/version
```

应返回类似：

```json
{
  "Browser": "Chrome/131.0.0.0",
  "webSocketDebuggerUrl": "ws://127.0.0.1:19223/devtools/browser/xxxx"
}
```

`webSocketDebuggerUrl` 里的地址必须是**你请求时用的那个地址**。Chrome 用请求的 Host 头
拼这个 URL，所以 Playwright 拿到后仍然连隧道，链路才闭合。

## 应用配置

```yaml
playwright:
  launch-mode: CDP
```

端点不写进配置文件，由每次请求给出：

```bash
curl "http://10.0.0.5:8088/taobao/search?keyword=耳机&cdpEndpoint=http://127.0.0.1:19223"
```

`launch-mode` 是唯一模式开关：CDP 模式下不传 `cdpEndpoint` 会直接报错，LAUNCH 模式下传了也会被拒绝，不会出现「以为在接管、其实在本机自启」的情况。

### 客户填的地址决定成败

端点由客户提交，但**必须是服务端能访问的地址**，不是客户自己电脑上的地址：

| 客户提交 | 服务端实际连到 | 结果 |
|---|---|---|
| `http://127.0.0.1:9222` | 服务器自己的 9222 | 连接被拒；或更糟——静默接管服务器上另一个浏览器 |
| `http://192.168.1.10:9222` | 客户家里的内网地址，公网不可达 | 超时 |
| `http://<服务器IP>:19223` | 服务器上的 frps 端口 | 正确 |
| `http://127.0.0.1:19223` | 服务器上的 Forwarder | 正确（ngrok 方案） |

第一行是最容易踩的坑：客户在自己电脑上 `curl 127.0.0.1:9222` 一定是通的，
很自然就照抄填进去。**如果服务器上恰好也跑着浏览器任务，会静默连上那一个**，
采到完全无关的数据却不报任何错。

因此不建议把自由文本 URL 直接暴露给客户：客户端只提交**客户编号**，
服务端按上表映射到自己的隧道端口，编号查不到就拒绝。填错编号会立刻失败，
比填错 IP 静默连错浏览器安全得多。

**必须用 IP，不能用域名。** Chrome 111+ 的 `/json/*` 端点会校验 Host 头，只接受
IP 字面量或 `localhost`。实测（Chrome 158）：

```bash
$ curl -H "Host: cdp.example.com" http://127.0.0.1:9222/json/version
HTTP 500
Host header is specified and is not an IP address or localhost.

$ curl -H "Host: 10.1.2.3:19223" http://127.0.0.1:9222/json/version
"webSocketDebuggerUrl": "ws://10.1.2.3:19223/devtools/browser/83dd..."
```

第二条是关键：**ws 地址跟随请求的 Host 头**，所以走隧道时 Playwright 拿到的仍然是隧道地址，
不会指向客户机的 9222，链路自然闭合。这也是纯 TCP 隧道够用、不需要 HTTP 层改写 Host 的原因。

**这个结论成立有个前提：隧道必须落在服务器自己的一个本地端口上**（frps 就是干这个的，
它在服务器上开 `19223`，你天然用 `127.0.0.1:19223` 访问，Host 是 localhost）。
SaaS 类隧道（ngrok / cloudflared）只给你一个公网域名，服务器本地没有端口可连，
直接填域名就会撞上 Host 校验——见下文「用 ngrok 替代 frp」。

### 服务器与客户机真的分离时，能连上吗

能。用「0.0.0.0:19223 → 127.0.0.1:9222」加非回环 IP `192.168.1.57` 模拟
「服务器经自己的 frps 端口访问客户机」，即真实的跨机器路径：

```bash
$ curl http://192.168.1.57:19223/json/version
HTTP 200
"webSocketDebuggerUrl": "ws://192.168.1.57:19223/devtools/browser/83dd90ff-..."
```

`connectOverCDP` 在此端点上的完整会话也已跑通：连上 Chrome 158、新建标签页、
写入 DOM、读回标题、`evaluate("6*7")` 得 42，全程 16.7 秒（含 Playwright 驱动启动）。
非回环 IP 与回环没有行为差异，跨机器只多几跳网络延迟。

**但填的地址必须是「服务端视角可达」的那个**。这是最容易出错的地方，见下节。

frps 与 Spring Boot 不在同一台机器时，写 `http://10.0.0.5:19223` 这种内网 IP 即可。

## 用 ngrok 替代 frp

ngrok 免配置、客户机上装一个 exe 就能通，适合**临时联调、演示、单客户试跑**。
但它给的地址是域名，直接填给 `cdpEndpoint` 一定失败，必须先看下面这条。

### 为什么不能直接把 ngrok 地址填进去

`ngrok tcp 9222` 输出的是 `tcp://6.tcp.ap.ngrok.io:12345`。填这个域名进去，
Playwright 请求的 Host 就是域名，而 Chrome 只认 IP 字面量或 localhost。实测（Chrome 158）：

```bash
$ curl -H "Host: 6.tcp.ap.ngrok.io:12345" http://127.0.0.1:9222/json/version
HTTP 500  Host header is specified and is not an IP address or localhost.

$ curl -H "Host: 8.8.8.8:19223" http://127.0.0.1:9222/json/version
HTTP 200  "webSocketDebuggerUrl": "ws://8.8.8.8:19223/devtools/browser/83dd..."
```

带不带端口都一样拒（DNS rebinding 防护，Chrome 66 起的行为）。而 `--host-header`
只能改请求头、改不了响应体里的 ws 地址，改了 Host 反而让 ws 地址指向 `localhost:9222`
——服务器会去连自己的 9222，报错看起来像"隧道没通"。

所以**唯一正确做法：在服务器上加一层本地转发**，让 Host 变成 localhost。
拓扑和 frp 完全一样，只是把 frps 换成 ngrok 的公网入口：

```
客户机 Chrome 127.0.0.1:9222
      │
    ngrok agent（客户机，主动出站）
      │  → 6.tcp.ap.ngrok.io:12345（公网，随机端口）
      │
Forwarder （服务器，127.0.0.1:19223）
      │
Spring Boot  connectOverCDP → http://127.0.0.1:19223
```

### 客户机

```cmd
:: 只需做一次
ngrok config add-authtoken <你的 token>

:: 每次启动（Chrome 已经用 start-chrome.bat 起来之后）
ngrok tcp 9222
```

输出里 `Forwarding  tcp://6.tcp.ap.ngrok.io:12345 -> localhost:9222`，
把 `6.tcp.ap.ngrok.io` 和 `12345` 记下来，告诉服务器。

### 服务器

自带 `Forwarder.java`（单文件，JDK 11+ 直接跑，不用装 socat、不用编译）：

```bash
cd /opt/cdp-tunnel
java Forwarder.java 19223 6.tcp.ap.ngrok.io 12345
```

等价的一行 socat（Linux 有的话更省事，但不会重连）：

```bash
socat TCP-LISTEN:19223,bind=127.0.0.1,fork,reuseaddr TCP:6.tcp.ap.ngrok.io:12345
```

要长期跑就交给 systemd，客户机换端口时改参数重启：

```ini
[Unit]
Description=CDP tunnel forwarder
After=network.target

[Service]
WorkingDirectory=/opt/cdp-tunnel
ExecStart=/usr/bin/java Forwarder.java 19223 6.tcp.ap.ngrok.io 12345
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
```

### 应用侧

和 frp 一样，传本地转发端口，**不要传 ngrok 域名**：

```bash
curl "http://10.0.0.5:8088/taobao/search?keyword=耳机&cdpEndpoint=http://127.0.0.1:19223"
```

### 实测链路闭合

本地起了 `Forwarder.java 19223 -> 127.0.0.1:9222` 模拟 ngrok 段，验证结果：

```bash
$ curl http://127.0.0.1:19223/json/version
HTTP 200
"webSocketDebuggerUrl": "ws://127.0.0.1:19223/devtools/browser/83dd90ff-..."

$ curl -i -H "Connection: Upgrade" -H "Upgrade: websocket" ... http://127.0.0.1:19223/devtools/browser/83dd90ff-...
HTTP/1.1 101 WebSocket Protocol Handshake
```

ws 地址自动跟着 Host 变成转发端口，Playwright 拿到后又打回同一个转发器，
WebSocket 能正常升级——不需要任何 HTTP 层改写。

### ngrok 免费版的坑

| 限制 | 免费版 | 影响 |
|---|---|---|
| TCP 隧道 | 需信用卡验证才可用 | 没绑卡直接报错，不是配置问题 |
| TCP 地址 | **随机分配、每次重启都变** | 客户重启后服务器要改转发参数并重启；固定地址需 Hobbyist（$10/月，含 1 个） |
| 在线端点 | 3 个 | 最多 3 个客户同时在线，多客户要付费 |
| 流量 | 1 GB/月 | 抓商品图片走的是隧道，跑几十个详情页就见底 |
| TCP 连接数 | 5000 次/月、100 次/分钟 | 每条 `/json` 请求 + 每条 WebSocket 各算一次连接 |
| 代理区域 | 固定就近节点 | 跨境链路延迟高，`connectOverCDP` 本机 8.5 秒，跨公网更久 |

**结论**：ngrok 用来验证链路、给客户演示、单客户短期跑没问题；
长期多客户生产环境还是用 frp（端口稳定、无限流量、可控）。两者应用侧完全一致，
换隧道只改 `cdpEndpoint` 指向的转发端口，代码不用动。

## 多客户

每个客户一个 `remotePort`，维护一张表：

| 客户 | remotePort | 应用侧 endpoint |
|---|---|---|
| A 公司 | 19223 | `http://127.0.0.1:19223` |
| B 公司 | 19224 | `http://127.0.0.1:19224` |

端点已经是**任务级参数**：同一进程按 `cdpEndpoint` 分桶缓存连接，一个端点一条 `Browser`，
互不干扰；超过 30 分钟未使用的连接会被回收（只断 WebSocket，客户浏览器照常运行）。
所以接第二个客户不需要改代码，各自传自己的隧道地址即可。

仍需注意：

1. 同一客户机的 Chrome 并发能力有限，同一端点的任务要排队，不要并发打满；
2. 每个端点复用该客户机浏览器的现有上下文，A 客户的登录态不会串到 B 客户；
3. 端口表要维护住，`remotePort` 填错会连到别的客户机上。

## 常见故障

| 现象 | 原因 | 处理 |
|---|---|---|
| `Host header is specified and is not an IP address or localhost` | 用域名访问隧道端口 | 改成 IP 访问 |
| `ECONNREFUSED ... 127.0.0.1:9222` | 客户填了自己电脑的地址，服务端连的是自己 | 填隧道在**服务端那一侧**的地址 |
| `Rejected an incoming WebSocket connection from ...` | Chrome 没允许跨源 WS | 启动参数加 `--remote-allow-origins=*` |
| 9222 打不开，但 Chrome 明明起来了 | 客户日常 Chrome 已在运行，新进程复用了它 | 必须用独立 `--user-data-dir`，`start-chrome.bat` 已内置 |
| 隧道通了，`connectOverCDP` 超时 | `/json/version` 返回的 ws 地址指向 `localhost:9222`，Playwright 连到了服务器自己的 9222 | 检查是否经过了改写 Host 的反代；不要改 Host，直接用 IP |
| 客户重启后连不上 | frpc 没设开机自启 | 见上面的 `sc create`，或让客户手动启动 |

## 安全

拿到 9222 等于完全控制那个浏览器：能读全部 cookie、以客户账号发请求。因此：

- `auth.token` 必须强随机，且一客户一 token（frp 支持按用户下发，见 `auth.method = "oidc"` 或分实例部署）；
- 19200-19299 只允许应用服务器访问，不要开公网；
- 隧道是明文 TCP，跨公网建议套 TLS：frps 开 `transport.tls.force = true`；
- 客户机只给独立 profile，不要让客户在那个窗口里登录其它敏感系统。
