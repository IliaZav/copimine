/* CopiMine Features Module: Promo Codes (CM only), Animated Wrapped 2026, 2-Click Launcher Link, Connected Launchers */
(function () {
  'use strict';

  const M = window.CM;
  const V = window.CMV4;
  const X = window.CM6;
  const W = window.CM5;
  if (!M || !M.renderers || !M.handlers) return;

  const E = s => M.esc ? M.esc(String(s ?? '')) : String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const fmtDate = ms => {
    if (!ms) return '—';
    try { return new Date(ms).toLocaleString('ru-RU', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }); }
    catch { return ''; }
  };

  function hashParams() {
    const raw = (location.hash || '').split('?')[1] || location.search.replace(/^\?/, '');
    return new URLSearchParams(raw);
  }

  async function fetchCsrfToken() {
    if (window.CMCsrf?.refresh) return window.CMCsrf.refresh();
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } });
      const d = r.ok ? await r.json() : {};
      const tok = d?.csrf || '';
      if (tok && window.CM6) window.CM6.csrf = tok;
      return tok;
    } catch { return ''; }
  }

  async function api(url, opts = {}, attempt = 0) {
    const method = (opts.method || 'GET').toUpperCase();
    const headers = { ...(opts.headers || {}) };
    if (method !== 'GET' && method !== 'HEAD') {
      headers['Content-Type'] = 'application/json';
      let csrf = X?.csrf || window.CM6?.csrf || window.CMCsrf?.get?.() || '';
      if (!csrf || attempt > 0) csrf = await fetchCsrfToken();
      if (csrf) headers['X-CSRF-Token'] = csrf;
    }
    const res = await fetch(url, {
      method,
      credentials: 'same-origin',
      cache: 'no-store',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    let data = {};
    try { data = await res.json(); } catch {}
    if (data?.csrf && window.CM6) window.CM6.csrf = data.csrf;
    if (!res.ok) {
      if (res.status === 403 && data?.error?.code === 'csrf' && attempt === 0) {
        if (window.CM6) window.CM6.csrf = '';
        return api(url, opts, 1);
      }
      const msg = data?.error?.message || data?.message || `Ошибка (${res.status})`;
      const err = new Error(msg);
      err.code = data?.error?.code || 'error';
      err.status = res.status;
      throw err;
    }
    return data;
  }

  /* =====================================================================
   * 1. PROMO CODES (CM only)
   * ===================================================================== */
  let myPromosCache = null;

  function promoFormMarkup(prefix = 'acc') {
    return `<form class="cm-promo-form" data-cm-promo-form="${prefix}">
      <input type="text" name="code" placeholder="WELCOME-CM" maxlength="32" autocomplete="off" spellcheck="false" required aria-label="Промокод">
      <button type="submit" class="btn primary">Активировать</button>
    </form>
    <div class="cm-promo-msg" data-cm-promo-msg="${prefix}" role="status" aria-live="polite"></div>`;
  }

  async function refreshMyPromos() {
    if (!M.me()) return;
    try {
      const res = await api('/api/v7/promos/my');
      myPromosCache = res.redemptions || [];
      const host = document.getElementById('cm-promo-history');
      if (host) host.innerHTML = renderMyPromosList();
    } catch {}
  }

  function renderMyPromosList() {
    if (!myPromosCache) return '<p class="hint">Загружаем историю…</p>';
    if (!myPromosCache.length) return '<p class="hint">Активированных кодов пока нет.</p>';
    return `<div class="cm-promo-history-list">${myPromosCache.map(r =>
      `<div class="cm-promo-row"><div><code>${E(r.code)}</code><small class="hint" style="display:block">${fmtDate(r.redeemedAt)}</small></div><strong>+${E(r.rewardCm)} CM</strong></div>`
    ).join('')}</div>`;
  }

  function renderPromoAccountView() {
    if (!M.me()) return M.renderers.auth('login');
    const linked = !!(M.me().gameUUID || M.me().minecraftUuid || X?.sessionUser?.minecraftUuid);
    const tabs = typeof M.accountTabs === 'function' ? M.accountTabs('promos') : '';
    setTimeout(refreshMyPromos, 0);
    return `<div class="page-head"><div><h1>Промокоды CM</h1><p>Личные коды. Ввод — только в корзине.</p></div>${M.link('В кабинет', '#account', 'arrow-left', 'ghost')}</div>
    ${tabs}
    <div class="cm-promo-panel">
      <section class="cm-promo-hero">
                <h2>Активировать код</h2>
        <p>${linked ? 'Сумма сразу попадёт на баланс CM. Баланс АР не затрагивается.' : 'Сначала привяжи ник Minecraft, чтобы начислить CM на твой счёт.'}</p>
        ${linked ? promoFormMarkup('acc') : `<div class="mt"><a class="btn primary" href="#account/link">Привязать Minecraft →</a></div>`}
      </section>
      <section class="panel">
        <h3>Мои активации</h3>
        <div id="cm-promo-history" class="mt12">${renderMyPromosList()}</div>
      </section>
    </div>`;
  }

  document.addEventListener('submit', async ev => {
    const form = ev.target.closest('[data-cm-promo-form]');
    if (!form) return;
    ev.preventDefault();
    const prefix = form.getAttribute('data-cm-promo-form');
    const msg = document.querySelector(`[data-cm-promo-msg="${prefix}"]`);
    const btn = form.querySelector('button[type="submit"]');
    const input = form.querySelector('input[name="code"]');
    const code = (input?.value || '').trim().toUpperCase();
    if (!code) return;
    if (btn) btn.disabled = true;
    if (msg) { msg.className = 'cm-promo-msg'; msg.textContent = 'Проверяем…'; }
    try {
      const r = await api('/api/v7/promos/redeem', { method: 'POST', body: { code } });
      if (msg) { msg.className = 'cm-promo-msg is-ok'; msg.textContent = r.message || `Начислено +${r.rewardCm} CM`; }
      if (input) input.value = '';
      if (M.me() && typeof r.balanceAfter === 'number') M.me().CM = r.balanceAfter;
      M.toast?.(r.message || `+${r.rewardCm} CM`);
      refreshMyPromos();
    } catch (e) {
      if (msg) { msg.className = 'cm-promo-msg is-err'; msg.textContent = e.message; }
    } finally {
      if (btn) btn.disabled = false;
    }
  });

  function enhanceAccountAndDonate(page, tab) {
    if (page === 'donate') {
      const host = document.querySelector('.donation-layout');
      if (host && !document.querySelector('[data-cm-promo-box]')) {
        const box = document.createElement('section');
        box.className = 'cm-promo-inline';
        box.setAttribute('data-cm-promo-box', '1');
        box.innerHTML = M.me()
          ? `<h3>Промокод на CM</h3><p>Промокоды вводятся в корзине.</p>${promoFormMarkup('donate')}`
          : `<h3>Промокод на CM</h3><p>Войди в аккаунт, чтобы активировать код.</p><a class="btn ghost small" href="#auth/login">Войти</a>`;
        host.parentNode?.insertBefore(box, host);
      }
    }
    if (page === 'account' && (!tab || tab === 'overview') && M.me()) {
      const target = document.querySelector('.v71-account-content, .account-columns, main#view .page-head + *');
      if (target && !document.querySelector('[data-cm-wrapped-teaser]')) {
        const bar = document.createElement('div');
        bar.className = 'cm-wrapped-teaser';
        bar.setAttribute('data-cm-wrapped-teaser', '1');
        bar.innerHTML = `<div><strong>Итоги 2026</strong><small>Статистика за год.</small></div><div class="row" style="gap:8px;flex-wrap:wrap"><a class="btn ghost small" href="#wrapped">Открыть итоги →</a></div>`;
        target.parentNode?.insertBefore(bar, target);
      }
    }
    if (page === 'settings' && M.me()) {
      const host = document.querySelector('.v71-settings-content, .settings-content');
      if (host && (tab === 'security' || tab === 'sessions' || !tab) && !document.getElementById('cm-launcher-sessions-box')) {
        const box = document.createElement('section');
        box.id = 'cm-launcher-sessions-box';
        box.className = 'panel mt';
        box.innerHTML = `<div class="panel-head"><div><h3>Подключённые лаунчеры</h3><p class="hint">Устройства с входом по этому аккаунту.</p></div><a class="btn ghost small" href="#launcher-link">Подключить</a></div><div id="cm-launcher-sessions-list" class="mt12"><p class="hint">Загружаем…</p></div>`;
        host.appendChild(box);
        loadLauncherSessions();
      }
    }
  }

  async function loadLauncherSessions() {
    const list = document.getElementById('cm-launcher-sessions-list');
    if (!list) return;
    try {
      const r = await api('/api/v1/launcher/sessions');
      const rows = r.sessions || [];
      if (!rows.length) {
        list.innerHTML = '<p class="hint">Подключённых лаунчеров нет.</p>';
        return;
      }
      list.innerHTML = rows.map(s =>
        `<div class="cm-launcher-session-row"><div><strong>${E(s.deviceName)}</strong><small class="hint" style="display:block">${E(s.osName)} · ${fmtDate(s.lastUsedAt)}</small></div><button type="button" class="btn ghost small" data-cm-revoke-launcher="${E(s.id)}">Отключить</button></div>`
      ).join('');
    } catch {
      list.innerHTML = '<p class="hint">Не удалось загрузить список.</p>';
    }
  }

  document.addEventListener('click', async ev => {
    const revokeBtn = ev.target.closest('[data-cm-revoke-launcher]');
    if (!revokeBtn) return;
    const id = revokeBtn.getAttribute('data-cm-revoke-launcher');
    revokeBtn.disabled = true;
    try {
      await api(`/api/v1/launcher/sessions/${encodeURIComponent(id)}`, { method: 'DELETE' });
      M.toast?.('Лаунчер отключён.');
      loadLauncherSessions();
    } catch (e) {
      M.toast?.(e.message, true);
      revokeBtn.disabled = false;
    }
  });

  const prevAccount = M.renderers.account;
  M.renderers.account = function (tab) {
    if (tab === 'promos') return renderPromoAccountView();
    return prevAccount(tab);
  };
  M.renderers.promos = () => renderPromoAccountView();

  /* =====================================================================
   * 2. ANIMATED YEAR IN REVIEW (Wrapped 2026)
   * ===================================================================== */
  const CRESTS = {
    rift_veteran: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 17.5 3 6V3h3l11.5 11.5"/><path d="M13 19l6-6"/><path d="M16 16l4 4"/><path d="M19 21l2-2"/></svg>',
    artist: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-3.1-3.1a2 2 0 0 0-2.8 0L6 21"/></svg>',
    builder: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><path d="m3.3 7 8.7 5 8.7-5"/><path d="M12 22V12"/></svg>',
    trader: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M14.8 9A2 2 0 0 0 13 8h-2a2 2 0 0 0 0 4h2a2 2 0 0 1 0 4h-2a2 2 0 0 1-1.8-1"/><path d="M12 6v2m0 8v2"/></svg>',
    night_owl: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/></svg>',
    regular: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg>',
    explorer: '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76"/></svg>',
  };

  let wrappedState = { year: 2026, slide: 0, data: null, error: '', loading: false, paused: false, timer: 0 };

  function clearStoryTimer() {
    if (wrappedState.timer) { clearTimeout(wrappedState.timer); wrappedState.timer = 0; }
  }

  function scheduleStoryNext() {
    clearStoryTimer();
    if (wrappedState.paused || M.UI?.page !== 'wrapped' || !wrappedState.data) return;
    if (wrappedState.slide >= 5) return;
    wrappedState.timer = setTimeout(() => {
      if (wrappedState.paused || M.UI?.page !== 'wrapped') return;
      wrappedState.slide = Math.min(5, wrappedState.slide + 1);
      paintWrapped();
    }, 7000);
  }

  function animateCounters(root) {
    if (!root) return;
    const reduce = !!window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
    root.querySelectorAll('[data-count-to]').forEach(el => {
      const target = Number(el.getAttribute('data-count-to') || 0);
      const dec = Number(el.getAttribute('data-count-dec') || 0);
      const suf = el.getAttribute('data-count-suf') || '';
      if (!Number.isFinite(target) || target === 0 || reduce) {
        el.textContent = (dec ? target.toFixed(dec) : Math.round(target).toLocaleString('ru-RU')) + suf;
        return;
      }
      const start = performance.now();
      const dur = 720;
      const tick = now => {
        const t = Math.min(1, (now - start) / dur);
        const eased = 1 - Math.pow(1 - t, 3);
        const v = target * eased;
        el.textContent = (dec ? v.toFixed(dec) : Math.round(v).toLocaleString('ru-RU')) + suf;
        if (t < 1) requestAnimationFrame(tick);
      };
      requestAnimationFrame(tick);
    });
  }

  function countSpan(val, dec = 0, suf = '') {
    return `<span data-count-to="${E(val)}" data-count-dec="${dec}" data-count-suf="${E(suf)}">0${E(suf)}</span>`;
  }

  function hourChartHtml(hist) {
    const arr = Array.isArray(hist) && hist.length === 24 ? hist : new Array(24).fill(0);
    const max = Math.max(1, ...arr);
    const any = arr.some(v => v > 0);
    if (!any) return '<p class="hint">Данных по часам входов пока мало.</p>';
    return `<div class="cm-wrapped-hours" aria-label="Активность по часам (МСК)">${arr.map((v, h) => {
      const pct = Math.max(4, Math.round((v / max) * 100));
      return `<span class="cm-wrapped-hbar" title="${String(h).padStart(2, '0')}:00 — ${v}" style="height:${pct}%;animation-delay:${(h * 18)}ms"></span>`;
    }).join('')}</div><div class="cm-wrapped-hlabels"><span>00:00</span><span>06:00</span><span>12:00</span><span>18:00</span><span>23:00</span></div>`;
  }

  function paintWrapped() {
    const box = document.getElementById('cm-wrapped-body');
    const shell = document.querySelector('.cm-wrapped-shell');
    if (shell) shell.classList.toggle('is-paused', wrappedState.paused);
    if (!box || !wrappedState.data) return;
    box.innerHTML = renderWrappedSlides();
    animateCounters(box);
    scheduleStoryNext();
  }

  function renderWrappedSlides() {
    const d = wrappedState.data;
    const arch = d.archetype || { id: 'explorer', title: 'Игрок', desc: '' };
    const crest = CRESTS[arch.id] || CRESTS.explorer;
    const g = d.game || {};
    const srv = d.server;

    const slides = [
      `<div class="cm-wrapped-card">
        <div>
          <div class="cm-wrapped-crest">${crest}</div>
          <span class="cm-wrapped-kicker">Итоги ${d.year}</span>
          <h1>${E(d.displayName)}</h1>
          <p class="muted" style="font-size:15.5px;line-height:1.6">Профиль года: <strong style="color:#f4faf7">${E(arch.title)}</strong> — ${E(arch.desc)}</p>
        </div>
        <div class="cm-wrapped-stat"><strong>${E(d.year)}</strong><small>${d.linked ? 'Эти цифры доступны только твоему аккаунту.' : 'Привяжи Minecraft в кабинете, чтобы подтянуть игровую статистику.'}</small></div>
      </div>`,

      `<div class="cm-wrapped-card">
        <div>
          <span class="cm-wrapped-kicker">Время на сервере</span>
          <div class="cm-wrapped-big">${countSpan(d.activity.joins)} <span style="font-size:24px;font-weight:600;color:#9eb3b8">входов</span></div>
          <p class="muted mt12">На сервере: <strong>${countSpan(d.activity.playtimeHours, 1, ' ч')}</strong></p>
        </div>
        <div>
          ${hourChartHtml(d.activity.hourHistogram)}
          <div class="cm-wrapped-grid mt12">
            <div class="cm-wrapped-stat"><strong>${countSpan(d.activity.commands)}</strong><small>команд</small></div>
            <div class="cm-wrapped-stat"><strong>${d.activity.topDay ? E(d.activity.topDay) : '—'}</strong><small>самый активный день</small></div>
            <div class="cm-wrapped-stat"><strong>${d.activity.topHour !== null ? E(String(d.activity.topHour).padStart(2, '0') + ':00') : '—'}</strong><small>пик входов (МСК)</small></div>
          </div>
        </div>
      </div>`,

      `<div class="cm-wrapped-card">
        <div>
          <span class="cm-wrapped-kicker">Мир и сражения</span>
          <h2>${d.hasGameCollector ? 'Статистика из игры' : 'Сбор счётчиков включён'}</h2>
          <p class="muted">${d.hasGameCollector ? 'Счётчики обновляются автоматически раз в 2 минуты. Без чата, координат и инвентаря.' : 'Серверный сборщик R6 запущен. Цифры обновятся при следующем входе в игру.'}</p>
        </div>
        <div class="cm-wrapped-grid">
          <div class="cm-wrapped-stat"><strong>${countSpan(g.blocksMined || 0)}</strong><small>блоков добыто</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.blocksPlaced || 0)}</strong><small>блоков поставлено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.distanceKm || 0, 1, ' км')}</strong><small>пройдено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.mobsKilled || 0)}</strong><small>мобов побеждено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.itemsCrafted || 0)}</strong><small>предметов скрафчено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.deaths || 0)}</strong><small>смертей</small></div>
        </div>
      </div>`,

      `<div class="cm-wrapped-card">
        <div>
          <span class="cm-wrapped-kicker">Экономика и бонусы</span>
          <div class="cm-wrapped-big">${countSpan(d.economy.purchases)} <span style="font-size:24px;font-weight:600;color:#9eb3b8">покупок</span></div>
          <p class="muted mt12">Операции в банке АР и бонусные промокоды CM.</p>
        </div>
        <div class="cm-wrapped-grid">
          <div class="cm-wrapped-stat"><strong>${countSpan(d.economy.arReceived)}</strong><small>АР получено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(d.economy.arTransferred)}</strong><small>АР переведено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(d.economy.promosCm, 0, ' CM')}</strong><small>по промокодам (${E(d.economy.promosUsed)})</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(d.economy.eventRewards)}</strong><small>наград за события</small></div>
        </div>
      </div>`,

      `<div class="cm-wrapped-card">
        <div>
          <span class="cm-wrapped-kicker">Фото и выборы</span>
          <h2>Участие в жизни сервера</h2>
          <p class="muted">Картины на карте и голосования.</p>
        </div>
        <div class="cm-wrapped-grid">
          <div class="cm-wrapped-stat"><strong>${countSpan(d.photos.uploaded)}</strong><small>фотокарт загружено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(d.photos.approved)}</strong><small>одобрено</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(d.community.votesCast)}</strong><small>голосований</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(g.fishCaught || 0)}</strong><small>рыбы поймано</small></div>
        </div>
      </div>`,

      `<div class="cm-wrapped-card">
        <div>
          <span class="cm-wrapped-kicker">Сводка сервера (обезличенно)</span>
          <h2>CopiMine · ${E(d.year)}</h2>
          <p class="muted">${srv ? 'Только общие суммы без ников и UUID.' : 'Общие суммы появятся, когда за год соберётся активность от 3 игроков.'}</p>
        </div>
        ${srv ? `<div class="cm-wrapped-grid">
          <div class="cm-wrapped-stat"><strong>${countSpan(srv.activePlayers)}</strong><small>игроков</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(srv.totalJoins)}</strong><small>входов</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(srv.totalBlocksMined || 0)}</strong><small>блоков добыто</small></div>
          <div class="cm-wrapped-stat"><strong>${countSpan(srv.totalDistanceKm || 0, 1, ' км')}</strong><small>всего пройдено</small></div>
        </div>` : ''}
        <div class="row" style="gap:10px;flex-wrap:wrap">
          <button type="button" class="btn primary" data-wrapped-copy>Скопировать текстом</button>
          <a class="btn ghost" href="#account/promos">Промокоды CM</a>
          <a class="btn ghost" href="#home">На главную</a>
        </div>
      </div>`,
    ];

    const cur = Math.max(0, Math.min(slides.length - 1, wrappedState.slide));
    wrappedState.slide = cur;
    return `<div class="cm-wrapped-progress">${slides.map((_, i) => `<button type="button" class="cm-wrapped-bar ${i < cur ? 'is-done' : i === cur ? 'is-active' : ''}" data-wrapped-go="${i}" aria-label="Слайд ${i + 1}"></button>`).join('')}</div>
      ${slides[cur]}
      <div class="cm-wrapped-nav">
        <button type="button" class="btn ghost" data-wrapped-go="${cur - 1}" ${cur === 0 ? 'disabled' : ''}>← Назад</button>
        <div class="cm-wrapped-controls">
          <button type="button" class="btn ghost small" data-wrapped-pause>${wrappedState.paused ? 'Продолжить' : 'Пауза'}</button>
          <span class="hint">${cur + 1} / ${slides.length}</span>
        </div>
        <button type="button" class="btn primary" data-wrapped-go="${cur + 1}" ${cur === slides.length - 1 ? 'disabled' : ''}>Дальше →</button>
      </div>`;
  }

  async function loadWrapped() {
    if (!M.me()) return;
    wrappedState.loading = true;
    wrappedState.error = '';
    try {
      const y = Number(hashParams().get('year') || 2026);
      wrappedState.year = (y >= 2024 && y <= 2035) ? y : 2026;
      wrappedState.data = await api(`/api/v7/wrapped/${wrappedState.year}`);
    } catch (e) {
      wrappedState.error = e.message;
    } finally {
      wrappedState.loading = false;
      const box = document.getElementById('cm-wrapped-body');
      if (box) {
        if (wrappedState.error) box.innerHTML = `<section class="panel"><p role="alert">${E(wrappedState.error)}</p></section>`;
        else paintWrapped();
      }
    }
  }

  M.renderers.wrapped = () => {
    clearStoryTimer();
    if (!M.me()) {
      return `<section class="cm-wrapped-shell"><div class="cm-wrapped-card"><div><span class="cm-wrapped-kicker">Итоги года</span><h1>Твой 2026 на CopiMine</h1><p class="muted" style="font-size:15px;line-height:1.6">Войди в аккаунт, чтобы увидеть свою статистику за год. </p></div><div><a class="btn primary" href="#auth/login">Войти →</a></div></div></section>`;
    }
    setTimeout(loadWrapped, 0);
    return `<section class="cm-wrapped-shell ${wrappedState.paused ? 'is-paused' : ''}">
      <div class="cm-wrapped-top"><a class="btn ghost small" href="#account">← В кабинет</a><span class="cm-wrapped-privacy">Видишь только ты</span></div>
      <div id="cm-wrapped-body">${wrappedState.data && !wrappedState.loading ? renderWrappedSlides() : '<div class="cm-wrapped-card"><div><span class="cm-wrapped-kicker">Загрузка</span><h2>Собираем 2026 год…</h2><p class="muted">Загружаем статистику.</p></div></div>'}</div>
    </section>`;
  };

  document.addEventListener('click', ev => {
    const go = ev.target.closest('[data-wrapped-go]');
    if (go && !go.disabled) {
      wrappedState.slide = Number(go.getAttribute('data-wrapped-go'));
      paintWrapped();
      return;
    }
    if (ev.target.closest('[data-wrapped-pause]')) {
      wrappedState.paused = !wrappedState.paused;
      paintWrapped();
      return;
    }
    if (ev.target.closest('[data-wrapped-copy]') && wrappedState.data) {
      const d = wrappedState.data;
      const g = d.game || {};
      const text = [
        `CopiMine — Итоги ${d.year} (${d.displayName})`,
        `Профиль года: ${d.archetype?.title || ''}`,
        `Входов: ${d.activity.joins}, времени: ${d.activity.playtimeHours} ч`,
        `Блоков добыто: ${g.blocksMined || 0}, поставлено: ${g.blocksPlaced || 0}, пройдено: ${g.distanceKm || 0} км`,
        `Мобов побеждено: ${g.mobsKilled || 0}, смертей: ${g.deaths || 0}`,
        `Покупок: ${d.economy.purchases}, фотокарт: ${d.photos.uploaded}, промокоды CM: ${d.economy.promosCm}`,
      ].join('\n');
      navigator.clipboard?.writeText(text).then(() => M.toast?.('Скопировано в буфер обмена.')).catch(() => M.toast?.('Не удалось скопировать.', true));
    }
  });

  document.addEventListener('keydown', ev => {
    if (M.UI?.page !== 'wrapped' || !wrappedState.data) return;
    if (ev.key === 'ArrowRight' && wrappedState.slide < 5) { wrappedState.slide++; paintWrapped(); }
    else if (ev.key === 'ArrowLeft' && wrappedState.slide > 0) { wrappedState.slide--; paintWrapped(); }
    else if (ev.key === ' ' && ev.target === document.body) { ev.preventDefault(); wrappedState.paused = !wrappedState.paused; paintWrapped(); }
  });

  /* =====================================================================
   * 3. SEAMLESS 1-CLICK LAUNCHER LOGIN (RFC 8252 Loopback + PKCE S256 — ZERO CODES!)
   * ===================================================================== */
  let launcherState = { oauth: null, code: '', info: null, error: '', done: '', busy: false };

  function currentLauncherReturn() {
    if (launcherState.oauth) {
      const q = new URLSearchParams({
        port: String(launcherState.oauth.port),
        state: launcherState.oauth.state,
        cc: launcherState.oauth.cc,
      });
      if (launcherState.oauth.device) q.set('device', launcherState.oauth.device);
      if (launcherState.oauth.os) q.set('os', launcherState.oauth.os);
      return `launcher-link?${q.toString()}`;
    }
    return launcherState.code ? `launcher-link?code=${encodeURIComponent(launcherState.code)}` : 'launcher-link';
  }

  function renderLauncherBody() {
    const me = M.me();
    const o = launcherState.oauth;
    const avatar = me?.gameUUID || me?.minecraftUuid
      ? `/api/v6/skin/${encodeURIComponent(me.gameUUID || me.minecraftUuid)}/avatar`
      : '/assets/px-20261222/head-player.png';

    // Primary zero-code 1-click loopback flow!
    if (o) {
      if (!me) {
        return `<div class="cm-launcher-card">
          <h1>Вход в лаунчер</h1>
          <p class="muted">Войди в аккаунт на сайте, чтобы подключить лаунчер.</p>
          <div class="cm-launcher-actions mt">
            <button type="button" class="btn primary wide" data-cm-launcher-login>Войти</button>
            <a class="btn ghost wide" href="#auth/register" data-cm-launcher-register>Регистрация</a>
          </div>
        </div>`;
      }
      if (launcherState.done === 'denied') {
        return `<div class="cm-launcher-card">
          <h1>Вход отменён</h1>
          <p class="muted">Лаунчер не подключён.</p>
          <div class="cm-launcher-actions mt"><a class="btn ghost wide" href="#home">На главную</a></div>
        </div>`;
      }
      const mcName = me.minecraftName || me.gameName || '';
      return `<div class="cm-launcher-card">
        <h1>Вход в лаунчер</h1>
        ${launcherState.error ? `<p role="alert" style="color:#f59c94;margin-top:12px">${E(launcherState.error)}</p>` : ''}
        <div class="cm-launcher-meta" style="align-items:center">
          <div style="display:flex;align-items:center;gap:12px">
            <img src="${avatar}" alt="" width="40" height="40" style="image-rendering:pixelated;border:2px solid #0b0f11;flex-shrink:0">
            <div>
              <strong style="display:block;font-size:15px">${E(me.displayName || me.name)}</strong>
              <span style="font-size:12px;color:#9ab0aa">${mcName ? 'Minecraft: ' + E(mcName) : 'Профиль Minecraft не привязан'}</span>
            </div>
          </div>
          <div><span>Устройство</span><strong>${E(o.device || 'CopiMine Launcher')} · ${E(o.os || 'Desktop')}</strong></div>
        </div>
        <div class="cm-launcher-actions">
          <button type="button" class="btn primary wide" data-cm-oauth-confirm ${launcherState.busy ? 'disabled' : ''}>${launcherState.busy ? 'Подключаем…' : `Войти как ${E(me.name)}`}</button>
          <button type="button" class="btn ghost wide" data-cm-oauth-cancel ${launcherState.busy ? 'disabled' : ''}>Отменить</button>
        </div>
        <p class="hint mt12">Отключить устройство можно в Настройках → Безопасность.</p>
      </div>`;
    }

    // Legacy code flow (only if a legacy launcher explicitly opened ?code=XXXX-XXXX)
    if (launcherState.code) {
      if (!me) {
        return `<div class="cm-launcher-card">
                    <h1>Вход в лаунчер</h1>
          <p class="muted">Войди в свой аккаунт на сайте, чтобы подключить лаунчер.</p>
          <div class="cm-launcher-actions mt">
            <button type="button" class="btn primary wide" data-cm-launcher-login>Войти на сайт</button>
            <a class="btn ghost wide" href="#auth/register" data-cm-launcher-register>Создать аккаунт</a>
          </div>
        </div>`;
      }
      if (launcherState.done === 'approved') {
        return `<div class="cm-launcher-card">
          <span class="kicker" style="color:#7ff0c8">Готово</span>
          <h1>Лаунчер подключён</h1>
          <p class="muted">Аккаунт <strong>${E(me.name)}</strong> привязан. Вкладку можно закрыть.</p>
          <div class="cm-launcher-actions mt"><a class="btn primary wide" href="#settings/security">Устройства</a><a class="btn ghost wide" href="#home">На главную</a></div>
        </div>`;
      }
      if (launcherState.done === 'denied') {
        return `<div class="cm-launcher-card">
          <span class="kicker">Отклонено</span>
          <h1>Вход отклонён</h1>
          <p class="muted">Запрос для этого устройства не подтверждён.</p>
          <div class="cm-launcher-actions mt"><a class="btn ghost wide" href="#home">На главную</a></div>
        </div>`;
      }
      if (launcherState.info) {
        const i = launcherState.info;
        const acct = i.account || {};
        return `<div class="cm-launcher-card">
          <span class="kicker">Подтверждение входа</span>
          <h1>Войти в лаунчер?</h1>
          <div class="cm-launcher-meta">
            <div><span>Устройство</span><strong>${E(i.deviceName)} · ${E(i.osName)}</strong></div>
            <div><span>Аккаунт</span><strong>${E(acct.login || me.name)}</strong></div>
            <div><span>Minecraft</span><strong>${acct.linked ? E(acct.mcName) : 'не привязан'}</strong></div>
          </div>
          <div class="cm-launcher-actions">
            <button type="button" class="btn primary wide" data-cm-launcher-act="approve">Войти как ${E(acct.login || me.name)}</button>
            <button type="button" class="btn ghost wide" data-cm-launcher-act="deny">Отклонить</button>
          </div>
        </div>`;
      }
    }

    // Opened manually without launcher URL
    return `<div class="cm-launcher-card">
      <h1>Вход в лаунчер</h1>
      <p class="muted">Открой вход из лаунчера CopiMine.</p>
      ${launcherState.error ? `<p role="alert" style="color:#f59c94;margin-top:12px">${E(launcherState.error)}</p>` : ''}
      <div class="cm-launcher-actions mt">
        <a class="btn primary wide" href="#download/launcher">Скачать лаунчер</a>
        <a class="btn ghost wide" href="#settings/security">Устройства</a>
      </div>
      <details style="margin-top:18px;text-align:left">
        <summary class="hint" style="cursor:pointer">Вход по коду</summary>
        <form class="cm-promo-form" data-cm-launcher-lookup style="margin-top:10px">
          <input type="text" name="code" placeholder="XXXX-XXXX" maxlength="12" value="${E(launcherState.code)}" required autocomplete="off">
          <button type="submit" class="btn ghost">Проверить</button>
        </form>
      </details>
    </div>`;
  }

  async function fetchLauncherCode(code) {
    launcherState.code = code.toUpperCase();
    launcherState.error = '';
    launcherState.info = null;
    launcherState.done = '';
    const box = document.getElementById('cm-launcher-body');
    try { launcherState.info = await api(`/api/v1/launcher/device/info?code=${encodeURIComponent(code)}`); }
    catch (e) { launcherState.error = e.message; }
    if (box) box.innerHTML = renderLauncherBody();
  }

  const attemptedActivations=new Set();
  M.renderers['launcher-link'] = () => {
    const p = hashParams();
    const portNum = Number(p.get('port') || 0);
    const st = String(p.get('state') || '').trim();
    const cc = String(p.get('cc') || '').trim();
    const mode = String(p.get('mode') || '').trim().toLowerCase();
    launcherState.error = '';
    launcherState.done = '';
    launcherState.info = null;
    launcherState.busy = false;
    if (portNum >= 1024 && portNum <= 65535 && /^[A-Za-z0-9_-]{12,128}$/.test(st) && /^[A-Za-z0-9_-]{43,128}$/.test(cc)) {
      launcherState.oauth = {
        port: portNum,
        state: st,
        cc,
        activation: /^[0-9a-f]{32}$/.test(String(p.get('activation')||'')) ? String(p.get('activation')) : '',
        device: String(p.get('device') || 'CopiMine Launcher').slice(0, 64),
        os: String(p.get('os') || 'Windows').slice(0, 40),
      };
      launcherState.code = '';
      const token=launcherState.oauth.activation;
      if(M.me()&&token&&!attemptedActivations.has(token)){attemptedActivations.add(token);setTimeout(()=>document.querySelector('[data-cm-oauth-confirm]')?.click(),150);}
      if (!M.me() && mode === 'register') {
        const ret = currentLauncherReturn();
        if (M.state) M.state.authReturn = ret;
        try { sessionStorage.setItem('cm_auth_return', ret); } catch {}
        setTimeout(() => M.navTo('auth/register'), 0);
      }
    } else {
      launcherState.oauth = null;
      const code = (p.get('code') || '').trim().toUpperCase();
      launcherState.code = code;
      if (M.me() && code) setTimeout(() => fetchLauncherCode(code), 0);
    }
    return `<section class="cm-launcher-shell" id="cm-launcher-body">${renderLauncherBody()}</section>`;
  };

  document.addEventListener('submit', ev => {
    const form = ev.target.closest('[data-cm-launcher-lookup]');
    if (!form) return;
    ev.preventDefault();
    const code = (form.querySelector('input[name="code"]')?.value || '').trim().toUpperCase();
    if (code) fetchLauncherCode(code);
  });

  document.addEventListener('click', async ev => {
    if (ev.target.closest('[data-cm-launcher-login], [data-cm-launcher-register]')) {
      const ret = currentLauncherReturn();
      if (M.state) M.state.authReturn = ret;
      try { sessionStorage.setItem('cm_auth_return', ret); } catch {}
      if (!ev.target.closest('[data-cm-launcher-register]')) M.navTo('auth/login');
      return;
    }
    if (ev.target.closest('[data-cm-oauth-confirm]') && launcherState.oauth && !launcherState.busy) {
      const o = launcherState.oauth;
      launcherState.busy = true;
      launcherState.error = '';
      const box = document.getElementById('cm-launcher-body');
      if (box) box.innerHTML = renderLauncherBody();
      try {
        const res = await api('/api/v1/launcher/oauth/authorize', {
          method: 'POST',
          body: { port: o.port, state: o.state, codeChallenge: o.cc, deviceName: o.device, osName: o.os, ...(o.activation?{activation:o.activation}:{}) },
        });
        if (!res.redirectUrl || !res.redirectUrl.startsWith(`http://127.0.0.1:${o.port}/cb?`)) {
          throw new Error('Некорректный адрес возврата лаунчера.');
        }
        window.location.assign(res.redirectUrl);
      } catch (e) {
        launcherState.busy = false;
        launcherState.error = e.message || 'Не удалось подключить лаунчер.';
        if(o.activation)o.activation='';
        if (box) box.innerHTML = renderLauncherBody();
      }
      return;
    }
    if (ev.target.closest('[data-cm-oauth-cancel]') && launcherState.oauth) {
      const o = launcherState.oauth;
      launcherState.done = 'denied';
      const box = document.getElementById('cm-launcher-body');
      if (box) box.innerHTML = renderLauncherBody();
      // Tell local listener to abort quietly (ignore network errors if user already closed launcher)
      try { fetch(`http://127.0.0.1:${o.port}/cb?cancel=1&state=${encodeURIComponent(o.state)}`, { mode: 'no-cors' }).catch(() => {}); } catch {}
      return;
    }
    const actBtn = ev.target.closest('[data-cm-launcher-act]');
    if (!actBtn || !launcherState.info) return;
    const action = actBtn.getAttribute('data-cm-launcher-act');
    actBtn.disabled = true;
    try {
      await api(`/api/v1/launcher/device/${action}`, { method: 'POST', body: { code: launcherState.info.code } });
      launcherState.done = action === 'approve' ? 'approved' : 'denied';
      const box = document.getElementById('cm-launcher-body');
      if (box) box.innerHTML = renderLauncherBody();
    } catch (e) {
      launcherState.error = e.message;
      launcherState.info = null;
      const box = document.getElementById('cm-launcher-body');
      if (box) box.innerHTML = renderLauncherBody();
    }
  });

  /* =====================================================================
   * 4. ADMIN -> ПРОМОКОДЫ (CM only)
   * ===================================================================== */
  let adminPromosState = null;

  async function loadAdminPromos() {
    const host = document.getElementById('cm-admin-promos-host');
    if (!host) return;
    try {
      adminPromosState = await api('/api/v6/admin/promos');
      host.innerHTML = renderAdminPromosTable();
    } catch (e) {
      host.innerHTML = `<p role="alert">${E(e.message)}</p>`;
    }
  }

  function renderAdminPromosTable() {
    if (!adminPromosState) return '<p class="hint">Загружаем…</p>';
    const rows = adminPromosState.promos || [];
    const reds = adminPromosState.redemptions || [];
    return `<table class="cm-promo-admin-table">
      <thead><tr><th>Код</th><th>Награда</th><th>Активации</th><th>Статус</th><th>Метка</th><th></th></tr></thead>
      <tbody>${rows.map(p => `<tr>
        <td><code>${E(p.code)}</code>${p.isSecret ? ' <small class="hint">(скрыт)</small>' : ''}</td>
        <td><strong>+${E(p.rewardCm)} CM</strong></td>
        <td>${E(p.usedCount)} / ${E(p.maxUses)}</td>
        <td>${M.pill(p.enabled ? (p.usedCount >= p.maxUses ? 'Исчерпан' : 'Активен') : 'Выкл', p.enabled && p.usedCount < p.maxUses ? 'green' : '')}</td>
        <td><small>${E(p.note || '—')}</small></td>
        <td><div class="row" style="gap:6px"><button type="button" class="btn ghost small" data-cm-promo-toggle="${E(p.id)}">${p.enabled ? 'Выключить' : 'Включить'}</button>${p.usedCount === 0 ? `<button type="button" class="btn ghost small" data-cm-promo-del="${E(p.id)}">Удалить</button>` : ''}</div></td>
      </tr>`).join('')}</tbody>
    </table>
    <h3 class="mt" style="margin-top:22px">Последние активации (${reds.length})</h3>
    ${reds.length ? `<table class="cm-promo-admin-table mt12"><thead><tr><th>Код</th><th>Аккаунт</th><th>Игрок</th><th>Сумма</th><th>Время</th></tr></thead><tbody>${reds.slice(0, 25).map(r => `<tr><td><code>${E(r.code)}</code></td><td>${E(r.userName)}</td><td>${E(r.playerName)}</td><td>+${E(r.rewardCm)} CM</td><td><small>${fmtDate(r.redeemedAt)}</small></td></tr>`).join('')}</tbody></table>` : '<p class="hint mt12">Активаций пока нет.</p>'}`;
  }

  if (W?.adminExtensions) {
    W.adminExtensions.promos = () => {
      setTimeout(loadAdminPromos, 0);
      return `<section class="panel">
        <div class="panel-head"><div><h2>Промокоды CM</h2><p class="hint mt12">Бонусы CM и скрытые скидки для корзины.</p></div></div>
        <form data-cm-admin-promo-create class="mt">
          <div class="cm-promo-admin-grid">
            <label class="field">Код<input name="code" placeholder="WINTER-2026" maxlength="32" required></label>
            <label class="field">Награда, CM<input name="rewardCm" type="number" min="1" max="50000" value="100" required></label>
            <label class="field">Лимит активаций<input name="maxUses" type="number" min="1" max="100000" value="10" required></label>
            <label class="field">Заметка<input name="note" placeholder="Повод или место" maxlength="160"></label>
          </div>
          <label class="toggle mt12" style="display:inline-flex;align-items:center;gap:8px;cursor:pointer"><input type="checkbox" name="isSecret"><span>Скрытый код</span></label>
          <div class="actions mt12"><button type="submit" class="btn primary">Выпустить</button></div>
        </form>
      </section>
      <section class="panel mt">
        <div class="panel-head"><h3>Все коды</h3><button type="button" class="btn ghost small" data-cm-promo-refresh>Обновить</button></div>
        <div id="cm-admin-promos-host" class="mt12">${renderAdminPromosTable()}</div>
      </section>`;
    };
  }

  document.addEventListener('submit', async ev => {
    const form = ev.target.closest('[data-cm-admin-promo-create]');
    if (!form) return;
    ev.preventDefault();
    const fd = new FormData(form);
    const btn = form.querySelector('button[type="submit"]');
    if (btn) btn.disabled = true;
    try {
      await api('/api/v6/admin/promos', {
        method: 'POST',
        body: {
          code: String(fd.get('code') || '').trim().toUpperCase(),
          rewardCm: Number(fd.get('rewardCm') || 0),
          maxUses: Number(fd.get('maxUses') || 1),
          note: String(fd.get('note') || '').trim(),
          isSecret: !!fd.get('isSecret'),
        },
      });
      form.reset();
      M.toast?.('Промокод выпущен.');
      loadAdminPromos();
    } catch (e) { M.toast?.(e.message, true); }
    finally { if (btn) btn.disabled = false; }
  });

  document.addEventListener('click', async ev => {
    if (ev.target.closest('[data-cm-promo-refresh]')) return loadAdminPromos();
    const tgl = ev.target.closest('[data-cm-promo-toggle]');
    if (tgl) {
      tgl.disabled = true;
      try { await api(`/api/v6/admin/promos/${encodeURIComponent(tgl.getAttribute('data-cm-promo-toggle'))}/toggle`, { method: 'POST', body: {} }); loadAdminPromos(); }
      catch (e) { M.toast?.(e.message, true); tgl.disabled = false; }
      return;
    }
    const del = ev.target.closest('[data-cm-promo-del]');
    if (del) {
      if (!confirm('Удалить неиспользованный промокод?')) return;
      del.disabled = true;
      try { await api(`/api/v6/admin/promos/${encodeURIComponent(del.getAttribute('data-cm-promo-del'))}`, { method: 'DELETE' }); loadAdminPromos(); }
      catch (e) { M.toast?.(e.message, true); del.disabled = false; }
    }
  });

  /* Subtle non-obvious footer seasonal hint */
  function attachSubtleEgg() {
    const host = document.querySelector('.cm74-footer-bottom');
    if (!host || document.getElementById('cm-egg-spark')) return;
    const btn = document.createElement('button');
    btn.id = 'cm-egg-spark';
    btn.type = 'button';
    btn.className = 'cm-egg-spark';
    btn.title = '…';
    btn.setAttribute('aria-label', 'Примечание');
    btn.textContent = '·';
    btn.addEventListener('click', () => {
      const id = window.CMHoliday?.resolveTheme?.()?.id;
      const hints = {
        newyear: 'У HTTP есть код 418. А под ёлкой прячут слово года.',
        winter: 'Где-то за порогом /418 остывает чай.',
        cosmo: '1961 год помнят не только звёзды.',
        halloween: 'В октябре и код 418 звучит жутковато.',
      };
      M.toast?.(hints[id] || 'HTTP 418 не варит кофе.');
    });
    host.appendChild(btn);
  }

  /* Admin Styling Theme Gallery live preview swatches */
  function attachThemeGallery() {
    const form = document.getElementById('cm-styling-form');
    if (!form || form.querySelector('.cm-theme-gallery')) return;
    const sel = form.querySelector('select[name="seasonMode"]');
    if (!sel) return;
    const SWATCH = [
      ['auto', 'Авто (МСК)', '#4ad6a8'],
      ['winter', 'Зима', '#f4f9ff'],
      ['newyear', 'Новый год', '#fff0b8'],
      ['valentine', '14 Февраля', '#ff6692'],
      ['spring', 'Весна', '#ffa6cd'],
      ['sakura', 'Сакура', '#ffc2dc'],
      ['april1', '1 Апреля', '#9bff52'],
      ['cosmo', 'День космоса', '#70b8ff'],
      ['earthday', 'День Земли', '#6be37f'],
      ['summer', 'Лето', '#3cb971'],
      ['solstice', 'Солнцестояние', '#ffe26e'],
      ['meteors', 'Персеиды', '#8ac4ff'],
      ['autumn', 'Осень', '#f59b2d'],
      ['autumn_eq', 'Равноденствие', '#ffd76a'],
      ['halloween', 'Хэллоуин', '#ff7a18'],
      ['minecraft_day', 'День Minecraft', '#54e6ff'],
      ['off', 'Выкл', '#6c7980'],
    ];
    const wrap = document.createElement('div');
    wrap.innerHTML = `<span class="hint" style="display:block;margin-top:4px">Быстрый предпросмотр темы:</span><div class="cm-theme-gallery">${SWATCH.map(([id, label, color]) => `<button type="button" class="cm-theme-swatch ${sel.value === id ? 'is-selected' : ''}" data-cm-swatch="${id}" style="--sw:${color}"><span class="cm-theme-dot"></span><span>${label}</span></button>`).join('')}</div>`;
    sel.closest('.styling-select-row')?.parentNode?.insertBefore(wrap, sel.closest('.styling-select-row'));
    wrap.addEventListener('click', ev => {
      const b = ev.target.closest('[data-cm-swatch]');
      if (!b) return;
      sel.value = b.getAttribute('data-cm-swatch');
      wrap.querySelectorAll('.cm-theme-swatch').forEach(x => x.classList.toggle('is-selected', x === b));
      sel.dispatchEvent(new Event('change', { bubbles: true }));
    });
  }

  if (V?.after) {
    V.after.push((page, tab) => {
      if (page === 'wrapped') document.title = 'Итоги года 2026 · CopiMine';
      else if (page === 'launcher-link') document.title = 'Вход в лаунчер · CopiMine';
      else if (page === 'promos' || (page === 'account' && tab === 'promos')) document.title = 'Промокоды CM · CopiMine';
      else clearStoryTimer();
      setTimeout(() => {
        enhanceAccountAndDonate(page, tab);
        attachSubtleEgg();
        if (page === 'admin' && tab === 'styling') attachThemeGallery();
      }, 30);
    });
  }
})();
