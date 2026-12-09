package com.hzj.playwright.probe;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitUntilState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 一次性勘探：描述页 img 数量随时间的变化，判断该等多久、该等什么条件。
 *
 * <p><b>默认不参与构建</b>：连本机 9222 的 Chrome 打真实天猫页面，还会按秒轮询等图片加载，
 * 单跑就是分钟级。勘探结论已经落到 {@code TaobaoSelectors.descRenderMillis} 与
 * {@code extract-desc-images.js} 里，平时回归不需要重跑。</p>
 *
 * <p>需要重新勘探时：{@code mvn test -Dplaywright.probe=true -Dtest=DescTimingProbeTest}</p>
 */
@EnabledIfSystemProperty(named = "playwright.probe", matches = "true")
class DescTimingProbeTest {

    private static final String ITEM = "https://detail.tmall.com/item.htm?id=1077813198009";

    @Test
    void probe() {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().connectOverCDP("http://127.0.0.1:9222");
            BrowserContext context = browser.contexts().isEmpty()
                    ? browser.newContext() : browser.contexts().get(0);

            Page page = context.newPage();
            page.bringToFront();
            page.navigate(ITEM, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
            page.waitForTimeout(5000);

            String descUrl = (String) page.evaluate("""
                    () => {
                      const s = [...document.scripts].find(x => (x.textContent||'').includes('skuBase'));
                      const t = s.textContent; const start = t.indexOf('{"appData"');
                      let d = 0, inStr = false, esc = false, end = -1;
                      for (let i = start; i < t.length; i++) {
                        const c = t[i];
                        if (inStr) { if (esc) esc = false; else if (c === '\\\\') esc = true; else if (c === '"') inStr = false; continue; }
                        if (c === '"') { inStr = true; continue; }
                        if (c === '{') d++; else if (c === '}') { d--; if (d === 0) { end = i; break; } }
                      }
                      const root = JSON.parse(t.slice(start, end + 1));
                      const u = root.loaderData.home.data.res.item.pcADescUrl || '';
                      return u.startsWith('//') ? 'https:' + u : u;
                    }
                    """);

            Page desc = context.newPage();
            desc.bringToFront();
            long start = System.currentTimeMillis();
            desc.navigate(descUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED).setTimeout(45000));
            System.out.println("======== navigate 返回耗时 " + (System.currentTimeMillis() - start) + " ms ========");

            for (int i = 1; i <= 20; i++) {
                desc.waitForTimeout(1000);
                Object stat = desc.evaluate("""
                        () => {
                          const imgs = [...document.images];
                          const withSrc = imgs.filter(x => (x.currentSrc || x.src || '') !== '');
                          return imgs.length + ' / 有src=' + withSrc.length
                                 + ' / readyState=' + document.readyState
                                 + ' / height=' + document.body.scrollHeight;
                        }
                        """);
                System.out.println("  " + i + "s: img总数 " + stat);
            }

            desc.close();
            page.close();
        }
    }
}
