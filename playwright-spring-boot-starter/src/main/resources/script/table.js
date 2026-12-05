(selector) => {
  const table = document.querySelector(selector);
  if (!table) return '[]';
  const rows = Array.from(table.querySelectorAll('tr'));
  const first = rows.length ? Array.from(rows[0].querySelectorAll('th,td')).map(c => (c.innerText || '').trim()) : [];
  const hasHeader = rows.length > 0 && rows[0].querySelectorAll('th').length > 0;
  const headers = hasHeader ? first : first.map((_, i) => 'col_' + i);
  const start = hasHeader ? 1 : 0;
  const data = [];
  for (let i = start; i < rows.length; i++) {
    const cells = Array.from(rows[i].querySelectorAll('th,td')).map(c => (c.innerText || '').trim());
    if (cells.length === 0) continue;
    const row = {};
    cells.forEach((cell, j) => { row[headers[j] || ('col_' + j)] = cell; });
    data.push(row);
  }
  return JSON.stringify(data);
}
