/* CopiMine Admin Pro: Native Elections Console + Live Fabric Operations + UX Polish */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
  const fmtDate = ms => {
    const n = Number(ms || 0);
    if (!n) return '—';
    const d = new Date(n > 1e12 ? n : n * 1000);
    return isNaN(d.getTime()) ? '—' : d.toLocaleString('ru-RU', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
  };
  const ROLE_LABELS = {
    owner: ['Владелец', 'is-owner'],
    admin: ['Админ', 'is-admin'],
    moderator: ['Модератор', 'is-mod'],
    junior_admin: ['Мл. админ', 'is-mod'],
    helper: ['Хелпер', 'is-mod'],
  };
  const INGAME_COMMANDS = [
    ['/cmadmin players', 'Меню игроков, ТП, осмотр инвентаря и проверки'],
    ['/cmadmin heal <ник>', 'Вылечить игрока (также доступно с сайта)'],
    ['/cmadmin moderation apply', 'Выдать наказание, бан, мут, откат блоков'],
    ['/cmgroup', 'Массовые действия на группу игроков'],
    ['/cmelection admin applications', 'Заявки кандидатов прямо в игре'],
    ['/cmelection admin op', 'Проверка прав комиссии в Minecraft'],
  ];

  function getCsrf() {
    return window.CM6?.csrf || window.CM6?.session?.csrf || window.CM?.csrf || '';
  }

  async function api(url, opts = {}) {
    const headers = { Accept: 'application/json', ...(opts.headers || {}) };
    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      let token = getCsrf();
      if (!token) {
        const s = await fetch('/api/v6/session', { credentials: 'same-origin' }).then(r => r.json()).catch(() => ({}));
        token = s.csrf || '';
      }
      if (token) headers['X-CSRF-Token'] = token;
    }
    const r = await fetch(url, {
      method: opts.method || 'GET',
      credentials: 'same-origin',
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      const msg = (data.detail && data.detail.message) || data.message || (typeof data.detail === 'string' ? data.detail : `HTTP ${r.status}`);
      const err = new Error(msg);
      err.code = (data.detail && data.detail.code) || data.code || '';
      err.status = r.status;
      throw err;
    }
    return data;
  }

  function toast(msg, isErr) {
    if (window.CM?.toast) window.CM.toast(msg, !!isErr);
    else alert(msg);
  }

  function uuidHex32() {
    const bytes = new Uint8Array(16);
    crypto.getRandomValues(bytes);
    return Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
  }

  function randUuid() {
    return crypto.randomUUID ? crypto.randomUUID() : 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
      const r = Math.random() * 16 | 0;
      return (c === 'x' ? r : (r & 3 | 8)).toString(16);
    });
  }

  function routeInfo() {
    const raw = (location.hash || '').replace(/^#/, '');
    const [path, qs = ''] = raw.split('?');
    const parts = path.split('/');
    return { page: parts[0] || 'home', tab: parts[1] || 'overview', params: new URLSearchParams(qs) };
  }

  async function runLivePlayerAction(action, uuid, name) {
    let confirm = '';
    if (action === 'kick') {
      const typed = prompt(`Для отключения игрока ${name} введите его точный ник:`);
      if (typed !== name) return toast('Отменено: ник не совпал.', true);
      confirm = typed;
    }
    const reason = prompt(`Причина для «${action}» (${name}):`, action === 'kick' ? 'Отключение администратором с сайта' : 'Восстановление с сайта');
    if (!reason || reason.trim().length < 3) return toast('Нужна причина от 3 символов.', true);
    try {
      const res = await api('/api/v6/admin/live/actions', {
        method: 'POST',
        body: { action, player: uuid, reason: reason.trim(), key: uuidHex32(), confirm },
      });
      const st = res.action?.status;
      if (st === 'done') toast(`Готово: ${action} → ${name}.`);
      else toast(`Статус операции: ${st || 'неизвестно'} (${res.action?.code || 'проверьте в игре'}).`, st !== 'done');
    } catch (e) {
      if (e.code === 'reauth_required') toast('Сначала подтвердите пароль (выйдите и войдите заново или обновите сеанс).', true);
      else toast(e.message, true);
    }
  }

  /* =====================================================================
   * 1. ELECTIONS MANAGEMENT CONSOLE (#admin/elections)
   * ===================================================================== */
  let elBefore = null;
  async function renderElections(host, before = null) {
    elBefore = before;
    host.innerHTML = `<section class="cm-adm-card"><p class="hint">Загружаем состояние выборов из Fabric…</p></section>`;
    try {
      const qs = before != null ? `?before=${encodeURIComponent(String(before))}` : '';
      const d = await api('/api/v6/admin/elections' + qs);
      const pub = d.public;
      const adm = d.admin;
      const steps = d.phaseSteps || [];
      const curIdx = pub ? Math.max(0, steps.findIndex(s => s.key === (pub.phase === 'SECOND_ROUND' ? 'VOTING' : pub.phase))) : 0;

      let html = '';
      if (!pub) {
        html += `<div class="cm-el-notice"><div><strong>Мост выборов недоступен</strong><br>${esc(d.adminMessage || 'Fabric не ответил.')}</div><button type="button" class="btn small ghost" data-cm-el-reload>Повторить</button></div>`;
        host.innerHTML = html;
        return;
      }

      // Header KPIs + Stepper
      html += `<section class="cm-adm-card">
        <div class="cm-adm-card-head">
          <div>
            <h2>Цикл ${pub.cycle}${pub.round > 1 ? ` · Тур ${pub.round}` : ''} — ${esc(pub.phaseLabel)}</h2>
            <p>${esc(pub.phaseDesc)}</p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <a class="btn ghost small" href="/elections" target="_blank" rel="noopener">Публичный реестр ↗</a>
            <button type="button" class="btn ghost small" data-cm-el-reload>Обновить</button>
          </div>
        </div>
        <div class="cm-el-stepper">${steps.map((s, i) => `<div class="cm-el-step ${i < curIdx ? 'is-done' : i === curIdx ? 'is-now' : ''}">${esc(s.label)}</div>`).join('')}</div>
        <div class="cm-adm-kpis">
          <div class="cm-adm-kpi"><small>Президент</small><strong>${esc(pub.president || 'Не назначен')}</strong><span>${pub.termEnd ? 'Срок до ' + esc(fmtDate(pub.termEnd)) : 'Цикл №' + pub.cycle}</span></div>
          <div class="cm-adm-kpi"><small>Явка</small><strong>${pub.turnout}</strong><span>Принятые бюллетени</span></div>
          <div class="cm-adm-kpi"><small>Кандидаты</small><strong>${pub.candidates.length}</strong><span>${pub.notice ? esc(pub.notice) : 'Допущенные участники'}</span></div>
          <div class="cm-adm-kpi"><small>Ревизия Fabric</small><strong>#${adm ? adm.revision : pub.revision}</strong><span>${d.actorLinked ? 'OP: ' + esc(d.actorName) : 'Аккаунт не привязан'}</span></div>
        </div>
      </section>`;

      // Operator Access Banner
      if (d.adminState === 'ready' && adm) {
        html += `<div class="cm-el-notice is-ok"><div><strong>Управление активно.</strong> Fabric подтвердил права оператора для <strong>${esc(d.actorName)}</strong>.${!d.freshAuth ? ' Для отправки изменений потребуется недавнее подтверждение пароля (до 10 мин).' : ''}</div><span class="cm-adm-badge is-ok"><span class="cm-adm-dot"></span>Онлайн-OP подтверждён</span></div>`;
      } else {
        html += `<div class="cm-el-notice"><div><strong>Режим просмотра.</strong> ${esc(d.adminMessage)}</div><div style="display:flex;gap:8px;flex-wrap:wrap">${d.adminState === 'unlinked' ? '<a class="btn small primary" href="#account">Привязать аккаунт</a>' : ''}<button type="button" class="btn small ghost" data-cm-el-reload>Проверить снова</button></div></div>`;
      }

      // Admin Controls (when ready)
      if (adm && elBefore == null) {
        const meta = d.actionsMeta || {};
        const transitions = (adm.controls || []).filter(k => !['approve', 'reject', 'publish_mandate', 'dismiss_mandate'].includes(k));
        html += `<section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Управление этапом</h3><p>Любое изменение записывается в журнал Fabric и в аудит сайта. Нельзя откатить задним числом.</p></div></div>
          ${transitions.length ? `<div class="cm-el-actions-grid">${transitions.map(k => actionFormHtml(k, meta[k], adm.revision, '')).join('')}</div>` : '<p class="hint">На текущем этапе доступных переходов нет.</p>'}
        </section>`;

        // Applications
        html += `<section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Заявки кандидатов</h3><p>Допуск или отклонение допущенных заявок на этапе проверки.</p></div><span class="cm-adm-badge">${adm.applications.length} шт.</span></div>
          ${adm.applications.length ? `<div class="cm-el-list">${adm.applications.map(a => `<article class="cm-el-row"><div><strong>${esc(a.name)}</strong><p>${esc(a.program || 'Программа не указана.')}</p></div><div style="display:flex;gap:8px;flex-wrap:wrap">${adm.controls.includes('approve') ? actionFormHtml('approve', meta.approve, adm.revision, a.uuid, true) : ''}${adm.controls.includes('reject') ? actionFormHtml('reject', meta.reject, adm.revision, a.uuid, true) : ''}</div></article>`).join('')}</div>` : '<p class="hint">Новых заявок нет.</p>'}
        </section>`;

        // Draft Mandates
        html += `<section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Проекты указов президента</h3><p>Проверка и публикация решений в публичный реестр.</p></div><span class="cm-adm-badge">${adm.drafts.length} шт.</span></div>
          ${adm.drafts.length ? `<div class="cm-el-list">${adm.drafts.map(m => `<article class="cm-el-row"><div><strong>${esc(m.title)}</strong><p>${esc(m.body)}</p></div><div style="display:flex;gap:8px;flex-wrap:wrap">${adm.controls.includes('publish_mandate') ? actionFormHtml('publish_mandate', meta.publish_mandate, adm.revision, m.id, true) : ''}${adm.controls.includes('dismiss_mandate') ? actionFormHtml('dismiss_mandate', meta.dismiss_mandate, adm.revision, m.id, true) : ''}</div></article>`).join('')}</div>` : '<p class="hint">Проектов на рассмотрении нет.</p>'}
        </section>`;

        // Alerts
        if (adm.alerts.length) {
          html += `<section class="cm-adm-card"><div class="cm-adm-card-head"><h3>Сигналы проверки</h3></div><ul style="margin:0;padding-left:18px;color:#ffd782;font-size:13px">${adm.alerts.map(a => `<li>${esc(a.detail)}${a.kind ? ` <small style="opacity:.7">(${esc(a.kind)})</small>` : ''}</li>`).join('')}</ul></section>`;
        }
      }

      // Public Candidates
      html += `<section class="cm-adm-card">
        <div class="cm-adm-card-head"><div><h3>Кандидаты текущего цикла</h3></div><span class="cm-adm-badge">${pub.candidates.length}</span></div>
        ${pub.candidates.length ? `<div class="cm-el-list">${pub.candidates.map(c => `<article class="cm-el-row"><div><strong>${esc(c.name)}</strong><p>${esc(c.program || 'Программа не указана.')}</p></div>${c.votes != null ? `<span class="cm-adm-badge is-ok">${c.votes} гол.</span>` : ''}</article>`).join('')}</div>` : '<p class="hint">Список кандидатов пока пуст.</p>'}
      </section>`;

      // Published Mandates
      if (pub.mandates.length) {
        html += `<section class="cm-adm-card"><div class="cm-adm-card-head"><h3>Опубликованные указы</h3></div><div class="cm-el-list">${pub.mandates.map(m => `<article class="cm-el-row"><div><strong>${esc(m.title)}</strong><p>${esc(m.body)}</p></div><span class="cm-adm-badge">${esc(fmtDate(m.publishedAt))}</span></article>`).join('')}</div></section>`;
      }

      // Audit Log (if admin ready)
      if (adm) {
        html += `<section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Журнал решений Fabric</h3><p>Тайна голосования сохраняется: связи между игроком и его выбором в журнале нет.</p></div>${elBefore != null ? '<button type="button" class="btn ghost small" data-cm-el-latest>К последним</button>' : ''}</div>
          ${adm.audit.length ? `<div class="table-wrap"><table><thead><tr><th>№ · Дата</th><th>Автор</th><th>Решение</th><th>Причина</th></tr></thead><tbody>${adm.audit.map(r => `<tr><td>#${r.revision}<br><small>${esc(fmtDate(r.at))}</small></td><td>${esc(r.actor || '—')}<br><small>${esc(r.source)}</small></td><td>${esc(r.actionLabel)}</td><td>${esc(r.reason || '—')}</td></tr>`).join('')}</tbody></table></div>` : '<p class="hint">Записей пока нет.</p>'}
          ${adm.nextBefore != null ? `<div style="margin-top:12px"><button type="button" class="btn ghost small" data-cm-el-before="${adm.nextBefore}">Более ранние записи →</button></div>` : ''}
        </section>`;
      }

      host.innerHTML = html;
    } catch (e) {
      host.innerHTML = `<section class="cm-adm-card"><h3>Не удалось загрузить выборы</h3><p class="hint">${esc(e.message)}</p><button type="button" class="btn small ghost" data-cm-el-reload>Повторить</button></section>`;
    }
  }

  function actionFormHtml(action, spec, revision, subject, compact = false) {
    if (!spec) return '';
    const toneCls = spec.tone === 'danger' ? 'cm-btn-danger' : spec.tone === 'warn' ? 'cm-btn-warn' : spec.tone === 'primary' ? 'primary' : 'ghost';
    return `<form class="cm-el-action-form" data-cm-el-form data-action-key="${esc(action)}" data-revision="${revision}" data-subject="${esc(subject)}">
      ${compact ? '' : `<h4>${esc(spec.label)}</h4><p>${esc(spec.desc)}</p>`}
      <input type="text" name="reason" minlength="5" maxlength="200" placeholder="Причина (5–200 символов)" required>
      ${spec.confirm ? `<label class="cm-el-confirm"><input type="checkbox" name="confirmation" value="1" required> Подтверждаю решение</label>` : ''}
      <button type="submit" class="btn small ${toneCls}">${esc(spec.label)}</button>
    </form>`;
  }

  /* =====================================================================
   * 1b. PUBLIC LIVE ELECTIONS IN PLAYER CABINET (#account/elections)
   * ===================================================================== */
  async function renderAccountElections(host) {
    host.innerHTML = `<section class="cm-adm-card"><p class="hint">Загружаем данные выборов с сервера…</p></section>`;
    try {
      const pub = await api('/api/v6/elections');
      const steps = pub.steps || [];
      const curIdx = Math.max(0, steps.findIndex(s => s.key === (pub.phase === 'SECOND_ROUND' ? 'VOTING' : pub.phase)));
      let html = `<section class="cm-adm-card">
        <div class="cm-adm-card-head">
          <div>
            <h2>Цикл ${pub.cycle}${pub.round > 1 ? ` · Тур ${pub.round}` : ''} — ${esc(pub.phaseLabel)}</h2>
            <p>${esc(pub.phaseDesc)}</p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <a class="btn ghost small" href="/elections">Открытый реестр ↗</a>
            <button type="button" class="btn ghost small" data-cm-acc-el-reload>Обновить</button>
          </div>
        </div>
        <div class="cm-el-stepper">${steps.map((s, i) => `<div class="cm-el-step ${i < curIdx ? 'is-done' : i === curIdx ? 'is-now' : ''}">${esc(s.label)}</div>`).join('')}</div>
        <div class="cm-adm-kpis">
          <div class="cm-adm-kpi"><small>Президент</small><strong>${esc(pub.president || 'Не назначен')}</strong><span>${pub.termEnd ? 'Срок до ' + esc(fmtDate(pub.termEnd)) : 'Цикл №' + pub.cycle}</span></div>
          <div class="cm-adm-kpi"><small>Явка</small><strong>${pub.turnout}</strong><span>Принятые бюллетени</span></div>
          <div class="cm-adm-kpi"><small>Кандидаты</small><strong>${(pub.candidates || []).length}</strong><span>${esc(pub.notice || 'Подача заявок и голосование — в игре')}</span></div>
        </div>
      </section>
      <section class="cm-adm-card">
        <div class="cm-adm-card-head"><div><h3>Кандидаты и программы</h3><p>Подать заявку и проголосовать можно у трибуны выборов в Minecraft.</p></div><span class="cm-adm-badge">${(pub.candidates || []).length}</span></div>
        ${(pub.candidates || []).length ? `<div class="cm-el-list">${pub.candidates.map(c => `<article class="cm-el-row"><div><strong>${esc(c.name)}</strong><p>${esc(c.program || 'Программа не указана.')}</p></div>${c.votes != null ? `<span class="cm-adm-badge is-ok">${c.votes} гол.</span>` : ''}</article>`).join('')}</div>` : '<p class="hint">Список кандидатов пока пуст.</p>'}
      </section>`;
      if ((pub.mandates || []).length) {
        html += `<section class="cm-adm-card"><div class="cm-adm-card-head"><h3>Опубликованные указы</h3></div><div class="cm-el-list">${pub.mandates.map(m => `<article class="cm-el-row"><div><strong>${esc(m.title)}</strong><p>${esc(m.body)}</p></div><span class="cm-adm-badge">${esc(fmtDate(m.publishedAt))}</span></article>`).join('')}</div></section>`;
      }
      if ((pub.history || []).length) {
        html += `<section class="cm-adm-card"><div class="cm-adm-card-head"><h3>История выборов</h3></div><div class="table-wrap"><table><thead><tr><th>Цикл</th><th>Тур</th><th>Президент</th><th>Явка</th><th>Итог</th></tr></thead><tbody>${pub.history.map(h => `<tr><td>№${h.cycle}</td><td>${h.round}</td><td>${esc(h.president || '—')}</td><td>${h.turnout}</td><td>${esc(h.outcomeLabel || h.outcome)}</td></tr>`).join('')}</tbody></table></div></section>`;
      }
      host.innerHTML = html;
    } catch (e) {
      host.innerHTML = `<section class="cm-adm-card"><h3>Выборы временно недоступны</h3><p class="hint">${esc(e.message)}</p><button type="button" class="btn small ghost" data-cm-acc-el-reload>Повторить</button></section>`;
    }
  }

  /* =====================================================================
   * 2. LIVE FABRIC STRIP ON #admin/overview & #admin/monitor
   * ===================================================================== */
  let capCache = null;
  async function loadCapabilities(force = false) {
    if (capCache && !force && Date.now() - capCache.at < 8000) return capCache.data;
    const data = await api('/api/v6/admin/capabilities');
    capCache = { at: Date.now(), data };
    return data;
  }

  function ruPlural(n, one, few, many) {
    const a = Math.abs(Number(n) || 0) % 100;
    const b = a % 10;
    if (a > 10 && a < 20) return many;
    if (b > 1 && b < 5) return few;
    if (b === 1) return one;
    return many;
  }

  function fabricSummaryCard(cap, withRoster = true) {
    const wOrder = { overworld: 0, the_nether: 1, the_end: 2 };
    const wNames = { overworld: 'Обычный', the_nether: 'Незер', the_end: 'Энд' };
    const worlds = [...(cap.worlds || [])]
      .sort((a, b) => (wOrder[a.name] ?? 9) - (wOrder[b.name] ?? 9))
      .map(w => `${wNames[w.name] || w.name}: ${w.loadedChunks}`)
      .join(' · ');
    const access = cap.access ? `Незер: ${cap.access.nether ? 'открыт' : 'закрыт'} · Энд: ${cap.access.end ? 'открыт' : 'закрыт'} · Граница: ${cap.access.border}` : '—';
    const spCount = cap.servicePoints?.present || 0;
    const sp = cap.servicePoints ? `${spCount} ${ruPlural(spCount, 'точка', 'точки', 'точек')} (${cap.servicePoints.state === 'placed' ? 'установлены' : (cap.servicePoints.state || '—')})` : '—';
    const evPhase = cap.event?.phase === 'UNCONFIGURED' ? 'Не настроен' : (cap.event?.phase || '—');
    const ev = cap.event ? `${cap.event.active ? 'Активен' : 'Ожидание'} · ${evPhase}` : '—';
    const elTxt = cap.election ? `${cap.election.phaseLabel} (цикл ${cap.election.cycle})` : 'Недоступно';
    const roster = cap.onlinePlayers || [];
    return `<section class="cm-adm-card" data-cm-fabric-card>
      <div class="cm-adm-card-head">
        <div>
          <h3>Живой мост Fabric ${esc(cap.build || cap.version || '')}</h3>
          <p>Данные напрямую с игрового сервера (127.0.0.1:25845), без задержек старого сборщика.</p>
        </div>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
          <span class="cm-adm-badge ${cap.ready ? 'is-ok' : 'is-warn'}"><span class="cm-adm-dot"></span>${cap.ready ? 'Готов к командам' : cap.online ? 'Запускается' : 'Офлайн'}</span>
          <a class="btn ghost small" href="#admin/elections">Выборы: ${esc(elTxt)}</a>
        </div>
      </div>
      <div class="cm-adm-kpis">
        <div class="cm-adm-kpi"><small>Онлайн</small><strong>${cap.players} / ${cap.maxPlayers}</strong><span>${roster.length ? 'Список ниже' : 'Сейчас никого нет'}</span></div>
        <div class="cm-adm-kpi"><small>Миры и чанки</small><strong style="font-size:14.5px">${esc(worlds || '—')}</strong><span>${esc(access)}</span></div>
        <div class="cm-adm-kpi"><small>Сервисные точки</small><strong>${esc(sp)}</strong><span>Спавн (банк, лавка, трибуна)</span></div>
        <div class="cm-adm-kpi"><small>Ивент Разлома</small><strong>${esc(ev)}</strong><span>Доступные действия: ${(cap.liveActions || []).map(esc).join(', ') || 'нет'}</span></div>
      </div>
      ${withRoster && roster.length ? `<div style="margin-top:14px"><strong style="font-size:13px;color:#cbd8dc">Игроки онлайн</strong><div class="cm-adm-roster" style="margin-top:8px">${roster.map(p => `<div class="cm-adm-player-pill"><strong>${esc(p.name)}</strong><div class="cm-adm-player-actions">${cap.liveActions.includes('heal') ? `<button type="button" class="btn small ghost" data-cm-live="heal" data-uuid="${esc(p.uuid)}" data-name="${esc(p.name)}">Вылечить</button>` : ''}${cap.liveActions.includes('feed') ? `<button type="button" class="btn small ghost" data-cm-live="feed" data-uuid="${esc(p.uuid)}" data-name="${esc(p.name)}">Покормить</button>` : ''}${cap.liveActions.includes('kick') ? `<button type="button" class="btn small cm-btn-danger" data-cm-live="kick" data-uuid="${esc(p.uuid)}" data-name="${esc(p.name)}">Кик</button>` : ''}</div></div>`).join('')}</div></div>` : ''}
    </section>`;
  }

  async function enhanceOverview(surface) {
    if (surface.querySelector('[data-cm-fabric-card]')) return;
    try {
      const cap = await loadCapabilities();
      if (routeInfo().tab !== 'overview' || surface.querySelector('[data-cm-fabric-card]')) return;
      const box = document.createElement('div');
      box.innerHTML = fabricSummaryCard(cap, true);
      const first = surface.firstElementChild;
      if (first && first.nextSibling) surface.insertBefore(box.firstElementChild, first.nextSibling);
      else surface.appendChild(box.firstElementChild);
    } catch (_) {}
  }

  async function enhanceMonitor(surface) {
    if (surface.querySelector('[data-cm-fabric-card]')) return;
    try {
      const cap = await loadCapabilities(true);
      if (routeInfo().tab !== 'monitor' || surface.querySelector('[data-cm-fabric-card]')) return;
      const wrap = document.createElement('div');
      wrap.innerHTML = fabricSummaryCard(cap, true);
      surface.insertBefore(wrap, surface.firstChild);
    } catch (_) {}
  }

  /* =====================================================================
   * 3. ENHANCED MODERATION (#admin/moderation)
   * ===================================================================== */
  async function enhanceModeration(surface) {
    if (surface.querySelector('[data-cm-mod-extra]')) return;
    const extra = document.createElement('div');
    extra.dataset.cmModExtra = '1';
    surface.appendChild(extra);
    try {
      const [cap, blocked] = await Promise.all([
        loadCapabilities(true),
        api('/api/v6/admin/blocked-accounts').catch(() => ({ items: [] })),
      ]);
      if (routeInfo().tab !== 'moderation') return;
      const items = blocked.items || [];
      extra.innerHTML = fabricSummaryCard(cap, true) +
        `<section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Заблокированные аккаунты сайта</h3><p>Реальные веб-блокировки (enabled = 0) с быстрой разблокировкой.</p></div><span class="cm-adm-badge">${items.length}</span></div>
          ${items.length ? `<div class="cm-el-list">${items.map(u => `<article class="cm-el-row"><div><strong>${esc(u.display_name || u.name)}</strong> <small style="color:#8ea1a8">(${esc(u.minecraft_name || u.name)})</small><p>${esc(u.blocked_reason || 'Причина не указана')}${u.blocked_until_s ? ' · до ' + esc(fmtDate(u.blocked_until_s)) : ''}</p></div><button type="button" class="btn small primary" data-cm-unban="${esc(u.id)}" data-name="${esc(u.name)}">Разблокировать</button></article>`).join('')}</div>` : '<p class="hint">Заблокированных веб-аккаунтов нет.</p>'}
        </section>
        <section class="cm-adm-card">
          <div class="cm-adm-card-head"><div><h3>Что работает с сайта, а что — в игре</h3><p>Актуальная матрица возможностей моста Fabric R127 и веб-админки.</p></div></div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:14px">
            <span class="cm-adm-badge is-ok">С сайта: Управление учётками, ролями, паролями, сессиями</span>
            <span class="cm-adm-badge is-ok">С сайта: Гриф · инспекция и 2-фазный откат (блоки + сундуки/NBT)</span>
            <span class="cm-adm-badge is-ok">С сайта: Экономика AR/CM и исключения статистики</span>
            <span class="cm-adm-badge is-ok">С сайта: Живой инвентарь, Heal / Feed / Kick / Наблюдение / Апелляции</span>
            <span class="cm-adm-badge is-ok">С сайта: Выборы (онлайн-OP) и полная карта мира</span>
            <span class="cm-adm-badge is-ok">В игре: /admin (расширенная карточка игрока + 7 вкладок) и /cmdungeon editor</span>
          </div>
          <div class="cm-adm-cmd-grid">${INGAME_COMMANDS.map(([cmd, desc]) => `<div class="cm-adm-cmd"><div><code>${esc(cmd)}</code><small>${esc(desc)}</small></div><button type="button" class="btn small ghost" data-cm-copy="${esc(cmd)}">Копия</button></div>`).join('')}</div>
        </section>`;
    } catch (_) {}
  }

  /* =====================================================================
   * 4. PLAYERS TABLE ROLE BADGES & MAPART HEADING
   * ===================================================================== */
  let roleMapCache = null;
  async function loadRoleMap() {
    if (roleMapCache && Date.now() - roleMapCache.at < 20000) return roleMapCache.map;
    const res = await api('/api/v6/admin/players/search?limit=300').catch(() => null);
    const items = res?.players || res?.items || [];
    const map = new Map();
    items.forEach(p => { if (p && p.id && p.role) map.set(String(p.id), String(p.role)); });
    if (map.size) roleMapCache = { at: Date.now(), map };
    return map;
  }

  async function enhancePlayersRoles(surface) {
    const links = surface.querySelectorAll('.v71-player-link');
    if (!links.length) return;
    const map = await loadRoleMap();
    if (!map.size) return;
    links.forEach(link => {
      if (link.querySelector('.cm-role-badge')) return;
      const m = (link.getAttribute('href') || '').match(/player=([^&]+)/);
      if (!m) return;
      const role = map.get(decodeURIComponent(m[1]));
      if (!role || !ROLE_LABELS[role]) return;
      const [label, cls] = ROLE_LABELS[role];
      const strong = link.querySelector('strong');
      if (!strong) return;
      const badge = document.createElement('span');
      badge.className = 'cm-role-badge ' + cls;
      badge.textContent = label;
      strong.appendChild(badge);
    });
  }

  /* =====================================================================
   * 5. ROUTE DISPATCH & EVENT DELEGATION
   * ===================================================================== */
  function tick() {
    const { page, tab } = routeInfo();
    if (page === 'account' && tab === 'elections') {
      if (window.CMCivic) return;
      const ahost = document.getElementById('cm-account-elections-host');
      if (ahost && !ahost.dataset.cmElLoaded) {
        ahost.dataset.cmElLoaded = '1';
        renderAccountElections(ahost);
      }
      return;
    }
    if (page !== 'admin') return;
    if (!window.CM6?.canAdmin?.()) return;
    const surface = document.querySelector('.v71-admin-surface');
    if (!surface) return;
    if (tab === 'elections') {
      if (window.CMCivic) return;
      const host = surface.querySelector('#cm-admin-elections-host');
      if (host && !host.dataset.cmElLoaded) {
        host.dataset.cmElLoaded = '1';
        renderElections(host);
      }
    } else if (tab === 'overview') enhanceOverview(surface);
    else if (tab === 'monitor') enhanceMonitor(surface);
    else if (tab === 'moderation') enhanceModeration(surface);
    else if (tab === 'players') enhancePlayersRoles(surface);
  }

  document.addEventListener('click', async ev => {
    const liveBtn = ev.target.closest('[data-cm-live]');
    if (liveBtn) {
      return runLivePlayerAction(liveBtn.dataset.cmLive, liveBtn.dataset.uuid, liveBtn.dataset.name);
    }
    const copyBtn = ev.target.closest('[data-cm-copy]');
    if (copyBtn) {
      try { await navigator.clipboard.writeText(copyBtn.dataset.cmCopy); toast('Команда скопирована.'); }
      catch (_) { toast('Не удалось скопировать.', true); }
      return;
    }
    const unbanBtn = ev.target.closest('[data-cm-unban]');
    if (unbanBtn) {
      if (!confirm(`Разблокировать веб-аккаунт ${unbanBtn.dataset.name}?`)) return;
      unbanBtn.disabled = true;
      try {
        await api(`/api/v6/admin/accounts/${encodeURIComponent(unbanBtn.dataset.cmUnban)}`, { method: 'PATCH', body: { enabled: true, reason: 'Разблокирован администратором' } });
        toast('Аккаунт разблокирован.');
        const mod = document.querySelector('[data-cm-mod-extra]');
        if (mod) mod.remove();
        tick();
      } catch (e) { toast(e.message, true); unbanBtn.disabled = false; }
      return;
    }
    if (ev.target.closest('[data-cm-el-reload]')) {
      const host = document.getElementById('cm-admin-elections-host');
      if (host) renderElections(host, elBefore);
      return;
    }
    if (ev.target.closest('[data-cm-el-latest]')) {
      const host = document.getElementById('cm-admin-elections-host');
      if (host) renderElections(host, null);
      return;
    }
    const beforeBtn = ev.target.closest('[data-cm-el-before]');
    if (beforeBtn) {
      const host = document.getElementById('cm-admin-elections-host');
      if (host) renderElections(host, Number(beforeBtn.dataset.cmElBefore));
      return;
    }
    if (ev.target.closest('[data-cm-acc-el-reload]')) {
      const ahost = document.getElementById('cm-account-elections-host');
      if (ahost) renderAccountElections(ahost);
    }
  });

  document.addEventListener('submit', async ev => {
    const form = ev.target.closest('[data-cm-el-form]');
    if (!form) return;
    ev.preventDefault();
    const fd = new FormData(form);
    const reason = String(fd.get('reason') || '').trim();
    const btn = form.querySelector('button[type="submit"]');
    if (btn) btn.disabled = true;
    try {
      const res = await api('/api/v6/admin/elections/action', {
        method: 'POST',
        body: {
          action: form.dataset.actionKey,
          expectedRevision: Number(form.dataset.revision),
          operationId: randUuid(),
          reason,
          subject: form.dataset.subject || undefined,
          confirmation: fd.get('confirmation') === '1',
        },
      });
      toast(`Решение принято Fabric (ревизия #${res.data?.revision ?? '—'}).`);
      const host = document.getElementById('cm-admin-elections-host');
      if (host) renderElections(host, null);
    } catch (e) {
      toast(e.message, true);
      if (btn) btn.disabled = false;
    }
  });

  let timer = 0;
  function schedule() {
    if (timer) return;
    timer = setTimeout(() => {
      timer = 0;
      tick();
    }, 60);
  }
  function onMut(muts) {
    for (let i = 0; i < muts.length; i++) {
      if (muts[i].target && muts[i].target.id === 'cm-atmo-layer') continue;
      schedule();
      break;
    }
  }
  window.addEventListener('hashchange', () => setTimeout(tick, 25));
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', () => {
    tick();
    setTimeout(tick, 180);
    new MutationObserver(onMut).observe(document.body, { childList: true, subtree: true });
  }, { once: true });
  else {
    tick();
    setTimeout(tick, 180);
    new MutationObserver(onMut).observe(document.body, { childList: true, subtree: true });
  }
})();
