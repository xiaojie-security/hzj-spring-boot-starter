package com.hzj.test.controller;

import com.hzj.ecommerce.core.taobao.config.TaobaoSelectors;
import com.hzj.test.config.PlaywrightProviderConfig;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.guard.CaptchaDetector;
import com.hzj.playwright.core.guard.DefaultActionGuard;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.state.StorageStateConverter;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Cookie;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 登录态（cookie）导入与验证的演示接口。
 *
 * <p>用法分两步：</p>
 * <ol>
 *     <li>{@code /taobao/state/import}：把 Cookie-Editor / EditThisCookie / DevTools 导出的
 *         JSON 转成 Playwright 的 storageState，顺手校验格式；</li>
 *     <li>{@code /taobao/state/verify}：用转换后的文件单独开一个浏览器，报告
 *         「cookie 是否带上、页面是否还要求人机校验、能不能直接拿到商品」。</li>
 * </ol>
 *
 * <p>只有本地调试用，没有鉴权，不要把端口暴露到公网。</p>
 */
@RestController
@RequestMapping("/taobao/state")
@RequiredArgsConstructor
@Slf4j
public class StorageStateController {

    /**
     * 驱动实例用 ObjectProvider 延迟获取，避免为了一个调试接口在应用启动时就拉起 Playwright。
     */
    private final ObjectProvider<Playwright> playwrightProvider;

    private final PlaywrightStaticConfig staticConfig;

    /**
     * 运行时配置持有者：导入的登录态要真正生效，必须写回 Provider 的当前引用。
     */
    private final PlaywrightProviderConfig providerConfig;

    /**
     * 把浏览器扩展导出的 cookie JSON 转成 storageState 文件。
     *
     * @param src 导出的 JSON 路径
     * @param dst 输出路径
     * @return 转换统计
     */
    @GetMapping("/import")
    public Object importCookies(@RequestParam("src") String src,
                                @RequestParam("dst") String dst) {
        StorageStateConverter.Result result =
                StorageStateConverter.convert(Path.of(src), Path.of(dst));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("cookies", result.cookies().size());
        body.put("skipped", result.skipped());
        body.put("domains", result.domains());
        body.put("hasSessionCookie", result.hasSessionCookie());
        body.put("output", dst);
        body.put("hint", result.hasSessionCookie()
                ? "已包含登录/风控凭证，下一步用 /taobao/state/verify 验证是否真的能通过"
                : "没有发现 cookie2 / t / _tb_token_ 等关键 cookie，导出时可能只选了当前域，或本来就没登录");
        return body;
    }

    /**
     * 让后续采集任务使用已导入的 storageState。
     *
     * <p>只替换运行时配置里的文件路径，下一次 newPage 生效，不需要重启应用。
     * 传空路径表示停用登录态。</p>
     *
     * @param path storageState 文件路径，可为空
     * @return 当前生效的登录态路径
     */
    @GetMapping("/activate")
    public Object activate(@RequestParam(value = "path", required = false) String path) {
        String active = providerConfig.activateStorageState(path);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("active", active);
        body.put("message", active == null
                ? "已停用登录态，下一次任务起使用全新上下文"
                : "已启用登录态: " + active + "，下一次任务起生效");
        return body;
    }

    /**
     * 查看当前生效的登录态文件路径。
     */
    @GetMapping("/current")
    public Object current() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("active", providerConfig.activeStorageStatePath());
        return body;
    }

    /**
     * 用指定 storageState 打开页面，报告真实效果。
     *
     * @param path storageState 文件路径
     * @param url  要验证的地址，默认淘宝搜索页
     * @param ua   可选 User-Agent；不传则用浏览器真实 UA（更推荐）
     * @return 诊断结果
     */
    @GetMapping("/verify")
    public Object verify(@RequestParam("path") String path,
                         @RequestParam(value = "url",
                                 defaultValue = "https://s.taobao.com/search?q=%E6%89%8B%E6%9C%BA") String url,
                         @RequestParam(value = "ua", required = false) String ua) {
        TaobaoSelectors selectors = TaobaoSelectors.defaults();
        CaptchaDetector detector = CaptchaDetector.builder()
                .selectors(selectors.getCaptchaSelectors())
                .urlPatterns(selectors.getCaptchaUrlPatterns())
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("state", path);
        body.put("url", url);

        // 独立的管理器：运行时配置临时指向待验证的登录态文件，不影响全局 Provider
        PlaywrightRuntimeConfig runtime = PlaywrightRuntimeConfig.builder()
                .storageStatePath(path)
                .userAgent(ua)
                .build();
        DefaultBrowserManager manager = new DefaultBrowserManager(
                playwrightProvider.getObject(), staticConfig, () -> runtime, new DefaultActionGuard());
        try (PlaywrightPage page = manager.newPage()) {
            page.open(url);
            List<Cookie> cookies = page.context().cookies();
            String reason = page.detectCaptcha(detector);
            int items = page.extract(selectors.getItemSelector()).size();

            body.put("title", page.title());
            body.put("finalUrl", page.url());
            body.put("cookiesLoaded", cookies.size());
            body.put("captcha", reason);
            body.put("itemCount", items);
            body.put("ok", reason == null && items > 0);
            body.put("hint", hint(reason, items));
            return body;
        } catch (RuntimeException e) {
            log.warn("登录态验证失败: {}", e.toString());
            body.put("ok", false);
            body.put("error", e.getClass().getSimpleName());
            body.put("message", e.getMessage());
            body.put("hint", "打开页面就失败了：先确认路径正确、JSON 是转换后的 storageState 格式");
            return body;
        } finally {
            // 只关掉这个临时管理器自己启动的浏览器
            manager.close();
        }
    }

    private String hint(String captchaReason, int itemCount) {
        if (captchaReason != null) {
            return "cookie 已加载，但页面仍要求人机校验（" + captchaReason
                    + "）：要么 cookie 已过期/与当前 IP 不匹配，要么是浏览器指纹被判成自动化。"
                    + "后者换 cookie 也解决不了，得换真实浏览器配置或走官方接口。";
        }
        if (itemCount > 0) {
            return "通过：能直接拿到商品列表。把这份文件配到 PlaywrightRuntimeConfig.storageStatePath 即可复用。";
        }
        return "既没商品列表也没人机校验：页面结构变了或选择器需要重新校准，先看 title / finalUrl。";
    }
}
