() => JSON.stringify(Array.from(document.querySelectorAll('a[href]')).map(a => ({
  text: (a.innerText || '').trim(), href: a.href, title: a.title || ''
})))
