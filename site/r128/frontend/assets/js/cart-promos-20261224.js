/* CopiMine Cart-Only Promo Codes + Personal Launcher 100 CM Reward Card (2026-12-24) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  let myCache = null;
  let activeDiscount = null; // { code, discountPct }

  async function csrf() {
    if (window.CM6?.csrf) return window.CM6.csrf;
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin' });
      if (r.ok) { const d = await r.json(); if (d.csrf) return d.csrf; }
    } catch {}
    return '';
  }

  async function api(url, opts = {}) {
    const method = (opts.method || 'GET').toUpperCase();
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (method !== 'GET') {
      headers['Content-Type'] = 'application/json';
      const tok = await csrf();
      if (tok) headers['X-CSRF-Token'] = tok;
    }
    const r = await fetch(url, {
      method,
      credentials: 'same-origin',
      cache: 'no-store',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) {
      const err = new Error(d?.error?.message || d?.message || `Ошибка (${r.status})`);
      err.status = r.status;
      throw err;
    }
    return d;
  }

  function copy(txt, btn) {
    const done = () => {
      if (!btn) return;
      const old = btn.textContent;
      btn.textContent = 'Скопировано';
      setTimeout(() => { btn.textContent = old; }, 1300);
    };
    navigator.clipboard?.writeText(String(txt || '')).then(done).catch(done);
  }

  function fmtDate(ms) {
    if (!ms) return '—';
    try { return new Date(ms).toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }); }
    catch { return ''; }
  }

  /* 1. Single promo input STRICTLY inside #cart */
  function updateCartDiscountPreview(box) {
    const out = box.querySelector('#cm-cart-disc-out');
    if (!out) return;
    if (!activeDiscount) { out.innerHTML = ''; return; }
    const summary = box.closest('.basket-summary');
    const rawNum = (() => {
      const dd = summary?.querySelector('.summary-total strong, .basket-total strong, .detail-specs dd:last-of-type, strong.numeric');
      const txt = (dd?.textContent || '').replace(/\s+/g, '');
      const m = txt.match(/(\d+)/);
      return m ? Number(m[1]) : 0;
    })();
    const pct = activeDiscount.discountPct;
    const saved = rawNum > 0 ? Math.floor((rawNum * pct) / 100) : 0;
    const after = rawNum > 0 ? Math.max(1, rawNum - saved) : 0;
    out.innerHTML =
      `<div class="cm-cart-disc-box">` +
        `<strong>Скидка ${pct}% · ${esc(activeDiscount.code)}</strong>` +
        (rawNum > 0 ? `<div>К оплате: <s>${rawNum}</s> → <b>${after}</b> (−${saved})</div>` : '') +
        `<small style="color:#a7d9be;display:block;margin-top:3px">Процентные скидки включатся вместе с онлайн-оплатой. Бонусы CM начисляются сразу.</small>` +
        `<button type="button" class="btn ghost small" style="margin-top:6px" data-cm-disc-clear>Убрать</button>` +
      `</div>`;
    out.querySelector('[data-cm-disc-clear]')?.addEventListener('click', () => {
      activeDiscount = null;
      updateCartDiscountPreview(box);
    });
  }

  function mountCartPromoBox() {
    const hash = location.hash.replace(/^#\/?/, '').split('?')[0];
    if (hash !== 'cart') return;
    const summary = document.querySelector('.basket-summary');
    if (!summary || document.getElementById('cm-cart-promo-box')) return;

    const box = document.createElement('div');
    box.id = 'cm-cart-promo-box';
    box.className = 'cm-cart-promo';
    const loggedIn = !!(window.CM?.me?.());
    if (!loggedIn) {
      box.innerHTML = `<div class="cm-cart-promo-head">Промокод</div><div class="cm-cart-promo-msg">Войдите в аккаунт, чтобы применить промокод.</div>`;
    } else {
      box.innerHTML =
        `<div class="cm-cart-promo-head">Промокод (бонус CM или скидка %)</div>` +
        `<form class="cm-cart-promo-row" id="cm-cart-promo-form">` +
          `<input type="text" name="code" placeholder="ВВЕДИ КОД" maxlength="32" autocomplete="off" spellcheck="false" required>` +
          `<button type="submit" class="btn primary small">Применить</button>` +
        `</form>` +
        `<div class="cm-cart-promo-msg" id="cm-cart-promo-msg" role="status"></div>` +
        `<div id="cm-cart-disc-out"></div>`;
    }

    const actions = summary.querySelector('.actions, button[data-action="checkout"], .btn.primary');
    if (actions && actions.parentElement === summary) summary.insertBefore(box, actions);
    else summary.appendChild(box);
    updateCartDiscountPreview(box);

    box.querySelector('#cm-cart-promo-form')?.addEventListener('submit', async e => {
      e.preventDefault();
      const form = e.currentTarget;
      const input = form.querySelector('input[name="code"]');
      const msg = box.querySelector('#cm-cart-promo-msg');
      const btn = form.querySelector('button[type="submit"]');
      const code = (input?.value || '').trim().toUpperCase();
      if (!code) return;
      btn.disabled = true;
      msg.className = 'cm-cart-promo-msg';
      msg.textContent = 'Проверка…';
      try {
        const res = await api('/api/v7/promos/redeem', { method: 'POST', body: { code } });
        if (res.kind === 'cart_discount') {
          activeDiscount = { code: res.code, discountPct: res.discountPct };
          msg.className = 'cm-cart-promo-msg is-ok';
          msg.textContent = res.message || `Скидка ${res.discountPct}% применена.`;
          updateCartDiscountPreview(box);
        } else {
          msg.className = 'cm-cart-promo-msg is-ok';
          msg.textContent = res.message || `Начислено +${res.rewardCm} CM.`;
          if (window.CM?.me?.() && typeof res.balanceAfter === 'number') window.CM.me().CM = res.balanceAfter;
          if (input) input.value = '';
          window.CM?.toast?.(res.message || `+${res.rewardCm} CM`);
        }
      } catch (err) {
        msg.className = 'cm-cart-promo-msg is-err';
        msg.textContent = err.message;
      } finally {
        btn.disabled = false;
      }
    });
  }

  /* 2. Profile #account/promos -> read-only personal codes (e.g. 100 CM launcher reward) + history; NO input! */
  async function loadMyPromos(box) {
    try {
      myCache = await api('/api/v7/promos/my');
      const assigned = myCache.assigned || [];
      const reds = myCache.redemptions || [];
      const aHost = box.querySelector('#cm-assigned-list');
      const rHost = box.querySelector('#cm-redeemed-list');
      if (aHost) {
        aHost.innerHTML = assigned.length
          ? assigned.map(a =>
              `<div class="cm-assigned-card">` +
                `<div><span class="cm-assigned-code">${esc(a.code)}</span>` +
                `<div style="font-size:12px;color:#dce8e3;margin-top:5px">${a.kind === 'cart_discount' ? `Скидка ${a.discountPct}% в корзине` : `+${a.rewardCm} CM`} · <small style="color:#8ca49b">${esc(a.note || 'Личный код')}</small></div></div>` +
                `<div style="display:flex;gap:6px;flex-wrap:wrap">` +
                  (a.used ? `<span class="hint">Использован</span>` : `<button type="button" class="btn ghost small" data-cp-code="${esc(a.code)}">Копировать</button><a class="btn primary small" href="#cart">В корзину</a>`) +
                `</div>` +
              `</div>`
            ).join('')
          : `<p class="hint">Личных кодов пока нет. Войдите через лаунчер CopiMine и запустите игру — в профиль придёт код на 100 CM.</p>`;
        aHost.querySelectorAll('[data-cp-code]').forEach(b => b.addEventListener('click', () => copy(b.dataset.cpCode, b)));
      }
      if (rHost) {
        rHost.innerHTML = reds.length
          ? reds.map(r => `<div class="cm-promo-row"><div><code>${esc(r.code)}</code><small class="hint" style="display:block">${fmtDate(r.redeemedAt)}</small></div><strong>+${esc(r.rewardCm)} CM</strong></div>`).join('')
          : `<p class="hint">Активаций пока нет.</p>`;
      }
    } catch (e) {
      const aHost = box.querySelector('#cm-assigned-list');
      if (aHost) aHost.innerHTML = `<p role="alert">${esc(e.message)}</p>`;
    }
  }

  function patchPromoPages() {
    const raw = location.hash.replace(/^#\/?/, '').split('?')[0];

    // Strip promo input form from #donate -> clean link to #cart
    if (raw === 'donate') {
      const oldBox = document.querySelector('[data-cm-promo-box]');
      if (oldBox && oldBox.querySelector('[data-cm-promo-form]')) {
        oldBox.innerHTML = `<h3>Промокоды</h3><p>Все промокоды вводятся в корзине.</p><a class="btn ghost small" href="#cart">Открыть корзину</a>`;
      }
    }

    // Replace input form in #account/promos or #promos with read-only "Мои промокоды"
    if (raw === 'account/promos' || raw === 'promos') {
      const panel = document.querySelector('.cm-promo-panel');
      if (panel && !panel.dataset.cartOnlyV2) {
        panel.dataset.cartOnlyV2 = '1';
        panel.innerHTML =
          `<section class="panel">` +
            `<div class="panel-head"><div><h3>Личные промокоды</h3><p class="hint">Все промокоды вводятся только в корзине.</p></div><a class="btn primary small" href="#cart">Открыть корзину</a></div>` +
            `<div id="cm-assigned-list" class="mt12"><p class="hint">Загрузка…</p></div>` +
          `</section>` +
          `<section class="panel mt">` +
            `<h3>История активаций</h3>` +
            `<div id="cm-redeemed-list" class="mt12"><p class="hint">Загрузка…</p></div>` +
          `</section>`;
        loadMyPromos(panel);
      }
    }

    // Add discount % selector to #admin/promos form if mounted
    if (raw.startsWith('admin/promos')) {
      const form = document.querySelector('[data-cm-admin-promo-create]');
      if (form && !form.querySelector('select[name="kind"]')) {
        const grid = form.querySelector('.cm-promo-admin-grid');
        if (grid) {
          const wrap = document.createElement('label');
          wrap.className = 'field';
          wrap.innerHTML = `Тип<select name="kind"><option value="cm_reward">Бонус CM</option><option value="cart_discount">Скидка % (корзина)</option></select>`;
          grid.prepend(wrap);
          const dWrap = document.createElement('label');
          dWrap.className = 'field';
          dWrap.innerHTML = `Скидка, %<input name="discountPct" type="number" min="0" max="90" value="0">`;
          grid.appendChild(dWrap);
          const sel = wrap.querySelector('select');
          const rIn = form.querySelector('input[name="rewardCm"]');
          if (rIn) rIn.min = '0';
          sel.addEventListener('change', () => {
            const isDisc = sel.value === 'cart_discount';
            if (rIn) rIn.required = !isDisc;
            dWrap.querySelector('input').required = isDisc;
          });
          form.addEventListener('submit', async ev => {
            ev.preventDefault();
            ev.stopImmediatePropagation();
            const fd = new FormData(form);
            const btn = form.querySelector('button[type="submit"]');
            if (btn) btn.disabled = true;
            try {
              await api('/api/v6/admin/promos', {
                method: 'POST',
                body: {
                  code: String(fd.get('code') || '').trim().toUpperCase(),
                  kind: String(fd.get('kind') || 'cm_reward'),
                  rewardCm: Number(fd.get('rewardCm') || 0),
                  discountPct: Number(fd.get('discountPct') || 0),
                  maxUses: Number(fd.get('maxUses') || 1),
                  note: String(fd.get('note') || '').trim(),
                  isSecret: !!fd.get('isSecret'),
                },
              });
              form.reset();
              window.CM?.toast?.('Промокод создан.');
              document.querySelector('[data-cm-promo-refresh]')?.click();
            } catch (e) { window.CM?.toast?.(e.message, true); }
            finally { if (btn) btn.disabled = false; }
          }, true);
        }
      }
      // Also render discount % cleanly inside table cells where rewardCm == 0
      document.querySelectorAll('.cm-promo-admin-table tbody tr').forEach(tr => {
        const strong = tr.querySelector('td:nth-child(2) strong');
        if (strong && strong.textContent.trim() === '+0 CM') strong.textContent = 'Скидка %';
      });
    }
  }

  let t = 0;
  function sched() {
    if (t) return;
    t = setTimeout(() => {
      t = 0;
      mountCartPromoBox();
      patchPromoPages();
    }, 100);
  }
  window.addEventListener('hashchange', sched);
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      sched();
      new MutationObserver(sched).observe(document.getElementById('view') || document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    sched();
    new MutationObserver(sched).observe(document.getElementById('view') || document.body, { childList: true, subtree: true });
  }
})();
