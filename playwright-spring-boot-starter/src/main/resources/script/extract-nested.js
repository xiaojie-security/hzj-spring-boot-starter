(arg) => {
  const { selector, fields } = arg || {};
  const cards = Array.from(document.querySelectorAll(selector || ''));
  return JSON.stringify(cards.map(card => {
    const row = {};
    Object.keys(fields || {}).forEach(name => {
      const sel = fields[name];
      const nodes = sel ? Array.from(card.querySelectorAll(sel)) : [card];
      if (!nodes.length) return;
      const text = nodes.map(n => (n.innerText || '').trim())
                        .filter(t => t !== '')
                        .join(' ');
      if (text) row[name] = text;
      const first = nodes[0];
      ['title', 'href', 'src', 'alt'].forEach(k => {
        const v = first.getAttribute ? first.getAttribute(k) : null;
        if (v !== null && v !== '') row[name + '@' + k] = v;
      });
    });
    ['id', 'href', 'data-spm-act-id', 'data-id'].forEach(k => {
      const v = card.getAttribute(k);
      if (v !== null && v !== '') row['@' + k] = v;
    });
    return row;
  }));
}
