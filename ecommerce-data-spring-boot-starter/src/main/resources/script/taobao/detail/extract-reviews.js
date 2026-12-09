async () => {
  // 采集「用户评价」页签的评价正文，返回 [{nick,date,content,spec,likes}] 的 JSON。
  //
  // 两件事决定了它必须是 async：
  //   1. 评价是滚动加载的，收集完一屏必须往下滚、等网络回来才有下一屏；
  //   2. 条数由调用方的 reviewLimit 决定，滚到够数就该停，不能一次性滚到底。
  // Playwright 会等待 Promise 结算，所以在一次 evaluate 里就能把整个滚动循环跑完，
  // 比 Java 侧来回调用省 N 次往返。
  //
  // LIMIT 由 Java 侧把 __LIMIT__ 替换成数字；<=0 表示不限（滚到不能再滚为止）。
  const LIMIT = __LIMIT__;
  const STEP = 900;        // 每次滚动像素：大约一屏的一半，太小会白滚，太大容易跳过懒加载
  const PAUSE = 700;       // 每次滚动后等待加载
  const MAX_SCROLLS = 12;  // 次数上限：防止"永远加载不完"的页面把一次采集拖死

  const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

  // 类名带哈希，用前缀匹配；老版页面兜底 #J_TabReview / .rate-list
  const CONTAINER = '[class*=Comments--], [class*=commentList--], #J_TabReview, .rate-list';
  // 一条评价的候选节点：新版是 div，老版是 li
  const ITEM = 'li, [class*=commentItem--], [class*=Comment--item]';

  const reviews = [];
  const seen = new Set();
  const container = document.querySelector(CONTAINER);

  const pick = (node, selectors) => {
    for (const selector of selectors) {
      const el = node.querySelector(selector);
      const text = el && (el.innerText || el.textContent || '').trim();
      if (text) return text;
    }
    return null;
  };

  // 按行解析的兜底：类名一旦改版，结构化选择器全落空，但 innerText 的分行相对稳定
  // （昵称 / 日期 / 正文 / 已购规格 各占一行）。宁可拿到粗糙数据，也不要静默返回空。
  const parseByText = (text) => {
    const lines = text.split('\n').map(line => line.trim()).filter(Boolean);
    if (!lines.length) return null;
    const date = lines.find(line => /^\d{4}[-./年]\d{1,2}([-./月]\d{1,2})?/.test(line)) || null;
    const candidates = lines.filter(line => line !== date);
    const content = candidates.sort((a, b) => b.length - a.length)[0] || null;
    if (!content) return null;
    const nick = lines[0] === content ? null : lines[0];
    const spec = lines.find(line => /^(已购|规格|颜色|尺码|【)/.test(line) || /\d+件$/.test(line)) || null;
    const likes = lines.find(line => /^\d+$/.test(line)) || null;
    return { nick, date, content, spec, likes };
  };

  const parseItem = (node) => {
    const structured = {
      nick: pick(node, ['[class*=userName--]', '[class*=nick--]']),
      date: pick(node, ['[class*=date--]', '[class*=time--]']),
      content: pick(node, ['[class*=commentContent--]', '[class*=contentText--]', '[class*=content--]']),
      spec: pick(node, ['[class*=sku--]', '[class*=spec--]']),
      likes: pick(node, ['[class*=like--]', '[class*=praise--]'])
    };
    // 正文取不到就整体回退到按行解析，不做"半个结构化"的拼接
    return structured.content ? structured : parseByText(node.innerText || '');
  };

  const harvest = () => {
    if (!container) return;
    for (const node of container.querySelectorAll(ITEM)) {
      // li 会把外层列表也算进来，没有正文的直接跳过
      const review = parseItem(node);
      if (!review || !review.content) continue;
      const key = review.content.slice(0, 60);
      if (seen.has(key)) continue;
      seen.add(key);
      reviews.push(review);
    }
  };

  if (container) {
    container.scrollIntoView({ block: 'start' });
    harvest();
  }

  // 滚动加载：够数就停；滚不动了（到底）也停；到次数上限强制停
  for (let i = 0; i < MAX_SCROLLS; i++) {
    if (LIMIT > 0 && reviews.length >= LIMIT) break;
    const before = window.scrollY;
    window.scrollBy(0, STEP);
    await sleep(PAUSE);
    harvest();
    if (window.scrollY === before) break;
  }

  return JSON.stringify(LIMIT > 0 ? reviews.slice(0, LIMIT) : reviews);
}
