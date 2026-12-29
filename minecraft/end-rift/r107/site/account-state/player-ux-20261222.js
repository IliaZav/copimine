/* CopiMine Visual Player Journey, CM Shop & AR Transfers UX (2026-12-22) */
(function () {
  'use strict';

  const MC = '/assets/mc-pack';
  const ICON = {
    play: MC + '/blocks/grass_block_side.png',
    shop: MC + '/items/emerald.png',
    ar: MC + '/items/diamond.png',
    orders: MC + '/items/bundle.png',
    promo: MC + '/items/name_tag.png',
    mapart: MC + '/items/painting.png',
    map: MC + '/items/filled_map.png',
    elections: MC + '/items/bell.png',
    support: MC + '/items/writable_book.png',
    settings: MC + '/items/compass_16.png',
    pin: MC + '/items/gold_ingot.png',
    link: MC + '/items/ender_pearl.png',
  };

  const state = {
    fetchedAt: 0,
    userId: null,
    sessionKnown: false,
    linkKnown: false,
    pinKnown: false,
    pinSet: false,
    minecraftLinked: false,
    arBalance: null,
    cmBalance: null,
    loadingMeta: false,
    ordersFilter: 'ALL',
    lastDeepLinkHash: '',
  };

  function isBlackSite() {
    return !document.getElementById('app') && !!document.querySelector('header.site-header');
  }

  function currentHash() {
    return String(location.hash || '#home');
  }

  function currentPage() {
    const raw = currentHash().replace(/^#\/?/, '').split('?')[0];
    return raw || 'home';
  }

  function copyText(text, btn) {
    const val = String(text || '');
    const done = () => {
      if (!btn) return;
      const old = btn.textContent;
      btn.textContent = 'Скопировано!';
      setTimeout(() => { btn.textContent = old; }, 1400);
    };
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(val).then(done).catch(done);
    } else {
      const ta = document.createElement('textarea');
      ta.value = val;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); } catch (_) {}
      ta.remove();
      done();
    }
  }

  async function fetchCsrfToken() {
    if (window.CM6 && window.CM6.csrf) return window.CM6.csrf;
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
      if (r.ok) {
        const d = await r.json();
        if (d && d.csrf) return d.csrf;
      }
    } catch (_) {}
    const m = document.cookie.match(/(?:^|;\s*)(?:cm_csrf|csrf)=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }

  async function apiGet(path) {
    try {
      const r = await fetch(path, { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } });
      if (!r.ok) return null;
      return await r.json();
    } catch (_) { return null; }
  }

  function resetMeta() {
    state.userId = null;
    state.sessionKnown = false;
    state.linkKnown = false;
    state.minecraftLinked = false;
    state.pinKnown = false;
    state.pinSet = false;
    state.arBalance = null;
    state.cmBalance = null;
  }
  function visibleUserId() {
    // Used only to invalidate the cache; never authorizes or confirms linkage.
    return window.CMAccountLink?.state?.()?.user?.id ?? window.CMReview?.user?.id ?? window.CM?.me?.()?.id ?? null;
  }
  let requestedVisibleUserId = null;
  let metaGeneration = 0;
  async function fetchMeta(force) {
    if (isBlackSite()) return state;
    const visibleId = visibleUserId();
    const identityChanged = visibleId !== requestedVisibleUserId;
    if (state.loadingMeta && !identityChanged && !force) return state;
    if (!force && !identityChanged && Date.now() - state.fetchedAt < 15000 && state.fetchedAt > 0) return state;
    requestedVisibleUserId = visibleId;
    const generation = ++metaGeneration;
    state.loadingMeta = true;
    resetMeta();
    try {
      const sess = await apiGet('/api/v6/session');
      if (generation !== metaGeneration || visibleId !== visibleUserId()) return state;
      if (!sess || !Object.prototype.hasOwnProperty.call(sess, 'user')) return state;
      state.sessionKnown = true;
      if (!sess.user?.id) return state;
      state.userId = sess.user.id;
      const u = sess.user;
      // Only a successful authenticated session can supply the link status.
      // Missing data and contradictory fields are not evidence of an unlinked account.
      const uuid = String(u.minecraftUuid || u.gameUUID || '');
      if (u.gameLinkVerified === true) {
        state.linkKnown = true;
        state.minecraftLinked = true;
      } else if (u.gameLinkVerified === false && !uuid) {
        state.linkKnown = true;
      }
      const pinData = await apiGet('/api/v7/bank/pin');
      if (generation !== metaGeneration || visibleId !== visibleUserId()) return state;
      if (state.minecraftLinked && pinData?.minecraft === true && typeof pinData.pin === 'boolean') {
        state.pinKnown = true;
        state.pinSet = pinData.pin;
      }
      if (state.minecraftLinked) {
        const ordersData = await apiGet('/api/v7/shop/orders');
        if (generation !== metaGeneration || visibleId !== visibleUserId()) return state;
        if (ordersData) {
          const ar = ordersData.balance, cm = ordersData.cmBalance;
          state.arBalance = ar != null && Number.isFinite(Number(ar)) ? Number(ar) : null;
          state.cmBalance = cm != null && Number.isFinite(Number(cm)) ? Number(cm) : null;
        }
      }
    } finally {
      if (generation === metaGeneration) {
        state.loadingMeta = false;
        state.fetchedAt = Date.now();
      }
    }
    return state;
  }

  function imgFallbackHandler(ev) {
    const el = ev.target;
    if (!el || el.tagName !== 'IMG') return;
    const src = el.getAttribute('src') || '';
    if (el.dataset.cmuxFb === '2') return;
    const m = src.match(/(?:materials|items|minecraft\/item|minecraft\/block)\/([a-z0-9_]+)\.png/i);
    if (!m) return;
    const name = m[1].toLowerCase();
    if (!el.dataset.cmuxFb) {
      el.dataset.cmuxFb = '1';
      el.src = MC + '/items/' + (name === 'compass' ? 'compass_16' : name === 'clock' ? 'clock_00' : name) + '.png';
    } else if (el.dataset.cmuxFb === '1') {
      el.dataset.cmuxFb = '2';
      el.src = MC + '/blocks/' + name + '.png';
    }
  }

  function tileHtml(href, iconSrc, title, sub, cls, action) {
    const attrs = action
      ? 'type="button" data-action="' + action + '"'
      : 'href="' + href + '"';
    const tag = action ? 'button' : 'a';
    return (
      '<' + tag + ' class="cmux-hub-tile ' + (cls || '') + '" ' + attrs + '>' +
      '<img src="' + iconSrc + '" width="34" height="34" alt="" loading="lazy">' +
      '<strong>' + title + '</strong>' +
      '<span>' + sub + '</span>' +
      '</' + tag + '>'
    );
  }

  function mountHomeHub() {
    if (currentPage() !== 'home') return;
    const hero = document.querySelector('#view .hero, main .hero');
    if (!hero || document.getElementById('cmux-home-hub') || document.querySelector('#view .intro-rail, #view .v71-mechanics')) return;
    const wrap = document.createElement('section');
    wrap.id = 'cmux-home-hub';
    wrap.className = 'cmux-hub-wrap';
    wrap.setAttribute('aria-label', 'Быстрые разделы сервера');
    wrap.innerHTML =
      '<div class="cmux-hub-head">' +
        '<h2><img class="cm-mc-icon" src="' + ICON.settings + '" width="22" height="22" alt=""> Куда пойти</h2>' +
        '<span class="cmux-hub-note">Разделы</span>' +
      '</div>' +
      '<div class="cmux-hub-grid">' +
        tileHtml('/play', ICON.play, 'Как зайти', 'Мод и IP', 'is-em') +
        tileHtml('#shop', ICON.shop, 'Магазин', 'AR и CM', 'is-em') +
        tileHtml('#account/transfers', ICON.ar, 'Переводы', 'Игрокам АР') +
        tileHtml('#mapart', ICON.mapart, 'Фотокарты', 'Свои картины') +
        tileHtml('#map', ICON.map, 'Карта мира', '3 измерения') +
        tileHtml('#account/elections', ICON.elections, 'Выборы', 'Голос и казна') +
      '</div>';
    hero.insertAdjacentElement('afterend', wrap);
  }

  function mountAccountHub() {
    const pg = currentPage();
    const existing = document.getElementById('cmux-account-hub');
    if (pg !== 'account' && pg !== 'account/overview' && pg !== 'account/profile') { existing?.remove(); return; }
    // Show an onboarding call to action only for a confirmed incomplete state.
    // Completed or still-unavailable states do not need a persistent banner.
    if (!state.userId || !state.linkKnown || (state.minecraftLinked && (!state.pinKnown || state.pinSet))) { existing?.remove(); return; }
    const cover = document.querySelector('#view .v71-account-cover');
    if (!cover) return;
    const tabs = document.querySelector('#view .v71-tabs, #view .tabs');
    const anchor = tabs || cover;
    const sig = [state.pinKnown ? 1 : 0, state.minecraftLinked ? 1 : 0, state.pinSet ? 1 : 0].join(':');
    if (existing && existing.dataset.sig === sig) return;
    if (existing) existing.remove();

    const step2Done = state.minecraftLinked;
    const step3Done = state.minecraftLinked && state.pinSet;
    const wrap = document.createElement('section');
    wrap.id = 'cmux-account-hub';
    wrap.className = 'cmux-account-hub';
    wrap.dataset.sig = sig;
    wrap.innerHTML = '<div class="cmux-steps" aria-label="Статус подготовки аккаунта">' +
        '<div class="cmux-step is-done">' +
          '<span class="cmux-step-num">✓</span>' +
          '<div class="cmux-step-body"><strong>1. Аккаунт на сайте</strong><small>Вход выполнен</small></div>' +
        '</div>' +
        '<div class="cmux-step ' + (step2Done ? 'is-done' : 'is-todo') + '">' +
          '<span class="cmux-step-num">' + (step2Done ? '✓' : '2') + '</span>' +
          '<div class="cmux-step-body"><strong>2. Ник Minecraft</strong><small>' + (step2Done ? 'Профиль привязан' : 'Нужен для AR, CM и магазина') + '</small></div>' +
          (step2Done ? '' : '<button type="button" class="cmux-step-cta" data-action="v7-game-link">Привязать</button>') +
        '</div>' +
        '<div class="cmux-step ' + (step3Done ? 'is-done' : 'is-todo') + '">' +
          '<span class="cmux-step-num">' + (step3Done ? '✓' : '3') + '</span>' +
          '<div class="cmux-step-body"><strong>3. Банковский PIN</strong><small>' + (step3Done ? 'Готов к переводам и покупкам' : (step2Done ? 'Задай PIN из 4–8 цифр' : 'Сначала привяжи ник')) + '</small></div>' +
          (step3Done
            ? '<button type="button" class="cmux-step-cta is-ghost" data-cmux-pin="1">Сменить</button>'
            : (step2Done ? '<button type="button" class="cmux-step-cta" data-cmux-pin="0">Задать PIN</button>' : '')) +
        '</div>' +
      '</div>';
    anchor.insertAdjacentElement('afterend', wrap);
  }

  function applyShopDeepLink() {
    const h = currentHash();
    if (!h.startsWith('#shop')) return;
    if (h === state.lastDeepLinkHash) return;
    const qi = h.indexOf('?');
    if (qi === -1) return;
    const params = new URLSearchParams(h.slice(qi + 1));
    const cur = (params.get('currency') || '').toUpperCase();
    if (cur === 'CM' || cur === 'AR' || cur === 'ALL') {
      const btn = document.querySelector('#currency-nav button[data-value="' + cur + '"]');
      if (btn) {
        state.lastDeepLinkHash = h;
        if (!btn.classList.contains('active')) btn.click();
      }
    }
  }

  function updateCurrencyTabCounts() {
    const nav = document.getElementById('currency-nav');
    if (!nav) return;
    const cat = (window.CM6_CATALOG_SOURCE || []);
    if (!cat.length) return;
    const enabled = cat.filter(p => p && p.enabled && (p.visibility || 'public') === 'public');
    const counts = {
      ALL: enabled.length,
      AR: enabled.filter(p => p.currency === 'AR').length,
      CM: enabled.filter(p => p.currency === 'CM').length,
    };
    const labels = { ALL: 'Все', AR: 'За AR', CM: 'За CM' };
    nav.querySelectorAll('button[data-value]').forEach(btn => {
      const v = btn.dataset.value;
      if (labels[v]) {
        const want = labels[v] + ' (' + counts[v] + ')';
        if (btn.textContent !== want) btn.textContent = want;
      }
    });
  }

  function mountShopWalletStrip() {
    if (currentPage() !== 'shop') return;
    const tools = document.querySelector('#view .shop-tools');
    if (!tools) return;
    updateCurrencyTabCounts();
    applyShopDeepLink();
    const sig = [state.pinKnown ? 1 : 0, state.minecraftLinked ? 1 : 0, state.pinSet ? 1 : 0, state.arBalance, state.cmBalance].join(':');
    const existing = document.getElementById('cmux-shop-wallet');
    if (existing && existing.dataset.sig === sig) return;
    if (existing) existing.remove();

    const strip = document.createElement('div');
    strip.id = 'cmux-shop-wallet';
    strip.className = 'cmux-wallet-strip';
    strip.dataset.sig = sig;
    if (state.minecraftLinked) {
      const ar = state.arBalance != null ? state.arBalance.toLocaleString('ru-RU') : '—';
      const cm = state.cmBalance != null ? state.cmBalance.toLocaleString('ru-RU') : '—';
      strip.innerHTML =
        '<div class="cmux-wallet-balances">' +
          '<span class="cmux-bal-pill is-ar"><img class="cm-mc-icon" src="' + ICON.ar + '" width="20" height="20" alt=""> AR: <strong>' + ar + '</strong></span>' +
          '<span class="cmux-bal-pill"><img class="cm-mc-icon" src="' + ICON.shop + '" width="20" height="20" alt=""> CM: <strong>' + cm + '</strong></span>' +
          (state.pinKnown && !state.pinSet
            ? '<button type="button" class="cmux-bal-pill is-pin-missing" data-cmux-pin="0"><img class="cm-mc-icon" src="' + ICON.pin + '" width="18" height="18" alt=""> Задай PIN для покупок</button>'
            : '') +
        '</div>' +
        '<div class="cmux-wallet-actions">' +
          '<a class="cmux-mini-btn" href="#account/transfers">Перевести АР</a>' +
          '<a class="cmux-mini-btn is-warn" href="#account/promos">Промокод</a>' +
          '<a class="cmux-mini-btn is-primary" href="#account/orders">Мои покупки</a>' +
        '</div>';
    } else if (state.userId && state.linkKnown && !state.minecraftLinked) {
      strip.innerHTML =
        '<div class="cmux-wallet-balances">' +
          '<span class="cmux-cm-tag">Привяжи Minecraft, чтобы покупать за AR и CM</span>' +
        '</div>' +
        '<div class="cmux-wallet-actions">' +
          '<button type="button" class="cmux-mini-btn is-primary" data-action="v7-game-link">Привязать ник</button>' +
          '<a class="cmux-mini-btn is-warn" href="#account/promos">Промокод CM</a>' +
        '</div>';
    } else {
      strip.innerHTML =
        '<div class="cmux-wallet-balances">' +
          '<span class="cmux-cm-tag">Покупки за АР и CM открыты. Пополнение временно отключено.</span>' +
        '</div>' +
        '<div class="cmux-wallet-actions">' +
          '<a class="cmux-mini-btn" href="/play">Как зайти</a>' +
        '</div>';
    }
    tools.insertAdjacentElement('beforebegin', strip);
  }

  function mountTransferPinWarn() {
    if (!currentHash().startsWith('#account/transfers')) return;
    const layout = document.querySelector('#view .v71-transfer-layout');
    if (!layout) return;
    const existing = document.getElementById('cmux-pin-warn');
    if (state.minecraftLinked && state.pinKnown && !state.pinSet) {
      if (existing) return;
      const box = document.createElement('div');
      box.id = 'cmux-pin-warn';
      box.className = 'cmux-pin-warn';
      box.innerHTML =
        '<div><strong>Сначала задай банковский PIN</strong><small>Он нужен для подтверждения переводов АР и покупок в магазине.</small></div>' +
        '<button type="button" class="cmux-mini-btn is-warn" data-cmux-pin="0">Задать PIN</button>';
      layout.insertAdjacentElement('beforebegin', box);
    } else if (existing) {
      existing.remove();
    }
  }

  function mountOrdersFilter() {
    if (!currentHash().startsWith('#account/orders')) return;
    const container = document.querySelector('#view .v71-account-content .panel, #view .v71-account-content');
    if (!container) return;
    const rows = Array.from(container.querySelectorAll('.list-row'));
    let bar = document.getElementById('cmux-orders-bar');
    if (!rows.length) {
      if (bar) bar.remove();
      return;
    }
    let arCount = 0, cmCount = 0, pendingCount = 0;
    rows.forEach(row => {
      const txt = row.textContent || '';
      const isCm = /\bCM\b/.test(txt);
      const isAr = /\b(?:AR|АР)\b/.test(txt);
      const cur = isCm && !isAr ? 'CM' : 'AR';
      row.dataset.cmuxCur = cur;
      if (cur === 'CM') cmCount++; else arCount++;
      if (/Ожидает выдачи|CLAIM_PENDING|UNCLAIMED|pending/i.test(txt)) pendingCount++;
      if (!row.querySelector('.cmux-cur-badge')) {
        const strong = row.querySelector('strong');
        if (strong) {
          const b = document.createElement('span');
          b.className = 'cmux-cur-badge ' + (cur === 'CM' ? 'is-cm' : 'is-ar');
          b.textContent = cur;
          strong.appendChild(b);
        }
      }
      const show = state.ordersFilter === 'ALL' || state.ordersFilter === cur;
      row.style.display = show ? '' : 'none';
    });
    if (!bar) {
      bar = document.createElement('div');
      bar.id = 'cmux-orders-bar';
      bar.className = 'cmux-orders-bar';
      container.insertBefore(bar, container.firstChild);
    }
    bar.innerHTML =
      '<div class="cmux-orders-tabs" role="tablist" aria-label="Фильтр покупок по валюте">' +
        '<button type="button" class="cmux-orders-tab ' + (state.ordersFilter === 'ALL' ? 'active' : '') + '" data-cmux-order-filter="ALL">Все (' + rows.length + ')</button>' +
        '<button type="button" class="cmux-orders-tab ' + (state.ordersFilter === 'AR' ? 'active' : '') + '" data-cmux-order-filter="AR">AR (' + arCount + ')</button>' +
        '<button type="button" class="cmux-orders-tab ' + (state.ordersFilter === 'CM' ? 'active' : '') + '" data-cmux-order-filter="CM">CM (' + cmCount + ')</button>' +
      '</div>' +
      (pendingCount > 0
        ? '<button type="button" class="cmux-mini-btn is-primary" data-cmux-copy="/cmshop">Выдача: /cmshop</button>'
        : '<a class="cmux-mini-btn" href="#shop">В магазин</a>');
  }

  function mountFaqJump() {
    if (currentPage() !== 'faq') return;
    const head = document.querySelector('#view .page-head');
    if (!head || document.getElementById('cmux-faq-jump') || document.querySelector('#view .v9-faq')) return;
    const strip = document.createElement('nav');
    strip.id = 'cmux-faq-jump';
    strip.className = 'cmux-faq-jump';
    strip.setAttribute('aria-label', 'Быстрые переходы из FAQ');
    strip.innerHTML =
      '<a class="cmux-mini-btn is-primary" href="/play">Как зайти</a>' +
      '<a class="cmux-mini-btn" href="#shop?currency=CM">Магазин за CM</a>' +
      '<a class="cmux-mini-btn" href="#account/transfers">Переводы АР</a>' +
      '<a class="cmux-mini-btn" href="#account/promos">Промокоды</a>' +
      '<a class="cmux-mini-btn" href="#mapart">Фотокарты</a>' +
      '<a class="cmux-mini-btn" href="#account/support">Поддержка</a>';
    head.insertAdjacentElement('afterend', strip);
  }

  function mountBlackPlayLinks() {
    if (!isBlackSite()) return;
    if (!location.pathname.startsWith('/play')) return;
    const main = document.querySelector('main');
    if (!main || document.getElementById('cmux-play-links')) return;
    const sec = document.createElement('section');
    sec.id = 'cmux-play-links';
    sec.className = 'cmux-play-section';
    sec.innerHTML =
      '<h2>Что делать после входа на сервер</h2>' +
      '<div class="cmux-play-grid">' +
        tileHtml('/#shop', ICON.shop, 'Магазин', 'AR и CM', 'is-em') +
        tileHtml('/#account/transfers', ICON.ar, 'Переводы', 'Игрокам АР') +
        tileHtml('/#account/promos', ICON.promo, 'Промокоды', 'Мои коды', 'is-warn') +
        tileHtml('/#mapart', ICON.mapart, 'Фотокарты', 'Свои картины') +
        tileHtml('/#map', ICON.map, 'Карта мира', '3 измерения') +
      '</div>';
    main.appendChild(sec);
  }

  function openPinModal(hasPin, onDone) {
    document.getElementById('cmux-pin-modal')?.remove();
    const wrap = document.createElement('div');
    wrap.id = 'cmux-pin-modal';
    wrap.className = 'cmux-modal-backdrop';
    wrap.setAttribute('role', 'dialog');
    wrap.setAttribute('aria-modal', 'true');
    wrap.innerHTML =
      '<div class="cmux-modal-card">' +
        '<div class="cmux-modal-head">' +
          '<h3>' + (hasPin ? 'Сменить банковский PIN' : 'Задать банковский PIN') + '</h3>' +
          '<button type="button" class="cmux-modal-close" data-cmux-close="1" aria-label="Закрыть">×</button>' +
        '</div>' +
        '<p style="font-size:12px;color:#b7c8c2;margin:0 0 12px">PIN из 4–8 цифр защищает переводы АР и покупки в магазине.</p>' +
        '<form class="cmux-pin-form" id="cmux-pin-form">' +
          (hasPin ? '<label>Текущий PIN<input name="oldPin" type="password" inputmode="numeric" pattern="[0-9]{4,8}" autocomplete="off" required placeholder="••••"></label>' : '') +
          '<label>Новый PIN (4–8 цифр)<input name="pin" type="password" inputmode="numeric" pattern="[0-9]{4,8}" autocomplete="new-password" required placeholder="Например: 2849"></label>' +
          '<label>Повтори новый PIN<input name="pin2" type="password" inputmode="numeric" pattern="[0-9]{4,8}" autocomplete="new-password" required placeholder="Повтори цифры"></label>' +
          '<div class="cmux-pin-error" id="cmux-pin-error" role="alert"></div>' +
          '<div style="display:flex;gap:8px;justify-content:flex-end;margin-top:4px">' +
            '<button type="button" class="cmux-mini-btn" data-cmux-close="1">Отмена</button>' +
            '<button type="submit" class="cmux-mini-btn is-primary">Сохранить PIN</button>' +
          '</div>' +
        '</form>' +
      '</div>';
    document.body.appendChild(wrap);
    const errEl = wrap.querySelector('#cmux-pin-error');
    const close = () => wrap.remove();
    wrap.addEventListener('click', ev => {
      if (ev.target === wrap || ev.target.closest('[data-cmux-close]')) close();
    });
    const onEsc = ev => {
      if (ev.key === 'Escape') { close(); document.removeEventListener('keydown', onEsc); }
    };
    document.addEventListener('keydown', onEsc);
    wrap.querySelector('#cmux-pin-form').addEventListener('submit', async ev => {
      ev.preventDefault();
      errEl.textContent = '';
      const fd = new FormData(ev.currentTarget);
      const pin = String(fd.get('pin') || '').trim();
      const pin2 = String(fd.get('pin2') || '').trim();
      const oldPin = String(fd.get('oldPin') || '').trim();
      if (!/^[0-9]{4,8}$/.test(pin)) { errEl.textContent = 'PIN должен состоять из 4–8 цифр.'; return; }
      if (/^(\d)\1+$/.test(pin)) { errEl.textContent = 'Нельзя ставить одинаковые цифры подряд.'; return; }
      if (pin !== pin2) { errEl.textContent = 'Введённые PIN не совпадают.'; return; }
      const btn = ev.currentTarget.querySelector('button[type="submit"]');
      btn.disabled = true;
      btn.textContent = 'Сохраняем…';
      try {
        const csrf = await fetchCsrfToken();
        const res = await fetch('/api/v7/bank/pin', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
          body: JSON.stringify(hasPin ? { pin, oldPin } : { pin }),
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || data.detail || 'Не удалось сохранить PIN.');
        state.pinKnown = true;
        state.pinSet = true;
        state.fetchedAt = Date.now();
        close();
        scheduleEnhance();
        if (typeof onDone === 'function') onDone(true);
      } catch (e) {
        errEl.textContent = e.message || 'Ошибка сохранения PIN.';
        btn.disabled = false;
        btn.textContent = 'Сохранить PIN';
      }
    });
    setTimeout(() => wrap.querySelector('input')?.focus(), 40);
  }

  let rafPending = false;
  let debTimer = 0;

  function upgradeAccountTabIcons() {
    const pg = currentPage();
    if (!pg.startsWith('account') && !pg.startsWith('settings') && pg !== 'promos') return;
    const map = [
      [/^#account\/transfers/, ICON.ar],
      [/^#account\/orders/, ICON.orders],
      [/^#account\/promos|^#promos/, ICON.promo],
      [/^#account\/elections/, ICON.elections],
      [/^#account\/treasury/, ICON.pin],
      [/^#account\/support/, ICON.support],
      [/^#settings|^#account\/settings/, ICON.settings],
      [/^#account\/link/, ICON.link],
      [/^#account(\/overview|\/?$)/, ICON.play],
    ];
    document.querySelectorAll('#view nav.tabs a, #view .v71-tabs a').forEach(a => {
      if (a.dataset.cmuxIco === '1' || a.querySelector('img.cmux-tab-ico')) return;
      const href = a.getAttribute('href') || '';
      let iconUrl = '';
      for (let i = 0; i < map.length; i++) {
        if (map[i][0].test(href)) { iconUrl = map[i][1]; break; }
      }
      if (!iconUrl) {
        const txt = (a.textContent || '').trim().toLowerCase();
        if (txt.includes('промо')) iconUrl = ICON.promo;
        else if (txt.includes('перевод') || txt.includes('банк')) iconUrl = ICON.ar;
        else if (txt.includes('покупк')) iconUrl = ICON.orders;
        else if (txt.includes('выбор')) iconUrl = ICON.elections;
        else if (txt.includes('поддерж') || txt.includes('обращен')) iconUrl = ICON.support;
        else if (txt.includes('настрой')) iconUrl = ICON.settings;
        else if (txt.includes('обзор')) iconUrl = ICON.play;
      }
      if (!iconUrl) return;
      a.dataset.cmuxIco = '1';
      a.querySelectorAll('svg').forEach(svg => { svg.remove(); });
      const img = document.createElement('img');
      img.className = 'cm-mc-icon cmux-tab-ico';
      img.src = iconUrl;
      img.width = 18;
      img.height = 18;
      img.alt = '';
      a.insertBefore(img, a.firstChild);
    });
  }

  function runEnhance() {
    rafPending = false;
    if (isBlackSite()) {
      mountBlackPlayLinks();
      return;
    }
    if (visibleUserId() !== requestedVisibleUserId) {
      fetchMeta(false).then(scheduleEnhance);
    }
    mountHomeHub();
    upgradeAccountTabIcons();
    mountAccountHub();
    mountShopWalletStrip();
    mountTransferPinWarn();
    mountOrdersFilter();
    mountFaqJump();
  }

  function scheduleEnhance() {
    if (debTimer || rafPending) return;
    debTimer = setTimeout(() => {
      debTimer = 0;
      if (rafPending) return;
      rafPending = true;
      requestAnimationFrame(runEnhance);
    }, 80);
  }

  document.addEventListener('error', imgFallbackHandler, true);
  document.addEventListener('click', ev => {
    const pinBtn = ev.target.closest('[data-cmux-pin]');
    if (pinBtn) {
      ev.preventDefault();
      openPinModal(pinBtn.dataset.cmuxPin === '1');
      return;
    }
    const copyBtn = ev.target.closest('[data-cmux-copy]');
    if (copyBtn) {
      ev.preventDefault();
      copyText(copyBtn.dataset.cmuxCopy, copyBtn);
      return;
    }
    const ordBtn = ev.target.closest('[data-cmux-order-filter]');
    if (ordBtn) {
      ev.preventDefault();
      state.ordersFilter = ordBtn.dataset.cmuxOrderFilter || 'ALL';
      mountOrdersFilter();
    }
  });

  /* Guaranteed home navigation & scroll-to-top for every brand logo and #home link */
  document.addEventListener('click', ev => {
    if (ev.defaultPrevented || ev.button !== 0 || ev.metaKey || ev.ctrlKey || ev.shiftKey || ev.altKey) return;
    const a = ev.target.closest('a.brand, a.v71-footer-logo, a.v7-footer-brand, .cm74-footer-brand > a, a.v7-admin-brand, a[href="#home"], a[href="/#home"]');
    if (!a) return;
    if (location.pathname !== '/' && location.pathname !== '') {
      ev.preventDefault();
      location.assign('/#home');
      return;
    }
    const raw = (location.hash || '').replace(/^#\/?/, '').split('?')[0];
    if (raw === '' || raw === 'home') {
      ev.preventDefault();
      try { window.CM?.closeModal?.(); } catch {}
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    try { window.CM?.closeModal?.(); } catch {}
    requestAnimationFrame(() => window.scrollTo({ top: 0, behavior: 'auto' }));
  }, true);

  window.addEventListener('hashchange', () => {
    state.lastDeepLinkHash = '';
    fetchMeta(false).then(scheduleEnhance);
    scheduleEnhance();
  });

  const CMUX_IGNORE = '#cm-atmo-layer,.cm-px-footer-scene,.cm-px-fx,.cm-px-heart,.cm-px-shard,.cm-px-bubble,.cm-px-vex,#cmdos-root,#cmdos-modal-bg,#cmux-home-hub,#cmux-account-hub,#cmux-shop-wallet,#cmux-orders-bar,#cmux-faq-jump,#cmux-pin-warn';
  const mo = new MutationObserver(muts => {
    for (let i = 0; i < muts.length; i++) {
      const tgt = muts[i].target;
      if (tgt && tgt.closest && tgt.closest(CMUX_IGNORE)) continue;
      scheduleEnhance();
      break;
    }
  });

  function boot() {
    const root = document.getElementById('view') || document.getElementById('app') || document.body;
    mo.observe(root, { childList: true, subtree: true });
    scheduleEnhance();
    fetchMeta(true).then(scheduleEnhance);
  }

  window.CMPlayerUX = {
    icon: ICON,
    state: state,
    openPinModal: openPinModal,
    refresh: (force) => fetchMeta(force !== false).then(s => { scheduleEnhance(); return s; }),
    run: scheduleEnhance,
    copy: copyText,
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
