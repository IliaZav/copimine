/* CopiMine R129 — Admin BlueMap Interactive Player Heads, Trails Refresh & Dossier Hovercard
 * Loaded ONLY inside /maps/private/{version}/settings.json["scripts"] (never on public map).
 */
(function () {
  'use strict';

  const DIM_RU = { overworld: 'Обычный мир', nether: 'Незер', end: 'Энд' };
  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  const playersByUuid = new Map();
  let activeUuid = '';
  let hideTimer = 0;
  let cardEl = null;
  let supportsHintPopover = false;

  function ensureCard() {
    if (cardEl && cardEl.isConnected) return cardEl;
    cardEl = document.createElement('div');
    cardEl.id = 'cm129-bm-hovercard';
    cardEl.setAttribute('role', 'dialog');
    cardEl.setAttribute('aria-label', 'Карточка игрока на карте');
    try {
      cardEl.setAttribute('popover', 'hint');
      supportsHintPopover = typeof cardEl.showPopover === 'function' && cardEl.popover === 'hint';
      if (!supportsHintPopover) cardEl.removeAttribute('popover');
    } catch (_) {
      supportsHintPopover = false;
      cardEl.removeAttribute('popover');
    }
    cardEl.addEventListener('pointerenter', cancelHide);
    cardEl.addEventListener('pointerleave', scheduleHide);
    cardEl.addEventListener('click', ev => {
      const btn = ev.target.closest('[data-cm129-action]');
      if (!btn) return;
      ev.preventDefault();
      ev.stopPropagation();
      const p = playersByUuid.get(btn.dataset.uuid || activeUuid);
      if (!p) return;
      notifyParent(btn.dataset.cm129Action, p);
      hideCard();
    });
    document.body.appendChild(cardEl);
    return cardEl;
  }

  function notifyParent(action, player) {
    try {
      window.parent.postMessage({
        type: 'cm129-map-player',
        action: action || 'dossier',
        uuid: String(player.uuid || ''),
        playerId: String(player.siteUserId || player.uuid || ''),
        playerName: String(player.name || ''),
      }, window.location.origin);
    } catch (_) {}
  }

  function extractUuid(markerEl) {
    if (!markerEl) return '';
    const id = String(markerEl.id || '');
    const m = id.match(/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/i);
    if (m) return m[1].toLowerCase();
    const img = markerEl.querySelector('img');
    if (img && img.src) {
      const im = img.src.match(/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/i);
      if (im) return im[1].toLowerCase();
    }
    const nm = markerEl.querySelector('.bm-player-name')?.textContent?.trim()?.toLowerCase();
    if (nm) {
      for (const p of playersByUuid.values()) {
        if (String(p.name || '').toLowerCase() === nm) return String(p.uuid).toLowerCase();
      }
    }
    return '';
  }

  function positionCard(anchorRect, card) {
    const pad = 10;
    const vw = window.innerWidth || 800;
    const vh = window.innerHeight || 600;
    const cw = card.offsetWidth || 286;
    const ch = card.offsetHeight || 220;
    let left = anchorRect.right + 12;
    if (left + cw + pad > vw) left = anchorRect.left - cw - 12;
    if (left < pad) left = Math.max(pad, Math.min(vw - cw - pad, anchorRect.left + anchorRect.width / 2 - cw / 2));
    let top = anchorRect.top - 10;
    if (top + ch + pad > vh) top = vh - ch - pad;
    if (top < pad) top = pad;
    card.style.left = Math.round(left) + 'px';
    card.style.top = Math.round(top) + 'px';
  }

  function renderCardContent(p, markerEl) {
    const card = ensureCard();
    const uid = String(p.uuid || '');
    const imgSrc = markerEl?.querySelector('img')?.src || (`/api/v6/skin/${encodeURIComponent(uid)}/avatar`);
    const dimLabel = DIM_RU[p.dim] || p.dim || 'overworld';
    const x = Math.round(Number(p.x) || 0);
    const y = Math.round(Number(p.y) || 64);
    const z = Math.round(Number(p.z) || 0);
    const hp = Math.round((Number(p.hp) || 0) * 10) / 10;
    const maxHp = Math.round(Number(p.maxHp) || 20);
    const ping = Math.round(Number(p.ping) || 0);
    const trailLen = Array.isArray(p.trail) ? p.trail.length : 0;
    const tripHtml = p.tripActive
      ? `<div class="cm129-hc-trip"><strong>Активный трип: ${esc(p.tripName || p.tripMode)}</strong> · ${Number(p.tripRemainingSec || 0)} с · чистота ${Number(p.tripGrade || 0)}%</div>`
      : `<div class="cm129-hc-trip is-sober">Эффектов варки нет · резонанс ${Number(p.resonanceLoad || 0)}%</div>`;

    card.innerHTML = `
      <div class="cm129-hc-head">
        <img src="${esc(imgSrc)}" width="36" height="36" alt="">
        <div class="cm129-hc-title">
          <div class="cm129-hc-name">${esc(p.name || 'Игрок')}</div>
          <div class="cm129-hc-sub">
            <span>${esc(dimLabel)}</span>
            <span>·</span>
            <span>${esc(p.gamemode || 'survival')}</span>
            ${p.vanished ? '<span>· Vanish</span>' : ''}
            ${p.frozen ? '<span>· Заморожен</span>' : ''}
          </div>
        </div>
      </div>
      <div class="cm129-hc-stats">
        <div class="cm129-hc-stat"><span>Координаты</span><strong>${x}, ${y}, ${z}</strong></div>
        <div class="cm129-hc-stat"><span>Здоровье · Пинг</span><strong>${hp}/${maxHp} HP · ${ping} мс</strong></div>
        <div class="cm129-hc-stat"><span>В руке</span><strong>${esc(p.heldName || 'Пусто')}</strong></div>
        <div class="cm129-hc-stat"><span>След на карте</span><strong>${trailLen} точек</strong></div>
      </div>
      ${tripHtml}
      <div class="cm129-hc-actions">
        <button type="button" class="cm129-hc-btn is-primary" data-cm129-action="dossier" data-uuid="${esc(uid)}">Открыть карточку игрока</button>
        <button type="button" class="cm129-hc-btn" data-cm129-action="narcotics" data-uuid="${esc(uid)}">Наркотики и эффекты</button>
        <button type="button" class="cm129-hc-btn" data-cm129-action="inventory" data-uuid="${esc(uid)}">Инвентарь</button>
      </div>`;
  }

  function showCardFor(markerEl) {
    cancelHide();
    const uid = extractUuid(markerEl);
    if (!uid) return;
    const p = playersByUuid.get(uid);
    if (!p) return;
    activeUuid = uid;
    const card = ensureCard();
    renderCardContent(p, markerEl);
    if (supportsHintPopover) {
      try { if (!card.matches(':popover-open')) card.showPopover(); } catch (_) {}
    }
    card.classList.add('is-open');
    positionCard(markerEl.getBoundingClientRect(), card);
  }

  function cancelHide() {
    if (hideTimer) {
      clearTimeout(hideTimer);
      hideTimer = 0;
    }
  }

  function scheduleHide() {
    cancelHide();
    hideTimer = setTimeout(hideCard, 220);
  }

  function hideCard() {
    cancelHide();
    activeUuid = '';
    if (!cardEl) return;
    cardEl.classList.remove('is-open');
    if (supportsHintPopover) {
      try { if (cardEl.matches(':popover-open')) cardEl.hidePopover(); } catch (_) {}
    }
  }

  function decorateMarkers() {
    document.querySelectorAll('.bm-marker-player').forEach(el => {
      if (!el.dataset.cm129Wired) {
        el.dataset.cm129Wired = '1';
        el.setAttribute('tabindex', '0');
        el.setAttribute('role', 'button');
        el.addEventListener('pointerenter', () => showCardFor(el));
        el.addEventListener('pointerleave', scheduleHide);
        el.addEventListener('focus', () => showCardFor(el));
        el.addEventListener('blur', scheduleHide);
        el.addEventListener('click', ev => {
          const uid = extractUuid(el);
          const p = playersByUuid.get(uid);
          if (!p) return;
          ev.preventDefault();
          ev.stopPropagation();
          notifyParent('dossier', p);
        });
        el.addEventListener('keydown', ev => {
          if (ev.key === 'Enter' || ev.key === ' ') {
            const uid = extractUuid(el);
            const p = playersByUuid.get(uid);
            if (!p) return;
            ev.preventDefault();
            notifyParent('dossier', p);
          }
        });
      }
      const uid = extractUuid(el);
      const p = playersByUuid.get(uid);
      if (p) {
        el.classList.toggle('cm129-tripping', !!p.tripActive);
        el.classList.toggle('cm129-vanished', !!p.vanished);
        el.setAttribute('aria-label', `${p.name}: открыть карточку игрока`);
      }
    });
  }

  async function syncLivePlayers() {
    if (document.hidden) return;
    try {
      const r = await fetch('/api/v6/admin/map/players', { credentials: 'same-origin', cache: 'no-store' });
      if (!r.ok) return;
      const d = await r.json();
      playersByUuid.clear();
      for (const p of (d.players || [])) {
        if (p && p.uuid) playersByUuid.set(String(p.uuid).toLowerCase(), p);
      }
      decorateMarkers();
      // Keep open hovercard live-updated
      if (activeUuid && cardEl && (cardEl.classList.contains('is-open') || cardEl.matches(':popover-open'))) {
        const p = playersByUuid.get(activeUuid);
        const mk = document.querySelector(`[id*="${activeUuid}"].bm-marker-player`);
        if (p && mk) {
          renderCardContent(p, mk);
          positionCard(mk.getBoundingClientRect(), cardEl);
        } else if (!p) {
          hideCard();
        }
      }
      // Ask BlueMap to refresh live markers (trails + players) smoothly when API is exposed
      try { window.bluemap?.mapViewer?.markers?.update?.(); } catch (_) {}
    } catch (_) {}
  }

  document.addEventListener('keydown', ev => {
    if (ev.key === 'Escape') hideCard();
  });

  const mo = new MutationObserver(() => decorateMarkers());
  function boot() {
    ensureCard();
    mo.observe(document.body, { childList: true, subtree: true });
    void syncLivePlayers();
    setInterval(syncLivePlayers, 3000);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }
})();
