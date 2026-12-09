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
  cdp-endpoint: "http://127.0.0.1:19223"
```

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

frps 与 Spring Boot 不在同一台机器时，写 `http://10.0.0.5:19223` 这种内网 IP 即可。

## 多客户

每个客户一个 `remotePort`，维护一张表：

| 客户 | remotePort | 应用侧 endpoint |
|---|---|---|
| A 公司 | 19223 | `http://127.0.0.1:19223` |
| B 公司 | 19224 | `http://127.0.0.1:19224` |

当前 Starter 的 `cdp.endpoint` 是**启动期静态配置、一个进程一个 Browser**，单客户够用。
接第二个客户前需要改造：

1. `CdpEndpointProvider` 按租户/会话返回 endpoint；
2. 每个租户独立 `BrowserContext`，不能共用；
3. 同一客户机的 Chrome 并发有限，任务要排队。

## 常见故障

| 现象 | 原因 | 处理 |
|---|---|---|
| `Host header is specified and is not an IP address or localhost` | 用域名访问隧道端口 | 改成 IP 访问 |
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
