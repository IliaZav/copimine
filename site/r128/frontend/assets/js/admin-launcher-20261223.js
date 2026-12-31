/* CopiMine Admin Launcher & Mod Releases (#admin/launcher) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  const KIND_META = {
    mod: {
      title: 'Основной мод (CopiMine)',
      desc: 'JAR/ZIP мода для Minecraft 26.4 Fabric. Публикация автоматически обновляет манифест и /downloads/copimine-mods.zip.',
      accept: '.jar,.zip',
      showMc: true,
    },
    voicechat: {
      title: 'Мод голосового чата (Simple Voice Chat)',
      desc: 'JAR голосового чата под Minecraft 26.4 Fabric. Лаунчер автоматически скачает и проверит SHA-256.',
      accept: '.jar',
      showMc: true,
    },
    launcher: {
      title: 'CopiMine Launcher (Windows x64)',
      desc: 'Исполняемый файл установщика или лаунчера (.exe / .zip) для автообновления и скачивания на сайте.',
      accept: '.exe,.zip',
      showMc: false,
    },
  };

  const EVENT_LABELS = {
    launch_start: ['Запуск игры', 'is-ok'],
    launch_exit: ['Выход из игры', ''],
    launch_blocked: ['Блок запуска', 'is-warn'],
    anticheat_violation: ['Античит', 'is-danger'],
    update_applied: ['Обновление', 'is-ok'],
    heartbeat: ['Сессия', ''],
  };

  let overviewData = null;
  let eventFilter = 'all';

  function getCsrf() {
    return window.CM6?.csrf || window.CM6?.session?.csrf || window.CM?.csrf || '';
  }

  function toast(msg, isErr) {
    if (window.CM?.toast) window.CM.toast(msg, !!isErr);
    else alert(msg);
  }

  function fmtBytes(bytes) {
    const n = Number(bytes || 0);
    if (!n) return '0 Б';
    if (n >= 1048576) return (n / 1048576).toFixed(2) + ' МБ';
    if (n >= 1024) return (n / 1024).toFixed(1) + ' КБ';
    return n + ' Б';
  }

  function fmtDate(ms) {
    const n = Number(ms || 0);
    if (!n) return '—';
    const d = new Date(n > 1e12 ? n : n * 1000);
    return isNaN(d.getTime()) ? '—' : d.toLocaleString('ru-RU', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  async function ensureCsrf() {
    let token = getCsrf();
    if (!token) {
      const s = await fetch('/api/v6/session', { credentials: 'same-origin' }).then(r => r.json()).catch(() => ({}));
      token = s.csrf || '';
    }
    return token;
  }

  async function apiJson(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      const token = await ensureCsrf();
      if (token) headers['X-CSRF-Token'] = token;
    } else if (opts.method && opts.method !== 'GET' && opts.method !== 'HEAD') {
      const token = await ensureCsrf();
      if (token) headers['X-CSRF-Token'] = token;
    }
    const r = await fetch(url, {
      method: opts.method || 'GET',
      credentials: 'same-origin',
      cache: 'no-store',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      const msg = data?.error?.message || data?.detail?.message || data?.message || `HTTP ${r.status}`;
      throw new Error(msg);
    }
    return data;
  }

  function routeInfo() {
    const raw = (location.hash || '').replace(/^#/, '');
    const [path] = raw.split('?');
    const parts = path.split('/');
    return { page: parts[0] || 'home', tab: parts[1] || 'overview' };
  }

  function renderReleaseCard(kind, rows) {
    const meta = KIND_META[kind];
    const active = rows.find(r => r.isActive);
    return `<section class="cm-lnch-card" data-kind="${kind}">
      <div class="cm-lnch-card-head">
        <div>
          <h2>${esc(meta.title)}</h2>
          <p>${esc(meta.desc)}</p>
        </div>
        ${active
          ? `<span class="cm-lnch-active-pill">Активен: <strong>${esc(active.version)}</strong> · ${esc(fmtBytes(active.bytes))}</span>`
          : `<span class="cm-lnch-ev-badge is-warn">Не опубликован</span>`}
      </div>
      <form class="cm-lnch-form" data-cm-lnch-upload="${kind}">
        <input type="hidden" name="kind" value="${kind}">
        <label>Версия<input type="text" name="version" required maxlength="48" placeholder="${kind === 'launcher' ? '1.0.0' : (kind === 'mod' ? '0.15.3' : '2.6.28')}"></label>
        ${meta.showMc ? `<label>Minecraft<input type="text" name="mcVersion" value="26.4" required maxlength="16"></label>
        <label>Fabric Loader<input type="text" name="loaderVersion" value="0.20.1" required maxlength="32"></label>` : ''}
        <label>Файл (${esc(meta.accept)})<input type="file" name="file" accept="${esc(meta.accept)}" required></label>
        <label class="cm-lnch-wide">Описание изменений<input type="text" name="changelog" maxlength="500" placeholder="Коротко о релизе"></label>
        <label style="display:flex;align-items:center;gap:8px;cursor:pointer"><input type="checkbox" name="activate" value="1" checked><span>Сразу сделать активным</span></label>
        <div><button type="submit" class="btn primary small">Загрузить релиз</button></div>
        <div class="cm-lnch-progress" hidden><i></i></div>
      </form>
      <div class="cm-lnch-table-wrap">
        ${rows.length ? `<table class="cm-lnch-table">
          <thead><tr><th>Версия</th><th>Файл</th><th>Размер</th><th>SHA-256</th><th>Загружен</th><th>Статус</th><th></th></tr></thead>
          <tbody>
            ${rows.map(r => `<tr>
              <td><strong>${esc(r.version)}</strong>${meta.showMc ? `<br><small style="color:#8ea1a8">MC ${esc(r.mcVersion)} · Fabric ${esc(r.loaderVersion)}</small>` : ''}</td>
              <td><a href="${esc(r.url)}" target="_blank" rel="noopener">${esc(r.file)}</a>${r.changelog ? `<br><small style="color:#8ea1a8">${esc(r.changelog)}</small>` : ''}</td>
              <td>${esc(fmtBytes(r.bytes))}</td>
              <td><code class="cm-lnch-sha" title="${esc(r.sha256)}">${esc((r.sha256 || '').slice(0, 14))}…</code></td>
              <td><small>${esc(fmtDate(r.createdAt))}<br>${esc(r.uploadedBy || 'system')}</small></td>
              <td>${r.isActive ? '<span class="cm-lnch-ev-badge is-ok">Активен</span>' : '<span class="cm-lnch-ev-badge">Архив</span>'}</td>
              <td style="white-space:nowrap">
                ${!r.isActive ? `<button type="button" class="btn small primary" data-cm-lnch-activate="${esc(r.id)}">Активировать</button>
                <button type="button" class="btn small ghost" data-cm-lnch-delete="${esc(r.id)}">Удалить</button>` : '—'}
              </td>
            </tr>`).join('')}
          </tbody>
        </table>` : '<p class="hint">Релизов этого типа пока нет.</p>'}
      </div>
    </section>`;
  }

  function renderDistBlock(title, items) {
    return `<div style="margin-bottom:14px">
      <h3 style="margin:0 0 8px;font-size:13px;color:#9bb0b8">${esc(title)}</h3>
      ${items && items.length ? `<div class="cm-lnch-dist-list">${items.map(x => `<div class="cm-lnch-dist-row"><strong>${esc(x.version)}</strong><span>${esc(x.count)}</span></div>`).join('')}</div>` : '<p class="hint" style="margin:0">Нет событий за 30 дней</p>'}
    </div>`;
  }

  function renderEventsRows(events) {
    const filtered = eventFilter === 'all' ? events : events.filter(ev => ev.eventType === eventFilter);
    if (!filtered.length) return '<p class="hint">Событий по выбранному фильтру пока нет.</p>';
    return `<div class="cm-lnch-table-wrap"><table class="cm-lnch-table">
      <thead><tr><th>Время</th><th>Событие</th><th>Игрок</th><th>Версии</th><th>Детали</th></tr></thead>
      <tbody>
        ${filtered.map(ev => {
          const [lbl, cls] = EVENT_LABELS[ev.eventType] || [ev.eventType, ''];
          const detailsTxt = ev.details && Object.keys(ev.details).length ? JSON.stringify(ev.details) : '—';
          return `<tr>
            <td><small>${esc(fmtDate(ev.createdAt))}</small></td>
            <td><span class="cm-lnch-ev-badge ${cls}">${esc(lbl)}</span></td>
            <td><strong>${esc(ev.mcName || ev.login || '—')}</strong>${ev.ipMask ? `<br><small style="color:#8ea1a8">${esc(ev.ipMask)}</small>` : ''}</td>
            <td><small>L:${esc(ev.launcherVersion || '—')} · M:${esc(ev.modVersion || '—')} · VC:${esc(ev.voicechatVersion || '—')}</small></td>
            <td><code class="cm-lnch-sha">${esc(detailsTxt.slice(0, 120))}</code></td>
          </tr>`;
        }).join('')}
      </tbody>
    </table></div>`;
  }

  function paint(host) {
    if (!overviewData) {
      host.innerHTML = '<section class="cm-lnch-card"><p class="hint">Загружаем данные лаунчера и релизов…</p></section>';
      return;
    }
    const st = overviewData.stats || {};
    const rel = overviewData.releases || {};
    const dist = st.versionDistribution || {};
    const events = st.recentEvents || [];

    host.innerHTML = `
      <div class="cm-lnch-kpis">
        <div class="cm-lnch-kpi is-em">
          <span>Активные сессии лаунчера</span>
          <strong>${esc(st.activeLauncherSessions ?? 0)}</strong>
          <small>Уникальных за 24ч: ${esc(st.uniqueUsers24h ?? 0)}</small>
        </div>
        <div class="cm-lnch-kpi">
          <span>Запуски игры (24ч)</span>
          <strong>${esc(st.launches24h ?? 0)}</strong>
          <small>Всего запусков: ${esc(st.totalLaunches ?? 0)}</small>
        </div>
        <div class="cm-lnch-kpi ${(st.blockedLaunches24h || 0) > 0 ? 'is-warn' : ''}">
          <span>Блокировки запуска (24ч)</span>
          <strong>${esc(st.blockedLaunches24h ?? 0)}</strong>
          <small>Отклонённые старты по банам</small>
        </div>
        <div class="cm-lnch-kpi ${(st.anticheatViolations24h || 0) > 0 ? 'is-warn' : ''}">
          <span>Срабатывания античита (24ч)</span>
          <strong>${esc(st.anticheatViolations24h ?? 0)}</strong>
          <small>Сторонние моды / несовпадение хэша</small>
        </div>
      </div>

      <div class="cm-lnch-cards">
        ${renderReleaseCard('mod', rel.mod || [])}
        ${renderReleaseCard('voicechat', rel.voicechat || [])}
        ${renderReleaseCard('launcher', rel.launcher || [])}
      </div>

      <div class="cm-lnch-split">
        <section class="cm-lnch-card">
          <div class="cm-lnch-card-head"><div><h2>Версии клиентов (30д)</h2><p>По телеметрии лаунчера.</p></div></div>
          ${renderDistBlock('Лаунчер', dist.launcher)}
          ${renderDistBlock('Мод CopiMine', dist.mod)}
          ${renderDistBlock('Голосовой чат', dist.voicechat)}
        </section>
        <section class="cm-lnch-card">
          <div class="cm-lnch-card-head">
            <div><h2>Журнал событий и античита</h2><p>Реальные записи PostgreSQL <code>cm_launcher_events</code>.</p></div>
            <button type="button" class="btn small ghost" data-cm-lnch-refresh>Обновить</button>
          </div>
          <div class="cm-lnch-filters">
            ${[['all', 'Все'], ['launch_start', 'Запуски'], ['anticheat_violation', 'Античит'], ['launch_blocked', 'Блокировки'], ['update_applied', 'Обновления']].map(([id, label]) =>
              `<button type="button" class="btn small ${eventFilter === id ? 'primary' : 'ghost'}" data-cm-lnch-filter="${id}">${label}</button>`
            ).join('')}
          </div>
          <div id="cm-lnch-events-host">${renderEventsRows(events)}</div>
        </section>
      </div>
    `;
  }

  async function loadOverview(host) {
    try {
      overviewData = await apiJson('/api/v6/admin/launcher/overview');
      if (host.isConnected) paint(host);
    } catch (e) {
      if (host.isConnected) {
        host.innerHTML = `<section class="cm-lnch-card"><p role="alert">${esc(e.message)}</p></section>`;
      }
    }
  }

  document.addEventListener('submit', async ev => {
    const form = ev.target.closest('[data-cm-lnch-upload]');
    if (!form) return;
    ev.preventDefault();
    const btn = form.querySelector('button[type="submit"]');
    const barWrap = form.querySelector('.cm-lnch-progress');
    const barFill = barWrap?.querySelector('i');
    const fd = new FormData(form);
    if (!fd.get('activate')) fd.set('activate', '0');

    try {
      if (btn) btn.disabled = true;
      if (barWrap && barFill) {
        barWrap.hidden = false;
        barFill.style.width = '0%';
      }
      const token = await ensureCsrf();
      const res = await new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        xhr.open('POST', '/api/v6/admin/launcher/upload');
        xhr.withCredentials = true;
        if (token) xhr.setRequestHeader('X-CSRF-Token', token);
        xhr.upload.onprogress = e => {
          if (e.lengthComputable && barFill) {
            barFill.style.width = Math.round((e.loaded / e.total) * 100) + '%';
          }
        };
        xhr.onload = () => {
          let payload = {};
          try { payload = JSON.parse(xhr.responseText || '{}'); } catch {}
          if (xhr.status >= 200 && xhr.status < 300) resolve(payload);
          else reject(new Error(payload?.error?.message || payload?.detail?.message || payload?.message || `HTTP ${xhr.status}`));
        };
        xhr.onerror = () => reject(new Error('Сетевая ошибка при загрузке файла.'));
        xhr.send(fd);
      });
      toast(`Релиз ${res.release?.version || ''} загружен.`);
      const host = document.getElementById('cm-admin-launcher-host');
      if (host) await loadOverview(host);
    } catch (e) {
      toast(e.message, true);
    } finally {
      if (btn) btn.disabled = false;
      if (barWrap) barWrap.hidden = true;
    }
  });

  document.addEventListener('click', async ev => {
    const actBtn = ev.target.closest('[data-cm-lnch-activate]');
    if (actBtn) {
      actBtn.disabled = true;
      try {
        await apiJson('/api/v6/admin/launcher/activate', { method: 'POST', body: { id: actBtn.dataset.cmLnchActivate } });
        toast('Релиз активирован.');
        const host = document.getElementById('cm-admin-launcher-host');
        if (host) await loadOverview(host);
      } catch (e) {
        toast(e.message, true);
        actBtn.disabled = false;
      }
      return;
    }
    const delBtn = ev.target.closest('[data-cm-lnch-delete]');
    if (delBtn) {
      if (!confirm('Удалить неактивный релиз с сервера?')) return;
      delBtn.disabled = true;
      try {
        await apiJson(`/api/v6/admin/launcher/releases/${encodeURIComponent(delBtn.dataset.cmLnchDelete)}`, { method: 'DELETE' });
        toast('Релиз удалён.');
        const host = document.getElementById('cm-admin-launcher-host');
        if (host) await loadOverview(host);
      } catch (e) {
        toast(e.message, true);
        delBtn.disabled = false;
      }
      return;
    }
    const filterBtn = ev.target.closest('[data-cm-lnch-filter]');
    if (filterBtn) {
      eventFilter = filterBtn.dataset.cmLnchFilter || 'all';
      const host = document.getElementById('cm-admin-launcher-host');
      if (host) paint(host);
      return;
    }
    if (ev.target.closest('[data-cm-lnch-refresh]')) {
      const host = document.getElementById('cm-admin-launcher-host');
      if (host) loadOverview(host);
    }
  });

  function tick() {
    const { page, tab } = routeInfo();
    if (page !== 'admin' || tab !== 'launcher') return;
    const host = document.getElementById('cm-admin-launcher-host');
    if (!host || host.dataset.cmLnchLoaded) return;
    host.dataset.cmLnchLoaded = '1';
    paint(host);
    loadOverview(host);
  }

  let timer = 0;
  function schedule() {
    if (timer) return;
    timer = setTimeout(() => {
      timer = 0;
      tick();
    }, 50);
  }

  window.addEventListener('hashchange', () => setTimeout(tick, 25));
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      tick();
      setTimeout(tick, 180);
      new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    tick();
    setTimeout(tick, 180);
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
  }
})();
