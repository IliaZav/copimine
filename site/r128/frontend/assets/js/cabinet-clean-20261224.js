/* Clean Account Promos Tab + Badge + Admin Agent Tokens Panel (2026-12-24) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  let unusedCount = -1;
  let fetchingCount = false;

  async function csrf() {
    if (window.CM6?.csrf) return window.CM6.csrf;
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin' });
      if (r.ok) { const d = await r.json(); if (d.csrf) return d.csrf; }
    } catch {}
    return '';
  }

  async function refreshPromoBadge() {
    if (fetchingCount || !window.CM?.me?.()) return;
    fetchingCount = true;
    try {
      const r = await fetch('/api/v7/promos/my', { credentials: 'same-origin', cache: 'no-store' });
      if (!r.ok) return;
      const d = await r.json();
      const arr = Array.isArray(d.assigned) ? d.assigned : [];
      unusedCount = arr.filter(a => !a.used && a.enabled).length;
      document.querySelectorAll('.cm-promos-tab .cm-tab-badge').forEach(el => el.remove());
      if (unusedCount > 0) {
        document.querySelectorAll('.cm-promos-tab').forEach(a => {
          const b = document.createElement('span');
          b.className = 'cm-tab-badge';
          b.textContent = String(unusedCount);
          a.appendChild(b);
        });
      }
    } catch {} finally {
      fetchingCount = false;
    }
  }

  function injectPromosAccountTab() {
    const raw = location.hash.replace(/^#\/?/, '').split('?')[0];
    if (!raw.startsWith('account') && raw !== 'promos') return;
    document.querySelectorAll('nav.tabs').forEach(nav => {
      if (nav.querySelector('a[href="#account/promos"]')) return;
      const a = document.createElement('a');
      a.href = '#account/promos';
      a.className = 'cm-promos-tab' + (raw === 'account/promos' || raw === 'promos' ? ' active' : '');
      a.dataset.cmuxIco = '1';
      const ico = document.createElement('img');
      ico.className = 'cm-mc-icon cmux-tab-ico';
      ico.src = '/assets/mc-pack/items/name_tag.png';
      ico.width = 18;
      ico.height = 18;
      ico.alt = '';
      a.appendChild(ico);
      a.appendChild(document.createTextNode('Промокоды'));
      if (unusedCount > 0) {
        const b = document.createElement('span');
        b.className = 'cm-tab-badge';
        b.textContent = String(unusedCount);
        a.appendChild(b);
      }
      const pushRight = nav.querySelector('.push-right');
      if (pushRight) nav.insertBefore(a, pushRight);
      else nav.appendChild(a);
    });
    if (unusedCount === -1) refreshPromoBadge();

    // Update active state when navigating tabs
    document.querySelectorAll('nav.tabs a.cm-promos-tab').forEach(a => {
      a.classList.toggle('active', raw === 'account/promos' || raw === 'promos');
    });
  }

  /* Handle ?next=account/promos after login/register from /teapot */
  function checkNextRedirect() {
    const params = new URLSearchParams((location.hash.split('?')[1]) || '');
    const next = params.get('next');
    if (next === 'account/promos' && window.CM?.me?.()) {
      unusedCount = -1;
      location.hash = '#account/promos';
    }
  }

  /* Owner-only Agent API Tokens management inside #admin/launcher */
  const ALL_SCOPES = [
    ['status:read', 'Чтение статуса'],
    ['mod:publish', 'Мод и войсчат'],
    ['packs:publish', 'Шейдеры / паки / доп. моды'],
    ['launcher:publish', 'Обновление лаунчера'],
    ['server:deploy', 'Очередь деплоя на сервер'],
  ];

  async function renderAgentTokens(wrap, rawCreated) {
    try {
      const r = await fetch('/api/v6/admin/agent-tokens', { credentials: 'same-origin' });
      if (r.status === 403 || r.status === 401) { wrap.remove(); return; }
      const d = await r.json();
      const rows = d.tokens || [];
      wrap.innerHTML =
        `<h3>Токены агента (автообновление модов и паков)</h3>` +
        `<p style="font-size:12px;color:#8e9aac;margin:0 0 8px">Ключ показывается один раз. В БД хранится только SHA-256.</p>` +
        (rawCreated ? `<div class="cm-agt-raw"><code>${esc(rawCreated)}</code><button type="button" class="cm-cr-btn" data-cp-raw>Скопировать</button></div>` : '') +
        `<form class="cm-agt-form" id="cm-agt-form">` +
          `<input type="text" name="name" class="cm-cr-sel" placeholder="Название (например release-agent)" required minlength="2" maxlength="64" style="min-width:240px">` +
          `<div class="cm-agt-scopes">` +
            ALL_SCOPES.map(([k, l]) => `<label><input type="checkbox" name="scope" value="${k}" checked> ${l}</label>`).join('') +
          `</div>` +
          `<button type="submit" class="cm-cr-btn" style="background:#2d8a4e;color:#fff;border-color:#124222">Создать токен</button>` +
        `</form>` +
        `<div class="cm-cr-tbl-wrap"><table class="cm-agt-tbl"><thead><tr><th>Имя</th><th>Префикс</th><th>Права</th><th>Статус</th><th></th></tr></thead><tbody>` +
        (rows.length ? rows.map(t =>
          `<tr><td>${esc(t.name)}</td><td><code>${esc(t.token_prefix)}</code></td><td><small>${esc(t.scopes)}</small></td>` +
          `<td>${t.revoked_s ? 'Отозван' : 'Активен'}</td>` +
          `<td>${t.revoked_s ? '' : `<button type="button" class="cm-cr-btn" data-rev-tok="${esc(t.id)}">Отозвать</button>`}</td></tr>`
        ).join('') : `<tr><td colspan="5" style="color:#7d8b9d;text-align:center;padding:12px">Токенов пока нет.</td></tr>`) +
        `</tbody></table></div>`;

      wrap.querySelector('[data-cp-raw]')?.addEventListener('click', ev => {
        navigator.clipboard?.writeText(rawCreated).catch(() => {});
        ev.currentTarget.textContent = 'Скопировано';
      });
      wrap.querySelector('#cm-agt-form')?.addEventListener('submit', async e => {
        e.preventDefault();
        const fd = new FormData(e.currentTarget);
        const name = String(fd.get('name') || '').trim();
        const scopes = fd.getAll('scope');
        const tok = await csrf();
        const cr = await fetch('/api/v6/admin/agent-tokens', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok },
          body: JSON.stringify({ name, scopes }),
        });
        const cd = await cr.json().catch(() => ({}));
        if (!cr.ok) { window.CM?.toast?.(cd?.error?.message || 'Ошибка', true); return; }
        renderAgentTokens(wrap, cd.token);
      });
      wrap.querySelectorAll('[data-rev-tok]').forEach(b => b.addEventListener('click', async () => {
        if (!confirm('Отозвать токен агента?')) return;
        const tok = await csrf();
        const rr = await fetch(`/api/v6/admin/agent-tokens/${encodeURIComponent(b.dataset.revTok)}`, {
          method: 'DELETE',
          credentials: 'same-origin',
          headers: { 'X-CSRF-Token': tok },
        });
        if (rr.ok) renderAgentTokens(wrap, '');
      }));
    } catch {}
  }

  function mountAdminAgentTokens() {
    const hash = location.hash.replace(/^#/, '');
    if (!hash.startsWith('admin/launcher')) return;
    const host = document.getElementById('cm-admin-launcher-host');
    if (!host || document.getElementById('cm-admin-agent-tokens')) return;
    const wrap = document.createElement('section');
    wrap.id = 'cm-admin-agent-tokens';
    wrap.className = 'cm-agt-wrap';
    host.appendChild(wrap);
    renderAgentTokens(wrap, '');
  }

  let t = 0;
  function sched() {
    if (t) return;
    t = setTimeout(() => {
      t = 0;
      checkNextRedirect();
      injectPromosAccountTab();
      mountAdminAgentTokens();
    }, 100);
  }
  window.addEventListener('hashchange', () => { unusedCount = -1; sched(); });
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      sched();
      new MutationObserver(sched).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    sched();
    new MutationObserver(sched).observe(document.body, { childList: true, subtree: true });
  }
})();
