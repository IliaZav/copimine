/* CopiMine R125 Clean UX Controller, 24/7 Live Server Console, Dual-Scope BlueMap & Download Polish */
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

  // Keep outdated "/play" links pointing to the launcher guide & clean legacy labels
  function fixLegacyLinks() {
    document.querySelectorAll('a[href="/play"], a[href="#download/mods"]').forEach(a => {
      a.setAttribute('href', '#download/launcher');
      if (/скачать мод/i.test(a.textContent || '')) {
        a.textContent = a.textContent.replace(/скачать мод/gi, 'Скачать лаунчер');
      }
    });
    // Strip leftover pixel/garland DOM nodes if any stale script injected them
    document.querySelectorAll('#cm-px-garland, .cm-px-garland, .cm-px-cat, .cm-px-trees').forEach(el => el.remove());

    // Normalize ALL-CAPS button text on #account ("ТОВАРЫ ЗА СМ" -> "Товары за CM")
    document.querySelectorAll('a.btn, button.btn').forEach(btn => {
      const txt = (btn.textContent || '').trim();
      if (txt === 'ТОВАРЫ ЗА СМ') btn.textContent = 'Товары за CM';
      else if (txt === 'КАК ЗАЙТИ') btn.textContent = 'Как зайти';
    });
  }

  // ===== Live Manifest Cache for #download/launcher =====
  let liveManifest = null;
  let manifestFetching = false;
  async function loadLiveManifest() {
    if (liveManifest || manifestFetching) return liveManifest;
    manifestFetching = true;
    try {
      const r = await fetch('/api/v1/launcher/manifest', { cache: 'no-store' });
      if (r.ok) {
        const d = await r.json();
        if (d && d.launcher) {
          liveManifest = d;
          if (window.CM?.state?.config && d.launcher.url) {
            window.CM.state.config.launcherUrl = d.launcher.url;
            if (d.minecraft) window.CM.state.config.gameVersion = d.minecraft;
          }
          if (topRoute() === 'download' && window.CM?.render) window.CM.render();
        }
      }
    } catch (_) {
    } finally {
      manifestFetching = false;
    }
    return liveManifest;
  }

  // ===== R125 Enhanced #download/launcher Renderer =====
  function installDownloadRenderer() {
    const M = window.CM;
    if (!M?.renderers || window.__CM_R125_DL_INSTALLED__) return;
    window.__CM_R125_DL_INSTALLED__ = true;
    const E = M.esc || (s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])));
    const ico = typeof window.icon === 'function' ? window.icon : () => '';

    M.renderers.download = () => {
      const cfg = M.state?.config || {};
      const m = liveManifest;
      const ver = m?.launcher?.version ? ` v${E(m.launcher.version)}` : '';
      const mcVer = E(m?.minecraft || cfg.gameVersion || '26.4');
      const loaderVer = E(m?.fabricLoader || '0.20.1');
      const sizeMb = m?.launcher?.bytes ? `${(Number(m.launcher.bytes) / 1048576).toFixed(1)} МБ` : '';
      const hasUrl = Boolean(m?.launcher?.url || cfg.launcherUrl);
      const isAuth = Boolean(M.me?.());
      const dlAction = isAuth
        ? `<a href="${E(m?.launcher?.url || cfg.launcherUrl || '#download/launcher')}" class="btn primary mt12" data-cm-personal-download="1">${ico('download')}Скачать лаунчер${ver}${sizeMb ? ` · ${sizeMb}` : ''}</a>`
        : hasUrl
          ? `<button type="button" class="btn primary mt12" data-action="download-launcher">${ico('download')}Скачать лаунчер${ver}${sizeMb ? ` · ${sizeMb}` : ''}</button>`
          : `<button type="button" class="btn primary mt12" data-action="download-launcher">${ico('download')}Скачать лаунчер</button>`;

      if (!liveManifest && !manifestFetching) void loadLiveManifest();

      return `<section class="download-top">
        <div class="success-check">${ico('download')}</div>
        <h1>Скачать лаунчер</h1>
        <p>Windows 64-bit · клиент Minecraft ${mcVer} (Fabric ${loaderVer}), мод CopiMine, голосовой чат и ресурспак устанавливаются и обновляются автоматически.${isAuth ? ' Вы авторизованы — установщик автоматически подключит ваш аккаунт.' : ''}</p>
        ${dlAction}
      </section>
      <div class="installation-grid">
        <div class="panel installation-steps">
          <h2>Как начать играть</h2>
          ${[
            ['Запусти лаунчер', 'Открой скачанный файл CopimineLauncher и при желании выбери отдельную папку игры в настройках.'],
            ['Войди через сайт', isAuth ? 'Аккаунт подключится автоматически при первом запуске или по кнопке «Войти» в лаунчере.' : 'Нажми «Войти» — откроется браузер. Подтверди вход, пароль останется только на сайте.'],
            ['Нажми «Играть»', 'Лаунчер сам обновит сборку по P2P, подключит сервер play.copimine.ru с ресурспаком и включит русский язык.'],
          ].map(([h, p], i) => `<div class="installation-step"><span>${i + 1}</span><div><h3>${h}</h3><p>${p}</p></div></div>`).join('')}
        </div>
        <aside>
          <section class="panel">
            <span class="label">Адрес сервера</span>
            <h2 class="server-address">${E(cfg.serverIp || 'play.copimine.ru')}</h2>
            ${M.btn('Скопировать IP', 'copy-ip', 'copy', 'primary wide')}
            <dl class="detail-specs">
              <div><dt>Minecraft</dt><dd>${mcVer}</dd></div>
              <div><dt>Клиент</dt><dd>Fabric ${loaderVer}</dd></div>
              <div><dt>Java</dt><dd>21+ (встроенный подбор)</dd></div>
            </dl>
            <p class="hint">Не добавляй https:// и лишние пробелы.</p>
          </section>
          <section class="panel mt">
            <h3>Нужна помощь?</h3>
            <p class="mt12">Если лаунчер не запускается, приложи текст ошибки в обращении — пароли и токены отправлять не нужно.</p>
            ${M.link('Написать в поддержку', '#account/support', 'chat', 'wide mt')}
            ${M.btn('Открыть Discord', 'discord', 'discord', 'ghost wide mt12')}
          </section>
        </aside>
      </div>`;
    };
  }

  // ===== R125 Dual-Scope BlueMap Viewer (Public Fog-of-War vs Admin Full Pregen) =====
  function installDualScopeMap() {
    const M = window.CM, V = window.CMV4, X = window.CM6, W = window.CM5;
    if (!M?.renderers || !W?.adminExtensions || !X?.request || window.__CM_R125_MAP_INSTALLED__) return;
    window.__CM_R125_MAP_INSTALLED__ = true;

    const E = M.esc;
    const H = M.handlers;
    const F = M.forms;
    const homes = {
      overworld: ':64:0:8:' + (innerWidth < 640 ? 90 : 75) + ':0:0:0:1:flat',
      nether: ':64:0:8:' + (innerWidth < 640 ? 90 : 75) + ':0:0:0:1:flat',
      end: ':64:0:8:' + (innerWidth < 640 ? 90 : 75) + ':0:0:0:1:flat',
    };
    let info = null, admin = null, scope = 'private', timer = null, busy = false, loaded = false, error = '', dimension = 'overworld', camera = homes.overworld;
    const cameras = { ...homes };
    const labels = {
      queued: 'В очереди',
      waiting_for_resources: 'Ожидает свободных ресурсов',
      running: 'Сборка снимка BlueMap',
      validating: 'Проверка файлов',
      publishing: 'Публикация снимка',
      completed: 'Снимок опубликован',
      failed: 'Ошибка публикации',
    };
    const errors = {
      game_unavailable: 'Игровой сервер не ответил.',
      bluemap_unavailable: 'Файлы BlueMap на сервере ещё не готовы.',
      low_disk_space: 'Недостаточно свободного места на диске.',
      invalid_publication: 'Файлы карты не прошли проверку целостности.',
      missing_map_metadata: 'Нет настроек одного из измерений BlueMap.',
      no_maps_in_scope: 'В BlueMap не настроены слои public_* и admin_*.',
      publication_failed: 'Не удалось завершить публикацию карты.',
    };
    const fmtDate = value => value ? new Date(value * 1000).toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : 'Ещё не публиковалась';
    const intFmt = n => new Intl.NumberFormat('ru-RU').format(Math.trunc(Number(n) || 0));
    const btn = (label, action, ic = 'refresh', cls = '', extra = '') => M.btn(label, action, ic, cls, extra);

    function activeJob() {
      return admin?.job && ['queued', 'waiting_for_resources', 'running', 'validating', 'publishing'].includes(admin.job.status);
    }

    function cameraMode(cam, on) {
      const p = cam.split(':');
      if (p.length !== 10) return cam;
      p[6] = on ? (Number(p[6]) > 0.05 ? p[6] : '0.62') : '0';
      p[8] = on ? '0' : '1';
      p[9] = on ? 'perspective' : 'flat';
      return p.join(':');
    }

    function viewerUrl(isAdmin) {
      const privateView = isAdmin && scope === 'private';
      const url = privateView ? admin?.viewerUrl : info?.viewerUrl;
      if (!url) return null;
      const mode = privateView ? cameraMode(camera, false) : cameraMode(camera, !!info?.perspective);
      const v = (privateView ? admin?.publication?.publishedAt : info?.publishedAt) || info?.publishedAt || 0;
      return url + '?v=' + v + (privateView ? 'adm' : ((info?.perspective ? 'p' : 'f') + (info?.firstPerson ? '1' : '0'))) + '#' + (privateView ? 'admin_' : 'public_') + dimension + mode;
    }

    function rememberCamera() {
      try {
        const hash = document.getElementById('production-map-frame')?.contentWindow.location.hash;
        if (hash && hash.includes(':')) {
          camera = hash.slice(hash.indexOf(':'));
          cameras[dimension] = camera;
        }
      } catch (_) {}
    }

    function stateHtml() {
      const j = admin?.job;
      const pub = admin?.publication || {};
      const sf = admin?.scopeFiles || pub.scopeFiles || {};
      return `<div class="production-map-state" role="status" aria-live="polite">
        ${j ? M.pill(labels[j.status] || j.status, j.status === 'completed' ? 'green' : j.status === 'failed' ? 'red' : '') : '<span class="hint">Публикация ещё не запускалась</span>'}
        ${j?.error ? `<span class="cm-map-err-txt">${E(errors[j.error] || j.error)}</span>` : ''}
      </div>
      <dl class="detail-specs">
        <div><dt>Последний снимок</dt><dd>${E(fmtDate(pub.publishedAt || info?.publishedAt))}</dd></div>
        <div><dt>Следующий по плану</dt><dd>${E(admin?.settings?.autoRefresh ? (admin.nextScheduledAt && admin.nextScheduledAt > Date.now() / 1000 ? fmtDate(admin.nextScheduledAt) : 'Скоро') : 'Выключено')}</dd></div>
        ${(sf.public || sf.private || pub.files) ? `<div><dt>Тайлы (откр. / полн.)</dt><dd>${sf.public || sf.private ? `${intFmt(sf.public || 0)} / ${intFmt(sf.private || 0)}` : intFmt(pub.files || 0)}</dd></div>` : ''}
      </dl>`;
    }

    function settingsHtml() {
      const c = admin?.settings || {};
      return `<section class="panel production-map-settings mt">
        <div class="panel-head"><div><h2>Настройки публикации</h2><p class="hint">Публичная карта показывает только открытые игроками чанки (min-inhabited-time &gt; 0). В админке видна вся прогруженная область мира.</p></div></div>
        <form data-form="v6-map-settings">
          <div class="v6-form-grid three">
            <label class="check-row"><input type="checkbox" name="enabled" ${c.enabled !== false ? 'checked' : ''}><span>Показывать публичную карту</span></label>
            <label class="check-row"><input type="checkbox" name="autoRefresh" ${c.autoRefresh ? 'checked' : ''}><span>Автообновление по расписанию</span></label>
            <label class="check-row"><input type="checkbox" name="perspective" ${c.perspective ? 'checked' : ''}><span>Разрешить 3D-обзор на публичной</span></label>
            <label class="check-row"><input type="checkbox" name="firstPerson" ${c.firstPerson ? 'checked' : ''}><span>Разрешить вид от первого лица</span></label>
            <label class="check-row"><input type="checkbox" disabled><span>Метки игроков отключены</span></label>
            ${V.field('Интервал публикации, мин', 'intervalMinutes', c.intervalMinutes || 360, 'number', 'required min="60" max="10080"')}
            ${V.field('Задержка публикации, мин', 'minAgeMinutes', c.minAgeMinutes || 0, 'number', 'required min="0" max="1440"')}
          </div>
          ${V.field('Причина изменения', 'reason', '', 'text', 'required minlength="5" maxlength="500" placeholder="Например: обновить интервал после прогрузки мира"')}
          ${V.actions('Сохранить настройки')}
        </form>
      </section>`;
    }

    function view(isAdmin) {
      const privateView = isAdmin && scope === 'private';
      const url = viewerUrl(isAdmin);
      const dims = (privateView && admin?.dimensionsAdmin?.length) ? admin.dimensionsAdmin : (info?.dimensions || [
        { id: 'overworld', name: 'Обычный мир', available: false },
        { id: 'nether', name: 'Незер', available: false },
        { id: 'end', name: 'Энд', available: false },
      ]);
      const sideTitle = privateView ? 'Полная карта сервера' : 'Открытые территории';
      const sideDesc = privateView
        ? 'Полная прогруженная карта мира (включая предварительно сгенерированные чанки до ±20 000 блоков). Доступна только администрации.'
        : (info?.privacy || 'Показаны только территории, открытые игроками. Заранее прогруженные пустые чанки скрыты до посещения игроками.');

      const headerBlock = isAdmin
        ? ''
        : `<div class="page-head cm-map-head"><div><h1>Карта мира</h1><p>Территории, открытые игроками CopiMine. Заранее прогруженные пустые области скрыты до исследования.</p></div></div>`;

      return `<div class="v6-map-page ${isAdmin ? 'is-admin-map' : 'is-public-map'}">
        ${headerBlock}
        ${error ? `<div class="notice" role="alert">${E(error)} ${btn('Повторить', 'production-map-retry', 'refresh', 'small')}</div>` : ''}
        <div class="production-map-controls cm-map-toolbar">
          ${isAdmin ? `<div class="cm-map-seg" role="group" aria-label="Режим карты">
            ${[['private', 'Полная (прогруженная)'], ['public', 'Публичная (открытая игроками)']].map(([id, label]) =>
              `<button type="button" class="cm-map-tab ${scope === id ? 'active' : ''}" data-action="production-map-scope" data-scope="${id}" aria-pressed="${scope === id}">${label}</button>`
            ).join('')}
          </div>` : ''}
          <div class="cm-map-seg" role="group" aria-label="Измерение">
            ${[['overworld', 'Обычный мир'], ['nether', 'Незер'], ['end', 'Энд']].map(([id, name]) =>
              `<button type="button" class="cm-map-tab ${dimension === id ? 'active' : ''}" data-action="production-map-dimension" data-dimension="${id}" aria-pressed="${dimension === id}">${name}</button>`
            ).join('')}
          </div>
          <button type="button" class="btn ghost small cm-map-fs-btn" data-action="v6-map-fullscreen">${typeof window.icon === 'function' ? window.icon('expand') : ''}<span>На весь экран</span></button>
        </div>
        <div class="v6-map-layout">
          <section class="v6-map-main">
            <div class="production-map-stage" id="production-map-stage">
              ${url
                ? `<iframe class="production-map-frame" id="production-map-frame" src="${E(url)}" title="BlueMap — ${privateView ? 'полная карта сервера' : 'открытые игроками территории'}" allow="fullscreen" referrerpolicy="same-origin"></iframe>`
                : `<div class="v6-map-empty"><h2>${!loaded ? 'Загружаем карту…' : info?.enabled === false && !isAdmin ? 'Карта временно скрыта' : 'Снимок карты готовится'}</h2><p>${isAdmin ? 'Нажмите «Обновить карту сейчас», чтобы опубликовать актуальный снимок BlueMap.' : 'Снимок появится на сайте сразу после публикации.'}</p></div>`}
            </div>
            <p class="production-map-caption">Колёсико или жесты — масштаб и перемещение; координаты и инструменты камеры — внутри карты.</p>
          </section>
          <aside class="panel v6-map-sidebar">
            <div class="cm-map-mode-badge ${privateView ? 'is-admin' : 'is-public'}">${privateView ? 'Режим админа · ±20k прогрузка' : 'Туман войны · только открытое'}</div>
            <h2>${sideTitle}</h2>
            <p class="hint mt12">${E(sideDesc)}</p>
            <dl class="detail-specs mt">
              ${dims.map(d => `<div><dt>${E(d.name)}</dt><dd>${M.pill(d.available ? 'Активно' : 'Ожидает рендер', d.available ? 'green' : '')}</dd></div>`).join('')}
            </dl>
            ${isAdmin
              ? `<div id="production-map-job" class="mt">${stateHtml()}</div>${btn(activeJob() ? 'Публикация выполняется…' : 'Обновить карту сейчас', 'v6-map-refresh', 'refresh', 'primary wide mt', activeJob() ? 'disabled' : '')}`
              : `<dl class="detail-specs mt"><div><dt>Снимок от</dt><dd id="production-map-time">${E(fmtDate(info?.publishedAt))}</dd></div><div><dt>Метки игроков</dt><dd>Скрыты</dd></div></dl>`}
          </aside>
        </div>
        ${isAdmin ? settingsHtml() : ''}
      </div>`;
    }

    async function refresh(force = false) {
      if (busy) return;
      busy = true;
      const isAdm = M.UI.page === 'admin' && M.UI.tab === 'world';
      const oldUrl = viewerUrl(isAdm), first = !loaded;
      try {
        info = await X.request('/map');
        if (isAdm) admin = await X.request('/admin/map');
        error = '';
        loaded = true;
        const url = viewerUrl(isAdm);
        if (first || force || url !== oldUrl) M.render();
        else {
          const node = document.getElementById('production-map-job');
          if (node) node.innerHTML = stateHtml();
          const rf = document.querySelector('[data-action="v6-map-refresh"]');
          if (rf) {
            rf.disabled = !!activeJob();
            rf.textContent = activeJob() ? 'Публикация выполняется…' : 'Обновить карту сейчас';
          }
        }
      } catch (e) {
        error = e.message;
        loaded = true;
        if (first || force) M.render();
      } finally {
        busy = false;
      }
    }

    M.renderers.map = () => view(false);
    W.adminExtensions.world = () => view(true);
    X.refreshMap = refresh;
    window.CMBlueMap = { state: () => ({ info, admin, loaded, error, dimension, scope, viewerUrl: viewerUrl(false) }) };

    H['production-map-dimension'] = b => {
      rememberCamera();
      dimension = ['overworld', 'nether', 'end'].includes(b.dataset.dimension) ? b.dataset.dimension : 'overworld';
      camera = cameras[dimension] || homes[dimension];
      M.render();
    };
    H['production-map-scope'] = b => {
      rememberCamera();
      scope = b.dataset.scope === 'private' ? 'private' : 'public';
      M.render();
    };
    H['production-map-retry'] = () => refresh(true);
    H['v6-map-fullscreen'] = async () => {
      const n = document.getElementById('production-map-stage');
      if (document.fullscreenElement) await document.exitFullscreen();
      else if (n?.requestFullscreen) await n.requestFullscreen();
      else M.toast('Этот браузер не поддерживает полноэкранный режим.');
    };
    H['v6-map-refresh'] = () => M.openModal('Опубликовать новый снимок карты',
      '<p>Соберёт актуальные тайлы BlueMap с игрового сервера (открытые чанки для игроков + полная прогруженная карта для админки). Старая карта останется доступна на время сборки.</p>'
      + '<form data-form="production-map-refresh">' + V.field('Причина', 'reason', 'Ручное обновление карты', 'text', 'required minlength="5" maxlength="500"') + V.actions('Запустить публикацию') + '</form>');
    F['production-map-refresh'] = async (f, d) => {
      const r = await X.request('/admin/map/refresh', { method: 'POST', body: { reason: d.get('reason'), key: f.dataset.key || (f.dataset.key = X.uid('map')) } });
      M.closeModal();
      M.toast(r.message || 'Публикация поставлена в очередь (обычно стартует в течение минуты).');
      await refresh(true);
    };
    F['v6-map-settings'] = async (f, d) => {
      await X.request('/admin/map/settings', {
        method: 'POST',
        body: {
          enabled: !!d.get('enabled'),
          autoRefresh: !!d.get('autoRefresh'),
          perspective: !!d.get('perspective'),
          firstPerson: !!d.get('firstPerson'),
          intervalMinutes: Number(d.get('intervalMinutes')),
          minAgeMinutes: Number(d.get('minAgeMinutes')),
          showPlayers: false,
          reason: d.get('reason'),
        },
      });
      await refresh(true);
      M.toast('Настройки карты сохранены.');
    };

    V.after.push((page, tab) => {
      clearInterval(timer);
      timer = null;
      if (page === 'map' || (page === 'admin' && tab === 'world')) {
        if (!busy) void refresh();
        let bmTick = 0;
        timer = setInterval(() => {
          if (document.hidden) return;
          bmTick++;
          if (activeJob() || bmTick % 12 === 0) void refresh();
        }, 5000);
      }
    });
  }

  // ===== 24/7 Admin Live Server Console & Overview Live Hydration =====
  const QUICK_CMDS = [['Список игроков', 'list']];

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
    } catch (_) {}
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
    } catch (_) {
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
    const online = `${Number(data.playersOnline ?? 0)}/${Number(data.maxPlayers ?? 0)}`;
    const mem = data.heapUsedMb != null ? `${Number(data.heapUsedMb)}/${Number(data.heapMaxMb)} МБ` : '—';
    const tpsClass = (data.tps != null && Number(data.tps) >= 18) ? 'is-ok' : 'is-warn';
    box.innerHTML = [
      `<span class="cm-console-pill ${tpsClass}">TPS <strong>${tps}</strong></span>`,
      `<span class="cm-console-pill">MSPT <strong>${mspt}</strong></span>`,
      `<span class="cm-console-pill is-ok">Онлайн <strong>${online}</strong></span>`,
      `<span class="cm-console-pill">Память <strong>${mem}</strong></span>`,
      data.bridgeMode ? `<span class="cm-console-pill">Канал <strong>24/7</strong></span>` : '',
    ].join('');
  }

  function hydrateOverviewKpis(surface, tel) {
    if (!surface || !tel) return;
    const summary = surface.querySelector('.v6-server-summary');
    if (!summary) return;
    const panels = summary.querySelectorAll('section.panel');
    if (panels.length >= 3) {
      const m0 = panels[0].querySelector('strong.production-metric, strong');
      const m1 = panels[1].querySelector('strong.production-metric, strong');
      const m2 = panels[2].querySelector('strong.production-metric, strong');
      if (m0 && tel.online) {
        const tpsStr = tel.tps != null ? ` · ${Number(tel.tps).toFixed(1)} TPS` : '';
        m0.textContent = `Подключён${tpsStr}`;
        m0.classList.add('is-live-ok');
      }
      if (m1 && tel.online) {
        m1.textContent = `${Number(tel.playersOnline ?? 0)} / ${Number(tel.maxPlayers ?? 50)}`;
        m1.classList.add('is-live-ok');
      }
      if (m2 && (m2.textContent || '').trim() === 'Нет данных') {
        m2.textContent = 'Работает · PostgreSQL';
        m2.classList.add('is-live-ok');
      }
    }
  }

  async function mountActions(container, out, preloaded) {
    const make = (tag, label = '') => { const el = document.createElement(tag); el.textContent = label; return el; };
    const request = async (phase, body) => {
      const opt = { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } };
      if (body) { opt.method = 'POST'; opt.headers['Content-Type'] = 'application/json'; opt.headers['X-CSRF-Token'] = await getCsrf(); opt.body = JSON.stringify(body); }
      const r = await fetch('/api/v6/admin/console/actions' + (phase ? '/' + phase : ''), opt), d = await r.json().catch(() => ({}));
      if (!r.ok || !d.ok) throw Error(d?.detail?.message || d?.error?.message || d?.message || ('HTTP ' + r.status));
      return d;
    };
    let data;
    try { data = preloaded || await request(''); } catch (e) { if (container.isConnected) container.textContent = e.message; return; }
    if (!container.isConnected || !Array.isArray(data.operations)) return;
    if (!data.operations.length) { container.textContent = 'Для этой роли нет доступных действий.'; return; }
    const field = (root, name, control) => { const label = make('label', name); label.append(control); root.append(label); };
    const op = make('select'), ranges = make('div'), prepare = make('button', 'Проверить действие'), confirm = make('button', 'Подтвердить'), cancel = make('button', 'Отмена'), status = make('p');
    ranges.className = 'cm-console-ranges';
    prepare.type = confirm.type = cancel.type = 'button';
    prepare.className = 'btn small primary';
    confirm.className = 'btn small primary';
    cancel.className = 'btn small ghost';
    confirm.hidden = cancel.hidden = true;
    status.className = 'cm-console-status';
    status.setAttribute('role', 'status'); status.setAttribute('aria-live', 'polite');
    const groupNames = [];
    for (const spec of data.operations) {
      if (!groupNames.includes(spec.group)) groupNames.push(spec.group);
    }
    let activeGroup = 'ALL';
    const catRow = make('div');
    catRow.className = 'cm-console-cats';
    catRow.style.cssText = 'display:flex;flex-wrap:wrap;gap:6px;margin-bottom:6px;';
    const rebuildOptions = () => {
      op.replaceChildren();
      const groups = new Map();
      let firstAvail = null;
      for (const spec of data.operations) {
        if (activeGroup !== 'ALL' && spec.group !== activeGroup) continue;
        if (!groups.has(spec.group)) { const g = make('optgroup'); g.label = spec.group; groups.set(spec.group, g); op.append(g); }
        const o = make('option', spec.label + (spec.needsGameSession ? ' (в игре)' : ''));
        o.value = spec.id; o.disabled = !spec.available; groups.get(spec.group).append(o);
        if (!firstAvail && spec.available) firstAvail = spec;
      }
      if (firstAvail) op.value = firstAvail.id;
    };
    const renderCatPills = () => {
      catRow.replaceChildren();
      for (const [id, lbl] of [['ALL', 'Все'], ...groupNames.map(g => [g, g])]) {
        const b = make('button', lbl);
        b.type = 'button';
        b.className = 'btn small ' + (activeGroup === id ? 'primary' : 'ghost');
        b.style.cssText = 'min-height:28px;padding:3px 10px;font-size:12px;';
        b.onclick = () => { activeGroup = id; renderCatPills(); rebuildOptions(); draw(); };
        catRow.append(b);
      }
    };
    const first = data.operations.find(a => a.available);
    if (!first) { container.textContent = 'Действия недоступны. Проверьте права и подключение к серверу.'; return; }
    renderCatPills();
    rebuildOptions();
    const controlsRow = make('div');
    controlsRow.className = 'cm-console-controls-row';
    field(controlsRow, 'Действие', op);
    controlsRow.append(ranges);
    const btnRow = make('div');
    btnRow.className = 'cm-console-btn-row';
    btnRow.append(prepare, confirm, cancel);
    if (groupNames.length > 1) container.append(catRow);
    container.append(controlsRow, btnRow, status);

    let params = () => ({}), nonce = '', epoch = 0;
    const reset = () => { ++epoch; nonce = ''; confirm.hidden = cancel.hidden = true; status.textContent = ''; prepare.disabled = !first; };
    function draw() {
      reset(); ranges.replaceChildren();
      const spec = data.operations.find(x => x.id === op.value);
      if (!spec) return;
      let target, value, note;
      if (spec.target) {
        if (spec.id === 'pardon') { target = make('input'); target.placeholder = 'UUID из записи бана'; }
        else {
          target = make('select');
          const empty = make('option', 'Выберите игрока'); empty.value = ''; target.append(empty);
          for (const who of (data.players || [])) { const o = make('option', who.name); o.value = who.uuid; target.append(o); }
        }
        field(ranges, 'Игрок', target);
      }
      if (spec.options) {
        if (spec.options.includes('..')) { value = make('input'); value.type = 'number'; [value.min, value.max] = spec.options.split('..'); value.value = value.min; value.step = '1'; }
        else { value = make('select'); for (const v of spec.options.split('|')) { const o = make('option', v); o.value = v; value.append(o); } }
        field(ranges, 'Значение', value);
      }
      if (spec.text) { note = make('input'); note.maxLength = 180; note.placeholder = 'Текст или причина…'; field(ranges, 'Сообщение или причина', note); }
      prepare.disabled = !spec.available;
      if (!spec.available) status.textContent = spec.needsGameSession ? 'Войдите на сервер своим привязанным персонажем.' : 'Действие пока недоступно.';
      params = () => ({ operation: spec.id, targetUuid: target?.value.trim() || '', value: value?.value.trim() || '', note: note?.value.trim() || '' });
    }
    op.addEventListener('change', draw);
    ranges.addEventListener('input', reset);
    cancel.onclick = reset;
    prepare.onclick = async () => {
      reset(); const local = epoch; prepare.disabled = true;
      try {
        const res = await request('prepare', params());
        if (epoch !== local) return;
        nonce = res.confirmation;
        status.textContent = res.message + ' Подтверждение действует 45 секунд.';
        confirm.hidden = cancel.hidden = false;
      } catch (e) {
        if (epoch === local) { status.textContent = e.message; prepare.disabled = false; }
      }
    };
    confirm.onclick = async () => {
      if (!nonce) return;
      const body = { ...params(), confirmation: nonce };
      reset(); prepare.disabled = true;
      try {
        const res = await request('apply', body);
        out.textContent = res.message || 'Выполнено.';
        status.textContent = out.textContent;
      } catch (e) { status.textContent = e.message; } finally { prepare.disabled = false; }
    };
    draw();
  }

  let requestedAt = 0;
  async function mountAdminConsole() {
    if (!window.CM6?.canAdmin?.()) return;
    const h = String(location.hash || '');
    // Mount ONLY on #admin/overview and #admin/monitor (never clutter #admin/world or #admin/players!)
    if (!/^#admin(?:\/(?:overview|monitor))?(?:\?|$)/.test(h)) return;
    const view = document.getElementById('view');
    if (!view) return;
    // STRICTLY target .v71-admin-surface (never a nested KPI <section>!)
    const surface = view.querySelector('.v71-admin-surface');
    if (!surface || surface.querySelector('[data-cm-live-console]')) return;

    if (Date.now() - requestedAt < 1800) return;
    requestedAt = Date.now();
    const [initial, actions] = await Promise.all([
      fetchConsoleTelemetry(),
      fetch('/api/v6/admin/console/actions', { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } }).then(r => r.ok ? r.json() : null).catch(() => null),
    ]);
    if (!surface.isConnected || location.hash !== h || surface.querySelector('[data-cm-live-console]')) return;
    if (initial) hydrateOverviewKpis(surface, initial);
    if (!initial && !actions?.ok) return;

    const card = document.createElement('section');
    card.className = 'cm-console-card';
    card.dataset.cmLiveConsole = '1';
    card.innerHTML = `
      <div class="cm-console-head">
        <div>
          <h3>Игровой сервер · 24/7 консоль</h3>
          <p class="hint" style="margin:4px 0 0;font-size:13px;color:var(--muted)">Живая телеметрия и безопасные команды с сервера, даже при 0 игроков онлайн.</p>
        </div>
        <div class="cm-console-metrics" data-cm-tel><span class="cm-console-pill">Загрузка…</span></div>
      </div>
      <div class="cm-console-quick">
        ${QUICK_CMDS.map(([label, cmd]) => `<button type="button" class="btn small ghost" data-cm-qcmd="${cmd}">${label}</button>`).join('')}
        <a class="btn small ghost" href="#admin/moderation">Античит и апелляции</a>
        <a class="btn small ghost" href="#admin/world">Полная карта мира</a>
        <a class="btn small ghost" href="#admin/elections">Выборы и казна</a>
        <a class="btn small ghost" href="#admin/players">Игроки и досье</a>
      </div>
      <div class="cm-console-typed" data-cm-typed></div>
      <pre class="cm-console-out" data-cm-cout aria-live="polite">Нажмите «Список игроков» или выберите действие выше.</pre>
    `;

    // Place cleanly right after the top KPI strip (or Fabric summary card)
    const fabCard = surface.querySelector('[data-cm-fabric-card]');
    const kpiStrip = surface.querySelector('.v6-server-summary');
    const anchor = fabCard || kpiStrip;
    if (anchor && anchor.parentNode === surface) {
      surface.insertBefore(card, anchor.nextSibling);
    } else {
      surface.prepend(card);
    }

    const telBox = card.querySelector('[data-cm-tel]');
    const outBox = card.querySelector('[data-cm-cout]');
    mountActions(card.querySelector('[data-cm-typed]'), outBox, actions);
    const submitBtn = card.querySelector('[data-cm-qcmd]');

    const refreshTel = () => fetchConsoleTelemetry().then(d => {
      renderTelemetryPills(telBox, d);
      if (d) hydrateOverviewKpis(surface, d);
      if (d && d.tps != null) {
        surface.querySelectorAll('.cm-el-notice').forEach(n => {
          if ((n.textContent || '').includes('TPS: —')) n.style.display = 'none';
        });
      }
    });

    if (initial) {
      renderTelemetryPills(telBox, initial);
    } else {
      telBox.hidden = true;
      outBox.textContent = 'Выберите доступную операцию.';
    }

    async function runCmd(cmdStr) {
      const clean = String(cmdStr || '').trim().replace(/^\/+/, '');
      if (clean !== 'list') return;
      submitBtn.disabled = true;
      const ts = new Date().toLocaleTimeString('ru-RU');
      outBox.textContent = `[${ts}] > /${clean}\nВыполняем…`;
      try {
        const res = await execServerCommand(clean);
        const lines = Array.isArray(res.output) && res.output.length
          ? res.output.filter(Boolean).join('\n') || 'Никого нет в игре.'
          : (res.message || 'Команда выполнена.');
        const ms = res.durationMs != null ? ` (${res.durationMs} мс)` : '';
        outBox.textContent = `[${ts}] > /${clean}${ms}\n${lines}`;
        refreshTel();
      } catch (err) {
        outBox.textContent = `[${ts}] > /${clean}\nОшибка: ${err.message || err}`;
      } finally {
        submitBtn.disabled = false;
      }
    }

    card.querySelectorAll('[data-cm-qcmd]').forEach(btn => {
      btn.addEventListener('click', () => runCmd(btn.dataset.cmQcmd));
    });
  }

  let tickTimer = 0;
  function schedulePolish() {
    if (tickTimer) return;
    tickTimer = setTimeout(() => {
      tickTimer = 0;
      installDownloadRenderer();
      installDualScopeMap();
      fixLegacyLinks();
      mountAdminConsole();
    }, 80);
  }

  window.addEventListener('pagehide', () => {
    document.querySelectorAll('[data-cm-live-console]').forEach(x => x.remove());
    requestedAt = 0;
  });
  window.addEventListener('pageshow', () => { if (document.readyState !== 'loading') schedulePolish(); });
  window.addEventListener('hashchange', () => {
    requestedAt = 0;
    animateRouteTransition();
    setTimeout(schedulePolish, 60);
  });

  function boot() {
    lastTopRoute = topRoute();
    installDownloadRenderer();
    installDualScopeMap();
    fixLegacyLinks();
    mountAdminConsole();
    new MutationObserver(schedulePolish).observe(document.body, { childList: true, subtree: true });
  }

  // Install renderer overrides immediately so the very first render uses R125 map & download views
  installDownloadRenderer();
  installDualScopeMap();

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }
})();
