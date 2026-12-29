(function () {
  'use strict';

  const hasTauri = Boolean(window.__TAURI__ && window.__TAURI__.core && window.__TAURI__.core.invoke);
  const invoke = hasTauri ? window.__TAURI__.core.invoke : null;
  const listen = (hasTauri && window.__TAURI__.event && window.__TAURI__.event.listen)
    ? window.__TAURI__.event.listen
    : null;

  const $ = (id) => document.getElementById(id);
  const SEGS = 28;
  let installedDir = '';
  let totalMb = 13.6;
  let busy = false;

  // Populate subtle drifting snow inside banner
  function seedSnow() {
    const host = $('banner-snow');
    if (!host) return;
    const frag = document.createDocumentFragment();
    for (let i = 0; i < 20; i++) {
      const f = document.createElement('i');
      const sz = (i % 4 === 0) ? 3 : 2;
      f.style.left = `${(i * 19 + 7) % 98}%`;
      f.style.setProperty('--sz', `${sz}px`);
      f.style.setProperty('--dur', `${5.2 + (i % 5) * 1.4}s`);
      f.style.setProperty('--del', `-${(i * 0.7) % 6}s`);
      f.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (8 + (i % 4) * 5)}px`);
      f.style.setProperty('--op', `${(0.38 + (i % 4) * 0.16).toFixed(2)}`);
      frag.appendChild(f);
    }
    host.appendChild(frag);
  }

  function buildSegs() {
    const box = $('setup-segs');
    if (!box) return;
    box.innerHTML = '';
    for (let i = 0; i < SEGS; i++) {
      box.appendChild(document.createElement('i'));
    }
  }

  function setProgress(pct, stage, doneBytes, totalBytes) {
    const p = Math.max(0, Math.min(100, Math.round(pct || 0)));
    const lit = Math.round((p / 100) * SEGS);
    const segs = $('setup-segs').children;
    for (let i = 0; i < segs.length; i++) {
      segs[i].classList.toggle('on', i < lit);
    }
    const statusEl = $('xp-status');
    statusEl.textContent = `${stage || 'Установка…'} · `;
    const pctSpan = document.createElement('span');
    pctSpan.className = 'hi';
    pctSpan.id = 'xp-pct';
    pctSpan.textContent = `${p}%`;
    statusEl.appendChild(pctSpan);
    const totMb = totalBytes ? (totalBytes / 1048576) : totalMb;
    const curMb = doneBytes ? (doneBytes / 1048576) : (totMb * p / 100);
    $('xp-bytes').textContent = `${curMb.toFixed(1).replace('.', ',')} / ${totMb.toFixed(1).replace('.', ',')} МБ`;
  }

  function setStep(step) {
    $('st-folder').className = step === 1 ? 'now' : 'done';
    $('st-files').className = step === 2 ? 'now' : (step > 2 ? 'done' : '');
    $('st-done').className = step === 3 ? 'now' : '';
  }

  function showError(msg) {
    const el = $('setup-error');
    el.textContent = msg;
    el.classList.remove('hidden');
  }

  function hideError() {
    $('setup-error').classList.add('hidden');
  }

  function enterDoneView() {
    setStep(3);
    $('view-active').classList.add('hidden');
    $('view-done').classList.remove('hidden');
    $('btn-cancel').classList.add('hidden');
    $('btn-install').classList.add('hidden');
    $('btn-finish').classList.remove('hidden');
    $('chk-done-launch').checked = $('chk-launch').checked;
    $('chk-done-site').checked = $('chk-open-site').checked;
  }

  async function init() {
    // DISABLED seasonal snow (preserved in comments): seedSnow();
    buildSegs();

    // Drag frameless banner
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
          installedDir = info.defaultDir || '';
          $('dir-input').value = installedDir;
          totalMb = Number(info.totalMb || 13.6);
          $('setup-tag').textContent = `Установка v${info.appVersion || '2.0'}`;
          $('foot-meta').textContent = `v${info.appVersion || '2.0.0'} · Windows x64`;
          setProgress(0, 'Готово к установке', 0, info.totalBytes || totalMb * 1048576);
        }
      } catch (e) {
        showError(`Ошибка инициализации: ${e}`);
      }
      if (listen) {
        listen('cm://installer', (ev) => {
          const p = ev && ev.payload ? ev.payload : {};
          setProgress(p.pct || 0, p.stage || 'Копирование…', p.doneBytes || 0, p.totalBytes || 0);
        });
      }
    } else {
      installedDir = 'C:\\Users\\Player\\AppData\\Local\\Programs\\CopiMineLauncher';
      $('dir-input').value = installedDir;
      setProgress(0, 'Готово к установке', 0, 13.6 * 1048576);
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

    $('link-site').addEventListener('click', (e) => {
      e.preventDefault();
      if (hasTauri) invoke('installer_open_site');
      else window.open('https://copimine.ru', '_blank');
    });

    $('btn-browse').addEventListener('click', async () => {
      if (busy) return;
      if (!hasTauri) return;
      const res = await invoke('installer_pick_dir', { current: $('dir-input').value });
      if (res && res.ok && res.path) {
        installedDir = res.path;
        $('dir-input').value = res.path;
      }
    });

    $('btn-install').addEventListener('click', async () => {
      if (busy) return;
      hideError();
      const target = ($('dir-input').value || '').trim();
      if (!target) {
        showError('Укажите папку установки.');
        return;
      }
      busy = true;
      setStep(2);
      $('btn-install').disabled = true;
      $('btn-browse').disabled = true;
      $('btn-cancel').disabled = true;
      $('chk-desktop').disabled = true;
      $('chk-startmenu').disabled = true;
      $('chk-launch').disabled = true;
      $('chk-open-site').disabled = true;

      if (!hasTauri) {
        setProgress(62, 'Копирование CopimineLauncher.exe…', 8.4 * 1048576, 13.6 * 1048576);
        busy = false;
        return;
      }

      try {
        const res = await invoke('installer_run', {
          installDir: target,
          createDesktop: $('chk-desktop').checked,
          createStartmenu: $('chk-startmenu').checked,
        });
        if (!res || !res.ok) {
          throw new Error((res && res.error) || 'Установка не завершилась.');
        }
        installedDir = res.installDir || target;
        busy = false;
        enterDoneView();
      } catch (err) {
        busy = false;
        setStep(1);
        $('btn-install').disabled = false;
        $('btn-browse').disabled = false;
        $('btn-cancel').disabled = false;
        $('chk-desktop').disabled = false;
        $('chk-startmenu').disabled = false;
        $('chk-launch').disabled = false;
        $('chk-open-site').disabled = false;
        showError(String(err));
      }
    });

    $('btn-finish').addEventListener('click', async () => {
      if (!hasTauri) return;
      await invoke('installer_finish', {
        installDir: installedDir,
        launchAfter: $('chk-done-launch').checked,
        openSite: $('chk-done-site').checked,
      });
    });

    // Expose deterministic preview hooks for automated visual QA
    window.__CMSetupPreview = { setProgress, setStep, enterDoneView, showError };
  }

  document.addEventListener('DOMContentLoaded', init);
})();
