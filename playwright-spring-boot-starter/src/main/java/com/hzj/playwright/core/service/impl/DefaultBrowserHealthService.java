package com.hzj.playwright.core.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.hzj.common.utils.JsonUtils;
import com.hzj.playwright.core.entity.BrowserHealthInfo;
import com.hzj.playwright.core.enums.HealthStatus;
import com.hzj.playwright.core.service.BrowserHealthService;
import com.hzj.playwright.provider.entity.CdpConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.hzj.playwright.utils.OkHttpClientUtils;
import okhttp3.Call;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * 默认浏览器健康探测实现。
 *
 * <p>用 CDP 标准端点 {@code GET /json/version} 做只读探测：端口通、协议返回合法版本信息，
 * 才算浏览器可用。整个探测用 {@link OkHttpClientUtils} 的单例客户端，单次调用按
 * {@link CdpConfig#getTimeout()} 覆盖超时；不会创建 Playwright 对象或 Browser 连接，
 * 因此探测本身的开销只有一次 HTTP 往返。</p>
 *
 * <p><b>失败态必须分类</b>：连接被拒绝、端口被别的 HTTP 服务占用、隧道要鉴权、读超时，
 * 对排障来说是完全不同的处置。这里把它们映射成 {@link HealthStatus}，调用方拿到状态
 * 即可给出针对性提示，不必再从异常堆栈里猜。</p>
 */
public class DefaultBrowserHealthService implements BrowserHealthService {

    private static final Logger log = LoggerFactory.getLogger(DefaultBrowserHealthService.class);

    /**
     * CDP 版本端点，固定路径，与浏览器类型无关。
     */
    private static final String VERSION_PATH = "/json/version";

    private final PlaywrightStaticConfig staticConfig;

    public DefaultBrowserHealthService(PlaywrightStaticConfig staticConfig) {
        this.staticConfig = Objects.requireNonNull(staticConfig, "PlaywrightStaticConfig 不能为空");
    }

    @Override
    public BrowserHealthInfo probe() {
        long start = System.nanoTime();
        String mode = staticConfig.getLaunchMode() == null
                ? "UNKNOWN" : staticConfig.getLaunchMode().name();

        if (!staticConfig.isCdpMode()) {
            log.info("probe 当前启动模式为 {}，无 CDP 端点可探测", mode);
            return BrowserHealthInfo.builder()
                    .healthy(false)
                    .status(HealthStatus.NOT_CDP_MODE)
                    .mode(mode)
                    .error("当前为 " + mode + " 模式，由本应用自行启动浏览器，没有 CDP 端点；如需探测请改用 CDP 模式")
                    .build();
        }

        CdpConfig cdp = staticConfig.resolveCdp();
        String endpoint = cdp.normalizedEndpoint();
        String url = endpoint + VERSION_PATH;

        if (endpoint.isEmpty()) {
            return failed(HealthStatus.ERROR, mode, "", elapsedMillis(start),
                    "CDP 模式但未配置端点（playwright.static.config.cdp.endpoint）");
        }

        Request.Builder requestBuilder = new Request.Builder().url(url).get();
        for (Map.Entry<String, String> header : cdp.getHeaders().entrySet()) {
            requestBuilder.addHeader(header.getKey(), header.getValue());
        }
        Request request = requestBuilder.build();

        try {
            Call call = OkHttpClientUtils.getInstance().newCall(request);
            call.timeout().deadline((long) cdp.getTimeout(), TimeUnit.MILLISECONDS);
            try (Response response = call.execute()) {
                long latency = elapsedMillis(start);
                int code = response.code();
                if (code == 401 || code == 403) {
                    return failed(HealthStatus.AUTH_FAILED, mode, endpoint, latency,
                            "CDP 端点返回 HTTP " + code + "，请检查 playwright.static.config.cdp.headers 鉴权配置");
                }
                ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) {
                    return failed(HealthStatus.NOT_CDP_SERVICE, mode, endpoint, latency,
                            "CDP 端点返回 HTTP " + code + "，不是有效的版本响应");
                }
                return parse(mode, endpoint, body.string(), latency);
            }
        } catch (SocketTimeoutException e) {
            return failed(HealthStatus.TIMEOUT, mode, endpoint, elapsedMillis(start),
                    "连接 CDP 端点超时（" + (long) cdp.getTimeout() + "ms），浏览器可能无响应");
        } catch (ConnectException e) {
            return failed(HealthStatus.CONNECTION_REFUSED, mode, endpoint, elapsedMillis(start),
                    "无法连接 " + endpoint + "：浏览器可能未启动，或调试端口/隧道地址不正确");
        } catch (IOException e) {
            // OkHttp 的连接失败常包成 IOException，用消息兜底识别（不同 JDK 文案略有差异）
            String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            HealthStatus status = message.contains("failed to connect") || message.contains("connection refused")
                    || message.contains("connect") ? HealthStatus.CONNECTION_REFUSED : HealthStatus.ERROR;
            String hint = status == HealthStatus.CONNECTION_REFUSED
                    ? "无法连接 " + endpoint + "：浏览器可能未启动"
                    : "探测 CDP 端点失败：" + e.getMessage();
            return failed(status, mode, endpoint, elapsedMillis(start), hint);
        } catch (RuntimeException e) {
            return failed(HealthStatus.ERROR, mode, endpoint, elapsedMillis(start),
                    "探测 CDP 端点时发生异常：" + e.getMessage());
        }
    }

    /**
     * 解析 {@code /json/version} 的 JSON 响应。
     *
     * <p>只有拿到非空的 {@code Browser} 字段才算成功——端口通但返回别的 JSON，
     * 不能误判成浏览器可用。</p>
     */
    private BrowserHealthInfo parse(String mode, String endpoint, String body, long latency) {
        JsonNode root;
        try {
            root = JsonUtils.getObjectMapper().readTree(body);
        } catch (IOException | RuntimeException e) {
            log.warn("probe 端点返回的不是合法 JSON, endpoint={}, body={}", endpoint, abbreviate(body));
            return failed(HealthStatus.NOT_CDP_SERVICE, mode, endpoint, latency,
                    "CDP 端点返回的不是合法 JSON，该端口可能不是浏览器调试端口");
        }
        if (root == null || !root.isObject() || !hasText(root, "Browser")) {
            return failed(HealthStatus.NOT_CDP_SERVICE, mode, endpoint, latency,
                    "CDP 端点未返回 Browser 字段，该端口可能不是浏览器调试端口");
        }
        return BrowserHealthInfo.builder()
                .healthy(true)
                .status(HealthStatus.HEALTHY)
                .mode(mode)
                .endpoint(endpoint)
                .browser(text(root, "Browser"))
                .protocolVersion(text(root, "Protocol-Version"))
                .userAgent(text(root, "User-Agent"))
                .webSocketDebuggerUrl(text(root, "webSocketDebuggerUrl"))
                .latencyMs(latency)
                .build();
    }

    private BrowserHealthInfo failed(HealthStatus status, String mode, String endpoint,
                                     long latency, String error) {
        log.warn("probe 探测失败, status={}, endpoint={}, reason={}", status, endpoint, error);
        return BrowserHealthInfo.builder()
                .healthy(false)
                .status(status)
                .mode(mode)
                .endpoint(endpoint)
                .latencyMs(latency)
                .error(error)
                .build();
    }

    private static long elapsedMillis(long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }

    private static boolean hasText(JsonNode root, String field) {
        String value = text(root, field);
        return value != null && !value.isEmpty();
    }

    private static String text(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }

    private static String abbreviate(String value) {
        return value == null || value.length() <= 256 ? value : value.substring(0, 256);
    }
}
