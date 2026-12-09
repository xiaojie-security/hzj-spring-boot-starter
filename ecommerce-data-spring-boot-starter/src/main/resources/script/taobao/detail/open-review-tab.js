() => {
  // 点开「用户评价」页签，返回是否点到了。
  //
  // 有些入口进详情页时评价区是折叠的：DOM 里只有「用户评价 · 700+」这行标题，
  // 没有评价列表节点，直接抽会得到 0 条 —— 与「这件商品真的没人评价」无法区分。
  //
  // 与 open-params-tab 的区别：这里只点一次且允许点不到（默认页签就是用户评价时
  // 点击反而会把已经展开的区域收起，所以只在没找到评价列表节点时才点）。
  // 注意单条评价的类名是 Comment--<hash>，不是 commentItem--，两代结构都要认。
  const hasList = document.querySelector('[class*=Comment--], [class*=commentItem--]');
  if (hasList) {
    return false;
  }
  const texts = ['用户评价', '评价'];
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
