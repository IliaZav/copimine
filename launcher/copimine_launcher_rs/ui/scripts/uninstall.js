(function () {
  'use strict';

  const hasTauri = Boolean(window.__TAURI__ && window.__TAURI__.core && window.__TAURI__.core.invoke);
  const invoke = hasTauri ? window.__TAURI__.core.invoke : null;
  const listen = (hasTauri && window.__TAURI__.event && window.__TAURI__.event.listen)
    ? window.__TAURI__.event.listen
    : null;

  const $ = (id) => document.getElementById(id);
  const SEGS = 28;
  let installDir = '';
  let busy = false;

  function buildSegs() {
    const box = $('uninst-segs');
    if (!box) return;
    box.innerHTML = '';
    for (let i = 0; i < SEGS; i++) box.appendChild(document.createElement('i'));
  }

  function setProgress(pct, stage) {
    const p = Math.max(0, Math.min(100, Math.round(pct || 0)));
    const lit = Math.round((p / 100) * SEGS);
    const segs = $('uninst-segs').children;
    for (let i = 0; i < segs.length; i++) segs[i].classList.toggle('on', i < lit);
    const statusEl = $('xp-status');
    statusEl.textContent = `${stage || 'Удаление…'} · `;
    const pctSpan = document.createElement('span');
    pctSpan.className = 'hi';
    pctSpan.textContent = `${p}%`;
    statusEl.appendChild(pctSpan);
  }

  function setStep(step) {
    $('st-confirm').className = step === 1 ? 'now' : 'done';
    $('st-remove').className = step === 2 ? 'now' : (step > 2 ? 'done' : '');
    $('st-done').className = step === 3 ? 'now' : '';
  }

  function showError(msg) {
    const el = $('uninst-error');
    el.textContent = msg;
    el.classList.remove('hidden');
  }

  function enterDoneView() {
    setStep(3);
    $('view-confirm').classList.add('hidden');
    $('view-done').classList.remove('hidden');
    $('btn-cancel').classList.add('hidden');
    $('btn-uninstall').classList.add('hidden');
    $('btn-finish').classList.remove('hidden');
  }

  async function init() {
    buildSegs();

    $('drag-banner').addEventListener('mousedown', (e) => {
      if (e.button !== 0 || e.target.closest('button')) return;
      if (hasTauri && window.__TAURI__.window && window.__TAURI__.window.getCurrentWindow) {
        try { window.__TAURI__.window.getCurrentWindow().startDragging(); } catch {}
      }
    });

    if (hasTauri) {
      try {
        const info = await invoke('installer_get_info');
        if (info && info.ok) {
          installDir = info.installDir || info.defaultDir || '';
          $('dir-input').value = installDir;
          $('uninst-tag').textContent = `Удаление v${info.appVersion || '2.0'}`;
          $('foot-meta').textContent = `v${info.appVersion || '2.0.0'} · Windows x64`;
          if (info.gameDir) {
            $('lbl-purge-game').textContent = `Удалить папку игры и моды (${info.gameDir})`;
          }
        }
      } catch (e) {
        showError(`Ошибка инициализации: ${e}`);
      }
      if (listen) {
        listen('cm://installer', (ev) => {
          const p = ev && ev.payload ? ev.payload : {};
          setProgress(p.pct || 0, p.stage || 'Удаление…');
        });
      }
    } else {
      installDir = 'C:\\Users\\Player\\AppData\\Local\\Programs\\CopiMineLauncher';
      $('dir-input').value = installDir;
      $('lbl-purge-game').textContent = 'Удалить папку игры и моды (D:\\Games\\CopiMine)';
    }

    $('btn-min').addEventListener('click', () => {
      if (hasTauri) invoke('installer_minimize');
    });
    const closeFn = () => {
      if (busy) return;
      if (hasTauri) invoke('installer_close');
    };
    $('btn-close').addEventListener('click', closeFn);
    $('btn-cancel').addEventListener('click', closeFn);
    $('btn-finish').addEventListener('click', () => {
      if (hasTauri) invoke('installer_close');
    });
    $('link-site').addEventListener('click', (e) => {
      e.preventDefault();
      if (hasTauri) invoke('installer_open_site');
      else window.open('https://copimine.ru', '_blank');
    });

    $('btn-uninstall').addEventListener('click', async () => {
      if (busy) return;
      $('uninst-error').classList.add('hidden');
      busy = true;
      setStep(2);
      $('btn-uninstall').disabled = true;
      $('btn-cancel').disabled = true;
      $('chk-purge-appdata').disabled = true;
      $('chk-purge-game').disabled = true;

      if (!hasTauri) {
        setProgress(58, 'Удаление файлов программы…');
        busy = false;
        return;
      }

      try {
        const res = await invoke('uninstaller_run', {
          installDir,
          purgeAppdata: $('chk-purge-appdata').checked,
          purgeGamedir: $('chk-purge-game').checked,
        });
        if (!res || !res.ok) {
          throw new Error((res && res.error) || 'Удаление завершилось с ошибкой.');
        }
        busy = false;
        enterDoneView();
      } catch (err) {
        busy = false;
        setStep(1);
        $('btn-uninstall').disabled = false;
        $('btn-cancel').disabled = false;
        $('chk-purge-appdata').disabled = false;
        $('chk-purge-game').disabled = false;
        showError(String(err));
      }
    });

    window.__CMUninstallPreview = { setProgress, setStep, enterDoneView, showError };
  }

  document.addEventListener('DOMContentLoaded', init);
})();
