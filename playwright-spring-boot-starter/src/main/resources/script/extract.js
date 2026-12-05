(selector) => JSON.stringify(Array.from(document.querySelectorAll(selector)).map(el => {
  const attrs = {};
  const common = ['id','class','href','title','name','type','value','placeholder','src','alt'];
  common.forEach(k => {
    const v = el.getAttribute(k);
    const isPasswordValue = k === 'value' && (el.getAttribute('type') || '').toLowerCase() === 'password';
    if (v != null && !isPasswordValue) attrs[k] = v;
  });
  const deny = /token|csrf|secret|password|session|auth|signature|ticket/i;
  let dataCount = 0;
  for (const k of el.getAttributeNames()) {
    if (dataCount >= 30) break;
    if (!k.startsWith('data-') || deny.test(k)) continue;
    const v = el.getAttribute(k);
    if (v != null && v.length > 0 && v.length <= 200) { attrs[k] = v; dataCount++; }
  }
  return {tag: el.tagName.toLowerCase(), text: (el.innerText || '').trim(),
          html: (el.innerHTML || '').slice(0, 2000), attributes: attrs};
}))