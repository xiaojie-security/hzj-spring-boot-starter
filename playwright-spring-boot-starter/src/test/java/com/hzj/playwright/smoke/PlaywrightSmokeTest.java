package com.hzj.playwright.smoke;

import com.hzj.playwright.core.client.AbstractBrowserManager;
import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.client.impl.DefaultBrowserManager;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.LinkInfo;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.core.service.impl.DefaultPlaywrightService;
import com.hzj.playwright.provider.PlaywrightRuntimeConfigProvider;
import com.hzj.playwright.provider.entity.LaunchConfig;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.hzj.playwright.provider.entity.PlaywrightStaticConfig;
import com.hzj.playwright.provider.entity.WaitUntil;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实浏览器端到端冒烟测试。
 *
 * <p>默认跳过（需要本机已安装 Chrome）。启用方式：</p>
 * <pre>{@code mvn test -Dplaywright.smoke=true}</pre>
 * <p>测试通过静态配置 channel=chrome + downloadBrowser=false 使用系统 Chrome，
 * 内核下载由 assembly() 统一按配置跳过，无需额外设置环境变量。</p>
 */
@EnabledIfSystemProperty(named = "playwright.smoke", matches = "true")
class PlaywrightSmokeTest {

    @Test
    void shouldCollectDataFromRealBrowser() throws Exception {
        URL resource = getClass().getClassLoader().getResource("smoke/sample.html");
        assertThat(resource).isNotNull();
        String url = resource.toExternalForm();

        PlaywrightStaticConfig staticConfig = PlaywrightStaticConfig.builder()
                .launch(LaunchConfig.builder()
                        .channel("chrome")
                        .headless(true)
                        .timeout(15000)
                        .build())
                .build();
        PlaywrightRuntimeConfigProvider runtimeProvider = () -> PlaywrightRuntimeConfig.builder()
                .waitUntil(WaitUntil.LOAD)
                .maxSnapshotElements(100)
                .build();

        try (Playwright playwright = AbstractBrowserManager.assembly(staticConfig);
             BrowserManager manager = new DefaultBrowserManager(playwright, staticConfig, runtimeProvider, null)) {
            PlaywrightService service = new DefaultPlaywrightService(manager);

            assertThat(service.text(url)).contains("你好，Playwright Starter", "这是一段用于采集的正文");

            List<LinkInfo> links = service.links(url);
            assertThat(links).hasSize(2);
            assertThat(links.get(0).getHref()).isEqualTo("https://example.com/a");
            assertThat(links.get(1).getHref()).startsWith("file:");

            List<Map<String, String>> rows = service.table(url, "#prices");
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0)).containsEntry("名称", "苹果").containsEntry("价格", "¥5");

            List<ExtractedElement> extracted = service.extract(url, "#prices");
            assertThat(extracted).hasSize(1);

            PageSnapshot snapshot = service.snapshot(url);
            assertThat(snapshot.getTitle()).isEqualTo("Smoke 测试页");
            assertThat(snapshot.getElements()).isNotEmpty();
            assertThat(snapshot.getCredentialFieldRefs()).isNotEmpty();
            assertThat(snapshot.getPaymentActionRefs()).isNotEmpty();
            assertThat(snapshot.getElements())
                    .noneMatch(element -> "secret-should-not-leak".equals(element.getText()));

            // 多步链式编排：打开页面 -> 等待 -> 断言 -> 截图
            Path screenshot = Files.createTempDirectory("hzj-playwright-smoke").resolve("page.png");
            assertThat(Files.exists(screenshot)).isFalse();
            service.execute(page -> {
                PlaywrightPage opened = page.open(url).waitForSelector("#prices");
                assertThat(opened.text("h1")).contains("Playwright Starter");
                byte[] bytes = opened.screenshot(screenshot, true);
                assertThat(bytes.length).isGreaterThan(0);
                return null;
            });
            assertThat(Files.exists(screenshot)).isTrue();
            assertThat(Files.size(screenshot)).isGreaterThan(0);
        }
    }
}
