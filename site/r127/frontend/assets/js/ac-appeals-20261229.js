/* CopiMine R126 Anti-Cheat Live Radar, Tray Security Feed & Ban Appeals Command Center */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const STATUS_RU = { pending: 'На рассмотрении', approved: 'Одобрена · разбанен', rejected: 'Отклонена' };
  const TIER_RU = { CLEAN: 'Чисто', WATCH: 'Наблюдение', ELEVATED: 'Повышенный риск', CRITICAL: 'Критический риск' };
  const STAGE_RU = { runtime: 'Трей (в игре)', prelaunch: 'Запуск', unknown: 'Событие' };

  const QUICK_NOTES = [
    ['Ложное (лаги / механика)', 'Ложное срабатывание (лаги или игровая механика). Блокировка снята.'],
    ['Чистая сборка', 'Сборка и логи проверены, нарушений не обнаружено. Блокировка снята.'],
    ['Чит по логам', 'Использование сторонних читов подтверждено серверной телеметрией. Апелляция отклонена.'],
    ['Инжектор / мод', 'Подтверждено внедрение запрещённого ПО или модификации во время игры. Апелляция отклонена.'],
  ];

  function fmtTs(ms) {
    const n = Number(ms || 0);
    if (!n) return '—';
    try {
      return new Intl.DateTimeFormat('ru-RU', {
        day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
      }).format(new Date(n));
    } catch {
      return String(ms);
    }
  }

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

  /* ===== 1. Player Appeal Dialog (#appeal & #appeal?code=CM-AC-XXXXXX) ===== */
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
          Если античит CopiMine ограничил доступ автоматически и вы считаете это ошибкой,
          отправьте заявку — администратор вручную перепроверит логи и снимет блокировку.
        </p>
        <form id="cm-ac-appeal-form" method="post" novalidate>
          <div class="cm-ac-field">
            <label for="cm-ac-code">Код апелляции <span aria-hidden="true">*</span></label>
            <input id="cm-ac-code" name="appealCode" type="text" required
                   pattern="CM-AC-[A-Za-z0-9]{6}" maxlength="12"
                   placeholder="CM-AC-XXXXXX" autocomplete="off"
                   autocorrect="off" autocapitalize="none" spellcheck="false"
                   aria-describedby="cm-ac-code-hint" autofocus>
            <span id="cm-ac-code-hint" class="cm-ac-hint">Код указан на экране блокировки в Minecraft и в уведомлении лаунчера (формат CM-AC-XXXXXX).</span>
          </div>

          <div class="cm-ac-field" style="margin-top:12px">
            <label for="cm-ac-comment">Что происходило в момент блокировки? <span aria-hidden="true">*</span></label>
            <textarea id="cm-ac-comment" name="comment" rows="4" required minlength="10" maxlength="2000"
                      placeholder="Опишите, что происходило в игре: лаги, кастомный предмет, бой с боссом или что-то ещё."
                      aria-describedby="cm-ac-comment-hint"></textarea>
            <span id="cm-ac-comment-hint" class="cm-ac-hint">От 10 до 2000 символов.</span>
          </div>

          <p class="cm-ac-hint" style="margin-top:12px;color:#b8c6d9">
            Базовая серверная сводка (причина срабатывания, время, мир, координаты и серверные флаги) прикладывается автоматически — без неё невозможно проверить инцидент.
          </p>
          <div class="cm-ac-consent" style="margin-top:10px">
            <input type="checkbox" id="cm-ac-consent" name="consentTransferData">
            <label for="cm-ac-consent">
              <strong>Прикрепить техническую диагностику (рекомендуем — так мы разберёмся быстрее)</strong><br>
              <span style="color:#a9b8cc;font-weight:400">
                Все диагностические данные хранятся локально и передаются только по вашему желанию — заявку можно отправить и без галочки.
                Если вы разрешите прикрепить версию лаунчера, список игровых модов и 60-секундную серверную хронологию движения перед баном,
                администратор сразу увидит полную картину, убедится в ложном срабатывании и быстрее вернёт доступ.
                Личные файлы, экран, голос и сторонние программы не собираются.
              </span>
            </label>
          </div>
          <fieldset id="cm-ac-extra" class="cm-ac-fieldset" hidden disabled>
            <legend>Дополнить вручную (необязательно)</legend>
            <div class="cm-ac-field">
              <label for="cm-ac-version">Версия лаунчера</label>
              <input id="cm-ac-version" type="text" maxlength="40" placeholder="Например: 2.0.22" autocomplete="off">
            </div>
            <div class="cm-ac-field" style="margin-top:8px">
              <label for="cm-ac-modids">ID установленных модов (через запятую)</label>
              <textarea id="cm-ac-modids" maxlength="8192" rows="2" placeholder="sodium, iris, lithium"></textarea>
            </div>
            <small class="cm-ac-hint">Укажите только то, что хотите приложить. Компьютер не сканируется.</small>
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
    const extras = dlg.querySelector('#cm-ac-extra');
    consentInput.addEventListener('change', () => {
      extras.disabled = !consentInput.checked;
      extras.hidden = extras.disabled;
    });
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
            ...(consent ? {
              diagnostics: {
                launcherVersion: dlg.querySelector('#cm-ac-version').value.trim(),
                modIds: dlg.querySelector('#cm-ac-modids').value.split(/[,;\s]+/).filter(Boolean),
              },
            } : {}),
          }),
        });
        statusEl.textContent = `Апелляция ${code} принята. ${consent ? 'Диагностика прикреплена по вашему согласию.' : 'Отправлена базовая серверная сводка.'}`;
        statusEl.className = 'cm-ac-status is-ok';
        form.reset();
        extras.disabled = true;
        extras.hidden = true;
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
            <div><strong>${esc(it.appealCode)}</strong> <span style="color:#7e93ad;font-size:0.78rem">${esc(fmtTs(it.createdAt))}</span></div>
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

  /* ===== 2. Admin Appeals Queue & Structured Dossier Modal ===== */
  async function renderAdminAppealsSection() {
    if (!window.CM6?.canAdmin?.()) return;
    if (!/^#admin\/(moderation|launcher|requests)/.test(location.hash || '')) return;
    const host = document.querySelector('.v71-admin-surface');
    if (!host || host.querySelector('#cm-ac-admin-box')) return;

    const box = document.createElement('section');
    box.id = 'cm-ac-admin-box';
    box.className = 'cm-ac-admin-box';
    box.innerHTML = `
      <div class="cm-ac-sec-head">
        <div>
          <h3 style="margin:0;font-size:1rem">Апелляции автобанов античита</h3>
          <div class="cm-ac-sec-sub">Разбор серверных и треевых блокировок · Единый разбан в игре и лаунчере</div>
        </div>
        <button type="button" class="cm-ac-btn cm-ac-btn-sm" id="cm-ac-admin-refresh">Обновить</button>
      </div>
      <div class="cm-ac-toolbar">
        <div class="cm-ac-filter-pills" id="cm-ac-filter-pills" role="group" aria-label="Фильтр апелляций">
          <button type="button" class="cm-ac-pill active" data-st="pending">На рассмотрении <span data-cnt="pending">0</span></button>
          <button type="button" class="cm-ac-pill" data-st="all">Все <span data-cnt="all">0</span></button>
          <button type="button" class="cm-ac-pill" data-st="approved">Одобренные <span data-cnt="approved">0</span></button>
          <button type="button" class="cm-ac-pill" data-st="rejected">Отклонённые <span data-cnt="rejected">0</span></button>
        </div>
        <input type="search" id="cm-ac-appeal-search" class="cm-ac-search" placeholder="Поиск по нику, коду CM-AC или причине…">
      </div>
      <div id="cm-ac-admin-list" style="margin-top:12px;display:flex;flex-direction:column;gap:8px">Загрузка…</div>
    `;
    host.appendChild(box);

    let allItems = [];
    let filterSt = 'pending';
    let query = '';

    const draw = () => {
      const counts = { all: allItems.length, pending: 0, approved: 0, rejected: 0 };
      for (const it of allItems) {
        if (counts[it.status] !== undefined) counts[it.status]++;
      }
      box.querySelectorAll('[data-cnt]').forEach(el => {
        el.textContent = String(counts[el.getAttribute('data-cnt')] || 0);
      });
      // If pending is empty on first load and there are historical appeals, show all cleanly only if user didn't filter
      const q = query.trim().toLowerCase();
      const visible = allItems.filter(it => {
        if (filterSt !== 'all' && it.status !== filterSt) return false;
        if (!q) return true;
        return [it.playerName, it.appealCode, it.banReason, it.ruleCode, it.comment, it.adminNote]
          .some(v => String(v || '').toLowerCase().includes(q));
      });
      const list = box.querySelector('#cm-ac-admin-list');
      if (!visible.length) {
        list.innerHTML = `<div style="color:#8f9fb5;font-size:0.88rem">${allItems.length ? 'По выбранному фильтру апелляций нет.' : 'Апелляций пока нет.'}</div>`;
        return;
      }
      list.innerHTML = visible.map((it) => {
        const srcLabel = it.source === 'launcher_tray' ? 'Трей лаунчера' : 'Игровой сервер';
        const srcClass = it.source === 'launcher_tray' ? 'is-tray' : 'is-srv';
        const consentBadge = it.consentTransferData
          ? `<span class="cm-ac-chip is-consent">С диагностикой · ${Number(it.timelinePoints || 0)} тчк · ${Number(it.reportedModsCount || 0)} мод.</span>`
          : `<span class="cm-ac-chip">Базовая сводка</span>`;
        return `
          <div class="cm-ac-row">
            <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
              <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap">
                <strong>${esc(it.playerName || '—')}</strong>
                <code>${esc(it.appealCode)}</code>
                <span class="cm-ac-badge ${esc(it.status)}">${esc(STATUS_RU[it.status] || it.status)}</span>
                <span class="cm-ac-chip ${srcClass}">${esc(srcLabel)}</span>
                ${consentBadge}
              </div>
              <button type="button" class="cm-ac-btn cm-ac-btn-sm ${it.status === 'pending' ? 'primary' : ''}" data-open-appeal="${esc(it.id)}">
                ${it.status === 'pending' ? 'Рассмотреть досье' : 'Открыть досье'}
              </button>
            </div>
            <div style="color:#dbe6f5;margin-top:6px">${esc(it.comment)}</div>
            <div style="color:#8f9fb5;font-size:0.8rem;margin-top:5px;display:flex;gap:12px;flex-wrap:wrap">
              <span>Причина: <strong>${esc(it.banReason || it.ruleCode || '—')}</strong></span>
              <span>VL: <code>${esc(it.vlSummary || 'none')}</code></span>
              <span>Grim 5м: <strong>${Number(it.grimRecent5m || 0)}</strong></span>
              <span>Создано: ${esc(fmtTs(it.createdAt))}</span>
            </div>
            ${it.adminNote ? `<div style="color:#a9c5e8;font-size:0.8rem;margin-top:4px">Решение (${esc(it.adminActor || 'админ')}): ${esc(it.adminNote)}</div>` : ''}
          </div>
        `;
      }).join('');
      list.querySelectorAll('[data-open-appeal]').forEach((btn) => {
        btn.addEventListener('click', () => openAdminDossier(btn.getAttribute('data-open-appeal'), refresh));
      });
    };

    const refresh = async () => {
      const list = box.querySelector('#cm-ac-admin-list');
      try {
        const d = await apiJson('/api/v6/admin/anticheat/appeals');
        allItems = d.items || [];
        if (filterSt === 'pending' && allItems.length > 0 && !allItems.some(x => x.status === 'pending')) {
          filterSt = 'all';
          box.querySelectorAll('#cm-ac-filter-pills .cm-ac-pill').forEach(p => {
            p.classList.toggle('active', p.getAttribute('data-st') === 'all');
          });
        }
        draw();
      } catch (err) {
        list.innerHTML = `<div style="color:#ff8e8e">${esc(err.message)}</div>`;
      }
    };

    box.querySelector('#cm-ac-filter-pills').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-st]');
      if (!btn) return;
      filterSt = btn.getAttribute('data-st') || 'all';
      box.querySelectorAll('#cm-ac-filter-pills .cm-ac-pill').forEach(p => p.classList.toggle('active', p === btn));
      draw();
    });
    box.querySelector('#cm-ac-appeal-search').addEventListener('input', (e) => {
      query = e.target.value || '';
      draw();
    });
    box.querySelector('#cm-ac-admin-refresh').addEventListener('click', refresh);
    refresh();
  }

  function renderTimelineTable(timeline) {
    if (!Array.isArray(timeline) || !timeline.length) {
      return '<div class="cm-ac-hint">В досье нет точек 60-секундной хронологии.</div>';
    }
    const rows = timeline.slice(-60).map((pt) => {
      if (typeof pt === 'string') {
        return `<tr><td colspan="6"><code>${esc(pt)}</code></td></tr>`;
      }
      const tick = pt.tick ?? pt.t ?? '—';
      const pos = (pt.x != null && pt.y != null && pt.z != null)
        ? `${Number(pt.x).toFixed(1)}, ${Number(pt.y).toFixed(1)}, ${Number(pt.z).toFixed(1)}`
        : (pt.pos || '—');
      const spd = pt.speed != null ? Number(pt.speed).toFixed(2) : (pt.hSpeed != null ? Number(pt.hSpeed).toFixed(2) : '—');
      const air = pt.airTicks ?? pt.air ?? '—';
      const ping = pt.pingMs ?? pt.ping ?? '—';
      const tag = pt.event || pt.flag || pt.action || (pt.onGround === false ? 'в воздухе' : 'на земле');
      return `<tr>
        <td>${esc(tick)}</td>
        <td><code>${esc(pos)}</code></td>
        <td>${esc(spd)}</td>
        <td>${esc(air)}</td>
        <td>${esc(ping)}</td>
        <td>${esc(tag)}</td>
      </tr>`;
    }).join('');
    return `<div class="cm-ac-table-wrap">
      <table class="cm-ac-table">
        <thead><tr><th>Тик</th><th>Координаты</th><th>Скорость</th><th>Воздух</th><th>Пинг</th><th>Событие</th></tr></thead>
        <tbody>${rows}</tbody>
      </table>
    </div>`;
  }

  async function openAdminDossier(id, onUpdated) {
    try {
      const d = await apiJson(`/api/v6/admin/anticheat/appeals/${encodeURIComponent(id)}`);
      const it = d.item;
      const dos = it.dossier || {};
      const old = document.getElementById('cm-ac-admin-dossier-dlg');
      if (old) old.remove();

      const coords = (dos.posX != null && dos.posY != null && dos.posZ != null)
        ? `${Number(dos.posX).toFixed(1)}, ${Number(dos.posY).toFixed(1)}, ${Number(dos.posZ).toFixed(1)}`
        : '—';
      const srcLabel = dos.source === 'launcher_tray' ? 'Трей лаунчера (Live)' : 'Игровой сервер (Fabric)';
      const flags = Array.isArray(dos.recentFlags) ? dos.recentFlags : [];
      const mods = Array.isArray(dos.reportedMods) ? dos.reportedMods : [];
      const findings = Array.isArray(dos.reportedFindings) ? dos.reportedFindings : [];
      const playerProvided = dos.playerProvided || null;
      const timeline = Array.isArray(dos.behaviorTimeline60s) ? dos.behaviorTimeline60s : [];
      const isPending = it.status === 'pending';

      const dlg = document.createElement('dialog');
      dlg.id = 'cm-ac-admin-dossier-dlg';
      dlg.className = 'cm-ac-dialog cm-ac-dialog-wide';
      dlg.setAttribute('aria-labelledby', 'cm-ac-adm-title');
      dlg.setAttribute('closedby', 'any');
      dlg.innerHTML = `
        <div class="cm-ac-head">
          <div>
            <h1 id="cm-ac-adm-title">Досье ${esc(it.appealCode)} · ${esc(it.playerName)}</h1>
            <div style="font-size:0.8rem;color:#93a7c0;margin-top:2px">UUID: <code>${esc(it.playerUuid || '—')}</code> · <span class="cm-ac-badge ${esc(it.status)}">${esc(STATUS_RU[it.status] || it.status)}</span></div>
          </div>
          <button type="button" class="cm-ac-close" id="cm-ac-adm-x" aria-label="Закрыть">✕</button>
        </div>
        <div class="cm-ac-body">
          <div class="cm-ac-comment-card">
            <small>Комментарий игрока</small>
            <div>${esc(it.comment)}</div>
          </div>

          <div class="cm-ac-meta-grid">
            <div class="cm-ac-meta-item"><small>Причина бана</small><strong>${esc(dos.reason || it.banReason || '—')}</strong></div>
            <div class="cm-ac-meta-item"><small>Правило / Код</small><strong><code>${esc(dos.ruleCode || it.ruleCode || '—')}</code></strong></div>
            <div class="cm-ac-meta-item"><small>Источник</small><strong>${esc(srcLabel)}</strong></div>
            <div class="cm-ac-meta-item"><small>Дата инцидента</small><strong>${esc(dos.createdAt || fmtTs(it.createdAt))}</strong></div>
            <div class="cm-ac-meta-item"><small>Мир и координаты</small><strong>${esc(dos.dimension || '—')} · ${esc(coords)}</strong></div>
            <div class="cm-ac-meta-item"><small>Срок / Grim 5м</small><strong>${esc(dos.banDurationDays ? `${dos.banDurationDays} дн.` : '—')} · Grim: ${Number(dos.grimRecent5m || 0)}</strong></div>
            <div class="cm-ac-meta-item cm-ac-meta-wide"><small>Серверные VL (Violation Levels)</small><strong><code>${esc(dos.vlSummary || 'none')}</code></strong></div>
          </div>

          ${flags.length ? `
            <div class="cm-ac-subcard">
              <h4>Серверные срабатывания перед баном (${flags.length})</h4>
              <div class="cm-ac-flag-list">${flags.map(f => `<div class="cm-ac-flag-item">${esc(typeof f === 'string' ? f : JSON.stringify(f))}</div>`).join('')}</div>
            </div>` : ''}

          <div class="cm-ac-subcard">
            <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap">
              <h4 style="margin:0">Расширенная диагностика</h4>
              <span class="cm-ac-chip ${it.consentTransferData ? 'is-consent' : ''}">
                ${it.consentTransferData ? 'Передано с согласия игрока' : 'Не прикладывалась игроком'}
              </span>
            </div>
            ${it.consentTransferData ? `
              <div style="margin-top:8px;font-size:0.84rem;color:#c2d2e6">
                Лаунчер: <strong>${esc(dos.launcherVersion || playerProvided?.launcherVersion || '—')}</strong> · Модов: <strong>${mods.length}</strong>
              </div>
              ${findings.length ? `<div style="margin-top:8px"><small style="color:#ffad66">Срабатывания клиента/лаунчера:</small><div class="cm-ac-tag-list">${findings.map(x => `<span class="cm-ac-tag is-warn">${esc(x)}</span>`).join('')}</div></div>` : ''}
              ${mods.length ? `<div style="margin-top:8px"><small style="color:#8fa3b8">Зафиксированные моды:</small><div class="cm-ac-tag-list">${mods.slice(0, 60).map(m => `<span class="cm-ac-tag">${esc(m)}</span>`).join('')}${mods.length > 60 ? `<span class="cm-ac-tag">+${mods.length - 60}</span>` : ''}</div></div>` : ''}
              ${playerProvided?.modIds?.length ? `<div style="margin-top:8px"><small style="color:#8fa3b8">Дополнено игроком вручную:</small><div class="cm-ac-tag-list">${playerProvided.modIds.map(m => `<span class="cm-ac-tag">${esc(m)}</span>`).join('')}</div></div>` : ''}
              <div style="margin-top:10px">
                <small style="color:#8fa3b8;display:block;margin-bottom:6px">60-секундная хронология поведения (${timeline.length} точек):</small>
                ${renderTimelineTable(timeline)}
              </div>
            ` : `<div style="margin-top:6px;font-size:0.84rem;color:#93a7c0">Игрок отправил апелляцию без клиентской диагностики — разбор ведётся строго по серверным фактам выше.</div>`}
          </div>

          <details>
            <summary style="cursor:pointer;color:#9eb3cc;font-size:0.82rem">Сырые данные досье (JSON)</summary>
            <pre class="cm-ac-pre" style="margin-top:6px">${esc(JSON.stringify(dos, null, 2))}</pre>
          </details>

          <div class="cm-ac-field">
            <label for="cm-ac-adm-note">Комментарий администратора</label>
            <div class="cm-ac-templates" id="cm-ac-templates">
              ${QUICK_NOTES.map(([lbl, txt]) => `<button type="button" class="cm-ac-tpl" data-tpl="${esc(txt)}">${esc(lbl)}</button>`).join('')}
            </div>
            <input type="text" id="cm-ac-adm-note" value="${esc(it.adminNote || '')}" ${isPending ? '' : 'readonly'} placeholder="Комментарий к решению (виден игроку в статусе апелляции)">
          </div>

          <div id="cm-ac-adm-st" class="cm-ac-status" role="status" aria-live="polite">
            ${!isPending ? `Решение принято (${esc(it.adminActor || 'админ')} · ${esc(fmtTs(it.decidedAt))}).` : ''}
          </div>
          <div class="cm-ac-actions">
            <button type="button" class="cm-ac-btn" id="cm-ac-adm-close">Закрыть</button>
            ${isPending ? `
              <button type="button" class="cm-ac-btn danger" id="cm-ac-reject">Отклонить</button>
              <button type="button" class="cm-ac-btn primary" id="cm-ac-approve">Одобрить и разбанить</button>
            ` : ''}
          </div>
        </div>
      `;
      document.body.appendChild(dlg);
      enableLightDismissFallback(dlg);
      dlg.querySelector('#cm-ac-adm-x').addEventListener('click', () => dlg.close());
      dlg.querySelector('#cm-ac-adm-close').addEventListener('click', () => dlg.close());
      dlg.addEventListener('close', () => dlg.remove());

      const noteEl = dlg.querySelector('#cm-ac-adm-note');
      dlg.querySelector('#cm-ac-templates')?.addEventListener('click', (e) => {
        const b = e.target.closest('[data-tpl]');
        if (!b || !isPending) return;
        noteEl.value = b.getAttribute('data-tpl') || '';
        noteEl.focus();
      });

      const decide = async (decision) => {
        const st = dlg.querySelector('#cm-ac-adm-st');
        const note = noteEl.value.trim();
        const bApp = dlg.querySelector('#cm-ac-approve');
        const bRej = dlg.querySelector('#cm-ac-reject');
        if (bApp) bApp.disabled = true;
        if (bRej) bRej.disabled = true;
        try {
          const res = await apiJson(`/api/v6/admin/anticheat/appeals/${encodeURIComponent(id)}/decision`, {
            method: 'POST',
            body: JSON.stringify({ decision, note }),
          });
          const extra = res?.pardon?.launcherIncidentCleared ? ' Блокировка снята и на сервере, и в лаунчере.' : '';
          st.textContent = decision === 'approved'
            ? `Апелляция одобрена, игрок разбанен.${extra}`
            : 'Апелляция отклонена.';
          st.className = 'cm-ac-status is-ok';
          if (onUpdated) onUpdated();
        } catch (err) {
          st.textContent = err.message;
          st.className = 'cm-ac-status is-err';
          if (bApp) bApp.disabled = false;
          if (bRej) bRej.disabled = false;
        }
      };
      dlg.querySelector('#cm-ac-approve')?.addEventListener('click', () => decide('approved'));
      dlg.querySelector('#cm-ac-reject')?.addEventListener('click', () => decide('rejected'));
      dlg.showModal();
    } catch (err) {
      if (window.CM?.toast) window.CM.toast(err.message, true);
      else alert(err.message);
    }
  }

  /* ===== 3. Admin Live Anti-Cheat Radar + Tray Security Feed ===== */
  async function renderAdminLiveAntiCheatSection() {
    if (!window.CM6?.canAdmin?.()) return;
    if (!/^#admin(?:$|\/(?:overview|moderation|launcher|requests|server))/.test(location.hash || '')) return;
    const host = document.querySelector('.v71-admin-surface');
    if (!host || host.querySelector('#cm-ac-live-box')) return;

    const box = document.createElement('section');
    box.id = 'cm-ac-live-box';
    box.className = 'cm-ac-admin-box';
    box.innerHTML = `
      <div class="cm-ac-sec-head">
        <div>
          <h3 style="margin:0;font-size:1rem">Лайв-античит сервера и трея (R126)</h3>
          <div class="cm-ac-sec-sub">Трей лаунчера 2.0.22 · Аттестация · Поведенческий страж · GrimAC · AntiXray · Автобан в лайве</div>
        </div>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
          <label class="cm-ac-auto-toggle"><input type="checkbox" id="cm-ac-auto-ref"> Авто 15с</label>
          <button type="button" class="cm-ac-btn cm-ac-btn-sm" id="cm-ac-live-refresh">Обновить</button>
        </div>
      </div>
      <div id="cm-ac-live-body" style="margin-top:10px;font-size:0.86rem;color:#9eb0c7">Загрузка состояния…</div>
    `;
    host.appendChild(box);

    let autoTimer = 0;
    const stopAuto = () => { if (autoTimer) { clearInterval(autoTimer); autoTimer = 0; } };

    const refresh = async () => {
      if (!box.isConnected) { stopAuto(); return; }
      const body = box.querySelector('#cm-ac-live-body');
      try {
        const d = await apiJson('/api/v6/admin/anticheat/live');
        const srv = d.server || {};
        const players = srv.players || [];
        const incidents = srv.recentIncidents || [];
        const launcherReports = d.recentLauncherReports || [];
        const grim = srv.grim || {};
        const verTag = srv.release || srv.engineVersion || 'R126';
        const onlineBadge = srv.online
          ? `<span class="cm-ac-risk CLEAN">Сервер активен · ${esc(verTag)}</span>`
          : `<span class="cm-ac-risk CRITICAL">Мост античита недоступен</span>`;

        const statsHtml = `
          <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center">
            ${onlineBadge}
            ${srv.online ? `<span class="cm-ac-risk ${grim.available ? 'CLEAN' : 'WATCH'}">GrimAC: ${grim.available ? `${Number(grim.recent5mCount || 0)} флагов / 5м` : 'ожидание'}</span>` : ''}
            <span class="cm-ac-risk ${d.pendingAppeals ? 'WATCH' : 'CLEAN'}">Апелляции на разборе: ${Number(d.pendingAppeals || 0)}</span>
            ${d.launcherFlags24h ? `<span class="cm-ac-risk ELEVATED">Срабатывания трея/лаунчера (24ч): ${Number(d.launcherFlags24h)}</span>` : ''}
          </div>
          <div class="cm-ac-live-grid">
            <div class="cm-ac-live-stat"><small>Онлайн / Аттестация</small><strong>${Number(srv.attestedCount || 0)} / ${Number(srv.onlineCount || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Под наблюдением</small><strong>${Number(srv.watchlistActive || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Кики / Автобаны</small><strong>${Number(srv.totalKicks || 0)} / ${Number(srv.totalBans || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Перепроверок (Live)</small><strong>${Number(srv.totalRechecks || 0)}</strong></div>
            <div class="cm-ac-live-stat"><small>Отчёты трея (24ч)</small><strong>${Number(d.launcherFlags24h || 0)}</strong></div>
          </div>`;

        const rosterHtml = players.length
          ? `<div style="margin-top:14px">
              <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap">
                <strong style="font-size:0.88rem;color:#dce7f5">Игроки в сети и живой риск (${players.length})</strong>
                <button type="button" class="cm-ac-btn cm-ac-btn-sm" id="cm-ac-recheck-all">Перепроверить всех</button>
              </div>
              <div style="display:flex;flex-direction:column;gap:6px;margin-top:8px">${players.map(p => `
                <div class="cm-ac-row">
                  <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
                    <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap">
                      <strong>${esc(p.name)}</strong>
                      <span class="cm-ac-risk ${esc(p.riskTier || 'CLEAN')}">${esc(TIER_RU[p.riskTier] || p.riskTier)} · ${Number(p.riskScore || 0)}/100</span>
                      ${p.supreme ? '<span class="cm-ac-badge approved">SUPREME</span>' : ''}
                      ${p.watchlist ? '<span class="cm-ac-badge pending">WATCHLIST</span>' : ''}
                    </div>
                    <div style="display:flex;gap:6px;flex-wrap:wrap">
                      <button type="button" class="cm-ac-btn cm-ac-btn-sm" data-cm-ac-recheck="${esc(p.uuid)}">Перепроверить</button>
                      <a class="cm-ac-btn cm-ac-btn-sm" href="#admin/players?player=${encodeURIComponent(p.name)}" style="text-decoration:none;display:inline-flex;align-items:center">Досье</a>
                    </div>
                  </div>
                  <div style="color:#95a8bf;font-size:0.79rem;margin-top:4px">
                    Лаунчер: <strong>${esc(p.launcherVersion || '—')}</strong> · Модов: ${Number(p.modCount || 0)} · Пульс: ${p.heartbeatAgeSec >= 0 ? `${Number(p.heartbeatAgeSec)}с назад` : '—'} · Пинг: ${Number(p.pingMs || 0)} мс · Grim 5м: ${Number(p.grimRecent5m || 0)}
                  </div>
                  <div style="color:#8597ad;font-size:0.77rem;margin-top:2px">
                    VL: <code>${esc(p.vl || 'none')}</code> · Исключения: <code>${esc(p.exemptions || 'none')}</code>
                  </div>
                </div>`).join('')}
              </div></div>`
          : `<div style="margin-top:12px;color:#8f9fb5">Сейчас на сервере нет игроков. Живая защита сервера и трея в режиме ожидания 24/7.</div>`;

        const trayFeedHtml = launcherReports.length
          ? `<details style="margin-top:12px" ${launcherReports.length <= 5 ? 'open' : ''}>
              <summary style="cursor:pointer;color:#dce7f5;font-weight:600;font-size:0.88rem">Срабатывания лаунчера и трея (${launcherReports.length})</summary>
              <div style="display:flex;flex-direction:column;gap:6px;margin-top:8px">
                ${launcherReports.slice(0, 15).map(rep => `
                  <div class="cm-ac-row">
                    <div style="display:flex;justify-content:space-between;gap:8px;align-items:center;flex-wrap:wrap">
                      <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap">
                        <strong>${esc(rep.playerName || 'Аккаунт')}</strong>
                        <span class="cm-ac-chip ${rep.stage === 'runtime' ? 'is-tray' : ''}">${esc(STAGE_RU[rep.stage] || rep.stage)}</span>
                        ${rep.launcherVersion ? `<span class="cm-ac-chip">v${esc(rep.launcherVersion)}</span>` : ''}
                      </div>
                      <span style="color:#7e93ad;font-size:0.78rem">${esc(fmtTs(rep.receivedAt))}</span>
                    </div>
                    <div style="color:#cfdced;font-size:0.82rem;margin-top:4px">${esc(rep.summaryRu || 'Событие античита')}</div>
                  </div>
                `).join('')}
              </div>
            </details>`
          : '';

        const incHtml = incidents.length
          ? `<details style="margin-top:10px"><summary style="cursor:pointer;color:#dce7f5;font-weight:600;font-size:0.88rem">Журнал серверного античита (${incidents.length})</summary>
              <pre class="cm-ac-pre" style="margin-top:6px">${esc(incidents.slice(-25).reverse().join('\n'))}</pre></details>`
          : '';

        body.innerHTML = statsHtml + rosterHtml + trayFeedHtml + incHtml;

        body.querySelectorAll('[data-cm-ac-recheck]').forEach(btn => {
          btn.addEventListener('click', async () => {
            const uuid = btn.getAttribute('data-cm-ac-recheck');
            btn.disabled = true;
            btn.textContent = 'Отправляем…';
            try {
              await apiJson('/api/v6/admin/anticheat/recheck', { method: 'POST', body: JSON.stringify({ uuid }) });
              btn.textContent = 'Запрос отправлен ✓';
              setTimeout(refresh, 2200);
            } catch (err) {
              btn.textContent = 'Ошибка';
              if (window.CM?.toast) window.CM.toast(err.message, true);
              setTimeout(() => { if (btn.isConnected) { btn.disabled = false; btn.textContent = 'Перепроверить'; } }, 2000);
            }
          });
        });

        body.querySelector('#cm-ac-recheck-all')?.addEventListener('click', async (e) => {
          const b = e.currentTarget;
          b.disabled = true;
          b.textContent = 'Проверяем…';
          for (const p of players) {
            try {
              await apiJson('/api/v6/admin/anticheat/recheck', { method: 'POST', body: JSON.stringify({ uuid: p.uuid }) });
            } catch (_) {}
          }
          b.textContent = 'Отправлено ✓';
          setTimeout(refresh, 2500);
        });
      } catch (err) {
        body.innerHTML = `<div style="color:#ff8e8e">${esc(err.message)}</div>`;
      }
    };

    box.querySelector('#cm-ac-live-refresh').addEventListener('click', refresh);
    box.querySelector('#cm-ac-auto-ref').addEventListener('change', (e) => {
      stopAuto();
      if (e.target.checked) {
        autoTimer = setInterval(() => { if (!document.hidden) refresh(); }, 15000);
      }
    });
    refresh();
  }

  let lastOpenedHash = '';
  function tickUi() {
    mountFooterAppealLink();
    renderAdminLiveAntiCheatSection();
    renderAdminAppealsSection();
    const h = location.hash || '';
    if (/^#appeal(?:\?|$)/i.test(h) && h !== lastOpenedHash) {
      lastOpenedHash = h;
      const m = h.match(/code=(CM-AC-[A-Za-z0-9]{6})/i);
      openPlayerAppealDialog(m ? m[1] : '');
    } else if (!/^#appeal/i.test(h)) {
      lastOpenedHash = '';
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
