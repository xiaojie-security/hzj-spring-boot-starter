() => {
  // 采集图文详情页的图片地址，返回字符串数组的 JSON。
  //
  // 在独立的描述页（item.pcADescUrl）里执行，不是在详情主页：描述页是一个独立应用，
  // 图片由 JS 渲染，需要先打开再等一会儿。
  //
  // 必须优先读 data-src，不能只读 src：实测 62 个 img 里只有 5 个的 src 是真图，
  // 其余 57 个是 //g.alicdn.com/s.gif（站内通用占位图），真实地址在 data-src 上。
  // 只读 src 会得到「62 个元素、去重后 6 张」——看着成功，实际丢了 90% 的图。
  //
  // 同样不能用 naturalWidth 判断有效：懒加载的图 naturalWidth 为 0，会全被丢掉。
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
