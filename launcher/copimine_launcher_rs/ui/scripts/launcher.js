/* CopiMine Launcher — UI State Machine, Bridge Adapter & Demo Mock */
(function () {
  'use strict';

  const DISCORD_URL = 'https://discord.gg/Z3yB5QGsQ';
  const SITE_URL = 'https://copimine.ru';
  const ACCOUNT_URL = 'https://copimine.ru/#account';

  const DEFAULT_SETTINGS = {
    ramGb: 6,
    width: 1920,
    height: 1080,
    fullscreen: false,
    gameDir: 'D:\\Games\\CopiMine',
    autoUpdateGame: true,
    autoUpdateLauncher: true,
    themeTime: 'day',
    themeOverride: 'off', // DISABLED seasonal themes (was 'auto')
  };

  const state = {
    launcherVersion: '2.0.0',
    settings: { ...DEFAULT_SETTINGS },
    auth: {
      authenticated: false,
      linked: false,
      mcLinked: false,
      userId: '',
      login: '',
      displayName: 'Гость',
      mcName: '',
      mcUuid: '',
      skinHeadUrl: 'assets/px/head-player.png',
      blocked: false,
      blockedReason: '',
      blockedUntil: 0,
    },
    manifest: {
      minecraft: '26.4',
      fabricLoader: '0.20.1',
      javaMin: 25,
      serverAddress: 'copimine.ru',
      discord: {
        invite: DISCORD_URL,
        guildId: '1499360677725343744',
        iconUrl: 'assets/discord-guild.webp',
      },
      // DISABLED seasonal/holiday themes (preserved in comments):
      // styling: { holidayEnabled: true, seasonMode: 'auto', holidaySchedules: null },
      styling: { holidayEnabled: false, seasonMode: 'off', holidaySchedules: null },
      launcher: { version: '1.0.0' },
      mod: { version: '0.15.2', mcVersion: '26.4', file: 'CopiMine-0.15.2+26.4.jar' },
      voicechat: { version: '2.6.28', mcVersion: '26.4', file: 'voicechat-fabric-2.6.28+26.4.jar' },
    },
    server: { online: null, players: 0, maxPlayers: 50, address: 'copimine.ru', error: '' },
    bans: { banned: false, bans: [] },
    gameState: { state: 'idle', title: '', sub: '' },
    updateProgress: { active: false, pct: 0, speedMbps: 0, etaSec: 0, downloadedMb: 0, totalMb: 0, filename: '', version: '' },
    moveProgress: { active: false, stage: '', pct: 0, filesDone: 0, filesTotal: 0, bytesDone: 0, bytesTotal: 0, speedMbps: 0, currentFile: '' },
    movePreview: null,
    launcherUpdateReady: false,
    forceUpdate: false,
    suppressedFailedVersion: false,
    failedUpdateReason: '',
    dismissedLauncherVersion: '',
    logs: [],
    consoleOpen: false,
    consoleLevel: 'ALL',
    deviceAuth: {
      active: false,
      deviceCode: '',
      userCode: '',
      authUrl: '',
      verificationUriComplete: `${SITE_URL}/#launcher-link`,
      registerUri: `${SITE_URL}/#auth/register`,
      pollTimer: 0,
    },
  };

  /* ===== Demo / Browser Mock Adapter (used when window.pywebview is absent) ===== */
  function createMockApi() {
    let mockLogs = [
      { ts: '12:00:01', level: 'INFO', message: 'CopiMine Launcher v1.0.0 инициализирован (demo mode)' },
      { ts: '12:00:02', level: 'INFO', message: 'Проверен манифест Minecraft Java 26.4 + Fabric 0.20.1' },
      { ts: '12:00:03', level: 'ANTICHEAT', message: 'Античит готов: строгий белый список модов (26.4)' },
    ];
    let mockSettings = { ...DEFAULT_SETTINGS };
    let mockAuth = {
      authenticated: true,
      linked: true,
      mcLinked: true,
      userId: 'demo-user-1',
      login: 'SudoKillDash9',
      displayName: 'SudoKillDash9',
      mcName: 'SudoKillDash9',
      mcUuid: '00000000-0000-4000-8000-000000000001',
      skinHeadUrl: 'assets/px/head-player.png',
      blocked: false,
      blockedReason: '',
      blockedUntil: 0,
    };
    let mockBans = { banned: false, bans: [] };
    let pollCounter = 0;

    return {
      isMock: true,
      async get_bootstrap() {
        return {
          ok: true,
          launcherVersion: '2.0.0',
          settings: { ...mockSettings },
          auth: { ...mockAuth },
          manifest: { ...state.manifest },
          server: { ...state.server },
          bans: { ...mockBans },
          logs: [...mockLogs],
          gameState: { state: 'idle' },
        };
      },
      async start_oauth_login(mode) {
        return {
          ok: true,
          authUrl: mode === 'register' ? `${SITE_URL}/#auth/register` : `${SITE_URL}/launcher-link`,
          port: 49123,
        };
      },
      async cancel_oauth_login() {
        return { ok: true };
      },
      async start_device_auth(mode) {
        pollCounter = 0;
        const code = 'CM-4K9P';
        return {
          ok: true,
          deviceCode: 'dev-demo-token',
          userCode: code,
          verificationUri: `${SITE_URL}/#launcher-link`,
          verificationUriComplete: mode === 'register'
            ? `${SITE_URL}/#auth/register?code=${code}`
            : `${SITE_URL}/#launcher-link?code=${code}`,
          registerUri: `${SITE_URL}/#auth/register?code=${code}`,
          expiresIn: 600,
          interval: 3,
        };
      },
      async poll_device_auth(deviceCode) {
        pollCounter += 1;
        if (!deviceCode) return { ok: false, status: 'expired' };
        return { ok: true, status: 'pending' };
      },
      async logout() {
        mockAuth = {
          authenticated: false,
          linked: false,
          mcLinked: false,
          userId: '',
          login: '',
          displayName: 'Гость',
          mcName: '',
          mcUuid: '',
          skinHeadUrl: 'assets/px/head-player.png',
          blocked: false,
          blockedReason: '',
          blockedUntil: 0,
        };
        mockBans = { banned: false, bans: [] };
        return { ok: true, auth: { ...mockAuth }, bans: { ...mockBans } };
      },
      async refresh_state() {
        return {
          ok: true,
          auth: { ...mockAuth },
          manifest: { ...state.manifest },
          server: { ...state.server },
          bans: { ...mockBans },
        };
      },
      async check_updates() {
        return {
          ok: true,
          updateAvailable: false,
          launcherUpdateAvailable: false,
          message: 'Установлены актуальные версии CopiMine 0.15.2 (MC 26.4)',
        };
      },
      async apply_launcher_update() {
        return { ok: true, started: false, message: 'Обновлений лаунчера не найдено' };
      },
      async launch_game() {
        if (mockBans.banned || mockAuth.blocked) {
          return { ok: false, error: 'account_blocked', message: 'Запуск заблокирован: активный бан аккаунта.' };
        }
        return { ok: true, started: true };
      },
      async save_settings(patch) {
        mockSettings = { ...mockSettings, ...(patch || {}) };
        return { ok: true, settings: { ...mockSettings } };
      },
      async choose_game_dir() {
        return { ok: true, path: mockSettings.gameDir };
      },
      async get_game_dir_info() {
        return { ok: true, info: { path: mockSettings.gameDir, exists: true, hasFiles: true, isInstalled: true, fileCount: 120, totalBytes: 850 * 1048576, freeBytes: 120 * 1073741824, driveLabel: 'D:' } };
      },
      async pick_install_dir() {
        return { ok: true, preview: { ok: true, path: mockSettings.gameDir, driveLabel: 'D:', freeBytes: 120 * 1073741824, requiredBytes: 1887436800, hasEnoughSpace: true, existingInstall: false, suggestedSubfolder: false, error: '' } };
      },
      async confirm_install_dir(targetDir) {
        mockSettings.gameDir = targetDir;
        return { ok: true, path: targetDir, settings: { ...mockSettings, gameDirConfirmed: true } };
      },
      async pick_move_target() {
        return { ok: true, preview: { ok: true, src: mockSettings.gameDir, dst: 'E:\\Games\\CopiMine', suggestedSubfolder: false, sameDrive: false, fileCount: 120, totalBytes: 850 * 1048576, requiredBytes: 980 * 1048576, freeBytes: 80 * 1073741824, hasEnoughSpace: true, error: '' } };
      },
      async move_game_dir(targetDir) {
        mockSettings.gameDir = targetDir;
        return { ok: true, result: { ok: true, oldDir: DEFAULT_SETTINGS.gameDir, newDir: targetDir, mode: 'verified_move', filesMoved: 120, bytesMoved: 850 * 1048576, warning: '', message: 'Перенесено (demo).' }, settings: { ...mockSettings } };
      },
      async open_path(target) {
        return { ok: true, target };
      },
      async open_external(url) {
        try { window.open(url, '_blank', 'noopener,noreferrer'); } catch {}
        return { ok: true, url };
      },
      async copy_text(text) {
        try {
          if (navigator.clipboard?.writeText) await navigator.clipboard.writeText(String(text || ''));
        } catch {}
        return { ok: true };
      },
      async get_logs() {
        return { ok: true, logs: [...mockLogs] };
      },
      async clear_logs() {
        mockLogs = [];
        return { ok: true };
      },
      async window_minimize() { return { ok: true }; },
      async window_toggle_maximize() { return { ok: true }; },
      async window_close() { return { ok: true }; },
    };
  }

  let mockApiInstance = null;
  function getApi() {
    if (window.pywebview && window.pywebview.api) return window.pywebview.api;
    if (!mockApiInstance) mockApiInstance = createMockApi();
    return mockApiInstance;
  }

  async function waitForBridge() {
    if (window.pywebview && window.pywebview.api) return window.pywebview.api;
    await new Promise(resolve => {
      let done = false;
      const finish = () => { if (!done) { done = true; resolve(); } };
      window.addEventListener('pywebviewready', finish, { once: true });
      setTimeout(finish, 180);
    });
    return getApi();
  }

  /* ===== Helpers ===== */
  const $ = id => document.getElementById(id);

  function fmtDate(msOrSec) {
    const n = Number(msOrSec || 0);
    if (!n) return 'Навсегда';
    const ms = n > 1e12 ? n : n * 1000;
    try {
      return new Intl.DateTimeFormat('ru-RU', {
        day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
      }).format(new Date(ms));
    } catch {
      return String(msOrSec);
    }
  }

  function fillSegs(id, total, lit) {
    const el = $(id);
    if (!el) return;
    el.innerHTML = '';
    const clamped = Math.max(0, Math.min(total, lit));
    for (let i = 0; i < total; i++) {
      const seg = document.createElement('i');
      if (i < clamped) seg.className = 'on';
      el.appendChild(seg);
    }
  }

  function showToast(level, title, message, durationMs, action) {
    const stack = $('toast-stack');
    if (!stack) return;
    const item = document.createElement('div');
    item.className = `toast is-${level || 'info'}`;

    const textWrap = document.createElement('div');
    if (title) {
      const strong = document.createElement('strong');
      strong.className = 'toast-title';
      strong.textContent = title;
      textWrap.appendChild(strong);
    }
    const body = document.createElement('span');
    body.textContent = message || '';
    textWrap.appendChild(body);
    if (action && action.label && typeof action.onClick === 'function') {
      const actBtn = document.createElement('button');
      actBtn.type = 'button';
      actBtn.textContent = action.label;
      actBtn.style.cssText = 'display:inline-flex;align-items:center;margin-top:6px;padding:4px 10px;border-radius:6px;border:1px solid rgba(255,255,255,.22);background:rgba(255,255,255,.12);color:#fff;font-size:11px;font-weight:700;cursor:pointer;';
      actBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        action.onClick();
      });
      textWrap.appendChild(document.createElement('br'));
      textWrap.appendChild(actBtn);
    }

    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'toast-close';
    close.setAttribute('aria-label', 'Закрыть уведомление');
    close.innerHTML = '<svg class="ico" width="10" height="10"><use href="#i-x"/></svg>';
    close.addEventListener('click', () => item.remove());

    item.appendChild(textWrap);
    item.appendChild(close);
    stack.appendChild(item);

    while (stack.children.length > 4) stack.firstElementChild.remove();
    const ttl = durationMs === undefined ? (level === 'error' || level === 'anticheat' ? 9000 : 4500) : durationMs;
    if (ttl > 0) setTimeout(() => { if (item.isConnected) item.remove(); }, ttl);
  }

  /* ===== UI Renderers ===== */
  function setTimeMode(night, persist) {
    const isNight = !!night;
    const scene = $('scene');
    const bg = $('scene-bg');
    const ico = document.querySelector('#time-ico use');
    if (scene) scene.classList.toggle('night', isNight);
    if (bg) bg.src = isNight ? 'assets/night.webp' : 'assets/spawn.webp';
    if (ico) ico.setAttribute('href', isNight ? '#i-sun' : '#i-moon');
    state.settings.themeTime = isNight ? 'night' : 'day';
    if (persist) {
      getApi().save_settings({ themeTime: state.settings.themeTime }).catch(() => {});
    }
  }

  function isAuthenticated() {
    const auth = state.auth || {};
    return Boolean(auth.authenticated || auth.userId || auth.linked);
  }

  function isMcLinked() {
    const auth = state.auth || {};
    if (typeof auth.mcLinked === 'boolean') return auth.mcLinked;
    return Boolean(auth.linked);
  }

  function isAccountBanned() {
    if (state.bans && state.bans.banned) return true;
    if (state.auth && state.auth.blocked) return true;
    const list = state.bans?.bans || [];
    return list.some(b => b && b.active);
  }

  function renderAuthAndBans() {
    const auth = state.auth || {};
    const authed = isAuthenticated();
    const mcLinked = isMcLinked();
    const banned = isAccountBanned();
    const chip = $('player-chip');
    const head = $('player-head');
    const nameEl = $('player-name');
    const statusText = $('player-status-text');
    const banBadge = $('player-ban-badge');

    const displayNick = auth.mcName || auth.displayName || auth.login || (authed ? 'Игрок' : 'Войти');
    const headUrl = auth.skinHeadUrl || 'assets/px/head-player.png';

    const fallbackHead = 'assets/px/head-player.png';
    const setHead = (imgEl) => {
      if (!imgEl) return;
      imgEl.onerror = () => { imgEl.onerror = null; imgEl.src = fallbackHead; };
      imgEl.src = headUrl;
    };
    setHead(head);
    if (nameEl) nameEl.textContent = displayNick;
    if (chip) {
      chip.classList.toggle('is-unlinked', !authed);
      chip.classList.toggle('is-banned', banned);
    }
    if (banBadge) banBadge.classList.toggle('hidden', !banned);

    const sHead = $('settings-profile-head');
    const sName = $('settings-profile-name');
    setHead(sHead);
    if (sName) {
      sName.innerHTML = '';
      sName.appendChild(document.createTextNode(`Профиль · ${displayNick}`));
      const small = document.createElement('small');
      if (authed && mcLinked) {
        small.textContent = 'Скин синхронизируется с copimine.ru';
      } else if (authed) {
        small.textContent = 'Привяжите ник на copimine.ru/#account/link';
      } else {
        small.textContent = 'Вход через copimine.ru';
      }
      sName.appendChild(small);
    }

    const lHead = $('linked-head');
    const lName = $('linked-name');
    const lSub = $('linked-sub');
    setHead(lHead);
    if (lName) lName.textContent = displayNick;
    if (lSub) {
      if (banned) lSub.textContent = 'Аккаунт ограничен (есть активный бан)';
      else if (!mcLinked) lSub.textContent = 'Вошёл через сайт · привяжите MC-ник на copimine.ru/#account';
      else lSub.textContent = 'Привязан к copimine.ru';
    }

    $('link-unlinked-view')?.classList.toggle('hidden', authed);
    $('link-linked-view')?.classList.toggle('hidden', !authed);

    // Active Ban Banner
    const activeBan = (state.bans?.bans || []).find(b => b && b.active);
    const banner = $('ban-banner');
    if (banner) {
      banner.classList.toggle('hidden', !banned);
      if (banned) {
        const reason = activeBan?.reason || auth.blockedReason || 'Доступ к игре ограничен';
        const until = activeBan
          ? (activeBan.permanent || !activeBan.expiresAt ? 'навсегда' : `до ${fmtDate(activeBan.expiresAt)}`)
          : (auth.blockedUntil ? `до ${fmtDate(auth.blockedUntil)}` : 'навсегда');
        $('ban-banner-title').textContent = 'ДОСТУП ОГРАНИЧЕН: АКТИВНЫЙ БАН';
        $('ban-banner-reason').textContent = `${reason} · ${until}`;
      }
    }

    renderBansModal();
    renderDock();
  }

  function renderBansModal() {
    const listEl = $('bans-list');
    const summaryEl = $('bans-summary');
    if (!listEl || !summaryEl) return;

    const banned = isAccountBanned();
    const bans = [...(Array.isArray(state.bans?.bans) ? state.bans.bans : [])];
    summaryEl.classList.toggle('is-banned', banned);
    if (banned) {
      summaryEl.textContent = 'Обнаружен активный бан. Запуск Minecraft заблокирован до снятия ограничения.';
    } else if (bans.length > 0) {
      summaryEl.textContent = 'Активных банов нет. Ниже показана история прошлых ограничений.';
    } else {
      summaryEl.textContent = 'Активных ограничений нет. Аккаунт чист.';
    }

    listEl.innerHTML = '';
    if (!bans.length && banned) {
      bans.push({
        id: 'site-block',
        source: 'site',
        reason: state.auth?.blockedReason || 'Аккаунт заблокирован',
        actor: 'Администрация',
        active: true,
        permanent: !state.auth?.blockedUntil,
        createdAt: 0,
        expiresAt: state.auth?.blockedUntil || 0,
      });
    }

    for (const b of bans) {
      const card = document.createElement('div');
      card.className = `ban-item${b.active ? ' is-active' : ''}`;

      const top = document.createElement('div');
      top.className = 'ban-item-top';

      const src = document.createElement('span');
      src.className = 'ban-source';
      src.textContent = String(b.source || 'game').toUpperCase();

      const st = document.createElement('span');
      st.className = 'ban-status';
      st.textContent = b.active ? 'АКТИВЕН' : 'ИСТЁК / СНЯТ';

      top.appendChild(src);
      top.appendChild(st);

      const reason = document.createElement('div');
      reason.className = 'ban-reason';
      reason.textContent = b.reason || 'Причина не указана';

      const meta = document.createElement('div');
      meta.className = 'ban-meta';
      const actor = b.actor || 'Система';
      const created = b.createdAt ? `Выдан: ${fmtDate(b.createdAt)}` : '';
      const expires = b.permanent || !b.expiresAt ? 'Срок: Навсегда' : `До: ${fmtDate(b.expiresAt)}`;
      meta.textContent = [actor, created, expires].filter(Boolean).join(' · ');

      card.appendChild(top);
      card.appendChild(reason);
      card.appendChild(meta);
      if (b.active) {
        const codeMatch = String(b.reason || '').match(/CM-AC-[A-Z0-9]{4,12}/i);
        const appealUrl = codeMatch
          ? `${SITE_URL}/#appeal?code=${encodeURIComponent(codeMatch[0].toUpperCase())}`
          : `${SITE_URL}/#appeal`;
        const appealBtn = document.createElement('button');
        appealBtn.type = 'button';
        appealBtn.textContent = codeMatch ? `Подать апелляцию (${codeMatch[0].toUpperCase()})` : 'Подать апелляцию на copimine.ru';
        appealBtn.style.cssText = 'margin-top:8px;padding:5px 11px;border-radius:6px;border:1px solid rgba(74,222,128,.35);background:rgba(34,197,94,.14);color:#bbf7d0;font-size:11px;font-weight:700;cursor:pointer;';
        appealBtn.addEventListener('click', () => getApi().open_external(appealUrl));
        card.appendChild(appealBtn);
      }
      listEl.appendChild(card);
    }
  }

  function pluralPlayers(n) {
    const abs = Math.abs(Math.trunc(Number(n) || 0)) % 100;
    const d = abs % 10;
    if (abs > 10 && abs < 20) return 'игроков';
    if (d === 1) return 'игрок';
    if (d >= 2 && d <= 4) return 'игрока';
    return 'игроков';
  }

  function renderServerInfo() {
    const srv = state.server || {};
    const playersEl = $('server-players');
    const addrEl = $('server-address');
    if (playersEl) {
      if (srv.online === null || srv.online === undefined) {
        playersEl.textContent = 'Проверка…';
      } else if (srv.online === false) {
        playersEl.textContent = srv.error ? 'Нет связи (VPN?)' : 'Сервер недоступен';
      } else {
        const count = Number(srv.players ?? 0);
        playersEl.textContent = `${count} ${pluralPlayers(count)} онлайн`;
      }
    }
    if (addrEl) addrEl.textContent = srv.address || state.manifest?.serverAddress || 'copimine.ru';
  }

  function renderDock() {
    const win = $('win');
    const xpDock = $('xp-dock');
    const grass = $('grass-trim');
    const verName = $('ver-name');
    const verPill = $('ver-pill');
    const verSub = $('ver-sub');
    const cornerTag = $('corner-tag');
    const playBtn = $('play-btn');
    const playTxt = $('play-txt');
    const playIco = $('play-ico');
    const updBtn = $('upd-btn');
    const updTxt = $('upd-txt');
    const updIco = document.querySelector('#upd-ico use');

    const mcVer = state.manifest?.minecraft || '26.4';
    const loaderVer = state.manifest?.fabricLoader || '0.20.1';
    const modVer = state.manifest?.mod?.version || '0.15.2';
    const upd = state.updateProgress || {};
    const gs = state.gameState || { state: 'idle' };
    const isUpdating = !!upd.active || gs.state === 'updating';
    const banned = isAccountBanned();

    if (win) win.classList.toggle('updating', isUpdating);
    if (xpDock) xpDock.classList.toggle('show', isUpdating);
    if (grass) grass.style.opacity = isUpdating ? '0' : '1';
    if (cornerTag) cornerTag.textContent = `${modVer} · ${mcVer}`;

    if (isUpdating) {
      const pct = Math.max(0, Math.min(100, Number(upd.pct || 0)));
      const lit = Math.round((pct / 100) * 44);
      fillSegs('dock-segs', 44, lit);
      const speedText = upd.speedMbps ? `СК.: ${Number(upd.speedMbps).toFixed(1).replace('.', ',')} МБ/С` : 'ЗАГРУЗКА';
      const etaText = upd.etaSec ? ` · ~${Math.ceil(upd.etaSec)} СЕК` : '';
      $('xp-speed').textContent = `${speedText}${etaText}`;
      const dl = Number(upd.downloadedMb || 0).toFixed(1).replace('.', ',');
      const tot = Number(upd.totalMb || 0).toFixed(1).replace('.', ',');
      $('xp-label').textContent = (tot !== '0,0' && Number(upd.totalMb || 0) >= Number(upd.downloadedMb || 0))
        ? `${Math.round(pct)}% · ${dl} / ${tot} МБ`
        : `${Math.round(pct)}%`;

      if (verName) verName.textContent = 'Обновление';
      if (verPill) verPill.textContent = upd.version || modVer;
      if (verSub) verSub.textContent = upd.filename || upd.stage || `CopiMine-${modVer}+${mcVer}.jar`;

      playBtn.disabled = true;
      playBtn.classList.remove('is-banned');
      playIco.style.display = 'none';
      playTxt.textContent = 'ЗАГРУЗКА…';

      updTxt.textContent = 'Отмена';
      updIco.setAttribute('href', '#i-x');
      return;
    }

    if (verName) verName.textContent = `CopiMine · ${mcVer}`;
    if (verPill) verPill.textContent = `Fabric ${loaderVer}`;
    if (gs.state === 'launching') {
      if (verSub) verSub.textContent = gs.sub || `Запуск Minecraft ${mcVer}…`;
    } else if (gs.state === 'running') {
      if (verSub) verSub.textContent = gs.sub || `Игра запущена (${mcVer})`;
    } else if (gs.state === 'error') {
      if (verSub) verSub.textContent = gs.sub || 'Ошибка запуска (см. консоль)';
    } else if (state.launcherUpdateReady) {
      if (verSub) verSub.textContent = `Обновление лаунчера ${state.manifest?.launcher?.version || ''}`.trim();
    } else {
      if (verSub) verSub.textContent = `Fabric ${loaderVer} · ${modVer}`;
    }

    if (banned) {
      playBtn.disabled = true;
      playBtn.classList.add('is-banned');
      playIco.style.display = 'none';
      playTxt.textContent = 'ДОСТУП ОГРАНИЧЕН';
    } else if (gs.state === 'launching' || gs.state === 'checking') {
      playBtn.disabled = true;
      playBtn.classList.remove('is-banned');
      playIco.style.display = 'none';
      playTxt.textContent = gs.state === 'checking' ? 'ПРОВЕРКА…' : 'ЗАПУСК…';
    } else if (gs.state === 'running') {
      playBtn.disabled = true;
      playBtn.classList.remove('is-banned');
      playIco.style.display = 'none';
      playTxt.textContent = 'В ИГРЕ';
    } else {
      playBtn.disabled = false;
      playBtn.classList.remove('is-banned');
      playIco.style.display = 'block';
      playTxt.textContent = 'ИГРАТЬ';
    }

    updTxt.textContent = state.launcherUpdateReady ? 'Обновить' : 'Проверить';
    updIco.setAttribute('href', '#i-refresh');
  }

  function syncRamSlider() {
    const ram = $('ram');
    const thumb = $('ram-thumb');
    const badge = $('ram-v');
    if (!ram || !thumb || !badge) return;
    const min = Number(ram.min || 2);
    const max = Math.max(min + 1, Number(ram.max || 12));
    const steps = max - min;
    const val = Math.max(0, Math.min(steps, Number(ram.value) - min));
    const pct = (val / steps) * 100;
    fillSegs('ram-segs', Math.min(steps, 20), Math.round((val / steps) * Math.min(steps, 20)));
    thumb.style.left = `${pct}%`;
    badge.textContent = `${ram.value} ГБ`;
  }

  function populateSettingsForm() {
    const s = state.settings;
    const ram = $('ram');
    if (ram) {
      const total = Number(s.totalRamGb || 16);
      const maxRam = Math.max(4, Math.min(32, Number(s.maxRamGb || Math.max(6, total - 2))));
      ram.min = '2';
      ram.max = String(maxRam);
      ram.value = String(Math.max(2, Math.min(maxRam, Number(s.ramGb || 6))));
      syncRamSlider();
    }
    const resKey = `${s.width || 1920}x${s.height || 1080}`;
    const resSel = $('set-res');
    if (resSel) {
      const has = Array.from(resSel.options).some(o => o.value === resKey);
      if (!has) {
        const opt = document.createElement('option');
        opt.value = resKey;
        opt.textContent = `${s.width} × ${s.height}`;
        resSel.appendChild(opt);
      }
      resSel.value = resKey;
    }
    if ($('set-fullscreen')) $('set-fullscreen').checked = !!s.fullscreen;
    if ($('set-gamedir')) $('set-gamedir').value = s.gameDir || DEFAULT_SETTINGS.gameDir;
    if ($('set-auto-game')) $('set-auto-game').checked = s.autoUpdateGame !== false;
    if ($('set-auto-launcher')) $('set-auto-launcher').checked = s.autoUpdateLauncher !== false;
    if ($('set-theme')) $('set-theme').value = s.themeOverride || 'auto';
    if ($('set-cf-key')) $('set-cf-key').value = s.curseforgeApiKey || '';
    if ($('set-low-motion')) $('set-low-motion').checked = Boolean(s.lowMotion);
    if ($('set-show-pets')) $('set-show-pets').checked = s.showPets !== false;
    if ($('set-send-crashes')) $('set-send-crashes').checked = Boolean(s.sendCrashReports);
    if ($('set-launcher-presence')) $('set-launcher-presence').checked = s.sendLauncherPresence !== false;
    if ($('set-p2p-enabled')) $('set-p2p-enabled').checked = s.p2pEnabled !== false;
    if ($('settings-version')) $('settings-version').textContent = `v${state.launcherVersion || '1.0.0'}`;
  }

  /* ===== Developer Console ===== */
  function appendLog(entry) {
    if (!entry) return;
    const item = typeof entry === 'string'
      ? { ts: new Date().toTimeString().slice(0, 8), level: 'INFO', message: entry }
      : {
          ts: entry.ts || new Date().toTimeString().slice(0, 8),
          level: String(entry.level || 'INFO').toUpperCase(),
          message: String(entry.message || ''),
        };
    state.logs.push(item);
    if (state.logs.length > 500) state.logs = state.logs.slice(-500);
    renderConsole();
  }

  function renderConsole() {
    const list = $('console-log');
    const countEl = $('console-count');
    if (!list) return;
    const lvl = state.consoleLevel || 'ALL';
    const filtered = lvl === 'ALL' ? state.logs : state.logs.filter(l => l.level === lvl);
    if (countEl) countEl.textContent = String(filtered.length);

    const frag = document.createDocumentFragment();
    for (const row of filtered) {
      const div = document.createElement('div');
      div.className = 'log-line';

      const ts = document.createElement('span');
      ts.className = 'log-ts';
      ts.textContent = `[${row.ts}]`;

      const lv = document.createElement('span');
      lv.className = `log-lvl ${row.level}`;
      lv.textContent = `[${row.level}]`;

      const msg = document.createElement('span');
      msg.className = 'log-msg';
      msg.textContent = row.message;

      div.appendChild(ts);
      div.appendChild(lv);
      div.appendChild(msg);
      frag.appendChild(div);
    }
    list.innerHTML = '';
    list.appendChild(frag);
    if ($('console-autoscroll')?.checked) {
      list.scrollTop = list.scrollHeight;
    }
  }

  function toggleConsole(forceOpen) {
    const next = typeof forceOpen === 'boolean' ? forceOpen : !state.consoleOpen;
    state.consoleOpen = next;
    $('dev-console')?.classList.toggle('hidden', !next);
    $('btn-console')?.classList.toggle('active', next);
    if (next) renderConsole();
  }

  const ALL_MODALS = ['ov-settings', 'ov-move-game', 'ov-link', 'ov-bans', 'ov-confirm-close', 'ov-crash-consent', 'ov-library', 'ov-launcher-update'];
  function openModal(id) {
    ALL_MODALS.forEach(m => {
      $(m)?.classList.toggle('hidden', m !== id);
    });
    if (id === 'ov-settings') {
      populateSettingsForm();
      refreshGameDirInfo();
    }
    if (id === 'ov-bans') renderBansModal();
    if (id === 'ov-launcher-update') renderLauncherUpdateModal();
  }

  function closeModals() {
    if (state.moveProgress?.active) {
      return false;
    }
    if (state.updateProgress?.active && state.updateProgress?.mode === 'launcher') {
      return false;
    }
    if (state.forceUpdate && !$('ov-launcher-update')?.classList.contains('hidden')) {
      return false;
    }
    if (!$('ov-launcher-update')?.classList.contains('hidden') && !state.forceUpdate) {
      const ver = String(state.manifest?.launcher?.version || '');
      if (ver) state.dismissedLauncherVersion = ver;
    }
    ALL_MODALS.forEach(m => $(m)?.classList.add('hidden'));
    stopDeviceAuthPolling();
    return true;
  }

  function fmtBytesRu(bytes) {
    const b = Math.max(0, Number(bytes || 0));
    if (b >= 1073741824) return `${(b / 1073741824).toFixed(2).replace('.', ',')} ГБ`;
    if (b >= 1048576) return `${(b / 1048576).toFixed(1).replace('.', ',')} МБ`;
    if (b >= 1024) return `${Math.round(b / 1024)} КБ`;
    return `${Math.round(b)} Б`;
  }

  async function refreshGameDirInfo() {
    const metaEl = $('gamedir-meta');
    if (!metaEl) return;
    try {
      const res = await getApi().get_game_dir_info?.();
      const info = res?.info;
      if (!info) return;
      const freeText = info.freeBytes ? `свободно на ${info.driveLabel || 'диске'} ${fmtBytesRu(info.freeBytes)}` : '';
      const sizeText = info.hasFiles ? `${fmtBytesRu(info.totalBytes)} (${info.fileCount} ф.)` : 'Файлы игры ещё не скачаны';
      metaEl.textContent = [sizeText, freeText].filter(Boolean).join(' · ');
    } catch {
      metaEl.textContent = '';
    }
  }

  function renderMoveModal(errText) {
    const p = state.movePreview;
    const mp = state.moveProgress || {};
    const busy = Boolean(mp.active);
    if (p) {
      if ($('move-src-val')) $('move-src-val').textContent = p.src || '—';
      if ($('move-dst-val')) $('move-dst-val').textContent = p.dst || '—';
      if ($('move-size-val')) $('move-size-val').textContent = p.fileCount ? `${fmtBytesRu(p.totalBytes)} · ${p.fileCount} ф.` : 'Пустая папка';
      if ($('move-free-val')) $('move-free-val').textContent = p.freeBytes ? fmtBytesRu(p.freeBytes) : '—';
      if ($('move-mode-val')) {
        $('move-mode-val').textContent = p.sameDrive
          ? 'Быстрый перенос на том же диске'
          : 'Копирование, проверка SHA-256 и удаление старой папки';
      }
      const subNote = $('move-subfolder-note');
      if (subNote) subNote.hidden = !p.suggestedSubfolder;
    }
    const shownErr = errText || (p && !p.ok ? p.error : '');
    const errBox = $('move-error-box');
    if (errBox) errBox.classList.toggle('hidden', !shownErr);
    if (shownErr && $('move-error-text')) $('move-error-text').textContent = shownErr;

    const wrap = $('move-progress-wrap');
    if (wrap) wrap.classList.toggle('hidden', !busy);
    if (busy) {
      const pct = Math.max(0, Math.min(100, Number(mp.pct || 0)));
      fillSegs('move-segs', 28, Math.round((pct / 100) * 28));
      if ($('move-progress-stage')) $('move-progress-stage').textContent = mp.stage || 'Перенос…';
      if ($('move-progress-nums')) $('move-progress-nums').textContent = `${Math.round(pct)}%`;
      const parts = [];
      if (mp.filesTotal > 0) parts.push(`${mp.filesDone || 0}/${mp.filesTotal} ф.`);
      if (mp.bytesTotal > 0) parts.push(`${fmtBytesRu(mp.bytesDone)} / ${fmtBytesRu(mp.bytesTotal)}`);
      if (mp.speedMbps > 0) parts.push(`${Number(mp.speedMbps).toFixed(1).replace('.', ',')} МБ/с`);
      if (mp.currentFile) parts.push(String(mp.currentFile).slice(-36));
      if ($('move-progress-sub')) $('move-progress-sub').textContent = parts.join(' · ') || 'Выполняется…';
    } else {
      fillSegs('move-segs', 28, 0);
    }

    const canConfirm = Boolean(p && p.ok && !busy);
    if ($('btn-move-confirm')) $('btn-move-confirm').disabled = !canConfirm;
    if ($('btn-move-cancel')) $('btn-move-cancel').disabled = busy;
    if ($('btn-close-move')) $('btn-close-move').disabled = busy;
    if ($('move-foot-meta')) $('move-foot-meta').textContent = busy ? 'Не закрывайте лаунчер до завершения' : 'Minecraft должен быть закрыт';
  }

  async function startPickMoveTarget() {
    if (state.moveProgress?.active) return;
    try {
      const res = await getApi().pick_move_target?.();
      if (!res || res.cancelled) return;
      if (!res.preview) {
        showToast('error', 'Перенос недоступен', res.message || 'Не удалось проверить выбранную папку.');
        return;
      }
      state.movePreview = res.preview;
      state.moveProgress = { active: false, stage: '', pct: 0, filesDone: 0, filesTotal: 0, bytesDone: 0, bytesTotal: 0, speedMbps: 0, currentFile: '' };
      openModal('ov-move-game');
      renderMoveModal('');
    } catch (err) {
      showToast('error', 'Ошибка выбора папки', err?.message || String(err));
    }
  }

  async function confirmMoveGameDir() {
    const p = state.movePreview;
    if (!p || !p.ok || state.moveProgress?.active) return;
    state.moveProgress = {
      active: true,
      stage: 'Подготовка переноса…',
      pct: 2,
      filesDone: 0,
      filesTotal: p.fileCount || 0,
      bytesDone: 0,
      bytesTotal: p.totalBytes || 0,
      speedMbps: 0,
      currentFile: '',
    };
    renderMoveModal('');
    try {
      const res = await getApi().move_game_dir(p.dst);
      state.moveProgress = { ...state.moveProgress, active: false };
      if (res && res.ok) {
        const newDir = res.result?.newDir || res.settings?.gameDir || p.dst;
        state.settings.gameDir = newDir;
        if ($('set-gamedir')) $('set-gamedir').value = newDir;
        openModal('ov-settings');
        await refreshGameDirInfo();
        const warn = res.result?.warning;
        showToast(warn ? 'warn' : 'success', warn ? 'Перенесено с замечанием' : 'Игра перенесена', res.result?.message || newDir, warn ? 10000 : 6000);
      } else {
        renderMoveModal(res?.message || 'Перенос не выполнен. Старая папка не тронута.');
      }
    } catch (err) {
      state.moveProgress = { ...state.moveProgress, active: false };
      renderMoveModal(err?.message || String(err));
    }
  }

  function renderLauncherUpdateModal(errText) {
    const rel = state.manifest?.launcher || {};
    const remoteVer = String(rel.version || '').replace(/^v/i, '') || state.launcherVersion;
    const curVer = String(state.launcherVersion || '2.0.0').replace(/^v/i, '');
    const sizeMb = rel.bytes ? (Number(rel.bytes) / 1048576).toFixed(1).replace('.', ',') : '';
    const isDl = Boolean(state.updateProgress?.active && state.updateProgress?.mode === 'launcher');
    const p2pOn = state.settings.p2pEnabled !== false && Array.isArray(rel.blocks) && rel.blocks.length > 0;
    const forced = Boolean(state.forceUpdate);

    if ($('upd-new-version')) $('upd-new-version').textContent = `CopiMine Launcher v${remoteVer}`;
    if ($('upd-cur-meta')) {
      const baseMeta = sizeMb
        ? `Сейчас стоит v${curVer} · размер ${sizeMb} МБ`
        : `Сейчас стоит v${curVer}`;
      $('upd-cur-meta').textContent = forced ? `${baseMeta} · обязательное обновление` : baseMeta;
    }
    if ($('upd-changelog')) {
      const text = String(rel.changelog || '').trim();
      $('upd-changelog').textContent = text || 'Исправления ошибок и улучшение работы лаунчера.';
    }
    if ($('upd-source-text')) {
      $('upd-source-text').textContent = p2pOn
        ? 'Загрузка: сервер и P2P (проверка SHA-256)'
        : 'Загрузка: сервер HTTPS (проверка SHA-256)';
    }

    const wrap = $('upd-progress-wrap');
    const errBox = $('upd-error-box');
    const btnNow = $('btn-upd-now');
    const btnNowTxt = $('btn-upd-now-txt');
    const btnLater = $('btn-upd-later');
    const btnCloseX = $('btn-upd-close-x');

    if (wrap) wrap.classList.toggle('hidden', !isDl);
    if (errBox) errBox.classList.toggle('hidden', !errText);
    if (errText && $('upd-error-text')) $('upd-error-text').textContent = errText;

    if (isDl) {
      const u = state.updateProgress;
      const pct = Math.max(0, Math.min(100, Number(u.pct || 0)));
      fillSegs('upd-modal-segs', 28, Math.round((pct / 100) * 28));
      if ($('upd-progress-stage')) $('upd-progress-stage').textContent = u.stage || 'Загрузка обновления…';
      if ($('upd-progress-nums')) {
        const dl = Number(u.downloadedMb || 0).toFixed(1).replace('.', ',');
        const tot = Number(u.totalMb || 0).toFixed(1).replace('.', ',');
        $('upd-progress-nums').textContent = tot !== '0,0' ? `${Math.round(pct)}% · ${dl} / ${tot} МБ` : `${Math.round(pct)}%`;
      }
      if ($('upd-progress-sub')) {
        const parts = [];
        if (u.speedMbps) parts.push(`${Number(u.speedMbps).toFixed(1).replace('.', ',')} МБ/с`);
        if (u.etaSec > 0) parts.push(`~${Math.ceil(u.etaSec)} сек`);
        if (u.fromPeers > 0 || u.fromServer > 0) parts.push(`пиры: ${u.fromPeers || 0} · сервер: ${u.fromServer || 0}`);
        else if (u.peerCount > 0) parts.push(`найдено пиров: ${u.peerCount}`);
        $('upd-progress-sub').textContent = parts.length ? parts.join(' · ') : 'Подключение к серверу и пирам…';
      }
      if (btnNow) btnNow.disabled = true;
      if (btnNowTxt) btnNowTxt.textContent = u.stage ? 'Перезапуск…' : 'Загрузка…';
      if (btnLater) btnLater.disabled = true;
      if (btnCloseX) btnCloseX.disabled = true;
    } else {
      fillSegs('upd-modal-segs', 28, 0);
      if (btnNow) btnNow.disabled = false;
      if (btnNowTxt) btnNowTxt.textContent = errText ? 'Повторить' : 'Обновить';
      if (btnLater) {
        btnLater.disabled = forced;
        btnLater.classList.toggle('hidden', forced);
      }
      if (btnCloseX) {
        btnCloseX.disabled = forced;
        btnCloseX.classList.toggle('hidden', forced);
      }
    }
  }

  function showLauncherUpdateModal(errText) {
    openModal('ov-launcher-update');
    renderLauncherUpdateModal(errText);
  }

  async function startLauncherSelfUpdate() {
    const api = getApi();
    if (state.updateProgress?.active) return;
    const rel = state.manifest?.launcher || {};
    state.updateProgress = {
      ...state.updateProgress,
      active: true,
      mode: 'launcher',
      pct: 0,
      speedMbps: 0,
      etaSec: 0,
      downloadedMb: 0,
      totalMb: rel.bytes ? Number((Number(rel.bytes) / 1048576).toFixed(1)) : 0,
      fromPeers: 0,
      fromServer: 0,
      peerCount: 0,
      stage: '',
      filename: rel.file || '',
      version: rel.version || '',
    };
    renderLauncherUpdateModal('');
    renderDock();
    try {
      const updRes = await api.apply_launcher_update();
      if (updRes && updRes.ok === false) {
        state.updateProgress = { ...state.updateProgress, active: false, mode: '' };
        const msg = updRes.message || updRes.error || 'Не удалось обновить лаунчер.';
        renderLauncherUpdateModal(msg);
        renderDock();
      } else if (updRes && updRes.started === false) {
        state.updateProgress = { ...state.updateProgress, active: false, mode: '' };
        state.launcherUpdateReady = false;
        closeModals();
        showToast('success', 'Всё актуально', updRes.message || 'Обновлений нет.');
        renderDock();
      }
    } catch (err) {
      state.updateProgress = { ...state.updateProgress, active: false, mode: '' };
      renderLauncherUpdateModal(err?.message || String(err));
      renderDock();
    }
  }

  function openCrashConsentModal(report) {
    if (!report) return;
    const sum = $('cc-summary');
    if (sum) {
      const kindMap = {
        game_crash: 'Краш игры',
        mod_error: 'Ошибка мода CopiMine',
        launcher_panic: 'Сбой лаунчера',
        update_error: 'Ошибка обновления',
        launch_error: 'Ошибка запуска',
      };
      sum.textContent = `${kindMap[report.kind] || report.kind}: ${report.errorSummary || 'Неизвестный сбой'} (код ${report.exitCode ?? '—'})`;
    }
    if ($('cc-send-now')) $('cc-send-now').checked = true;
    if ($('cc-remember')) $('cc-remember').checked = false;
    openModal('ov-crash-consent');
  }

  /* ===== Device Auth Flow ===== */
  function stopDeviceAuthPolling() {
    if (state.deviceAuth.pollTimer) {
      clearInterval(state.deviceAuth.pollTimer);
      state.deviceAuth.pollTimer = 0;
    }
    if (state.deviceAuth.active) {
      getApi().cancel_oauth_login?.().catch?.(() => {});
    }
    state.deviceAuth.active = false;
  }

  async function beginDeviceAuth(mode) {
    stopDeviceAuthPolling();
    const api = getApi();
    const pollLine = $('link-poll-line');
    // Primary zero-code 1-click Loopback + PKCE S256 login!
    if (typeof api.start_oauth_login === 'function') {
      try {
        if (pollLine) pollLine.textContent = 'Ожидаем подтверждение в браузере…';
        const res = await api.start_oauth_login(mode || 'login');
        if (res && res.ok !== false && res.authUrl) {
          state.deviceAuth.active = true;
          state.deviceAuth.authUrl = res.authUrl;
          state.deviceAuth.verificationUriComplete = res.authUrl;
          return;
        }
      } catch (err) {
        appendLog({ level: 'WARN', message: `Loopback-вход недоступен: ${err?.message || err}` });
        if (pollLine) pollLine.textContent = 'Не удалось открыть локальный вход — попробуй ещё раз.';
      }
      return;
    }
    if (pollLine) pollLine.textContent = 'Обновите лаунчер для входа в один клик.';
  }

  /* ===== Actions ===== */
  async function saveSettingsFromForm(closeAfter) {
    const resVal = String($('set-res')?.value || '1920x1080').split('x');
    const patch = {
      ramGb: Number($('ram')?.value || 6),
      width: Number(resVal[0]) || 1920,
      height: Number(resVal[1]) || 1080,
      fullscreen: !!$('set-fullscreen')?.checked,
      autoUpdateGame: !!$('set-auto-game')?.checked,
      autoUpdateLauncher: !!$('set-auto-launcher')?.checked,
    // DISABLED seasonal/holiday theme override (preserved in comments):
    // themeOverride: $('set-theme')?.value || 'auto',
      themeOverride: 'off',
      curseforgeApiKey: ($('set-cf-key')?.value || '').trim(),
      lowMotion: Boolean($('set-low-motion')?.checked),
      showPets: $('set-show-pets') ? $('set-show-pets').checked : true,
      sendCrashReports: Boolean($('set-send-crashes')?.checked),
      sendLauncherPresence: $('set-launcher-presence') ? $('set-launcher-presence').checked : true,
      p2pEnabled: $('set-p2p-enabled') ? $('set-p2p-enabled').checked : true,
    };
    const typedGameDir = String($('set-gamedir')?.value || '').trim();
    const curGameDir = String(state.settings?.gameDir || '').trim();
    if (typedGameDir && typedGameDir !== curGameDir && typeof getApi().confirm_install_dir === 'function') {
      try {
        const dirRes = await getApi().confirm_install_dir(typedGameDir);
        if (!dirRes || !dirRes.ok) {
          showToast('error', 'Некорректная папка игры', dirRes?.message || 'Укажите существующий путь на диске.');
          return;
        }
        state.settings.gameDir = dirRes.path || typedGameDir;
        if ($('set-gamedir')) $('set-gamedir').value = state.settings.gameDir;
        refreshGameDirInfo();
      } catch (err) {
        showToast('error', 'Ошибка папки игры', err?.message || String(err));
        return;
      }
    }

    const prevRam = Number(state.settings?.ramGb || 6);
    const prevTheme = String(state.settings?.themeOverride || 'auto');
    state.settings = { ...state.settings, ...patch };
    document.body.classList.toggle('cm-low-motion', patch.lowMotion);
    document.body.classList.toggle('cm-no-pets', !patch.showPets);
    // DISABLED seasonal/holiday themes (preserved in comments):
    // window.CMSeasons?.applyTheme(state.manifest?.styling, state.settings.themeOverride);
    try {
      const res = await getApi().save_settings(patch);
      if (res?.settings) state.settings = { ...state.settings, ...res.settings };
      appendLog({ level: 'INFO', message: `Настройки сохранены (память: ${state.settings.ramGb} ГБ, тема: ${state.settings.themeOverride})` });
      const ramChanged = Number(state.settings.ramGb) !== prevRam;
      const themeChanged = String(state.settings.themeOverride || 'auto') !== prevTheme;
      const details = ramChanged
        ? `Память: ${state.settings.ramGb} ГБ`
        : (themeChanged ? 'Оформление обновлено' : '');
      showToast('success', 'Настройки сохранены', details);
    } catch (err) {
      appendLog({ level: 'ERROR', message: `Не удалось сохранить настройки: ${err?.message || err}` });
    }
    if (closeAfter) closeModals();
  }

  let installDirCheckTimer = null;
  let installDirReqSeq = 0;

  function renderInstallDirModal(errText, syncInput = true) {
    const p = state.installDirPreview;
    if (!p) return;
    const inp = $('inst-path-input');
    if (inp && syncInput) {
      inp.value = p.path || state.settings.gameDir || '';
    }
    if ($('inst-free-val')) $('inst-free-val').textContent = p.freeBytes ? `${fmtBytesRu(p.freeBytes)} (${p.driveLabel || 'диск'})` : '—';
    if ($('inst-need-val')) {
      $('inst-need-val').textContent = p.existingInstall
        ? '0 МБ · найдена установленная игра'
        : '~1,8 ГБ (Minecraft 26.4, моды и Java 25)';
    }
    if ($('inst-subfolder-note')) $('inst-subfolder-note').hidden = !p.suggestedSubfolder;
    if ($('inst-existing-note')) $('inst-existing-note').hidden = !p.existingInstall;
    if ($('btn-inst-confirm-txt')) {
      $('btn-inst-confirm-txt').textContent = p.existingInstall ? 'Использовать и играть' : 'Скачать и играть';
    }
    const shownErr = errText || (!p.ok ? p.error : '');
    if ($('inst-error-box')) $('inst-error-box').classList.toggle('hidden', !shownErr);
    if (shownErr && $('inst-error-text')) $('inst-error-text').textContent = shownErr;
    if ($('btn-inst-confirm')) $('btn-inst-confirm').disabled = !p.ok;
  }

  async function validateTypedInstallPath(rawPath) {
    const seq = ++installDirReqSeq;
    try {
      const res = await getApi().preview_install_dir?.(rawPath);
      if (seq !== installDirReqSeq) return null;
      if (res && res.preview) {
        state.installDirPreview = res.preview;
        renderInstallDirModal('', false);
        return res.preview;
      }
    } catch (err) {
      if (seq === installDirReqSeq) renderInstallDirModal(err?.message || String(err), false);
    }
    return null;
  }

  function onInstallPathInputChanged() {
    const val = $('inst-path-input')?.value || '';
    clearTimeout(installDirCheckTimer);
    installDirCheckTimer = setTimeout(() => { validateTypedInstallPath(val); }, 200);
  }

  async function pickInstallFolderInModal() {
    try {
      const currentVal = ($('inst-path-input')?.value || '').trim();
      const res = await getApi().pick_install_dir?.(currentVal || null);
      if (!res || res.cancelled) return;
      if (res.preview) {
        clearTimeout(installDirCheckTimer);
        state.installDirPreview = res.preview;
        renderInstallDirModal('', true);
      } else if (res.message) {
        renderInstallDirModal(res.message, false);
      }
    } catch (err) {
      renderInstallDirModal(err?.message || String(err), false);
    }
  }

  async function confirmInstallDirAndPlay() {
    clearTimeout(installDirCheckTimer);
    const typed = ($('inst-path-input')?.value || state.installDirPreview?.path || '').trim();
    if (!typed) {
      renderInstallDirModal('Укажите путь к папке установки.', false);
      return;
    }
    if ($('btn-inst-confirm')) $('btn-inst-confirm').disabled = true;
    try {
      const res = await getApi().confirm_install_dir?.(typed);
      if (res && res.ok) {
        const newDir = res.path || typed;
        state.settings.gameDir = newDir;
        state.settings.gameDirConfirmed = true;
        if ($('set-gamedir')) $('set-gamedir').value = newDir;
        refreshGameDirInfo();
        closeModals();
        await proceedLaunchGame();
      } else {
        if (res?.preview) state.installDirPreview = res.preview;
        renderInstallDirModal(res?.message || 'Не удалось сохранить папку установки.', false);
      }
    } catch (err) {
      renderInstallDirModal(err?.message || String(err), false);
    }
  }

  async function handlePlayClick() {
    window.CMSeasons?.triggerPlayAnimation();

    if (isAccountBanned()) {
      openModal('ov-bans');
      return;
    }
    if (!isAuthenticated()) {
      openModal('ov-link');
      await beginDeviceAuth('login');
      return;
    }

    // If Minecraft isn't installed yet in the configured folder (first download or manually moved folder),
    // let the player choose any drive/folder or point to their relocated folder before downloading!
    try {
      const dirRes = await getApi().get_game_dir_info?.();
      if (dirRes?.ok && dirRes.info && !dirRes.info.isInstalled) {
        state.installDirPreview = dirRes.installPreview || {
          ok: true,
          path: dirRes.info.path || state.settings.gameDir,
          driveLabel: dirRes.info.driveLabel || 'диск',
          freeBytes: dirRes.info.freeBytes || 0,
          requiredBytes: 1887436800,
          hasEnoughSpace: true,
          existingInstall: false,
          suggestedSubfolder: false,
          error: '',
        };
        openModal('ov-install-dir');
        renderInstallDirModal('');
        return;
      }
    } catch {
      // Fall through to launch if inspection unavailable
    }

    await proceedLaunchGame();
  }

  async function proceedLaunchGame() {
    const api = getApi();
    try {
      appendLog({ level: 'INFO', message: `Запрос запуска Minecraft ${state.manifest?.minecraft || '26.4'} (Fabric ${state.manifest?.fabricLoader || '0.20.1'})` });
      const res = await api.launch_game();
      if (res && (res.updatingLauncher || res.restarting)) {
        const msg = res.message || 'Обновление лаунчера…';
        showToast('info', 'Обновление лаунчера', msg);
        appendLog({ level: 'INFO', message: msg });
        state.gameState = { state: 'updating', sub: msg };
        renderDock();
        return;
      }
      if (res && res.ok === false) {
        const msg = res.message || res.error || 'Не удалось запустить игру';
        showToast(res.error === 'anticheat_violation' ? 'anticheat' : 'error', 'Запуск остановлен', msg);
        appendLog({ level: res.error === 'anticheat_violation' ? 'ANTICHEAT' : 'ERROR', message: msg });
        state.gameState = { state: 'error', sub: msg };
        renderDock();
      }
    } catch (err) {
      const msg = err?.message || String(err);
      showToast('error', 'Ошибка запуска', msg);
      appendLog({ level: 'ERROR', message: msg });
    }
  }

  async function handleUpdateOrCheck() {
    const api = getApi();
    if (state.updateProgress?.active) {
      showToast('warn', 'Обновление', 'Ожидание завершения текущей загрузки…');
      return;
    }
    if (state.launcherUpdateReady) {
      state.dismissedLauncherVersion = '';
      showLauncherUpdateModal('');
      return;
    }
    try {
      appendLog({ level: 'INFO', message: 'Проверка обновлений лаунчера и модов (26.4)…' });
      const res = await api.check_updates();
      if (res?.launcherRelease) {
        state.manifest = { ...state.manifest, launcher: res.launcherRelease };
      }
      if (res?.launcherUpdateAvailable) {
        state.launcherUpdateReady = true;
        state.forceUpdate = Boolean(res.forceUpdate);
        state.suppressedFailedVersion = Boolean(res.suppressedFailedVersion);
        state.failedUpdateReason = String(res.failedReason || '');
        showLauncherUpdateModal(state.suppressedFailedVersion && state.failedUpdateReason ? state.failedUpdateReason : '');
      } else if (res?.updateAvailable) {
        showToast('info', 'Обновление', res.message || 'Загружается обновление модов…');
      } else {
        showToast('success', 'Всё актуально', res?.message || 'Обновлений нет.');
      }
      renderDock();
    } catch (err) {
      showToast('error', 'Ошибка проверки обновлений', err?.message || String(err));
      appendLog({ level: 'ERROR', message: `Ошибка проверки обновлений: ${err?.message || err}` });
    }
  }

  /* ===== Python -> JS Event Dispatcher ===== */
  window.__cmDispatch = function __cmDispatch(eventType, payload) {
    const data = payload || {};
    switch (eventType) {
      case 'log':
        appendLog(data);
        break;
      case 'update_progress':
        // Replace stage fields cleanly instead of leaking stale MB/s from previous file!
        state.updateProgress = data.active === false
          ? { active: false, mode: '', pct: 0, speedMbps: 0, etaSec: 0, downloadedMb: 0, totalMb: 0, fromPeers: 0, fromServer: 0, peerCount: 0, stage: '', filename: '', version: '' }
          : {
              active: true,
              mode: String(data.mode || ''),
              pct: Number(data.pct || 0),
              speedMbps: Number(data.speedMbps || 0),
              etaSec: Number(data.etaSec || 0),
              downloadedMb: Number(data.downloadedMb || 0),
              totalMb: Number(data.totalMb || 0),
              fromPeers: Number(data.fromPeers || 0),
              fromServer: Number(data.fromServer || 0),
              peerCount: Number(data.peerCount || 0),
              stage: String(data.stage || ''),
              filename: String(data.filename || ''),
              version: String(data.version || ''),
            };
        if (data.mode === 'launcher' || !$('ov-launcher-update')?.classList.contains('hidden')) {
          renderLauncherUpdateModal(data.active === false && data.error ? String(data.error) : '');
        }
        if (data.active === false && data.error && $('ov-launcher-update')?.classList.contains('hidden')) {
          showToast('error', 'Ошибка обновления', data.error);
        }
        renderDock();
        break;
      case 'move_progress':
        state.moveProgress = data.active === false
          ? { active: false, stage: '', pct: Number(data.pct || 0), filesDone: 0, filesTotal: 0, bytesDone: 0, bytesTotal: 0, speedMbps: 0, currentFile: '' }
          : {
              active: true,
              stage: String(data.stage || ''),
              pct: Number(data.pct || 0),
              filesDone: Number(data.filesDone || 0),
              filesTotal: Number(data.filesTotal || 0),
              bytesDone: Number(data.bytesDone || 0),
              bytesTotal: Number(data.bytesTotal || 0),
              speedMbps: Number(data.speedMbps || 0),
              currentFile: String(data.currentFile || ''),
            };
        if (!$('ov-move-game')?.classList.contains('hidden')) {
          renderMoveModal(data.active === false && data.error ? String(data.error) : '');
        }
        break;
      case 'game_state':
        state.gameState = { ...state.gameState, ...data };
        if (data.state === 'error' && (data.message || data.error)) {
          showToast('error', data.title || 'Minecraft 26.4', data.message || data.error);
        }
        renderDock();
        break;
      case 'auth_state':
        state.auth = { ...state.auth, ...data };
        renderAuthAndBans();
        break;
      case 'oauth_complete':
        state.deviceAuth.active = false;
        if (data.auth) state.auth = { ...state.auth, ...data.auth };
        if (data.bans) state.bans = data.bans;
        renderAuthAndBans();
        closeModals();
        showToast('success', 'Готово', `Вы вошли как ${state.auth.mcName || state.auth.displayName}!`);
        break;
      case 'oauth_error':
        state.deviceAuth.active = false;
        if ($('link-poll-line')) $('link-poll-line').textContent = data.message || 'Вход отменён.';
        break;
      case 'bans_updated':
        state.bans = {
          banned: !!data.banned,
          bans: Array.isArray(data.bans) ? data.bans : [],
        };
        renderAuthAndBans();
        break;
      case 'anticheat_alert': {
        const appealUrl = data.appealUrl || (data.appealCode ? `${SITE_URL}/#appeal?code=${encodeURIComponent(data.appealCode)}` : '');
        const act = appealUrl
          ? { label: data.appealCode ? `Подать апелляцию (${data.appealCode})` : 'Подать апелляцию', onClick: () => getApi().open_external(appealUrl) }
          : null;
        showToast('anticheat', data.title || 'Античит CopiMine', data.message || 'Обнаружена модификация файлов клиента.', 0, act);
        appendLog({ level: 'ANTICHEAT', message: `${data.title || 'Нарушение'}: ${data.message || ''}` });
        break;
      }
      case 'manifest_updated':
        state.manifest = { ...state.manifest, ...data };
        // DISABLED seasonal/holiday themes (preserved in comments):
    // window.CMSeasons?.applyTheme(state.manifest?.styling, state.settings.themeOverride);
        renderServerInfo();
        renderDock();
        break;
      case 'launcher_update_available': {
        if (data.launcherRelease) {
          state.manifest = { ...state.manifest, launcher: data.launcherRelease };
        }
        state.launcherUpdateReady = true;
        state.forceUpdate = Boolean(data.forceUpdate);
        state.suppressedFailedVersion = Boolean(data.suppressedFailedVersion);
        state.failedUpdateReason = String(data.failedReason || '');
        renderDock();
        if (state.updateProgress?.active) break;
        const newVer = String(data.remoteVersion || data.launcherRelease?.version || '');
        const modalOpen = !$('ov-launcher-update')?.classList.contains('hidden');
        if (modalOpen) {
          renderLauncherUpdateModal(state.suppressedFailedVersion && state.failedUpdateReason ? state.failedUpdateReason : '');
        } else if (state.forceUpdate) {
          showLauncherUpdateModal('');
        } else if (state.suppressedFailedVersion) {
          showToast('warn', 'Обновление пропущено после сбоя', `Версия v${newVer} — нажмите «Обновить», чтобы повторить.`, 10000);
        } else if (state.settings.autoUpdateLauncher !== false && state.dismissedLauncherVersion !== newVer) {
          showLauncherUpdateModal('');
        } else if (state.dismissedLauncherVersion !== newVer) {
          showToast('warn', 'Доступно обновление лаунчера', `Вышла v${newVer}. Нажмите «Обновить».`, 10000);
        }
        break;
      }
      case 'mod_update_available':
        renderDock();
        showToast('info', 'Доступно обновление мода', `CopiMine ${data.version || ''} — нажмите «Проверить» или «Играть».`, 10000);
        break;
      case 'crash_consent_needed':
        openCrashConsentModal(data);
        break;
      case 'promo_reward':
        showToast('success', 'Бонус +100 CM', `Код ${data.code || ''} добавлен в профиль. Ввод — в корзине на copimine.ru`, 10000);
        break;
      default:
        break;
    }
  };

  /* ===== Wire Events & Boot ===== */
  function bindEvents() {
    $('time-toggle')?.addEventListener('click', () => {
      const nextNight = !$('scene')?.classList.contains('night');
      setTimeMode(nextNight, true);
    });

    $('btn-discord')?.addEventListener('click', () => {
      const url = state.manifest?.discord?.invite || DISCORD_URL;
      getApi().open_external(url);
    });

    $('btn-site')?.addEventListener('click', () => {
      getApi().open_external(SITE_URL);
    });

    $('btn-settings')?.addEventListener('click', () => openModal('ov-settings'));
    $('btn-close-settings')?.addEventListener('click', closeModals);

    $('btn-console')?.addEventListener('click', () => toggleConsole());
    $('btn-close-console')?.addEventListener('click', () => toggleConsole(false));
    $('btn-settings-console')?.addEventListener('click', (e) => {
      e.preventDefault();
      closeModals();
      toggleConsole(true);
    });

    $('player-chip')?.addEventListener('click', () => {
      openModal('ov-link');
      if (!isAuthenticated() && $('link-poll-line')) {
        $('link-poll-line').textContent = '';
      }
    });
    $('player-ban-badge')?.addEventListener('click', (e) => {
      e.stopPropagation();
      openModal('ov-bans');
    });
    $('btn-ban-details')?.addEventListener('click', () => openModal('ov-bans'));
    $('btn-close-bans')?.addEventListener('click', closeModals);
    $('btn-bans-ok')?.addEventListener('click', closeModals);
    $('btn-refresh-bans')?.addEventListener('click', async () => {
      try {
        const res = await getApi().refresh_state();
        if (res?.auth) state.auth = { ...state.auth, ...res.auth };
        if (res?.bans) state.bans = res.bans;
        if (res?.manifest) state.manifest = { ...state.manifest, ...res.manifest };
        if (res?.server) state.server = { ...state.server, error: '', ...res.server };
        renderAuthAndBans();
        renderServerInfo();
      } catch {}
    });

    $('btn-close-link')?.addEventListener('click', closeModals);
    $('btn-open-login')?.addEventListener('click', async () => {
      if (state.deviceAuth.active && state.deviceAuth.authUrl) {
        getApi().open_external(state.deviceAuth.authUrl);
      } else {
        await beginDeviceAuth('login');
      }
    });
    $('btn-open-register')?.addEventListener('click', async () => {
      await beginDeviceAuth('register');
    });
    $('btn-profile-site')?.addEventListener('click', () => getApi().open_external(ACCOUNT_URL));
    $('btn-privacy')?.addEventListener('click', () => getApi().open_external(SITE_URL + '/#privacy'));
    $('btn-profile-bans')?.addEventListener('click', () => openModal('ov-bans'));
    $('btn-logout')?.addEventListener('click', async () => {
      try {
        const res = await getApi().logout();
        state.auth = res?.auth || { authenticated: false, linked: false, mcLinked: false, displayName: 'Гость', skinHeadUrl: 'assets/px/head-player.png' };
        state.bans = res?.bans || { banned: false, bans: [] };
        renderAuthAndBans();
        if ($('link-poll-line')) $('link-poll-line').textContent = '';
      } catch {}
    });

    $('ram')?.addEventListener('input', syncRamSlider);
    $('set-theme')?.addEventListener('change', (e) => {
      state.settings.themeOverride = e.target.value;
      // DISABLED seasonal/holiday themes (preserved in comments):
    // window.CMSeasons?.applyTheme(state.manifest?.styling, state.settings.themeOverride);
    });
    $('btn-choose-dir')?.addEventListener('click', async () => {
      try {
        const res = await getApi().choose_game_dir();
        if (res && res.cancelled) return;
        if (res?.ok && res.path && $('set-gamedir')) {
          $('set-gamedir').value = res.path;
          state.settings.gameDir = res.path;
          refreshGameDirInfo();
          if (res.existingInstall) {
            showToast('success', 'Сборка найдена', `Античит подстроился под папку ${res.path}`, 7000);
          } else if (res.hadPreviousFiles) {
            showToast('info', 'Папка изменена', 'Античит перенастроен. Старые файлы остались на прежнем месте — для переноса нажмите «Перенести».', 7000);
          } else {
            showToast('success', 'Папка выбрана', `Античит подстроился под ${res.path}`);
          }
        } else if (res?.message) {
          showToast('error', 'Не удалось выбрать папку', res.message);
        }
      } catch (err) {
        showToast('error', 'Ошибка выбора папки', err?.message || String(err));
      }
    });
    $('btn-move-dir')?.addEventListener('click', startPickMoveTarget);
    $('btn-move-confirm')?.addEventListener('click', confirmMoveGameDir);
    $('btn-move-cancel')?.addEventListener('click', () => {
      if (!state.moveProgress?.active) openModal('ov-settings');
    });
    $('btn-close-move')?.addEventListener('click', () => {
      if (!state.moveProgress?.active) openModal('ov-settings');
    });
    $('inst-path-input')?.addEventListener('input', onInstallPathInputChanged);
    $('inst-path-input')?.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { e.preventDefault(); confirmInstallDirAndPlay(); }
    });
    $('set-gamedir')?.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { e.preventDefault(); saveSettingsFromForm(false); }
    });
    $('btn-inst-pick')?.addEventListener('click', pickInstallFolderInModal);
    $('btn-inst-confirm')?.addEventListener('click', confirmInstallDirAndPlay);
    $('btn-inst-cancel')?.addEventListener('click', closeModals);
    $('btn-close-install-dir')?.addEventListener('click', closeModals);
    $('btn-open-dir')?.addEventListener('click', () => getApi().open_path($('set-gamedir')?.value || 'game_dir'));
    $('btn-open-logs')?.addEventListener('click', (e) => {
      e.preventDefault();
      getApi().open_path('logs_dir');
    });
    $('btn-change-skin')?.addEventListener('click', () => getApi().open_external(ACCOUNT_URL));
    $('btn-settings-check')?.addEventListener('click', handleUpdateOrCheck);
    $('btn-save-settings')?.addEventListener('click', () => saveSettingsFromForm(true));

    $('play-btn')?.addEventListener('click', handlePlayClick);
    $('upd-btn')?.addEventListener('click', handleUpdateOrCheck);

    $('btn-win-min')?.addEventListener('click', () => getApi().window_minimize());
    $('btn-win-max')?.addEventListener('click', () => getApi().window_toggle_maximize());
    $('btn-upd-win-min')?.addEventListener('click', () => getApi().window_minimize());
    $('btn-upd-win-close')?.addEventListener('click', () => getApi().window_close());
    $('btn-upd-close-x')?.addEventListener('click', closeModals);
    $('btn-upd-later')?.addEventListener('click', closeModals);
    $('btn-upd-site')?.addEventListener('click', () => getApi().open_external(SITE_URL));
    $('btn-upd-now')?.addEventListener('click', startLauncherSelfUpdate);
    $('btn-win-close')?.addEventListener('click', async () => {
      try {
        const res = await getApi().window_close();
        if (res && res.moving) {
          showToast('warn', 'Перенос ещё идёт', res.message || 'Дождитесь завершения переноса.');
        } else if (res && res.confirmNeeded) {
          if ($('confirm-close-msg') && res.message) $('confirm-close-msg').textContent = res.message;
          openModal('ov-confirm-close');
        }
      } catch {}
    });
    const finishConsent = async (sendNow, rememberAlways) => {
      closeModals();
      try {
        const res = await getApi().respond_crash_consent?.(sendNow, rememberAlways);
        if (res?.settings) state.settings = { ...state.settings, ...res.settings };
        if (sendNow) {
          showToast('success', 'Отчёт отправлен', res?.crashId ? `Спасибо! Отчёт #${res.crashId} поможет починить баг.` : 'Отчёт сохранён для отправки.');
        } else {
          showToast('info', 'Лог не отправлен', 'Отправка отключена. Включить можно в Настройках.');
        }
      } catch {}
    };
    $('btn-close-consent')?.addEventListener('click', () => finishConsent(false, false));
    $('btn-cc-decline')?.addEventListener('click', () => finishConsent(false, false));
    $('btn-cc-confirm')?.addEventListener('click', () => {
      const sendNow = Boolean($('cc-send-now')?.checked);
      const remember = Boolean($('cc-remember')?.checked);
      finishConsent(sendNow, sendNow && remember);
    });
    $('btn-close-confirm-x')?.addEventListener('click', closeModals);
    $('btn-confirm-stay')?.addEventListener('click', closeModals);
    $('btn-confirm-force-close')?.addEventListener('click', async () => {
      closeModals();
      try {
        if (getApi().quit_launcher) await getApi().quit_launcher();
        else await getApi().window_close(true);
      } catch {}
    });

    // Console filters & actions
    $('console-filters')?.addEventListener('click', (e) => {
      const btn = e.target.closest('[data-lvl]');
      if (!btn) return;
      state.consoleLevel = btn.dataset.lvl || 'ALL';
      $('console-filters').querySelectorAll('[data-lvl]').forEach(b => b.classList.toggle('active', b === btn));
      renderConsole();
    });
    $('btn-console-copy')?.addEventListener('click', async () => {
      const text = state.logs.map(l => `[${l.ts}] [${l.level}] ${l.message}`).join('\n');
      await getApi().copy_text(text);
      showToast('success', 'Консоль', 'Логи скопированы в буфер обмена.');
    });
    $('btn-console-clear')?.addEventListener('click', async () => {
      await getApi().clear_logs();
      state.logs = [];
      renderConsole();
    });
    $('btn-console-logs-dir')?.addEventListener('click', () => getApi().open_path('logs_dir'));

    // Keyboard shortcuts: F12 toggles Dev Console, Escape closes modals/console
    window.addEventListener('keydown', (e) => {
      if (e.key === 'F12') {
        e.preventDefault();
        toggleConsole();
      } else if (e.key === 'Escape') {
        const hasOpenModal = ALL_MODALS.some(id => !$(id)?.classList.contains('hidden'));
        if (hasOpenModal) closeModals();
        else if (state.consoleOpen) toggleConsole(false);
      }
    });
  }

  async function boot() {
    bindEvents();
    fillSegs('dock-segs', 44, 0);
    syncRamSlider();

    const api = await waitForBridge();
    window.__CM_DEMO_ACTIVE = !!api.isMock;

    let bootData = null;
    try {
      bootData = await api.get_bootstrap();
      if (bootData) {
        if (bootData.launcherVersion) state.launcherVersion = bootData.launcherVersion;
        if (bootData.settings) state.settings = { ...DEFAULT_SETTINGS, ...bootData.settings };
        if (bootData.auth) state.auth = { ...state.auth, ...bootData.auth };
        if (bootData.manifest) state.manifest = { ...state.manifest, ...bootData.manifest };
        if (bootData.server) state.server = { ...state.server, error: '', ...bootData.server };
        if (bootData.bans) state.bans = bootData.bans;
        if (bootData.gameState) state.gameState = bootData.gameState;
        if (Array.isArray(bootData.logs)) state.logs = bootData.logs;
        if (bootData.updateStatus?.launcherUpdateAvailable) state.launcherUpdateReady = true;
        state.forceUpdate = Boolean(bootData.updateStatus?.forceUpdate);
        state.suppressedFailedVersion = Boolean(bootData.updateStatus?.suppressedFailedVersion);
        state.failedUpdateReason = String(bootData.updateStatus?.failedReason || '');
      }
    } catch (err) {
      appendLog({ level: 'ERROR', message: `Ошибка загрузки состояния: ${err?.message || err}` });
    }

    setTimeMode(state.settings.themeTime === 'night', false);
    // DISABLED seasonal/holiday themes (preserved in comments):
    // window.CMSeasons?.applyTheme(state.manifest?.styling, state.settings.themeOverride || 'auto');
    populateSettingsForm();
    renderServerInfo();
    renderAuthAndBans();
    renderConsole();

    if (bootData?.rollbackNotice) {
      showToast('warn', 'Откат обновления', String(bootData.rollbackNotice), 12000);
    }

    if (bootData?.pendingConsentCrash && !state.settings.crashConsentAsked) {
      setTimeout(() => openCrashConsentModal(bootData.pendingConsentCrash), 3100);
    }

    if (state.launcherUpdateReady) {
      renderDock();
      if (state.forceUpdate) {
        showLauncherUpdateModal('');
      } else if (state.suppressedFailedVersion) {
        showToast('warn', 'Обновление пропущено после сбоя', 'Нажмите «Обновить», чтобы повторить попытку.', 10000);
      } else if (state.settings.autoUpdateLauncher !== false) {
        showLauncherUpdateModal('');
      } else {
        showToast('warn', 'Доступно обновление лаунчера', 'Нажмите «Обновить», чтобы открыть окно обновления.');
      }
    }
  }

  window.__CMLauncher = {
    getState: () => state,
    openModal,
    closeModals,
    showLauncherUpdateModal,
    renderLauncherUpdateModal,
    openCrashConsentModal,
    toggleConsole,
    setTimeMode,
    beginDeviceAuth,
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
