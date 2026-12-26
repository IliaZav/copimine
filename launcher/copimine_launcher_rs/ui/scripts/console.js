(function () {
  const hasTauri = Boolean(window.__TAURI__ && window.__TAURI__.core && window.__TAURI__.core.invoke);
  const invoke = hasTauri ? window.__TAURI__.core.invoke : null;
  const listen = (hasTauri && window.__TAURI__.event) ? window.__TAURI__.event.listen : null;
  let logs = [];
  let filter = 'ALL';

  const box = document.getElementById('log-box');
  const countEl = document.getElementById('count');
  const autoEl = document.getElementById('autoscroll');

  function render() {
    const list = filter === 'ALL' ? logs : logs.filter(l => l.level === filter);
    countEl.textContent = String(list.length);
    box.innerHTML = '';
    if (!list.length) {
      const em = document.createElement('div');
      em.className = 'empty';
      em.textContent = 'Нет записей для выбранного фильтра.';
      box.appendChild(em);
      return;
    }
    const frag = document.createDocumentFragment();
    for (const row of list) {
      const d = document.createElement('div');
      d.className = 'line';
      const ts = document.createElement('span'); ts.className = 'ts'; ts.textContent = `[${row.ts}]`;
      const lv = document.createElement('span'); lv.className = `lvl ${row.level}`; lv.textContent = `[${row.level}]`;
      const src = document.createElement('span'); src.className = 'src'; src.textContent = row.source ? `[${row.source}]` : '';
      const msg = document.createElement('span'); msg.className = 'msg'; msg.textContent = row.message || '';
      d.append(ts, lv, src, msg);
      frag.appendChild(d);
    }
    box.appendChild(frag);
    if (autoEl.checked) box.scrollTop = box.scrollHeight;
  }

  document.getElementById('filters').addEventListener('click', (e) => {
    const b = e.target.closest('[data-lvl]');
    if (!b) return;
    filter = b.dataset.lvl;
    document.querySelectorAll('#filters .btn').forEach(x => x.classList.toggle('active', x === b));
    render();
  });

  document.getElementById('btn-copy').addEventListener('click', async () => {
    const text = logs.map(l => `[${l.ts}] [${l.level}] [${l.source || 'app'}] ${l.message}`).join('\n');
    if (hasTauri) await invoke('copy_text', { text });
    else if (navigator.clipboard) await navigator.clipboard.writeText(text);
  });

  document.getElementById('btn-clear').addEventListener('click', async () => {
    if (hasTauri) await invoke('clear_logs');
    logs = [];
    render();
  });

  document.getElementById('btn-logs-dir').addEventListener('click', async () => {
    if (hasTauri) await invoke('open_path', { target: 'logs_dir' });
  });

  if (hasTauri) {
    invoke('get_logs').then(arr => {
      if (Array.isArray(arr)) { logs = arr; render(); }
    }).catch(() => { render(); });
    if (listen) {
      listen('cm://event', (ev) => {
        const p = ev && ev.payload;
        if (!p) return;
        if (p.type === 'log' && p.payload) {
          logs.push(p.payload);
          if (logs.length > 2000) logs = logs.slice(-2000);
          render();
        } else if (p.type === 'logs_cleared') {
          logs = [];
          render();
        }
      }).catch(() => {});
    }
  } else {
    logs = [
      { ts: '12:00:00', level: 'INFO', source: 'app', message: 'Консоль CopiMine' },
      { ts: '12:00:01', level: 'INFO', source: 'game', message: 'Нет новых сообщений.' },
    ];
    render();
  }
})();
