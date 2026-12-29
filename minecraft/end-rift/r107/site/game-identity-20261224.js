/* CopiMine — Minecraft nick, game /login password sync, and safe rename UI (#account/link) */
(function () {
  'use strict';

  const M = window.CM;
  if (!M) return;

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  async function api(url, opts = {}) {
    const method = (opts.method || 'GET').toUpperCase();
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (method !== 'GET' && method !== 'HEAD') {
      headers['Content-Type'] = 'application/json';
      let csrf = window.CM6?.csrf || window.CMCsrf?.get?.() || '';
      if (!csrf && window.CMCsrf?.refresh) csrf = await window.CMCsrf.refresh();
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

  async function loadAndRender(host) {
    host.innerHTML = '<p class="hint">Загружаем данные игрового аккаунта…</p>';
    let info;
    try {
      info = await api('/api/v7/account/game-identity');
    } catch (e) {
      host.innerHTML = `<p class="cm-gid-msg is-err">${esc(e.message)}</p>`;
      return;
    }

    if (!info.linked) {
      host.innerHTML = `
        <div class="cm-gid-grid">
          <section class="cm-gid-card">
            <h3>Указать ник Minecraft</h3>
            <p class="hint">Логин и пароль от сайта останутся прежними. Ник добавится в белый список, а указанный ниже пароль будет использоваться для команды <code>/login</code> в игре.</p>
            <form data-cm-gid-form="link" class="cm-gid-form">
              <label class="field">Ник в игре
                <input name="mcName" required minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}" placeholder="Steve_123" autocomplete="off" spellcheck="false">
              </label>
              <label class="field">Пароль для входа в игре (/login)
                <input name="gamePassword" type="password" required minlength="8" maxlength="64" placeholder="Минимум 8 символов" autocomplete="new-password">
              </label>
              <button type="submit" class="btn primary">Сохранить ник</button>
              <div class="cm-gid-msg" data-cm-gid-msg></div>
            </form>
          </section>
        </div>`;
      return;
    }

    const nextRen = info.nextRenameAt ? new Date(info.nextRenameAt).toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }) : '';
    host.innerHTML = `
      <div class="cm-gid-status">
        <div><span>Игровой ник</span><strong>${esc(info.mcName)}</strong></div>
        <div><span>Аутентификация (/login)</span><strong>${info.authmeExists === true ? 'Зарегистрирован' : info.authmeExists === false ? 'Не задан пароль' : 'Пока не удалось проверить'}</strong></div>
        <div><span>Белый список</span><strong>${info.whitelisted === true ? 'В списке' : info.whitelisted === false ? 'Не найден' : 'Пока не удалось проверить'}</strong></div>
      </div>
      <div class="cm-gid-grid">
        <section class="cm-gid-card">
          <h3>Пароль от мода аутентификации (/login)</h3>
          <p class="hint">Меняет только пароль в игре. Логин и пароль сайта не меняются.</p>
          <form data-cm-gid-form="password" class="cm-gid-form">
            <label class="field">Текущий пароль от сайта
              <input name="sitePassword" type="password" required autocomplete="current-password">
            </label>
            <label class="field">Новый пароль в игре
              <input name="newGamePassword" type="password" required minlength="8" maxlength="64" placeholder="От 8 до 64 символов" autocomplete="new-password">
            </label>
            <button type="submit" class="btn primary">Сменить пароль в игре</button>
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

  function mountIfLinkPage() {
    if (!String(location.hash || '').startsWith('#account/link')) return;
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
        const res = await api('/api/v7/account/game-link', {
          method: 'POST',
          body: { mcName: String(fd.get('mcName') || '').trim(), gamePassword: String(fd.get('gamePassword') || '') },
        });
        showMsg(msg, `Ник ${res.mcName} привязан и добавлен в файл белого списка. Чтобы войти сразу, админу нужен /whitelist reload.`, true);
        if (window.CM6?.refresh) await window.CM6.refresh({ silent: true }).catch(() => {});
        const body = document.getElementById('cm-gid-body');
        if (body) setTimeout(() => loadAndRender(body), 1200);
      } else if (kind === 'password') {
        const res = await api('/api/v7/account/game-password', {
          method: 'POST',
          body: { sitePassword: String(fd.get('sitePassword') || ''), newGamePassword: String(fd.get('newGamePassword') || '') },
        });
        form.reset();
        showMsg(msg, `Пароль для /login обновлён (${res.mcName}). Действует сразу при следующем входе в игру.`, true);
        const body = document.getElementById('cm-gid-body');
        if (body) setTimeout(() => loadAndRender(body), 1200);
      } else if (kind === 'rename') {
        const res = await api('/api/v7/account/game-rename', {
          method: 'POST',
          body: { newMcName: String(fd.get('newMcName') || '').trim(), sitePassword: String(fd.get('sitePassword') || '') },
        });
        showMsg(msg, `Ник изменён: ${res.oldName} → ${res.mcName}. Данные и файлы игрока перенесены. Для обновления белого списка на запущенном сервере нужен /whitelist reload.`, true);
        if (window.CM6?.refresh) await window.CM6.refresh({ silent: true }).catch(() => {});
        const body = document.getElementById('cm-gid-body');
        if (body) setTimeout(() => loadAndRender(body), 1600);
      }
    } catch (e) {
      showMsg(msg, e.message || 'Не удалось выполнить операцию.', false);
    } finally {
      if (btn) btn.disabled = false;
    }
  });

  function boot() {
    mountIfLinkPage();
    window.addEventListener('hashchange', () => setTimeout(mountIfLinkPage, 120));
    const mo = new MutationObserver(() => {
      if (String(location.hash || '').startsWith('#account/link') && !document.getElementById('cm-game-identity-panel')) {
        mountIfLinkPage();
      }
    });
    if (document.body) mo.observe(document.body, { childList: true, subtree: true });
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
