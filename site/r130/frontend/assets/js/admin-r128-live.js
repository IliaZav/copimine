/* CopiMine R128: Admin Live Map Players, Live All-Inventories Hub & Custom Item Grant Dialog */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const DIM_LABEL = { overworld: 'Обычный мир', nether: 'Незер', end: 'Энд' };
  const STEVE_SVG = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 8 8' shape-rendering='crispEdges'%3E%3Crect width='8' height='8' fill='%23c6906b'/%3E%3Crect width='8' height='2' fill='%233d2718'/%3E%3Crect x='0' y='2' width='1' height='1' fill='%233d2718'/%3E%3Crect x='7' y='2' width='1' height='1' fill='%233d2718'/%3E%3Crect x='1' y='4' width='1' height='1' fill='%23ffffff'/%3E%3Crect x='2' y='4' width='1' height='1' fill='%233d4b8c'/%3E%3Crect x='5' y='4' width='1' height='1' fill='%233d4b8c'/%3E%3Crect x='6' y='4' width='1' height='1' fill='%23ffffff'/%3E%3Crect x='3' y='5' width='2' height='1' fill='%239b694a'/%3E%3Crect x='2' y='6' width='4' height='1' fill='%23633c26'/%3E%3C/svg%3E";

  function csrfToken() {
    return window.CM6?.csrf || window.CM6?.session?.csrf || window.CM?.csrf || '';
  }

  async function api(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      let tok = csrfToken();
      if (!tok) {
        const s = await fetch('/api/v6/session', { credentials: 'same-origin' }).then(r => r.json()).catch(() => ({}));
        tok = s.csrf || '';
      }
      if (tok) headers['X-CSRF-Token'] = tok;
    }
    const r = await fetch(url, {
      method: opts.method || 'GET',
      credentials: 'same-origin',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) {
      const msg = (d.detail && d.detail.message) || d.message || (typeof d.detail === 'string' ? d.detail : `HTTP ${r.status}`);
      throw new Error(msg);
    }
    return d;
  }

  function toast(msg, err) {
    if (window.CM?.toast) window.CM.toast(msg, !!err);
    else alert(msg);
  }

  function routeInfo() {
    const raw = (location.hash || '').replace(/^#/, '');
    const [path, qs = ''] = raw.split('?');
    const parts = path.split('/');
    return { page: parts[0] || 'home', tab: parts[1] || 'overview', params: new URLSearchParams(qs) };
  }

  function itemIconUrl(slot) {
    if (!slot) return '';
    if (slot.customId) return `/assets/custom/${encodeURIComponent(slot.customId)}.png`;
    const id = String(slot.id || '');
    if (id.startsWith('copimine:artifact_')) return `/assets/custom/${encodeURIComponent(id.slice(18))}.png`;
    if (id.startsWith('minecraft:')) return `/assets/materials/${encodeURIComponent(id.slice(10))}.png`;
    return '';
  }

  /* =====================================================================
   * 1. ADMIN MAP LIVE PLAYERS ROSTER + HIGHLIGHT & FLY-TO
   * ===================================================================== */
  let mapTimer = 0;
  let mapState = { available: false, onlineCount: 0, tps: null, players: [], focusedUuid: '' };

  async function pollMapPlayers(force = false) {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'world') return;
    if (!window.CM6?.canAdmin?.()) return;
    try {
      const d = await api('/api/v6/admin/map/players' + (force ? '?fresh=1' : ''));
      mapState.available = !!d.available;
      mapState.onlineCount = Number(d.onlineCount || 0);
      mapState.tps = d.tps;
      mapState.players = Array.isArray(d.players) ? d.players : [];
      const reqFocus = r.params.get('focus') || '';
      if (reqFocus && mapState.lastAutoFocus !== reqFocus) {
        const hit = mapState.players.find(x => x.uuid === reqFocus || x.siteUserId === reqFocus || String(x.name || '').toLowerCase() === reqFocus.toLowerCase());
        if (hit) {
          mapState.lastAutoFocus = reqFocus;
          flyToMapPlayer(hit);
          return;
        }
      }
      renderMapPlayersWidget();
    } catch (_) {}
  }

  function flyToMapPlayer(p) {
    if (!p) return;
    mapState.focusedUuid = p.uuid;
    const dim = ['overworld', 'nether', 'end'].includes(p.dim) ? p.dim : 'overworld';
    const frame = document.getElementById('production-map-frame');
    if (frame && frame.src) {
      const base = frame.src.split('#')[0];
      const x = Math.round(Number(p.x) || 0);
      const y = Math.round(Number(p.y) || 64);
      const z = Math.round(Number(p.z) || 0);
      const targetHash = `#admin_${dim}:${x}:${y}:${z}:42:0:0:0:1:flat`;
      try {
        if (frame.contentWindow && frame.contentWindow.location) {
          frame.contentWindow.location.hash = targetHash;
        } else {
          frame.src = base + targetHash;
        }
      } catch (_) {
        frame.src = base + targetHash;
      }
    }
    renderMapPlayersWidget();
    toast(`Камера наведена на ${p.name} (${Math.round(p.x)}, ${Math.round(p.y)}, ${Math.round(p.z)}).`);
  }

  function renderMapPlayersWidget() {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'world') return;
    const sidebar = document.querySelector('.v6-map-sidebar');
    if (!sidebar) return;

    // Update misleading static label on admin map settings if present
    const lbls = document.querySelectorAll('.production-map-settings .check-row');
    lbls.forEach(el => {
      if (el.textContent && el.textContent.includes('Метки игроков отключены')) {
        el.lastChild.textContent = 'Публичные метки скрыты (в админке включены)';
      }
    });

    let host = document.getElementById('cm128-map-live-box');
    if (!host) {
      host = document.createElement('section');
      host.id = 'cm128-map-live-box';
      host.className = 'cm128-map-live';
      sidebar.prepend(host);
    }

    const players = mapState.players || [];
    const focused = players.find(x => x.uuid === mapState.focusedUuid);

    // Highlight bar above iframe if a player is focused
    const stage = document.getElementById('production-map-stage');
    if (stage && stage.parentElement) {
      let fbar = document.getElementById('cm128-map-focus-bar');
      if (focused) {
        if (!fbar) {
          fbar = document.createElement('div');
          fbar.id = 'cm128-map-focus-bar';
          fbar.className = 'cm128-map-focus-bar';
          stage.parentElement.insertBefore(fbar, stage);
        }
        fbar.innerHTML = `<span>Выделен: <strong>${esc(focused.name)}</strong> · ${esc(DIM_LABEL[focused.dim] || focused.dim)} · <code>X ${Math.round(focused.x)} Y ${Math.round(focused.y)} Z ${Math.round(focused.z)}</code> · HP ${Math.round(focused.hp || 20)}${focused.tripActive ? ` · <span class="cm129-trip-pill">Трип: ${esc(focused.tripName || focused.tripMode)} (${Number(focused.tripRemainingSec || 0)}с)</span>` : ''}</span><div style="display:flex;gap:6px;flex-wrap:wrap"><a class="cm128-mini-btn is-primary" href="#admin/players?player=${encodeURIComponent(focused.siteUserId || focused.uuid)}">Карточка</a><a class="cm128-mini-btn" href="#admin/players?player=${encodeURIComponent(focused.siteUserId || focused.uuid)}&tab=narcotics">Наркотики</a><button type="button" class="cm128-mini-btn" data-cm128-inv-jump="${esc(focused.name)}">Инвентарь</button><button type="button" class="cm128-mini-btn" data-cm128-grant-open data-uid="${esc(focused.siteUserId || focused.uuid)}" data-name="${esc(focused.name)}">+ Предмет</button><button type="button" class="cm128-mini-btn" data-cm128-unfocus>Снять</button></div>`;
      } else if (fbar) {
        fbar.remove();
      }
    }

    const rowsHtml = players.length
      ? players.map(p => {
          const isFoc = p.uuid === mapState.focusedUuid;
          const dim = p.dim || 'overworld';
          const pid = encodeURIComponent(p.siteUserId || p.uuid);
          const trailCount = Array.isArray(p.trail) ? p.trail.length : 0;
          return `<div class="cm128-map-row ${isFoc ? 'is-focused' : ''} ${p.tripActive ? 'is-tripping' : ''}">
            <div class="cm128-map-top">
              <a class="cm129-head-link" href="#admin/players?player=${pid}" title="Открыть карточку ${esc(p.name)}">
                <img class="cm128-head" src="/api/v6/skin/${encodeURIComponent(p.uuid)}/avatar" data-cm-head-fallback="1" alt="">
              </a>
              <div class="cm128-map-name">
                <a class="cm128-map-nick cm129-nick-link" href="#admin/players?player=${pid}" title="Открыть карточку ${esc(p.name)}">${esc(p.name)}</a>
                <span style="display:flex;gap:4px;flex:none">
                  <span class="cm128-dim-pill is-${esc(dim)}">${esc(DIM_LABEL[dim] || dim)}</span>
                  ${p.vanished ? '<span class="cm128-dim-pill">Vanish</span>' : ''}
                </span>
              </div>
            </div>
            ${p.tripActive ? `<div class="cm129-trip-pill">Трип: ${esc(p.tripName || p.tripMode)} · ${Number(p.tripRemainingSec || 0)}с</div>` : ''}
            <div class="cm128-map-bot">
              <div class="cm128-map-coords">X ${Math.round(p.x)} Y ${Math.round(p.y)} Z ${Math.round(p.z)} · ${Math.round(p.hp || 20)} HP · ${p.ping || 0}мс${trailCount > 1 ? ` · след ${trailCount}` : ''}</div>
              <div class="cm128-map-btns">
                <a class="cm128-mini-btn is-primary" href="#admin/players?player=${pid}" title="Перейти в карточку игрока">Карточка</a>
                <button type="button" class="cm128-mini-btn" data-cm128-fly="${esc(p.uuid)}" title="Навести камеру карты">Найти</button>
                <a class="cm128-mini-btn" href="#admin/players?player=${pid}&tab=narcotics" title="Наркотики и эффекты">Нарк.</a>
                <button type="button" class="cm128-mini-btn" data-cm128-inv-jump="${esc(p.name)}" title="Открыть в лайв-инвентарях">Инв.</button>
              </div>
            </div>
          </div>`;
        }).join('')
      : `<p class="hint" style="margin:4px 0">Сейчас на сервере нет онлайн-игроков.${mapState.available ? '' : ' (Игровой мост оффлайн)'}</p>`;

    host.innerHTML = `
      <div class="cm128-map-live-head">
        <h3><span class="cm128-live-dot ${mapState.available ? '' : 'is-off'}"></span>На карте (${players.length})</h3>
        <div style="display:flex;align-items:center;gap:6px;flex:none">
          ${mapState.tps != null ? `<span class="cm128-map-meta">TPS ${Number(mapState.tps).toFixed(1)}</span>` : ''}
          <button type="button" class="cm128-mini-btn" data-cm128-map-refresh>Обновить</button>
        </div>
      </div>
      <div class="cm128-map-players">${rowsHtml}</div>`;
  }

  /* =====================================================================
   * 2. LIVE ALL-PLAYERS INVENTORIES HUB (#admin/inventories)
   * ===================================================================== */
  let invTimer = 0;
  let invAuto = true;
  let invQuery = '';
  let invViewMode = {}; // uuid -> 'inv' | 'ec'
  let invData = { available: false, tps: null, mspt: null, players: [], capturedAtMs: 0 };

  async function fetchLiveInventories(force = false) {
    try {
      const d = await api('/api/v6/admin/inventories/live' + (force ? '?fresh=1' : ''));
      invData = {
        available: !!d.available,
        tps: d.tps,
        mspt: d.mspt,
        capturedAtMs: d.capturedAtMs || Date.now(),
        players: Array.isArray(d.players) ? d.players : [],
        reason: d.reason || '',
      };
    } catch (e) {
      invData.available = false;
      invData.reason = e.message;
    }
    renderLiveInventoriesBody();
  }

  function renderSlotCell(slot, isHotbar, queryLow, meta) {
    if (!slot) {
      return `<div class="cm128-slot is-empty ${isHotbar ? 'is-hotbar' : ''}"></div>`;
    }
    const name = String(slot.name || slot.id || '');
    const id = String(slot.id || '');
    const isCustom = Boolean(slot.customId) || id.startsWith('copimine:');
    const matched = queryLow && (name.toLowerCase().includes(queryLow) || id.toLowerCase().includes(queryLow));
    const icon = itemIconUrl(slot);
    const abbr = name.slice(0, 3);
    const dur = slot.maxDamage ? ` · прочн. ${slot.maxDamage - (slot.damage || 0)}/${slot.maxDamage}` : '';
    const editable = Boolean(meta && meta.uid && meta.container);
    const tip = `${name} ×${slot.qty || 1} (${id}${dur})${editable ? ' · клик для изменения/удаления слота' : ''}`;
    const editAttrs = editable
      ? ` role="button" tabindex="0" data-cm130-slot-edit="1" data-uid="${esc(meta.uid)}" data-pname="${esc(meta.name || '')}" data-container="${esc(meta.container)}" data-slot="${Number(slot.slot)}" data-item-id="${esc(id)}" data-item-name="${esc(name)}" data-qty="${Number(slot.qty || 1)}" data-icon="${esc(icon)}"`
      : '';
    return `<div class="cm128-slot ${isHotbar ? 'is-hotbar' : ''} ${isCustom ? 'is-custom' : ''} ${matched ? 'is-found' : ''} ${editable ? 'is-editable' : ''}" title="${esc(tip)}"${editAttrs}>
      ${icon ? `<img src="${esc(icon)}" data-cm128-item-fallback="${esc(abbr)}" alt="">` : `<span class="cm128-slot-abbr">${esc(abbr)}</span>`}
      ${(slot.qty || 1) > 1 ? `<span class="cm128-slot-qty">${slot.qty}</span>` : ''}
    </div>`;
  }

  function renderLiveInventoriesBody() {
    const body = document.getElementById('cm128-live-inv-body');
    if (!body) return;
    const q = invQuery.trim().toLowerCase();
    const players = invData.players || [];

    const meta = document.getElementById('cm128-inv-meta');
    if (meta) {
      const ts = invData.capturedAtMs ? new Date(invData.capturedAtMs).toLocaleTimeString('ru-RU') : '—';
      meta.textContent = `Онлайн: ${players.length} · TPS ${invData.tps != null ? Number(invData.tps).toFixed(1) : '—'} · MSPT ${invData.mspt != null ? Number(invData.mspt).toFixed(1) : '—'} мс · снимок ${ts}`;
    }

    if (!invData.available) {
      body.innerHTML = `<div class="notice">${esc(invData.reason || 'Сервер Fabric R128 не отвечает.')}</div>`;
      return;
    }

    const filtered = players.filter(p => {
      if (!q) return true;
      if (String(p.name || '').toLowerCase().includes(q)) return true;
      const all = [...(p.inventory || []), ...(p.ender || [])];
      return all.some(s => String(s.name || '').toLowerCase().includes(q) || String(s.id || '').toLowerCase().includes(q));
    });

    if (!filtered.length) {
      body.innerHTML = `<div class="panel" style="padding:20px;text-align:center;color:#93aba4">
        ${players.length ? 'По фильтру игроков или предметов совпадений не найдено.' : 'Сейчас на сервере 0 игроков онлайн. Вы можете открыть инвентарь оффлайн-игрока через его карточку в разделе «Игроки».'}
      </div>`;
      return;
    }

    body.innerHTML = `<div class="cm128-inv-grid">${filtered.map(p => {
      const mode = invViewMode[p.uuid] || 'inv';
      const invBySlot = new Map((p.inventory || []).map(s => [Number(s.slot), s]));
      const ecBySlot = new Map((p.ender || []).map(s => [Number(s.slot), s]));
      const itemHit = q && [...(p.inventory || []), ...(p.ender || [])].some(s =>
        String(s.name || '').toLowerCase().includes(q) || String(s.id || '').toLowerCase().includes(q)
      );

      let gridHtml = '';
      const invMeta = { uid: p.siteUserId || p.uuid, name: p.name, container: 'inventory' };
      const ecMeta = { uid: p.siteUserId || p.uuid, name: p.name, container: 'ender' };
      if (mode === 'ec') {
        const cells = [];
        for (let i = 0; i < 27; i++) cells.push(renderSlotCell(ecBySlot.get(i), false, q, ecMeta));
        gridHtml = `<div class="cm128-slot-grid">${cells.join('')}</div>`;
      } else {
        const mainCells = [];
        for (let i = 9; i < 36; i++) mainCells.push(renderSlotCell(invBySlot.get(i), false, q, invMeta));
        for (let i = 0; i < 9; i++) mainCells.push(renderSlotCell(invBySlot.get(i), true, q, invMeta));
        const armorCells = [39, 38, 37, 36, 40].map(idx => renderSlotCell(invBySlot.get(idx), false, q, invMeta)).join('');
        gridHtml = `
          <div class="cm128-armor-row">
            <div class="cm128-armor-slots" title="Броня (шлем → ботинки) и левая рука">${armorCells}</div>
            <span class="cm128-map-meta">В руке: <strong>${esc(p.heldName || 'пусто')}</strong> · клик по слоту редактирует</span>
          </div>
          <div class="cm128-slot-grid">${mainCells.join('')}</div>`;
      }

      return `<article class="cm128-inv-card ${itemHit ? 'is-match-highlight' : ''}">
        <div class="cm128-inv-card-head">
          <div class="cm128-inv-who">
            <img src="${esc(p.avatarUrl || STEVE_SVG)}" data-cm-head-fallback="1" alt="">
            <div style="min-width:0">
              <strong>${esc(p.name)} <span class="cm128-dim-pill is-${esc(p.dim || 'overworld')}">${esc(DIM_LABEL[p.dim] || p.dim)}</span></strong>
              <small>X ${Math.round(p.x)} Y ${Math.round(p.y)} Z ${Math.round(p.z)} · ${Math.round(p.hp || 20)} HP · ${p.ping || 0}мс</small>
            </div>
          </div>
          <div class="cm128-inv-actions">
            <button type="button" class="cm128-mini-btn ${mode === 'inv' ? 'is-primary' : ''}" data-cm128-inv-mode="inv" data-uid="${esc(p.uuid)}">Инв (${p.invUsed || 0})</button>
            <button type="button" class="cm128-mini-btn ${mode === 'ec' ? 'is-primary' : ''}" data-cm128-inv-mode="ec" data-uid="${esc(p.uuid)}">Эндер (${p.ecUsed || 0})</button>
            <button type="button" class="cm128-mini-btn is-primary" data-cm128-grant-open data-uid="${esc(p.siteUserId || p.uuid)}" data-name="${esc(p.name)}">+ Предмет</button>
            <a class="cm128-mini-btn" href="#admin/players?player=${encodeURIComponent(p.siteUserId || p.uuid)}&tab=narcotics">Нарк.</a>
            <a class="cm128-mini-btn" href="#admin/players?player=${encodeURIComponent(p.siteUserId || p.uuid)}">Карточка</a>
          </div>
        </div>
        ${gridHtml}
      </article>`;
    }).join('')}</div>`;
  }

  function mountLiveInventoriesPage() {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'inventories') return;
    if (!window.CM6?.canAdmin?.()) return;
    const surface = document.querySelector('.v71-admin-surface') || document.querySelector('#view .container') || document.getElementById('view');
    if (!surface) return;
    if (r.params.get('q') && !invQuery) invQuery = r.params.get('q');

    let root = document.getElementById('cm128-live-inv-root');
    if (!root) {
      surface.innerHTML = '';
      root = document.createElement('div');
      root.id = 'cm128-live-inv-root';
      root.className = 'cm128-inv-shell';
      root.innerHTML = `
        <div class="cm128-inv-bar">
          <div class="cm128-inv-bar-left">
            <input type="text" class="cm128-search" id="cm128-inv-search" placeholder="Поиск по нику или названию / ID предмета…" value="${esc(invQuery)}">
          </div>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <span class="cm128-map-meta" id="cm128-inv-meta">Загрузка снимка…</span>
            <button type="button" class="cm128-mini-btn ${invAuto ? 'is-primary' : ''}" id="cm128-inv-auto">${invAuto ? 'Лайв 4с: ВКЛ' : 'Лайв: Пауза'}</button>
            <button type="button" class="cm128-mini-btn" id="cm128-inv-now">Обновить</button>
          </div>
        </div>
        <div id="cm128-live-inv-body"><p class="hint">Загружаем инвентари с игрового сервера…</p></div>`;
      surface.appendChild(root);
      void fetchLiveInventories(false);
    }
  }

  /* =====================================================================
   * 3. CUSTOM ITEM GRANT NATIVE <dialog> (TO LAVKA OR INVENTORY)
   * ===================================================================== */
  let catalogCache = null;
  let grantTarget = { id: '', name: '' };
  let grantSelectedId = '';
  let grantCat = 'Все';
  let grantQuery = '';

  async function ensureCatalog() {
    if (catalogCache) return catalogCache;
    const d = await api('/api/v6/admin/items/catalog');
    catalogCache = Array.isArray(d.items) ? d.items : [];
    return catalogCache;
  }

  function ensureGrantDialog() {
    let dlg = document.getElementById('cm128-grant-dialog');
    if (dlg) return dlg;
    dlg = document.createElement('dialog');
    dlg.id = 'cm128-grant-dialog';
    dlg.className = 'cm128-grant-dialog';
    dlg.innerHTML = `
      <div class="cm128-gd-head">
        <h2><img class="cm128-px" src="/assets/px-r128/delivery-crate.png" width="24" height="24" alt="">Выдать предмет: <span id="cm128-gd-target">—</span></h2>
        <button type="button" class="cm128-mini-btn" data-cm128-gd-close>Закрыть</button>
      </div>
      <form class="cm128-gd-body" id="cm128-gd-form">
        <input type="text" class="cm128-search" id="cm128-gd-search" placeholder="Найти кастомный артефакт, CM-реликвию или ванильный предмет…" style="max-width:none">
        <div class="cm128-gd-cats" id="cm128-gd-cats"></div>
        <div class="cm128-gd-list" id="cm128-gd-list">Загрузка каталога…</div>
        <div class="cm128-gd-modes">
          <label class="cm128-mode-opt">
            <input type="radio" name="deliveryMode" value="lavka" checked>
            <div><strong>В Лавку (/cmshop → Выдача)</strong><small>Предмет будет ждать игрока в игровой Лавке. Безопасно при полном инвентаре.</small></div>
          </label>
          <label class="cm128-mode-opt">
            <input type="radio" name="deliveryMode" value="inventory">
            <div><strong>Сразу в инвентарь</strong><small>Если игрок онлайн — выдастся мгновенно. Если оффлайн — по правилу ниже.</small></div>
          </label>
        </div>
        <div class="cm128-gd-row" id="cm128-gd-offline-wrap" style="display:none">
          <div class="cm128-gd-field" style="grid-column:1 / -1">
            <label for="cm128-gd-offline">Если игрок сейчас оффлайн (или инвентарь полон)</label>
            <select id="cm128-gd-offline" name="offlineFallback">
              <option value="auto_on_join">Выдать автоматически при следующем входе на сервер</option>
              <option value="lavka">Положить в Лавку (/cmshop → Выдача)</option>
            </select>
          </div>
        </div>
        <div class="cm128-gd-row">
          <div class="cm128-gd-field">
            <label for="cm128-gd-qty">Количество</label>
            <input id="cm128-gd-qty" name="qty" type="number" min="1" max="64" value="1" required>
          </div>
          <div class="cm128-gd-field">
            <label for="cm128-gd-reason">Причина выдачи (в журнал аудита)</label>
            <input id="cm128-gd-reason" name="reason" type="text" minlength="3" maxlength="200" placeholder="Например: компенсация / награда ивента" required>
          </div>
        </div>
        <div class="cm128-gd-err" id="cm128-gd-err" role="alert"></div>
        <div class="cm128-gd-foot">
          <button type="button" class="btn ghost small" data-cm128-gd-close>Отмена</button>
          <button type="submit" class="btn primary small" id="cm128-gd-submit">Выдать предмет</button>
        </div>
      </form>`;
    document.body.appendChild(dlg);
    dlg.addEventListener('click', e => {
      if (e.target === dlg) dlg.close();
    });
    dlg.addEventListener('keydown', e => {
      if (e.key === 'Escape') { e.preventDefault(); dlg.close(); }
    });
    return dlg;
  }

  function renderGrantCatalog() {
    const items = catalogCache || [];
    const cats = ['Все', ...Array.from(new Set(items.map(i => i.category || 'Прочее')))];
    const catHost = document.getElementById('cm128-gd-cats');
    if (catHost) {
      catHost.innerHTML = cats.map(c => `<button type="button" class="${c === grantCat ? 'is-active' : ''}" data-cm128-gd-cat="${esc(c)}">${esc(c)}</button>`).join('');
    }
    const q = grantQuery.trim().toLowerCase();
    const list = items.filter(i => {
      if (grantCat !== 'Все' && (i.category || 'Прочее') !== grantCat) return false;
      if (!q) return true;
      return String(i.name || '').toLowerCase().includes(q) || String(i.id || '').toLowerCase().includes(q);
    });
    if (!grantSelectedId && list.length) grantSelectedId = list[0].id;
    const listHost = document.getElementById('cm128-gd-list');
    if (!listHost) return;
    listHost.innerHTML = list.length ? list.map(i => {
      const img = i.image ? '/' + String(i.image).replace(/^\/+/, '') : '/assets/px-r128/delivery-crate.png';
      return `<button type="button" class="cm128-gd-item ${i.id === grantSelectedId ? 'is-selected' : ''}" data-cm128-gd-pick="${esc(i.id)}">
        <img src="${esc(img)}" data-cm128-item-fallback="${esc(String(i.name || i.id).slice(0, 2))}" alt="">
        <div style="min-width:0"><strong>${esc(i.name || i.id)}</strong><small>${esc(i.category || '')}${i.currency ? ' · ' + i.currency : ''}</small></div>
      </button>`;
    }).join('') : '<p class="hint" style="padding:10px">Предметов по запросу не найдено.</p>';
  }

  async function openGrantModal(targetId, targetName) {
    grantTarget = { id: targetId, name: targetName || targetId };
    grantQuery = '';
    const dlg = ensureGrantDialog();
    document.getElementById('cm128-gd-target').textContent = grantTarget.name;
    document.getElementById('cm128-gd-search').value = '';
    document.getElementById('cm128-gd-err').textContent = '';
    dlg.showModal();
    try {
      await ensureCatalog();
      renderGrantCatalog();
    } catch (e) {
      document.getElementById('cm128-gd-list').textContent = 'Ошибка загрузки каталога: ' + e.message;
    }
  }

  window.CMAdminGrant = { open: openGrantModal };

  /* =====================================================================
   * 3B. R130 LIVE INVENTORY SLOT EDITOR NATIVE <dialog>
   * ===================================================================== */
  let slotTarget = null;

  function ensureSlotDialog() {
    let dlg = document.getElementById('cm130-slot-dialog');
    if (dlg) return dlg;
    dlg = document.createElement('dialog');
    dlg.id = 'cm130-slot-dialog';
    dlg.className = 'cm130-modal';
    dlg.setAttribute('closedby', 'any');
    dlg.setAttribute('aria-labelledby', 'cm130-slot-title');
    dlg.innerHTML = `
      <div class="cm128-gd-head">
        <h2 id="cm130-slot-title">Редактирование слота</h2>
        <button type="button" class="cm128-mini-btn" data-cm130-slot-close>Закрыть</button>
      </div>
      <form class="cm128-gd-body" id="cm130-slot-form">
        <div class="cm130-slot-preview" id="cm130-slot-preview"></div>
        <div class="cm128-gd-modes">
          <label class="cm128-mode-opt">
            <input type="radio" name="slotAction" value="set_qty" checked>
            <div><strong>Изменить количество</strong><small>Установить от 1 до 64 штук в этом слоте.</small></div>
          </label>
          <label class="cm128-mode-opt">
            <input type="radio" name="slotAction" value="clear">
            <div><strong>Удалить из слота</strong><small>Мгновенно очистить выбранный слот у игрока.</small></div>
          </label>
        </div>
        <div class="cm128-gd-row">
          <div class="cm128-gd-field" id="cm130-slot-qty-wrap">
            <label for="cm130-slot-qty">Новое кол-во</label>
            <input id="cm130-slot-qty" name="qty" type="number" min="1" max="64" value="1" required>
          </div>
          <div class="cm128-gd-field">
            <label for="cm130-slot-reason">Причина (в журнал аудита)</label>
            <input id="cm130-slot-reason" name="reason" type="text" minlength="3" maxlength="200" placeholder="Например: изъятие дюпа / правка слота" required>
          </div>
        </div>
        <div class="cm128-gd-err" id="cm130-slot-err" role="alert"></div>
        <div class="cm128-gd-foot">
          <button type="button" class="btn ghost small" autofocus data-cm130-slot-close>Отмена</button>
          <button type="submit" class="btn primary small" id="cm130-slot-submit">Применить</button>
        </div>
      </form>`;
    document.body.appendChild(dlg);
    // Fallback outside click dismiss when closedby is unsupported
    if (!('closedBy' in HTMLDialogElement.prototype)) {
      let pressedOut = false;
      const outside = e => {
        const rc = dlg.getBoundingClientRect();
        return e.clientX < rc.left || e.clientX > rc.right || e.clientY < rc.top || e.clientY > rc.bottom;
      };
      dlg.addEventListener('pointerdown', e => { pressedOut = outside(e); });
      dlg.addEventListener('pointerup', e => { if (pressedOut && outside(e)) dlg.close(); });
    }
    return dlg;
  }

  function openSlotEditorModal(info) {
    if (!info || !info.uid) return;
    slotTarget = info;
    const dlg = ensureSlotDialog();
    const contRu = info.container === 'ender' ? 'Эндер-сундук' : 'Инвентарь';
    document.getElementById('cm130-slot-title').textContent = `${info.name || info.uid} · ${contRu} #${info.slot}`;
    const prev = document.getElementById('cm130-slot-preview');
    prev.innerHTML = `${info.icon ? `<img src="${esc(info.icon)}" data-cm128-item-fallback="${esc(String(info.itemName || '?').slice(0, 2))}" alt="">` : ''}`
      + `<div style="min-width:0"><strong>${esc(info.itemName || info.itemId)} ×${Number(info.qty || 1)}</strong><small>${esc(info.itemId)} · слот #${Number(info.slot)} (${contRu})</small></div>`;
    const qtyIn = document.getElementById('cm130-slot-qty');
    if (qtyIn) qtyIn.value = String(Math.max(1, Number(info.qty || 1)));
    const reasonIn = document.getElementById('cm130-slot-reason');
    if (reasonIn) reasonIn.value = '';
    const err = document.getElementById('cm130-slot-err');
    if (err) err.textContent = '';
    const radSet = dlg.querySelector('input[name="slotAction"][value="set_qty"]');
    if (radSet) radSet.checked = true;
    const qWrap = document.getElementById('cm130-slot-qty-wrap');
    if (qWrap) qWrap.style.opacity = '1';
    dlg.showModal();
  }

  window.CMAdminSlotEditor = { open: openSlotEditorModal, renderSlotCell };

  /* =====================================================================
   * 3C. R130 LIVE ALERTS CENTER (#admin/overview)
   * ===================================================================== */
  let alertsTimer = 0;
  let alertsTab = 'all';
  let alertsData = null;

  async function pollAlerts(force = false) {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'overview') return;
    if (!window.CM6?.canAdmin?.()) return;
    try {
      alertsData = await api('/api/v6/admin/alerts/live' + (force ? '?fresh=1' : ''));
      renderAlertsCenter();
    } catch (_) {}
  }

  function renderAlertsCenter() {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'overview') return;
    const surface = document.querySelector('.v71-admin-surface[data-admin-section="overview"]') || document.querySelector('.v71-admin-surface');
    if (!surface) return;
    let host = document.getElementById('cm130-alerts-root');
    if (!host) {
      host = document.createElement('section');
      host.id = 'cm130-alerts-root';
      host.className = 'cm130-alerts-panel';
      surface.prepend(host);
    }
    const d = alertsData;
    const avail = Boolean(d?.available);
    const sum = d?.summary || {};
    const grimFlags = (d?.grim?.realtimeFlags || []).map(f => ({
      cat: 'grim',
      high: Number(f.vl || 0) >= 8,
      badge: 'GrimAC',
      badgeCls: 'is-grim',
      text: `<strong>${esc(f.playerName || '?')}</strong> · ${esc(f.check)} (VL ${Number(f.vl || 0).toFixed(1)})`,
      sub: `${f.verbose ? esc(f.verbose) + ' · ' : ''}${f.atMs ? new Date(f.atMs).toLocaleTimeString('ru-RU') : ''}`,
      href: `#admin/players?player=${encodeURIComponent(f.siteUserId || f.playerUuid || f.playerName || '')}&tab=anticheat`,
      cta: 'Античит',
    }));
    const acRows = (d?.highRiskPlayers || []).map(p => ({
      cat: 'ac',
      high: Number(p.riskScore || 0) >= 45 || Boolean(p.watchlist),
      badge: p.watchlist ? 'Watchlist' : 'AC Риск',
      badgeCls: 'is-ac',
      text: `<strong>${esc(p.name)}</strong> · риск ${Number(p.riskScore || 0)}/100 (${esc(p.riskTier || 'WATCH')})`,
      sub: `Grim 5м: ${Number(p.grimRecent5m || 0)} · VL: ${esc(p.vl || 'none')} · лаунчер v${esc(p.launcherVersion || '?')}`,
      href: `#admin/players?player=${encodeURIComponent(p.siteUserId || p.uuid || '')}&tab=anticheat`,
      cta: 'Досье',
    }));
    const griefRows = (d?.griefAlerts || []).map(g => ({
      cat: 'grief',
      high: g.severity === 'high',
      badge: esc(g.actionRu || 'Гриф'),
      badgeCls: 'is-grief',
      text: `<strong>${esc(g.actorName)}</strong> · взрывы ${Number(g.explosions || 0)} · опасн. ${Number(g.hazards || 0)} · сломано ${Number(g.breaks || 0)}${g.containers ? ` · сундуков ${g.containers}` : ''}`,
      sub: `${esc(g.dim || '')} (${Number(g.x || 0)}, ${Number(g.y || 0)}, ${Number(g.z || 0)})`,
      href: `#admin/players?player=${encodeURIComponent(g.siteUserId || g.actorName || '')}&tab=grief`,
      cta: 'Откат',
      tp: `/tp ${Number(g.x || 0)} ${Number(g.y || 0)} ${Number(g.z || 0)}`,
    }));
    const tripRows = (d?.activeTrips || []).map(t => ({
      cat: 'trips',
      high: false,
      trip: true,
      badge: 'Эликсир',
      badgeCls: 'is-trip',
      text: `<strong>${esc(t.name)}</strong> · ${esc(t.tripName || t.tripMode)} (${Number(t.remainingSec || 0)}с · ${Number(t.grade || 100)}%)`,
      sub: `${esc(DIM_LABEL[t.dim] || t.dim || '')} · X ${Number(t.x || 0)} Y ${Number(t.y || 0)} Z ${Number(t.z || 0)} · нагрузка ст.${Number(t.resonanceStage || 0)}`,
      href: `#admin/players?player=${encodeURIComponent(t.siteUserId || t.uuid || '')}&tab=narcotics`,
      cta: 'Эффекты',
    }));

    const all = [...grimFlags, ...acRows, ...griefRows, ...tripRows];
    const shown = alertsTab === 'all' ? all : all.filter(x => x.cat === alertsTab);

    host.innerHTML = `
      <div class="cm130-alerts-head">
        <h2><span class="cm128-live-dot ${avail ? '' : 'is-off'}"></span>Центр живых алертов · R130</h2>
        <div style="display:flex;gap:6px;flex-wrap:wrap;align-items:center">
          <a class="cm128-mini-btn" href="#admin/inventories">Лайв-инвентари</a>
          <a class="cm128-mini-btn" href="#admin/narcotics">Эликсиры онлайн</a>
          <button type="button" class="cm128-mini-btn" data-cm130-alerts-refresh>Обновить</button>
        </div>
      </div>
      <div class="cm130-alerts-kpis">
        <div class="cm130-akpi ${Number(sum.grim5m || 0) > 0 ? 'is-warn' : 'is-ok'}">
          <span>GrimAC (5 мин)</span>
          <strong>${Number(sum.grim5m || 0)}</strong>
          <small>Compat FP подавлено: ${Number(sum.suppressedFp || 0)}</small>
        </div>
        <div class="cm130-akpi ${Number(sum.highRiskCount || 0) > 0 ? 'is-danger' : 'is-ok'}">
          <span>Риск / Watchlist</span>
          <strong>${Number(sum.highRiskCount || 0)} / ${Number(sum.watchlistCount || 0)}</strong>
          <small>CopiMine AC R130</small>
        </div>
        <div class="cm130-akpi ${Number(sum.griefBurstCount || 0) > 0 ? 'is-danger' : 'is-ok'}">
          <span>Всплески грифа (60м)</span>
          <strong>${Number(sum.griefBurstCount || 0)}</strong>
          <small>TNT, лава, огонь, слом</small>
        </div>
        <div class="cm130-akpi ${Number(sum.activeTripCount || 0) > 0 ? 'is-trip' : ''}">
          <span>Под эликсирами</span>
          <strong>${Number(sum.activeTripCount || 0)}</strong>
          <small>Активные трипы онлайн</small>
        </div>
      </div>
      <div class="cm130-alerts-tabs">
        ${[
          ['all', `Все (${all.length})`],
          ['grim', `GrimAC (${grimFlags.length})`],
          ['ac', `Античит (${acRows.length})`],
          ['grief', `Гриф (${griefRows.length})`],
          ['trips', `Эликсиры (${tripRows.length})`],
        ].map(([k, lbl]) => `<button type="button" class="cm128-mini-btn ${alertsTab === k ? 'is-primary' : ''}" data-cm130-alerts-tab="${k}">${lbl}</button>`).join('')}
      </div>
      ${!avail
        ? `<p class="hint" style="margin:4px 0">${esc(d?.reason || 'Нет связи с игровым мостом R130.')}</p>`
        : (shown.length
            ? `<div class="cm130-alerts-list">${shown.slice(0, 25).map(row => `
                <div class="cm130-alert-row ${row.high ? 'is-high' : ''} ${row.trip ? 'is-trip' : ''}">
                  <div class="cm130-alert-main">
                    <span class="cm130-alert-badge ${row.badgeCls}">${row.badge}</span>
                    <div class="cm130-alert-text">${row.text}<small>${row.sub}</small></div>
                  </div>
                  <div style="display:flex;gap:5px;flex:none">
                    ${row.tp ? `<button type="button" class="cm128-mini-btn" data-cm130-copy-tp="${esc(row.tp)}">/tp</button>` : ''}
                    <a class="cm128-mini-btn is-primary" href="${row.href}">${row.cta}</a>
                  </div>
                </div>`).join('')}</div>`
            : `<p class="hint" style="margin:4px 0">За последнее окно критических сигналов в этой категории нет — сервер спокоен.</p>`)}`;
  }

  /* =====================================================================
   * 3D. R130 UPGRADED #admin/narcotics LIVE PANEL + GLOBAL DETOX <dialog>
   * ===================================================================== */
  let narcTimer = 0;
  let narcLiveData = null;

  function ensureDetoxDialog() {
    let dlg = document.getElementById('cm130-detox-dialog');
    if (dlg) return dlg;
    dlg = document.createElement('dialog');
    dlg.id = 'cm130-detox-dialog';
    dlg.className = 'cm130-modal';
    dlg.setAttribute('closedby', 'any');
    dlg.setAttribute('aria-labelledby', 'cm130-detox-title');
    dlg.innerHTML = `
      <div class="cm128-gd-head">
        <h2 id="cm130-detox-title">Детокс всем игрокам онлайн</h2>
        <button type="button" class="cm128-mini-btn" data-cm130-detox-close>Закрыть</button>
      </div>
      <form class="cm128-gd-body" id="cm130-detox-form">
        <p class="hint" style="margin:0">Снимет активные трипы, GLSL-шейдеры и голосовые фильтры у всех игроков на сервере. Эффекты маяков и золотых яблок сохранятся.</p>
        <div class="cm128-gd-field">
          <label for="cm130-detox-reason">Причина (в журнал аудита)</label>
          <input id="cm130-detox-reason" name="reason" type="text" minlength="3" maxlength="200" value="Плановый детокс онлайн" required>
        </div>
        <label style="display:flex;align-items:center;gap:8px;font-size:12.5px;color:#cde3db">
          <input type="checkbox" name="fullDetox" checked> Также обнулить накопленную толерантность/перегрузку
        </label>
        <div class="cm128-gd-err" id="cm130-detox-err" role="alert"></div>
        <div class="cm128-gd-foot">
          <button type="button" class="btn ghost small" autofocus data-cm130-detox-close>Отмена</button>
          <button type="submit" class="btn primary small" id="cm130-detox-submit">Снять эффекты всем</button>
        </div>
      </form>`;
    document.body.appendChild(dlg);
    return dlg;
  }

  async function pollNarcoticsLive() {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'narcotics') return;
    if (!window.CM6?.canAdmin?.()) return;
    try {
      narcLiveData = await api('/api/v6/admin/narcotics/live');
      renderNarcoticsLivePanel();
    } catch (_) {}
  }

  function renderNarcoticsLivePanel() {
    const r = routeInfo();
    if (r.page !== 'admin' || r.tab !== 'narcotics') return;
    const anchor = document.querySelector('[data-narcotics-admin]') || document.querySelector('.v71-admin-surface');
    if (!anchor || !anchor.parentElement) return;
    let host = document.getElementById('cm130-narcotics-live');
    if (!host) {
      host = document.createElement('section');
      host.id = 'cm130-narcotics-live';
      host.className = 'cm130-narc-live-box';
      if (anchor.hasAttribute('data-narcotics-admin')) anchor.parentElement.insertBefore(host, anchor);
      else anchor.prepend(host);
    }
    const d = narcLiveData;
    const avail = Boolean(d?.available);
    const active = Array.isArray(d?.active) ? d.active : [];
    const catalog = Array.isArray(d?.catalog) ? d.catalog : [];
    const wasRefOpen = Boolean(host.querySelector('details.cm130-narc-ref')?.open);

    host.innerHTML = `
      <div class="cm130-alerts-head">
        <h2><span class="cm128-live-dot ${avail ? '' : 'is-off'}"></span>Сейчас под эликсирами онлайн (${active.length} / ${Number(d?.onlineCount || 0)})</h2>
        <div style="display:flex;gap:6px;flex-wrap:wrap">
          <button type="button" class="cm128-mini-btn is-primary" data-cm130-detox-open ${avail ? '' : 'disabled'}>Детокс всем онлайн</button>
          <button type="button" class="cm128-mini-btn" data-cm130-narc-refresh>Обновить</button>
        </div>
      </div>
      ${!avail
        ? `<p class="hint" style="margin:4px 0 10px">${esc(d?.reason || 'Нет связи с игровым сервером R130.')}</p>`
        : (active.length
            ? `<div class="cm130-narc-active-list">${active.map(p => {
                const pid = encodeURIComponent(p.siteUserId || p.uuid);
                return `<div class="cm130-narc-player-row">
                  <div class="cm130-narc-player-top">
                    <img src="/api/v6/skin/${encodeURIComponent(p.uuid)}/avatar" data-cm-head-fallback="1" alt="">
                    <div style="min-width:0;flex:1">
                      <strong style="font-size:13.5px;color:#f4faf7">${esc(p.name)}</strong>
                      <div class="cm129-trip-pill" style="margin-top:2px">${esc(p.tripName || p.tripMode)} · ${Number(p.remainingSec || 0)}с · ${Number(p.grade || 100)}%</div>
                    </div>
                  </div>
                  <div style="display:flex;gap:6px;flex-wrap:wrap">
                    <a class="cm128-mini-btn is-primary" href="#admin/players?player=${pid}&tab=narcotics">Карточка</a>
                    <button type="button" class="cm128-mini-btn" data-cm130-narc-quick-clear="${esc(p.siteUserId || p.uuid)}" data-pname="${esc(p.name)}">Снять эффект</button>
                  </div>
                </div>`;
              }).join('')}</div>`
            : `<p class="hint" style="margin:4px 0 10px">Никто из онлайн-игроков сейчас не находится под действием веществ.</p>`)}
      ${catalog.length ? `
        <details class="cm130-narc-ref"${wasRefOpen ? ' open' : ''}>
          <summary>Справочник 12 актуальных эликсиров R130 (польза + трип) ▾</summary>
          <div class="cm130-narc-ref-grid">
            ${catalog.map(c => `
              <div class="cm130-narc-ref-card">
                <strong><span>${esc(c.name)}</span><span class="cm128-map-meta">${Number(c.baseSec || 45)}с</span></strong>
                <p><b>Польза:</b> ${esc(c.perk || '—')}</p>
                <p class="is-trip"><b>Трип:</b> ${esc(c.trip || '—')}</p>
              </div>`).join('')}
          </div>
        </details>` : ''}`;
  }

  /* =====================================================================
   * 4. NAVIGATION LINKS & DOSSIER GRANT BUTTON INJECTION
   * ===================================================================== */
  function injectNavAndDossierHooks() {
    const r = routeInfo();
    if (r.page !== 'admin' || !window.CM6?.canAdmin?.()) return;

    // 1. Add "Лайв-инвентари" entry right beneath "Игроки и аккаунты" in Admin Sidebar
    const playersLink = document.querySelector('aside a[href="#admin/players"], nav a[href="#admin/players"], .v71-admin-side a[href="#admin/players"], a[href="#admin/players"]');
    if (playersLink && playersLink.parentElement && !document.getElementById('cm128-nav-live-inv')) {
      const a = playersLink.cloneNode(true);
      a.id = 'cm128-nav-live-inv';
      a.setAttribute('href', '#admin/inventories');
      a.classList.remove('active', 'is-active');
      a.removeAttribute('aria-current');
      // Replace label text while preserving icon SVG structure
      const svg = a.querySelector('svg');
      if (svg) {
        svg.innerHTML = '<rect x="3" y="4" width="18" height="16" rx="2" fill="none" stroke="currentColor" stroke-width="1.8"/><path d="M3 10h18M9 10v10M15 10v10" stroke="currentColor" stroke-width="1.6"/>';
      }
      const span = a.querySelector('span:not(.badge)');
      if (span) span.textContent = 'Лайв-инвентари';
      else {
        const last = a.lastChild;
        if (last && last.nodeType === 3) last.textContent = ' Лайв-инвентари';
        else a.appendChild(document.createTextNode(' Лайв-инвентари'));
      }
      playersLink.after(a);
    }
    const navLink = document.getElementById('cm128-nav-live-inv');
    if (navLink) {
      const onInv = r.tab === 'inventories';
      navLink.classList.toggle('active', onInv);
      navLink.classList.toggle('is-active', onInv);
      if (onInv) {
        if (playersLink) playersLink.classList.remove('active', 'is-active');
        // Update page H1 / subtitle / breadcrumb cleanly when on #admin/inventories
        document.querySelectorAll('h1').forEach(h1 => {
          if (h1.textContent.trim() === 'Игроки и аккаунты') {
            h1.textContent = 'Лайв-инвентари игроков';
            const p = h1.nextElementSibling;
            if (p && p.tagName === 'P' && p.textContent.includes('Найди игрока')) {
              p.textContent = 'Живой просмотр инвентарей и эндер-сундуков онлайн-игроков с кэшем 2с без нагрузки на сервер.';
            }
          }
        });
        document.querySelectorAll('header span, .breadcrumb *, .v71-crumb *').forEach(el => {
          if (!el.closest('aside, nav') && el.children.length === 0 && el.textContent.trim() === 'Игроки и аккаунты') {
            el.textContent = 'Лайв-инвентари';
          }
        });
      }
    }

    // 2. Inject "Выдать предмет" quick CTA inside Player Dossier header/actions (fallback if dossier script is cached)
    const dosHead = document.querySelector('.cmdos-head-actions, .cmdos-actions');
    if (dosHead && !dosHead.querySelector('[data-cm128-dossier-grant]')) {
      const pid = routeInfo().params.get('player') || '';
      const pname = document.querySelector('.cmdos-title, .cmdos-head h3, .cmdos-head h2')?.textContent?.trim() || pid;
      if (pid) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'btn primary small';
        btn.dataset.cm128DossierGrant = '1';
        btn.dataset.cm128GrantOpen = '1';
        btn.dataset.uid = pid;
        btn.dataset.name = pname;
        btn.textContent = '+ Выдать предмет';
        dosHead.prepend(btn);
      }
    }

    // 3. Add quick jump button from #admin/players toolbar
    const dirBar = document.querySelector('#cm-adm-dir-root .cm-dir-bar-actions, #cm-adm-dir-root .cm-dir-head-actions');
    if (dirBar && !dirBar.querySelector('[data-cm128-live-inv-link]')) {
      const a = document.createElement('a');
      a.href = '#admin/inventories';
      a.className = 'btn ghost small';
      a.dataset.cm128LiveInvLink = '1';
      a.textContent = 'Лайв-инвентари';
      dirBar.prepend(a);
    }
  }

  /* =====================================================================
   * 5. EVENT DELEGATION (CSP-SAFE) & LIFECYCLE TIMERS
   * ===================================================================== */
  document.addEventListener('error', ev => {
    const img = ev.target;
    if (!(img instanceof HTMLImageElement)) return;
    if (img.dataset.cmHeadFallback && !img.dataset.cm128HeadDone) {
      img.dataset.cm128HeadDone = '1';
      img.src = STEVE_SVG;
      return;
    }
    if (img.dataset.cm128ItemFallback && !img.dataset.cm128FallbackDone) {
      img.dataset.cm128FallbackDone = '1';
      const span = document.createElement('span');
      span.className = 'cm128-slot-abbr';
      span.textContent = img.dataset.cm128ItemFallback;
      img.replaceWith(span);
    }
  }, true);

  document.addEventListener('click', ev => {
    const fly = ev.target.closest('[data-cm128-fly]');
    if (fly) {
      const p = mapState.players.find(x => x.uuid === fly.dataset.cm128Fly);
      flyToMapPlayer(p);
      return;
    }
    if (ev.target.closest('[data-cm128-unfocus]')) {
      mapState.focusedUuid = '';
      renderMapPlayersWidget();
      return;
    }
    if (ev.target.closest('[data-cm128-map-refresh]')) {
      void pollMapPlayers(true);
      return;
    }
    const jump = ev.target.closest('[data-cm128-inv-jump]');
    if (jump) {
      invQuery = jump.dataset.cm128InvJump || '';
      location.hash = '#admin/inventories?q=' + encodeURIComponent(invQuery);
      return;
    }
    const modeBtn = ev.target.closest('[data-cm128-inv-mode]');
    if (modeBtn) {
      invViewMode[modeBtn.dataset.uid] = modeBtn.dataset.cm128InvMode;
      renderLiveInventoriesBody();
      return;
    }
    if (ev.target.closest('#cm128-inv-now')) {
      void fetchLiveInventories(true);
      return;
    }
    if (ev.target.closest('#cm128-inv-auto')) {
      invAuto = !invAuto;
      const b = document.getElementById('cm128-inv-auto');
      if (b) {
        b.classList.toggle('is-primary', invAuto);
        b.textContent = invAuto ? 'Лайв 4с: ВКЛ' : 'Лайв: Пауза';
      }
      return;
    }
    const grantOpen = ev.target.closest('[data-cm128-grant-open]');
    if (grantOpen) {
      void openGrantModal(grantOpen.dataset.uid || '', grantOpen.dataset.name || '');
      return;
    }
    if (ev.target.closest('[data-cm128-gd-close]')) {
      document.getElementById('cm128-grant-dialog')?.close();
      return;
    }
    const catBtn = ev.target.closest('[data-cm128-gd-cat]');
    if (catBtn) {
      grantCat = catBtn.dataset.cm128GdCat;
      renderGrantCatalog();
      return;
    }
    const pickBtn = ev.target.closest('[data-cm128-gd-pick]');
    if (pickBtn) {
      grantSelectedId = pickBtn.dataset.cm128GdPick;
      renderGrantCatalog();
      return;
    }
    const slotEl = ev.target.closest('[data-cm130-slot-edit]');
    if (slotEl) {
      openSlotEditorModal({
        uid: slotEl.dataset.uid,
        name: slotEl.dataset.pname,
        container: slotEl.dataset.container,
        slot: Number(slotEl.dataset.slot),
        itemId: slotEl.dataset.itemId,
        itemName: slotEl.dataset.itemName,
        qty: Number(slotEl.dataset.qty || 1),
        icon: slotEl.dataset.icon || '',
      });
      return;
    }
    if (ev.target.closest('[data-cm130-slot-close]')) {
      document.getElementById('cm130-slot-dialog')?.close();
      return;
    }
    const atab = ev.target.closest('[data-cm130-alerts-tab]');
    if (atab) {
      alertsTab = atab.dataset.cm130AlertsTab || 'all';
      renderAlertsCenter();
      return;
    }
    if (ev.target.closest('[data-cm130-alerts-refresh]')) {
      void pollAlerts(true);
      return;
    }
    const copyTp = ev.target.closest('[data-cm130-copy-tp]');
    if (copyTp) {
      navigator.clipboard?.writeText(copyTp.dataset.cm130CopyTp || '').catch(() => {});
      toast('Команда ' + copyTp.dataset.cm130CopyTp + ' скопирована.');
      return;
    }
    if (ev.target.closest('[data-cm130-detox-open]')) {
      const dlg = ensureDetoxDialog();
      const err = document.getElementById('cm130-detox-err');
      if (err) err.textContent = '';
      dlg.showModal();
      return;
    }
    if (ev.target.closest('[data-cm130-detox-close]')) {
      document.getElementById('cm130-detox-dialog')?.close();
      return;
    }
    if (ev.target.closest('[data-cm130-narc-refresh]')) {
      void pollNarcoticsLive();
      return;
    }
    const qClear = ev.target.closest('[data-cm130-narc-quick-clear]');
    if (qClear) {
      const uid = qClear.dataset.cm130NarcQuickClear;
      const pname = qClear.dataset.pname || uid;
      qClear.disabled = true;
      api(`/api/v6/admin/players/${encodeURIComponent(uid)}/narcotics/clear`, {
        method: 'POST',
        body: { fullDetox: false, reason: 'Снятие эффекта из раздела Эликсиры' },
      }).then(res => {
        toast(res.message || `Эффект снят с ${pname}.`);
        void pollNarcoticsLive();
      }).catch(err => {
        toast(err.message, true);
        qClear.disabled = false;
      });
      return;
    }
  });

  document.addEventListener('keydown', ev => {
    if ((ev.key === 'Enter' || ev.key === ' ') && ev.target?.matches?.('[data-cm130-slot-edit]')) {
      ev.preventDefault();
      ev.target.click();
    }
  });

  document.addEventListener('input', ev => {
    if (ev.target?.id === 'cm128-inv-search') {
      invQuery = ev.target.value;
      renderLiveInventoriesBody();
    } else if (ev.target?.id === 'cm128-gd-search') {
      grantQuery = ev.target.value;
      renderGrantCatalog();
    }
  });

  document.addEventListener('change', ev => {
    if (ev.target?.name === 'deliveryMode' && ev.target.closest('#cm128-gd-form')) {
      const wrap = document.getElementById('cm128-gd-offline-wrap');
      if (wrap) wrap.style.display = ev.target.value === 'inventory' ? 'grid' : 'none';
    }
    if (ev.target?.name === 'slotAction' && ev.target.closest('#cm130-slot-form')) {
      const qWrap = document.getElementById('cm130-slot-qty-wrap');
      const qIn = document.getElementById('cm130-slot-qty');
      const isClear = ev.target.value === 'clear';
      if (qWrap) qWrap.style.opacity = isClear ? '0.45' : '1';
      if (qIn) qIn.disabled = isClear;
    }
  });

  document.addEventListener('submit', async ev => {
    if (ev.target?.id === 'cm130-slot-form') {
      ev.preventDefault();
      if (!slotTarget) return;
      const errEl = document.getElementById('cm130-slot-err');
      const subBtn = document.getElementById('cm130-slot-submit');
      errEl.textContent = '';
      const fd = new FormData(ev.target);
      const action = String(fd.get('slotAction') || 'clear');
      const body = {
        container: slotTarget.container,
        slot: Number(slotTarget.slot),
        action,
        qty: action === 'set_qty' ? Number(fd.get('qty') || 1) : 0,
        reason: String(fd.get('reason') || '').trim(),
      };
      subBtn.disabled = true;
      try {
        const res = await api(`/api/v6/admin/players/${encodeURIComponent(slotTarget.uid)}/inventory/slot`, { method: 'POST', body });
        document.getElementById('cm130-slot-dialog')?.close();
        toast(res.message || 'Слот инвентаря обновлён.');
        if (routeInfo().tab === 'inventories') void fetchLiveInventories(true);
        window.dispatchEvent(new CustomEvent('cm130:slot-edited', { detail: { uid: slotTarget.uid } }));
      } catch (e) {
        errEl.textContent = e.message;
      } finally {
        subBtn.disabled = false;
      }
      return;
    }
    if (ev.target?.id === 'cm130-detox-form') {
      ev.preventDefault();
      const errEl = document.getElementById('cm130-detox-err');
      const subBtn = document.getElementById('cm130-detox-submit');
      errEl.textContent = '';
      const fd = new FormData(ev.target);
      subBtn.disabled = true;
      try {
        const res = await api('/api/v6/admin/narcotics/clear-all', {
          method: 'POST',
          body: {
            fullDetox: fd.get('fullDetox') === 'on',
            reason: String(fd.get('reason') || '').trim(),
            confirmed: true,
          },
        });
        document.getElementById('cm130-detox-dialog')?.close();
        toast(res.message || 'Общий детокс выполнен.');
        void pollNarcoticsLive();
        void pollAlerts(true);
      } catch (e) {
        errEl.textContent = e.message;
      } finally {
        subBtn.disabled = false;
      }
      return;
    }
    if (ev.target?.id !== 'cm128-gd-form') return;
    ev.preventDefault();
    const errEl = document.getElementById('cm128-gd-err');
    const subBtn = document.getElementById('cm128-gd-submit');
    errEl.textContent = '';
    if (!grantSelectedId) { errEl.textContent = 'Выберите предмет из списка.'; return; }
    const fd = new FormData(ev.target);
    const body = {
      itemId: grantSelectedId,
      qty: Number(fd.get('qty') || 1),
      deliveryMode: String(fd.get('deliveryMode') || 'lavka'),
      offlineFallback: String(fd.get('offlineFallback') || 'auto_on_join'),
      reason: String(fd.get('reason') || '').trim(),
    };
    subBtn.disabled = true;
    try {
      const res = await api(`/api/v6/admin/players/${encodeURIComponent(grantTarget.id)}/items/grant`, { method: 'POST', body });
      document.getElementById('cm128-grant-dialog')?.close();
      toast(res.message || 'Предмет выдан.');
      if (routeInfo().tab === 'inventories') void fetchLiveInventories(true);
    } catch (e) {
      errEl.textContent = e.message;
    } finally {
      subBtn.disabled = false;
    }
  });

  function syncTimers() {
    const r = routeInfo();
    injectNavAndDossierHooks();

    // Admin Map live polling (4s, paused when tab hidden)
    if (r.page === 'admin' && r.tab === 'world' && window.CM6?.canAdmin?.()) {
      renderMapPlayersWidget();
      if (!mapTimer) {
        void pollMapPlayers(false);
        mapTimer = setInterval(() => { if (!document.hidden) void pollMapPlayers(false); }, 4000);
      }
    } else if (mapTimer) {
      clearInterval(mapTimer);
      mapTimer = 0;
    }

    // Live Inventories page mount + polling (4s, paused when tab hidden or paused)
    if (r.page === 'admin' && r.tab === 'inventories' && window.CM6?.canAdmin?.()) {
      mountLiveInventoriesPage();
      if (!invTimer) {
        invTimer = setInterval(() => { if (!document.hidden && invAuto) void fetchLiveInventories(false); }, 4000);
      }
    } else if (invTimer) {
      clearInterval(invTimer);
      invTimer = 0;
    }

    // Live Alerts Center on #admin/overview (8s polling while visible)
    if (r.page === 'admin' && r.tab === 'overview' && window.CM6?.canAdmin?.()) {
      renderAlertsCenter();
      if (!alertsTimer) {
        void pollAlerts(false);
        alertsTimer = setInterval(() => { if (!document.hidden) void pollAlerts(false); }, 8000);
      }
    } else if (alertsTimer) {
      clearInterval(alertsTimer);
      alertsTimer = 0;
    }

    // Upgraded #admin/narcotics Live Panel (6s polling while visible)
    if (r.page === 'admin' && r.tab === 'narcotics' && window.CM6?.canAdmin?.()) {
      renderNarcoticsLivePanel();
      if (!narcTimer) {
        void pollNarcoticsLive();
        narcTimer = setInterval(() => { if (!document.hidden) void pollNarcoticsLive(); }, 6000);
      }
    } else if (narcTimer) {
      clearInterval(narcTimer);
      narcTimer = 0;
    }
  }

  let deb = 0;
  function schedule() {
    if (deb) return;
    deb = setTimeout(() => { deb = 0; syncTimers(); }, 70);
  }

  // Bridge postMessage from private BlueMap iframe (click player head or hovercard CTA -> jump straight to dossier!)
  window.addEventListener('message', ev => {
    if (ev.origin !== location.origin) return;
    const msg = ev.data;
    if (!msg || msg.type !== 'cm129-map-player') return;
    if (!window.CM6?.canAdmin?.()) return;
    const pid = String(msg.playerId || msg.uuid || '').trim();
    const pname = String(msg.playerName || '').trim();
    if (!pid && !pname) return;
    if (msg.action === 'inventory') {
      invQuery = pname;
      location.hash = '#admin/inventories?q=' + encodeURIComponent(pname);
      return;
    }
    if (msg.action === 'narcotics') {
      location.hash = '#admin/players?player=' + encodeURIComponent(pid) + '&tab=narcotics';
      return;
    }
    location.hash = '#admin/players?player=' + encodeURIComponent(pid);
  });

  window.addEventListener('hashchange', () => setTimeout(syncTimers, 30));
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      syncTimers();
      new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    syncTimers();
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
  }
})();
