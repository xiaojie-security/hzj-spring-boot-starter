() => {
  const clone = document.body ? document.body.cloneNode(true) : document.documentElement.cloneNode(true);
  clone.querySelectorAll('script,style,noscript,svg,iframe,nav,footer,header,aside').forEach(e => e.remove());
  let text = clone.innerText || clone.textContent || '';
  text = text.replace(/\u00a0/g, ' ').replace(/[ \t]+/g, ' ')
             .replace(/ *\n */g, '\n').replace(/\n{3,}/g, '\n\n').trim();
  return text;
}
