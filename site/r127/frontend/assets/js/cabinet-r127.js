/* CopiMine R127 — Personal Cabinet Clean Summary Header & Navigation UX */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  const ROLE_RU = {
    owner: 'Владелец',
    admin: 'Администратор',
    moderator: 'Модератор',
    junior_admin: 'Мл. администратор',
    helper: 'Хелпер',
    player: 'Игрок',
  };

  const ICO = {
    check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5"/></svg>',
    alert: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><path d="M12 8v4m0 4h.01"/></svg>',
    shield: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10"/></svg>',
    copy: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="14" height="14" x="8" y="8" rx="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/></svg>',
    download: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" x2="12" y1="15" y2="3"/></svg>',
  };

  function isCabinetRoute() {
    const h = String(location.hash || '').replace(/^#\/?/, '').split('?')[0];
    return h === 'account' || h.startsWith('account/') || h === 'settings' || h.startsWith('settings/');
  }

  function currentUserObj() {
    return window.CM?.me?.() || window.CMReview?.user || window.CM6?.session?.user || null;
  }

  const FALLBACK_HEAD = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8" shape-rendering="crispEdges"><rect width="8" height="8" fill="#b88463"/><rect width="8" height="2" fill="#3a2315"/><rect y="2" width="1" height="1" fill="#3a2315"/><rect x="7" y="2" width="1" height="1" fill="#3a2315"/><rect x="1" y="4" width="1" height="1" fill="#ffffff"/><rect x="2" y="4" width="1" height="1" fill="#46377b"/><rect x="5" y="4" width="1" height="1" fill="#46377b"/><rect x="6" y="4" width="1" height="1" fill="#ffffff"/><rect x="3" y="5" width="2" height="1" fill="#9a684d"/><rect x="2" y="6" width="4" height="1" fill="#6b4432"/><rect x="2" y="7" width="1" height="1" fill="#6b4432"/><rect x="5" y="7" width="1" height="1" fill="#6b4432"/></svg>');

  function buildAvatarUrl(u) {
    const mc = String(u.minecraftName || u.minecraft_name || '').trim();
    if (mc) return '/api/v6/skin/head/' + encodeURIComponent(mc) + '?size=64';
    return FALLBACK_HEAD;
  }

  function renderCabinetHero(view) {
    const on = isCabinetRoute();
    const u = on ? currentUserObj() : null;
    document.body.classList.toggle('cm-cab-r127-on', Boolean(on && u));
    const existing = document.getElementById('cm-cab-hero');
    if (!on || !u) {
      existing?.remove();
      return;
    }

    const mcName = String(u.minecraftName || u.minecraft_name || '').trim();
    const mcUuid = String(u.minecraftUuid || u.minecraft_uuid || '').trim();
    const linked = Boolean(mcUuid || u.gameLinkVerified);
    const verified = Boolean(u.emailVerified || u.email_verified);
    const role = String(u.role || 'player');
    const displayName = String(u.displayName || u.display_name || u.name || 'Игрок');
    const loginName = String(u.name || '');
    const ar = Number(u.AR ?? u.ar ?? window.CM?.state?.balances?.AR ?? 0);
    const cm = Number(u.CM ?? u.cm ?? window.CM?.state?.balances?.CM ?? 0);

    const sig = JSON.stringify([u.id, displayName, loginName, mcName, linked, verified, role, ar, cm]);
    if (existing && existing.dataset.sig === sig && existing.parentElement === view) return;

    const section = existing || document.createElement('section');
    section.id = 'cm-cab-hero';
    section.className = 'cm-cab-hero';
    section.setAttribute('aria-label', 'Профиль игрока');
    section.dataset.sig = sig;

    section.innerHTML =
      '<div class="cm-cab-id">' +
        '<img class="cm-cab-avatar" data-cm-head-fallback="1" src="' + esc(buildAvatarUrl(u)) + '" width="56" height="56" alt="">' +
        '<div class="cm-cab-meta">' +
          '<div class="cm-cab-title-row">' +
            '<h1 class="cm-cab-name">' + esc(displayName) + '</h1>' +
            (loginName && loginName !== displayName ? '<span class="cm-cab-handle">@' + esc(loginName) + '</span>' : '') +
            (role !== 'player' ? '<span class="cm-cab-pill is-role">' + ICO.shield + esc(ROLE_RU[role] || role) + '</span>' : '') +
          '</div>' +
          '<div class="cm-cab-pills">' +
            (linked && mcName
              ? '<button type="button" class="cm-cab-pill is-ok cm-cab-pill-btn" data-cm-cab-copy="' + esc(mcName) + '" title="Скопировать игровой ник">' + ICO.check + 'Minecraft: ' + esc(mcName) + ' ' + ICO.copy + '</button>'
              : '<a class="cm-cab-pill is-warn" href="#account/link">' + ICO.alert + 'Привязать ник Minecraft</a>') +
            (verified
              ? '<span class="cm-cab-pill is-ok">' + ICO.check + 'Почта подтверждена</span>'
              : '<a class="cm-cab-pill is-warn" href="#settings/connections">' + ICO.alert + 'Подтвердить почту</a>') +
          '</div>' +
        '</div>' +
      '</div>' +
      '<div class="cm-cab-right">' +
        '<div class="cm-cab-balances" aria-label="Балансы">' +
          '<div class="cm-cab-bal"><span>Баланс AR</span><strong>' + ar.toLocaleString('ru-RU') + '</strong></div>' +
          '<div class="cm-cab-bal is-cm"><span>Баланс CM</span><strong>' + cm.toLocaleString('ru-RU') + '</strong></div>' +
        '</div>' +
        '<a class="cm-cab-cta" href="' + (linked ? '#download' : '#account/link') + '">' +
          (linked ? ICO.download + 'Скачать лаунчер' : 'Настроить вход в игру') +
        '</a>' +
      '</div>';

    if (section.parentElement !== view) {
      view.prepend(section);
    }

    // Sync aria-current="page" on active cabinet tabs
    view.querySelectorAll('nav.tabs a').forEach(a => {
      if (a.classList.contains('active')) a.setAttribute('aria-current', 'page');
      else a.removeAttribute('aria-current');
    });
  }

  document.addEventListener('error', ev => {
    const img = ev.target;
    if (img && img.tagName === 'IMG' && img.dataset?.cmHeadFallback === '1' && img.src !== FALLBACK_HEAD) {
      img.src = FALLBACK_HEAD;
    }
  }, true);

  document.addEventListener('click', ev => {
    const btn = ev.target.closest?.('[data-cm-cab-copy]');
    if (!btn) return;
    const txt = btn.dataset.cmCabCopy || '';
    navigator.clipboard?.writeText(txt).then(() => {
      window.CM?.toast?.('Ник «' + txt + '» скопирован.');
    }).catch(() => {});
  });

  let timer = 0;
  function schedule() {
    if (timer) return;
    timer = setTimeout(() => {
      timer = 0;
      const view = document.getElementById('view');
      if (view) renderCabinetHero(view);
    }, 60);
  }

  function boot() {
    const view = document.getElementById('view') || document.body;
    new MutationObserver(muts => {
      if (!isCabinetRoute()) {
        document.body.classList.remove('cm-cab-r127-on');
        document.getElementById('cm-cab-hero')?.remove();
        return;
      }
      for (const m of muts) {
        if (m.target?.closest?.('#cm-cab-hero')) continue;
        schedule();
        break;
      }
    }).observe(view, { childList: true, subtree: true });
    schedule();
  }

  window.addEventListener('hashchange', schedule);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
