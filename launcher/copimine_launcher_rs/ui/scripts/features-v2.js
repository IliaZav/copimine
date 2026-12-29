/* CopiMine v2 Features: Startup Pixel Splash, Separate Console Window, Quick Folder Button, Modrinth Library */
(function () {
  'use strict';

  const $ = id => document.getElementById(id);
  let currentType = 'mod';
  let currentMode = 'browse'; // 'browse' | 'installed'
  let installedFilter = 'all'; // 'all' | 'mod' | 'shader' | 'resourcepack' | 'modpack'
  let installedItemsCache = [];
  let installedCountsCache = { all: 0, mod: 0, shader: 0, resourcepack: 0, modpack: 0 };
  let busyIds = new Set();

  const INSTALLED_CAT_LABEL = {
    mod: 'МОД',
    shader: 'ШЕЙДЕР',
    resourcepack: 'РЕСУРСПАК',
    modpack: 'МОДПАК',
  };

  function fmtSize(bytes) {
    const n = Number(bytes || 0);
    if (n >= 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(1)} МБ`;
    return `${(n / 1024).toFixed(1)} КБ`;
  }

  function updateInstalledFilterBar() {
    const bar = $('lib-installed-filters');
    if (!bar) return;
    bar.classList.toggle('hidden', currentMode !== 'installed');
    const c = installedCountsCache || {};
    const labels = {
      all: `Все (${c.all ?? installedItemsCache.length})`,
      mod: `Моды (${c.mod ?? 0})`,
      shader: `Шейдеры (${c.shader ?? 0})`,
      resourcepack: `Ресурспаки (${c.resourcepack ?? 0})`,
      modpack: `Модпаки (${c.modpack ?? 0})`,
    };
    bar.querySelectorAll('[data-inst-filter]').forEach((btn) => {
      const k = btn.dataset.instFilter;
      if (labels[k]) btn.textContent = labels[k];
      btn.classList.toggle('active', k === installedFilter);
    });
  }
  let browseOffset = 0;
  let browseTotal = 0;
  let browseHasMore = false;
  let browseLoading = false;
  let browseQuery = '';
  let browseMcVer = '26.4';
  let browseSeenIds = new Set();
  let browseReqGen = 0;
  let scrollObserver = null;

  function libraryIsOpen() {
    const modal = $('ov-library');
    return !!modal && !modal.classList.contains('hidden');
  }
  function syncLibraryButton() {
    const open = libraryIsOpen();
    $('btn-library')?.classList.toggle('active', open);
    $('btn-library')?.setAttribute('aria-expanded', String(open));
  }
  function invalidateLibraryRequests() {
    ++browseReqGen;
    browseLoading = false;
    disconnectSentinel();
  }
  function closeLibrary() {
    invalidateLibraryRequests();
    $('ov-library')?.classList.add('hidden');
    syncLibraryButton();
  }
  // The native request may complete after a closed/reopened or timed-out UI.
  // Never apply that stale response to the next catalog session.
  async function boundedLibraryRequest(promise) {
    let timer;
    try {
      return await Promise.race([promise, new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error('Каталог не ответил. Повторите поиск.')), 15000);
      })]);
    } finally { clearTimeout(timer); }
  }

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

  function buildBrowseCard(item, mcVer) {
    const card = document.createElement('div');
    card.className = `lib-card${item.blocked ? ' is-blocked' : ''}`;

    const img = document.createElement('img');
    img.className = 'lib-icon';
    img.loading = 'lazy';
    img.referrerPolicy = 'no-referrer';
    const grassFallback = () => window.__CMRich?.getBlockUrl?.('grass') || 'assets/px/mc-block-grass.png';
    img.src = item.iconUrl || grassFallback();
    img.alt = '';
    img.onerror = () => { img.onerror = null; img.src = grassFallback(); };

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
    return card;
  }

  function disconnectSentinel() {
    if (scrollObserver) {
      scrollObserver.disconnect();
      scrollObserver = null;
    }
    $('lib-sentinel')?.remove();
  }

  function updateSentinel(list) {
    disconnectSentinel();
    if (currentMode !== 'browse') return;
    if (!browseHasMore) {
      if (browseSeenIds.size > 0) {
        const endEl = document.createElement('div');
        endEl.className = 'lib-sentinel';
        endEl.id = 'lib-sentinel';
        endEl.textContent = `Показаны все: ${browseSeenIds.size}`;
        list.appendChild(endEl);
      }
      return;
    }
    const sentinel = document.createElement('div');
    sentinel.className = 'lib-sentinel';
    sentinel.id = 'lib-sentinel';
    sentinel.textContent = browseLoading ? 'Загрузка ещё…' : `Загружено ${browseSeenIds.size} из ${browseTotal} · прокрутите ниже`;
    list.appendChild(sentinel);

    if ('IntersectionObserver' in window) {
      scrollObserver = new IntersectionObserver((entries) => {
        if (entries.some(e => e.isIntersecting)) {
          loadMoreLibrary();
        }
      }, { root: list, rootMargin: '180px' });
      scrollObserver.observe(sentinel);
    }
  }

  function appendBrowseItems(items, mcVer, reset) {
    const list = $('lib-list');
    if (!list) return 0;
    if (reset) {
      disconnectSentinel();
      list.innerHTML = '';
      list.scrollTop = 0;
    } else {
      disconnectSentinel();
    }
    let added = 0;
    for (const item of (items || [])) {
      const key = `${item.source || 'modrinth'}:${item.id || item.slug}`;
      if (browseSeenIds.has(key)) continue;
      browseSeenIds.add(key);
      list.appendChild(buildBrowseCard(item, mcVer));
      added++;
    }
    if (reset && added === 0) {
      const em = document.createElement('div');
      em.className = 'lib-empty';
      em.textContent = 'Ничего не найдено.';
      list.appendChild(em);
    }
    return added;
  }

  function renderInstalledItems(items) {
    const list = $('lib-list');
    const st = $('lib-status');
    if (!list) return;
    disconnectSentinel();
    list.innerHTML = '';
    list.scrollTop = 0;

    const q = ($('lib-query')?.value || '').trim().toLowerCase();
    const filtered = (items || []).filter((row) => {
      if (installedFilter !== 'all' && row.projectType !== installedFilter) return false;
      if (!q) return true;
      const hay = `${row.displayName || ''} ${row.filename || ''} ${row.slug || ''}`.toLowerCase();
      return hay.includes(q);
    });

    if (!filtered.length) {
      const em = document.createElement('div');
      em.className = 'lib-empty';
      em.textContent = q
        ? 'Среди установленных ничего не найдено по запросу.'
        : (installedFilter === 'all' ? 'Пока ничего не установлено.' : 'В этой категории пока пусто.');
      list.appendChild(em);
      if (st) st.textContent = `Установлено: 0 (всего: ${(items || []).length})`;
      return;
    }

    const activeSeasonBlock = () =>
      window.__CMRich?.getBlockUrl?.(window.__CMRich?.getActiveBlockKey?.() || 'grass')
      || 'assets/px/mc-block-grass.png';

    for (const row of filtered) {
      const card = document.createElement('div');
      card.className = 'lib-card';

      const img = document.createElement('img');
      img.className = 'lib-icon';
      img.loading = 'lazy';
      img.referrerPolicy = 'no-referrer';
      const isCopiMine = /copimine/i.test(row.filename || '');
      const chain = isCopiMine
        ? ['assets/icon.webp']
        : [row.iconUrl, row.iconDataUrl, activeSeasonBlock()].filter(Boolean);
      let idx = 0;
      img.src = chain[0] || activeSeasonBlock();
      img.alt = '';
      img.onerror = () => {
        idx += 1;
        if (idx < chain.length) {
          img.src = chain[idx];
        } else {
          img.onerror = null;
        }
      };

      const meta = document.createElement('div');
      meta.className = 'lib-meta';
      const title = document.createElement('div');
      title.className = 'lib-title';
      title.textContent = row.displayName || row.filename;
      title.title = row.filename;

      const sub = document.createElement('div');
      sub.className = 'lib-sub';
      const badge = document.createElement('span');
      badge.className = 'lib-cat-badge';
      badge.textContent = INSTALLED_CAT_LABEL[row.projectType] || 'ФАЙЛ';
      const sizeStr = fmtSize(row.sizeBytes);
      const textNode = document.createTextNode(
        row.displayName && row.displayName !== row.filename
          ? `${row.filename} · ${sizeStr}`
          : sizeStr
      );
      sub.append(badge, textNode);

      meta.append(title, sub);
      const rm = document.createElement('button');
      rm.type = 'button';
      rm.className = 'px-btn sm danger-btn lib-add-btn';
      rm.textContent = '×';
      rm.title = 'Удалить файл';
      rm.addEventListener('click', async () => {
        rm.disabled = true;
        try {
          await window.__CMNative.libraryRemove(row.projectType, row.filename);
          loadLibrary();
        } finally {
          rm.disabled = false;
        }
      });
      card.append(img, meta, rm);
      list.appendChild(card);
    }

    if (st) {
      st.textContent = installedFilter === 'all' && !q
        ? `Установлено всего: ${filtered.length}`
        : `Показано: ${filtered.length} из ${(items || []).length}`;
    }
  }

  async function loadMoreLibrary() {
    if (!libraryIsOpen() || currentMode !== 'browse' || browseLoading || !browseHasMore) return;
    const list = $('lib-list');
    const st = $('lib-status');
    if (!list) return;
    const gen = browseReqGen;
    browseLoading = true;
    const sEl = $('lib-sentinel');
    if (sEl) sEl.textContent = 'Загрузка ещё…';
    try {
      const res = await boundedLibraryRequest(window.__CMNative.librarySearch(currentType, browseQuery, browseOffset));
      if (gen !== browseReqGen || !libraryIsOpen() || currentMode !== 'browse') return;
      const items = res?.items || [];
      browseMcVer = res?.mcVersion || browseMcVer;
      browseTotal = Number(res?.totalHits ?? browseTotal);
      const prevOffset = browseOffset;
      browseOffset = Number(res?.nextOffset ?? (browseOffset + items.length));
      const added = appendBrowseItems(items, browseMcVer, false);
      const serverMore = typeof res?.hasMore === 'boolean'
        ? res.hasMore
        : (items.length > 0 && browseOffset < browseTotal);
      browseHasMore = serverMore && browseOffset > prevOffset && (added > 0 || items.length > 0);
      browseLoading = false;
      updateSentinel(list);
      if (st) st.textContent = `Показано: ${browseSeenIds.size} из ${browseTotal}`;
    } catch (err) {
      if (gen !== browseReqGen || !libraryIsOpen()) return;
      browseLoading = false;
      // Do not immediately trigger another failing request via IntersectionObserver.
      browseHasMore = false;
      disconnectSentinel();
      if (st) st.textContent = `Ошибка подгрузки: ${err?.message || err}. Повторите поиск.`;
    }
  }

  async function loadLibrary() {
    const list = $('lib-list');
    const st = $('lib-status');
    if (!list || !libraryIsOpen()) return;
    const gen = ++browseReqGen;
    disconnectSentinel();
    browseOffset = 0;
    browseTotal = 0;
    browseHasMore = false;
    browseLoading = false;
    browseSeenIds = new Set();
    list.innerHTML = currentMode === 'installed'
      ? '<div class="lib-loading" role="status" aria-live="polite"><img src="assets/artist/loading_emblem.webp" alt=""><span>Сканирование установленных файлов…</span></div>'
      : '<div class="lib-loading" role="status" aria-live="polite"><img src="assets/artist/loading_emblem.webp" alt=""><span>Загрузка из каталога Modrinth…</span></div>';
    if (st) st.textContent = '';
    updateInstalledFilterBar();
    try {
      if (currentMode === 'installed') {
        const res = await boundedLibraryRequest(window.__CMNative.libraryInstalled('all'));
        if (gen !== browseReqGen || !libraryIsOpen() || currentMode !== 'installed') return;
        installedItemsCache = res?.items || [];
        installedCountsCache = res?.counts || {
          all: installedItemsCache.length,
          mod: installedItemsCache.filter(x => x.projectType === 'mod').length,
          shader: installedItemsCache.filter(x => x.projectType === 'shader').length,
          resourcepack: installedItemsCache.filter(x => x.projectType === 'resourcepack').length,
          modpack: installedItemsCache.filter(x => x.projectType === 'modpack').length,
        };
        updateInstalledFilterBar();
        renderInstalledItems(installedItemsCache);
      } else {
        browseQuery = ($('lib-query')?.value || '').trim();
        browseLoading = true;
        const res = await boundedLibraryRequest(window.__CMNative.librarySearch(currentType, browseQuery, 0));
        if (gen !== browseReqGen || !libraryIsOpen() || currentMode !== 'browse') return;
        const items = res?.items || [];
        browseMcVer = res?.mcVersion || '26.4';
        browseTotal = Number(res?.totalHits ?? items.length);
        browseOffset = Number(res?.nextOffset ?? items.length);
        browseHasMore = typeof res?.hasMore === 'boolean'
          ? res.hasMore
          : (items.length > 0 && browseOffset < browseTotal);
        appendBrowseItems(items, browseMcVer, true);
        browseLoading = false;
        updateSentinel(list);
        if (st) {
          st.textContent = `Показано: ${browseSeenIds.size} из ${browseTotal}`;
        }
      }
    } catch (err) {
      if (gen !== browseReqGen || !libraryIsOpen()) return;
      browseLoading = false;
      if (st) st.textContent = 'Не удалось загрузить каталог';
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
    $('lib-list')?.addEventListener('scroll', () => {
      const el = $('lib-list');
      if (!el || currentMode !== 'browse' || browseLoading || !browseHasMore) return;
      if (el.scrollTop + el.clientHeight >= el.scrollHeight - 180) {
        loadMoreLibrary();
      }
    }, { passive: true });
    syncLibraryButton();
    const libraryModal = $('ov-library');
    if (libraryModal && typeof window.MutationObserver === 'function') {
      new window.MutationObserver(() => {
        if (!libraryIsOpen()) invalidateLibraryRequests();
        syncLibraryButton();
      }).observe(libraryModal, { attributes: true, attributeFilter: ['class'] });
    }
    $('btn-library')?.addEventListener('click', () => {
      if (libraryIsOpen()) { closeLibrary(); return; }
      if (window.__CMLauncher?.closeModals() === false) return;
      libraryModal?.classList.remove('hidden');
      syncLibraryButton();
      loadLibrary();
    });
    $('btn-close-library')?.addEventListener('click', closeLibrary);
    $('btn-lib-close-foot')?.addEventListener('click', closeLibrary);
    $('btn-lib-open-folder')?.addEventListener('click', () => {
      const t = currentMode === 'installed'
        ? (installedFilter === 'all' ? 'mod' : installedFilter)
        : currentType;
      window.pywebview?.api?.open_path(t === 'shader' ? 'shaderpacks' : t === 'resourcepack' ? 'resourcepacks' : 'mods');
    });
    $('btn-lib-search')?.addEventListener('click', () => {
      if (currentMode === 'installed') {
        renderInstalledItems(installedItemsCache);
      } else {
        loadLibrary();
      }
    });
    $('lib-query')?.addEventListener('input', () => {
      if (currentMode === 'installed') {
        renderInstalledItems(installedItemsCache);
      }
    });
    $('lib-query')?.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        if (currentMode === 'installed') {
          renderInstalledItems(installedItemsCache);
        } else {
          loadLibrary();
        }
      }
    });
    $('lib-installed-filters')?.addEventListener('click', (e) => {
      const b = e.target.closest('[data-inst-filter]');
      if (!b) return;
      installedFilter = b.dataset.instFilter || 'all';
      updateInstalledFilterBar();
      renderInstalledItems(installedItemsCache);
    });
    $('lib-tabs')?.addEventListener('click', (e) => {
      const b = e.target.closest('[data-lib-type],[data-lib-mode]');
      if (!b) return;
      if (b.dataset.libMode === 'installed') {
        currentMode = 'installed';
        installedFilter = 'all';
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
