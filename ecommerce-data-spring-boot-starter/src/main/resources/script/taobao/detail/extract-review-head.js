() => {
  // 采集「用户评价」头部的数量与好评率，返回 {countText, favorableRate} 的 JSON。
  //
  // 只在内嵌数据里拿不到 rateVO 时才用，属于兜底：文本口径随文案改版会变，
  // 因此只做宽松匹配，拿不到就返回 null，不猜。
  const root = document.querySelector('[class*=Comments--]');
  if (!root) return null;
  const head = root.querySelector('[class*=titleWrapper--]') || root;
  const text = (head.innerText || '').replace(/\s+/g, ' ').trim();
  const count = text.match(/用户评价[·:：]?\s*([0-9.]+\s*[万亿wW]?\+?)/);
  const rate = text.match(/好评率[^0-9]{0,8}([0-9.]+%)/);
  return JSON.stringify({
    countText: count ? count[1].trim() : null,
    favorableRate: rate ? rate[1] : null
  });
}
