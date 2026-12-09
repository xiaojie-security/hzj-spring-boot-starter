() => {
  // 点开「参数信息」页签，返回是否点到了。
  //
  // 为什么要单独点一次：新版详情页把参数表放在页签里，未展开时 DOM 里根本没有
  // generalParamsInfoItem-- 节点，直接抽取会得到空表 —— 看起来像"这个商品没参数"。
  //
  // 按文案匹配而不是按类名：页签的类名带哈希，且「参数信息 / 参数」两种文案都出现过。
  // 用 offsetParent 过滤不可见元素，避免点到隐藏的模板节点。
  const texts = ['参数信息', '参数'];
  const nodes = Array.from(document.querySelectorAll('a, div, span, li, button'));
  for (const text of texts) {
    const hit = nodes.find(el => {
      const label = (el.textContent || '').trim();
      return label === text && el.offsetParent !== null;
    });
    if (hit) {
      hit.click();
      return true;
    }
  }
  return false;
}
