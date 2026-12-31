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

  function renderSlotCell(slot, isHotbar, queryLow) {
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
    const tip = `${name} ×${slot.qty || 1} (${id}${dur})`;
    return `<div class="cm128-slot ${isHotbar ? 'is-hotbar' : ''} ${isCustom ? 'is-custom' : ''} ${matched ? 'is-found' : ''}" title="${esc(tip)}">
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
      if (mode === 'ec') {
        const cells = [];
        for (let i = 0; i < 27; i++) cells.push(renderSlotCell(ecBySlot.get(i), false, q));
        gridHtml = `<div class="cm128-slot-grid">${cells.join('')}</div>`;
      } else {
        const mainCells = [];
        for (let i = 9; i < 36; i++) mainCells.push(renderSlotCell(invBySlot.get(i), false, q));
        for (let i = 0; i < 9; i++) mainCells.push(renderSlotCell(invBySlot.get(i), true, q));
        const armorCells = [39, 38, 37, 36, 40].map(idx => renderSlotCell(invBySlot.get(idx), false, q)).join('');
        gridHtml = `
          <div class="cm128-armor-row">
            <div class="cm128-armor-slots" title="Броня (шлем → ботинки) и левая рука">${armorCells}</div>
            <span class="cm128-map-meta">В руке: <strong>${esc(p.heldName || 'пусто')}</strong></span>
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
  });

  document.addEventListener('submit', async ev => {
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
