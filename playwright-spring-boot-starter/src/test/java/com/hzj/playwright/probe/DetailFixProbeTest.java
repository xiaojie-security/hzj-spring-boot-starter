package com.hzj.playwright.probe;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitUntilState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 一次性勘探：参数表两类节点的语义顺序；描述页懒加载与滚动的影响。
 *
 * <p><b>默认不参与构建</b>：连本机 9222 的 Chrome 打真实天猫页面并滚动几轮，
 * 单跑分钟级。勘探结论已固化进 {@code extract-params.js}（两类节点分开取值）
 * 与 {@code extract-desc-images.js}（读 data-src 而非 src）。</p>
 *
 * <p>需要重新勘探时：{@code mvn test -Dplaywright.probe=true -Dtest=DetailFixProbeTest}</p>
 */
@EnabledIfSystemProperty(named = "playwright.probe", matches = "true")
class DetailFixProbeTest {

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

            System.out.println("======== A 参数节点逐个看 ========");
            Object rows = page.evaluate("""
                    () => {
                      const out = [];
                      document.querySelectorAll('[class*=generalParamsInfoItem--], [class*=emphasisParamsInfoItem--]')
                        .forEach(n => {
                          const t = n.querySelector('[class*=ItemTitle--]');
                          const v = n.querySelector('[class*=ItemSubTitle--]');
                          const cls = (n.className || '').startsWith('general') ? 'G' : 'E';
                          out.push(cls + ' | title=' + (t ? t.innerText.trim() : '-')
                                     + ' || sub=' + (v ? v.innerText.trim() : '-')
                                     + ' || whole=' + (n.innerText || '').replace(/\\s+/g, ' ').trim());
                        });
                      return out;
                    }
                    """);
            if (rows instanceof java.util.List<?> list) {
                list.forEach(r -> System.out.println("  " + r));
            }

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
            desc.navigate(descUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED).setTimeout(45000));
            desc.waitForTimeout(6000);

            System.out.println("======== B 描述页：等待后不滚动 ========");
            System.out.println("  " + desc.evaluate("""
                    () => {
                      const all = [...document.images];
                      const notData = all.filter(i => (i.currentSrc || i.src || '').indexOf('data:') !== 0);
                      const loaded = notData.filter(i => i.naturalWidth > 2);
                      return '总数=' + all.length + ' 非data=' + notData.length + ' 已加载=' + loaded.length
                             + ' scrollHeight=' + document.body.scrollHeight;
                    }
                    """));

            System.out.println("======== C 描述页：滚动 10 屏后 ========");
            for (int i = 0; i < 10; i++) {
                desc.evaluate("() => window.scrollBy(0, window.innerHeight)");
                desc.waitForTimeout(700);
            }
            System.out.println("  " + desc.evaluate("""
                    () => {
                      const urls = [...document.images]
                        .map(i => i.currentSrc || i.src || '')
                        .filter(s => s && !s.startsWith('data:'));
                      return '去重后=' + [...new Set(urls)].length + ' scrollHeight=' + document.body.scrollHeight;
                    }
                    """));

            desc.close();
            page.close();
        }
    }
}
