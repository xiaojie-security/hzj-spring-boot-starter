(async () => {
  // 淘宝列表翻页：滚到底 → 点「下一页」→ 等列表换新。
  //
  // 为什么不能靠改 URL：新版搜索页的分页状态只活在前端内存里，直接打开
  // ?page=2 或导航过去都会被重置回第 1 页，只有站内翻页控件才真正换数据。
  //
  // 占位符（由 Java 侧替换）：
  //   __CARD_SELECTOR__ 商品卡片选择器
  //   __NEXT_SELECTOR__ 「下一页」按钮选择器
  //   __WAIT_MS__       等新列表的上限毫秒
  //
  // 返回值是约定好的字符串，避免在页面里拼 JSON：
  //   ok:<新列表前5个商品签名>   翻页成功
  //   last-page                 按钮已禁用，已是最后一页
  //   no-button                 找不到翻页器（页面结构变了 / 结果只有一页）
  //   timeout:<旧签名>           点完在限定时间内列表没变
  const CARD = '__CARD_SELECTOR__';
  const NEXT = '__NEXT_SELECTOR__';
  const WAIT = __WAIT_MS__;

  const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

  // 用前 5 个商品的 id 拼签名：只看首条会在「首条恰好相同」时误判，
  // 看整页又太重（47 个 href 拼接在每次轮询里都跑一遍）。
  const signature = () => {
    const cards = Array.from(document.querySelectorAll(CARD)).slice(0, 5);
    return cards
      .map((card) => {
        const anchor = card.closest('a') || card.querySelector('a') || card;
        const href = anchor.getAttribute('href') || '';
        const matched = href.match(/[?&]id=(\d+)/);
        return matched ? matched[1] : href.slice(0, 24);
      })
      .join(',');
  };

  // 真人翻页前一定会先滚到底，这里顺便触发可能存在的懒加载
  for (let i = 0; i < 4; i++) {
    window.scrollTo(0, document.body.scrollHeight);
    await sleep(250);
  }

  const button = document.querySelector(NEXT);
  if (!button) {
    return 'no-button';
  }
  const disabled = button.disabled === true
    || button.getAttribute('aria-disabled') === 'true'
    || /(^|\s)next-btn-disabled(\s|$)/.test(button.className || '');
  if (disabled) {
    return 'last-page';
  }

  const before = signature();
  button.scrollIntoView({ block: 'center' });
  await sleep(120);
  button.click();

  // 换页没有可靠的事件可等，只能轮询「列表签名是否变了」。
  // 要求签名非空：点完前端可能先清空再填充，此时空签名不算换页成功。
  const deadline = Date.now() + WAIT;
  while (Date.now() < deadline) {
    await sleep(300);
    const now = signature();
    if (now && now !== before) {
      // 新数据已出现，再等一小会儿让图片/价格字段补齐，避免采到半渲染的卡片
      await sleep(400);
      return 'ok:' + now;
    }
  }
  return 'timeout:' + before;
})()
