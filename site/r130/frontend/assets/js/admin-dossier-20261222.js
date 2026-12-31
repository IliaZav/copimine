/* CopiMine Admin Full Player Moderation Dossier UI (2026-12-24: Launcher source + Per-player crashes) */
(function () {
  'use strict';

  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
  const fmtDt = (val, label) => {
    if (label) return label;
    const n = Number(val || 0);
    if (!n) return '—';
    const d = new Date(n > 1e12 ? n : n * 1000);
    return isNaN(d.getTime()) ? '—' : d.toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
  };
  const KIND_LABELS = {
    all: 'Всё',
    chat: 'Чат',
    command: 'Команды',
    join: 'Входы',
    quit: 'Выходы',
    death: 'Смерти',
    location: 'Где был',
    launcher: 'Лаунчер',
    crash: 'Краши',
    mod_error: 'Ошибки мода',
    anticheat: 'Античит',
    audit: 'Аудит',
    shop: 'Магазин',
    finance: 'Финансы',
    sanction: 'Проверки',
    ticket: 'Тикеты',
    login: 'Авторизация',
  };
  const CRASH_KIND_RU = {
    game_crash: 'Краш игры',
    mod_error: 'Ошибка мода',
    launcher_panic: 'Паника лаунчера',
    launch_error: 'Ошибка запуска',
    update_error: 'Ошибка обновления',
    anticheat_error: 'Античит',
  };
  const CRASH_STATUS_RU = {
    new: 'Новый',
    investigating: 'В работе',
    fixed: 'Исправлено',
    ignored: 'Игнор',
  };

  function readSavedAdminState() {
    try { return JSON.parse(sessionStorage.getItem('cm_admin_state_v1') || '{}') || {}; } catch (_) { return {}; }
  }
  function saveAdminStatePatch(patch) {
    if (window.CMAdminStateAPI?.save) return window.CMAdminStateAPI.save(patch);
    try {
      const next = { ...readSavedAdminState(), ...(patch || {}) };
      sessionStorage.setItem('cm_admin_state_v1', JSON.stringify(next));
    } catch (_) {}
  }

  let curTab = readSavedAdminState().dossierTab || 'timeline';
  let curFilter = readSavedAdminState().timelineFilter || 'all';
  let curQuery = '';
  let curPlayerId = '';
  let curData = null;
  let searchTimer = 0;

  async function csrf() {
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin' });
      if (r.ok) { const d = await r.json(); if (d.csrf) return d.csrf; }
    } catch (_) {}
    return window.CM6?.csrf || '';
  }

  function copy(txt, btn) {
    const done = () => {
      if (!btn) return;
      const old = btn.textContent;
      btn.textContent = 'OK!';
      setTimeout(() => { btn.textContent = old; }, 1100);
    };
    navigator.clipboard?.writeText(String(txt || '')).then(done).catch(done);
  }

  function currentAdminPlayerParam() {
    const h = String(location.hash || '');
    if (!h.startsWith('#admin/players')) return '';
    const qi = h.indexOf('?');
    if (qi === -1) return '';
    return new URLSearchParams(h.slice(qi + 1)).get('player') || '';
  }

  function currentAdminTabParam() {
    const h = String(location.hash || '');
    if (!h.startsWith('#admin/players')) return '';
    const qi = h.indexOf('?');
    if (qi === -1) return '';
    return new URLSearchParams(h.slice(qi + 1)).get('tab') || '';
  }

  async function fetchDossier(identifier, q, kind) {
    const qs = new URLSearchParams({ q: q || '', kind: kind || 'all', limit: '250' });
    const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(identifier) + '/dossier?' + qs.toString(), {
      credentials: 'same-origin',
      headers: { Accept: 'application/json' },
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error(d?.error?.message || d?.message || ('HTTP ' + r.status));
    return d;
  }

  async function openCrashLogModal(crashId) {
    try {
      const r = await fetch('/api/v6/admin/launcher/crashes/' + encodeURIComponent(crashId), {
        credentials: 'same-origin',
        headers: { Accept: 'application/json' },
      });
      const d = await r.json().catch(() => ({}));
      if (!r.ok) throw new Error(d?.error?.message || ('HTTP ' + r.status));
      const it = d.item;
      const reproJson = JSON.stringify(it.repro || it, null, 2);
      const bg = document.createElement('div');
      bg.className = 'cm-cr-modal-bg';
      bg.innerHTML =
        '<div class="cm-cr-modal">' +
          '<div class="cm-cr-modal-h">' +
            '<div><strong>' + esc(CRASH_KIND_RU[it.kind] || it.kind) + ' · #' + esc(it.id) + '</strong>' +
              '<div style="font-size:11.5px;color:#8e9aac;margin-top:2px">' +
                'Игрок: ' + esc(it.mcName || 'гость') +
                ' · Лаунчер: ' + esc(it.launcherVersion || '—') +
                ' · MC: ' + esc(it.mcVersion || '26.4') +
                ' · Мод: ' + esc(it.modVersion || '—') +
                ' · ОС: ' + esc(it.osInfo || '—') +
                ' · Код: ' + esc(it.exitCode ?? '—') +
              '</div>' +
            '</div>' +
            '<div style="display:flex;gap:8px;flex-wrap:wrap">' +
              '<button type="button" class="cm-cr-btn" data-act="repro">Копировать для воспроизведения</button>' +
              '<button type="button" class="cm-cr-btn" data-act="copy">Копировать лог</button>' +
              '<button type="button" class="cm-cr-btn" data-act="close">Закрыть</button>' +
            '</div>' +
          '</div>' +
          '<div style="padding:10px 14px;background:#181c24;border-bottom:1px solid #2b3444;font-size:12.5px;color:#ffccc6">' +
            esc(it.errorSummary) + ' <code style="margin-left:8px;color:#9ed2ff">fp:' + esc(it.fingerprint) + '</code>' +
          '</div>' +
          '<pre class="cm-cr-pre">' + esc(it.logTail || '(лог пуст)') + '</pre>' +
        '</div>';
      bg.addEventListener('click', ev => { if (ev.target === bg) bg.remove(); });
      bg.querySelector('[data-act="close"]').addEventListener('click', () => bg.remove());
      bg.querySelector('[data-act="copy"]').addEventListener('click', ev => copy((it.errorSummary || '') + '\n---\n' + (it.logTail || ''), ev.currentTarget));
      bg.querySelector('[data-act="repro"]').addEventListener('click', ev => copy(reproJson, ev.currentTarget));
      document.body.appendChild(bg);
    } catch (err) {
      if (window.CM?.toast) window.CM.toast(err.message, true);
    }
  }

  async function runAction(playerId, action, params, reason, msgEl) {
    if (!reason || reason.trim().length < 3) {
      msgEl.style.color = '#ff99a8';
      msgEl.textContent = 'Укажи причину (минимум 3 символа) перед действием.';
      return;
    }
    msgEl.style.color = '#9bb5aa';
    msgEl.textContent = 'Выполняем ' + action + '...';
    try {
      const token = await csrf();
      const key = 'dos-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
      const r = await fetch('/api/v6/admin/actions', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': token },
        body: JSON.stringify({ action, player: playerId, reason: reason.trim(), params: params || {}, idempotencyKey: key }),
      });
      const d = await r.json().catch(() => ({}));
      if (!r.ok) throw new Error(d?.error?.message || d?.message || ('HTTP ' + r.status));
      msgEl.style.color = '#7ef2b2';
      msgEl.textContent = 'Выполнено: ' + action + (d.message ? ' — ' + d.message : '');
      curData = await fetchDossier(playerId, curQuery, curFilter);
      const root = document.getElementById('cmdos-root') || document.getElementById('cmdos-modal-inner');
      if (root) renderInto(root, curData, !!root.closest('.cmdos-modal-bg'));
    } catch (e) {
      msgEl.style.color = '#ff99a8';
      msgEl.textContent = e.message || 'Ошибка выполнения.';
    }
  }

  function clientSourceBadge(ls, isOnline) {
    if (!ls || ls.clientSource === 'unknown') {
      if (isOnline) return '';
      return '<span class="cmdos-tag cmdos-src-unknown" title="Нет записей о запуске через лаунчер или входах в игру">Не заходил в игру</span>';
    }
    if (ls.clientSource === 'launcher') {
      const ver = ls.lastLauncherVersion ? ' v' + esc(ls.lastLauncherVersion) : '';
      const live = ls.heartbeatLive ? ' · ONLINE' : '';
      return '<span class="cmdos-tag cmdos-src-launcher" title="Заходил через CopiMine Launcher' + (ls.lastOsInfo ? ' (' + esc(ls.lastOsInfo) + ')' : '') + '">Лаунчер' + ver + live + '</span>';
    }
    return '<span class="cmdos-tag cmdos-src-modonly" title="Есть входы в игру, но нет сессий/телеметрии от CopiMine Launcher">Только мод (без лаунчера)</span>';
  }

  function watchTime(v) {
    return v ? new Date(Number(v)).toLocaleString('ru-RU', {timeZone:'Europe/Moscow'}) + ' МСК' : '—';
  }
  function renderServerWatch(d) {
    const section = d.serverWatch;
    if (!d.permissions?.isAdmin || !d.permissions?.canLogs) return '';
    let html='<div class="cmdos-lnch-bar" style="display:block;margin-bottom:12px"><strong>Игровой сервер · наблюдение</strong> ';
    if (!section?.available) return html+'<span class="cmdos-tag cmdos-src-unknown">Нет связи с журналом</span></div>';
    if (!section.linked) return html+'<p>Нет связанного игрового UUID. Записи по имени не подставляются.</p></div>';
    if(section.durable===false)html+='<p style="color:#ff99a8">Запись журнала временно не подтверждена.</p>';
    const w=section.watch;
    if(!w) return html+'<p>Сохраненных сигналов нет. Это не доказывает отсутствие читов.</p></div>';
    html+='<span class="cmdos-tag '+(w.active?'k-anticheat':'cmdos-src-unknown')+'">'+(w.active?'ПОД НАБЛЮДЕНИЕМ':'НАБЛЮДЕНИЕ СНЯТО')+'</span>'+
      '<p>Сигналы серверных проверок после авторизованного входа. Подозрение не равно доказанному нарушению или бану.</p>'+
      '<small>Начало: '+esc(watchTime(w.openedAt))+' · последний сигнал: '+esc(watchTime(w.lastFlag))+' · всего '+Number(w.flagCount||0)+'</small>';
    if (w.clearedAt) html+='<small> · снято '+esc(watchTime(w.clearedAt))+'</small>';
    html+='<h4>Последние события</h4><div class="cmdos-list">'+(w.flags||[]).slice().reverse().map(f=>'<div class="cmdos-row"><time>'+esc(watchTime(f.at))+'</time><span class="cmdos-tag k-anticheat">'+esc(f.check)+'</span><div class="cmdos-msg">'+Object.entries(f.evidence||{}).map(([k,v])=>esc(k)+'='+esc(v)).join(' · ')+'<small>VL: '+Object.entries(f.vl||{}).map(([k,v])=>esc(k)+'='+esc(v)).join(' · ')+'</small></div></div>').join('')+'</div>';
    const samples=(w.samples||[]).slice().reverse();
    html+='<details style="margin-top:8px"><summary>Игровая диагностика за последние 10 минут ('+samples.length+' замеров)</summary><small>Без координат, чата, файлов и снимков экрана игрока.</small><div class="cmdos-list">'+samples.map(s=>'<div class="cmdos-row"><time>'+esc(watchTime(s.at))+'</time><span class="cmdos-tag">'+esc(s.mode)+'</span><div class="cmdos-msg">Скорость '+esc(Number(s.speedTenths)/10)+' бл/с · вертикальная '+esc(Number(s.verticalTenths)/10)+' бл/с · в воздухе '+esc(s.airTicks)+' тиков · '+esc(s.pingMs)+' мс · атак/20т '+esc(s.attacks20t)+' · '+(s.grounded?'на земле':'в воздухе')+'</div></div>').join('')+'</div></details>';
    if(w.active && d.permissions?.canModerate) html+='<div style="display:flex;gap:8px;align-items:center;margin-top:8px"><input maxlength="200" data-r116-review placeholder="Причина снятия наблюдения" aria-label="Причина снятия наблюдения" style="flex:1;min-width:120px"><button class="cmdos-inline-btn" data-r116-clear>Снять наблюдение</button></div><small data-r116-result></small>';
    return html+'</div>';
  }

  function renderAnticheat(d) {
    const ac = d.anticheatAttempts;
    if (!d.permissions?.isAdmin || !d.permissions?.canLogs) return '';
    if (!ac) return renderServerWatch(d);
    const reports = ac.reports || [];
    const when = v => { const date = new Date(Number(v)); return date.toLocaleString('ru-RU', {year:'numeric', month:'2-digit', day:'2-digit', hour:'2-digit', minute:'2-digit', second:'2-digit', timeZone:'Europe/Moscow'}) + ' МСК'; };
    const states = {blocked_reported:'Вход заблокирован до запуска игры (отчёт лаунчера)', terminated_reported:'Лаунчер остановил игру', unknown:'Старый отчёт без подробностей'};
    const severity = {severe:'Серьёзное',blocked:'Запрещённое',unknown:'Неизвестно'};
    const code = {blacklisted_cheat_mod:'Запрещённый чит-мод', blacklisted_utility_mod:'Запрещённый мод', modified_core_mod:'Изменён основной мод', disallowed_jvm_flag:'Недопустимый JVM-флаг', dangerous_env:'Недопустимое окружение JVM', xray_resourcepack:'X-Ray ресурс-пак', xray_shaderpack:'X-Ray шейдер', runtime_cheat_mod:'Чит-мод во время игры', runtime_blocked_mod:'Запрещённый мод во время игры', forbidden_mod_executable:'Запрещённый файл',forbidden_resourcepack_file:'Запрещённый ресурс-пак',forbidden_shaderpack_file:'Запрещённый шейдер'};
    const start = Number(ac.offset || 0), total = Number(ac.total || 0);
    let html = renderServerWatch(d) + '<h4 style="margin:8px 0 6px;font-size:14px;color:#dce7e1">Отчёты лаунчера о запрещённых модификациях (' + total + ')</h4>' +
      '<p style="font-size:12px;color:#9bb5aa">Время получения отчёта. Отчёт лаунчера не доказывает использование чита в мире. Проверки игрового сервера показаны отдельно.</p>';
    if (!reports.length) return html + '<p style="color:#9bb5aa">Сохранённых отчётов для этого аккаунта нет.</p>';
    html += '<div class="cmdos-list">' + reports.map(r => '<div class="cmdos-row"><time>' + esc(when(r.receivedAt)) + '</time><span class="cmdos-tag k-anticheat">АНТИЧИТ</span><div class="cmdos-msg"><strong>' + esc(states[r.outcome] || states.unknown) + '</strong><small>CopiMine Launcher v' + esc(r.launcherVersion || '—') + ' · мод ' + esc(r.modVersion || '—') + ' · запись ' + esc(r.id) + '</small>' + (r.findings || []).map(f => '<p style="margin:4px 0">' + esc(severity[f.severity] || severity.unknown) + ' · ' + esc(code[f.code] || f.code) + (f.artifact ? ' · ' + esc(f.artifact) : '') + '</p>').join('') + (r.truncated ? '<small>Показана только часть найденных нарушений</small>' : '') + '</div></div>').join('') + '</div>';
    html += '<div style="display:flex;gap:8px;align-items:center;margin-top:8px"><button type="button" class="cmdos-inline-btn" data-r115-ac-page="' + Math.max(0,start-100) + '" ' + (start===0?'disabled':'') + '>Назад</button><small>' + (start+1) + '–' + (start+reports.length) + ' из ' + total + '</small><button type="button" class="cmdos-inline-btn" data-r115-ac-page="' + (start+100) + '" ' + (start+reports.length>=total?'disabled':'') + '>Далее</button></div>';
    return html;
  }
  function renderBody(d) {
    if (curTab === 'anticheat') return renderAnticheat(d);
    if (curTab === 'crashes') {
      const ls = d.launcherStatus || {};
      const crashes = d.crashes || [];
      const events = d.launcherEvents || [];
      const summary =
        '<div class="cmdos-lnch-bar">' +
          '<div><strong>Клиент:</strong> ' + clientSourceBadge(ls) + '</div>' +
          '<div><strong>Запусков через лаунчер:</strong> ' + Number(ls.totalLaunches || 0) + '</div>' +
          '<div><strong>Сигналы античита:</strong> ' + Number(ls.totalAnticheatFlags || 0) + '</div>' +
          '<div><strong>Последний пульс:</strong> ' + fmtDt(ls.lastLauncherSeenAt) + '</div>' +
          '<div><strong>Версия мода:</strong> ' + esc(ls.lastModVersion || '—') + '</div>' +
          '<div><strong>ОС:</strong> ' + esc(ls.lastOsInfo || '—') + '</div>' +
        '</div>';

      const crashHtml = crashes.length
        ? '<div class="cmdos-list">' + crashes.map(c => {
            const isAdmin = d.permissions?.isAdmin;
            const statusCtrl = isAdmin
              ? '<select class="cm-cr-sel" data-cmdos-cr-status="' + esc(c.id) + '">' +
                  Object.entries(CRASH_STATUS_RU).map(([k, v]) => '<option value="' + k + '"' + (c.status === k ? ' selected' : '') + '>' + v + '</option>').join('') +
                '</select>'
              : '<span class="cmdos-tag">' + esc(CRASH_STATUS_RU[c.status] || c.status) + '</span>';
            return '<div class="cmdos-row cmdos-row-crash">' +
              '<time>' + fmtDt(c.createdAt) + '</time>' +
              '<span class="cmdos-tag k-' + (c.kind === 'mod_error' ? 'mod_error' : 'crash') + '">' + esc(CRASH_KIND_RU[c.kind] || c.kind) + '</span>' +
              '<div class="cmdos-msg"><strong>' + esc(c.errorSummary) + '</strong>' +
                '<small>fp:' + esc(c.fingerprint) + ' · лаунчер: ' + esc(c.launcherVersion || '—') + ' · мод: ' + esc(c.modVersion || '—') + ' · код: ' + esc(c.exitCode ?? '—') + ' · ' + esc(c.osInfo || '') + '</small>' +
                '<div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:6px;align-items:center">' +
                  statusCtrl +
                  '<button type="button" class="cmdos-inline-btn" data-cmdos-crash-log="' + esc(c.id) + '">Открыть лог (' + Math.max(1, Math.round((c.logBytes || 0) / 1024)) + ' КБ)</button>' +
                '</div>' +
              '</div></div>';
          }).join('') + '</div>'
        : '<p style="font-size:12px;color:#8ca49b;margin:8px 0">Краш-логов и ошибок мода от этого игрока пока нет. (Сбор отправляется только после согласия игрока или с сервера.)</p>';

      const evHtml = events.length
        ? '<h4 style="margin:14px 0 6px;font-size:12px;color:#9bb5aa;text-transform:uppercase">Последние события лаунчера (' + events.length + ')</h4>' +
          '<div class="cmdos-list" style="max-height:200px">' + events.slice(0, 15).map(ev =>
            '<div class="cmdos-row"><time>' + fmtDt(ev.createdAt) + '</time>' +
            '<span class="cmdos-tag k-launcher">' + esc(ev.eventType) + '</span>' +
            '<div class="cmdos-msg">Лаунчер v' + esc(ev.launcherVersion || '?') + ' · Мод ' + esc(ev.modVersion || '—') + ' · ' + esc(ev.osInfo || '') + '</div></div>'
          ).join('') + '</div>'
        : '';

      return summary + crashHtml + evHtml;
    }

    if (curTab === 'chat') {
      const rows = d.chat || [];
      if (!rows.length) return '<p style="font-size:12px;color:#8ca49b">Сообщений в чате из доступных логов сервера пока нет (или включён фильтр).</p>';
      return '<div class="cmdos-list">' + rows.map(r =>
        '<div class="cmdos-row"><time>' + esc(r.timeLabel || fmtDt(r.at)) + '</time><span class="cmdos-tag k-chat">ЧАТ</span>' +
        '<div class="cmdos-msg">' + esc(r.text) + '<small>' + esc(r.source) + '</small></div></div>'
      ).join('') + '</div>';
    }
    if (curTab === 'locations') {
      const locs = d.locations || [];
      const worlds = Object.entries(d.worldCounts || {}).map(([w, c]) => '<span class="cmdos-tag k-join">' + esc(w) + ': ' + c + '</span>').join(' ');
      if (!locs.length) return '<p style="font-size:12px;color:#8ca49b">Точек перемещения пока не записано.</p>';
      return (worlds ? '<div style="display:flex;flex-wrap:wrap;gap:6px;margin-bottom:8px">' + worlds + '</div>' : '') +
        '<div class="cmdos-list">' + locs.map(l =>
          '<div class="cmdos-row"><time>' + fmtDt(l.at) + '</time><span class="cmdos-tag k-location">' + esc(l.world) + '</span>' +
          '<div class="cmdos-msg"><strong>' + l.x + ', ' + l.y + ', ' + l.z + '</strong> <button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(l.tp) + '">Копировать /tp</button>' +
          '<small>' + esc(l.source) + '</small></div></div>'
        ).join('') + '</div>';
    }
    if (curTab === 'snapshots') {
      const snaps = d.snapshots || [];
      const invBtn = d.permissions?.canInventory
        ? '<div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:10px">' +
            '<button type="button" class="cmdos-act-btn is-good" data-cmdos-live-inv="1">Загрузить живой инвентарь с сервера</button>' +
            '<span id="cmdos-live-inv-msg" style="font-size:11px;color:#9bb5aa">Свежий снимок с игрового потока (если игрок онлайн).</span>' +
          '</div><div id="cmdos-live-inv-box"></div>'
        : '';
      if (!snaps.length) return invBtn + '<p style="font-size:12px;color:#8ca49b">Снимков инвентаря пока нет.</p>';
      return invBtn + '<div class="cmdos-list">' + snaps.map(s => {
        const hp = s.health != null && !isNaN(Number(s.health)) ? (Math.round(Number(s.health) * 10) / 10) : '—';
        return '<div class="cmdos-row"><time>' + fmtDt(s.at) + '</time><span class="cmdos-tag k-shop" title="' + esc(s.source || 'snap') + '">' + esc(s.source || 'snap') + '</span>' +
        '<div class="cmdos-msg">' + esc(s.world || '—') + ' (' + esc(s.x) + ', ' + esc(s.y) + ', ' + esc(s.z) + ') · HP ' + esc(hp) + ' · Еда ' + esc(s.food ?? '—') +
        '<small>АР инв: ' + esc(s.arInv ?? 0) + ' · Эндер: ' + esc(s.arEnder ?? 0) + ' · Размер: ' + esc(s.bytes || 0) + ' Б</small></div></div>';
      }).join('') + '</div>';
    }
    if (curTab === 'finance') {
      const f = d.finance || {};
      const p = d.player || {};
      const canEcon = Boolean(d.permissions?.canEconomy || window.CM6?.can?.('economy.manage'));
      const econForm = canEcon
        ? '<div class="cmdos-r127-box" style="margin-bottom:12px">' +
            '<h4>Начисление или списание (AR / CM)</h4>' +
            '<p class="cmdos-muted">Операция выполняется сразу с ключом идемпотентности и записывается в журнал аудита.</p>' +
            '<form id="cmdos-econ-form" class="cmdos-r127-row">' +
              '<select name="currency" aria-label="Валюта"><option value="AR">AR</option><option value="CM">CM</option></select>' +
              '<select name="op" aria-label="Операция"><option value="credit">Начислить (+)</option><option value="debit">Списать (−)</option></select>' +
              '<input name="amount" type="number" min="1" max="1000000" required placeholder="Сумма" style="width:120px">' +
              '<input name="reason" minlength="3" maxlength="180" required placeholder="Причина операции" style="flex:1;min-width:180px">' +
              '<label class="cmdos-chk-row"><input type="checkbox" name="visible" checked> Показать игроку</label>' +
              '<button type="submit" class="cm-adm-btn is-primary is-sm">Провести</button>' +
            '</form>' +
            '<div id="cmdos-econ-msg" class="cmdos-status-line" role="status"></div>' +
          '</div>'
        : '';
      const arOrd = (f.arOrders || []).map(o => '<div class="cmdos-row"><time>' + fmtDt(o.created_at) + '</time><span class="cmdos-tag k-shop">AR ЗАКАЗ</span><div class="cmdos-msg">' + esc(o.item_id) + ' · ' + esc(o.total) + ' AR<small>' + esc(o.status) + '</small></div></div>');
      const cmOrd = (f.cmOrders || []).map(o => '<div class="cmdos-row"><time>' + fmtDt(o.created_at) + '</time><span class="cmdos-tag k-finance">CM ЗАКАЗ</span><div class="cmdos-msg">' + esc(o.item_id) + ' · ' + esc(o.total) + ' CM<small>' + esc(o.status) + '</small></div></div>');
      const arLed = (f.arLedger || []).map(l => '<div class="cmdos-row"><time>' + fmtDt(l.created_at) + '</time><span class="cmdos-tag k-join">AR ' + esc(l.tx_type) + '</span><div class="cmdos-msg">' + esc(l.amount) + ' AR (после: ' + esc(l.balance_after) + ')<small>' + esc(l.actor || '') + '</small></div></div>');
      const cmLed = (f.cmLedger || []).map(l => '<div class="cmdos-row"><time>' + fmtDt(l.created_at) + '</time><span class="cmdos-tag k-audit">CM ЛЕДЖЕР</span><div class="cmdos-msg">' + esc(l.delta) + ' CM (после: ' + esc(l.balance_after) + ')<small>' + esc(l.reason || '') + ' · ' + esc(l.actor || '') + '</small></div></div>');
      const all = [...arOrd, ...cmOrd, ...arLed, ...cmLed];
      return econForm + (all.length
        ? '<div class="cmdos-list">' + all.join('') + '</div>'
        : '<p style="font-size:12px;color:#8ca49b">Заказов и финансовых операций пока нет.</p>');
    }
    if (curTab === 'tickets') {
      const tks = d.tickets || [];
      if (!tks.length) return '<p style="font-size:12px;color:#8ca49b">Обращений в поддержку нет.</p>';
      return '<div class="cmdos-list">' + tks.map(t =>
        '<div class="cmdos-row"><time>' + fmtDt(t.at) + '</time><span class="cmdos-tag k-ticket">' + esc(t.status) + '</span>' +
        '<div class="cmdos-msg"><strong>#' + esc(t.id.slice(0, 8)) + '</strong> ' + esc(t.title || 'Без темы') +
        '<small>' + esc(t.type || 'Обращение') + ' · приоритет: ' + esc(t.priority || 'normal') + '</small></div></div>'
      ).join('') + '</div>';
    }
    if (curTab === 'sessions') {
      const ses = d.sessions || [];
      if (!ses.length) return '<p style="font-size:12px;color:#8ca49b">Сессий сайта нет.</p>';
      return '<div class="cmdos-list">' + ses.map(s =>
        '<div class="cmdos-row"><time>' + fmtDt(s.createdAt) + '</time><span class="cmdos-tag ' + (s.revoked ? 'k-quit' : 'k-join') + '">' + (s.revoked ? 'Закрыта' : 'Активна') + '</span>' +
        '<div class="cmdos-msg">IP: ' + esc(s.ip || '—') + '<small>' + esc(s.device || '') + '</small></div></div>'
      ).join('') + '</div>';
    }
    if (curTab === 'actions') {
      const dis = d.permissions?.canModerate ? '' : ' disabled title="Нужно право модерации"';
      const disSrv = d.permissions?.canServer ? '' : ' disabled title="Нужно право владельца (server.manage)"';
      const p = d.player;
      return '<input class="cmdos-reason" id="cmdos-reason" placeholder="Причина действия (обязательно, попадёт в аудит)..." value="">' +
        '<div class="cmdos-search-row" style="margin-bottom:8px">' +
          '<select id="cmdos-dur" class="cmdos-select" aria-label="Длительность санкции">' +
            '<option value="0">Срок: по умолчанию / навсегда</option>' +
            '<option value="600000">10 минут</option>' +
            '<option value="3600000">1 час</option>' +
            '<option value="86400000">1 день</option>' +
            '<option value="604800000">7 дней</option>' +
            '<option value="2592000000">30 дней</option>' +
          '</select>' +
          '<input id="cmdos-title-msg" placeholder="Текст уведомления на экран (fun.title)...">' +
          '<button type="button" class="cmdos-act-btn is-good" data-cmdos-title="1"' + dis + '>Показать игроку</button>' +
        '</div>' +
        '<div id="cmdos-action-msg" style="font-size:12px;min-height:18px;margin-bottom:8px"></div>' +
        '<div class="cmdos-actions-grid">' +
          '<div class="cmdos-act-group"><h4>Модерация и доступ</h4><div class="cmdos-act-btns">' +
            [['warn','Варн','is-warn',dis],['mute','Мут','is-warn',dis],['jail','В тюрьму','is-warn',dis],['unjail','Выпустить','is-good',dis],['kick','Кик','is-danger',dis],['ban','Бан','is-danger',dis],['unban','Разбан','is-good',dis],['whitelist.add','+Вайтлист','is-good',disSrv],['whitelist.remove','-Вайтлист','is-danger',disSrv]].map(([a,l,c,dd]) =>
              '<button type="button" class="cmdos-act-btn ' + c + '" data-cmdos-act="' + a + '"' + dd + '>' + l + '</button>'
            ).join('') +
          '</div></div>' +
          '<div class="cmdos-act-group"><h4>Состояние и режим</h4><div class="cmdos-act-btns">' +
            [['heal','Вылечить','is-good'],['feed','Покормить','is-good'],['extinguish','Потушить',''],['effect.clear','Снять эффекты',''],['freeze','Заморозить','is-warn'],['unfreeze','Разморозить','is-good'],['fly','Полёт',''],['god','Бог',''],['kill','Убить','is-danger']].map(([a,l,c]) =>
              '<button type="button" class="cmdos-act-btn ' + c + '" data-cmdos-act="' + a + '"' + dis + '>' + l + '</button>'
            ).join('') +
            [['survival','Survival'],['creative','Creative'],['spectator','Spectator']].map(([m,l]) =>
              '<button type="button" class="cmdos-act-btn" data-cmdos-gm="' + m + '"' + dis + '>' + l + '</button>'
            ).join('') +
          '</div></div>' +
          '<div class="cmdos-act-group"><h4>Перемещение и ТП</h4><div class="cmdos-act-btns">' +
            [['tp.spawn','Спавн',''],['tp.bed','К кровати',''],['tp.up10','+10 вверх',''],['tp.random','Случайно','']].map(([a,l,c]) =>
              '<button type="button" class="cmdos-act-btn ' + c + '" data-cmdos-act="' + a + '"' + dis + '>' + l + '</button>'
            ).join('') +
          '</div>' +
          '<div class="cmdos-tp-row">' +
            '<input id="cmdos-tp-x" placeholder="X" value="' + esc(p.lastCoords ? p.lastCoords.split(',')[0].trim() : '0') + '">' +
            '<input id="cmdos-tp-y" placeholder="Y" value="' + esc(p.lastCoords ? p.lastCoords.split(',')[1].trim() : '72') + '">' +
            '<input id="cmdos-tp-z" placeholder="Z" value="' + esc(p.lastCoords ? p.lastCoords.split(',')[2].trim() : '0') + '">' +
            '<button type="button" class="cmdos-act-btn is-good" data-cmdos-tp="1"' + dis + '>ТП</button>' +
          '</div></div>' +
        '</div>';
    }
    const rows = d.timeline || [];
    const chips = Object.entries(d.counts || {}).sort((a, b) => (a[0] === 'all' ? -1 : b[0] === 'all' ? 1 : b[1] - a[1]));
    return '<div class="cmdos-tabs">' +
      chips.map(([k, n]) => '<button type="button" class="cmdos-tab ' + (curFilter === k ? 'active' : '') + '" data-cmdos-filter="' + esc(k) + '">' + esc(KIND_LABELS[k] || k) + ' (' + n + ')</button>').join('') +
      '</div>' +
      (rows.length
        ? '<div class="cmdos-list">' + rows.map(r =>
            '<div class="cmdos-row"><time>' + esc(fmtDt(r.at, r.timeLabel)) + '</time>' +
            '<span class="cmdos-tag k-' + esc(r.kind) + '">' + esc(KIND_LABELS[r.kind] || r.kind) + '</span>' +
            '<div class="cmdos-msg">' + esc(r.text) +
            '<small>' + esc([r.source, r.actor, r.world ? r.world + (r.x != null ? ' (' + r.x + ', ' + r.y + ', ' + r.z + ')' : '') : ''].filter(Boolean).join(' · ')) + '</small></div></div>'
          ).join('') + '</div>'
        : '<p style="font-size:12px;color:#8ca49b">По текущему фильтру событий не найдено.</p>');
  }

  function renderInto(host, d, isModal) {
    const p = d.player;
    const ls = d.launcherStatus || {};
    const lt = d.liveTelemetry || null;
    const crashCount = (d.crashes || []).length;
    const pendingGrants = Number(p.pendingGrantsCount || 0);
    const FALLBACK_HEAD = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8" shape-rendering="crispEdges"><rect width="8" height="8" fill="#b88463"/><rect width="8" height="2" fill="#3a2315"/><rect y="2" width="1" height="1" fill="#3a2315"/><rect x="7" y="2" width="1" height="1" fill="#3a2315"/><rect x="1" y="4" width="1" height="1" fill="#ffffff"/><rect x="2" y="4" width="1" height="1" fill="#46377b"/><rect x="5" y="4" width="1" height="1" fill="#46377b"/><rect x="6" y="4" width="1" height="1" fill="#ffffff"/><rect x="3" y="5" width="2" height="1" fill="#9a684d"/><rect x="2" y="6" width="4" height="1" fill="#6b4432"/><rect x="2" y="7" width="1" height="1" fill="#6b4432"/><rect x="5" y="7" width="1" height="1" fill="#6b4432"/></svg>');
    const headSrc = (p.minecraftUuid && p.minecraftName) ? ('/api/v6/skin/head/' + encodeURIComponent(p.minecraftName) + '?size=44') : FALLBACK_HEAD;
    host.className = 'cmdos-wrap';
    const topBar = isModal ? '' : (
      '<div class="cmdos-top-nav">' +
        '<a class="cmdos-back-link" href="#admin/players">← Все игроки</a>' +
        '<div class="cmdos-live-badges">' +
          (lt ? ('<span class="cmdos-pill-live">● Онлайн · ' + esc(lt.dim || 'overworld') + ' · HP ' + Math.round(Number(lt.hp || 20)) + ' · ' + Number(lt.ping || 0) + ' мс</span>') : '<span class="cmdos-tag">Оффлайн</span>') +
          (lt?.tripActive ? ('<button type="button" class="cmdos-pill-trip" data-cmdos-tab="narcotics">Трип: ' + esc(lt.tripName || lt.tripMode) + ' · ' + Number(lt.tripRemainingSec || 0) + 'с</button>') : '') +
          (lt?.vanished ? '<span class="cmdos-tag">Vanish</span>' : '') +
          (lt?.frozen ? '<span class="cmdos-tag k-anticheat">Заморожен</span>' : '') +
        '</div>' +
      '</div>'
    );
    host.innerHTML =
      topBar +
      '<div class="cmdos-head">' +
        '<div class="cmdos-id">' +
          '<img data-cm-head-fallback="1" src="' + esc(headSrc) + '" width="44" height="44" alt="" style="image-rendering:pixelated;border-radius:8px;border:1px solid rgba(255,255,255,.15)">' +
          '<div>' +
            '<h3><span class="cmdos-dot ' + (p.online ? 'is-on' : '') + '"></span>' + esc(p.minecraftName || p.name) + ' <span class="cmdos-tag">' + esc(p.role) + '</span> ' + clientSourceBadge(ls, p.online) + (p.online ? ' <span class="cmdos-tag k-join">В сети</span>' : '') + '</h3>' +
            '<div class="cmdos-sub">' +
              '<span>Логин: ' + esc(p.name) + '</span>' +
              (p.minecraftUuid ? '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(p.minecraftUuid) + '">UUID</button>' : '') +
              '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(p.minecraftName || p.name) + '">Ник</button>' +
              (p.lastCoords ? '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="/tp ' + esc(p.minecraftName || p.name) + ' ' + esc(p.lastCoords.replace(/,/g, '')) + '">Копировать /tp</button>' : '') +
            '</div>' +
          '</div>' +
        '</div>' +
        '<div class="cmdos-head-actions" style="display:flex;flex-wrap:wrap;gap:6px;align-items:center">' +
          (p.online && p.minecraftUuid ? '<a class="cmdos-inline-btn" href="#admin/world?focus=' + encodeURIComponent(p.minecraftUuid) + '">На карте</a>' : '') +
          (d.permissions?.isAdmin ? '<button type="button" class="cmdos-inline-btn" data-cm128-dossier-grant="1" data-cm128-grant-open="1" data-uid="' + esc(p.id) + '" data-name="' + esc(p.minecraftName || p.name) + '">+ Выдать предмет</button>' : '') +
          '<a class="cmdos-inline-btn" href="/api/v6/admin/players/' + encodeURIComponent(p.id) + '/dossier/export" target="_blank" rel="noopener">Экспорт JSON</a>' +
          '<button type="button" class="cmdos-inline-btn" data-cmdos-refresh="1">Обновить</button>' +
          (isModal ? '<button type="button" class="cmdos-act-btn is-danger" data-cmdos-close="1">Закрыть ×</button>' : '') +
        '</div>' +
      '</div>' +
      '<div class="cmdos-kpis">' +
        '<div class="cmdos-kpi"><small>Источник входа</small><strong>' + (ls.clientSource === 'launcher' ? 'Лаунчер' : ls.clientSource === 'mod_only' ? 'Только мод' : '—') + '</strong></div>' +
        '<div class="cmdos-kpi"><small>Краши / ошибки</small><strong style="color:' + (crashCount ? '#ff9c92' : '#eef5f2') + '">' + crashCount + '</strong></div>' +
        '<div class="cmdos-kpi"><small>Баланс AR</small><strong>' + Number(p.AR || 0).toLocaleString('ru-RU') + '</strong></div>' +
        '<div class="cmdos-kpi"><small>Баланс CM</small><strong>' + Number(p.CM || 0).toLocaleString('ru-RU') + '</strong></div>' +
        '<div class="cmdos-kpi"><small>Координаты</small><strong>' + esc(p.lastCoords || '—') + '</strong></div>' +
        '<div class="cmdos-kpi"><small>Всего записей</small><strong>' + Number(d.counts?.all || 0) + '</strong></div>' +
      '</div>' +
      '<div class="cmdos-tabs">' +
        [
          ['timeline','Полный лог (' + (d.counts?.all || 0) + ')'],
          ...((d.permissions?.canAccounts || d.permissions?.canRecovery || d.permissions?.canAnalytics || window.CM6?.can?.('accounts.manage')) ? [['account','Учётка и доступ']] : []),
          ['actions','Игровые действия'],
          ...(d.permissions?.isAdmin ? [['narcotics','Наркотики и трипы']] : []),
          ...(d.permissions?.isAdmin ? [['grants','Выдачи' + (pendingGrants ? ' (' + pendingGrants + ')' : '')]] : []),
          ...(d.permissions?.isAdmin && d.permissions?.canLogs ? [['grief','Гриф · Откат']] : []),
          ...(d.anticheatAttempts && d.permissions?.isAdmin && d.permissions?.canLogs ? [['anticheat','Античит (' + Number(d.anticheatAttempts.total || 0) + ')']] : []),
          ['finance','Экономика'],
          ['snapshots','Инвентарь (' + (d.snapshots?.length || 0) + ')'],
          ['crashes','Краши и лаунчер (' + crashCount + ')'],
          ['chat','Чат (' + (d.chat?.length || 0) + ')'],
          ['locations','Где был (' + (d.locations?.length || 0) + ')'],
          ['sessions','Сессии (' + (d.sessions?.length || 0) + ')'],
          ['tickets','Тикеты (' + (d.tickets?.length || 0) + ')'],
        ].map(([id, lbl]) =>
          '<button type="button" class="cmdos-tab ' + (curTab === id ? 'active' : '') + '" data-cmdos-tab="' + id + '">' + lbl + '</button>'
        ).join('') +
      '</div>' +
      ((curTab === 'timeline' || curTab === 'chat')
        ? '<div class="cmdos-search-row"><input id="cmdos-q" placeholder="Поиск по чату, командам, аудиту, координатам..." value="' + esc(curQuery) + '"><button type="button" class="cmdos-act-btn is-good" data-cmdos-search="1">Найти</button></div>'
        : '') +
      '<div id="cmdos-body">' + (curTab === 'account' || curTab === 'grief' || curTab === 'narcotics' || curTab === 'grants' ? '' : renderBody(d)) + '</div>';

    wireEvents(host, d);
    if (curTab === 'account') mountAccount(host, d);
    if (curTab === 'grief') mountGrief(host, d);
    if (curTab === 'narcotics') mountNarcotics(host, d);
    if (curTab === 'grants') mountGrants(host, d);
    if (curTab === 'snapshots') mountLiveInventoryInDossier(host, d);
    if (curTab === 'anticheat') mountGrimLiveInDossier(host, d);
    if (curTab === 'finance') wireEconomyForm(host, d);
  }

  async function mountGrants(host, d) {
    const box = host.querySelector('#cmdos-body');
    if (!box) return;
    const p = d.player || {};
    box.innerHTML = '<p class="cmdos-muted">Загружаем историю административных выдач…</p>';
    try {
      const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(p.id) + '/grants', { credentials: 'same-origin', cache: 'no-store' });
      const data = await r.json().catch(() => ({}));
      if (!box.isConnected) return;
      const grants = Array.isArray(data.grants) ? data.grants : [];
      const statusRu = { PENDING: 'Ожидает', DELIVERED: 'Выдано', CANCELLED: 'Отменено' };
      const statusCls = { PENDING: 'is-pending', DELIVERED: 'is-delivered', CANCELLED: 'is-cancelled' };
      const modeRu = { LAVKA: 'Лавка /cmshop', INVENTORY: 'Инвентарь', AUTO_ON_JOIN: 'Авто при входе' };
      box.innerHTML =
        '<div class="cmdos-grants-head">' +
          '<div style="font-size:12.5px;color:#9cb5ad">Все выдачи через админ-панель (' + grants.length + '). Ожидающие (PENDING) можно отменить до получения.</div>' +
          '<button type="button" class="cmdos-inline-btn" data-cm128-grant-open="1" data-uid="' + esc(p.id) + '" data-name="' + esc(p.minecraftName || p.name) + '">+ Новая выдача</button>' +
        '</div>' +
        '<div id="cmdos-grants-msg" class="cmdos-status-line" role="status"></div>' +
        (grants.length
          ? '<div class="cmdos-list">' + grants.map(g => {
              const st = String(g.status || 'PENDING').toUpperCase();
              const isPend = st === 'PENDING';
              return '<div class="cmdos-row">' +
                '<time>' + fmtDt(g.createdAt) + '</time>' +
                '<div><span class="cmdos-grant-status ' + (statusCls[st] || 'is-pending') + '">' + esc(statusRu[st] || st) + '</span></div>' +
                '<div class="cmdos-msg">' +
                  '<strong>' + esc(g.itemId) + ' ×' + Number(g.qty || 1) + '</strong> · ' + esc(modeRu[String(g.deliveryMode || '').toUpperCase()] || g.deliveryMode) +
                  '<small>Выдал: ' + esc(g.actor || '—') + (g.reason ? ' · ' + esc(g.reason) : '') + ' · ID: ' + esc(g.grantId) + '</small>' +
                  (isPend && d.permissions?.isAdmin
                    ? '<div style="margin-top:6px"><button type="button" class="cmdos-act-btn is-danger" data-cmdos-cancel-grant="' + esc(g.grantId) + '">Отменить выдачу</button></div>'
                    : '') +
                '</div></div>';
            }).join('') + '</div>'
          : '<p style="font-size:12px;color:#8ca49b">Записей административных выдач для этого игрока пока нет.</p>');

      box.querySelectorAll('[data-cmdos-cancel-grant]').forEach(btn => btn.addEventListener('click', async () => {
        const gid = btn.dataset.cmdosCancelGrant;
        const reason = window.prompt('Укажите причину отмены выдачи (3–200 символов):', 'Ошибочная выдача');
        if (!reason || reason.trim().length < 3) return;
        const msg = box.querySelector('#cmdos-grants-msg');
        btn.disabled = true;
        try {
          const tok = await csrf();
          const resp = await fetch('/api/v6/admin/players/' + encodeURIComponent(p.id) + '/grants/' + encodeURIComponent(gid) + '/cancel', {
            method: 'POST',
            credentials: 'same-origin',
            headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok },
            body: JSON.stringify({ reason: reason.trim() }),
          });
          const res = await resp.json().catch(() => ({}));
          if (!resp.ok) throw new Error(res?.detail?.message || res?.error?.message || res?.message || ('HTTP ' + resp.status));
          if (msg) { msg.className = 'cmdos-status-line'; msg.textContent = res.message || 'Выдача отменена.'; }
          mountGrants(host, d);
        } catch (e) {
          if (msg) { msg.className = 'cmdos-status-line is-err'; msg.textContent = e.message; }
          btn.disabled = false;
        }
      }));
    } catch (e) {
      if (box.isConnected) box.innerHTML = '<p style="color:#ff99a8">Ошибка загрузки выдач: ' + esc(e.message) + '</p>';
    }
  }

  async function mountLiveInventoryInDossier(host, d) {
    const invBox = host.querySelector('#cmdos-live-inv-box');
    const msg = host.querySelector('#cmdos-live-inv-msg');
    if (!invBox || !d.permissions?.canInventory) return;
    const p = d.player || {};
    if (!p.minecraftUuid) return;
    if (msg) { msg.style.color = '#9bb5aa'; msg.textContent = 'Загружаем живую сетку слотов…'; }
    try {
      const r = await fetch('/api/v6/admin/inventories/live?fresh=1', { credentials: 'same-origin', cache: 'no-store' });
      const data = await r.json().catch(() => ({}));
      if (!invBox.isConnected) return;
      const liveP = (data.players || []).find(x => String(x.uuid || '').toLowerCase() === String(p.minecraftUuid || '').toLowerCase());
      if (!liveP) {
        if (msg) { msg.style.color = '#8ca49b'; msg.textContent = 'Игрок сейчас оффлайн — доступны исторические снимки ниже.'; }
        return;
      }
      const renderSlot = window.CMAdminSlotEditor?.renderSlotCell;
      if (!renderSlot) return;
      const invBySlot = new Map((liveP.inventory || []).map(s => [Number(s.slot), s]));
      const ecBySlot = new Map((liveP.ender || []).map(s => [Number(s.slot), s]));
      const invMeta = { uid: p.id, name: p.minecraftName || p.name, container: 'inventory' };
      const ecMeta = { uid: p.id, name: p.minecraftName || p.name, container: 'ender' };
      const mainCells = [];
      for (let i = 9; i < 36; i++) mainCells.push(renderSlot(invBySlot.get(i), false, '', invMeta));
      for (let i = 0; i < 9; i++) mainCells.push(renderSlot(invBySlot.get(i), true, '', invMeta));
      const armorCells = [39, 38, 37, 36, 40].map(idx => renderSlot(invBySlot.get(idx), false, '', invMeta)).join('');
      const ecCells = [];
      for (let i = 0; i < 27; i++) ecCells.push(renderSlot(ecBySlot.get(i), false, '', ecMeta));
      if (msg) {
        msg.style.color = '#7ef2b2';
        msg.textContent = 'Онлайн · инвентарь ' + (liveP.invUsed || 0) + ' сл., эндер ' + (liveP.ecUsed || 0) + ' сл. (клик по слоту редактирует).';
      }
      invBox.innerHTML =
        '<div class="cmdos-inv-live-wrap">' +
          '<div class="cmdos-inv-live-head">' +
            '<strong>Живой инвентарь (кликни на предмет для удаления или правки количества)</strong>' +
            '<span class="cmdos-inv-live-hint">В руке: ' + esc(liveP.heldName || 'пусто') + '</span>' +
          '</div>' +
          '<div class="cm128-armor-row" style="margin-bottom:8px"><div class="cm128-armor-slots" title="Броня и левая рука">' + armorCells + '</div></div>' +
          '<div class="cm128-slot-grid" style="margin-bottom:12px">' + mainCells.join('') + '</div>' +
          '<div class="cmdos-inv-live-head"><strong>Эндер-сундук (' + (liveP.ecUsed || 0) + '/27)</strong></div>' +
          '<div class="cm128-slot-grid">' + ecCells.join('') + '</div>' +
        '</div>';
    } catch (_) {}
  }

  async function mountGrimLiveInDossier(host, d) {
    const box = host.querySelector('#cmdos-body');
    if (!box || !d.permissions?.isAdmin || !d.permissions?.canLogs) return;
    const p = d.player || {};
    if (!p.minecraftUuid) return;
    try {
      const r = await fetch('/api/v6/admin/alerts/live', { credentials: 'same-origin', cache: 'no-store' });
      const data = await r.json().catch(() => ({}));
      if (!box.isConnected || !data.available) return;
      const flags = (data.grim?.realtimeFlags || []).filter(f => String(f.playerUuid || '').toLowerCase() === String(p.minecraftUuid || '').toLowerCase());
      const br = data.grim?.bridge || {};
      const block = document.createElement('div');
      block.className = 'cmdos-lnch-bar';
      block.style.display = 'block';
      block.innerHTML =
        '<strong>GrimAC 2.3 · живой поток (R130 Compat)</strong> ' +
        '<span class="cmdos-tag ' + (flags.length ? 'k-anticheat' : 'k-join') + '">Флагов 5м: ' + flags.length + '</span> ' +
        '<span class="cmdos-tag">Подавлено FP эликсиров: ' + Number(br.suppressedFp || 0) + '</span>' +
        (flags.length
          ? '<div class="cmdos-list" style="margin-top:8px;max-height:180px">' + flags.map(f =>
              '<div class="cmdos-row"><time>' + esc(fmtDt(f.atMs)) + '</time><span class="cmdos-tag k-anticheat">' + esc(f.check) + '</span>' +
              '<div class="cmdos-msg">VL ' + Number(f.vl || 0).toFixed(1) + (f.verbose ? ' · ' + esc(f.verbose) : '') + '</div></div>'
            ).join('') + '</div>'
          : '<p style="margin:6px 0 0;font-size:12px;color:#8ca49b">Свежих реальных флагов GrimAC по этому игроку за 5 минут нет.</p>');
      box.prepend(block);
    } catch (_) {}
  }

  function wireEconomyForm(host, d) {
    const form = host.querySelector('#cmdos-econ-form');
    const msg = host.querySelector('#cmdos-econ-msg');
    if (!form || !msg) return;
    form.addEventListener('submit', async ev => {
      ev.preventDefault();
      const fd = new FormData(form);
      const currency = String(fd.get('currency') || 'AR');
      const op = String(fd.get('op') || 'credit');
      const amount = Math.max(1, Number(fd.get('amount') || 0));
      const reason = String(fd.get('reason') || '').trim();
      const btn = form.querySelector('button[type="submit"]');
      if (btn) btn.disabled = true;
      msg.className = 'cmdos-status-line';
      msg.textContent = 'Проводим операцию…';
      try {
        const tok = await csrf();
        const idem = 'econ-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10);
        const r = await fetch('/api/v6/admin/economy/credit', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok, 'X-Idempotency-Key': idem },
          body: JSON.stringify({
            minecraft_uuid: d.player.minecraftUuid || '',
            minecraft_name: d.player.minecraftName || d.player.name || '',
            currency,
            credit: op === 'credit' ? amount : 0,
            debit: op === 'debit' ? amount : 0,
            reason,
            visible_to_player: fd.get('visible') === 'on',
            idempotency_key: idem,
          }),
        });
        const data = await r.json().catch(() => ({}));
        if (!r.ok) throw new Error(data?.error?.message || data?.detail?.message || data?.message || ('HTTP ' + r.status));
        msg.textContent = `Операция проведена (${op === 'credit' ? '+' : '−'}${amount} ${currency}).`;
        form.reset();
        curData = await fetchDossier(d.player.id, curQuery, curFilter);
        renderInto(host, curData, !!host.closest('.cmdos-modal-bg'));
      } catch (e) {
        msg.className = 'cmdos-status-line is-err';
        msg.textContent = e.message;
        if (btn) btn.disabled = false;
      }
    });
  }

  async function mountNarcotics(host, d) {
    const box = host.querySelector('#cmdos-body');
    if (!box) return;
    const p = d.player || {};
    let selectedId = 'girion';
    let quality = 100;
    let durationSec = 0;
    let qty = 1;
    let reasonVal = 'Админ-управление эффектом';
    let liveData = null;

    const FALLBACK_CATALOG = [
      { id: 'feta', name: 'Фета', baseSec: 46, color: '#EAE6FF', perk: 'Скорость II, Спешка II, Прыжок II, шаг +0.5 блока', trip: 'Белый гиперфокус, стробо-ускорение и пискливый голос' },
      { id: 'kola', name: 'Кола', baseSec: 48, color: '#5AE8F2', perk: 'Грация дельфина, водное дыхание, быстрая подводная добыча', trip: 'Неоновые пузыри, водное эхо-реверб и лёгкий сёрф-крест' },
      { id: 'girion', name: 'Гирион', baseSec: 52, color: '#8F62FF', perk: 'Дальность стройки +2.5 блока, ночное зрение, медленное падение', trip: 'Ультрафиолетовый тоннель и приглушённый глубокий бас' },
      { id: 'sbp', name: 'СБП', baseSec: 45, color: '#F7D252', perk: 'Герой деревни, Удача II, Спешка II, Скорость I', trip: 'Золотая эйфория, каскад искр и звонкий перелив голоса' },
      { id: 'sos', name: 'СОС', baseSec: 42, color: '#FF5454', perk: 'Сила II, Сопротивление II, Поглощение II, анти-отбрасывание +55%', trip: 'Алый туннель титана, ритм сердца и громовой голос' },
      { id: 'drun', name: 'Друн', baseSec: 44, color: '#61E39C', perk: 'Скорость атаки +25%, невидимость на рывках, Скорость II', trip: 'Зеркальный мираж, плавный фазер и искажение горизонта' },
      { id: 'chups', name: 'Чупс', baseSec: 48, color: '#FF85C8', perk: 'Подсветка враждебных мобов в 28 блоках, Прыжок II, шаг +0.5', trip: 'Карамельный калейдоскоп, конфетти и скачки тональности' },
      { id: 'borshevik', name: 'Борщевик', baseSec: 50, color: '#78D442', perk: 'Снимает яд/иссушение, Регенерация II, магнит лута и опыта', trip: 'Изумрудные споры, органическое дыхание мира и хрип-эхо' },
      { id: 'ashveil', name: 'Пепельная вуаль', baseSec: 55, color: '#FF8B3D', perk: 'Огнестойкость, Сила I, огненная аура против ближних мобов', trip: 'Вулканические угли, марево жара и треск пламени' },
      { id: 'soulfire', name: 'Огонь душ', baseSec: 50, color: '#45E6FF', perk: 'Астральный радар существ в 36 блоках, ночное зрение, Регенерация', trip: 'Лазурный эфир, парящие души и кристальный хор' },
      { id: 'voidtear', name: 'Слеза пустоты', baseSec: 46, color: '#B36BFF', perk: 'Защита от падения, фазовый блинк (Shift + прыжок) и Скорость II', trip: 'Гравитационная линза Бездны и пространственное эхо' },
      { id: 'zhuzevo', name: 'Жужево', baseSec: 38, color: '#9BA84B', perk: 'Рулетка-джекпот: случайный мощный бафф каждые 8 с + Удачливость', trip: 'Болотный глюк, раскачка камеры и булькающий радио-эффект' },
    ];

    async function load() {
      box.innerHTML = '<p class="cmdos-muted">Загружаем живой статус эликсиров с игрового сервера…</p>';
      try {
        const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(p.id) + '/narcotics', {
          credentials: 'same-origin',
          cache: 'no-store',
        });
        liveData = await r.json().catch(() => ({}));
      } catch (e) {
        liveData = { available: false, reason: e.message, catalog: [] };
      }
      if (!box.isConnected) return;
      render();
    }

    function render() {
      const available = Boolean(liveData?.available);
      const st = liveData?.status || {};
      const online = Boolean(st.online);
      const activeTrip = Boolean(st.activeTrip);
      const catalog = (Array.isArray(liveData?.catalog) && liveData.catalog.length) ? liveData.catalog : FALLBACK_CATALOG;
      if (!catalog.some(c => c.id === selectedId) && catalog.length) selectedId = catalog[0].id;
      const picked = catalog.find(c => c.id === selectedId) || catalog[0];
      const canMod = Boolean(d.permissions?.canModerate || d.permissions?.isAdmin);
      const disOnline = (!available || !online || !canMod) ? ' disabled' : '';
      const disGive = (!available || !liveData?.linked || !canMod) ? ' disabled' : '';

      const statusBanner =
        '<div class="cmdos-narc-banner ' + (activeTrip ? 'is-active' : '') + '">' +
          '<div class="cmdos-narc-state">' +
            '<strong>' + (activeTrip
              ? ('Активный трип: ' + esc(st.tripName || st.tripId || st.tripMode) + ' · осталось ' + Number(st.remainingSec || 0) + ' с')
              : (online ? 'Игрок в сети · эффектов варки нет' : (available ? 'Игрок оффлайн · выдача предметов доступна' : 'Игровой сервер недоступен'))) +
            '</strong>' +
            '<span class="cmdos-narc-meta">' +
              (activeTrip ? ('Чистота ' + Number(st.grade || 0) + '% · ') : '') +
              'Резонанс / толерантность: ' + Number(st.resonanceLoad || 0) + '% (стадия ' + Number(st.resonanceStage || 0) + '/3)' +
            '</span>' +
          '</div>' +
          '<div class="cmdos-narc-quick">' +
            '<button type="button" class="cm-adm-btn is-sm" id="cmdos-narc-clear"' + disOnline + ' title="Снимает только эффекты эликсиров, сохраняя маяки и золотые яблоки">Снять эффект</button>' +
            '<button type="button" class="cm-adm-btn is-warn is-sm" id="cmdos-narc-detox"' + disOnline + ' title="Снимает трип и полностью обнуляет толерантность">Полный детокс</button>' +
            '<button type="button" class="cm-adm-btn is-sm" id="cmdos-narc-reload">Обновить</button>' +
          '</div>' +
        '</div>';

      const controlsHtml =
        '<div class="cmdos-r127-box cmdos-narc-panel">' +
          '<div class="cmdos-narc-picked">' +
            '<span class="cmdos-narc-swatch" style="background:' + esc(picked.color || '#8f62ff') + '"></span>' +
            '<div>' +
              '<strong>' + esc(picked.name) + '</strong>' +
              '<span class="cmdos-narc-picked-sub">Польза: ' + esc(picked.perk || '—') + '</span>' +
            '</div>' +
          '</div>' +
          '<div class="cmdos-narc-inputs">' +
            '<label class="cmdos-lbl">Чистота (%)<input type="number" id="cmdos-narc-qual" min="1" max="100" value="' + Number(quality) + '"></label>' +
            '<label class="cmdos-lbl">Срок, с (0 = авто)<input type="number" id="cmdos-narc-dur" min="0" max="300" value="' + Number(durationSec) + '"></label>' +
            '<label class="cmdos-lbl">Кол-во (шт.)<input type="number" id="cmdos-narc-qty" min="1" max="64" value="' + Number(qty) + '"></label>' +
            '<label class="cmdos-lbl cmdos-narc-reason-lbl">Причина (в журнал аудита)<input type="text" id="cmdos-narc-reason" minlength="3" maxlength="200" value="' + esc(reasonVal) + '" placeholder="Например: ивент / тест / компенсация"></label>' +
          '</div>' +
          '<div class="cmdos-narc-actions">' +
            '<button type="button" class="cm-adm-btn is-primary is-sm" id="cmdos-narc-apply"' + disOnline + '>Наложить эффект сейчас</button>' +
            '<button type="button" class="cm-adm-btn is-sm" id="cmdos-narc-give-inv"' + disGive + '>Выдать в инвентарь</button>' +
            '<button type="button" class="cm-adm-btn is-sm" id="cmdos-narc-give-lavka"' + disGive + '>Выдать в Лавку</button>' +
          '</div>' +
          '<div id="cmdos-narc-msg" class="cmdos-status-line" role="status"></div>' +
        '</div>';

      const cardsHtml =
        '<div class="cmdos-narc-grid">' +
          catalog.map(item => {
            const isSel = item.id === selectedId;
            return '<button type="button" class="cmdos-narc-card ' + (isSel ? 'is-selected' : '') + '" data-cmdos-narc-pick="' + esc(item.id) + '">' +
              '<div class="cmdos-narc-card-top">' +
                '<span class="cmdos-narc-swatch" style="background:' + esc(item.color || '#3ee89e') + '"></span>' +
                '<strong>' + esc(item.name) + '</strong>' +
                '<span class="cmdos-narc-sec">' + Number(item.baseSec || 45) + 'с</span>' +
              '</div>' +
              '<p class="cmdos-narc-perk"><b>Польза:</b> ' + esc(item.perk || 'Усиленный эффект') + '</p>' +
              '<p class="cmdos-narc-trip"><b>Трип:</b> ' + esc(item.trip || 'Уникальный визуал и звук') + '</p>' +
            '</button>';
          }).join('') +
        '</div>';

      box.innerHTML = statusBanner + controlsHtml + cardsHtml;
      wireControls();
    }

    function readInputs() {
      quality = Math.max(1, Math.min(100, Number(box.querySelector('#cmdos-narc-qual')?.value || 100)));
      durationSec = Math.max(0, Math.min(300, Number(box.querySelector('#cmdos-narc-dur')?.value || 0)));
      qty = Math.max(1, Math.min(64, Number(box.querySelector('#cmdos-narc-qty')?.value || 1)));
      reasonVal = String(box.querySelector('#cmdos-narc-reason')?.value || '').trim();
      return { quality, durationSec, qty, reason: reasonVal };
    }

    async function postNarc(path, body) {
      const msg = box.querySelector('#cmdos-narc-msg');
      if (body.reason.length < 3) {
        msg.className = 'cmdos-status-line is-err';
        msg.textContent = 'Укажите причину (минимум 3 символа).';
        return;
      }
      msg.className = 'cmdos-status-line';
      msg.textContent = 'Отправляем команду на игровой сервер…';
      try {
        const tok = await csrf();
        const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(p.id) + path, {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok },
          body: JSON.stringify(body),
        });
        const res = await r.json().catch(() => ({}));
        if (!r.ok) throw new Error(res?.detail?.message || res?.error?.message || res?.message || ('HTTP ' + r.status));
        if (res.trip && liveData) liveData.status = res.trip;
        render();
        const m2 = box.querySelector('#cmdos-narc-msg');
        if (m2) {
          m2.className = 'cmdos-status-line';
          m2.textContent = res.message || 'Выполнено.';
        }
        if (window.CM?.toast) window.CM.toast(res.message || 'Готово.', false);
      } catch (e) {
        msg.className = 'cmdos-status-line is-err';
        msg.textContent = e.message;
      }
    }

    function wireControls() {
      box.querySelector('#cmdos-narc-reload')?.addEventListener('click', load);
      box.querySelectorAll('[data-cmdos-narc-pick]').forEach(btn => {
        btn.addEventListener('click', () => {
          readInputs();
          selectedId = btn.dataset.cmdosNarcPick;
          render();
        });
      });
      box.querySelector('#cmdos-narc-apply')?.addEventListener('click', () => {
        const v = readInputs();
        void postNarc('/narcotics/apply', { drugId: selectedId, durationSec: v.durationSec, quality: v.quality, reason: v.reason });
      });
      box.querySelector('#cmdos-narc-clear')?.addEventListener('click', () => {
        const v = readInputs();
        void postNarc('/narcotics/clear', { fullDetox: false, reason: v.reason });
      });
      box.querySelector('#cmdos-narc-detox')?.addEventListener('click', () => {
        const v = readInputs();
        void postNarc('/narcotics/clear', { fullDetox: true, reason: v.reason });
      });
      box.querySelector('#cmdos-narc-give-inv')?.addEventListener('click', () => {
        const v = readInputs();
        void postNarc('/narcotics/give', { drugId: selectedId, qty: v.qty, quality: v.quality, deliveryMode: 'inventory', offlineFallback: 'auto_on_join', reason: v.reason });
      });
      box.querySelector('#cmdos-narc-give-lavka')?.addEventListener('click', () => {
        const v = readInputs();
        void postNarc('/narcotics/give', { drugId: selectedId, qty: v.qty, quality: v.quality, deliveryMode: 'lavka', offlineFallback: 'lavka', reason: v.reason });
      });
    }

    load();
  }

  async function mountGrief(host, d) {
    const box = host.querySelector('#cmdos-body');
    if (!box) return;
    const saved = window.CMAdminStateAPI?.load?.() || {};
    let minutes = Number(saved.griefMinutes || 1440);
    let mode = String(saved.griefMode || 'all');

    async function load() {
      box.innerHTML = '<p style="font-size:12px;color:#9bb5aa">Запрашиваем журнал грифа с игрового сервера Fabric R127…</p>';
      try {
        const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(d.player.id) + '/grief?minutes=' + encodeURIComponent(minutes) + '&limit=80', {
          credentials: 'same-origin',
          cache: 'no-store',
        });
        const g = await r.json().catch(() => ({}));
        if (!box.isConnected) return;

        const controls =
          '<div class="cmdos-r127-box" style="margin-bottom:12px">' +
            '<div class="cmdos-r127-row" style="justify-content:space-between">' +
              '<h4>Умный инспектор и 2-фазный откат грифа (R127)</h4>' +
              '<div class="cmdos-r127-row">' +
                '<select id="cmdos-grief-min" aria-label="Период анализа">' +
                  [[60, '1 час'], [360, '6 часов'], [1440, '24 часа'], [4320, '3 дня'], [10080, '7 дней'], [43200, '30 дней']].map(([m, lbl]) =>
                    '<option value="' + m + '"' + (minutes === m ? ' selected' : '') + '>' + lbl + '</option>'
                  ).join('') +
                '</select>' +
                '<button type="button" class="cm-adm-btn is-sm" id="cmdos-grief-reload">Обновить</button>' +
              '</div>' +
            '</div>' +
            '<p class="cmdos-muted">Фиксирует сломанные/поставленные блоки, взрывы TNT/криперов, разлив лавы и огня, инструмент и содержимое сундуков/шалкеров (SNBT).</p>' +
          '</div>';

        if (!g.available) {
          box.innerHTML = controls + '<div class="cmdos-r127-box"><p class="cmdos-muted">' + esc(g.reason || 'Сервер Fabric R127 недоступен.') + '</p></div>';
          wireGriefControls();
          return;
        }

        const hs = g.hotspot || null;
        const hsTp = hs ? `/tp ${hs.x} ${hs.y} ${hs.z}` : '';
        const kpis =
          '<div class="cmdos-grief-kpis">' +
            '<div class="cmdos-grief-kpi"><small>Всего событий</small><strong>' + Number(g.totalEvents || 0) + '</strong></div>' +
            '<div class="cmdos-grief-kpi"><small>Сломано</small><strong>' + Number(g.broken || 0) + '</strong></div>' +
            '<div class="cmdos-grief-kpi"><small>Поставлено</small><strong>' + Number(g.placed || 0) + '</strong></div>' +
            '<div class="cmdos-grief-kpi"><small>Взрывы</small><strong>' + Number(g.explosions || 0) + '</strong></div>' +
            '<div class="cmdos-grief-kpi"><small>Лава / огонь / TNT</small><strong style="color:' + (g.hazards ? '#ff9c92' : '#eef5f2') + '">' + Number(g.hazards || 0) + '</strong></div>' +
            '<div class="cmdos-grief-kpi"><small>Сундуки (NBT)</small><strong style="color:#f6d58b">' + Number(g.containers || 0) + '</strong></div>' +
          '</div>' +
          '<div class="cmdos-r127-row" style="margin-bottom:12px;font-size:12px;color:#b8c7d8">' +
            '<span><strong>Инструменты / причины:</strong> ' + esc(g.toolsSummary || 'нет') + '</span>' +
            (hs ? ' · <span><strong>Очаг:</strong> ' + esc(hs.dim) + ' (' + hs.x + ', ' + hs.y + ', ' + hs.z + ')</span> <button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(hsTp) + '">Копировать /tp</button>' : '') +
          '</div>';

        const rollbackBox = d.permissions?.canModerate
          ? '<form id="cmdos-grief-rb-form" class="cmdos-r127-box" style="margin-bottom:12px">' +
              '<h4>Выполнить умный 2-фазный откат с сайта</h4>' +
              '<p class="cmdos-muted">Фаза 1 восстанавливает опорные блоки и сундуки с содержимым (NBT); Фаза 2 возвращает факелы, таблички, двери, редстоун и убирает лаву/TNT.</p>' +
              '<div class="cmdos-r127-row">' +
                '<select name="mode" id="cmdos-grief-mode" aria-label="Режим отката">' +
                  [['all', 'Полный откат (блоки + сундуки + лава/TNT)'], ['hazards', 'Только убрать лаву, огонь и TNT'], ['breaks', 'Только восстановить сломанное'], ['places', 'Только убрать поставленное']].map(([k, v]) =>
                    '<option value="' + k + '"' + (mode === k ? ' selected' : '') + '>' + v + '</option>'
                  ).join('') +
                '</select>' +
                '<input name="reason" minlength="5" maxlength="200" required placeholder="Причина отката (5–200 символов)" style="flex:1;min-width:200px">' +
              '</div>' +
              '<div class="cmdos-r127-row" style="justify-content:space-between">' +
                '<label class="cmdos-chk-row"><input type="checkbox" name="confirmed" required> Подтверждаю изменение блоков в мире</label>' +
                '<button type="submit" class="cm-adm-btn is-danger is-sm">Откатить ущерб</button>' +
              '</div>' +
              '<div id="cmdos-grief-rb-msg" class="cmdos-status-line" role="status"></div>' +
            '</form>'
          : '';

        const rec = Array.isArray(g.recent) ? g.recent : [];
        const listHtml = rec.length
          ? '<div class="cmdos-list">' + rec.map(ev => {
              const tp = `/tp ${ev.x} ${ev.y} ${ev.z}`;
              const tagCls = ev.action === 'EXPLODE' || ev.action === 'LAVA' || ev.action === 'FIRE' ? 'k-anticheat' : (ev.action === 'BREAK' ? 'k-quit' : 'k-join');
              return '<div class="cmdos-row">' +
                '<time>' + fmtDt(ev.ts) + '</time>' +
                '<span class="cmdos-tag ' + tagCls + '">' + esc(ev.action) + (ev.hasNbt ? ' · NBT' : '') + '</span>' +
                '<div class="cmdos-msg"><strong>' + esc(ev.beforeBlock) + ' → ' + esc(ev.afterBlock) + '</strong> · чем: ' + esc(ev.tool || '—') +
                  ' <button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(tp) + '">/tp ' + ev.x + ' ' + ev.y + ' ' + ev.z + '</button>' +
                  '<small>' + esc(ev.dim) + ' · ' + esc(ev.actorName) + '</small>' +
                '</div></div>';
            }).join('') + '</div>'
          : '<p style="font-size:12px;color:#8ca49b">За выбранный период записей в журнале грифа нет.</p>';

        box.innerHTML = controls + kpis + rollbackBox + listHtml;
        wireGriefControls();
      } catch (e) {
        box.innerHTML = '<p style="color:#ff99a8">Ошибка инспекции грифа: ' + esc(e.message) + '</p>';
      }
    }

    function wireGriefControls() {
      box.querySelector('#cmdos-grief-min')?.addEventListener('change', ev => {
        minutes = Number(ev.currentTarget.value || 1440);
        window.CMAdminStateAPI?.save?.({ griefMinutes: minutes });
        load();
      });
      box.querySelector('#cmdos-grief-reload')?.addEventListener('click', load);
      box.querySelector('#cmdos-grief-mode')?.addEventListener('change', ev => {
        mode = ev.currentTarget.value || 'all';
        window.CMAdminStateAPI?.save?.({ griefMode: mode });
      });
      box.querySelectorAll('[data-cmdos-copy]').forEach(b => b.addEventListener('click', () => copy(b.dataset.cmdosCopy, b)));
      box.querySelector('#cmdos-grief-rb-form')?.addEventListener('submit', async ev => {
        ev.preventDefault();
        const f = ev.currentTarget;
        const fd = new FormData(f);
        const btn = f.querySelector('button[type="submit"]');
        const msg = box.querySelector('#cmdos-grief-rb-msg');
        if (btn) btn.disabled = true;
        msg.className = 'cmdos-status-line';
        msg.textContent = 'Отправляем запрос отката на игровой сервер…';
        try {
          const tok = await csrf();
          const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(d.player.id) + '/grief/rollback', {
            method: 'POST',
            credentials: 'same-origin',
            headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok },
            body: JSON.stringify({
              minutes,
              mode: String(fd.get('mode') || 'all'),
              reason: String(fd.get('reason') || '').trim(),
              confirmed: fd.get('confirmed') === 'on',
            }),
          });
          const res = await r.json().catch(() => ({}));
          if (!r.ok) throw new Error(res?.error?.message || res?.detail?.message || res?.message || ('HTTP ' + r.status));
          msg.textContent = res.summary || `Откат выполнен: восстановлено ${res.restored || 0}, убрано ${res.cleared || 0}, сундуков: ${res.containers || 0}.`;
          f.reset();
        } catch (e) {
          msg.className = 'cmdos-status-line is-err';
          msg.textContent = e.message;
        } finally {
          if (btn) btn.disabled = false;
        }
      });
    }

    load();
  }

  async function mountAccount(host, d) {
    const box = host.querySelector('#cmdos-body');
    if (!box) return;
    const p = d.player || {};
    const perms = d.permissions || {};
    const base = '/api/v6/admin/accounts/' + encodeURIComponent(p.id);
    const canAccounts = Boolean(perms.canAccounts || window.CM6?.can?.('accounts.manage'));
    const canRecovery = Boolean(perms.canRecovery || window.CM6?.can?.('recovery.manage'));
    const canAnalytics = Boolean(perms.canAnalytics || window.CM6?.can?.('analytics.read'));

    async function reqJson(url, method = 'GET', body) {
      const headers = { Accept: 'application/json' };
      if (body !== undefined) {
        headers['Content-Type'] = 'application/json';
        headers['X-CSRF-Token'] = await csrf();
      }
      const r = await fetch(url, {
        method,
        headers,
        credentials: 'same-origin',
        cache: 'no-store',
        ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
      });
      const data = await r.json().catch(() => ({}));
      if (!r.ok) throw Error(data.error?.message || data.detail?.message || data.message || ('HTTP ' + r.status));
      return data;
    }

    let account = {
      displayName: p.displayName || p.name || '',
      email: p.email || '',
      emailVerified: Boolean(p.emailVerified),
      minecraftName: p.minecraftName || '',
    };
    if (canAccounts && !p.gameOnly) {
      try { account = await reqJson(base + '/contact'); } catch (_) {}
    }
    if (!box.isConnected) return;

    const ex = p.exclusions || { money: false, activity: false, registration: false };
    const isBlocked = !p.enabled || (p.blockedUntil && Number(p.blockedUntil) > Date.now());
    const ROLES = [
      ['player', 'Игрок'],
      ['helper', 'Хелпер'],
      ['moderator', 'Модератор'],
      ['junior_admin', 'Мл. администратор'],
      ['admin', 'Администратор'],
      ['owner', 'Владелец'],
    ];

    box.innerHTML =
      '<div id="cmdos-account-status" class="cmdos-status-line" role="status" style="margin-bottom:8px"></div>' +
      '<div class="cmdos-r127-grid">' +
        (canAccounts && !p.gameOnly ? (
          '<form id="cmdos-role-form" class="cmdos-r127-box">' +
            '<h4>Роль и доступ к сайту</h4>' +
            '<p class="cmdos-muted">Текущий статус: <strong>' + (isBlocked ? 'Заблокирован' : 'Активен') + '</strong>' + (p.blockedReason ? ' · ' + esc(p.blockedReason) : '') + '</p>' +
            '<label class="cmdos-lbl">Роль учётной записи<select name="role">' +
              ROLES.map(([k, v]) => '<option value="' + k + '"' + (p.role === k ? ' selected' : '') + '>' + v + '</option>').join('') +
            '</select></label>' +
            '<label class="cmdos-lbl">Причина изменения роли<input name="reason" minlength="3" maxlength="200" required placeholder="Укажите причину"></label>' +
            '<button type="submit" class="cm-adm-btn is-primary is-sm">Сохранить роль</button>' +
          '</form>' +
          '<form id="cmdos-webban-form" class="cmdos-r127-box">' +
            '<h4>Веб-блокировка учётной записи</h4>' +
            '<p class="cmdos-muted">Блокирует вход на сайт и завершает активные сессии. Высших администраторов заблокировать невозможно.</p>' +
            '<label class="cmdos-lbl">Срок блокировки<select name="days">' +
              '<option value="0">Навсегда (до ручного снятия)</option>' +
              '<option value="1">1 день</option>' +
              '<option value="7">7 дней</option>' +
              '<option value="30">30 дней</option>' +
            '</select></label>' +
            '<label class="cmdos-lbl">Причина<input name="reason" minlength="3" maxlength="200" required placeholder="Причина блокировки или снятия"></label>' +
            '<div class="cmdos-r127-row">' +
              '<button type="submit" data-ban-mode="block" class="cm-adm-btn is-danger is-sm">Заблокировать</button>' +
              '<button type="submit" data-ban-mode="unblock" class="cm-adm-btn is-primary is-sm">Разблокировать</button>' +
            '</div>' +
          '</form>'
        ) : '') +

        (canRecovery && !p.gameOnly ? (
          '<div class="cmdos-r127-box">' +
            '<h4>Безопасность и восстановление</h4>' +
            '<p class="cmdos-muted">Сброс пароля сайта, отзыв всех сессий и снятие защиты от перебора (throttle).</p>' +
            '<label class="cmdos-lbl">Причина операции<input id="cmdos-rec-reason" minlength="3" maxlength="200" placeholder="Например: обращение владельца аккаунта"></label>' +
            '<label class="cmdos-lbl">Новый пароль сайта (для сброса, от 10 символов)<input id="cmdos-rec-pw" type="password" minlength="10" maxlength="128" autocomplete="new-password"></label>' +
            '<div class="cmdos-r127-row">' +
              '<button type="button" class="cm-adm-btn is-warn is-sm" data-rec-act="password.reset">Сбросить пароль сайта</button>' +
              '<button type="button" class="cm-adm-btn is-sm" data-rec-act="sessions.revoke">Завершить все сессии</button>' +
              '<button type="button" class="cm-adm-btn is-sm" data-rec-act="login.unlock">Снять лимит входа</button>' +
            '</div>' +
          '</div>'
        ) : '') +

        (canAnalytics && !p.gameOnly ? (
          '<form id="cmdos-excl-form" class="cmdos-r127-box">' +
            '<h4>Исключения из статистики</h4>' +
            '<p class="cmdos-muted">Скрыть тестовый или служебный аккаунт из бизнес-отчётов без влияния на сам аккаунт.</p>' +
            '<label class="cmdos-chk-row"><input type="checkbox" name="money"' + (ex.money ? ' checked' : '') + '> Исключить балансы и деньги</label>' +
            '<label class="cmdos-chk-row"><input type="checkbox" name="activity"' + (ex.activity ? ' checked' : '') + '> Исключить активность и входы</label>' +
            '<label class="cmdos-chk-row"><input type="checkbox" name="registration"' + (ex.registration ? ' checked' : '') + '> Исключить регистрации и привязки</label>' +
            '<button type="submit" class="cm-adm-btn is-sm">Сохранить исключения</button>' +
          '</form>'
        ) : '') +

        (canAccounts && !p.gameOnly ? (
          '<form id="cmdos-contact" class="cmdos-r127-box">' +
            '<h4>Контакты и имя профиля</h4>' +
            '<label class="cmdos-lbl">Имя профиля<input name="displayName" required maxlength="32" value="' + esc(account.displayName) + '"></label>' +
            '<label class="cmdos-lbl">Почта<input type="email" name="email" required value="' + esc(account.email) + '"></label>' +
            '<p class="cmdos-muted">' + (account.emailVerified ? 'Почта подтверждена.' : 'Почта не подтверждена.') + ' При смене адреса сессии сбрасываются.</p>' +
            '<label class="cmdos-lbl">Причина<input name="reason" minlength="3" required></label>' +
            '<label class="cmdos-chk-row"><input type="checkbox" name="confirmed" required> Подтвердить изменение</label>' +
            '<button type="submit" class="cm-adm-btn is-sm">Сохранить контакты</button>' +
          '</form>' +
          (account.minecraftName ? (
            '<form id="cmdos-game-password" class="cmdos-r127-box">' +
              '<h4>Игровой пароль (/login)</h4>' +
              '<p class="cmdos-muted">Игрок должен выйти с сервера. Пароль сайта не изменится, сессии лаунчера завершатся.</p>' +
              '<label class="cmdos-lbl">Новый игровой пароль<input type="password" name="newGamePassword" minlength="8" maxlength="64" required autocomplete="new-password"></label>' +
              '<label class="cmdos-lbl">Повтори пароль<input type="password" name="repeatPassword" minlength="8" maxlength="64" required autocomplete="new-password"></label>' +
              '<label class="cmdos-lbl">Причина<input name="reason" minlength="3" required></label>' +
              '<label class="cmdos-chk-row"><input type="checkbox" name="confirmed" required> Подтвердить смену</label>' +
              '<button type="submit" class="cm-adm-btn is-warn is-sm">Сменить игровой пароль</button>' +
            '</form>'
          ) : '') +
          '<form id="cmdos-letter" class="cmdos-r127-box" style="grid-column:1/-1">' +
            '<h4>Официальное письмо от CopiMine</h4>' +
            '<p class="cmdos-muted">Отправка доступна только на подтверждённый адрес с обязательным предпросмотром.</p>' +
            '<div class="cmdos-r127-row">' +
              '<label class="cmdos-lbl" style="flex:1;min-width:200px">Тема<input name="subject" required maxlength="160"></label>' +
              '<label class="cmdos-lbl" style="flex:1;min-width:200px">Причина<input name="reason" minlength="3" required></label>' +
            '</div>' +
            '<label class="cmdos-lbl">Текст письма<textarea name="body" required maxlength="8000" rows="4"></textarea></label>' +
            '<div><button type="submit" class="cm-adm-btn is-sm"' + (account.emailVerified ? '' : ' disabled') + '>Предпросмотр письма</button></div>' +
            '<div id="cmdos-letter-preview"></div>' +
          '</form>'
        ) : '') +
      '</div>';

    const status = box.querySelector('#cmdos-account-status');
    const setMsg = (txt, isErr) => {
      status.className = 'cmdos-status-line' + (isErr ? ' is-err' : '');
      status.textContent = txt;
    };

    box.querySelector('#cmdos-role-form')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const f = ev.currentTarget, btn = f.querySelector('button[type="submit"]');
      const fd = new FormData(f);
      btn.disabled = true;
      try {
        await reqJson(base, 'PATCH', {
          role: String(fd.get('role') || p.role),
          enabled: Boolean(p.enabled),
          reason: String(fd.get('reason') || '').trim(),
        });
        setMsg('Роль обновлена, сессии игрока сброшены.', false);
        curData = await fetchDossier(p.id, curQuery, curFilter);
        renderInto(host, curData, !!host.closest('.cmdos-modal-bg'));
      } catch (e) { setMsg(e.message, true); btn.disabled = false; }
    });

    let banMode = 'block';
    box.querySelectorAll('[data-ban-mode]').forEach(b => b.addEventListener('click', () => { banMode = b.dataset.banMode; }));
    box.querySelector('#cmdos-webban-form')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const f = ev.currentTarget;
      const fd = new FormData(f);
      const days = Number(fd.get('days') || 0);
      const until = (banMode === 'block' && days > 0) ? Math.floor(Date.now() / 1000) + days * 86400 : 0;
      try {
        await reqJson('/api/v7/ban', 'POST', {
          id: p.id,
          blocked: banMode === 'block',
          until,
          reason: String(fd.get('reason') || '').trim(),
        });
        setMsg(banMode === 'block' ? 'Учётная запись заблокирована.' : 'Блокировка снята.', false);
        curData = await fetchDossier(p.id, curQuery, curFilter);
        renderInto(host, curData, !!host.closest('.cmdos-modal-bg'));
      } catch (e) { setMsg(e.message, true); }
    });

    box.querySelectorAll('[data-rec-act]').forEach(btn => btn.addEventListener('click', async () => {
      const action = btn.dataset.recAct;
      const reason = String(box.querySelector('#cmdos-rec-reason')?.value || '').trim();
      const newPassword = String(box.querySelector('#cmdos-rec-pw')?.value || '');
      if (reason.length < 3) { setMsg('Укажите причину (минимум 3 символа).', true); return; }
      if (action === 'password.reset' && newPassword.length < 10) { setMsg('Новый пароль сайта: минимум 10 символов.', true); return; }
      btn.disabled = true;
      try {
        const res = await reqJson('/api/v7/recovery', 'POST', {
          player: p.id,
          action,
          reason,
          ...(action === 'password.reset' ? { newPassword } : {}),
        });
        setMsg(res.message || 'Операция восстановления выполнена.', false);
        if (action === 'password.reset') { const pwEl = box.querySelector('#cmdos-rec-pw'); if (pwEl) pwEl.value = ''; }
      } catch (e) { setMsg(e.message, true); }
      finally { btn.disabled = false; }
    }));

    box.querySelector('#cmdos-excl-form')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const f = ev.currentTarget, btn = f.querySelector('button[type="submit"]');
      const fd = new FormData(f);
      btn.disabled = true;
      try {
        await reqJson('/api/v6/admin/stats/exclusions', 'POST', {
          playerId: p.id,
          kinds: {
            money: fd.get('money') === 'on',
            activity: fd.get('activity') === 'on',
            registration: fd.get('registration') === 'on',
          },
        });
        setMsg('Исключения из статистики сохранены.', false);
        curData = await fetchDossier(p.id, curQuery, curFilter);
      } catch (e) { setMsg(e.message, true); }
      finally { btn.disabled = false; }
    });

    box.querySelector('#cmdos-contact')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const f = ev.currentTarget, btn = f.querySelector('button[type="submit"]');
      const fields = Object.fromEntries(new FormData(f));
      btn.disabled = true;
      try {
        await reqJson(base + '/contact', 'PATCH', { ...fields, confirmed: fields.confirmed === 'on' });
        setMsg('Контактные данные сохранены.', false);
        curData = await fetchDossier(p.id, curQuery, curFilter);
        renderInto(host, curData, !!host.closest('.cmdos-modal-bg'));
      } catch (e) { setMsg(e.message, true); btn.disabled = false; }
    });

    box.querySelector('#cmdos-game-password')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const f = ev.currentTarget, fields = Object.fromEntries(new FormData(f)), btn = f.querySelector('button[type="submit"]');
      if (fields.newGamePassword !== fields.repeatPassword) { setMsg('Игровые пароли не совпадают.', true); return; }
      btn.disabled = true;
      try {
        const r = await reqJson(base + '/game-password', 'POST', {
          newGamePassword: fields.newGamePassword,
          reason: fields.reason,
          confirmed: fields.confirmed === 'on',
        });
        f.reset();
        setMsg(r.message || 'Игровой пароль изменён.', false);
      } catch (e) { setMsg(e.message, true); }
      finally { btn.disabled = false; }
    });

    box.querySelector('#cmdos-letter')?.addEventListener('submit', async ev => {
      ev.preventDefault();
      const form = ev.currentTarget, btn = form.querySelector('button[type="submit"]'), payload = Object.fromEntries(new FormData(form));
      btn.disabled = true;
      try {
        const preview = await reqJson(base + '/mail/preview', 'POST', payload);
        const panel = box.querySelector('#cmdos-letter-preview');
        panel.replaceChildren();
        const pre = document.createElement('pre');
        pre.style.whiteSpace = 'pre-wrap';
        pre.style.background = '#090d13';
        pre.style.padding = '10px 12px';
        pre.style.borderRadius = '8px';
        pre.style.fontSize = '12px';
        pre.textContent = 'От: ' + preview.sender + '\nКому: ' + preview.recipient + '\nТема: ' + preview.subject + '\n\n' + preview.body + '\n\nВходящие ответы не обслуживаются.';
        panel.append(pre);
        const send = document.createElement('button');
        send.className = 'cm-adm-btn is-primary is-sm';
        send.type = 'button';
        send.textContent = 'Подтвердить и отправить';
        panel.append(send);
        send.onclick = async () => {
          send.disabled = true;
          try {
            await reqJson(base + '/mail/send', 'POST', { ...payload, confirmation: preview.confirmation, confirmed: true });
            setMsg('Письмо поставлено в очередь.', false);
            panel.replaceChildren();
            form.reset();
          } catch (e) { setMsg(e.message, true); send.disabled = false; }
        };
        form.oninput = () => { panel.replaceChildren(); };
      } catch (e) { setMsg(e.message, true); }
      finally { btn.disabled = false; }
    });
  }

  function wireEvents(host, d) {
    host.querySelector('[data-r116-clear]')?.addEventListener('click',async ev=>{
      const btn=ev.currentTarget, result=host.querySelector('[data-r116-result]');
      const reason=host.querySelector('[data-r116-review]')?.value.trim()||'';
      if(reason.length<5){result.textContent='Укажите причину проверки.';return;}
      if(!window.confirm('Снять наблюдение? Предыдущие сигналы останутся, новый серверный сигнал снова откроет наблюдение.')) return;
      btn.disabled=true;
      try{
        const tok=await csrf(),player=d.player.id;
        const r=await fetch('/api/v6/admin/players/'+encodeURIComponent(player)+'/watchlist/clear',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json','X-CSRF-Token':tok},body:JSON.stringify({revision:d.serverWatch.watch.revision,reason,confirmed:true})});
        const data=await r.json();
        if(!r.ok)throw new Error(data?.detail?.message||data?.error?.message||('HTTP '+r.status));
        if(curData?.player?.id!==player||!host.isConnected)return;
        d.serverWatch=data;renderInto(host,d,!!host.closest('.cmdos-modal-bg'));
      }catch(e){if(btn.isConnected){btn.disabled=false;result.textContent=e.message;}}
    });
    host.querySelectorAll('[data-r115-ac-page]').forEach(b => b.addEventListener('click', async () => {
      const player = d.player.id;
      b.disabled = true;
      try {
        const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(player) + '/anticheat-attempts?limit=100&offset=' + encodeURIComponent(b.dataset.r115AcPage), {credentials:'same-origin',cache:'no-store'});
        if (!r.ok) throw new Error('HTTP ' + r.status);
        const data = await r.json();
        if (curData?.player?.id !== player || curTab !== 'anticheat' || !host.isConnected) return;
        d.anticheatAttempts = data.anticheatAttempts;
        renderInto(host, d, !!host.closest('.cmdos-modal-bg'));
      } catch(e) { b.disabled=false; if (window.CM?.toast) window.CM.toast('Не удалось загрузить журнал: '+e.message,true); }
    }));
    host.querySelectorAll('[data-cmdos-tab]').forEach(b => b.addEventListener('click', () => {
      curTab = b.dataset.cmdosTab;
      saveAdminStatePatch({ dossierTab: curTab });
      renderInto(host, d, !!host.closest('.cmdos-modal-bg'));
    }));
    host.querySelectorAll('[data-cmdos-filter]').forEach(b => b.addEventListener('click', async () => {
      curFilter = b.dataset.cmdosFilter;
      saveAdminStatePatch({ timelineFilter: curFilter });
      try { curData = await fetchDossier(d.player.id, curQuery, curFilter); renderInto(host, curData, !!host.closest('.cmdos-modal-bg')); } catch (_) {}
    }));
    host.querySelectorAll('[data-cmdos-copy]').forEach(b => b.addEventListener('click', () => copy(b.dataset.cmdosCopy, b)));
    host.querySelectorAll('[data-cmdos-crash-log]').forEach(b => b.addEventListener('click', () => openCrashLogModal(b.dataset.cmdosCrashLog)));
    host.querySelectorAll('[data-cmdos-cr-status]').forEach(sel => sel.addEventListener('change', async () => {
      try {
        const tok = await csrf();
        const r = await fetch('/api/v6/admin/launcher/crashes/' + encodeURIComponent(sel.dataset.cmdosCrStatus) + '/status', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': tok },
          body: JSON.stringify({ status: sel.value }),
        });
        if (!r.ok) throw new Error('HTTP ' + r.status);
        if (window.CM?.toast) window.CM.toast('Статус сбоя обновлён', false);
      } catch (e) {
        if (window.CM?.toast) window.CM.toast(e.message, true);
      }
    }));
    host.querySelector('[data-cmdos-refresh]')?.addEventListener('click', async () => {
      try { curData = await fetchDossier(d.player.id, curQuery, curFilter); renderInto(host, curData, !!host.closest('.cmdos-modal-bg')); } catch (_) {}
    });
    host.querySelector('[data-cmdos-close]')?.addEventListener('click', () => host.closest('.cmdos-modal-bg')?.remove());
    const qIn = host.querySelector('#cmdos-q');
    const doSearch = async () => {
      curQuery = qIn ? qIn.value.trim() : '';
      try { curData = await fetchDossier(d.player.id, curQuery, curFilter); renderInto(host, curData, !!host.closest('.cmdos-modal-bg')); } catch (_) {}
    };
    host.querySelector('[data-cmdos-search]')?.addEventListener('click', doSearch);
    if (qIn) {
      qIn.addEventListener('keydown', ev => { if (ev.key === 'Enter') doSearch(); });
      qIn.addEventListener('input', () => {
        clearTimeout(searchTimer);
        searchTimer = setTimeout(doSearch, 450);
      });
    }
    host.querySelectorAll('[data-cmdos-act]').forEach(b => b.addEventListener('click', () => {
      const reason = host.querySelector('#cmdos-reason')?.value || '';
      const msgEl = host.querySelector('#cmdos-action-msg');
      const act = b.dataset.cmdosAct;
      const dur = Number(host.querySelector('#cmdos-dur')?.value || 0);
      const params = (dur > 0 && (act === 'mute' || act === 'ban' || act === 'jail' || act === 'freeze')) ? { durationMs: dur } : {};
      runAction(d.player.id, act, params, reason, msgEl);
    }));
    host.querySelectorAll('[data-cmdos-gm]').forEach(b => b.addEventListener('click', () => {
      const reason = host.querySelector('#cmdos-reason')?.value || '';
      const msgEl = host.querySelector('#cmdos-action-msg');
      runAction(d.player.id, 'gamemode', { mode: b.dataset.cmdosGm }, reason, msgEl);
    }));
    host.querySelector('[data-cmdos-title]')?.addEventListener('click', () => {
      const reason = host.querySelector('#cmdos-reason')?.value || 'Уведомление модерации';
      const title = (host.querySelector('#cmdos-title-msg')?.value || '').trim();
      const msgEl = host.querySelector('#cmdos-action-msg');
      if (!title) { msgEl.style.color = '#ff99a8'; msgEl.textContent = 'Введи текст уведомления для игрока.'; return; }
      runAction(d.player.id, 'fun.title', { title, subtitle: reason.slice(0, 80) }, reason, msgEl);
    });
    host.querySelector('[data-cmdos-live-inv]')?.addEventListener('click', async ev => {
      const btn = ev.currentTarget;
      const msg = host.querySelector('#cmdos-live-inv-msg');
      const box = host.querySelector('#cmdos-live-inv-box');
      btn.disabled = true;
      msg.style.color = '#9bb5aa';
      msg.textContent = 'Запрашиваем инвентарь с игрового сервера...';
      try {
        const r = await fetch('/api/v6/admin/players/' + encodeURIComponent(d.player.id) + '/inventory', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
        const data = await r.json().catch(() => ({}));
        if (!r.ok) throw new Error(data?.error?.message || data?.message || ('HTTP ' + r.status));
        const snap = data.snapshot || {};
        const inv = Array.isArray(snap.inventory) ? snap.inventory : [];
        const ender = Array.isArray(snap.ender) ? snap.ender : [];
        msg.style.color = '#7ef2b2';
        msg.textContent = 'Живой снимок получен: инвентарь ' + inv.length + ' сл., эндер ' + ender.length + ' сл.';
        if (box) {
          const items = [...inv.map(i => ['ИНВ #' + (i.slot ?? '?'), i]), ...ender.map(i => ['ЭНД #' + (i.slot ?? '?'), i])];
          box.innerHTML = items.length
            ? '<div class="cmdos-list" style="margin-bottom:10px">' + items.map(([slot, it]) =>
                '<div class="cmdos-row"><time>' + esc(slot) + '</time><span class="cmdos-tag k-shop">x' + esc(it.count ?? it.amount ?? 1) + '</span>' +
                '<div class="cmdos-msg">' + esc(it.name || it.id || it.itemId || JSON.stringify(it).slice(0, 80)) + '</div></div>'
              ).join('') + '</div>'
            : '<p style="font-size:12px;color:#8ca49b;margin:0 0 10px">Инвентарь пуст.</p>';
        }
      } catch (e) {
        msg.style.color = '#ff99a8';
        msg.textContent = e.message || 'Игрок оффлайн или мост недоступен.';
      } finally {
        btn.disabled = false;
      }
    });
    host.querySelector('[data-cmdos-tp]')?.addEventListener('click', () => {
      const reason = host.querySelector('#cmdos-reason')?.value || '';
      const msgEl = host.querySelector('#cmdos-action-msg');
      const x = Number(host.querySelector('#cmdos-tp-x')?.value || 0);
      const y = Number(host.querySelector('#cmdos-tp-y')?.value || 72);
      const z = Number(host.querySelector('#cmdos-tp-z')?.value || 0);
      runAction(d.player.id, 'teleport', { x, y, z, world: d.player.lastWorld || 'world' }, reason, msgEl);
    });
  }

  async function openDossierModal(identifier, startTab) {
    document.getElementById('cmdos-modal-bg')?.remove();
    const bg = document.createElement('div');
    bg.id = 'cmdos-modal-bg';
    bg.className = 'cmdos-modal-bg';
    const inner = document.createElement('div');
    inner.id = 'cmdos-modal-inner';
    inner.className = 'cmdos-wrap';
    inner.innerHTML = '<p style="margin:0;color:#9bb5aa">Загружаем полное досье игрока...</p>';
    bg.appendChild(inner);
    document.body.appendChild(bg);
    bg.addEventListener('click', ev => { if (ev.target === bg) bg.remove(); });
    try {
      curPlayerId = identifier;
      curFilter = 'all';
      curQuery = '';
      curTab = startTab || 'timeline';
      curData = await fetchDossier(identifier, '', 'all');
      renderInto(inner, curData, true);
    } catch (e) {
      inner.innerHTML = '<p style="color:#ff99a8">' + esc(e.message) + '</p><button type="button" class="cmdos-act-btn" data-cmdos-close="1">Закрыть</button>';
      inner.querySelector('[data-cmdos-close]')?.addEventListener('click', () => bg.remove());
    }
  }

  async function mountInlineDossier() {
    const pid = currentAdminPlayerParam();
    const surface = document.querySelector('#view .v71-admin-surface');
    if (!pid) {
      if (surface) surface.classList.remove('cm130-single-card');
      document.getElementById('cmdos-root')?.remove();
      return;
    }
    const requestedTab = currentAdminTabParam();
    const container = surface || document.getElementById('view');
    if (!container) return;
    if (surface) surface.classList.add('cm130-single-card');
    const existing = document.getElementById('cmdos-root');
    if (existing && existing.dataset.pid === pid) {
      if (surface && existing.parentElement !== surface) surface.prepend(existing);
      if (requestedTab && requestedTab !== curTab && curData) {
        curTab = requestedTab;
        saveAdminStatePatch({ dossierTab: curTab });
        renderInto(existing, curData, false);
      }
      return;
    }
    if (existing) existing.remove();
    const box = document.createElement('section');
    box.id = 'cmdos-root';
    box.dataset.pid = pid;
    box.className = 'cmdos-wrap';
    box.innerHTML = '<p style="margin:0;color:#9bb5aa">Загружаем единую карточку игрока…</p>';
    container.prepend(box);
    try {
      curPlayerId = pid;
      const saved = readSavedAdminState();
      curTab = requestedTab || saved.dossierTab || 'timeline';
      if (requestedTab) saveAdminStatePatch({ dossierTab: curTab });
      curFilter = saved.timelineFilter || 'all';
      curQuery = '';
      curData = await fetchDossier(pid, '', curFilter);
      if (box.isConnected) {
        renderInto(box, curData, false);
      }
    } catch (e) {
      box.innerHTML = '<p style="color:#ff99a8">Досье: ' + esc(e.message) + '</p>';
    }
  }

  window.addEventListener('cm130:slot-edited', () => {
    const root = document.getElementById('cmdos-root') || document.getElementById('cmdos-modal-inner');
    if (root && curData && curTab === 'snapshots') {
      mountLiveInventoryInDossier(root, curData);
    }
  });

  function ensurePlayersAlertsHost(surface) {
    let strip = surface.querySelector('#cm-players-alerts-strip');
    if (!strip) {
      strip = document.createElement('div');
      strip.id = 'cm-players-alerts-strip';
      strip.className = 'cm-players-alerts-strip';
      surface.prepend(strip);
    }
    return strip;
  }

  let watchRequestAt=0, watchLoading=false;
  async function mountWatchlist() {
    if(!window.CM6?.canAdmin?.())return;
    if(!String(location.hash||'').startsWith('#admin/players')||currentAdminPlayerParam())return;
    if(watchLoading||Date.now()-watchRequestAt<15000)return;
    const surface=document.querySelector('#view .v71-admin-surface');
    if(!surface)return;
    watchLoading=true;watchRequestAt=Date.now();
    try{
      const r=await fetch('/api/v6/admin/anticheat/watchlist',{credentials:'same-origin',cache:'no-store'});
      if(!r.ok)return;const data=await r.json();
      if(!surface.isConnected||!String(location.hash||'').startsWith('#admin/players')||currentAdminPlayerParam())return;
      const strip=ensurePlayersAlertsHost(surface);
      let box=strip.querySelector('#r116-watchlist');
      if(!box){box=document.createElement('section');box.id='r116-watchlist';box.className='cmdos-lnch-bar cm-players-alert-card';strip.append(box);}
      const rows=Array.isArray(data.players)?data.players:[];
      box.innerHTML='<strong>Античит · под наблюдением ('+rows.length+')</strong><p style="font-size:12px;color:#9bb5aa;margin:4px 0 6px">'+(data.available?'Серверные подозрения, не доказанные нарушения.':'Журнал игрового сервера недоступен.')+'</p>'+
        (data.available?(rows.length?'<div style="display:flex;gap:6px;flex-wrap:wrap">'+rows.map((x,i)=>'<button type="button" class="cmdos-inline-btn" data-r116-watch-index="'+i+'">'+esc(x.name)+' · '+Number(x.flagCount||0)+' · '+esc(x.lastCode)+'</button>').join('')+'</div>':'<small style="color:#7d8da3">Активных наблюдений нет.</small>'):'');
      box.querySelectorAll('[data-r116-watch-index]').forEach(btn=>btn.addEventListener('click',async()=>{await openDossierModal(rows[Number(btn.dataset.r116WatchIndex)].uuid);}));
    }catch(_){}finally{watchLoading=false;}
  }
  let pwRequestAt=0,pwLoading=false;
  async function mountPasswordRequests(){
    if(!window.CM6?.canAdmin?.())return;
    if(!String(location.hash||'').startsWith('#admin/players')||currentAdminPlayerParam())return;
    if(pwLoading||Date.now()-pwRequestAt<15000)return;
    const surface=document.querySelector('#view .v71-admin-surface');if(!surface)return;pwLoading=true;pwRequestAt=Date.now();
    try{
      const r=await fetch('/api/v6/admin/accounts/game-password-requests',{credentials:'same-origin',cache:'no-store'});if(!r.ok)return;const data=await r.json();
      if(!surface.isConnected||!String(location.hash||'').startsWith('#admin/players')||currentAdminPlayerParam())return;
      const strip=ensurePlayersAlertsHost(surface);
      let box=strip.querySelector('#r123-password-requests');if(!box){box=document.createElement('section');box.id='r123-password-requests';box.className='cmdos-lnch-bar cm-players-alert-card';strip.prepend(box);}
      const rows=Array.isArray(data.requests)?data.requests:[];const signature=JSON.stringify(rows);if(box.dataset.signature===signature)return;box.dataset.signature=signature;
      box.innerHTML='<strong>Запросы смены игровых паролей · '+rows.length+'</strong><p style="font-size:12px;color:#9bb5aa;margin:4px 0 6px">Пароли меняет только администратор в карточке игрока.</p>'+(rows.length?'<div style="display:flex;gap:6px;flex-wrap:wrap">'+rows.map((x,i)=>'<button type="button" class="cmdos-inline-btn" data-r123-password-index="'+i+'">'+esc(x.minecraftName)+' · '+esc(new Date(x.createdAt*1000).toLocaleString('ru-RU'))+'</button>').join('')+'</div>':'<small style="color:#7d8da3">Ожидающих запросов нет.</small>');
      box.querySelectorAll('[data-r123-password-index]').forEach(btn=>btn.addEventListener('click',()=>openDossierModal(rows[Number(btn.dataset.r123PasswordIndex)].userId,'account')));
    }catch(_){}finally{pwLoading=false;}
  }
  function injectListDossierButtons() {
    if (!String(location.hash || '').startsWith('#admin/players')) return;
    if (currentAdminPlayerParam()) return;
    document.querySelectorAll('a[href^="#admin/players?player="], [data-action="admin-player"], [data-action="player-switch"]').forEach(el => {
      if (el.closest('#cmdos-root, #cmdos-modal-bg, .tabs, .player-tabs, .v7-player-tabs')) return;
      let id = el.dataset.id || '';
      if (!id) {
        const href = el.getAttribute('href') || '';
        const qi = href.indexOf('?');
        if (qi !== -1) id = new URLSearchParams(href.slice(qi + 1)).get('player') || '';
      }
      if (!id) return;
      if (el.tagName === 'A' && !/Открыть/i.test(el.textContent || '')) return;
      if (el.closest('tr')?.querySelector('.cmdos-quick-open') || el.parentElement?.querySelector('.cmdos-quick-open')) return;
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'cmdos-inline-btn cmdos-quick-open';
      b.style.marginLeft = '6px';
      b.textContent = 'Досье';
      b.addEventListener('click', ev => {
        ev.preventDefault();
        ev.stopPropagation();
        openDossierModal(id);
      });
      el.insertAdjacentElement('afterend', b);
    });
  }

  let debT = 0;
  function schedule() {
    if (debT) return;
    debT = setTimeout(() => {
      debT = 0;
      if (!String(location.hash || '').startsWith('#admin/players')) return;
      mountInlineDossier();
      injectListDossierButtons();
      mountWatchlist();mountPasswordRequests();
    }, 180);
  }

  window.CMPlayerDossier = { open: openDossierModal, refresh: mountInlineDossier };
  window.addEventListener('hashchange', () => { watchRequestAt=0;pwRequestAt=0; schedule(); });
  setInterval(mountWatchlist,15000);
  setInterval(mountPasswordRequests,15000);
  document.addEventListener('DOMContentLoaded', () => {
    const view = document.getElementById('view') || document.body;
    const mo = new MutationObserver(muts => {
      if (!String(location.hash || '').startsWith('#admin/players')) return;
      for (const m of muts) {
        if (m.target?.closest?.('#cmdos-root,#cmdos-modal-bg,#cm-atmo-layer,.cm-px-footer-scene,.cm-px-fx,.cm-px-heart,.cm-px-shard,.cm-px-bubble,.cm-px-vex')) continue;
        schedule();
        break;
      }
    });
    mo.observe(view, { childList: true, subtree: true });
    schedule();
  });
})();
