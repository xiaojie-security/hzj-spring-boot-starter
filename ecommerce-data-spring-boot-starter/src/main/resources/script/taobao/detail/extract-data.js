() => {
  // 抽出详情页首屏内嵌数据（ICES 数据），返回整段 JSON 字符串。
  //
  // 为什么用花括号配平而不是正则：这段数据形如
  //   !(function () {var a = window.__ICE_APP_CONTEXT__ || {};var b = {"appData":null,...}}
  // 没有固定变量名可读，内部还含大量转义引号与嵌套对象，任何正则都会截错。
  // 因此定位 {"appData" 起点后逐字符扫描、跳过字符串内部、按花括号层数归零。
  //
  // 返回 null 表示页面没有这段数据（老版详情页 / 被风控拦到中间页），调用方应回落纯 DOM 采集。
  //
  // 注意：本文件内容会被 page.evaluate 当作表达式直接执行，首个字符必须是 "("，
  // 不要在文件顶部添加注释或空行。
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
      else if (ch === '\\') escaped = true;
      else if (ch === '"') inString = false;
      continue;
    }
    if (ch === '"') { inString = true; continue; }
    if (ch === '{') depth++;
    else if (ch === '}') { depth--; if (depth === 0) { end = i; break; } }
  }
  return end < 0 ? null : text.slice(start, end + 1);
}
