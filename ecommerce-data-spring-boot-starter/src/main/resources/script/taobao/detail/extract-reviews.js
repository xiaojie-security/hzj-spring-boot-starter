async () => {
  // 采集「用户评价」正文，返回 {opened,total,reviews:[{nick,date,content,spec,likes}]} 的 JSON。
  //
  // 详情页上的评价区默认只渲染 2 条预览 + 一行「查看全部评价」，光滚动 window 什么也不会多。
  // 真正能翻的评价在一个浮层里：点开之后才有 20 条可滚列表，且滚动目标必须是那个
  // 浮层容器（overflow-y: scroll），滚 window 无效 —— 这两点决定了本脚本的三段结构：
  //   1. 没展开就先点「查看全部评价」（类名 ShowButton--，点它才触发，点父级 footer 不生效）
  //   2. 选「条目最多且可滚」的容器，而不是写死第一个（页面上同时存在预览容器与浮层容器）
  //   3. 在容器内 scrollTop = scrollHeight，等渲染，再收割
  //
  // LIMIT 由 Java 侧把 __LIMIT__ 替换成数字；<=0 表示不限（滚到不再增长为止）。
  const LIMIT = __LIMIT__;
  const OPEN_WAIT = 1800;   // 点「查看全部评价」后等浮层挂载
  const PAUSE = 900;        // 每次滚动后等渲染
  const MAX_ROUNDS = 16;    // 滚动上限：防止停不下来的页面把一次采集拖死

  const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

  // 容器：新版浮层是 comments--（小写），老版是 commentList-- / #J_TabReview / .rate-list
  const BOX = '[class*=comments--], [class*=commentList--], #J_TabReview, .rate-list';
  // 单条评价：新版固定是 Comment--<hash>；老版是 li
  const ITEM = '[class*=Comment--], [class*=commentItem--], li';

  const boxes = () => Array.from(document.querySelectorAll(BOX));

  const itemCount = box => box.querySelectorAll(ITEM).length;

  const pick = (node, selectors) => {
    for (const selector of selectors) {
      const el = node.querySelector(selector);
      const text = el && (el.innerText || el.textContent || '').trim();
      if (text) return text;
    }
    return null;
  };

  // 挑「能滚且条目最多」的容器：预览容器 overflow 是 hidden，滚不动，选中它必然 0 增长
  const chooseBox = () => {
    let best = null;
    let bestScore = -1;
    for (const box of boxes()) {
      const style = getComputedStyle(box);
      const scrollable = style.overflowY !== 'hidden' && box.scrollHeight > box.clientHeight + 40;
      const score = itemCount(box) * 10 + (scrollable ? 1000 : 0);
      if (score > bestScore) {
        best = box;
        bestScore = score;
      }
    }
    return best;
  };

  // 「已购：白沙银 / 5G全网通 / …」和日期挤在同一个 meta 里，按格式切开，
  // 否则 date 列会变成「2026年11月22日已购：白沙银…」这种既不是日期也不是规格的东西
  const splitMeta = text => {
    if (!text) return { date: null, spec: null };
    const flat = text.replace(/\s+/g, ' ').trim();
    const matched = flat.match(/\d{4}\s*[年./-]\s*\d{1,2}\s*[月./-]\s*\d{1,2}\s*日?/);
    const specAt = flat.indexOf('已购');
    return {
      date: matched ? matched[0].replace(/\s+/g, '') : null,
      spec: specAt >= 0 ? flat.slice(specAt + 2).replace(/^[：:]\s*/, '').trim() || null : null
    };
  };

  // 按行解析的兜底：类名一旦改版，结构化选择器全落空，但 innerText 的分行相对稳定
  // （昵称 / 日期 / 正文 / 已购规格 各占一行）。宁可拿到粗糙数据，也不要静默返回空。
  const parseByText = text => {
    const lines = (text || '').split('\n').map(line => line.trim()).filter(Boolean);
    if (!lines.length) return null;
    const dateLine = lines.find(line => /^\d{4}\s*[年./-]\s*\d{1,2}/.test(line)) || null;
    const rest = lines.filter(line => line !== dateLine);
    const content = rest.slice().sort((a, b) => b.length - a.length)[0] || null;
    if (!content) return null;
    const meta = splitMeta(dateLine);
    return {
      nick: lines[0] === content ? null : lines[0],
      date: meta.date,
      content,
      spec: meta.spec,
      likes: lines.find(line => /^\d+$/.test(line)) || null
    };
  };

  const parseItem = node => {
    const content = pick(node, ['[class*=content--]', '[class*=commentContent--]', '[class*=contentText--]']);
    if (!content) {
      return parseByText(node.innerText || '');
    }
    const meta = splitMeta(pick(node, ['[class*=meta--]', '[class*=date--]', '[class*=time--]']));
    return {
      nick: pick(node, ['[class*=userName--]', '[class*=nick--]']),
      date: meta.date,
      content,
      spec: meta.spec,
      likes: pick(node, ['[class*=like--]', '[class*=praise--]'])
    };
  };

  const reviews = [];
  const seen = new Set();

  const harvest = box => {
    if (!box) return;
    for (const node of box.querySelectorAll(ITEM)) {
      // li 会把外层列表也算进来，没有正文的直接跳过
      const review = parseItem(node);
      if (!review || !review.content) continue;
      // 预览容器与浮层会有同一条评价，按「昵称+日期+正文」去重而不是只按正文：
      // 同一商品不同买家可能写出完全一样的短评（如「好」「不错」），只按正文会误删
      const key = (review.nick || '') + '|' + (review.date || '') + '|' + review.content.slice(0, 60);
      if (seen.has(key)) continue;
      seen.add(key);
      reviews.push(review);
    }
  };

  // 已经展开过（有 5 条以上）就不再点：重复点会把浮层收起，反而一条都拿不到
  const openAll = () => {
    for (const box of boxes()) {
      if (itemCount(box) >= 5) return 'already-open';
    }
    const button = document.querySelector('[class*=ShowButton--]');
    if (button) {
      button.click();
      return 'show-button';
    }
    const leaf = Array.from(document.querySelectorAll('div, span, a, button'))
            .find(el => el.children.length === 0 && (el.textContent || '').trim() === '查看全部评价');
    if (leaf) {
      leaf.click();
      return 'text-button';
    }
    return 'no-button';
  };

  const opened = openAll();
  if (opened !== 'already-open' && opened !== 'no-button') {
    await sleep(OPEN_WAIT);
  }

  let box = chooseBox();
  if (!box) {
    return JSON.stringify({ opened, total: 0, reviews: [] });
  }
  box.scrollIntoView({ block: 'nearest' });
  harvest(box);

  let idle = 0;
  for (let round = 0; round < MAX_ROUNDS; round++) {
    if (LIMIT > 0 && reviews.length >= LIMIT) break;
    // 每轮重新取容器：列表加载时 React 会重建滚动节点，握着旧引用滚的是已脱离文档的节点，
    // 表现为「条数永远不动」，看起来就像已经到底了
    box = chooseBox();
    if (!box) break;
    const before = itemCount(box);
    box.scrollTop = box.scrollHeight;
    await sleep(PAUSE);
    harvest(box);
    if (itemCount(box) === before) {
      // 连续两轮都没有新节点才算到底：加载有网络延迟，一轮不动就退出会少拿一屏
      if (++idle >= 2) break;
    } else {
      idle = 0;
    }
  }

  return JSON.stringify({
    opened,
    total: reviews.length,
    reviews: LIMIT > 0 ? reviews.slice(0, LIMIT) : reviews
  });
}
