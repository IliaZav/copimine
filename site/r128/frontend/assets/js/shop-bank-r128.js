/* CopiMine R128: Website Pixel-Art Lavka & Bank Enhancement + Fresh CM/AR Balance Checkout Fix */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const num = n => Number(n || 0).toLocaleString('ru-RU');

  let econCache = { at: 0, ar: null, cm: null, pending: 0 };

  async function syncBalances(force = false) {
    if (!window.CM?.me?.()) return econCache;
    if (!force && Date.now() - econCache.at < 8000 && econCache.ar !== null) return econCache;
    try {
      const [eco, ord] = await Promise.all([
        fetch('/api/v7/economy', { credentials: 'same-origin' }).then(r => r.ok ? r.json() : null).catch(() => null),
        fetch('/api/v7/shop/orders', { credentials: 'same-origin' }).then(r => r.ok ? r.json() : null).catch(() => null),
      ]);
      const ar = Number(eco?.balance ?? ord?.balance ?? window.CM?.me?.()?.AR ?? 0);
      const cm = Number(eco?.donation ?? ord?.cmBalance ?? window.CM?.me?.()?.CM ?? 0);
      const pending = Array.isArray(ord?.orders) ? ord.orders.filter(o => o.claimable).length : 0;
      econCache = { at: Date.now(), ar, cm, pending };
      // Keep CM.me() and CMPlayerUX in sync so CM checkout never sees a stale 0 balance!
      const me = window.CM?.me?.();
      if (me) {
        me.AR = ar;
        me.CM = cm;
      }
      if (window.CMPlayerUX?.state) {
        window.CMPlayerUX.state.cmBalance = cm;
        window.CMPlayerUX.state.arBalance = ar;
      }
    } catch (_) {}
    return econCache;
  }

  // Fix R128: Ensure checkout ALWAYS syncs fresh AR & CM balances from /api/v7/economy before computing `enough`!
  function patchCheckoutHandler() {
    const H = window.CM?.handlers;
    if (!H || !H.checkout || H.checkout.__cm128Patched) return;
    const orig = H.checkout;
    const wrapped = async function (btn, ev) {
      if (window.CM?.me?.()) {
        await syncBalances(true);
      }
      return orig.call(this, btn, ev);
    };
    wrapped.__cm128Patched = true;
    H.checkout = wrapped;
  }

  function routeInfo() {
    const raw = (location.hash || '').replace(/^#/, '');
    const [path, qs = ''] = raw.split('?');
    const parts = path.split('/');
    return { page: parts[0] || 'home', tab: parts[1] || '', params: new URLSearchParams(qs) };
  }

  function injectPixelArtBanner() {
    patchCheckoutHandler();
    const r = routeInfo();
    const isShop = r.page === 'shop';
    const isDonate = r.page === 'donate' || (isShop && r.params.get('currency') === 'CM');
    const isBank = r.page === 'bank' || (r.page === 'account' && (r.tab === 'bank' || r.tab === 'transfers'));
    const existing = document.getElementById('cm128-px-banner');
    // Never show Shop/Bank banner on auth gate screens (e.g. unauthenticated redirect from #account/transfers)
    if ((!isShop && !isDonate && !isBank) || document.querySelector('form[data-form="v7-login"], #cm-reg-form')) {
      if (existing) existing.remove();
      return;
    }

    const host = document.querySelector('#view .container, #view main, #view');
    if (!host) return;
    const me = window.CM?.me?.();
    const key = (isBank ? 'bank' : isDonate ? 'cm' : 'shop') + (me ? ':in' : ':out');
    let banner = existing;
    if (banner && banner.dataset.mode === key) {
      // Refresh balances silently inside existing banner
      const arEl = banner.querySelector('[data-cm128-bal="ar"]');
      const cmEl = banner.querySelector('[data-cm128-bal="cm"]');
      if (arEl && econCache.ar !== null) arEl.textContent = num(econCache.ar) + ' AR';
      if (cmEl && econCache.cm !== null) cmEl.textContent = num(econCache.cm) + ' CM';
      return;
    }
    if (banner) banner.remove();

    const ar = econCache.ar ?? me?.AR ?? 0;
    const cm = econCache.cm ?? me?.CM ?? 0;

    banner = document.createElement('section');
    banner.id = 'cm128-px-banner';
    banner.dataset.mode = key;
    banner.className = 'cm128-px-banner ' + (isBank ? 'is-bank' : isDonate ? 'is-cm' : 'is-shop');

    if (isBank) {
      banner.innerHTML = `
        <div class="cm128-px-badge"><img src="/assets/px-r128/bank-emblem.png" alt="Банк посёлка"></div>
        <div class="cm128-px-banner-copy">
          <h2>Банк посёлка CopiMine</h2>
          <p>Переводы AR без комиссии, пополнение купюрами через игровой терминал банка и единый счёт для покупок в Лавке.</p>
        </div>
        <div class="cm128-px-banner-right">
          <div class="cm128-px-blocks" title="Игровой банковский терминал и прилавок лавки">
            <img src="/assets/px-r128/block-bank-terminal.png" alt="Банкомат">
            <img src="/assets/px-r128/block-shop-counter.png" alt="Лавка">
          </div>
          ${me ? `<span class="cm128-bal-pill is-ar"><img class="cm128-coin-inline" src="/assets/px-r128/coin-ar.png" alt=""><span data-cm128-bal="ar">${num(ar)} AR</span></span>
          <span class="cm128-bal-pill is-cm"><img class="cm128-coin-inline" src="/assets/px-r128/coin-cm.png" alt=""><span data-cm128-bal="cm">${num(cm)} CM</span></span>` : ''}
        </div>`;
    } else if (isDonate) {
      banner.innerHTML = `
        <div class="cm128-px-badge"><img src="/assets/px-r128/donate-emblem.png" alt="Реликвии CM"></div>
        <div class="cm128-px-banner-copy">
          <h2>Лавка реликвий CM</h2>
          <p>Покупайте за CM на сайте или прямо у прилавка Лавки в игре (/cmshop → Витрина CM). Все покупки сразу доступны во вкладке «Выдача».</p>
        </div>
        <div class="cm128-px-banner-right">
          <a class="cm128-bal-pill is-ar" href="#shop" style="text-decoration:none"><img class="cm128-coin-inline" src="/assets/px-r128/coin-ar.png" alt="">Витрина AR</a>
          ${me ? `<span class="cm128-bal-pill is-cm"><img class="cm128-coin-inline" src="/assets/px-r128/coin-cm.png" alt=""><span data-cm128-bal="cm">${num(cm)} CM</span></span>` : ''}
          ${me && econCache.pending > 0 ? `<a class="cm128-bal-pill is-ar" href="#account/orders" style="text-decoration:none"><img class="cm128-coin-inline" src="/assets/px-r128/delivery-crate.png" alt="">К выдаче: ${econCache.pending}</a>` : ''}
        </div>`;
    } else {
      banner.innerHTML = `
        <div class="cm128-px-badge"><img src="/assets/px-r128/shop-emblem.png" alt="Лавка AR"></div>
        <div class="cm128-px-banner-copy">
          <h2>Лавка посёлка CopiMine</h2>
          <p>Артефакты за AR и реликвии за CM. Оплачивайте на сайте или прямо в игровой Лавке (/cmshop) — купленные предметы ждут вас у прилавка.</p>
        </div>
        <div class="cm128-px-banner-right">
          <div class="cm128-px-blocks" title="Прилавок Лавки и посылка к выдаче">
            <img src="/assets/px-r128/block-shop-counter.png" alt="Лавка">
            <img src="/assets/px-r128/delivery-crate.png" alt="Выдача">
          </div>
          ${me ? `<span class="cm128-bal-pill is-ar"><img class="cm128-coin-inline" src="/assets/px-r128/coin-ar.png" alt=""><span data-cm128-bal="ar">${num(ar)} AR</span></span>
          <span class="cm128-bal-pill is-cm"><img class="cm128-coin-inline" src="/assets/px-r128/coin-cm.png" alt=""><span data-cm128-bal="cm">${num(cm)} CM</span></span>` : ''}
        </div>`;
    }

    const firstHeading = host.querySelector('.section-head, .shop-head, .bank-head, h1');
    if (firstHeading && firstHeading.parentElement === host) {
      host.insertBefore(banner, firstHeading);
    } else {
      host.prepend(banner);
    }

    // Replace old tiny ar-ore.png icons with our crisp pixel-art AR crystal coin
    document.querySelectorAll('img.money-icon[src*="ar-ore.png"]').forEach(img => {
      if (!img.dataset.cm128Coin) {
        img.dataset.cm128Coin = '1';
        img.src = '/assets/px-r128/coin-ar.png';
        img.classList.add('cm128-coin-inline');
      }
    });

    if (me) {
      void syncBalances(false).then(() => {
        const b = document.getElementById('cm128-px-banner');
        if (!b) return;
        const aEl = b.querySelector('[data-cm128-bal="ar"]');
        const cEl = b.querySelector('[data-cm128-bal="cm"]');
        if (aEl && econCache.ar !== null) aEl.textContent = num(econCache.ar) + ' AR';
        if (cEl && econCache.cm !== null) cEl.textContent = num(econCache.cm) + ' CM';
      });
    }
  }

  let deb = 0;
  function schedule() {
    if (deb) return;
    deb = setTimeout(() => { deb = 0; injectPixelArtBanner(); }, 80);
  }

  window.addEventListener('hashchange', () => setTimeout(injectPixelArtBanner, 35));
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      injectPixelArtBanner();
      new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    injectPixelArtBanner();
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
  }
})();
