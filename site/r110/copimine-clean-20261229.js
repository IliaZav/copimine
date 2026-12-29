/* CopiMine Clean UX Controller & 24/7 Live Server Console (2026-12-29) */
(function () {
  'use strict';

  let lastTopRoute = '';

  function topRoute() {
    const h = String(location.hash || '#home').replace(/^#/, '');
    return h.split(/[/?]/, 1)[0] || 'home';
  }

  function animateRouteTransition() {
    const r = topRoute();
    if (r === lastTopRoute) return;
    const prev = lastTopRoute;
    lastTopRoute = r;
    if (prev) {
      window.scrollTo({ top: 0, left: 0, behavior: 'instant' });
    }
    const target = (r === 'elections')
      ? (document.getElementById('cmcv-standalone-host') || document.getElementById('view'))
      : document.getElementById('view');
    if (!target) return;
    target.classList.remove('cm-route-enter');
    void target.offsetWidth;
    target.classList.add('cm-route-enter');
  }

  // Keep outdated "/play" links pointing to the launcher guide
  function fixLegacyLinks() {
    document.querySelectorAll('a[href="/play"], a[href="#download/mods"]').forEach(a => {
      if (a.getAttribute('href') === '/play') {
        a.setAttribute('href', '#download/launcher');
      } else if (a.getAttribute('href') === '#download/mods') {
        a.setAttribute('href', '#download/launcher');
      }
      if (/скачать мод/i.test(a.textContent || '')) {
        a.textContent = a.textContent.replace(/скачать мод/gi, 'Скачать лаунчер');
      }
    });
    // Strip leftover pixel/garland DOM nodes if any stale script injected them
    document.querySelectorAll('#cm-px-garland, .cm-px-garland, .cm-px-cat, .cm-px-trees').forEach(el => el.remove());
  }

  // ===== 24/7 Admin Live Server Console (Works even with 0 admins/players online) =====
  const QUICK_CMDS = [
    ['Список игроков', 'list'],
    ['TPS / Spark', 'spark tps'],
    ['Статус ивента', 'cmevent status'],
    ['День', 'time set day'],
    ['Ясная погода', 'weather clear'],
    ['Сохранить мир', 'save-all'],
  ];

  async function getCsrf() {
    if (window.CM6?.csrf) return window.CM6.csrf;
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store' });
      if (r.ok) {
        const d = await r.json();
        if (d?.csrf) {
          if (window.CM6) window.CM6.csrf = d.csrf;
          return d.csrf;
        }
      }
    } catch {}
    return '';
  }

  async function fetchConsoleTelemetry() {
    try {
      const r = await fetch('/api/v6/admin/console/telemetry', {
        credentials: 'same-origin',
        cache: 'no-store',
        headers: { Accept: 'application/json' },
      });
      if (!r.ok) return null;
      return await r.json();
    } catch {
      return null;
    }
  }

  async function execServerCommand(command) {
    const csrf = await getCsrf();
    const r = await fetch('/api/v6/admin/console/exec', {
      method: 'POST',
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        ...(csrf ? { 'X-CSRF-Token': csrf } : {}),
      },
      body: JSON.stringify({ command }),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      throw new Error(data?.error?.message || data?.detail?.message || `HTTP ${r.status}`);
    }
    return data;
  }

  function renderTelemetryPills(box, data) {
    if (!box) return;
    if (!data || !data.online) {
      box.innerHTML = `<span class="cm-console-pill is-warn">Мост: <strong>не в сети</strong></span>`;
      return;
    }
    const tps = data.tps != null ? Number(data.tps).toFixed(1) : '—';
    const mspt = data.mspt != null ? Number(data.mspt).toFixed(1) + ' мс' : '—';
    const online = `${data.playersOnline ?? 0}/${data.maxPlayers ?? 50}`;
    const mem = data.heapUsedMb != null ? `${data.heapUsedMb}/${data.heapMaxMb} МБ` : '—';
    const tpsClass = (data.tps != null && Number(data.tps) >= 18) ? 'is-ok' : 'is-warn';
    box.innerHTML = [
      `<span class="cm-console-pill ${tpsClass}">TPS <strong>${tps}</strong></span>`,
      `<span class="cm-console-pill">MSPT <strong>${mspt}</strong></span>`,
      `<span class="cm-console-pill is-ok">Онлайн <strong>${online}</strong></span>`,
      `<span class="cm-console-pill">Память <strong>${mem}</strong></span>`,
      data.bridgeMode ? `<span class="cm-console-pill">Канал <strong>24/7</strong></span>` : '',
    ].join('');
  }

  function mountAdminConsole() {
    const h = String(location.hash || '');
    if (!/^#admin(?:\/(?:overview|monitor|world|players))?(?:\?|$)/.test(h)) return;
    const view = document.getElementById('view');
    if (!view || view.querySelector('[data-cm-live-console]')) return;
    const host = view.querySelector('.admin-surface, .admin-main, main, section') || view;
    if (!host) return;

    const card = document.createElement('section');
    card.className = 'cm-console-card';
    card.dataset.cmLiveConsole = '1';
    card.innerHTML = `
      <div class="cm-console-head">
        <div>
          <h3>Консоль сервера Fabric (24/7 без онлайна админов)</h3>
          <p class="hint" style="margin:4px 0 0;font-size:13px;color:var(--muted)">Команды выполняются напрямую в процессе сервера с журналом аудита и защитой высших админов.</p>
        </div>
        <div class="cm-console-metrics" data-cm-tel><span class="cm-console-pill">Загрузка…</span></div>
      </div>
      <div class="cm-console-quick">
        ${QUICK_CMDS.map(([label, cmd]) => `<button type="button" class="btn small ghost" data-cm-qcmd="${cmd}">${label}</button>`).join('')}
      </div>
      <form class="cm-console-form" data-cm-cform>
        <input type="text" name="cmd" placeholder="Введите команду без слеша, например: say Сервер обновится через 5 минут" autocomplete="off" spellcheck="false" required>
        <button type="submit" class="btn primary">Выполнить</button>
      </form>
      <pre class="cm-console-out" data-cm-cout aria-live="polite">Готово к выполнению команд. Работает даже при 0 игроков на сервере.</pre>
    `;

    // Place right after Fabric summary card if present, otherwise append
    const fabCard = host.querySelector('[data-cm-fabric-card]');
    if (fabCard && fabCard.parentNode) {
      fabCard.parentNode.insertBefore(card, fabCard.nextSibling);
    } else {
      host.appendChild(card);
    }

    const telBox = card.querySelector('[data-cm-tel]');
    const outBox = card.querySelector('[data-cm-cout]');
    const form = card.querySelector('[data-cm-cform]');
    const input = form.querySelector('input[name="cmd"]');
    const submitBtn = form.querySelector('button[type="submit"]');

    const refreshTel = () => fetchConsoleTelemetry().then(d => {
      renderTelemetryPills(telBox, d);
      // Hide stale "Почему сверху TPS: —" hint once live telemetry works
      if (d && d.tps != null) {
        view.querySelectorAll('.cm-el-notice').forEach(n => {
          if ((n.textContent || '').includes('TPS: —')) n.style.display = 'none';
        });
      }
    });
    refreshTel();

    async function runCmd(cmdStr) {
      const clean = String(cmdStr || '').trim().replace(/^\/+/, '');
      if (!clean) return;
      submitBtn.disabled = true;
      const ts = new Date().toLocaleTimeString('ru-RU');
      outBox.textContent = `[${ts}] > /${clean}\nВыполняем…`;
      try {
        const res = await execServerCommand(clean);
        const lines = Array.isArray(res.output) && res.output.length
          ? res.output.join('\n')
          : (res.message || 'Команда выполнена (пустой вывод).');
        const ms = res.durationMs != null ? ` (${res.durationMs} мс)` : '';
        outBox.textContent = `[${ts}] > /${clean}${ms}\n${lines}`;
        refreshTel();
      } catch (err) {
        outBox.textContent = `[${ts}] > /${clean}\nОшибка: ${err.message || err}`;
      } finally {
        submitBtn.disabled = false;
      }
    }

    form.addEventListener('submit', e => {
      e.preventDefault();
      const v = input.value;
      input.value = '';
      runCmd(v);
    });
    card.querySelectorAll('[data-cm-qcmd]').forEach(btn => {
      btn.addEventListener('click', () => runCmd(btn.dataset.cmQcmd));
    });
  }

  let tickTimer = 0;
  function schedulePolish() {
    if (tickTimer) return;
    tickTimer = setTimeout(() => {
      tickTimer = 0;
      fixLegacyLinks();
      mountAdminConsole();
    }, 80);
  }

  window.addEventListener('hashchange', () => {
    animateRouteTransition();
    setTimeout(schedulePolish, 60);
  });

  function boot() {
    lastTopRoute = topRoute();
    fixLegacyLinks();
    mountAdminConsole();
    new MutationObserver(schedulePolish).observe(document.body, { childList: true, subtree: true });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }
})();
