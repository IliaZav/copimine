/* CopiMine R127 — Web Admin Enhanced Directory, Persistent State, Ctrl+K Command Palette & Manual Account Modal */
(function () {
  'use strict';

  const STATE_KEY = 'cm_admin_state_v1';
  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  const DEFAULT_STATE = {
    q: '',
    role: '',
    only: '',
    sort: 'created_desc',
    page: 1,
    pageSize: 25,
    dossierTab: 'timeline',
    timelineFilter: 'all',
    griefMinutes: 1440,
    griefMode: 'all',
  };

  function loadState() {
    try {
      const raw = sessionStorage.getItem(STATE_KEY);
      if (!raw) return { ...DEFAULT_STATE };
      const parsed = JSON.parse(raw);
      return { ...DEFAULT_STATE, ...(parsed && typeof parsed === 'object' ? parsed : {}) };
    } catch (_) {
      return { ...DEFAULT_STATE };
    }
  }

  function saveState(patch) {
    const next = { ...loadState(), ...(patch || {}) };
    try {
      sessionStorage.setItem(STATE_KEY, JSON.stringify(next));
    } catch (_) {}
    window.CMAdminState = next;
    return next;
  }

  window.CMAdminState = loadState();
  window.CMAdminStateAPI = { load: loadState, save: saveState, defaults: DEFAULT_STATE };

  const FALLBACK_HEAD = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8" shape-rendering="crispEdges"><rect width="8" height="8" fill="#b88463"/><rect width="8" height="2" fill="#3a2315"/><rect y="2" width="1" height="1" fill="#3a2315"/><rect x="7" y="2" width="1" height="1" fill="#3a2315"/><rect x="1" y="4" width="1" height="1" fill="#ffffff"/><rect x="2" y="4" width="1" height="1" fill="#46377b"/><rect x="5" y="4" width="1" height="1" fill="#46377b"/><rect x="6" y="4" width="1" height="1" fill="#ffffff"/><rect x="3" y="5" width="2" height="1" fill="#9a684d"/><rect x="2" y="6" width="4" height="1" fill="#6b4432"/><rect x="2" y="7" width="1" height="1" fill="#6b4432"/><rect x="5" y="7" width="1" height="1" fill="#6b4432"/></svg>');

  const ROLE_RU = {
    owner: 'Владелец',
    admin: 'Админ',
    junior_admin: 'Мл. админ',
    moderator: 'Модератор',
    helper: 'Хелпер',
    player: 'Игрок',
  };

  const FACETS = [
    ['', 'Все', 'all'],
    ['online', 'Онлайн', 'online'],
    ['team', 'Команда', 'team'],
    ['blocked', 'Заблокированы', 'blocked'],
    ['watchlist', 'Наблюдение', 'watchlist'],
    ['linked', 'Привязан MC', 'linked'],
    ['unlinked', 'Без MC', 'unlinked'],
    ['launcher', 'Лаунчер', 'launcher'],
    ['mod_only', 'Только мод', 'mod_only'],
    ['verified', 'Почта ок', 'verified'],
    ['unverified', 'Без почты', 'unverified'],
    ['excluded', 'Искл. стат.', 'excluded'],
  ];

  const ADMIN_SECTIONS = [
    ['#admin/overview', 'Обзор сервера', 'Состояние, TPS, онлайн и живой мост'],
    ['#admin/players', 'Игроки и учётки', 'Поиск, роли, баны, досье, откат грифа'],
    ['#admin/moderation', 'Модерация', 'Заблокированные аккаунты и действия'],
    ['#admin/anticheat', 'Античит и апелляции', 'Живые сигналы, наблюдения и разбор банов'],
    ['#admin/launcher', 'Лаунчер и релизы', 'Версии, краши, токены агента'],
    ['#admin/elections', 'Выборы', 'Управление циклом и заявками'],
    ['#admin/world', 'Карта мира (полная)', 'Полная прогруженная карта для админов'],
    ['#admin/tickets', 'Тикеты поддержки', 'Обращения игроков и шаблоны'],
    ['#admin/audit', 'Журнал аудита', 'История действий администрации'],
  ];

  function fmtDate(ms) {
    const n = Number(ms || 0);
    if (!n) return '—';
    const d = new Date(n > 1e12 ? n : n * 1000);
    if (isNaN(d.getTime())) return '—';
    return d.toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', year: '2-digit', hour: '2-digit', minute: '2-digit' });
  }

  async function csrf() {
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store' });
      if (r.ok) {
        const d = await r.json();
        if (d.csrf) {
          if (window.CM6) window.CM6.csrf = d.csrf;
          return d.csrf;
        }
      }
    } catch (_) {}
    return window.CM6?.csrf || '';
  }

  async function apiJson(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      headers['X-CSRF-Token'] = await csrf();
    }
    const r = await fetch(url, {
      method: opts.method || 'GET',
      credentials: 'same-origin',
      cache: 'no-store',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) {
      throw new Error(d?.error?.message || d?.detail?.message || d?.message || ('HTTP ' + r.status));
    }
    return d;
  }

  function isAdminPlayersListRoute() {
    const h = String(location.hash || '');
    if (!/^#admin\/players(?:$|\?)/.test(h)) return false;
    const qi = h.indexOf('?');
    if (qi !== -1 && new URLSearchParams(h.slice(qi + 1)).get('player')) return false;
    return true;
  }

  function isAdminRoute() {
    return /^#admin(?:$|\/|\?)/.test(String(location.hash || ''));
  }

  function syncUrlFromState(st) {
    if (!isAdminPlayersListRoute()) return;
    const qs = new URLSearchParams();
    if (st.q) qs.set('q', st.q);
    if (st.role) qs.set('role', st.role);
    if (st.only) qs.set('only', st.only);
    if (st.sort && st.sort !== 'created_desc') qs.set('sort', st.sort);
    if (st.page > 1) qs.set('page', String(st.page));
    const target = '#admin/players' + (qs.toString() ? '?' + qs.toString() : '');
    if (location.hash !== target) {
      history.replaceState(null, '', target);
    }
  }

  function absorbUrlIntoState() {
    if (!isAdminPlayersListRoute()) return loadState();
    const h = String(location.hash || '');
    const qi = h.indexOf('?');
    if (qi === -1) return loadState();
    const p = new URLSearchParams(h.slice(qi + 1));
    const patch = {};
    if (p.has('q')) patch.q = p.get('q') || '';
    if (p.has('role')) patch.role = p.get('role') || '';
    if (p.has('only')) patch.only = p.get('only') || '';
    if (p.has('sort')) patch.sort = p.get('sort') || 'created_desc';
    if (p.has('page')) patch.page = Math.max(1, Number(p.get('page') || 1));
    return Object.keys(patch).length ? saveState(patch) : loadState();
  }

  /* =====================================================================
   * 1. ENHANCED PLAYERS & ACCOUNTS DIRECTORY (#admin/players)
   * ===================================================================== */
  let fetchSeq = 0;
  let searchDebounce = 0;

  async function refreshDirectory(root) {
    if (!root || !root.isConnected) return;
    const st = loadState();
    syncUrlFromState(st);
    const seq = ++fetchSeq;
    const tbody = root.querySelector('#cm-adm-tbody');
    const summary = root.querySelector('#cm-adm-summary');
    if (summary) summary.textContent = 'Загружаем список…';

    try {
      const offset = (Math.max(1, Number(st.page || 1)) - 1) * Number(st.pageSize || 25);
      const qs = new URLSearchParams({
        q: st.q || '',
        role: st.role || '',
        only: st.only || '',
        sort: st.sort || 'created_desc',
        offset: String(offset),
        limit: String(st.pageSize || 25),
      });
      const data = await apiJson('/api/v6/admin/players/search?' + qs.toString());
      if (seq !== fetchSeq || !root.isConnected) return;

      // Update facet pills
      const facetsBox = root.querySelector('#cm-adm-facets');
      const fc = data.facets || {};
      if (facetsBox) {
        facetsBox.innerHTML = FACETS.map(([val, label, key]) =>
          '<button type="button" class="cm-adm-pill' + (st.only === val ? ' is-active' : '') + '" data-cm-facet="' + esc(val) + '">' +
            esc(label) + '<span class="cm-adm-cnt">' + Number(fc[key] || 0) + '</span>' +
          '</button>'
        ).join('');
      }

      // Export link sync
      const exp = root.querySelector('#cm-adm-export');
      if (exp) {
        const eqs = new URLSearchParams();
        if (st.q) eqs.set('q', st.q);
        if (st.role) eqs.set('role', st.role);
        if (st.only) eqs.set('only', st.only);
        exp.href = '/api/v6/admin/players/export' + (eqs.toString() ? '?' + eqs.toString() : '');
      }

      // Reset filters button visibility
      const resetBtn = root.querySelector('#cm-adm-reset');
      if (resetBtn) {
        resetBtn.hidden = !(st.q || st.role || st.only || st.sort !== 'created_desc');
      }

      const rows = data.players || [];
      const total = Number(data.total || 0);
      const pageSize = Number(st.pageSize || 25);
      const totalPages = Math.max(1, Math.ceil(total / pageSize));
      if (st.page > totalPages && total > 0) {
        saveState({ page: totalPages });
        return refreshDirectory(root);
      }

      if (tbody) {
        if (!rows.length) {
          tbody.innerHTML = '<tr><td colspan="6" style="padding:26px;text-align:center;color:#8a9cb1">По выбранным фильтрам учётных записей не найдено.</td></tr>';
        } else {
          tbody.innerHTML = rows.map(p => {
            const mc = p.minecraftName || '';
            const headUrl = mc ? '/api/v6/skin/head/' + encodeURIComponent(mc) + '?size=32' : FALLBACK_HEAD;
            const srcTag = p.clientSource === 'launcher'
              ? '<span class="cm-adm-tag is-ok">Лаунчер' + (p.lastLauncherVersion ? ' v' + esc(p.lastLauncherVersion) : '') + '</span>'
              : p.clientSource === 'mod_only'
                ? '<span class="cm-adm-tag is-warn">Только мод</span>'
                : '<span class="cm-adm-tag">Не заходил</span>';
            const statusTags = [
              p.blocked ? '<span class="cm-adm-tag is-bad">Заблокирован</span>' : '<span class="cm-adm-tag is-ok">Активен</span>',
              p.watchlistActive ? '<span class="cm-adm-tag is-bad">Наблюдение (' + Number(p.watchlistFlags || 1) + ')</span>' : '',
              p.emailVerified ? '' : '<span class="cm-adm-tag is-warn">Почта не подтв.</span>',
              (p.exclusions && (p.exclusions.money || p.exclusions.activity || p.exclusions.registration))
                ? '<span class="cm-adm-tag">Искл. стат.</span>' : '',
            ].filter(Boolean).join(' ');

            return '<tr>' +
              '<td><div class="cm-adm-user-cell">' +
                '<img class="cm-adm-user-avatar" data-cm-head-fallback="1" src="' + esc(headUrl) + '" width="32" height="32" alt="">' +
                '<div class="cm-adm-user-main">' +
                  '<a class="cm-adm-user-link" href="#admin/players?player=' + encodeURIComponent(p.id) + '">' +
                    (p.online ? '<span class="cm-adm-dot-on" title="Онлайн на сервере"></span>' : '') +
                    esc(p.displayName || p.name) +
                  '</a>' +
                  '<span class="cm-adm-user-sub">@' + esc(p.name) + (p.email ? ' · ' + esc(p.email) : '') + '</span>' +
                '</div>' +
              '</div></td>' +
              '<td><div style="display:flex;flex-direction:column;gap:4px">' +
                '<strong>' + (mc ? esc(mc) : '<span style="color:#7c8fa4">Не привязан</span>') + '</strong>' +
                '<div>' + srcTag + '</div>' +
              '</div></td>' +
              '<td><div style="display:flex;flex-wrap:wrap;gap:4px">' +
                '<span class="cm-adm-tag is-role">' + esc(ROLE_RU[p.role] || p.role) + '</span>' +
                statusTags +
              '</div></td>' +
              '<td class="cm-adm-bal-col"><div><strong>' + Number(p.AR || 0).toLocaleString('ru-RU') + '</strong> <small style="color:#889ab0">AR</small></div>' +
                '<div style="color:#5ce6a2"><strong>' + Number(p.CM || 0).toLocaleString('ru-RU') + '</strong> <small>CM</small></div></td>' +
              '<td><div style="font-size:0.8rem">' + esc(fmtDate(p.lastLoginAt)) + '</div>' +
                '<div style="font-size:0.74rem;color:#7e90a5">Создан ' + esc(fmtDate(p.createdAt)) + '</div></td>' +
              '<td><div class="cm-adm-row-acts">' +
                '<a class="cm-adm-btn is-sm is-primary" href="#admin/players?player=' + encodeURIComponent(p.id) + '">Карточка</a>' +
                '<button type="button" class="cm-adm-btn is-sm" data-cm-quick-dos="' + esc(p.id) + '" data-tab="account">Учётка</button>' +
                '<button type="button" class="cm-adm-btn is-sm" data-cm-quick-dos="' + esc(p.id) + '" data-tab="grief">Гриф</button>' +
              '</div></td>' +
            '</tr>';
          }).join('');
        }
      }

      const from = total ? offset + 1 : 0;
      const to = Math.min(total, offset + rows.length);
      if (summary) {
        summary.textContent = `Показано ${from}–${to} из ${total}` + (data.allTotal && data.allTotal !== total ? ` (всего: ${data.allTotal})` : '');
      }
      const prev = root.querySelector('#cm-adm-prev');
      const next = root.querySelector('#cm-adm-next');
      const pageLbl = root.querySelector('#cm-adm-page-lbl');
      if (prev) prev.disabled = st.page <= 1;
      if (next) next.disabled = st.page >= totalPages;
      if (pageLbl) pageLbl.textContent = `Стр. ${st.page} / ${totalPages}`;
    } catch (err) {
      if (tbody) {
        tbody.innerHTML = '<tr><td colspan="6" style="padding:20px;color:#ff9c9c">Ошибка загрузки: ' + esc(err.message) + '</td></tr>';
      }
    }
  }

  function mountDirectory() {
    const active = isAdminPlayersListRoute() && window.CM6?.canAdmin?.();
    document.body.classList.toggle('cm-adm-dir-active', Boolean(active));
    if (!active) {
      document.getElementById('cm-adm-dir-root')?.remove();
      return;
    }
    const surface = document.querySelector('#view .v71-admin-surface');
    if (!surface) return;
    if (document.getElementById('cm-adm-dir-root')) return;

    const st = absorbUrlIntoState();
    const canAccounts = Boolean(window.CM6?.can?.('accounts.manage'));

    const root = document.createElement('section');
    root.id = 'cm-adm-dir-root';
    root.className = 'cm-adm-dir';
    root.setAttribute('aria-label', 'Каталог игроков и учётных записей');
    root.innerHTML =
      '<div class="cm-adm-dir-bar">' +
        '<div class="cm-adm-search-wrap">' +
          '<svg class="cm-adm-search-ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>' +
          '<input id="cm-adm-q" class="cm-adm-search-input" type="search" placeholder="Поиск: логин, ник MC, почта, UUID…" value="' + esc(st.q) + '" autocomplete="off">' +
          '<button type="button" id="cm-adm-q-clear" class="cm-adm-search-clear" aria-label="Очистить поиск"' + (st.q ? '' : ' hidden') + '>×</button>' +
        '</div>' +
        '<select id="cm-adm-role" class="cm-adm-sel" aria-label="Фильтр по роли">' +
          '<option value="">Все роли</option>' +
          Object.entries(ROLE_RU).map(([k, v]) => '<option value="' + k + '"' + (st.role === k ? ' selected' : '') + '>' + v + '</option>').join('') +
        '</select>' +
        '<select id="cm-adm-sort" class="cm-adm-sel" aria-label="Сортировка">' +
          [['created_desc', 'Онлайн и новые'], ['login_desc', 'Последний вход'], ['created_asc', 'Сначала старые'], ['name_asc', 'Логин А–Я'], ['mc_asc', 'Ник MC А–Я'], ['role_desc', 'По роли']].map(([k, v]) =>
            '<option value="' + k + '"' + (st.sort === k ? ' selected' : '') + '>' + v + '</option>'
          ).join('') +
        '</select>' +
        '<button type="button" id="cm-adm-reset" class="cm-adm-btn" hidden>Сбросить</button>' +
        (canAccounts ? '<button type="button" id="cm-adm-create-btn" class="cm-adm-btn is-primary">+ Создать учётку</button>' : '') +
        '<a id="cm-adm-export" class="cm-adm-btn" href="/api/v6/admin/players/export" target="_blank" rel="noopener">CSV</a>' +
      '</div>' +
      '<div id="cm-adm-facets" class="cm-adm-facets" role="toolbar" aria-label="Быстрые фильтры"></div>' +
      '<div class="cm-adm-tbl-card">' +
        '<div class="cm-adm-tbl-wrap">' +
          '<table class="cm-adm-tbl">' +
            '<thead><tr>' +
              '<th>Аккаунт</th><th>Minecraft · Клиент</th><th>Роль · Статус</th><th>Балансы</th><th>Активность</th><th>Управление</th>' +
            '</tr></thead>' +
            '<tbody id="cm-adm-tbody"><tr><td colspan="6" style="padding:20px;color:#8a9cb1">Загружаем…</td></tr></tbody>' +
          '</table>' +
        '</div>' +
        '<div class="cm-adm-foot">' +
          '<span id="cm-adm-summary">Загружаем…</span>' +
          '<div class="cm-adm-pager">' +
            '<select id="cm-adm-pagesize" class="cm-adm-sel" style="min-height:32px;font-size:0.8rem" aria-label="Строк на странице">' +
              [25, 50, 100].map(n => '<option value="' + n + '"' + (Number(st.pageSize) === n ? ' selected' : '') + '>' + n + ' / стр.</option>').join('') +
            '</select>' +
            '<button type="button" id="cm-adm-prev" class="cm-adm-btn is-sm">← Назад</button>' +
            '<span id="cm-adm-page-lbl">Стр. 1 / 1</span>' +
            '<button type="button" id="cm-adm-next" class="cm-adm-btn is-sm">Далее →</button>' +
          '</div>' +
        '</div>' +
      '</div>';

    const alertsStrip = surface.querySelector('#cm-players-alerts-strip');
    if (alertsStrip) alertsStrip.insertAdjacentElement('afterend', root);
    else surface.prepend(root);

    const qIn = root.querySelector('#cm-adm-q');
    const qClr = root.querySelector('#cm-adm-q-clear');
    qIn?.addEventListener('input', () => {
      const val = qIn.value.trim();
      if (qClr) qClr.hidden = !val;
      clearTimeout(searchDebounce);
      searchDebounce = setTimeout(() => {
        saveState({ q: val, page: 1 });
        refreshDirectory(root);
      }, 220);
    });
    qClr?.addEventListener('click', () => {
      if (qIn) qIn.value = '';
      qClr.hidden = true;
      saveState({ q: '', page: 1 });
      refreshDirectory(root);
      qIn?.focus();
    });
    root.querySelector('#cm-adm-role')?.addEventListener('change', ev => {
      saveState({ role: ev.currentTarget.value, page: 1 });
      refreshDirectory(root);
    });
    root.querySelector('#cm-adm-sort')?.addEventListener('change', ev => {
      saveState({ sort: ev.currentTarget.value, page: 1 });
      refreshDirectory(root);
    });
    root.querySelector('#cm-adm-pagesize')?.addEventListener('change', ev => {
      saveState({ pageSize: Number(ev.currentTarget.value || 25), page: 1 });
      refreshDirectory(root);
    });
    root.querySelector('#cm-adm-reset')?.addEventListener('click', () => {
      saveState({ q: '', role: '', only: '', sort: 'created_desc', page: 1 });
      if (qIn) qIn.value = '';
      if (qClr) qClr.hidden = true;
      const rSel = root.querySelector('#cm-adm-role'); if (rSel) rSel.value = '';
      const sSel = root.querySelector('#cm-adm-sort'); if (sSel) sSel.value = 'created_desc';
      refreshDirectory(root);
    });
    root.querySelector('#cm-adm-prev')?.addEventListener('click', () => {
      const cur = loadState();
      if (cur.page > 1) { saveState({ page: cur.page - 1 }); refreshDirectory(root); }
    });
    root.querySelector('#cm-adm-next')?.addEventListener('click', () => {
      const cur = loadState();
      saveState({ page: cur.page + 1 });
      refreshDirectory(root);
    });
    root.querySelector('#cm-adm-create-btn')?.addEventListener('click', () => openCreateAccountDialog(root));

    root.addEventListener('click', ev => {
      const facet = ev.target.closest?.('[data-cm-facet]');
      if (facet) {
        saveState({ only: facet.dataset.cmFacet || '', page: 1 });
        refreshDirectory(root);
        return;
      }
      const qd = ev.target.closest?.('[data-cm-quick-dos]');
      if (qd && window.CMPlayerDossier?.open) {
        window.CMPlayerDossier.open(qd.dataset.cmQuickDos, qd.dataset.tab || 'timeline');
      }
    });

    refreshDirectory(root);
  }

  /* =====================================================================
   * 2. CREATE PLAYER ACCOUNT MODAL (<dialog>)
   * ===================================================================== */
  function openCreateAccountDialog(dirRoot) {
    document.getElementById('cm-adm-create-dlg')?.remove();
    const dlg = document.createElement('dialog');
    dlg.id = 'cm-adm-create-dlg';
    dlg.className = 'cm-adm-dialog';
    dlg.innerHTML =
      '<div class="cm-modal-head"><h3>Создать учётную запись игрока</h3><button type="button" class="cm-adm-btn is-sm" data-close>Закрыть</button></div>' +
      '<form class="cm-modal-form" id="cm-adm-create-form">' +
        '<label class="cm-modal-field">Логин (3–32 символа: латиница, цифры, _)<input name="name" required minlength="3" maxlength="32" pattern="[A-Za-z0-9_]{3,32}" autocomplete="off"></label>' +
        '<label class="cm-modal-field">Электронная почта<input name="email" type="email" required autocomplete="off"></label>' +
        '<label class="cm-modal-field">Временный пароль сайта (от 10 символов)<input name="password" type="password" required minlength="10" maxlength="128" autocomplete="new-password"></label>' +
        '<label class="cm-modal-field">Причина создания (попадёт в аудит)<input name="reason" required minlength="3" maxlength="200" placeholder="Например: ручное восстановление по обращению"></label>' +
        '<label class="cmdos-chk-row"><input type="checkbox" name="confirmed" required> Подтверждаю создание новой учётной записи игрока</label>' +
        '<div id="cm-adm-create-msg" class="cmdos-status-line" role="status"></div>' +
        '<div class="cmdos-r127-row" style="justify-content:flex-end">' +
          '<button type="button" class="cm-adm-btn" data-close>Отмена</button>' +
          '<button type="submit" class="cm-adm-btn is-primary">Создать учётку</button>' +
        '</div>' +
      '</form>';
    document.body.appendChild(dlg);
    dlg.addEventListener('click', ev => { if (ev.target === dlg) dlg.close(); });
    dlg.querySelectorAll('[data-close]').forEach(b => b.addEventListener('click', () => dlg.close()));
    dlg.addEventListener('close', () => dlg.remove());

    dlg.querySelector('#cm-adm-create-form')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const form = ev.currentTarget;
      const btn = form.querySelector('button[type="submit"]');
      const msg = dlg.querySelector('#cm-adm-create-msg');
      const fd = new FormData(form);
      btn.disabled = true;
      msg.className = 'cmdos-status-line';
      msg.textContent = 'Создаём аккаунт…';
      try {
        const res = await apiJson('/api/v6/admin/accounts/manual', {
          method: 'POST',
          body: {
            name: String(fd.get('name') || '').trim(),
            email: String(fd.get('email') || '').trim(),
            password: String(fd.get('password') || ''),
            reason: String(fd.get('reason') || '').trim(),
            confirmed: fd.get('confirmed') === 'on',
          },
        });
        window.CM?.toast?.(res.message || 'Аккаунт создан.');
        dlg.close();
        if (dirRoot && dirRoot.isConnected) refreshDirectory(dirRoot);
      } catch (e) {
        msg.className = 'cmdos-status-line is-err';
        msg.textContent = e.message;
        btn.disabled = false;
      }
    });
    dlg.showModal();
  }

  /* =====================================================================
   * 3. GLOBAL CTRL+K QUICK SEARCH & COMMAND PALETTE (<dialog>)
   * ===================================================================== */
  let cmdkTimer = 0;
  let cmdkSel = 0;

  function openCmdK() {
    if (!window.CM6?.canAdmin?.()) return;
    const existing = document.getElementById('cm-admin-cmdk');
    if (existing) {
      if (!existing.open) existing.showModal();
      existing.querySelector('input')?.focus();
      return;
    }
    const dlg = document.createElement('dialog');
    dlg.id = 'cm-admin-cmdk';
    dlg.className = 'cm-adm-dialog';
    dlg.setAttribute('aria-label', 'Быстрый поиск по админке');
    dlg.innerHTML =
      '<div class="cm-cmdk-head">' +
        '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#7d90a5" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>' +
        '<input id="cm-cmdk-in" class="cm-cmdk-input" type="text" placeholder="Игрок, ник MC, тикет, апелляция или раздел админки…" autocomplete="off" spellcheck="false">' +
        '<button type="button" class="cm-cmdk-kbd" data-cmdk-close style="cursor:pointer">Esc</button>' +
      '</div>' +
      '<div id="cm-cmdk-results" class="cm-cmdk-body"></div>';
    document.body.appendChild(dlg);
    dlg.addEventListener('click', ev => { if (ev.target === dlg) dlg.close(); });
    dlg.addEventListener('close', () => dlg.remove());

    const input = dlg.querySelector('#cm-cmdk-in');
    const body = dlg.querySelector('#cm-cmdk-results');

    function highlight(idx) {
      const items = [...body.querySelectorAll('.cm-cmdk-item')];
      if (!items.length) return;
      cmdkSel = ((idx % items.length) + items.length) % items.length;
      items.forEach((el, i) => el.classList.toggle('is-selected', i === cmdkSel));
      items[cmdkSel]?.scrollIntoView({ block: 'nearest' });
    }

    async function runSearch(q) {
      const low = q.trim().toLowerCase();
      const matchedSections = ADMIN_SECTIONS.filter(([h, t, d]) => !low || t.toLowerCase().includes(low) || d.toLowerCase().includes(low) || h.includes(low));
      let data = { players: [], tickets: [], appeals: [] };
      try {
        data = await apiJson('/api/v6/admin/quick-search?q=' + encodeURIComponent(q.trim()));
      } catch (_) {}
      if (!dlg.isConnected) return;

      let html = '';
      if ((data.players || []).length) {
        html += '<div><div class="cm-cmdk-group-title">Игроки и учётки</div>' +
          data.players.map(p =>
            '<button type="button" class="cm-cmdk-item" data-jump="#admin/players?player=' + encodeURIComponent(p.id) + '">' +
              '<span><strong>' + esc(p.displayName || p.name) + '</strong> <small>@' + esc(p.name) + (p.minecraftName ? ' · MC: ' + esc(p.minecraftName) : '') + '</small></span>' +
              '<span class="cm-adm-tag' + (p.enabled ? ' is-role' : ' is-bad') + '">' + esc(p.enabled ? (ROLE_RU[p.role] || p.role) : 'Заблокирован') + '</span>' +
            '</button>'
          ).join('') + '</div>';
      }
      if ((data.appeals || []).length) {
        html += '<div><div class="cm-cmdk-group-title">Апелляции античита</div>' +
          data.appeals.map(a =>
            '<button type="button" class="cm-cmdk-item" data-jump="#admin/anticheat">' +
              '<span><strong>' + esc(a.code) + '</strong> <small>' + esc(a.playerName) + ' · ' + esc(a.checkCode) + '</small></span>' +
              '<span class="cm-adm-tag is-warn">' + esc(a.status) + '</span>' +
            '</button>'
          ).join('') + '</div>';
      }
      if ((data.tickets || []).length) {
        html += '<div><div class="cm-cmdk-group-title">Тикеты поддержки</div>' +
          data.tickets.map(t =>
            '<button type="button" class="cm-cmdk-item" data-jump="#admin/tickets">' +
              '<span><strong>' + esc(t.title) + '</strong> <small>' + esc(t.userName) + '</small></span>' +
              '<span class="cm-adm-tag">' + esc(t.status) + '</span>' +
            '</button>'
          ).join('') + '</div>';
      }
      if (matchedSections.length) {
        html += '<div><div class="cm-cmdk-group-title">Разделы админки</div>' +
          matchedSections.map(([href, title, desc]) =>
            '<button type="button" class="cm-cmdk-item" data-jump="' + esc(href) + '">' +
              '<span><strong>' + esc(title) + '</strong> <small>' + esc(desc) + '</small></span>' +
              '<small>Перейти →</small>' +
            '</button>'
          ).join('') + '</div>';
      }
      if (!html) html = '<p style="margin:12px;color:#8a9cb1;font-size:0.86rem">Ничего не найдено.</p>';
      body.innerHTML = html;
      highlight(0);
    }

    input.addEventListener('input', () => {
      clearTimeout(cmdkTimer);
      cmdkTimer = setTimeout(() => runSearch(input.value), 160);
    });
    dlg.querySelector('[data-cmdk-close]')?.addEventListener('click', () => dlg.close());
    input.addEventListener('keydown', ev => {
      if (ev.key === 'Escape') { ev.preventDefault(); dlg.close(); return; }
      if (ev.key === 'ArrowDown') { ev.preventDefault(); highlight(cmdkSel + 1); }
      else if (ev.key === 'ArrowUp') { ev.preventDefault(); highlight(cmdkSel - 1); }
      else if (ev.key === 'Enter') {
        const cur = body.querySelectorAll('.cm-cmdk-item')[cmdkSel];
        if (cur) { ev.preventDefault(); cur.click(); }
      }
    });
    body.addEventListener('click', ev => {
      const btn = ev.target.closest?.('[data-jump]');
      if (!btn) return;
      const target = btn.dataset.jump;
      dlg.close();
      if (target) location.hash = target;
    });

    dlg.showModal();
    input.focus();
    runSearch('');
  }

  function injectTopbarCmdK() {
    if (!isAdminRoute() || !window.CM6?.canAdmin?.()) return;
    // Wire existing admin topbar search trigger cleanly instead of duplicating a second bar
    const existingSearch = document.querySelector('.v71-admin-top [data-action="admin-search"], .v71-admin-top .v71-search-btn, .v71-admin-top button.search-trigger');
    if (existingSearch && existingSearch.dataset.cmR127Wired !== '1') {
      existingSearch.dataset.cmR127Wired = '1';
      existingSearch.addEventListener('click', ev => {
        ev.preventDefault();
        ev.stopImmediatePropagation();
        openCmdK();
      }, true);
      return;
    }
    if (existingSearch) return;
    // Fallback: only add button if no topbar search control exists at all
    const top = document.querySelector('.v71-admin-top');
    if (!top || top.querySelector('#cm-cmdk-trigger') || top.querySelector('kbd')) return;
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.id = 'cm-cmdk-trigger';
    btn.className = 'cm-cmdk-btn';
    btn.innerHTML = '<span>Быстрый поиск</span><span class="cm-cmdk-kbd">Ctrl+K</span>';
    btn.addEventListener('click', openCmdK);
    top.appendChild(btn);
  }

  window.CMAdminCmdK = { open: openCmdK };

  document.addEventListener('keydown', ev => {
    if ((ev.ctrlKey || ev.metaKey) && (ev.key === 'k' || ev.key === 'K' || ev.key === 'л' || ev.key === 'Л')) {
      if (isAdminRoute() && window.CM6?.canAdmin?.()) {
        ev.preventDefault();
        openCmdK();
      }
    }
  });

  let schedT = 0;
  function tick() {
    if (schedT) return;
    schedT = setTimeout(() => {
      schedT = 0;
      mountDirectory();
      injectTopbarCmdK();
    }, 90);
  }

  function boot() {
    const view = document.getElementById('view') || document.body;
    new MutationObserver(muts => {
      if (!isAdminRoute()) {
        document.body.classList.remove('cm-adm-dir-active');
        return;
      }
      for (const m of muts) {
        if (m.target?.closest?.('#cm-adm-dir-root,#cm-admin-cmdk,#cm-adm-create-dlg')) continue;
        tick();
        break;
      }
    }).observe(view, { childList: true, subtree: true });
    tick();
  }

  window.addEventListener('hashchange', tick);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
