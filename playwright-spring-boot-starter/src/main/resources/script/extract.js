(selector) => JSON.stringify(Array.from(document.querySelectorAll(selector)).map(el => {
  const attrs = {};
  ['id','class','href','title','name','type','value','placeholder','src','alt'].forEach(k => {
    const v = el.getAttribute(k);
    const isPasswordValue = k === 'value' && (el.getAttribute('type') || '').toLowerCase() === 'password';
    if (v != null && !isPasswordValue) attrs[k] = v;
  });
  return {tag: el.tagName.toLowerCase(), text: (el.innerText || '').trim(),
          html: (el.innerHTML || '').slice(0, 2000), attributes: attrs};
}))
