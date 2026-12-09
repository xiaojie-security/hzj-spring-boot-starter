package com.hzj.ecommerce.core.taobao.detail;

/**
 * 详情页采集用的 JavaScript 片段。
 *
 * <p>这些脚本只负责<b>把数据从页面里取出来</b>，一律返回 JSON 字符串，
 * 由 {@link TaobaoDetailParser} 在 Java 侧解析。这样做的原因是可测试性：
 * 映射规则（哪个字段叫什么、怎么拼规格、怎么解析「3万+」）全部落在 Java 里，
 * 可以脱离浏览器写单测；JS 只剩下「定位节点 + 序列化」这点不可避免的浏览器依赖。</p>
 *
 * <p><b>为什么优先扒内嵌数据而不是 DOM：</b>详情页的类名是 CSS Modules 哈希
 * （{@code skuItem--Z2AJB9Ew}），淘宝每次发版都会变；而首屏数据是服务端渲染的
 * 一份 JSON，字段名稳定、还带 DOM 上没有的价格库存对应关系。DOM 只在两处仍然必要：
 * 参数信息表（未放进 JSON）与评价数量的兜底。</p>
 */
public final class TaobaoDetailScripts {

    /**
     * 抽出详情页首屏内嵌数据（ICES 数据），返回整段 JSON 字符串。
     *
     * <p><b>为什么用花括号配平而不是正则：</b>这段数据形如</p>
     * <pre>{@code !(function () {var a = window.__ICE_APP_CONTEXT__ || {};var b = {"appData":null,...}}</pre>
     * <p>没有固定变量名可读，且内部含大量转义引号与嵌套对象，任何正则都会截错。
     * 定位 {@code {"appData"} 起点后逐字符扫描、跳过字符串内部、按花括号层数归零，
     * 才能切出完整对象。</p>
     *
     * <p>返回 {@code null} 表示页面没有这段数据（例如老版详情页或被风控拦到中间页），
     * 调用方应回落到纯 DOM 采集。</p>
     */
    public static final String EXTRACT_DATA = """
            () => {
              const script = [...document.scripts].find(s => (s.textContent || '').includes('skuBase'));
              if (!script) return null;
              const text = script.textContent;
              const start = text.indexOf('{"appData"');
              if (start < 0) return null;
              let depth = 0, inString = false, escaped = false, end = -1;
              for (let i = start; i < text.length; i++) {
                const ch = text[i];
                if (inString) {
                  if (escaped) escaped = false;
                  else if (ch === '\\\\') escaped = true;
                  else if (ch === '"') inString = false;
                  continue;
                }
                if (ch === '"') { inString = true; continue; }
                if (ch === '{') depth++;
                else if (ch === '}') { depth--; if (depth === 0) { end = i; break; } }
              }
              return end < 0 ? null : text.slice(start, end + 1);
            }
            """;

