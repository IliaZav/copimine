/* CopiMine — Minecraft nick, Step 3 registration onboarding, game /login sync, and safe rename UI (#account/link) */
(function () {
  'use strict';

  const M = window.CM;
  if (!M) return;

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  let onboardTimer = 0;

  async function api(url, opts = {}) {
    const method = (opts.method || 'GET').toUpperCase();
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (method !== 'GET' && method !== 'HEAD') {
      headers['Content-Type'] = 'application/json';
      let csrf = window.CM6?.csrf || window.CMReview?.csrf || window.CMCsrf?.get?.() || '';
      if (!csrf && window.CMCsrf?.refresh) csrf = await window.CMCsrf.refresh();
      if (!csrf) {
        const s = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store' }).then(r => r.json()).catch(() => ({}));
        csrf = s?.csrf || '';
      }
      if (csrf) headers['X-CSRF-Token'] = csrf;
    }
    const r = await fetch(url, {
      method,
      credentials: 'same-origin',
      cache: 'no-store',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) {
      throw new Error(d?.error?.message || d?.message || `Ошибка (${r.status})`);
    }
    return d;
  }

  function showMsg(el, text, ok) {
    if (!el) return;
    el.textContent = text;
    el.className = 'cm-gid-msg ' + (ok ? 'is-ok' : 'is-err');
  }

  async function startPersonalizedLauncherDownload(btn) {
    if (!btn) return;
    const oldText = btn.textContent;
    btn.disabled = true;
    btn.textContent = 'Готовим установщик…';
    try {
      const session = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store' }).then(r => r.json());
      if (session?.user && session?.csrf) {
        const q = await fetch('/api/v1/launcher/download-intent', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': session.csrf },
          body: '{}',
        });
        if (q.ok) {
          const d = await q.json();
          if (d?.url) {
            window.location.assign(d.url);
            btn.textContent = 'Загрузка началась ✓';
            setTimeout(() => { if (btn.isConnected) { btn.disabled = false; btn.textContent = oldText; } }, 2500);
            return;
          }
        }
      }
      const m = await fetch('/api/v1/launcher/manifest', { cache: 'no-store' }).then(r => r.json());
      if (m?.launcher?.url) {
        window.location.assign(m.launcher.url);
        btn.textContent = 'Загрузка началась ✓';
      } else {
        throw Error('Файл лаунчера временно недоступен.');
      }
    } catch (e) {
      if (M.toast) M.toast(e.message || 'Не удалось скачать лаунчер.', true);
    } finally {
      setTimeout(() => { if (btn.isConnected) { btn.disabled = false; btn.textContent = oldText; } }, 2200);
    }
  }

  function renderOnboardingCard(ob) {
    if (!ob || !ob.temporaryPassword) return '';
    const until = ob.expiresAt ? new Date(ob.expiresAt * 1000).toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' }) : '';
    return `<section class="cm-reg-ready" id="cm-reg-onboarding-card" aria-labelledby="cm-reg-ready-h">
      <div class="cm-reg-ready-head">
        <div>
          <span class="cm-reg-pill">Шаг 3 из 3 · Аккаунт готов к игре</span>
          <h2 id="cm-reg-ready-h">Ник ${esc(ob.mcName)} уже в белом списке</h2>
        </div>
        ${ob.welcomeBonus ? `<span class="cm-reg-pill">+${Number(ob.welcomeBonus)} CM зачислится при первом входе</span>` : ''}
      </div>
      <div class="cm-reg-code-box">
        <div>
          <div style="font-size:0.8rem;color:#9bb5a8;margin-bottom:4px">Одноразовый временный пароль для первого входа на сервер</div>
          <div class="cm-reg-code-val" id="cm-reg-temp-code">${esc(ob.temporaryPassword)}</div>
          <div style="font-size:0.78rem;color:#8fa69b;margin-top:4px" id="cm-reg-temp-ttl" data-exp="${Number(ob.expiresAt || 0)}">
            ${until ? `Действует до ${esc(until)} · показан только в этом окне` : 'Показан только в этом окне'}
          </div>
        </div>
        <button type="button" class="btn primary" data-cm-copy-temp="${esc(ob.temporaryPassword)}">Скопировать код</button>
      </div>
      <div class="cm-reg-ready-cta">
        ${ob.launcherReturn
          ? `<a class="btn primary" href="#${esc(ob.launcherReturn)}">Подключить открытый лаунчер →</a>`
          : `<button type="button" class="btn primary" data-cm-dl-launcher>Скачать CopiMine Launcher (Windows x64)</button>`}
        <a class="btn ghost" href="#download/launcher">Инструкция установки</a>
      </div>
      <ol class="cm-reg-checklist">
        <li><strong>1. Запусти лаунчер</strong>Установщик сам привяжет твой аккаунт, поставит Minecraft 26.4, моды и голосовой чат.</li>
        <li><strong>2. Подключись к copimine.ru</strong>Нажми «Играть» в лаунчере и зайди на сервер. Ник уже в белом списке.</li>
        <li><strong>3. Задай игровой пароль</strong>${ob.nativeSetup ? 'Введи временный код выше, а затем задай свой постоянный пароль (10–64 символа) прямо в окне игры.' : 'Введи временный код выше, а затем запроси личный код подтверждения.'}</li>
      </ol>
    </section>`;
  }

  function startOnboardingCountdown() {
    clearInterval(onboardTimer);
    const el = document.getElementById('cm-reg-temp-ttl');
    if (!el) return;
    const exp = Number(el.dataset.exp || 0);
    if (!exp) return;
    const tick = () => {
      if (!el.isConnected) { clearInterval(onboardTimer); return; }
      const left = exp - Math.floor(Date.now() / 1000);
      if (left <= 0) {
        el.textContent = 'Срок временного пароля истёк — нажмите «Получить новый код» ниже.';
        clearInterval(onboardTimer);
      } else {
        const m = Math.floor(left / 60);
        const s = left % 60;
        el.textContent = `Осталось ${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')} · показан только в этом окне`;
      }
    };
    tick();
    onboardTimer = setInterval(tick, 1000);
  }

  async function loadAndRender(host) {
    host.innerHTML = '<p class="hint">Загружаем данные игрового аккаунта…</p>';
    let info;
    try {
      info = await api('/api/v7/account/game-identity');
    } catch (e) {
      host.innerHTML = `<p class="cm-gid-msg is-err">${esc(e.message)}</p>`;
      return;
    }

    const ob = !info.linked ? window.__CM_REG_ONBOARDING__ : null;
    if (info.linked && window.__CM_REG_ONBOARDING__) {
      delete window.__CM_REG_ONBOARDING__;
    }
    const onboardingHtml = renderOnboardingCard(ob);

    if (!info.linked && info.nativeSetup) {
      const available = info.canEnter === true;
      const reserved = !!info.pendingName;
      host.innerHTML = `${onboardingHtml}<div class="cm-gid-grid"><section class="cm-gid-card"><h3>Игровой профиль Minecraft</h3>
        <p>Войдите через CopiMine Launcher с временным кодом, затем задайте собственный пароль прямо в игре. Привязка завершится автоматически.</p>
        ${reserved ? `<p>Ник: <strong>${esc(info.pendingName)}</strong></p><p class="${available ? 'is-ok' : 'is-warn'}">${available ? 'Ник добавлен в белый список. Можно заходить на сервер.' : info.reservationStatus === 'EXPIRED' ? 'Временный код истёк. Получите новый.' : 'Вход пока не подтверждён сервером.'}</p>` : ''}
        ${available
          ? `<p class="hint">${info.approvedPermanent ? 'Ваш игровой пароль уже задан администратором. Войдите с ним; менять его не нужно.' : 'Временный код действует до ' + esc(new Date(info.pendingExpiresAt * 1000).toLocaleTimeString('ru-RU')) + '.'}</p>
             ${!ob ? `<div style="margin-top:10px"><button type="button" class="btn primary" data-cm-dl-launcher>Скачать CopiMine Launcher</button></div>` : ''}`
          : info.approvedPermanent
            ? `<p class="hint">Проверьте доступность игрового сервера или обратитесь к администратору.</p>`
            : info.reservationMode === 'unavailable'
              ? `<p class="hint">Синхронизация пока недоступна.</p>`
              : `<form data-cm-gid-form="link" class="cm-gid-form"><label class="field">Ник Minecraft<input name="mcName" required minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}" value="${esc(info.pendingName || info.approvedName || '')}" ${reserved || info.approvedName ? 'readonly' : ''} autocomplete="off"></label><button type="submit" class="btn primary">${reserved ? 'Получить новый код' : 'Получить временный код'}</button><div class="cm-gid-msg" data-cm-gid-msg></div></form>`}
      </section></div>`;
      if (ob) startOnboardingCountdown();
      return;
    }
    if (!info.linked) {
      host.innerHTML = `${onboardingHtml}<div class="cm-gid-grid"><section class="cm-gid-card"><h3>Привязать Minecraft</h3>
        <p>1. Получите временный пароль из восьми символов. 2. Войдите через CopiMine Launcher. 3. Запросите личный код в игре и подтвердите его здесь.</p>
        ${info.pending ? `<p>Зарезервированный ник: <strong>${esc(info.pendingName)}</strong>. ${info.approvedPermanent ? 'Пароль задан администратором и сохраняется после подтверждения. Подтвердите профиль до' : 'Пароль действует до'} ${esc(new Date(info.pendingExpiresAt * 1000).toLocaleTimeString('ru-RU'))}.</p>` : (info.approvedPermanent ? `<p class="hint">Игровой пароль задаёт администратор. Войдите с ним и подтвердите профиль.</p>` : info.reservationMode === 'unavailable' ? `<p class="hint">Автоматическая привязка станет доступна после обновления игрового сервера.</p>` : `<form data-cm-gid-form="link" class="cm-gid-form"><label class="field">Ник в игре<input name="mcName" required minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}" value="${esc(info.approvedName || '')}" ${info.approvedName ? 'readonly' : ''} autocomplete="off"></label><button type="submit" class="btn primary">Получить временный пароль</button><div class="cm-gid-msg" data-cm-gid-msg></div></form>`)}
        <form data-cm-gid-form="request-code" class="cm-gid-form"><label class="field">Ник, под которым вы вошли<input name="mcName" value="${esc(info.pendingName || '')}" required pattern="[A-Za-z0-9_]{3,16}" autocomplete="off"></label><button type="submit" class="btn primary">Получить код в Minecraft</button><div class="cm-gid-msg" data-cm-gid-msg></div></form>
        <form data-cm-gid-form="confirm-code" class="cm-gid-form"><label class="field">Личный код из игры<input name="code" required minlength="8" maxlength="8" autocomplete="one-time-code"></label><button type="submit" class="btn primary">Подтвердить аккаунт</button><div class="cm-gid-msg" data-cm-gid-msg></div></form>
      </section></div>`;
      if (ob) startOnboardingCountdown();
      return;
    }

    const nextRen = info.nextRenameAt ? new Date(info.nextRenameAt).toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }) : '';
    host.innerHTML = `
      <div class="cm-gid-status">
        <div><span>Игровой ник</span><strong>${esc(info.mcName)}</strong></div>
        <div><span>Аутентификация (/login)</span><strong class="${info.authmeExists === true ? 'is-ok' : 'is-warn'}">${info.authmeExists === true ? 'Зарегистрирован' : info.authmeExists === false ? 'Не задан пароль' : 'Пока не удалось проверить'}</strong></div>
        <div><span>Белый список</span><strong class="${info.whitelisted === true ? 'is-ok' : 'is-warn'}">${info.whitelisted === true ? 'В списке' : info.whitelisted === false ? 'Не найден' : 'Пока не удалось проверить'}</strong></div>
      </div>
      <div class="cm-gid-grid">
        <section class="cm-gid-card">
          <h3>Пароль от мода аутентификации (/login)</h3>
          <p class="hint">Меняет только пароль в игре. Логин и пароль сайта не меняются.</p>
          <form data-cm-gid-form="password-request" class="cm-gid-form">
            <p class="hint">Из соображений безопасности игровой пароль меняет только администратор. Пароль сайта при этом не изменится.</p>
            <button type="submit" class="btn primary" ${info.passwordChangeRequestPending ? 'disabled' : ''}>${info.passwordChangeRequestPending ? 'Запрос уже отправлен' : 'Запросить смену игрового пароля'}</button>
            <div class="cm-gid-msg" data-cm-gid-msg></div>
          </form>
        </section>

        <section class="cm-gid-card">
          <h3>Сменить ник в игре</h3>
          <p class="hint">Перенесёт инвентарь, эндер-сундук, статистику, достижения, пароль игры, скин и баланс. Старый ник удалится из белого списка. Перед сменой нужно выйти с сервера.</p>
          ${nextRen ? `<p class="hint" style="color:#f0c259">Следующая смена доступна после ${esc(nextRen)}.</p>` : ''}
          <form data-cm-gid-form="rename" class="cm-gid-form">
            <label class="field">Новый ник
              <input name="newMcName" required minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}" placeholder="NewNick" autocomplete="off" spellcheck="false" ${nextRen ? 'disabled' : ''}>
            </label>
            <label class="field">Текущий пароль от сайта
              <input name="sitePassword" type="password" required autocomplete="current-password" ${nextRen ? 'disabled' : ''}>
            </label>
            <button type="submit" class="btn ghost" ${nextRen ? 'disabled' : ''}>Сменить ник</button>
            <div class="cm-gid-msg" data-cm-gid-msg></div>
          </form>
        </section>
      </div>`;
  }

  function removePanelIfNotLink() {
    const isLink = /^#account\/link(?:[/?]|$)/.test(String(location.hash || ''));
    if (!isLink) {
      clearInterval(onboardTimer);
      document.querySelectorAll('#cm-game-identity-panel, .cm-gid-panel').forEach(el => el.remove());
      return true;
    }
    return false;
  }

  function mountIfLinkPage() {
    if (removePanelIfNotLink()) return;
    if (!M.me?.()) return;
    const view = document.getElementById('view');
    if (!view || document.getElementById('cm-game-identity-panel')) return;

    const wrap = document.createElement('section');
    wrap.id = 'cm-game-identity-panel';
    wrap.className = 'panel mt cm-gid-panel';
    wrap.innerHTML = `<div class="panel-head"><div><h2>Ник, пароль в игре и смена ника</h2><p class="hint">Управление игровым профилем CopiMine без смены логина и пароля сайта.</p></div></div><div id="cm-gid-body" class="mt12"></div>`;
    view.appendChild(wrap);
    loadAndRender(wrap.querySelector('#cm-gid-body'));
  }

  document.addEventListener('click', ev => {
    const copyBtn = ev.target.closest?.('[data-cm-copy-temp]');
    if (copyBtn) {
      const code = copyBtn.getAttribute('data-cm-copy-temp') || '';
      const done = () => {
        const prev = copyBtn.textContent;
        copyBtn.textContent = 'Скопировано ✓';
        setTimeout(() => { if (copyBtn.isConnected) copyBtn.textContent = prev; }, 1800);
      };
      if (navigator.clipboard?.writeText) navigator.clipboard.writeText(code).then(done).catch(done);
      else done();
      return;
    }
    const dlBtn = ev.target.closest?.('[data-cm-dl-launcher]');
    if (dlBtn) {
      ev.preventDefault();
      startPersonalizedLauncherDownload(dlBtn);
    }
  });

  document.addEventListener('submit', async ev => {
    const form = ev.target.closest('[data-cm-gid-form]');
    if (!form) return;
    ev.preventDefault();
    const kind = form.getAttribute('data-cm-gid-form');
    const msg = form.querySelector('[data-cm-gid-msg]');
    const btn = form.querySelector('button[type="submit"]');
    const fd = new FormData(form);
    if (btn) btn.disabled = true;
    showMsg(msg, 'Выполняем…', true);
    try {
      if (kind === 'link') {
        const res = await api('/api/v7/account/game-link', { method: 'POST', body: { mcName: String(fd.get('mcName') || '').trim() } });
        if (!res.pending || !res.temporaryPassword || res.whitelisted !== true) throw Error('Сервер не подтвердил выдачу временного пароля.');
        window.__CM_REG_ONBOARDING__ = {
          mcName: res.mcName,
          temporaryPassword: res.temporaryPassword,
          expiresAt: Number(res.expiresAt || Math.floor(Date.now() / 1000) + 1800),
          nativeSetup: res.nativeSetup !== false,
          welcomeBonus: 0,
          launcherReturn: '',
          createdAt: Date.now(),
        };
        const body = document.getElementById('cm-gid-body');
        if (body) await loadAndRender(body);
      } else if (kind === 'request-code') {
        await api('/api/v6/account/minecraft/request', { method: 'POST', body: { name: String(fd.get('mcName') || '').trim() } });
        showMsg(msg, 'Код отправлен личным сообщением именно вам в Minecraft. Введите его ниже.', true);
      } else if (kind === 'confirm-code') {
        await api('/api/v6/account/minecraft/confirm', { method: 'POST', body: { code: String(fd.get('code') || '').trim() } });
        form.reset();
        showMsg(msg, 'Игровой профиль подтверждён. Установите постоянный пароль.', true);
        if (window.CM6?.refresh) await window.CM6.refresh({ silent: true }).catch(() => {});
        const body = document.getElementById('cm-gid-body');
        if (body) await loadAndRender(body);
      } else if (kind === 'password-request') {
        const res = await api('/api/v7/account/game-password-request', { method: 'POST', body: {} });
        showMsg(msg, res.message || 'Запрос отправлен администратору.', true);
        if (btn) { btn.textContent = 'Запрос уже отправлен'; btn.disabled = true; }
      } else if (kind === 'rename') {
        const res = await api('/api/v7/account/game-rename', {
          method: 'POST',
          body: { newMcName: String(fd.get('newMcName') || '').trim(), sitePassword: String(fd.get('sitePassword') || '') },
        });
        showMsg(msg, `Ник изменён: ${res.oldName} → ${res.mcName}. Данные и файлы игрока перенесены.`, true);
        if (window.CM6?.refresh) await window.CM6.refresh({ silent: true }).catch(() => {});
        const body = document.getElementById('cm-gid-body');
        if (body) setTimeout(() => loadAndRender(body), 1600);
      }
    } catch (e) {
      showMsg(msg, e.message || 'Не удалось выполнить операцию.', false);
    } finally {
      if (btn && btn.isConnected && !(kind === 'password-request' && btn.textContent === 'Запрос уже отправлен')) btn.disabled = false;
    }
  });

  function boot() {
    mountIfLinkPage();
    window.addEventListener('hashchange', () => {
      removePanelIfNotLink();
      setTimeout(mountIfLinkPage, 120);
    });
    const mo = new MutationObserver(() => {
      if (removePanelIfNotLink()) return;
      if (!document.getElementById('cm-game-identity-panel')) {
        mountIfLinkPage();
      }
    });
    if (document.body) mo.observe(document.body, { childList: true, subtree: true });
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
