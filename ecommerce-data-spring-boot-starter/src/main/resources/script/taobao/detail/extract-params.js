() => {
  // 采集「参数信息」表，返回 [[参数名, 参数值], ...] 的 JSON。
  //
  // 两类节点的语义是相反的，这是本脚本唯一容易搞错的地方：
  //   - generalParamsInfoItem--（完整参数表）：大号字是参数名，小字是值，如「操作系统 || HarmonyOS」
  //   - emphasisParamsInfoItem--（顶部核心参数，如 分辨率 / 主摄像素）：大号字是值，小字才是名，
  //     如「2232 × 1320 || 分辨率」
  // 两者当同一种结构处理，核心参数的键值会整体颠倒——数据看着有，全是错的。
  // 所以这里分开取，统一成「名在前」再返回。
  //
  // 老版页面（.attributes-list li）的「名：值」写在同一个文本节点里，按冒号切分兜底。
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
    const match = whole.match(/^([^:：]{1,30})[:：]\s*([\s\S]+)$/);
    if (match) pairs.push([match[1].trim(), match[2].trim()]);
  });

  return JSON.stringify(pairs);
}
