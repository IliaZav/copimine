/* CopiMine Rust/Tauri v2 Bridge Adapter (with Browser Mock Fallback) */
(function () {
  'use strict';

  const hasTauri = Boolean(window.__TAURI__ && window.__TAURI__.core && window.__TAURI__.core.invoke);
  const invoke = hasTauri ? window.__TAURI__.core.invoke : null;
  const listen = (hasTauri && window.__TAURI__.event && window.__TAURI__.event.listen)
    ? window.__TAURI__.event.listen
    : null;

  if (hasTauri) {
    // Expose Tauri backend through the same window.pywebview.api surface launcher.js expects
    const api = {
      isRust: true,
      get_bootstrap: () => invoke('get_bootstrap'),
      refresh_state: () => invoke('refresh_state'),
      start_oauth_login: (mode) => invoke('start_oauth_login', { mode: mode || 'login' }),
      cancel_oauth_login: () => invoke('cancel_oauth_login'),
      start_device_auth: (mode) => invoke('start_device_auth', { mode: mode || 'login' }),
      poll_device_auth: (deviceCode) => invoke('poll_device_auth', { deviceCode }),
      logout: () => invoke('logout'),
      check_updates: () => invoke('check_updates'),
      apply_launcher_update: () => invoke('apply_launcher_update'),
      launch_game: () => invoke('launch_game'),
      get_pending_consent_crash: () => invoke('get_pending_consent_crash'),
      respond_crash_consent: (sendNow, rememberAlways) => invoke('respond_crash_consent', { sendNow: Boolean(sendNow), rememberAlways: Boolean(rememberAlways) }),
      save_settings: (patch) => invoke('save_settings', { patch }),
      get_game_dir_info: () => invoke('get_game_dir_info'),
      preview_install_dir: (targetDir) => invoke('preview_install_dir', { targetDir: String(targetDir || '') }),
      pick_install_dir: (currentDir) => invoke('pick_install_dir', { currentDir: currentDir ? String(currentDir) : null }),
      confirm_install_dir: (targetDir) => invoke('confirm_install_dir', { targetDir: String(targetDir || '') }),
      choose_game_dir: () => invoke('choose_game_dir'),
      pick_move_target: () => invoke('pick_move_target'),
      move_game_dir: (targetDir) => invoke('move_game_dir', { targetDir: String(targetDir || '') }),
      open_path: (target) => invoke('open_path', { target: String(target || 'game_dir') }),
      open_external: (url) => invoke('open_external', { url: String(url || '') }),
      copy_text: (text) => invoke('copy_text', { text: String(text || '') }),
      get_logs: () => invoke('get_logs'),
      clear_logs: () => invoke('clear_logs'),
      open_console_window: () => invoke('open_console_window'),
      library_search: (projectType, query, offset) => invoke('library_search', { projectType, query, offset: offset || 0 }),
      library_install: (projectId, projectType) => invoke('library_install', { projectId, projectType }),
      library_installed: (projectType) => invoke('library_installed', { projectType: projectType || 'all' }),
      library_remove: (projectType, filename) => invoke('library_remove', { projectType, filename }),
      get_mc_block_textures: (mcVersion) => invoke('get_mc_block_textures', { mcVersion: mcVersion || null }),
      window_minimize: () => invoke('window_minimize'),
      window_toggle_maximize: () => invoke('window_toggle_maximize'),
      window_close: () => invoke('window_close'),
      quit_launcher: () => invoke('quit_launcher'),
    };
    window.pywebview = { api };

    // Forward Rust backend events (log, update_progress, game_state, auth_state, bans_updated, anticheat_alert, library_progress)
    if (listen) {
      listen('cm://event', (event) => {
        const payload = event && event.payload;
        if (!payload || !payload.type) return;
        if (payload.type === 'library_progress' && window.__CMLibraryOnProgress) {
          window.__CMLibraryOnProgress(payload.payload || {});
          return;
        }
        if (window.__cmDispatch) {
          window.__cmDispatch(payload.type, payload.payload || {});
        }
      });
    }

    // Native frameless window dragging on .pywebview-drag-region
    document.addEventListener('mousedown', (e) => {
      if (e.button !== 0) return;
      if (e.target.closest('button, input, select, textarea, a, label, .overlay, .dialog')) return;
      const dragEl = e.target.closest('.pywebview-drag-region');
      if (dragEl && window.__TAURI__.window && window.__TAURI__.window.getCurrentWindow) {
        try { window.__TAURI__.window.getCurrentWindow().startDragging(); } catch {}
      }
    });
  }

  window.__CMNative = {
    isRust: hasTauri,
    openConsoleWindow: async () => {
      if (hasTauri) return invoke('open_console_window');
      window.open('console.html', 'CopiMineConsole', 'width=860,height=480,resizable=yes');
      return { ok: true };
    },
    openGameFolder: async () => {
      if (hasTauri) return invoke('open_path', { target: 'game_dir' });
      return { ok: true, simulated: true };
    },
    librarySearch: async (projectType, query, offset) => {
      if (hasTauri) return invoke('library_search', { projectType, query, offset: offset || 0 });
      // Browser preview fallback using live public Modrinth API (still zero key!)
      const facets = [[`project_type:${projectType}`]];
      if (projectType === 'mod' || projectType === 'modpack') facets.push(['categories:fabric']);
      if (projectType === 'mod') facets.push(['versions:26.4']);
      const u = `https://api.modrinth.com/v2/search?query=${encodeURIComponent(query || '')}&limit=20&offset=${offset || 0}&facets=${encodeURIComponent(JSON.stringify(facets))}`;
      const r = await fetch(u);
      const d = await r.json();
      const hits = d.hits || [];
      const items = hits.map(h => ({
        id: h.project_id,
        slug: h.slug,
        source: 'modrinth',
        title: h.title,
        description: h.description,
        author: h.author,
        iconUrl: h.icon_url || '',
        downloads: h.downloads || 0,
        projectType,
        installedFile: null,
        blocked: /xray|x-ray|wurst|meteor|liquidbounce|aristois|bleachhack|thunderhack|rusherhack|nursultan|expensive|celestial|doomsday|boze|baritone|seedcracker|seedmapper|freecam|killaura|crystalaura|autototem|chestesp|storageesp|entityesp|playeresp|litematica.?printer/i.test(`${h.slug} ${h.title}`),
        blockedReason: 'Запрещённая категория (античит)',
      }));
      const totalHits = d.total_hits || items.length;
      const nextOffset = (offset || 0) + hits.length;
      return { ok: true, items, totalHits, offset: offset || 0, nextOffset, hasMore: hits.length > 0 && nextOffset < totalHits, mcVersion: '26.4', curseforgeEnabled: false };
    },
    libraryInstall: async (projectId, projectType) => {
      if (hasTauri) return invoke('library_install', { projectId, projectType });
      return { ok: true, filename: `${projectId}.jar`, simulated: true };
    },
    libraryInstalled: async (projectType) => {
      if (hasTauri) return invoke('library_installed', { projectType: projectType || 'all' });
      return { ok: true, items: [], counts: { all: 0, mod: 0, shader: 0, resourcepack: 0, modpack: 0 } };
    },
    libraryRemove: async (projectType, filename) => {
      if (hasTauri) return invoke('library_remove', { projectType, filename });
      return { ok: true };
    },
  };
})();