    /**
     * 采集「参数信息」表，返回 {@code [[参数名, 参数值], ...]} 的 JSON。
     *
     * <p><b>两类节点的语义是相反的，这是本脚本唯一容易搞错的地方：</b></p>
     * <ul>
     *     <li>{@code generalParamsInfoItem--}（完整参数表）：大号字是<b>参数名</b>，
     *         小字是值，例如「操作系统 || HarmonyOS」；</li>
     *     <li>{@code emphasisParamsInfoItem--}（顶部核心参数，如 分辨率 / 主摄像素）：
     *         大号字是<b>值</b>，小字才是参数名，例如「2232 × 1320 || 分辨率」。</li>
     * </ul>
     * <p>把两者当成同一种结构处理，结果就是核心参数的键值整体颠倒——数据看着有，
     * 全是错的。因此这里分开取，统一成「名在前」再返回。</p>
     *
     * <p>老版页面（{@code .attributes-list li}）的「名：值」写在同一个文本节点里，
     * 按冒号切分兜底。</p>
     */
    public static final String EXTRACT_PARAMS = """
            () => {
              const pairs = [];
              const read = (node, selector) => {
                const el = node.querySelector(selector);
                return el ? (el.innerText || '').trim() : '';
              };

              // 核心参数：值在前、名在后
              document.querySelectorAll('[class*=emphasisParamsInfoItem--]').forEach(node => {
                const value = read(node, '[class*=ItemTitle--]');
                const name = read(node, '[class*=ItemSubTitle--]');
                if (name && value) pairs.push([name, value]);
              });

              // 完整参数：名在前、值在后
              document.querySelectorAll('[class*=generalParamsInfoItem--]').forEach(node => {
                const name = read(node, '[class*=ItemTitle--]');
                const value = read(node, '[class*=ItemSubTitle--]');
                if (name && value) pairs.push([name, value]);
              });

              // 老版：<li>品牌：华为</li>
              document.querySelectorAll('.attributes-list li, #J_AttrUL li').forEach(node => {
                const whole = (node.innerText || '').trim();
                if (!whole) return;
                const match = whole.match(/^([^:：]{1,30})[:：]\\s*([\\s\\S]+)$/);
                if (match) pairs.push([match[1].trim(), match[2].trim()]);
              });

              return JSON.stringify(pairs);
            }
            """;

    /**
     * 采集「用户评价」头部的数量与好评率，返回 {@code {countText, favorableRate}} 的 JSON。
     *
     * <p>只在内嵌数据里拿不到 {@code rateVO} 时才用，属于兜底：文本口径随文案改版会变，
     * 因此只做宽松匹配，拿不到就返回 null，不猜。</p>
     */
    public static final String EXTRACT_REVIEW_HEAD = """
            () => {
              const root = document.querySelector('[class*=Comments--]');
              if (!root) return null;
              const head = root.querySelector('[class*=titleWrapper--]') || root;
              const text = (head.innerText || '').replace(/\\s+/g, ' ').trim();
              const count = text.match(/用户评价[·:：]?\\s*([0-9.]+\\s*[万亿wW]?\\+?)/);
              const rate = text.match(/好评率[^0-9]{0,8}([0-9.]+%)/);
              return JSON.stringify({
                countText: count ? count[1].trim() : null,
                favorableRate: rate ? rate[1] : null
              });
            }
            """;

    /**
     * 采集图文详情页的图片地址，返回字符串数组的 JSON。
     *
     * <p>在<b>独立的描述页</b>（{@code item.pcADescUrl}）里执行，不是在详情主页：
     * 描述页是一个独立应用，图片由 JS 渲染出来，需要先打开再等一会儿。</p>
     *
     * <p><b>必须优先读 {@code data-src}，不能只读 {@code src}</b>：实测 62 个 {@code img} 里，
     * 只有 5 个的 {@code src} 是真图，其余 57 个的 {@code src} 是
     * {@code //g.alicdn.com/s.gif}（站内通用占位图），真实地址放在 {@code data-src} 上。
     * 只读 {@code src} 会得到「62 个元素、去重后 6 张」的结果——看着成功，实际丢了 90% 的图。</p>
     *
     * <p>同样不能用 {@code naturalWidth} 判断有效：懒加载的图 {@code naturalWidth} 为 0，
     * 按「已渲染」过滤会把它们全丢掉。</p>
     */
    public static final String EXTRACT_DESC_IMAGES = """
            () => {
              const junk = ['spaceball', 'blank.gif', 'transparent.gif', 'pixel.gif', '/s.gif'];
              const urls = [];
              document.querySelectorAll('img').forEach(img => {
                const src = img.getAttribute('data-src')
                    || img.getAttribute('data-lazyload')
                    || img.getAttribute('data-ks-lazyload')
                    || img.currentSrc || img.src || '';
                if (!src || src.indexOf('data:') === 0) return;
                if (junk.some(word => src.indexOf(word) >= 0)) return;
                urls.push(src.indexOf('//') === 0 ? 'https:' + src : src);
              });
              return JSON.stringify([...new Set(urls)]);
            }
            """;

    private TaobaoDetailScripts() {
    }
}
