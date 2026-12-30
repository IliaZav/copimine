/* CopiMine R106 Opt-In Auto-Ban Appeals & Admin Review UI (native <dialog> + accessible form) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const STATUS_RU = { pending: 'На рассмотрении', approved: 'Одобрена на игровом сервере', rejected: 'Отклонена' };

  async function ensureCsrf() {
    let tok = window.CM6?.csrf || window.CM6?.session?.csrf || window.CM?.csrf || '';
    if (!tok) {
      const s = await fetch('/api/v6/session', { credentials: 'same-origin' }).then(r => r.json()).catch(() => ({}));
      tok = s.csrf || '';
    }
    return tok;
  }

  async function apiJson(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (opts.method && opts.method !== 'GET') {
      headers['Content-Type'] = 'application/json';
      headers['X-CSRF-Token'] = await ensureCsrf();
    }
    const r = await fetch(url, { credentials: 'same-origin', ...opts, headers });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error(d?.error?.message || d?.detail?.message || d?.message || `HTTP ${r.status}`);
    return d;
  }

  function enableLightDismissFallback(dialog) {
    if ('closedBy' in HTMLDialogElement.prototype) return;
    const outside = (e) => {
      const r = dialog.getBoundingClientRect();
      return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
    };
    let downOut = false;
    dialog.addEventListener('pointerdown', (e) => { downOut = outside(e); });
    dialog.addEventListener('pointerup', (e) => { if (downOut && outside(e)) dialog.close(); });
  }

  function ensurePlayerDialog() {
    let dlg = document.getElementById('cm-ac-appeal-dialog');
    if (dlg) return dlg;

    dlg = document.createElement('dialog');
    dlg.id = 'cm-ac-appeal-dialog';
    dlg.className = 'cm-ac-dialog';
    dlg.setAttribute('aria-labelledby', 'cm-ac-title');
    dlg.setAttribute('closedby', 'any');
    dlg.innerHTML = `
      <div class="cm-ac-head">
        <h1 id="cm-ac-title">Апелляция автобана античита</h1>
        <button type="button" class="cm-ac-close" id="cm-ac-close-btn" aria-label="Закрыть окно">✕</button>
      </div>
      <div class="cm-ac-body">
        <p class="cm-ac-lead">
          Если система античита CopiMine заблокировала вас автоматически и вы считаете срабатывание ошибочным,
          вы можете отправить заявку на ручную проверку администрацией.
        </p>
        <form id="cm-ac-appeal-form" method="post" novalidate>
          <div class="cm-ac-field">
            <label for="cm-ac-code">Код апелляции <span aria-hidden="true">*</span></label>
            <input id="cm-ac-code" name="appealCode" type="text" required
                   pattern="CM-AC-[A-Za-z0-9]{6}" maxlength="12"
                   placeholder="CM-AC-XXXXXX" autocomplete="off"
                   autocorrect="off" autocapitalize="none" spellcheck="false"
                   aria-describedby="cm-ac-code-hint" autofocus>
            <span id="cm-ac-code-hint" class="cm-ac-hint">Код указан на экране блокировки при входе на сервер (формат CM-AC-XXXXXX).</span>
          </div>

          <div class="cm-ac-field" style="margin-top:12px">
            <label for="cm-ac-comment">Что происходило в момент блокировки? <span aria-hidden="true">*</span></label>
            <textarea id="cm-ac-comment" name="comment" rows="4" required minlength="10" maxlength="2000"
                      placeholder="Что происходило в игре и почему, по-вашему, блокировка ошибочна?"
                      aria-describedby="cm-ac-comment-hint"></textarea>
            <span id="cm-ac-comment-hint" class="cm-ac-hint">От 10 до 2000 символов.</span>
          </div>

          <p class="cm-ac-hint" style="margin-top:12px;color:#b8c6d9">Базовая серверная сводка (причина срабатывания, время, мир и координаты) прикладывается автоматически — она нужна администратору, чтобы проверить инцидент.</p>
          <div class="cm-ac-consent" style="margin-top:12px">
            <input type="checkbox" id="cm-ac-consent" name="consentTransferData">
            <label for="cm-ac-consent"><strong>Прикрепить технический отчёт запуска (рекомендуем — так мы быстрее разберёмся)</strong><br><span style="color:#a9b8cc;font-weight:400">Все данные хранятся локально и передаются только по вашему желанию — можно отправить апелляцию и без галочки. Если прикрепите отчёт (версия лаунчера, список игровых модов и 60-секундный серверный лог движения перед баном), мы сможем точнее проверить ситуацию, убедиться в ложном срабатывании и быстрее снять блокировку. Личные файлы, экран, голос и сторонние программы не собираются и никогда не передаются.</span></label>
          </div>
          <fieldset id="cm-ac-extra" hidden disabled>
            <legend>Данные игрока (необязательно)</legend>
            <label for="cm-ac-version">Версия лаунчера</label><input id="cm-ac-version" maxlength="40" autocomplete="off">
            <label for="cm-ac-modids">ID модов через запятую</label><textarea id="cm-ac-modids" maxlength="8192" rows="2"></textarea>
            <small>Введите только то, что хотите приложить. Мы не сканируем компьютер.</small>
          </fieldset>
          <div id="cm-ac-status" class="cm-ac-status" role="status" aria-live="polite" style="margin-top:10px"></div>

          <div class="cm-ac-actions">
            <button type="button" class="cm-ac-btn" id="cm-ac-cancel-btn">Отмена</button>
            <button type="submit" class="cm-ac-btn primary" id="cm-ac-submit-btn">Отправить апелляцию</button>
          </div>
        </form>
        <div class="cm-ac-list" id="cm-ac-mine-list" aria-live="polite"></div>
      </div>
    `;
    document.body.appendChild(dlg);
    enableLightDismissFallback(dlg);

    dlg.querySelector('#cm-ac-close-btn').addEventListener('click', () => dlg.close());
    dlg.querySelector('#cm-ac-cancel-btn').addEventListener('click', () => dlg.close());
    dlg.addEventListener('close', () => { dlg.returnValue = ''; });

    const form = dlg.querySelector('#cm-ac-appeal-form');
    const codeInput = dlg.querySelector('#cm-ac-code');
    const commentInput = dlg.querySelector('#cm-ac-comment');
    const consentInput = dlg.querySelector('#cm-ac-consent');
    const extras=dlg.querySelector('#cm-ac-extra');
    consentInput.addEventListener('change',()=>{ extras.disabled=!consentInput.checked; extras.hidden=extras.disabled; });
    const statusEl = dlg.querySelector('#cm-ac-status');
    const submitBtn = dlg.querySelector('#cm-ac-submit-btn');

    [codeInput, commentInput, consentInput].forEach((el) => {
      el.addEventListener('input', () => {
        el.removeAttribute('aria-invalid');
        statusEl.textContent = '';
        statusEl.className = 'cm-ac-status';
      });
    });

    form.addEventListener('submit', async (ev) => {
      ev.preventDefault();
      statusEl.textContent = '';
      statusEl.className = 'cm-ac-status';

      const code = codeInput.value.trim().toUpperCase();
      const comment = commentInput.value.trim();
      const consent = consentInput.checked;

      if (!/^CM-AC-[A-Z0-9]{6}$/.test(code)) {
        codeInput.setAttribute('aria-invalid', 'true');
        statusEl.textContent = 'Введите корректный код апелляции формата CM-AC-XXXXXX.';
        statusEl.className = 'cm-ac-status is-err';
        codeInput.focus();
        return;
      }
      if (comment.length < 10) {
        commentInput.setAttribute('aria-invalid', 'true');
        statusEl.textContent = 'Пожалуйста, опишите ситуацию подробнее (не менее 10 символов).';
        statusEl.className = 'cm-ac-status is-err';
        commentInput.focus();
        return;
      }
      submitBtn.disabled = true;
      try {
        await apiJson('/api/v6/support/anticheat/appeals', {
          method: 'POST',
          body: JSON.stringify({
            appealCode: code,
            comment,
            consentTransferData: consent,
            ...(consent?{diagnostics:{launcherVersion:dlg.querySelector('#cm-ac-version').value.trim(),modIds:dlg.querySelector('#cm-ac-modids').value.split(/[,;\s]+/).filter(Boolean)}}:{}),
          }),
        });
        statusEl.textContent = `Апелляция ${code} отправлена. ${consent ? "Вы разрешили приложить доступную игровую диагностику." : "Без дополнительной диагностики."}`;
        statusEl.className = 'cm-ac-status is-ok';
        form.reset(); extras.disabled=true; extras.hidden=true;
        loadMyAppeals();
      } catch (err) {
        statusEl.textContent = err.message || 'Не удалось отправить апелляцию.';
        statusEl.className = 'cm-ac-status is-err';
      } finally {
        submitBtn.disabled = false;
      }
    });

    return dlg;
  }

  async function loadMyAppeals() {
    const box = document.getElementById('cm-ac-mine-list');
    if (!box) return;
    try {
      const d = await apiJson('/api/v6/support/anticheat/appeals/mine');
      const items = d.items || [];
      if (!items.length) {
        box.innerHTML = '';
        return;
      }
      box.innerHTML = '<strong style="font-size:0.9rem">Мои апелляции</strong>' + items.map((it) => `
        <div class="cm-ac-row">
          <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
            <strong>${esc(it.appealCode)}</strong>
            <span class="cm-ac-badge ${esc(it.status)}">${esc(STATUS_RU[it.status] || it.status)}</span>
          </div>
          <div style="color:#9eb0c7;margin-top:4px">${esc(it.banReason || it.ruleCode)}</div>
          ${it.adminNote ? `<div style="color:#d6e4f5;margin-top:4px">Ответ админа: ${esc(it.adminNote)}</div>` : ''}
        </div>
      `).join('');
    } catch {
      box.innerHTML = '';
    }
  }

  function openPlayerAppealDialog(prefillCode) {
    const dlg = ensurePlayerDialog();
    if (prefillCode) {
      const inp = dlg.querySelector('#cm-ac-code');
      if (inp) inp.value = String(prefillCode).toUpperCase();
    }
    if (!dlg.open) dlg.showModal();
    loadMyAppeals();
  }

  function mountFooterAppealLink() {
    const ft = document.querySelector('footer');
    if (!ft || document.getElementById('cm-ac-open-link')) return;
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.id = 'cm-ac-open-link';
    btn.className = 'cm-ac-btn';
    btn.style.cssText = 'margin:8px 0;min-height:34px;padding:6px 12px;font-size:0.82rem';
    btn.textContent = 'Апелляция автобана';
    btn.addEventListener('click', () => openPlayerAppealDialog(''));
    ft.appendChild(btn);
  }

  async function renderAdminAppealsSection() {
    if (!window.CM6?.canAdmin?.()) return;
    if (!/^#admin\/(moderation|launcher|requests)/.test(location.hash || '')) return;
    const host = document.querySelector('.v71-admin-surface');
    if (!host || host.querySelector('#cm-ac-admin-box')) return;

    const box = document.createElement('section');
    box.id = 'cm-ac-admin-box';
    box.className = 'cm-ac-admin-box';
    box.innerHTML = `
      <div style="display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap">
        <h3 style="margin:0;font-size:1rem">Апелляции автобанов античита (R106)</h3>
        <button type="button" class="cm-ac-btn" id="cm-ac-admin-refresh" style="min-height:36px;padding:6px 12px">Обновить</button>
      </div>
      <div id="cm-ac-admin-list" style="margin-top:12px;display:flex;flex-direction:column;gap:8px">Загрузка…</div>
    `;
    host.appendChild(box);

    const refresh = async () => {
      const list = box.querySelector('#cm-ac-admin-list');
      try {
        const d = await apiJson('/api/v6/admin/anticheat/appeals');
        const items = d.items || [];
        if (!items.length) {
          list.innerHTML = '<div style="color:#8f9fb5;font-size:0.88rem">Апелляций пока нет.</div>';
          return;
        }
        list.innerHTML = items.map((it) => `
          <div class="cm-ac-row">
            <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
              <div>
                <strong>${esc(it.playerName)}</strong> · <code>${esc(it.appealCode)}</code>
                <span class="cm-ac-badge ${esc(it.status)}" style="margin-left:6px">${esc(STATUS_RU[it.status] || it.status)}</span>
              </div>
              <button type="button" class="cm-ac-btn" data-open-appeal="${esc(it.id)}" style="min-height:34px;padding:5px 10px;font-size:0.82rem">Открыть досье (${esc(it.timelinePoints)} точек)</button>
            </div>
            <div style="color:#b5c4d8;margin-top:4px">${esc(it.comment)}</div>
            <div style="color:#8f9fb5;font-size:0.8rem;margin-top:4px">Причина: ${esc(it.banReason || it.ruleCode)} · VL: ${esc(it.vlSummary || '—')}</div>
          </div>
        `).join('');
        list.querySelectorAll('[data-open-appeal]').forEach((btn) => {
          btn.addEventListener('click', () => openAdminDossier(btn.getAttribute('data-open-appeal'), refresh));
        });
      } catch (err) {
        list.innerHTML = `<div style="color:#ff8e8e">${esc(err.message)}</div>`;
      }
    };

    box.querySelector('#cm-ac-admin-refresh').addEventListener('click', refresh);
    refresh();
  }

  async function openAdminDossier(id, onUpdated) {
    try {
      const d = await apiJson(`/api/v6/admin/anticheat/appeals/${encodeURIComponent(id)}`);
      const it = d.item;
      const old = document.getElementById('cm-ac-admin-dossier-dlg');
      if (old) old.remove();
      const dlg = document.createElement('dialog');
      dlg.id = 'cm-ac-admin-dossier-dlg';
      dlg.className = 'cm-ac-dialog';
      dlg.setAttribute('aria-labelledby', 'cm-ac-adm-title');
      dlg.setAttribute('closedby', 'any');
      dlg.innerHTML = `
        <div class="cm-ac-head">
          <h1 id="cm-ac-adm-title">Досье ${esc(it.appealCode)} · ${esc(it.playerName)}</h1>
          <button type="button" class="cm-ac-close" id="cm-ac-adm-x" aria-label="Закрыть">✕</button>
        </div>
        <div class="cm-ac-body">
          <div><strong>Комментарий игрока:</strong> ${esc(it.comment)}</div>
          <div><strong>Дополнительная игровая диагностика:</strong> ${it.consentTransferData ? 'Да (подтверждено игроком)' : 'Нет'}</div>
          <div><strong>Серверная запись и доступные приложения:</strong></div>
          <pre class="cm-ac-pre">${esc(JSON.stringify(it.dossier || {}, null, 2))}</pre>
          <div class="cm-ac-field">
            <label for="cm-ac-adm-note">Комментарий администратора</label>
            <input type="text" id="cm-ac-adm-note" value="${esc(it.adminNote || '')}" placeholder="Например: ложное срабатывание / подтверждён чит">
          </div>
          <div id="cm-ac-adm-st" class="cm-ac-status" role="status" aria-live="polite"></div>
          <div class="cm-ac-actions">
            <button type="button" class="cm-ac-btn danger" id="cm-ac-reject">Отклонить</button>
            <button type="button" class="cm-ac-btn primary" id="cm-ac-approve">Одобрить и разбанить</button>
          </div>
        </div>
      `;
      document.body.appendChild(dlg);
      enableLightDismissFallback(dlg);
      dlg.querySelector('#cm-ac-adm-x').addEventListener('click', () => dlg.close());
      dlg.addEventListener('close', () => dlg.remove());

      const decide = async (decision) => {
        const st = dlg.querySelector('#cm-ac-adm-st');
        const note = dlg.querySelector('#cm-ac-adm-note').value.trim();
        try {
          await apiJson(`/api/v6/admin/anticheat/appeals/${encodeURIComponent(id)}/decision`, {
            method: 'POST',
            body: JSON.stringify({ decision, note }),
          });
          st.textContent = decision === 'approved' ? 'Апелляция одобрена, игрок разбанен на сервере.' : 'Апелляция отклонена.';
          st.className = 'cm-ac-status is-ok';
          if (onUpdated) onUpdated();
        } catch (err) {
          st.textContent = err.message;
          st.className = 'cm-ac-status is-err';
        }
      };
      dlg.querySelector('#cm-ac-approve').addEventListener('click', () => decide('approved'));
      dlg.querySelector('#cm-ac-reject').addEventListener('click', () => decide('rejected'));
      dlg.showModal();
    } catch (err) {
      alert(err.message);
    }
  }

  async function renderAdminLiveAntiCheatSection() {
    if (!window.CM6?.canAdmin?.()) return;
    if (!/^#admin(?:$|\/(?:overview|moderation|launcher|requests|server))/.test(location.hash || '')) return;
    const host = document.querySelector('.v71-admin-surface');
    if (!host || host.querySelector('#cm-ac-live-box')) return;

    const box = document.createElement('section');
    box.id = 'cm-ac-live-box';
    box.className = 'cm-ac-admin-box';
    box.innerHTML = `
      <div style="display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap">
        <div>
          <h3 style="margin:0;font-size:1rem">Лайв-античит сервера (R124)</h3>
          <div style="font-size:0.8rem;color:#8fa3b8;margin-top:2px">Аттестация лаунчера · Периодический пульс · Поведенческий страж · GrimAC · AntiXray</div>
        </div>
        <button type="button" class="cm-ac-btn" id="cm-ac-live-refresh" style="min-height:36px;padding:6px 12px">Обновить</button>
      </div>
      <div id="cm-ac-live-body" style="margin-top:10px;font-size:0.86rem;color:#9eb0c7">Загрузка состояния…</div>
    `;
    host.appendChild(box);

    const TIER_RU = { CLEAN: 'Чисто', WATCH: 'Наблюдение', ELEVATED: 'Повышенный риск', CRITICAL: 'Критический риск' };

    const refresh = async () => {
      const body = box.querySelector('#cm-ac-live-body');
      try {
        const d = await apiJson('/api/v6/admin/anticheat/live');
        const srv = d.server || {};
        const players = srv.players || [];
        const incidents = srv.recentIncidents || [];
        const grim = srv.grim || {};
        const onlineBadge = srv.online
          ? `<span class="cm-ac-risk CLEAN">Сервер активен · ${esc(srv.engineVersion || 'R124')}</span>`
          : `<span class="cm-ac-risk CRITICAL">Мост античита недоступен</span>`;

        const statsHtml = `
          <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center">${onlineBadge}
            ${srv.online ? `<span class="cm-ac-risk ${grim.available ? 'CLEAN' : 'WATCH'}">GrimAC: ${grim.available ? `${Number(grim.recent5mCount || 0)} флагов / 5м` : 'ожидание'}</span>` : ''}
            <span class="cm-ac-risk ${d.pendingAppeals ? 'WATCH' : 'CLEAN'}">Апелляции: ${Number(d.pendingAppeals || 0)}</span>
          </div>
          <div class="cm-ac-live-grid">
            <div class="cm-ac-live-stat"><small>Онлайн / Аттестация</small><strong>${Number(srv.attestedCount || 0)} / ${Number(srv.onlineCount || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Под наблюдением</small><strong>${Number(srv.watchlistActive || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Кики / Автобаны</small><strong>${Number(srv.totalKicks || 0)} / ${Number(srv.totalBans || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Перепроверок (Live)</small><strong>${Number(srv.totalRechecks || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Отчёты лаунчера (24ч)</small><strong>${Number(d.launcherFlags24h || 0)}</strong></div>
          </div>`;

        const rosterHtml = players.length
          ? `<div style="margin-top:12px"><strong style="font-size:0.86rem;color:#dce7f5">Игроки в сети и уровень риска</strong>
              <div style="display:flex;flex-direction:column;gap:6px;margin-top:6px">${players.map(p => `
                <div class="cm-ac-row">
                  <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
                    <div>
                      <strong>${esc(p.name)}</strong>
                      <span class="cm-ac-risk ${esc(p.riskTier || 'CLEAN')}" style="margin-left:6px">${esc(TIER_RU[p.riskTier] || p.riskTier)} · ${Number(p.riskScore || 0)}/100</span>
                      ${p.supreme ? '<span class="cm-ac-badge approved" style="margin-left:4px">SUPREME</span>' : ''}
                      ${p.watchlist ? '<span class="cm-ac-badge pending" style="margin-left:4px">WATCHLIST</span>' : ''}
                    </div>
                    <div style="display:flex;gap:6px;flex-wrap:wrap">
                      <button type="button" class="cm-ac-btn" data-cm-ac-recheck="${esc(p.uuid)}" style="min-height:32px;padding:4px 10px;font-size:0.78rem">Перепроверить</button>
                      <a class="cm-ac-btn" href="#admin/players?player=${encodeURIComponent(p.name)}" style="min-height:32px;padding:4px 10px;font-size:0.78rem;text-decoration:none;display:inline-flex;align-items:center">Досье</a>
                    </div>
                  </div>
                  <div style="color:#95a8bf;font-size:0.79rem;margin-top:4px">
                    Лаунчер: ${esc(p.launcherVersion || '—')} · Модов: ${Number(p.modCount || 0)} · Пульс: ${p.heartbeatAgeSec >= 0 ? `${Number(p.heartbeatAgeSec)}с назад` : '—'} · Пинг: ${Number(p.pingMs || 0)} мс · Grim 5м: ${Number(p.grimRecent5m || 0)}
                  </div>
                  <div style="color:#8597ad;font-size:0.77rem;margin-top:2px">
                    VL: <code>${esc(p.vl || 'none')}</code> · Исключения: <code>${esc(p.exemptions || 'none')}</code>
                  </div>
                </div>`).join('')}
              </div></div>`
          : `<div style="margin-top:10px;color:#8f9fb5">Сейчас на сервере нет игроков. Защита работает в режиме ожидания 24/7.</div>`;

        const incHtml = incidents.length
          ? `<details style="margin-top:10px"><summary style="cursor:pointer;color:#dce7f5;font-weight:600">Последние события античита (${incidents.length})</summary>
              <pre class="cm-ac-pre" style="margin-top:6px">${esc(incidents.slice(-20).reverse().join('\n'))}</pre></details>`
          : '';

        body.innerHTML = statsHtml + rosterHtml + incHtml;
        body.querySelectorAll('[data-cm-ac-recheck]').forEach(btn => {
          btn.addEventListener('click', async () => {
            const uuid = btn.getAttribute('data-cm-ac-recheck');
            btn.disabled = true;
            btn.textContent = 'Отправляем…';
            try {
              await apiJson('/api/v6/admin/anticheat/recheck', { method: 'POST', body: JSON.stringify({ uuid }) });
              btn.textContent = 'Запрос отправлен ✓';
              setTimeout(refresh, 2500);
            } catch (err) {
              btn.textContent = 'Ошибка';
              if (window.CM?.toast) window.CM.toast(err.message, true);
              setTimeout(() => { if (btn.isConnected) { btn.disabled = false; btn.textContent = 'Перепроверить'; } }, 2000);
            }
          });
        });
      } catch (err) {
        body.innerHTML = `<div style="color:#ff8e8e">${esc(err.message)}</div>`;
      }
    };

    box.querySelector('#cm-ac-live-refresh').addEventListener('click', refresh);
    refresh();
  }

  function tickUi() {
    mountFooterAppealLink();
    renderAdminLiveAntiCheatSection();
    renderAdminAppealsSection();
    if (/^#appeal(?:\?code=([A-Za-z0-9-]+))?/i.test(location.hash || '')) {
      const m = location.hash.match(/code=(CM-AC-[A-Za-z0-9]{6})/i);
      openPlayerAppealDialog(m ? m[1] : '');
    }
  }

  let acDebT = 0;
  function scheduleAcUi() {
    if (acDebT) return;
    acDebT = setTimeout(() => { acDebT = 0; tickUi(); }, 160);
  }

  window.CMAppeals = { open: openPlayerAppealDialog };
  window.addEventListener('hashchange', () => setTimeout(tickUi, 140));
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      setTimeout(tickUi, 300);
      new MutationObserver(scheduleAcUi).observe(document.body, { childList: true, subtree: true });
    }, { once: true });
  } else {
    setTimeout(tickUi, 300);
    new MutationObserver(scheduleAcUi).observe(document.body, { childList: true, subtree: true });
  }
  setTimeout(tickUi, 1200);
})();
