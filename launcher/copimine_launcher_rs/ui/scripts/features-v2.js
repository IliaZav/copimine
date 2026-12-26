/* CopiMine v2 Features: Startup Pixel Splash, Separate Console Window, Quick Folder Button, Modrinth Library */
(function () {
  'use strict';

  const $ = id => document.getElementById(id);
  let currentType = 'mod';
  let currentMode = 'browse'; // 'browse' | 'installed'
  let busyIds = new Set();

  /* ===== 1. Startup Pixel Splash Animation ===== */
  function runStartupSplash() {
    const splash = $('cm-splash');
    if (!splash) return;
    const fill = $('cm-splash-fill');
    const stage = $('cm-splash-stage');
    const voxels = $('cm-splash-voxels');

    if (voxels) {
      for (let i = 0; i < 18; i++) {
        const dot = document.createElement('i');
        dot.style.left = `${4 + Math.random() * 92}%`;
        dot.style.setProperty('--dx', `${(Math.random() - 0.5) * 60}px`);
        dot.style.animationDelay = `${(Math.random() * 1.4).toFixed(2)}s`;
        dot.style.animationDuration = `${(1.8 + Math.random() * 1.2).toFixed(2)}s`;
        if (i % 3 === 0) dot.style.background = '#39d081';
        if (i % 5 === 0) dot.style.background = '#b8ff7a';
        voxels.appendChild(dot);
      }
    }

    const steps = [
      { pct: 38, text: 'Подключение…', delay: 80 },
      { pct: 76, text: 'Загрузка…', delay: 420 },
      { pct: 100, text: 'Готово', delay: 820 },
    ];
    let closed = false;
    const dismiss = () => {
      if (closed) return;
      closed = true;
      splash.classList.add('is-leaving');
      setTimeout(() => splash.remove(), 360);
    };
    splash.addEventListener('click', dismiss);
    $('cm-splash-skip')?.addEventListener('click', dismiss);

    steps.forEach(s => {
      setTimeout(() => {
        if (closed) return;
        if (fill) fill.style.width = `${s.pct}%`;
        if (stage) stage.textContent = s.text;
      }, s.delay);
    });

    setTimeout(dismiss, 1300);
  }

  /* ===== 2. Content Library (Modrinth + optional CurseForge) ===== */
  function fmtDownloads(n) {
    const v = Number(n || 0);
    if (v >= 1_000_000) return `${(v / 1_000_000).toFixed(1)}M`;
    if (v >= 1_000) return `${Math.round(v / 1_000)}K`;
    return String(v);
  }

  function renderBrowseItems(items, mcVer) {
    const list = $('lib-list');
    if (!list) return;
    list.innerHTML = '';
    if (!items || !items.length) {
      const em = document.createElement('div');
      em.className = 'lib-empty';
      em.textContent = 'Ничего не найдено.';
      list.appendChild(em);
      return;
    }

    for (const item of items) {
      const card = document.createElement('div');
      card.className = `lib-card${item.blocked ? ' is-blocked' : ''}`;

      const img = document.createElement('img');
      img.className = 'lib-icon';
      img.loading = 'lazy';
      img.referrerPolicy = 'no-referrer';
      img.src = item.iconUrl || 'assets/px/mc-block-grass.png';
      img.alt = '';
      img.onerror = () => { img.onerror = null; img.src = 'assets/px/mc-block-grass.png'; };

      const meta = document.createElement('div');
      meta.className = 'lib-meta';

      const title = document.createElement('div');
      title.className = 'lib-title';
      title.textContent = item.title || item.slug;

      const desc = document.createElement('div');
      desc.className = 'lib-desc';
      desc.textContent = item.description || '';

      const sub = document.createElement('div');
      sub.className = 'lib-sub';
      sub.textContent = item.blocked
        ? item.blockedReason
        : `${(item.source || 'modrinth').toUpperCase()} · ${fmtDownloads(item.downloads)} ↓ · MC ${mcVer || '26.4'}`;

      meta.append(title, desc, sub);

      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = `px-btn sm lib-add-btn${item.installedFile ? ' active' : ''}`;
      if (item.blocked) {
        btn.textContent = '×';
        btn.disabled = true;
        btn.title = item.blockedReason;
      } else if (item.installedFile) {
        btn.textContent = '✓';
        btn.title = `Установлено: ${item.installedFile} (нажмите, чтобы удалить)`;
        btn.addEventListener('click', async () => {
          btn.disabled = true;
          try {
            await window.__CMNative.libraryRemove(item.projectType, item.installedFile);
            item.installedFile = null;
            btn.classList.remove('active');
            btn.textContent = '+';
          } finally {
            btn.disabled = false;
          }
        });
      } else if (item.source === 'curseforge') {
        btn.textContent = '↗';
        btn.title = 'Открыть на CurseForge';
        btn.addEventListener('click', () => {
          const url = `https://www.curseforge.com/minecraft/search?search=${encodeURIComponent(item.slug || item.title)}`;
          window.pywebview?.api?.open_external(url);
        });
      } else {
        btn.textContent = busyIds.has(item.id) ? '…' : '+';
        btn.title = 'Установить в игру';
        btn.addEventListener('click', async () => {
          if (busyIds.has(item.id)) return;
          busyIds.add(item.id);
          btn.disabled = true;
          btn.textContent = '…';
          try {
            const res = await window.__CMNative.libraryInstall(item.id, item.projectType);
            if (res && res.ok) {
              item.installedFile = res.filename;
              btn.classList.add('active');
              btn.textContent = '✓';
              const deps = Array.isArray(res.dependenciesInstalled) ? res.dependenciesInstalled : [];
              $('lib-status').textContent = deps.length
                ? `Установлено: ${res.filename} (+${deps.length} библ.)`
                : `Установлено: ${res.filename}`;
            } else {
              btn.textContent = '!';
              $('lib-status').textContent = res?.error || 'Не удалось установить';
            }
          } catch (err) {
            btn.textContent = '!';
            $('lib-status').textContent = String(err?.message || err);
          } finally {
            busyIds.delete(item.id);
            btn.disabled = false;
          }
        });
      }

      card.append(img, meta, btn);
      list.appendChild(card);
    }
  }

  function renderInstalledItems(items) {
    const list = $('lib-list');
    if (!list) return;
    list.innerHTML = '';
    if (!items || !items.length) {
      const em = document.createElement('div');
      em.className = 'lib-empty';
      em.textContent = 'В этой папке пока пусто.';
      list.appendChild(em);
      return;
    }
    for (const row of items) {
      const card = document.createElement('div');
      card.className = 'lib-card';
      const meta = document.createElement('div');
      meta.className = 'lib-meta';
      const title = document.createElement('div');
      title.className = 'lib-title';
      title.textContent = row.filename;
      const sub = document.createElement('div');
      sub.className = 'lib-sub';
      sub.textContent = `${((row.sizeBytes || 0) / 1024).toFixed(1)} КБ`;
      meta.append(title, sub);
      const rm = document.createElement('button');
      rm.type = 'button';
      rm.className = 'px-btn sm danger-btn lib-add-btn';
      rm.textContent = '×';
      rm.title = 'Удалить файл';
      rm.addEventListener('click', async () => {
        await window.__CMNative.libraryRemove(row.projectType, row.filename);
        loadLibrary();
      });
      card.append(meta, rm);
      list.appendChild(card);
    }
  }

  async function loadLibrary() {
    const list = $('lib-list');
    const st = $('lib-status');
    if (!list) return;
    list.innerHTML = '<div class="lib-loading"><img src="assets/artist/loading_emblem.webp" alt=""><span>Загрузка из каталога Modrinth…</span></div>';
    try {
      if (currentMode === 'installed') {
        const res = await window.__CMNative.libraryInstalled(currentType);
        renderInstalledItems(res?.items || []);
        if (st) st.textContent = `Установлено: ${(res?.items || []).length}`;
      } else {
        const q = ($('lib-query')?.value || '').trim();
        const res = await window.__CMNative.librarySearch(currentType, q, 0);
        renderBrowseItems(res?.items || [], res?.mcVersion || '26.4');
        if (st) {
          st.textContent = `Найдено: ${res?.totalHits || 0}`;
        }
      }
    } catch (err) {
      list.innerHTML = '';
      const em = document.createElement('div');
      em.className = 'lib-empty';
      em.textContent = `Ошибка загрузки каталога: ${err?.message || err}`;
      list.appendChild(em);
    }
  }

  function wire() {
    runStartupSplash();

    // Quick folder icon button (top bar & dock) -> opens game folder in Explorer
    $('btn-open-game-dir')?.addEventListener('click', () => {
      window.__CMNative?.openGameFolder();
    });

    // Separate Developer Console window (capture phase so it overrides old embedded drawer!)
    const openConsole = (e) => {
      e.preventDefault();
      e.stopImmediatePropagation();
      window.__CMNative?.openConsoleWindow();
    };
    $('btn-console')?.addEventListener('click', openConsole, true);
    $('btn-settings-console')?.addEventListener('click', openConsole, true);
    window.addEventListener('keydown', (e) => {
      if (e.key === 'F12') {
        e.preventDefault();
        e.stopImmediatePropagation();
        window.__CMNative?.openConsoleWindow();
      }
    }, true);

    // Library Modal
    $('btn-library')?.addEventListener('click', () => {
      window.__CMLauncher?.closeModals();
      $('ov-library')?.classList.remove('hidden');
      loadLibrary();
    });
    $('btn-close-library')?.addEventListener('click', () => {
      $('ov-library')?.classList.add('hidden');
    });
    $('btn-lib-close-foot')?.addEventListener('click', () => {
      $('ov-library')?.classList.add('hidden');
    });
    $('btn-lib-open-folder')?.addEventListener('click', () => {
      window.pywebview?.api?.open_path(currentType === 'shader' ? 'shaderpacks' : currentType === 'resourcepack' ? 'resourcepacks' : 'mods');
    });
    $('btn-lib-search')?.addEventListener('click', () => {
      currentMode = 'browse';
      loadLibrary();
    });
    $('lib-query')?.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        currentMode = 'browse';
        loadLibrary();
      }
    });
    $('lib-tabs')?.addEventListener('click', (e) => {
      const b = e.target.closest('[data-lib-type],[data-lib-mode]');
      if (!b) return;
      if (b.dataset.libMode === 'installed') {
        currentMode = 'installed';
      } else {
        currentMode = 'browse';
        currentType = b.dataset.libType || 'mod';
      }
      $('lib-tabs').querySelectorAll('button').forEach(x => x.classList.toggle('active', x === b));
      loadLibrary();
    });

    // (curseforgeApiKey is persisted atomically by launcher.js saveSettingsFromForm)

    // Live download progress inside Library status line
    window.__CMLibraryOnProgress = (p) => {
      const st = $('lib-status');
      if (st && p.filename) {
        st.textContent = `Загрузка ${p.filename}: ${Math.round(p.pct || 0)}% (${p.speedMbps || 0} МБ/с)`;
      }
    };
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', wire, { once: true });
  else wire();
})();
