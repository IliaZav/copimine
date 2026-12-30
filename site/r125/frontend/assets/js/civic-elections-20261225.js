/* CopiMine Civic & Elections Hub + Contracts + Admin Console (2026-12-25, anti-slop & a11y pass) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const intFmt = n => new Intl.NumberFormat('ru-RU').format(Math.trunc(Number(n) || 0));
  const ICO = name => `/assets/mc-pack/items/${name}.png`;

  const MODE_RU = { blocks: 'Блоки', mobs: 'Мобы', work: 'Работа' };
  const WORLD_RU = { overworld: 'Обычный', the_nether: 'Незер', the_end: 'Энд' };
  const FACING_RU = { north: 'Север', south: 'Юг', east: 'Восток', west: 'Запад' };
  const MODULES = [
    ['chart', 'График голосов'],
    ['candidates', 'Кандидаты'],
    ['timer', 'Таймер этапа'],
    ['laws', 'Законы'],
    ['impeach', 'Свержение'],
    ['funds', 'Казна и заказы'],
    ['events', 'События'],
  ];
  const IMP_STATE_RU = {
    NONE: 'Нет активного свержения',
    PETITION: 'Сбор подписей',
    VOTING: 'Голосование о свержении',
    SUCCEEDED: 'Президент свергнут',
    FAILED: 'Петиция отклонена',
    CANCELLED_BY_ADMIN: 'Отменено администрацией',
  };
  const VALID_PUB_TABS = new Set(['candidates', 'treasury', 'laws', 'media', 'history']);
  const VALID_ADM_TABS = new Set(['cycle', 'impeach', 'funds', 'media', 'billboards', 'config']);

  function getTabParam(allowed, fallback) {
    const qs = location.hash.split('?')[1] || '';
    const v = new URLSearchParams(qs).get('tab') || '';
    return allowed.has(v) ? v : fallback;
  }

  function setTabParam(key) {
    const base = location.hash.split('?')[0] || '#elections';
    try { history.replaceState(null, '', `${base}?tab=${encodeURIComponent(key)}`); } catch {}
  }

  let publicTab = getTabParam(VALID_PUB_TABS, 'candidates');
  let adminTab = getTabParam(VALID_ADM_TABS, 'cycle');
  let orderModeFilter = 'all';
  let pubOrderFilter = 'all';
  let lastPublicOrders = [];
  let countdownTimer = 0;

  function fmtDate(ts) {
    if (!ts) return '—';
    const ms = Number(ts) > 10_000_000_000 ? Number(ts) : Number(ts) * 1000;
    try {
      return new Intl.DateTimeFormat('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }).format(new Date(ms));
    } catch { return '—'; }
  }

  function fmtLeft(ts) {
    if (!ts) return '';
    const targetMs = Number(ts) > 10_000_000_000 ? Number(ts) : Number(ts) * 1000;
    const diff = Math.floor((targetMs - Date.now()) / 1000);
    if (diff <= 0) return 'завершён';
    const d = Math.floor(diff / 86400);
    const h = Math.floor((diff % 86400) / 3600);
    const m = Math.floor((diff % 3600) / 60);
    if (d > 0) return `${d} д ${h} ч`;
    if (h > 0) return `${h} ч ${m} мин`;
    return `${Math.max(1, m)} мин`;
  }

  function fmtSize(bytes) {
    const b = Number(bytes) || 0;
    if (b >= 1048576) return new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 1 }).format(b / 1048576) + ' МБ';
    if (b >= 1024) return Math.round(b / 1024) + ' КБ';
    return b + ' Б';
  }

  function randUuid() {
    if (crypto?.randomUUID) return crypto.randomUUID();
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
      const r = Math.random() * 16 | 0;
      return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16);
    });
  }

  function toast(msg, err = false) {
    if (window.CM?.toast) { window.CM.toast(msg, err ? 'error' : 'ok'); return; }
    let box = document.getElementById('cmcv-toast');
    if (!box) {
      box = document.createElement('div');
      box.id = 'cmcv-toast';
      box.className = 'cmcv-toast';
      box.setAttribute('aria-live', 'polite');
      document.body.appendChild(box);
    }
    box.classList.toggle('is-err', Boolean(err));
    box.textContent = msg;
    box.hidden = false;
    clearTimeout(box._t);
    box._t = setTimeout(() => { box.hidden = true; }, 4200);
  }

  async function ensureCsrf() {
    let tok = window.CM6?.csrf || window.CM6?.session?.csrf || window.CM?.csrf || '';
    if (!tok) {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin' });
      const d = await r.json().catch(() => ({}));
      tok = d.csrf || '';
    }
    return tok;
  }

  async function api(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    const init = { credentials: 'same-origin', cache: 'no-store', ...opts, headers };
    if (opts.body && !(opts.body instanceof FormData) && !(opts.body instanceof Blob)) {
      headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(opts.body);
    }
    if (opts.method && opts.method !== 'GET') {
      headers['X-CSRF-Token'] = await ensureCsrf();
    }
    const r = await fetch(url, init);
    const d = await r.json().catch(() => ({}));
    if (!r.ok) {
      const msg = d?.error?.message || d?.detail?.message || `Ошибка ${r.status}`;
      const err = new Error(msg);
      err.status = r.status;
      err.code = d?.error?.code || d?.detail?.code || '';
      throw err;
    }
    return d;
  }

  function currentUser() {
    try { return window.CM?.me?.() || window.CM6?.user || null; } catch { return null; }
  }

  function routeParts() {
    const raw = location.hash.replace(/^#\/?/, '').split('?')[0];
    const parts = raw.split('/').filter(Boolean);
    return { raw, page: parts[0] || 'home', tab: parts[1] || '' };
  }

  function openConfirmDialog({ title, message, confirmLabel = 'Подтвердить', danger = false, withReason = false, reasonMin = 5, reasonLabel = 'Причина', onConfirm }) {
    let dlg = document.getElementById('cmcv-dialog');
    if (dlg) dlg.remove();
    dlg = document.createElement('dialog');
    dlg.id = 'cmcv-dialog';
    dlg.className = 'cmcv-dialog';
    dlg.setAttribute('aria-labelledby', 'cmcv-dlg-title');
    dlg.innerHTML = `
      <h1 id="cmcv-dlg-title">${esc(title)}</h1>
      <p>${esc(message)}</p>
      <form method="dialog" id="cmcv-dlg-form" autocomplete="off">
        ${withReason ? `<div class="cmcv-field"><label for="cmcv-dlg-reason">${esc(reasonLabel)}</label><input id="cmcv-dlg-reason" class="cmcv-input" name="reason" minlength="${reasonMin}" maxlength="200" required placeholder="От ${reasonMin} до 200 символов…"></div>` : ''}
        <div class="cmcv-dlg-actions">
          <button type="submit" value="cancel" class="cmcv-btn" autofocus formnovalidate>Отмена</button>
          <button type="submit" value="confirm" class="cmcv-btn ${danger ? 'is-danger' : 'is-primary'}">${esc(confirmLabel)}</button>
        </div>
      </form>`;
    document.body.appendChild(dlg);
    dlg.addEventListener('close', async () => {
      const rv = dlg.returnValue;
      const reasonInput = dlg.querySelector('#cmcv-dlg-reason');
      const reason = reasonInput ? reasonInput.value.trim() : '';
      dlg.returnValue = '';
      dlg.remove();
      if (rv === 'confirm') {
        if (withReason && reason.length < reasonMin) {
          toast(`Укажите причину (минимум ${reasonMin} символов).`, true);
          return;
        }
        try { await onConfirm(reason); } catch (e) { toast(e.message, true); }
      }
    }, { once: true });
    dlg.showModal();
  }

  function bindTabs(root, initialKey, onSelect) {
    const tablist = root.querySelector('[role="tablist"]');
    if (!tablist) return;
    const tabs = Array.from(tablist.querySelectorAll('[role="tab"]'));
    const panels = Array.from(root.querySelectorAll('[role="tabpanel"]'));

    function activate(key, focusTab = false) {
      tabs.forEach(t => {
        const active = t.dataset.tabKey === key;
        t.setAttribute('aria-selected', active ? 'true' : 'false');
        t.tabIndex = active ? 0 : -1;
        if (active) {
          if (focusTab) t.focus();
          try { t.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch {}
        }
      });
      panels.forEach(p => {
        const active = p.dataset.panelKey === key;
        if (active) {
          p.removeAttribute('hidden');
          p.tabIndex = 0;
        } else {
          p.setAttribute('hidden', 'until-found');
          p.removeAttribute('tabindex');
        }
      });
      if (typeof onSelect === 'function') onSelect(key);
    }

    tabs.forEach((t, idx) => {
      t.addEventListener('click', () => activate(t.dataset.tabKey, false));
      t.addEventListener('keydown', ev => {
        let next = -1;
        if (ev.key === 'ArrowRight') next = (idx + 1) % tabs.length;
        else if (ev.key === 'ArrowLeft') next = (idx - 1 + tabs.length) % tabs.length;
        else if (ev.key === 'Home') next = 0;
        else if (ev.key === 'End') next = tabs.length - 1;
        if (next >= 0) {
          ev.preventDefault();
          activate(tabs[next].dataset.tabKey, true);
        }
      });
    });

    panels.forEach(p => {
      p.addEventListener('beforematch', () => activate(p.dataset.panelKey, false));
    });

    activate(initialKey, false);
  }

  function startCountdownLoop(root) {
    clearInterval(countdownTimer);
    countdownTimer = setInterval(() => {
      if (!document.body.contains(root)) { clearInterval(countdownTimer); return; }
      root.querySelectorAll('[data-cmcv-countdown]').forEach(el => {
        const ts = Number(el.dataset.cmcvCountdown || 0);
        el.textContent = ts ? fmtLeft(ts) : '';
      });
    }, 30_000);
  }

  function injectTopNav() {
    document.querySelectorAll('nav.site-nav').forEach(nav => {
      let link = nav.querySelector('a[href="#elections"]');
      if (!link) {
        link = document.createElement('a');
        link.href = '#elections';
        link.className = 'cmcv-nav-link';
        link.dataset.nav = 'elections';
        link.textContent = 'Выборы';
        const rules = nav.querySelector('a[href="#rules"]');
        if (rules) nav.insertBefore(link, rules);
        else nav.appendChild(link);
      }
      const { page, tab } = routeParts();
      const active = page === 'elections' || (page === 'account' && tab === 'elections');
      link.classList.toggle('active', active);
      if (active) nav.querySelectorAll('a:not(.cmcv-nav-link)').forEach(a => a.classList.remove('active'));
    });

    const { raw, page, tab } = routeParts();
    if (page === 'account') {
      document.querySelectorAll('nav.tabs').forEach(nav => {
        if (nav.querySelector('a[href="#account/contracts"]')) return;
        const a = document.createElement('a');
        a.href = '#account/contracts';
        a.className = 'cmcv-contracts-tab' + (tab === 'contracts' ? ' active' : '');
        a.innerHTML = `<img class="cm-mc-icon cmux-tab-ico" src="${ICO('writable_book')}" width="18" height="18" alt="" aria-hidden="true"><span>Контракты</span>`;
        const elTab = nav.querySelector('a[href="#account/elections"]');
        if (elTab && elTab.nextSibling) nav.insertBefore(a, elTab.nextSibling);
        else nav.appendChild(a);
      });
      document.querySelectorAll('nav.tabs a.cmcv-contracts-tab').forEach(a => {
        a.classList.toggle('active', raw === 'account/contracts');
      });
      if (raw === 'account/contracts') {
        document.querySelectorAll('nav.tabs a:not(.cmcv-contracts-tab)').forEach(a => a.classList.remove('active'));
      }
    }
  }

  function renderStepper(steps, phase) {
    const curKey = phase === 'SECOND_ROUND' ? 'VOTING' : phase;
    const curIdx = Math.max(0, steps.findIndex(s => s.key === curKey));
    return `<div class="cmcv-stepper" aria-label="Этапы выборов">${steps.map((s, i) => {
      const cls = i < curIdx ? 'is-done' : i === curIdx ? 'is-now' : '';
      return `<div class="cmcv-step ${cls}">${esc(s.label)}</div>`;
    }).join('')}</div>`;
  }

  function renderImpeachBanner(imp, opts = {}) {
    if (!imp || (imp.state !== 'PETITION' && imp.state !== 'VOTING')) return '';
    const isVote = imp.state === 'VOTING';
    const isAdminView = Boolean(opts.adminView);
    const pct = imp.required > 0 ? Math.min(100, Math.round((imp.signed * 100) / imp.required)) : 0;
    const totalVotes = (imp.yesCount || 0) + (imp.noCount || 0);
    const yesPct = totalVotes > 0 ? Math.round((imp.yesCount * 100) / totalVotes) : 0;
    const noPct = totalVotes > 0 ? 100 - yesPct : 0;
    const me = currentUser();
    const canAct = Boolean(me && me.minecraftUuid);
    const v2 = opts.bridgeMode === 'civic_v2';
    const wrapOpen = isAdminView ? `<div class="cmcv-notice is-alert" aria-label="Процедура свержения" style="display:block">` : `<section class="cmcv-surface is-alert" aria-label="Процедура свержения">`;
    const wrapClose = isAdminView ? `</div>` : `</section>`;

    return `${wrapOpen}
      <div class="cmcv-head">
        <div>
          <h2 class="cmcv-title-row"><img class="cmcv-ico" src="${ICO('goat_horn')}" alt="" aria-hidden="true" width="22" height="22">Свержение: ${esc(imp.targetPresident || 'Президент')}</h2>
          <p>${isVote ? 'Открыто 24-часовое голосование игроков.' : 'Идёт сбор подписей активных игроков.'}${imp.reason ? ' Причина: ' + esc(imp.reason) : ''}</p>
        </div>
        <span class="cmcv-badge is-danger">${esc(IMP_STATE_RU[imp.state] || imp.state)}${imp.endsAt ? ' · ' + esc(fmtLeft(imp.endsAt)) : ''}</span>
      </div>
      ${isVote ? `
        <div class="cmcv-bar-wrap">
          <span class="cmcv-bar-num">Свергнуть: ${intFmt(imp.yesCount)} (${yesPct}%)</span>
          <div class="cmcv-bar is-alert"><span style="width:${yesPct}%"></span></div>
          <span class="cmcv-bar-num">Оставить: ${intFmt(imp.noCount)} (${noPct}%)</span>
        </div>
        ${isAdminView ? '' : `<div class="cmcv-head-actions cmcv-mt-sm">
          <button type="button" class="cmcv-btn is-danger" data-cmcv-imp-vote="remove" ${(!canAct || !v2) ? 'disabled' : ''}>Свергнуть</button>
          <button type="button" class="cmcv-btn is-primary" data-cmcv-imp-vote="keep" ${(!canAct || !v2) ? 'disabled' : ''}>Оставить</button>
          ${!v2 ? '<span class="cmcv-muted">Голосование с сайта сейчас недоступно.</span>' : !canAct ? '<a class="cmcv-btn is-sm" href="#account">Войти и привязать ник</a>' : ''}
        </div>`}` : `
        <div class="cmcv-bar-wrap">
          <div class="cmcv-bar is-alert"><span style="width:${pct}%"></span></div>
          <span class="cmcv-bar-num">${intFmt(imp.signed)} / ${intFmt(imp.required)} (${pct}%)</span>
        </div>
        ${isAdminView ? '' : `<div class="cmcv-head-actions cmcv-mt-sm">
          <button type="button" class="cmcv-btn is-danger" data-cmcv-imp-sign ${(!canAct || !v2) ? 'disabled' : ''}>Подписать петицию</button>
          ${!v2 ? '<span class="cmcv-muted">Подписание с сайта сейчас недоступно.</span>' : !canAct ? '<a class="cmcv-btn is-sm" href="#account">Войти и привязать ник</a>' : ''}
        </div>`}`}
    ${wrapClose}`;
  }

  function renderFundsStrip(funds, cfgPub) {
    const pct = funds?.dailyLimitPct ?? cfgPub?.dailyLimitPct ?? 15;
    const minLim = funds?.dailyLimitMin ?? cfgPub?.dailyLimitMin ?? 50;
    const maxLim = funds?.dailyLimitMax ?? cfgPub?.dailyLimitMax ?? 200;
    const logThr = funds?.withdrawLogThreshold ?? cfgPub?.withdrawLogThreshold ?? 20;
    if (!funds?.connected) {
      return `<div class="cmcv-metrics is-bare">
        <div class="cmcv-metric"><small>Модель казны</small><strong>Одна общая</strong><span>Единый счёт города</span></div>
        <div class="cmcv-metric"><small>Лимит вывода</small><strong class="is-gold">${intFmt(pct)}% в сутки</strong><span>От ${intFmt(minLim)} до ${intFmt(maxLim)} АР</span></div>
        <div class="cmcv-metric"><small>Автожурнал</small><strong>от ${intFmt(logThr)} АР</strong><span>Виден на странице выборов</span></div>
      </div>
      <p class="cmcv-empty cmcv-mt-sm">Баланс казны и операции временно недоступны. Все суммы ведутся в целых АР.</p>`;
    }
    const logRows = funds.withdrawLog || [];
    return `
      <div class="cmcv-metrics is-bare">
        <div class="cmcv-metric"><small>Общая казна города</small><strong class="is-gold">${intFmt(funds.treasury)} АР</strong><span>Целые АР</span></div>
        <div class="cmcv-metric"><small>Доступно сегодня</small><strong class="is-mint">${intFmt(funds.dailyRemaining)} / ${intFmt(funds.dailyLimit)} АР</strong><span>${intFmt(pct)}% в сутки (${intFmt(minLim)}–${intFmt(maxLim)} АР)</span></div>
        <div class="cmcv-metric"><small>Казна президента</small><strong class="is-amber">${intFmt(funds.presidentTreasury)} АР</strong><span>5% проведённых билетных событий</span></div>
        <div class="cmcv-metric"><small>В резерве</small><strong>${intFmt((funds.orderEscrow || 0) + (funds.eventEscrow || 0))} АР</strong><span>Общий резерв города</span></div>
      </div>
      ${logRows.length ? `<div class="cmcv-mt-sm"><small class="cmcv-muted">Крупные выводы и выплаты (от ${intFmt(logThr)} АР)</small><div class="cmcv-table-wrap"><table class="cmcv-table"><thead><tr><th>Куда</th><th>Сумма</th><th>Тип</th><th>Примечание</th><th>Дата</th></tr></thead><tbody>${logRows.map(op => `<tr><td>${esc(op.to || '—')}</td><td class="cmcv-num">${intFmt(op.amount)} АР</td><td>${esc(op.kind || 'вывод')}</td><td>${esc(op.note || '—')}</td><td class="cmcv-num">${esc(fmtDate(op.at))}</td></tr>`).join('')}</tbody></table></div></div>` : ''}`;
  }

  const ORDER_STATUS_RU = {
    open: 'Открыт',
    active: 'В работе',
    in_progress: 'В работе',
    completed: 'Выполнен',
    closed: 'Закрыт',
    cancelled: 'Отменён',
  };

  function renderPublicOrdersList(orders, filterMode) {
    const filtered = (orders || []).filter(o => filterMode === 'all' || String(o.mode || '').toLowerCase() === filterMode);
    if (!filtered.length) {
      return `<p class="cmcv-empty">${orders && orders.length ? 'По выбранному типу открытых заказов нет.' : 'Активных городских заказов сейчас нет. Президент может открыть новый контракт в игре.'}</p>`;
    }
    return `<div class="cmcv-list">${filtered.map(o => {
      const assignees = Array.isArray(o.assignees) && o.assignees.length ? ` · Исполнители: ${o.assignees.map(esc).join(', ')}` : '';
      const target = o.targetLabel ? ` · Цель: ${esc(o.targetLabel)}` : '';
      const stKey = String(o.status || 'open').toLowerCase();
      return `<article class="cmcv-row">
        <div class="cmcv-row-main">
          <div class="cmcv-row-title">${esc(o.title || 'Городской заказ')} <span class="cmcv-badge">${esc(MODE_RU[o.mode] || o.mode || 'Заказ')}</span> <span class="cmcv-badge ${stKey === 'open' || stKey === 'active' ? 'is-ok' : 'is-gold'}">${esc(ORDER_STATUS_RU[stKey] || o.status || 'Открыт')}</span></div>
          <p class="cmcv-row-body">№${esc(o.id)} · Прогресс: ${esc(o.progress || '—')}${target}${assignees}${o.deadlineAt ? ' · Срок: ' + esc(fmtDate(o.deadlineAt)) : ''}</p>
        </div>
        <div class="cmcv-row-side"><span class="cmcv-badge is-gold">${intFmt(o.reward)} АР</span></div>
      </article>`;
    }).join('')}</div>`;
  }

  function renderMechanicsGuide(cfg) {
    const c = cfg || {};
    const items = [
      ['Выборы и срок', `Срок полномочий президента — ${intFmt(c.termDays ?? 14)} дн., переизбрание разрешено. Голосовать можно в игре у трибуны и на сайте (онлайн и офлайн).`],
      ['Единая казна в целых АР', `Один общий счёт города. С продаж в торговых лавках удерживается ${intFmt(c.shopTaxPct ?? 5)}% (округление вниз до целого АР).`],
      ['Лимит вывода и прозрачность', `Вывод ограничен ${intFmt(c.dailyLimitPct ?? 15)}% казны в сутки (от ${intFmt(c.dailyLimitMin ?? 50)} до ${intFmt(c.dailyLimitMax ?? 200)} АР). Все операции от ${intFmt(c.withdrawLogThreshold ?? 20)} АР автоматически публикуются в журнале.`],
      ['Городские заказы (контракты)', 'Три формата: Блоки (поставки), Мобы (зачистки) и Работа (строительство и задачи). Награда заранее резервируется в казне до сдачи заказа.'],
      ['Билетные события', `При участии от 3 игроков сбор с билетов делится так: 30% в призовой фонд (потолок ${intFmt(c.prizeCap ?? 300)} АР), 5% в личную казну президента, остаток — в общую казну города.`],
      ['Свержение (импичмент)', `Петиция собирает подписи ${intFmt(c.impeachThresholdPct ?? 40)}% активных игроков (фильтр твинков: ${intFmt(c.impeachActiveDays ?? 7)} дн. и не менее ${intFmt(c.impeachMinHours ?? 2)} ч онлайн), затем идёт 24-часовое голосование.`],
      ['Эфир и билборды', `Президент может выходить в голосовой эфир сервера до ${intFmt(c.voiceMaxSec ?? 10)} с (записи попадают в архив), а статусы выборов и казны выводятся на городские билборды.`],
    ];
    return `<div class="cmcv-rules-grid">${items.map(([t, body]) => `<article class="cmcv-rule-item"><strong>${esc(t)}</strong><p>${esc(body)}</p></article>`).join('')}</div>`;
  }

  function renderVideosBlock(videos) {
    if (!videos?.length) return `<p class="cmcv-empty">Видеозаписи с выборов ещё не загружены.</p>`;
    return `<div class="cmcv-media-grid">${videos.map(v => `
      <article class="cmcv-media-item">
        ${v.source === 'youtube'
          ? `<iframe class="cmcv-video-frame" src="${esc(v.url)}" title="${esc(v.title)}" loading="lazy" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture" allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe>`
          : `<video class="cmcv-video-frame" controls preload="metadata" src="${esc(v.url)}"></video>`}
        <div class="cmcv-media-meta">
          <strong class="cmcv-media-title">${esc(v.title)}</strong>
          <span class="cmcv-badge">${v.source === 'youtube' ? 'YouTube' : 'Сервер'}${v.cycle ? ` · цикл ${v.cycle}` : ''}</span>
        </div>
        ${v.description ? `<p class="cmcv-row-body">${esc(v.description)}</p>` : ''}
      </article>`).join('')}</div>`;
  }

  function renderVoiceClipsList(clips) {
    if (!clips?.length) return `<p class="cmcv-empty">Записей голосового эфира президента пока нет.</p>`;
    return `<div class="cmcv-list">${clips.map(c => `
      <article class="cmcv-row">
        <div class="cmcv-row-main">
          <div class="cmcv-row-title"><img class="cmcv-ico-sm" src="${ICO('music_disc_cat')}" alt="" aria-hidden="true" width="16" height="16">${esc(c.author)} <span class="cmcv-badge">${intFmt(c.durationSec)} с</span></div>
          <p class="cmcv-row-body">${esc(fmtDate(c.createdAt))}</p>
        </div>
        <div class="cmcv-row-side">
          <audio class="cmcv-audio" controls preload="none" src="${esc(c.url)}" aria-label="Запись эфира ${esc(c.author)}"></audio>
        </div>
      </article>`).join('')}</div>`;
  }

  async function renderPublicPage(host) {
    if (!host) return;
    host.innerHTML = `<div class="cmcv-page"><section class="cmcv-surface"><p class="cmcv-empty">Загружаем данные выборов…</p></section></div>`;
    let d;
    try {
      d = await api('/api/v6/elections/state');
    } catch (e) {
      host.innerHTML = `<div class="cmcv-page"><section class="cmcv-surface"><div class="cmcv-head"><h1>Выборы</h1></div><p class="cmcv-empty">${esc(e.message)}</p><button type="button" class="cmcv-btn" data-cmcv-pub-reload>Повторить</button></section></div>`;
      return;
    }
    const pub = d.election;
    const imp = d.impeachment || {};
    const v2 = d.bridgeMode === 'civic_v2';
    const me = currentUser();
    const canVotePhase = pub && (pub.phase === 'VOTING' || pub.phase === 'SECOND_ROUND');
    const cands = pub?.candidates || [];
    const totalCandVotes = cands.reduce((a, c) => a + (c.votes || 0), 0);

    const headerHtml = pub ? `
      <section class="cmcv-surface">
        <div class="cmcv-head">
          <div>
            <h1 class="cmcv-title-row"><img class="cmcv-ico" src="${ICO('golden_helmet')}" alt="" aria-hidden="true" width="22" height="22">Выборы · цикл №${pub.cycle}${pub.round > 1 ? ` · тур ${pub.round}` : ''}</h1>
            <p>${esc(pub.phaseDesc)}</p>
          </div>
          <div class="cmcv-head-actions">
            <span class="cmcv-badge ${canVotePhase ? 'is-ok' : 'is-gold'}">${esc(pub.phaseLabel)}</span>
            <button type="button" class="cmcv-btn is-sm" data-cmcv-pub-reload>Обновить</button>
          </div>
        </div>
        ${renderStepper(pub.steps || [], pub.phase)}
        <div class="cmcv-metrics">
          <div class="cmcv-metric"><small>Президент</small><strong>${esc(pub.president || 'Не назначен')}</strong><span>${pub.termEnd ? 'Срок до ' + esc(fmtDate(pub.termEnd)) : 'Цикл №' + pub.cycle}</span></div>
          <div class="cmcv-metric"><small>Явка</small><strong>${intFmt(pub.turnout)}</strong><span>Принятые бюллетени</span></div>
          <div class="cmcv-metric"><small>Кандидаты</small><strong>${cands.length}</strong><span>${pub.notice ? esc(pub.notice) : 'Допущенные участники'}</span></div>
          <div class="cmcv-metric"><small>${pub.stageEndsAt ? 'До конца этапа' : 'Срок полномочий'}</small><strong ${pub.stageEndsAt ? `data-cmcv-countdown="${pub.stageEndsAt}"` : ''}>${pub.stageEndsAt ? esc(fmtLeft(pub.stageEndsAt)) : `${d.configPublic?.termDays || 14} дн.`}</strong><span>Переизбрание разрешено</span></div>
        </div>
      </section>` : `
      <section class="cmcv-surface">
        <div class="cmcv-head"><h1>Выборы</h1><button type="button" class="cmcv-btn is-sm" data-cmcv-pub-reload>Повторить</button></div>
        <p class="cmcv-empty">Игровой сервер не ответил на запрос выборов. Видео и архив ниже остаются доступны.</p>
      </section>`;

    const candPanel = `
      <div class="cmcv-panel-inner">
        ${!v2 && canVotePhase ? `<div class="cmcv-notice"><span>Голосовать с сайта сейчас нельзя. Используйте трибуну в игре.</span></div>` : ''}
        ${cands.length ? `<div class="cmcv-list">${cands.map(c => {
          const votes = c.votes != null ? c.votes : null;
          const pct = (votes != null && totalCandVotes > 0) ? Math.round((votes * 100) / totalCandVotes) : 0;
          const selfVote = me && me.minecraftUuid && c.uuid && me.minecraftUuid.toLowerCase() === c.uuid.toLowerCase();
          return `<article class="cmcv-row">
            <div class="cmcv-row-main">
              <div class="cmcv-row-title">${esc(c.name)}${c.status ? ` <span class="cmcv-badge">${esc(c.status)}</span>` : ''}</div>
              <p class="cmcv-row-body">${esc(c.program || 'Программа не указана.')}</p>
              ${votes != null ? `<div class="cmcv-bar-wrap"><div class="cmcv-bar is-gold"><span style="width:${pct}%"></span></div><span class="cmcv-bar-num">${intFmt(votes)} гол. · ${pct}%</span></div>` : ''}
            </div>
            <div class="cmcv-row-side">
              ${canVotePhase ? (
                !me ? `<a class="cmcv-btn is-sm" href="#auth">Войти</a>`
                : !me.minecraftUuid ? `<a class="cmcv-btn is-sm" href="#account">Привязать ник</a>`
                : selfVote ? `<span class="cmcv-badge">Своя заявка</span>`
                : `<button type="button" class="cmcv-btn is-primary is-sm" data-cmcv-vote="${esc(c.uuid)}" data-cmcv-vote-name="${esc(c.name)}" ${v2 ? '' : 'disabled'}>Голосовать</button>`
              ) : ''}
            </div>
          </article>`;
        }).join('')}</div>` : `<p class="cmcv-empty">Список кандидатов пока пуст. Заявку можно подать у трибуны выборов в игре.</p>`}
        ${pub?.president && (!imp.state || imp.state === 'NONE' || imp.state === 'FAILED' || imp.state === 'CANCELLED_BY_ADMIN') ? `
          <hr class="cmcv-divider">
          <div class="cmcv-impeach-foot">
            <span class="cmcv-muted">Петиция запускает 24-часовое голосование при ${d.configPublic?.impeachThresholdPct || 40}% подписей активных игроков (${d.configPublic?.impeachActiveDays || 7} дн., минимум ${d.configPublic?.impeachMinHours || 2} ч).</span>
            <button type="button" class="cmcv-btn is-danger is-sm" data-cmcv-imp-open ${(!me || !me.minecraftUuid || !v2) ? 'disabled' : ''}>Открыть петицию</button>
          </div>` : ''}
      </div>`;

    const openOrders = d.orders || [];
    lastPublicOrders = openOrders;

    const treasuryPanel = `
      <div class="cmcv-panel-inner">
        <div class="cmcv-head">
          <div><h2>Общая казна города</h2><p>Все расчёты ведутся в целых АР. Крупные выводы от ${intFmt(d.configPublic?.withdrawLogThreshold ?? 20)} АР публикуются автоматически.</p></div>
          <span class="cmcv-badge is-gold">С лавки: ${intFmt(d.configPublic?.shopTaxPct ?? 5)}% вниз</span>
        </div>
        ${renderFundsStrip(d.funds, d.configPublic)}
        <hr class="cmcv-divider">
        <div class="cmcv-head">
          <div><h2>Городские заказы и контракты</h2><p>Открытые задания города с резервом награды в казне. Берутся и сдаются в игре.</p></div>
          <div class="cmcv-head-actions">
            ${[['all', 'Все'], ['blocks', 'Блоки'], ['mobs', 'Мобы'], ['work', 'Работа']].map(([k, lbl]) => `<button type="button" class="cmcv-btn is-sm ${pubOrderFilter === k ? 'is-gold' : ''}" data-cmcv-pub-ord-filter="${k}">${lbl}</button>`).join('')}
            ${me ? '<a class="cmcv-btn is-sm" href="#account/contracts">Мои контракты</a>' : ''}
          </div>
        </div>
        <div id="cmcv-pub-orders-list">${renderPublicOrdersList(openOrders, pubOrderFilter)}</div>
        <hr class="cmcv-divider">
        <div class="cmcv-head">
          <div><h2>Билетные события</h2><p>Распределение сборов: 30% в приз (до потолка ${intFmt(d.configPublic?.prizeCap ?? 300)} АР), 5% президенту, остаток — в общую казну.</p></div>
          <span class="cmcv-badge">${(d.events || []).length}</span>
        </div>
        ${(d.events || []).length ? `<div class="cmcv-list">${d.events.map(ev => `
          <article class="cmcv-row">
            <div class="cmcv-row-main">
              <div class="cmcv-row-title">${esc(ev.title)}</div>
              <p class="cmcv-row-body">${esc(fmtDate(ev.startsAt))} · Участники: ${intFmt(ev.participants)} · Зрители: ${intFmt(ev.supporters)} · В резерве: ${intFmt(ev.escrow)} АР</p>
            </div>
            <div class="cmcv-row-side">
              <span class="cmcv-badge is-ok">${ev.ticketPrice > 0 ? `Билет ${intFmt(ev.ticketPrice)} АР` : 'Свободный вход'}</span>
              <span class="cmcv-badge is-gold">Приз до ${intFmt(ev.prizeCap)} АР</span>
            </div>
          </article>`).join('')}</div>` : `<p class="cmcv-empty">Запланированных билетных событий пока нет.</p>`}
      </div>`;

    const lawsPanel = `
      <div class="cmcv-panel-inner">
        <div class="cmcv-head">
          <div><h2>Опубликованные законы и указы</h2><p>Решения президента, прошедшие проверку и опубликованные в реестре сервера.</p></div>
          <span class="cmcv-badge">${(pub?.mandates || []).length}</span>
        </div>
        ${(pub?.mandates || []).length ? `<div class="cmcv-list">${pub.mandates.map(m => `
          <article class="cmcv-row">
            <div class="cmcv-row-main">
              <div class="cmcv-row-title"><img class="cmcv-ico-sm" src="${ICO('book')}" alt="" aria-hidden="true" width="16" height="16">${esc(m.title)}${m.author ? ` <span class="cmcv-badge">${esc(m.author)}</span>` : ''}</div>
              <p class="cmcv-row-body">${esc(m.body)}</p>
            </div>
            <div class="cmcv-row-side"><span class="cmcv-badge">${esc(fmtDate(m.publishedAt))}</span></div>
          </article>`).join('')}</div>` : `<p class="cmcv-empty">Опубликованных законов пока нет.</p>`}
      </div>`;

    const mediaPanel = `
      <div class="cmcv-panel-inner">
        <div class="cmcv-head"><h2>Как устроены выборы и казна</h2><span class="cmcv-badge is-ok">Актуальные правила</span></div>
        ${renderMechanicsGuide(d.configPublic)}
        <hr class="cmcv-divider">
        <div class="cmcv-head"><h2>Видео с выборов</h2><span class="cmcv-badge">${(d.videos || []).length}</span></div>
        ${renderVideosBlock(d.videos)}
        <hr class="cmcv-divider">
        <div class="cmcv-head"><h2>Архив эфиров президента</h2><span class="cmcv-badge">до ${d.configPublic?.voiceMaxSec || 10} с</span></div>
        ${renderVoiceClipsList(d.voiceClips)}
      </div>`;

    const hist = pub?.history || [];
    const historyPanel = `
      <div class="cmcv-panel-inner">
        ${hist.length ? `<div class="cmcv-table-wrap"><table class="cmcv-table"><thead><tr><th>Цикл</th><th>Тур</th><th>Президент</th><th>Явка</th><th>Итог</th><th>Дата</th></tr></thead><tbody>${hist.map(h => `
          <tr>
            <td class="cmcv-num">№${h.cycle}</td>
            <td class="cmcv-num">${h.round}</td>
            <td>${esc(h.president || '—')}</td>
            <td class="cmcv-num">${intFmt(h.turnout)}</td>
            <td><span class="cmcv-badge ${h.impeached ? 'is-danger' : 'is-ok'}">${esc(h.outcomeLabel || h.outcome)}</span></td>
            <td class="cmcv-num">${esc(fmtDate(h.at))}</td>
          </tr>`).join('')}</tbody></table></div>` : `<p class="cmcv-empty">История завершённых циклов пока пуста.</p>`}
      </div>`;

    publicTab = getTabParam(VALID_PUB_TABS, publicTab);
    host.innerHTML = `<div class="cmcv-page" data-cmcv-public-root>
      ${headerHtml}
      ${renderImpeachBanner(imp, { bridgeMode: d.bridgeMode })}
      <section class="cmcv-surface">
        <div class="cmcv-tablist" role="tablist" aria-label="Разделы выборов">
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-ptab-candidates" data-tab-key="candidates"><img class="cmcv-ico-sm" src="${ICO('paper')}" alt="" aria-hidden="true" width="16" height="16">Кандидаты и голос</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-ptab-treasury" data-tab-key="treasury"><img class="cmcv-ico-sm" src="${ICO('emerald')}" alt="" aria-hidden="true" width="16" height="16">Казна и заказы${openOrders.length ? ` (${openOrders.length})` : ''}</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-ptab-laws" data-tab-key="laws"><img class="cmcv-ico-sm" src="${ICO('book')}" alt="" aria-hidden="true" width="16" height="16">Законы</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-ptab-media" data-tab-key="media"><img class="cmcv-ico-sm" src="${ICO('music_disc_cat')}" alt="" aria-hidden="true" width="16" height="16">Медиа и правила</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-ptab-history" data-tab-key="history"><img class="cmcv-ico-sm" src="${ICO('clock_00')}" alt="" aria-hidden="true" width="16" height="16">История</button>
        </div>
        <div role="tabpanel" aria-labelledby="cmcv-ptab-candidates" data-panel-key="candidates">${candPanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-ptab-treasury" data-panel-key="treasury" hidden="until-found">${treasuryPanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-ptab-laws" data-panel-key="laws" hidden="until-found">${lawsPanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-ptab-media" data-panel-key="media" hidden="until-found">${mediaPanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-ptab-history" data-panel-key="history" hidden="until-found">${historyPanel}</div>
      </section>
    </div>`;

    const root = host.querySelector('[data-cmcv-public-root]');
    bindTabs(root, publicTab, k => { publicTab = k; setTabParam(k); });
    try { root.querySelector('.cmcv-step.is-now')?.scrollIntoView({ block: 'nearest', inline: 'center' }); } catch {}
    startCountdownLoop(root);
  }

  async function renderAccountElections(host) {
    if (!host) return;
    host.innerHTML = `<section class="cmcv-surface"><p class="cmcv-empty">Загружаем статус выборов…</p></section>`;
    try {
      const d = await api('/api/v6/elections/state');
      const pub = d.election;
      if (!pub) {
        host.innerHTML = `<section class="cmcv-surface"><p class="cmcv-empty">Данные выборов временно недоступны.</p><a class="cmcv-btn is-sm" href="#elections">Открыть раздел Выборы</a></section>`;
        return;
      }
      const me = currentUser();
      const canVote = pub.phase === 'VOTING' || pub.phase === 'SECOND_ROUND';
      host.innerHTML = `<div class="cmcv-wrap">
        ${renderImpeachBanner(d.impeachment, { bridgeMode: d.bridgeMode })}
        <section class="cmcv-surface">
          <div class="cmcv-head">
            <div><h2>Выборы · цикл №${pub.cycle}: ${esc(pub.phaseLabel)}</h2><p>${esc(pub.phaseDesc)}</p></div>
            <div class="cmcv-head-actions">
              <a class="cmcv-btn is-primary is-sm" href="#elections">Открыть все выборы</a>
              <a class="cmcv-btn is-sm" href="#account/contracts">Мои контракты</a>
            </div>
          </div>
          ${renderStepper(pub.steps || [], pub.phase)}
          <div class="cmcv-metrics">
            <div class="cmcv-metric"><small>Президент</small><strong>${esc(pub.president || 'Не назначен')}</strong><span>${pub.termEnd ? 'До ' + esc(fmtDate(pub.termEnd)) : 'Цикл №' + pub.cycle}</span></div>
            <div class="cmcv-metric"><small>Явка</small><strong>${intFmt(pub.turnout)}</strong><span>Принятые бюллетени</span></div>
            <div class="cmcv-metric"><small>Кандидаты</small><strong>${(pub.candidates || []).length}</strong><span>${canVote ? 'Голосование открыто' : 'Ожидание этапа'}</span></div>
            <div class="cmcv-metric"><small>Ваш аккаунт</small><strong>${me?.minecraftName ? esc(me.minecraftName) : 'Не привязан'}</strong><span>${d.bridgeMode === 'civic_v2' ? 'Голос онлайн и с сайта' : 'Голос в игре'}</span></div>
          </div>
        </section>
      </div>`;
    } catch (e) {
      host.innerHTML = `<section class="cmcv-surface"><p class="cmcv-empty">${esc(e.message)}</p></section>`;
    }
  }

  async function renderAccountContracts(host) {
    if (!host) return;
    const existingTabs = host.querySelector('nav.tabs');
    const tabsHtml = existingTabs ? existingTabs.outerHTML : '';
    host.innerHTML = `<div class="cmcv-page">${tabsHtml ? `<div class="cmcv-mb-sm">${tabsHtml}</div>` : ''}<section class="cmcv-surface"><p class="cmcv-empty">Загружаем ваши контракты…</p></section></div>`;
    try {
      const d = await api('/api/v6/account/contracts');
      const items = d.items || [];
      host.innerHTML = `<div class="cmcv-page">
        ${tabsHtml ? `<div class="cmcv-mb-sm">${tabsHtml}</div>` : ''}
        <section class="cmcv-surface">
          <div class="cmcv-head">
            <div><h1 class="cmcv-title-row"><img class="cmcv-ico" src="${ICO('writable_book')}" alt="" aria-hidden="true" width="22" height="22">Мои контракты и госзаказы</h1><p>Личные и групповые заказы города с оплатой в целых АР.</p></div>
            <div class="cmcv-head-actions"><a class="cmcv-btn is-sm" href="#account">Назад в кабинет</a></div>
          </div>
          ${!d.linked ? `<div class="cmcv-notice"><span>${esc(d.message)}</span><a class="cmcv-btn is-primary is-sm" href="#account">Привязать ник</a></div>` : ''}
          ${d.message && d.linked ? `<div class="cmcv-notice"><span>${esc(d.message)}</span></div>` : ''}
          ${items.length ? `<div class="cmcv-list">${items.map(o => `
            <article class="cmcv-row">
              <div class="cmcv-row-main">
                <div class="cmcv-row-title">${esc(o.title || 'Контракт')} <span class="cmcv-badge">${esc(MODE_RU[o.mode] || o.mode || 'Заказ')}</span> <span class="cmcv-badge is-gold">${esc(o.status || 'active')}</span></div>
                <p class="cmcv-row-body">№${esc(o.id)} · Прогресс: ${esc(o.progress || '—')} · Срок: ${esc(fmtDate(o.deadlineAt))}${o.payoutMode ? ' · Выплата: ' + esc(o.payoutMode) : ''}</p>
              </div>
              <div class="cmcv-row-side"><span class="cmcv-badge is-ok">${intFmt(o.reward)} АР</span></div>
            </article>`).join('')}</div>` : `<p class="cmcv-empty">У вас пока нет активных или завершённых контрактов.</p>`}
        </section>
      </div>`;
    } catch (e) {
      host.innerHTML = `<div class="cmcv-page"><section class="cmcv-surface"><p class="cmcv-empty">${esc(e.message)}</p></section></div>`;
    }
  }

  function actionSlotHtml(key, meta, revision, subject) {
    if (!meta) return '';
    const toneCls = meta.tone === 'danger' ? 'is-danger' : meta.tone === 'primary' ? 'is-primary' : meta.tone === 'warn' ? 'is-gold' : '';
    return `<div class="cmcv-action-slot">
      <strong>${esc(meta.label)}</strong>
      <small>${esc(meta.desc || '')}</small>
      <button type="button" class="cmcv-btn is-sm ${toneCls}" data-cmcv-admin-action="${esc(key)}" data-cmcv-action-label="${esc(meta.label)}" data-cmcv-action-desc="${esc(meta.desc || '')}" data-cmcv-action-danger="${meta.tone === 'danger' || meta.tone === 'warn' ? '1' : '0'}" data-cmcv-revision="${revision}" data-cmcv-subject="${esc(subject || '')}">${esc(meta.label)}</button>
    </div>`;
  }

  function renderAdminConfigPanel(d) {
    const cfg = d.config || { values: {}, version: 1, syncStatus: 'pending_mod_sync' };
    const v = cfg.values || {};
    const fields = [
      ['prize_cap', 'Потолок приза события (АР)', 0, 1000, 10],
      ['shop_tax_pct', 'Доля с лавки в казну (%)', 0, 25, 1],
      ['daily_limit_pct', 'Дневной лимит вывода (%)', 5, 50, 1],
      ['daily_limit_min', 'Минимум лимита в сутки (АР)', 0, 500, 10],
      ['daily_limit_max', 'Максимум лимита в сутки (АР)', 50, 1000, 10],
      ['withdraw_log_threshold', 'Порог автожурнала вывода (АР)', 1, 200, 1],
      ['voice_max_sec', 'Длина эфира президента (с)', 3, 60, 1],
      ['voice_cd_min', 'Пауза между эфирами (мин)', 1, 240, 1],
      ['impeach_threshold_pct', 'Порог подписей свержения (%)', 10, 80, 1],
      ['impeach_active_days', 'Окно активности (дней)', 1, 30, 1],
      ['impeach_min_hours', 'Минимум наиграно (ч)', 0, 50, 1],
      ['impeach_vote_hours', 'Голосование свержения (ч)', 6, 72, 1],
      ['impeach_quorum_pct', 'Минимальная явка свержения (%)', 10, 90, 1],
      ['impeach_cooldown_hours', 'Пауза до новой петиции (ч)', 0, 168, 1],
      ['order_afk_close_hours', 'Автозакрытие после срока (ч)', 12, 168, 1],
      ['max_drafts_per_term', 'Проектов законов за срок', 1, 30, 1],
      ['billboard_refresh_sec', 'Обновление билбордов (с)', 2, 30, 1],
      ['term_days', 'Срок президента (дней)', 7, 30, 1],
    ];
    const syncBadge = cfg.syncStatus === 'synced'
      ? `<span class="cmcv-badge is-ok">Передано на сервер</span>`
      : cfg.syncStatus === 'error'
        ? `<span class="cmcv-badge is-danger">Не передано: ${esc(cfg.syncError)}</span>`
        : `<span class="cmcv-badge is-warn">Не синхронизировано</span>`;

    const botBlock = d.isOwner ? `
      <hr class="cmcv-divider">
      <div class="cmcv-head"><div><h3>Ключи чтения для Discord-бота</h3><p>Только чтение публичной ленты /api/v6/elections/feed. Значение ключа показывается один раз.</p></div></div>
      <form id="cmcv-bot-form" class="cmcv-inline-form" autocomplete="off">
        <div class="cmcv-field cmcv-bot-field"><label for="cmcv-bot-label">Название ключа</label><input id="cmcv-bot-label" class="cmcv-input" name="label" required minlength="2" maxlength="64" spellcheck="false" placeholder="Например: discord-bot-prod…"></div>
        <button type="submit" class="cmcv-btn is-primary">Создать ключ</button>
      </form>
      <div id="cmcv-bot-new-token" aria-live="polite"></div>
      <div class="cmcv-list">${(d.botTokens || []).length ? d.botTokens.map(t => `
        <div class="cmcv-row">
          <div class="cmcv-row-main"><div class="cmcv-row-title">${esc(t.label)} <span class="cmcv-badge">${esc(t.prefix)}</span> ${t.revoked ? '<span class="cmcv-badge is-danger">Отозван</span>' : '<span class="cmcv-badge is-ok">Активен</span>'}</div><p class="cmcv-row-body">Создан: ${esc(fmtDate(t.createdAt))}${t.lastUsedAt ? ' · Использован: ' + esc(fmtDate(t.lastUsedAt)) : ''}</p></div>
          <div class="cmcv-row-side">${!t.revoked ? `<button type="button" class="cmcv-btn is-danger is-sm" data-cmcv-bot-revoke="${esc(t.id)}">Отозвать</button>` : ''}</div>
        </div>`).join('') : '<p class="cmcv-empty">Ключей пока нет.</p>'}</div>` : '';

    return `<div class="cmcv-panel-inner">
      <div class="cmcv-head">
        <div><h3>Настройки выборов, казны и эфира</h3><p>Версия конфигурации #${cfg.version}${cfg.updatedBy ? ' · ' + esc(cfg.updatedBy) : ''}</p></div>
        <div class="cmcv-head-actions">${syncBadge}<button type="button" class="cmcv-btn is-sm" data-cmcv-sync>Отправить на сервер</button></div>
      </div>
      <form id="cmcv-cfg-form" autocomplete="off">
        <div class="cmcv-form-grid">
          ${fields.map(([k, label, min, max, step]) => `
            <div class="cmcv-field">
              <label for="cmcv-cfg-${k}">${esc(label)}</label>
              <div class="cmcv-range-row">
                <input type="range" min="${min}" max="${max}" step="${step}" value="${Number(v[k] ?? min)}" aria-label="${esc(label)}" data-cmcv-sync-range="${k}">
                <input id="cmcv-cfg-${k}" name="${k}" type="number" inputmode="numeric" class="cmcv-input" min="${min}" max="${max}" step="${step}" value="${Number(v[k] ?? min)}" data-cmcv-sync-num="${k}">
              </div>
            </div>`).join('')}
          <div class="cmcv-field">
            <label for="cmcv-cfg-vidsrc">Источник видео по умолчанию</label>
            <select id="cmcv-cfg-vidsrc" name="video_default_source" class="cmcv-select">
              <option value="server" ${v.video_default_source === 'server' ? 'selected' : ''}>С сервера (MP4/WebM)</option>
              <option value="youtube" ${v.video_default_source === 'youtube' ? 'selected' : ''}>YouTube (youtube-nocookie)</option>
            </select>
          </div>
          <div class="cmcv-field cmcv-field-end">
            <label class="cmcv-check-label" for="cmcv-cfg-prescut">
              <input id="cmcv-cfg-prescut" type="checkbox" name="pres_cut_after_prize_cap" ${v.pres_cut_after_prize_cap ? 'checked' : ''}>
              <span>Начислять президенту 5% после потолка приза</span>
            </label>
            <small class="cmcv-muted">Выключено: сверх потолка 100% билетов идут в общую казну.</small>
          </div>
        </div>
        <div class="cmcv-head-actions cmcv-mt-md">
          <button type="submit" class="cmcv-btn is-primary">Сохранить настройки</button>
          <span class="cmcv-muted">Нужно подтверждение пароля (не старше 10 мин).</span>
        </div>
      </form>
      ${botBlock}
    </div>`;
  }

  function renderAdminBillboardsPanel(d) {
    const items = d.billboards || [];
    return `<div class="cmcv-panel-inner">
      <div class="cmcv-head"><div><h3>Билборды в игре (только админ)</h3><p>Плоская стена 2×1 … 8×4 блоков. Рисуется на клиенте без нагрузки на TPS; при поломке стены экран гаснет.</p></div><button type="button" class="cmcv-btn is-sm" data-cmcv-sync>Отправить на сервер</button></div>
      <form id="cmcv-bb-form" class="cmcv-form-section" autocomplete="off">
        <div class="cmcv-form-grid">
          <div class="cmcv-field"><label for="cmcv-bb-label">Название</label><input id="cmcv-bb-label" class="cmcv-input" name="label" required minlength="2" maxlength="64" placeholder="Спавн, северная стена…"></div>
          <div class="cmcv-field"><label for="cmcv-bb-world">Мир</label><select id="cmcv-bb-world" class="cmcv-select" name="world"><option value="overworld">Обычный</option><option value="the_nether">Незер</option><option value="the_end">Энд</option></select></div>
          <div class="cmcv-field"><label for="cmcv-bb-facing">Сторона</label><select id="cmcv-bb-facing" class="cmcv-select" name="facing"><option value="north">Север (z1 = z2)</option><option value="south">Юг (z1 = z2)</option><option value="east">Восток (x1 = x2)</option><option value="west">Запад (x1 = x2)</option></select></div>
          <div class="cmcv-field"><label for="cmcv-bb-x1">Точка 1 (x, y, z)</label><div class="cmcv-coord-grid"><input id="cmcv-bb-x1" class="cmcv-input" type="number" inputmode="numeric" name="x1" aria-label="X1" required value="0"><input class="cmcv-input" type="number" inputmode="numeric" name="y1" aria-label="Y1" required value="65"><input class="cmcv-input" type="number" inputmode="numeric" name="z1" aria-label="Z1" required value="0"></div></div>
          <div class="cmcv-field"><label for="cmcv-bb-x2">Точка 2 (x, y, z)</label><div class="cmcv-coord-grid"><input id="cmcv-bb-x2" class="cmcv-input" type="number" inputmode="numeric" name="x2" aria-label="X2" required value="3"><input class="cmcv-input" type="number" inputmode="numeric" name="y2" aria-label="Y2" required value="66"><input class="cmcv-input" type="number" inputmode="numeric" name="z2" aria-label="Z2" required value="0"></div></div>
          <div class="cmcv-field"><label for="cmcv-bb-theme">Оформление и интервал (с)</label><div class="cmcv-theme-row"><select id="cmcv-bb-theme" class="cmcv-select" name="theme"><option value="default">Обычное</option><option value="alert">Красная рамка (свержение)</option></select><input class="cmcv-input" type="number" inputmode="numeric" name="refreshSec" aria-label="Интервал обновления, секунд" min="2" max="30" value="4"></div></div>
        </div>
        <div class="cmcv-field cmcv-mt-sm">
          <span>Модули экрана</span>
          <div class="cmcv-checks">${MODULES.map(([k, lbl]) => `<label><input type="checkbox" name="modules" value="${k}" ${['chart','candidates','timer','impeach'].includes(k) ? 'checked' : ''}>${esc(lbl)}</label>`).join('')}</div>
        </div>
        <div class="cmcv-mt-sm"><button type="submit" class="cmcv-btn is-primary">Добавить билборд</button></div>
      </form>
      <div class="cmcv-list">${items.length ? items.map(b => `
        <article class="cmcv-row">
          <div class="cmcv-row-main">
            <div class="cmcv-row-title">${esc(b.label)} <span class="cmcv-badge">${b.width}×${b.height}</span> <span class="cmcv-badge">${esc(WORLD_RU[b.world] || b.world)} · ${esc(FACING_RU[b.facing] || b.facing)}</span> ${b.damaged ? '<span class="cmcv-badge is-danger">Стена повреждена</span>' : ''} ${b.syncStatus === 'synced' ? '<span class="cmcv-badge is-ok">На сервере</span>' : '<span class="cmcv-badge is-warn">Ожидает отправки</span>'}</div>
            <p class="cmcv-row-body">(${b.x1}, ${b.y1}, ${b.z1}) → (${b.x2}, ${b.y2}, ${b.z2}) · Модули: ${esc(b.modules.join(', '))} · Обновление: ${b.refreshSec} с</p>
          </div>
          <div class="cmcv-row-side"><button type="button" class="cmcv-btn is-danger is-sm" data-cmcv-bb-del="${esc(b.id)}" data-cmcv-bb-label="${esc(b.label)}">Удалить</button></div>
        </article>`).join('') : '<p class="cmcv-empty">Билборды ещё не добавлены.</p>'}</div>
    </div>`;
  }

  function renderAdminMediaPanel(d) {
    const videos = d.videos || [];
    const clips = d.voiceClips || [];
    return `<div class="cmcv-panel-inner">
      <div class="cmcv-head"><div><h3>Видео выборов</h3><p>MP4 или WebM на сервере (до 140 МБ) либо ссылка YouTube (youtube-nocookie.com).</p></div></div>
      <div class="cmcv-form-grid cmcv-form-section">
        <form id="cmcv-vid-upload" class="cmcv-action-slot" autocomplete="off">
          <strong>Загрузить файл на сервер</strong>
          <input class="cmcv-input" name="title" aria-label="Название видеофайла" required minlength="2" maxlength="140" placeholder="Название ролика…">
          <input class="cmcv-input" name="cycle" type="number" inputmode="numeric" aria-label="Номер цикла" min="0" value="${d.public?.cycle || 1}" placeholder="Цикл…">
          <textarea class="cmcv-textarea is-compact" name="description" aria-label="Описание ролика" maxlength="600" placeholder="Описание, если нужно…"></textarea>
          <input class="cmcv-input" type="file" name="file" aria-label="Файл видео MP4 или WebM" accept="video/mp4,video/webm,.mp4,.webm" required>
          <button type="submit" class="cmcv-btn is-primary">Загрузить файл</button>
        </form>
        <form id="cmcv-vid-yt" class="cmcv-action-slot" autocomplete="off">
          <strong>Добавить ссылку YouTube</strong>
          <input class="cmcv-input" name="title" aria-label="Название ролика YouTube" required minlength="2" maxlength="140" placeholder="Название ролика…">
          <input class="cmcv-input" name="cycle" type="number" inputmode="numeric" aria-label="Номер цикла" min="0" value="${d.public?.cycle || 1}" placeholder="Цикл…">
          <textarea class="cmcv-textarea is-compact" name="description" aria-label="Описание ролика YouTube" maxlength="600" placeholder="Описание, если нужно…"></textarea>
          <input class="cmcv-input" type="url" name="url" aria-label="Ссылка YouTube" spellcheck="false" required placeholder="https://youtu.be/…">
          <button type="submit" class="cmcv-btn is-gold">Добавить YouTube</button>
        </form>
      </div>
      <div class="cmcv-list">${videos.length ? videos.map(v => `
        <article class="cmcv-row">
          <div class="cmcv-row-main">
            <div class="cmcv-row-title">${esc(v.title)} <span class="cmcv-badge">${v.source === 'youtube' ? 'YouTube' : fmtSize(v.sizeBytes)}</span> <span class="cmcv-badge ${v.published ? 'is-ok' : 'is-warn'}">${v.published ? 'Опубликовано' : 'Скрыто'}</span></div>
            <p class="cmcv-row-body">Цикл ${v.cycle || '—'} · ${esc(fmtDate(v.createdAt))}${v.description ? ' · ' + esc(v.description) : ''}</p>
          </div>
          <div class="cmcv-row-side">
            <button type="button" class="cmcv-btn is-sm" data-cmcv-vid-toggle="${esc(v.id)}" data-cmcv-vid-pub="${v.published ? '0' : '1'}">${v.published ? 'Скрыть' : 'Опубликовать'}</button>
            <button type="button" class="cmcv-btn is-danger is-sm" data-cmcv-vid-del="${esc(v.id)}" data-cmcv-vid-title="${esc(v.title)}">Удалить</button>
          </div>
        </article>`).join('') : '<p class="cmcv-empty">Видеозаписей пока нет.</p>'}</div>
      <hr class="cmcv-divider">
      <div class="cmcv-head"><div><h3>Записи 10-сек эфира президента</h3><p>OGG/Opus, ротация: последние 100 записей или 30 дней.</p></div><span class="cmcv-badge">${clips.length} шт.</span></div>
      <div class="cmcv-list">${clips.length ? clips.map(c => `
        <article class="cmcv-row">
          <div class="cmcv-row-main">
            <div class="cmcv-row-title">${esc(c.author)} <span class="cmcv-badge">${c.durationSec} с</span> ${c.hidden ? '<span class="cmcv-badge is-danger">Скрыто</span>' : '<span class="cmcv-badge is-ok">Видно</span>'}</div>
            <p class="cmcv-row-body">${esc(fmtDate(c.createdAt))}${c.hiddenReason ? ' · ' + esc(c.hiddenReason) : ''}</p>
          </div>
          <div class="cmcv-row-side">
            <audio class="cmcv-audio" controls preload="none" src="${esc(c.url)}" aria-label="Запись эфира ${esc(c.author)}"></audio>
            <button type="button" class="cmcv-btn is-sm ${c.hidden ? 'is-primary' : 'is-danger'}" data-cmcv-voice-toggle="${esc(c.id)}" data-cmcv-voice-hide="${c.hidden ? '0' : '1'}">${c.hidden ? 'Показать' : 'Скрыть'}</button>
          </div>
        </article>`).join('') : '<p class="cmcv-empty">Аудиозаписей эфира пока нет.</p>'}</div>
    </div>`;
  }

  function renderAdminFundsPanel(d) {
    const f = d.funds || {};
    const orders = (d.orders || []).filter(o => orderModeFilter === 'all' || o.mode === orderModeFilter);
    const sample = d.calcSample || {};
    return `<div class="cmcv-panel-inner">
      <div class="cmcv-head"><div><h3>Общая казна города (целые АР)</h3><p>Один общий счёт города. Вывод ограничен суточным лимитом, операции от 20 АР пишутся в журнал.</p></div></div>
      ${renderFundsStrip(f, d.config?.values ? { dailyLimitPct: d.config.values.daily_limit_pct, dailyLimitMin: d.config.values.daily_limit_min, dailyLimitMax: d.config.values.daily_limit_max, withdrawLogThreshold: d.config.values.withdraw_log_threshold } : null)}
      <hr class="cmcv-divider">
      <div class="cmcv-head"><div><h3>Госзаказы</h3></div><div class="cmcv-head-actions">${[['all','Все'],['blocks','Блоки'],['mobs','Мобы'],['work','Работа']].map(([k, lbl]) => `<button type="button" class="cmcv-btn is-sm ${orderModeFilter === k ? 'is-gold' : ''}" data-cmcv-ord-filter="${k}">${lbl}</button>`).join('')}</div></div>
      ${orders.length ? `<div class="cmcv-list">${orders.map(o => `<article class="cmcv-row"><div class="cmcv-row-main"><div class="cmcv-row-title">${esc(o.title)} <span class="cmcv-badge">${esc(MODE_RU[o.mode] || o.mode)}</span></div><p class="cmcv-row-body">№${esc(o.id)} · ${esc(o.progress || '—')} · ${esc(o.status)}</p></div><div class="cmcv-row-side"><span class="cmcv-badge is-gold">${intFmt(o.reward)} АР</span></div></article>`).join('')}</div>` : '<p class="cmcv-empty">Заказов по выбранному фильтру нет.</p>'}
      <hr class="cmcv-divider">
      <div class="cmcv-head"><div><h3>Проверка формул</h3><p>Доля с лавки, сплит билетов и дневной лимит вывода из общей казны.</p></div></div>
      <div class="cmcv-metrics is-bare">
        <div class="cmcv-metric"><small>Лавка 100 АР</small><strong>${sample.shop100 ? sample.shop100.toTreasury ?? sample.shop100.toFunds : 5} АР</strong><span>В казну (вниз до целого)</span></div>
        <div class="cmcv-metric"><small>Билеты 1000 АР</small><strong>${sample.event1000 ? `${sample.event1000.toPrize} / ${sample.event1000.toPresident} / ${sample.event1000.toTreasury ?? sample.event1000.toFunds}` : '—'}</strong><span>Приз / Президент / Казна</span></div>
        <div class="cmcv-metric"><small>Билеты 1500 АР</small><strong>${sample.event1500 ? `${sample.event1500.toPrize} / ${sample.event1500.toPresident} / ${sample.event1500.toTreasury ?? sample.event1500.toFunds}` : '—'}</strong><span>При ограниченной базе 5%</span></div>
        <div class="cmcv-metric"><small>Лимит вывода</small><strong>${sample.limit200 != null ? `${sample.limit200} / ${sample.limit800} / ${sample.limit2000}` : '—'}</strong><span>При казне 200 / 800 / 2000 АР</span></div>
      </div>
      <form id="cmcv-calc-form" class="cmcv-inline-form cmcv-mt-md" autocomplete="off">
        <div class="cmcv-field cmcv-calc-field-lg"><label for="cmcv-calc-escrow">Сумма билетов (АР)</label><input id="cmcv-calc-escrow" class="cmcv-input" type="number" inputmode="numeric" name="escrow" min="0" value="1500"></div>
        <div class="cmcv-field cmcv-calc-field-md"><label for="cmcv-calc-cap">Потолок приза</label><input id="cmcv-calc-cap" class="cmcv-input" type="number" inputmode="numeric" name="prizeCap" min="0" value="${d.config?.values?.prize_cap ?? 300}"></div>
        <div class="cmcv-field cmcv-calc-field-sm"><label for="cmcv-calc-part">Участников</label><input id="cmcv-calc-part" class="cmcv-input" type="number" inputmode="numeric" name="participants" min="0" value="5"></div>
        <button type="submit" class="cmcv-btn is-gold">Посчитать</button>
        <span id="cmcv-calc-out" class="cmcv-muted" aria-live="polite"></span>
      </form>
      ${(f.recentOps || []).length ? `<hr class="cmcv-divider"><div class="cmcv-head"><h3>Последние проводки</h3></div><div class="cmcv-table-wrap"><table class="cmcv-table"><thead><tr><th>Откуда</th><th>Куда</th><th>Сумма</th><th>Тип</th><th>Примечание</th><th>Дата</th></tr></thead><tbody>${f.recentOps.map(op => `<tr><td>${esc(op.from)}</td><td>${esc(op.to)}</td><td class="cmcv-num">${intFmt(op.amount)} АР</td><td>${esc(op.kind)}</td><td>${esc(op.note)}</td><td class="cmcv-num">${esc(fmtDate(op.at))}</td></tr>`).join('')}</tbody></table></div>` : ''}
    </div>`;
  }

  async function renderAdminElections(host, before = null) {
    if (!host) return;
    host.innerHTML = `<section class="cmcv-surface"><p class="cmcv-empty">Загружаем консоль выборов…</p></section>`;
    let d;
    try {
      const qs = before != null ? `?before=${encodeURIComponent(String(before))}` : '';
      d = await api('/api/v6/admin/elections' + qs);
    } catch (e) {
      host.innerHTML = `<section class="cmcv-surface"><p class="cmcv-empty">${esc(e.message)}</p><button type="button" class="cmcv-btn is-sm" data-cmcv-adm-reload>Повторить</button></section>`;
      return;
    }
    const pub = d.public;
    const adm = d.admin;
    const meta = d.actionsMeta || {};
    const imp = d.impeachment || {};
    const v2 = d.bridgeMode === 'civic_v2';

    const bridgeBadge = v2
      ? `<span class="cmcv-badge is-ok" title="Синхронизация с игровым сервером работает.">Связь активна</span>`
      : d.bridgeMode === 'legacy_v1'
        ? `<span class="cmcv-badge is-warn" title="Доступно базовое чтение состояния выборов.">Ограниченная связь</span>`
        : `<span class="cmcv-badge is-danger">Сервер недоступен</span>`;

    const transitions = adm ? (adm.controls || []).filter(k => !['approve','reject','publish_mandate','dismiss_mandate','repeal_mandate'].includes(k)) : [];

    const cyclePanel = `<div class="cmcv-panel-inner">
      ${!pub ? `<div class="cmcv-notice is-alert"><span>${esc(d.adminMessage || 'Fabric не ответил.')}</span></div>` : ''}
      ${d.adminState !== 'ready' && pub ? `<div class="cmcv-notice"><span>${esc(d.adminMessage)}</span>${d.adminState === 'unlinked' ? '<a class="cmcv-btn is-primary is-sm" href="#account">Привязать аккаунт</a>' : ''}</div>` : ''}
      ${adm ? `
        <div class="cmcv-head"><h3>Переходы этапа</h3></div>
        <div class="cmcv-action-grid">${transitions.length ? transitions.map(k => actionSlotHtml(k, meta[k], adm.revision, '')).join('') : '<p class="cmcv-empty">На текущем этапе доступных переходов нет.</p>'}</div>
        <hr class="cmcv-divider">
        <div class="cmcv-head"><h3>Заявки кандидатов</h3><span class="cmcv-badge">${adm.applications.length} шт.</span></div>
        ${adm.applications.length ? `<div class="cmcv-list">${adm.applications.map(a => `<article class="cmcv-row"><div class="cmcv-row-main"><div class="cmcv-row-title">${esc(a.name)}</div><p class="cmcv-row-body">${esc(a.program || 'Программа не указана.')}</p></div><div class="cmcv-row-side">${adm.controls.includes('approve') ? actionSlotHtml('approve', meta.approve, adm.revision, a.uuid) : ''}${adm.controls.includes('reject') ? actionSlotHtml('reject', meta.reject, adm.revision, a.uuid) : ''}</div></article>`).join('')}</div>` : '<p class="cmcv-empty">Новых заявок нет.</p>'}
        <hr class="cmcv-divider">
        <div class="cmcv-head"><h3>Проекты законов президента</h3><span class="cmcv-badge">${adm.drafts.length} шт.</span></div>
        ${adm.drafts.length ? `<div class="cmcv-list">${adm.drafts.map(m => `<article class="cmcv-row"><div class="cmcv-row-main"><div class="cmcv-row-title">${esc(m.title)}</div><p class="cmcv-row-body">${esc(m.body)}</p></div><div class="cmcv-row-side">${adm.controls.includes('publish_mandate') ? actionSlotHtml('publish_mandate', meta.publish_mandate, adm.revision, m.id) : ''}${adm.controls.includes('dismiss_mandate') ? actionSlotHtml('dismiss_mandate', meta.dismiss_mandate, adm.revision, m.id) : ''}</div></article>`).join('')}</div>` : '<p class="cmcv-empty">Проектов на рассмотрении нет.</p>'}
        ${adm.alerts.length ? `<hr class="cmcv-divider"><div class="cmcv-head"><h3>Сигналы проверки</h3></div><ul class="cmcv-alert-list">${adm.alerts.map(a => `<li>${esc(a.detail)}</li>`).join('')}</ul>` : ''}
        <hr class="cmcv-divider">
        <div class="cmcv-head"><h3>Журнал решений Fabric</h3><span class="cmcv-badge">Ревизия #${adm.revision}</span></div>
        ${adm.audit.length ? `<div class="cmcv-table-wrap"><table class="cmcv-table"><thead><tr><th>Рев.</th><th>Действие</th><th>Кто</th><th>Причина</th><th>Дата</th></tr></thead><tbody>${adm.audit.map(row => `<tr><td class="cmcv-num">#${row.revision}</td><td>${esc(row.actionLabel || row.action)}</td><td>${esc(row.actor)}</td><td>${esc(row.reason)}</td><td class="cmcv-num">${esc(fmtDate(row.at))}</td></tr>`).join('')}</tbody></table></div>` : '<p class="cmcv-empty">Записей пока нет.</p>'}
      ` : ''}
      ${(pub?.mandates || []).length ? `<hr class="cmcv-divider"><div class="cmcv-head"><h3>Опубликованные законы</h3><span class="cmcv-badge">${pub.mandates.length}</span></div><div class="cmcv-list">${pub.mandates.map(m => `<article class="cmcv-row"><div class="cmcv-row-main"><div class="cmcv-row-title">${esc(m.title)}</div><p class="cmcv-row-body">${esc(m.body)}</p></div><div class="cmcv-row-side"><span class="cmcv-badge">${esc(fmtDate(m.publishedAt))}</span>${adm?.controls?.includes('repeal_mandate') ? `<button type="button" class="cmcv-btn is-danger is-sm" data-cmcv-admin-action="repeal_mandate" data-cmcv-action-label="Отменить закон" data-cmcv-action-desc="Закон уйдёт в архив отменённых." data-cmcv-action-danger="1" data-cmcv-revision="${adm.revision}" data-cmcv-subject="${esc(m.id)}">Отменить</button>` : ''}</div></article>`).join('')}</div>` : ''}
    </div>`;

    const impeachPanel = `<div class="cmcv-panel-inner">
      ${renderImpeachBanner(imp, { bridgeMode: d.bridgeMode, adminView: true }) || `<p class="cmcv-empty">Активных петиций и голосований о свержении сейчас нет (статус: ${esc(IMP_STATE_RU[imp.state] || imp.state)}).</p>`}
      ${(imp.state === 'PETITION' || imp.state === 'VOTING') ? `<div class="cmcv-mt-sm"><button type="button" class="cmcv-btn is-danger" data-cmcv-imp-cancel ${v2 ? '' : 'disabled'}>Отменить рейд</button></div>` : ''}
      <hr class="cmcv-divider">
      <div class="cmcv-metrics is-bare">
        <div class="cmcv-metric"><small>Порог подписей</small><strong>${d.config?.values?.impeach_threshold_pct ?? 40}%</strong><span>Активные игроки</span></div>
        <div class="cmcv-metric"><small>Фильтр твинков</small><strong>${d.config?.values?.impeach_active_days ?? 7} дн. / ${d.config?.values?.impeach_min_hours ?? 2} ч</strong><span>Онлайн за окно</span></div>
        <div class="cmcv-metric"><small>Голосование</small><strong>${d.config?.values?.impeach_vote_hours ?? 24} ч</strong><span>Явка от ${d.config?.values?.impeach_quorum_pct ?? 50}%</span></div>
      </div>
    </div>`;

    adminTab = getTabParam(VALID_ADM_TABS, adminTab);
    host.innerHTML = `<div class="cmcv-wrap" data-cmcv-admin-root>
      <section class="cmcv-surface">
        <div class="cmcv-head">
          <div>
            <h2 class="cmcv-title-row"><img class="cmcv-ico" src="${ICO('golden_helmet')}" alt="" aria-hidden="true" width="22" height="22">${pub ? `Цикл ${pub.cycle}${pub.round > 1 ? ` · Тур ${pub.round}` : ''}: ${esc(pub.phaseLabel)}` : 'Выборы: консоль управления'}</h2>
            <p>${pub ? esc(pub.phaseDesc) : 'Управление настройками, видео, билбордами и синхронизацией.'}</p>
          </div>
          <div class="cmcv-head-actions">
            ${bridgeBadge}
            <a class="cmcv-btn is-sm" href="#elections">Открыть на сайте</a>
            <button type="button" class="cmcv-btn is-sm" data-cmcv-adm-reload>Обновить</button>
          </div>
        </div>
        ${pub ? renderStepper(pub.steps || [], pub.phase) : ''}
        ${pub ? `<div class="cmcv-metrics">
          <div class="cmcv-metric"><small>Президент</small><strong>${esc(pub.president || 'Не назначен')}</strong><span>${pub.termEnd ? 'До ' + esc(fmtDate(pub.termEnd)) : '—'}</span></div>
          <div class="cmcv-metric"><small>Явка</small><strong>${intFmt(pub.turnout)}</strong><span>Бюллетени</span></div>
          <div class="cmcv-metric"><small>Кандидаты</small><strong>${(pub.candidates || []).length}</strong><span>Ревизия #${adm ? adm.revision : pub.revision}</span></div>
          <div class="cmcv-metric"><small>Пароль</small><strong class="${d.freshAuth ? 'is-mint' : 'is-amber'}">${d.freshAuth ? 'Подтверждён' : 'Требуется'}</strong><span>Окно 10 мин для правок</span></div>
        </div>` : ''}
      </section>
      <section class="cmcv-surface">
        <div class="cmcv-tablist" role="tablist" aria-label="Разделы управления выборами">
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-cycle" data-tab-key="cycle">Цикл и заявки</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-impeach" data-tab-key="impeach">Свержение</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-funds" data-tab-key="funds">Казна и заказы</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-media" data-tab-key="media">Видео и эфир</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-billboards" data-tab-key="billboards">Билборды</button>
          <button type="button" role="tab" class="cmcv-tab" id="cmcv-atab-config" data-tab-key="config">Настройки</button>
        </div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-cycle" data-panel-key="cycle">${cyclePanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-impeach" data-panel-key="impeach" hidden="until-found">${impeachPanel}</div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-funds" data-panel-key="funds" hidden="until-found">${renderAdminFundsPanel(d)}</div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-media" data-panel-key="media" hidden="until-found">${renderAdminMediaPanel(d)}</div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-billboards" data-panel-key="billboards" hidden="until-found">${renderAdminBillboardsPanel(d)}</div>
        <div role="tabpanel" aria-labelledby="cmcv-atab-config" data-panel-key="config" hidden="until-found">${renderAdminConfigPanel(d)}</div>
      </section>
    </div>`;

    bindTabs(host.querySelector('[data-cmcv-admin-root]'), adminTab, k => { adminTab = k; setTabParam(k); });
  }

  // Delegated events
  document.addEventListener('input', ev => {
    const t = ev.target;
    if (t.dataset.cmcvSyncRange) {
      const num = document.querySelector(`[data-cmcv-sync-num="${t.dataset.cmcvSyncRange}"]`);
      if (num) num.value = t.value;
    } else if (t.dataset.cmcvSyncNum) {
      const rng = document.querySelector(`[data-cmcv-sync-range="${t.dataset.cmcvSyncNum}"]`);
      if (rng) rng.value = t.value;
    }
  });

  document.addEventListener('click', ev => {
    const reloadPub = ev.target.closest('[data-cmcv-pub-reload]');
    if (reloadPub) { const h = ensureStandaloneHost(document.getElementById('view')); if (h) renderPublicPage(h); return; }
    const reloadAdm = ev.target.closest('[data-cmcv-adm-reload]');
    if (reloadAdm) { const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h); return; }

    const ordBtn = ev.target.closest('[data-cmcv-ord-filter]');
    if (ordBtn) { orderModeFilter = ordBtn.dataset.cmcvOrdFilter; const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h); return; }

    const pubOrdBtn = ev.target.closest('[data-cmcv-pub-ord-filter]');
    if (pubOrdBtn) {
      pubOrderFilter = pubOrdBtn.dataset.cmcvPubOrdFilter;
      const box = document.getElementById('cmcv-pub-orders-list');
      if (box) box.innerHTML = renderPublicOrdersList(lastPublicOrders, pubOrderFilter);
      document.querySelectorAll('[data-cmcv-pub-ord-filter]').forEach(b => {
        b.classList.toggle('is-gold', b.dataset.cmcvPubOrdFilter === pubOrderFilter);
      });
      return;
    }

    const voteBtn = ev.target.closest('[data-cmcv-vote]');
    if (voteBtn) {
      const cid = voteBtn.dataset.cmcvVote;
      const cname = voteBtn.dataset.cmcvVoteName;
      openConfirmDialog({
        title: `Голос за ${cname}`,
        message: 'Один голос за тур. Переголосовать нельзя, тайна голосования сохраняется.',
        confirmLabel: 'Проголосовать',
        onConfirm: async () => {
          await api('/api/v6/elections/vote', { method: 'POST', body: { candidateUuid: cid, operationId: randUuid() } });
          toast('Голос учтён.');
          const view = document.getElementById('view');
          const h = ensureStandaloneHost(view); if (h && routeParts().page === 'elections') renderPublicPage(h);
        },
      });
      return;
    }

    const impOpen = ev.target.closest('[data-cmcv-imp-open]');
    if (impOpen) {
      openConfirmDialog({
        title: 'Открыть петицию о свержении',
        message: 'Ваша подпись будет первой. После набора порога запустится 24-часовое голосование.',
        confirmLabel: 'Открыть петицию',
        danger: true,
        withReason: true,
        reasonMin: 10,
        reasonLabel: 'Причина петиции',
        onConfirm: async reason => {
          await api('/api/v6/elections/impeach/sign', { method: 'POST', body: { reason, operationId: randUuid() } });
          toast('Петиция открыта.');
          const h = ensureStandaloneHost(document.getElementById('view')); if (h) renderPublicPage(h);
        },
      });
      return;
    }

    const impSign = ev.target.closest('[data-cmcv-imp-sign]');
    if (impSign) {
      openConfirmDialog({
        title: 'Подписать петицию',
        message: 'Учитываются только активные аккаунты. Одна подпись на игрока.',
        confirmLabel: 'Подписать',
        danger: true,
        onConfirm: async () => {
          await api('/api/v6/elections/impeach/sign', { method: 'POST', body: { operationId: randUuid() } });
          toast('Подпись учтена.');
          const h = ensureStandaloneHost(document.getElementById('view')); if (h) renderPublicPage(h);
        },
      });
      return;
    }

    const impVote = ev.target.closest('[data-cmcv-imp-vote]');
    if (impVote) {
      const ch = impVote.dataset.cmcvImpVote;
      openConfirmDialog({
        title: ch === 'remove' ? 'Проголосовать «Свергнуть»' : 'Проголосовать «Оставить»',
        message: 'Изменить голос после отправки нельзя.',
        confirmLabel: ch === 'remove' ? 'Свергнуть' : 'Оставить',
        danger: ch === 'remove',
        onConfirm: async () => {
          await api('/api/v6/elections/impeach/vote', { method: 'POST', body: { choice: ch, operationId: randUuid() } });
          toast('Голос учтён.');
          const h = ensureStandaloneHost(document.getElementById('view')); if (h) renderPublicPage(h);
        },
      });
      return;
    }

    const impCancel = ev.target.closest('[data-cmcv-imp-cancel]');
    if (impCancel) {
      openConfirmDialog({
        title: 'Отменить рейд свержения',
        message: 'Петиция или голосование закроется, причина сохранится в аудите.',
        confirmLabel: 'Отменить рейд',
        danger: true,
        withReason: true,
        onConfirm: async reason => {
          await api('/api/v6/admin/elections/impeach/cancel', { method: 'POST', body: { reason, confirmation: true } });
          toast('Рейд отменён.');
          const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
        },
      });
      return;
    }

    const admAct = ev.target.closest('[data-cmcv-admin-action]');
    if (admAct) {
      const key = admAct.dataset.cmcvAdminAction;
      openConfirmDialog({
        title: admAct.dataset.cmcvActionLabel || key,
        message: admAct.dataset.cmcvActionDesc || 'Действие запишется в журнал Fabric и аудит сайта.',
        confirmLabel: 'Выполнить',
        danger: admAct.dataset.cmcvActionDanger === '1',
        withReason: true,
        onConfirm: async reason => {
          const res = await api('/api/v6/admin/elections/action', {
            method: 'POST',
            body: {
              action: key,
              expectedRevision: Number(admAct.dataset.cmcvRevision || 0),
              operationId: randUuid(),
              reason,
              subject: admAct.dataset.cmcvSubject || undefined,
              confirmation: true,
            },
          });
          toast(`Выполнено (ревизия #${res.data?.revision ?? '—'}).`);
          const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
        },
      });
      return;
    }

    const syncBtn = ev.target.closest('[data-cmcv-sync]');
    if (syncBtn) {
      syncBtn.disabled = true;
      api('/api/v6/admin/elections/sync', { method: 'POST', body: {} })
        .then(r => { toast(r.message || (r.ok ? 'Данные переданы на сервер.' : 'Часть настроек не передана.'), !r.ok); const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h); })
        .catch(e => { toast(e.message, true); syncBtn.disabled = false; });
      return;
    }

    const bbDel = ev.target.closest('[data-cmcv-bb-del]');
    if (bbDel) {
      openConfirmDialog({
        title: `Удалить билборд «${bbDel.dataset.cmcvBbLabel}»?`,
        message: 'Билборд удалится с сайта и исчезнет в игре после синхронизации.',
        confirmLabel: 'Удалить',
        danger: true,
        onConfirm: async () => {
          await api(`/api/v6/admin/elections/billboards/${encodeURIComponent(bbDel.dataset.cmcvBbDel)}`, { method: 'DELETE' });
          toast('Билборд удалён.');
          const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
        },
      });
      return;
    }

    const vidToggle = ev.target.closest('[data-cmcv-vid-toggle]');
    if (vidToggle) {
      api(`/api/v6/admin/elections/videos/${encodeURIComponent(vidToggle.dataset.cmcvVidToggle)}`, {
        method: 'PUT',
        body: { published: vidToggle.dataset.cmcvVidPub === '1' },
      }).then(() => { toast('Статус видео обновлён.'); const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h); })
        .catch(e => toast(e.message, true));
      return;
    }

    const vidDel = ev.target.closest('[data-cmcv-vid-del]');
    if (vidDel) {
      openConfirmDialog({
        title: `Удалить видео «${vidDel.dataset.cmcvVidTitle}»?`,
        message: 'Файл с сервера удалится без возможности восстановления.',
        confirmLabel: 'Удалить',
        danger: true,
        onConfirm: async () => {
          await api(`/api/v6/admin/elections/videos/${encodeURIComponent(vidDel.dataset.cmcvVidDel)}`, { method: 'DELETE' });
          toast('Видео удалено.');
          const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
        },
      });
      return;
    }

    const voiceToggle = ev.target.closest('[data-cmcv-voice-toggle]');
    if (voiceToggle) {
      const hide = voiceToggle.dataset.cmcvVoiceHide === '1';
      api(`/api/v6/admin/elections/voice-clips/${encodeURIComponent(voiceToggle.dataset.cmcvVoiceToggle)}/visibility`, {
        method: 'POST',
        body: { hidden: hide, reason: hide ? 'Скрыто модератором' : '' },
      }).then(() => { toast(hide ? 'Запись скрыта.' : 'Запись снова видна.'); const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h); })
        .catch(e => toast(e.message, true));
      return;
    }

    const revBtn = ev.target.closest('[data-cmcv-bot-revoke]');
    if (revBtn) {
      openConfirmDialog({
        title: 'Отозвать ключ Discord-бота?',
        message: 'Бот сразу потеряет доступ по этому ключу.',
        confirmLabel: 'Отозвать',
        danger: true,
        onConfirm: async () => {
          await api(`/api/v6/admin/elections/bot-tokens/${encodeURIComponent(revBtn.dataset.cmcvBotRevoke)}`, { method: 'DELETE' });
          toast('Ключ отозван.');
          const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
        },
      });
    }
  });

  document.addEventListener('submit', async ev => {
    const form = ev.target;
    const submitBtn = form.querySelector('button[type="submit"]');
    if (form.id === 'cmcv-cfg-form') {
      ev.preventDefault();
      if (submitBtn) submitBtn.disabled = true;
      const fd = new FormData(form);
      const values = {};
      fd.forEach((val, key) => {
        if (key === 'video_default_source') values[key] = String(val);
        else if (key !== 'pres_cut_after_prize_cap') values[key] = Number(val);
      });
      values.pres_cut_after_prize_cap = form.querySelector('[name="pres_cut_after_prize_cap"]').checked;
      try {
        const res = await api('/api/v6/admin/elections/config', { method: 'PUT', body: { values } });
        toast(res.config?.syncStatus === 'synced' ? 'Настройки сохранены и переданы на сервер.' : 'Настройки сохранены на сайте.');
        const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
      } catch (e) {
        toast(e.message, true);
        if (submitBtn) submitBtn.disabled = false;
      }
      return;
    }
    if (form.id === 'cmcv-bb-form') {
      ev.preventDefault();
      if (submitBtn) submitBtn.disabled = true;
      const fd = new FormData(form);
      const mods = fd.getAll('modules').map(String);
      try {
        await api('/api/v6/admin/elections/billboards', {
          method: 'POST',
          body: {
            label: String(fd.get('label') || ''),
            world: String(fd.get('world') || 'overworld'),
            facing: String(fd.get('facing') || 'north'),
            x1: Number(fd.get('x1')), y1: Number(fd.get('y1')), z1: Number(fd.get('z1')),
            x2: Number(fd.get('x2')), y2: Number(fd.get('y2')), z2: Number(fd.get('z2')),
            theme: String(fd.get('theme') || 'default'),
            refreshSec: Number(fd.get('refreshSec') || 4),
            modules: mods,
          },
        });
        toast('Билборд добавлен.');
        const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
      } catch (e) {
        toast(e.message, true);
        if (submitBtn) submitBtn.disabled = false;
      }
      return;
    }
    if (form.id === 'cmcv-vid-upload') {
      ev.preventDefault();
      if (submitBtn) { submitBtn.disabled = true; submitBtn.textContent = 'Загрузка…'; }
      try {
        const fd = new FormData(form);
        const file = fd.get('file');
        if (!(file instanceof File) || !file.size) throw new Error('Выберите видеофайл MP4 или WebM.');
        const qs = new URLSearchParams({
          title: String(fd.get('title') || ''),
          description: String(fd.get('description') || ''),
          cycle: String(fd.get('cycle') || 0),
          published: '1',
          filename: file.name || '',
        });
        await api('/api/v6/admin/elections/video/upload?' + qs.toString(), {
          method: 'POST',
          body: file,
          headers: { 'Content-Type': file.type || 'application/octet-stream' },
        });
        toast('Видео загружено на сервер.');
        const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
      } catch (e) {
        toast(e.message, true);
        if (submitBtn) { submitBtn.disabled = false; submitBtn.textContent = 'Загрузить файл'; }
      }
      return;
    }
    if (form.id === 'cmcv-vid-yt') {
      ev.preventDefault();
      if (submitBtn) submitBtn.disabled = true;
      const fd = new FormData(form);
      try {
        await api('/api/v6/admin/elections/videos/youtube', {
          method: 'POST',
          body: { title: String(fd.get('title') || ''), url: String(fd.get('url') || ''), description: String(fd.get('description') || ''), cycle: Number(fd.get('cycle') || 0), published: true },
        });
        toast('YouTube-ролик добавлен.');
        const h = document.getElementById('cm-admin-elections-host'); if (h) renderAdminElections(h);
      } catch (e) {
        toast(e.message, true);
        if (submitBtn) submitBtn.disabled = false;
      }
      return;
    }
    if (form.id === 'cmcv-calc-form') {
      ev.preventDefault();
      const fd = new FormData(form);
      try {
        const r = await api('/api/v6/admin/elections/calc-preview', {
          method: 'POST',
          body: { kind: 'event', escrow: Number(fd.get('escrow')), prizeCap: Number(fd.get('prizeCap')), participants: Number(fd.get('participants')) },
        });
        const out = document.getElementById('cmcv-calc-out');
        const res = r.result;
        if (out && res) {
          out.textContent = res.held
            ? `Приз: ${res.toPrize} АР · Президент: ${res.toPresident} АР · В казну: ${res.toTreasury ?? res.toFunds} АР (порог потолка: ${res.sCap} АР)`
            : `Событие не состоялось (< 3 участников): возврат ${res.refunded} АР.`;
        }
      } catch (e) { toast(e.message, true); }
      return;
    }
    if (form.id === 'cmcv-bot-form') {
      ev.preventDefault();
      if (submitBtn) submitBtn.disabled = true;
      const fd = new FormData(form);
      try {
        const r = await api('/api/v6/admin/elections/bot-tokens', { method: 'POST', body: { label: String(fd.get('label') || '') } });
        const box = document.getElementById('cmcv-bot-new-token');
        if (box && r.item?.token) {
          box.innerHTML = `<div class="cmcv-token-box">Сохраните ключ сейчас (повторно не показывается):<br>${esc(r.item.token)}</div>`;
        }
        toast('Ключ бота создан.');
      } catch (e) {
        toast(e.message, true);
      } finally {
        if (submitBtn) submitBtn.disabled = false;
      }
    }
  });

  function ensureStandaloneHost(view) {
    let host = document.getElementById('cmcv-standalone-host');
    if (!host && view && view.parentNode) {
      host = document.createElement('section');
      host.id = 'cmcv-standalone-host';
      host.className = 'container';
      host.hidden = true;
      view.parentNode.insertBefore(host, view.nextSibling);
    }
    return host;
  }

  function mountTick() {
    injectTopNav();
    const { page, tab } = routeParts();
    const view = document.getElementById('view');
    const standalone = ensureStandaloneHost(view);

    if (page === 'elections' && view && standalone) {
      view.hidden = true;
      standalone.hidden = false;
      if (standalone.dataset.cmcvOwned !== 'elections') {
        standalone.dataset.cmcvOwned = 'elections';
        renderPublicPage(standalone);
      }
      return;
    }
    if (page === 'account' && tab === 'contracts' && view && standalone) {
      view.hidden = true;
      standalone.hidden = false;
      if (standalone.dataset.cmcvOwned !== 'contracts') {
        standalone.dataset.cmcvOwned = 'contracts';
        renderAccountContracts(standalone);
      }
      return;
    }
    if (standalone && !standalone.hidden) {
      standalone.hidden = true;
      delete standalone.dataset.cmcvOwned;
    }
    if (view && view.hidden) {
      view.hidden = false;
    }
    if (page === 'account' && tab === 'elections') {
      const ahost = document.getElementById('cm-account-elections-host');
      if (ahost && !ahost.dataset.cmcvMounted) {
        ahost.dataset.cmcvMounted = '1';
        renderAccountElections(ahost);
      }
    }
    if (page === 'admin' && tab === 'elections') {
      const host = document.getElementById('cm-admin-elections-host');
      if (host && !host.dataset.cmcvMounted) {
        host.dataset.cmcvMounted = '1';
        renderAdminElections(host);
      }
    }
  }

  window.CMCivic = { renderPublicPage, renderAccountElections, renderAccountContracts, renderAdminElections };

  let t = 0;
  function sched() {
    if (t) return;
    t = setTimeout(() => { t = 0; mountTick(); }, 55);
  }
  window.addEventListener('hashchange', () => {
    const { page, tab } = routeParts();
    const view = document.getElementById('view');
    const standalone = document.getElementById('cmcv-standalone-host');
    if (page !== 'elections' && !(page === 'account' && tab === 'contracts')) {
      if (standalone) { standalone.hidden = true; delete standalone.dataset.cmcvOwned; }
      if (view) view.hidden = false;
    }
    setTimeout(mountTick, 20);
  });
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      mountTick();
      setTimeout(mountTick, 180);
      new MutationObserver(sched).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    mountTick();
    setTimeout(mountTick, 180);
    new MutationObserver(sched).observe(document.body, { childList: true, subtree: true });
  }
})();
