package com.hzj.playwright.probe;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitUntilState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 一次性勘探：描述页 img 的真实地址藏在哪个属性里。
 *
 * <p><b>默认不参与构建</b>：它会连上本机 9222 的 Chrome 打开真实天猫商品页再抓 DOM，
 * 既慢（单次导航 + 等待以十秒计）又会占用调用方的浏览器（开标签页、可能触发人机校验）。
 * 放在默认 test 里会让一次普通回归变成几分钟的「真站巡检」，而且结果还依赖网络与账号状态。</p>
 *
 * <p>需要重新勘探时显式开启：{@code mvn test -Dplaywright.probe=true -Dtest=DescAttrProbeTest}</p>
 */
@EnabledIfSystemProperty(named = "playwright.probe", matches = "true")
class DescAttrProbeTest {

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
            page.waitForTimeout(4000);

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
            desc.waitForTimeout(5000);

            System.out.println("======== A 前 6 个 img 的属性 ========");
            Object rows = desc.evaluate("""
                    () => {
                      const out = [];
                      [...document.images].slice(0, 6).forEach((img, i) => {
                        const attrs = [...img.attributes].map(a => a.name + '=' + a.value.slice(0, 80));
                        out.push(i + ' | ' + attrs.join(' , '));
                      });
                      return out;
                    }
                    """);
            if (rows instanceof java.util.List<?> list) {
                list.forEach(r -> System.out.println("  " + r));
            }

            System.out.println("======== B 修正后的提取逻辑（优先 data-src）========");
            Object stats = desc.evaluate("""
                    () => {
                      const junk = ['spaceball', 'blank.gif', 'transparent.gif', 'pixel.gif', '/s.gif'];
                      const urls = [];
                      document.querySelectorAll('img').forEach(img => {
                        const src = img.getAttribute('data-src')
                            || img.getAttribute('data-lazyload')
                            || img.getAttribute('data-ks-lazyload')
                            || img.currentSrc || img.src || '';
                        if (!src || src.indexOf('data:') === 0) return;
                        if (junk.some(w => src.indexOf(w) >= 0)) return;
                        urls.push(src.indexOf('//') === 0 ? 'https:' + src : src);
                      });
                      const uniq = [...new Set(urls)];
                      return '提取=' + uniq.length + ' 首张=' + (uniq[0] || '').slice(0, 70);
                    }
                    """);
            System.out.println("  " + stats);

            System.out.println("======== C 背景图里有没有 ========");
            Object bg = desc.evaluate("""
                    () => {
                      const urls = new Set();
                      document.querySelectorAll('*').forEach(el => {
                        const b = getComputedStyle(el).backgroundImage;
                        if (b && b.startsWith('url(')) urls.add(b.slice(5, -2));
                      });
                      return '背景图去重=' + urls.size;
                    }
                    """);
            System.out.println("  " + bg);

            desc.close();
            page.close();
        }
    }
}
