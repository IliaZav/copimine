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

  let curTab = 'timeline';
  let curFilter = 'all';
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

  function clientSourceBadge(ls) {
    if (!ls || ls.clientSource === 'unknown') {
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
      const arOrd = (f.arOrders || []).map(o => '<div class="cmdos-row"><time>' + fmtDt(o.created_at) + '</time><span class="cmdos-tag k-shop">AR ЗАКАЗ</span><div class="cmdos-msg">' + esc(o.item_id) + ' · ' + esc(o.total) + ' AR<small>' + esc(o.status) + '</small></div></div>');
      const cmOrd = (f.cmOrders || []).map(o => '<div class="cmdos-row"><time>' + fmtDt(o.created_at) + '</time><span class="cmdos-tag k-finance">CM ЗАКАЗ</span><div class="cmdos-msg">' + esc(o.item_id) + ' · ' + esc(o.total) + ' CM<small>' + esc(o.status) + '</small></div></div>');
      const arLed = (f.arLedger || []).map(l => '<div class="cmdos-row"><time>' + fmtDt(l.created_at) + '</time><span class="cmdos-tag k-join">AR ' + esc(l.tx_type) + '</span><div class="cmdos-msg">' + esc(l.amount) + ' AR (после: ' + esc(l.balance_after) + ')<small>' + esc(l.actor || '') + '</small></div></div>');
      const cmLed = (f.cmLedger || []).map(l => '<div class="cmdos-row"><time>' + fmtDt(l.created_at) + '</time><span class="cmdos-tag k-audit">CM ЛЕДЖЕР</span><div class="cmdos-msg">' + esc(l.delta) + ' CM (после: ' + esc(l.balance_after) + ')<small>' + esc(l.reason || '') + ' · ' + esc(l.actor || '') + '</small></div></div>');
      const all = [...arOrd, ...cmOrd, ...arLed, ...cmLed];
      if (!all.length) return '<p style="font-size:12px;color:#8ca49b">Заказов и финансовых операций пока нет.</p>';
      return '<div class="cmdos-list">' + all.join('') + '</div>';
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
    const crashCount = (d.crashes || []).length;
    host.className = 'cmdos-wrap';
    host.innerHTML =
      '<div class="cmdos-head">' +
        '<div class="cmdos-id">' +
          '<img src="/assets/px-20261222/head-player.png" width="44" height="44" alt="" style="image-rendering:pixelated;border:2px solid #0b0f11">' +
          '<div>' +
            '<h3><span class="cmdos-dot ' + (p.online ? 'is-on' : '') + '"></span>' + esc(p.minecraftName || p.name) + ' <span class="cmdos-tag">' + esc(p.role) + '</span> ' + clientSourceBadge(ls) + (p.online ? ' <span class="cmdos-tag k-join">В сети</span>' : '') + '</h3>' +
            '<div class="cmdos-sub">' +
              '<span>Логин: ' + esc(p.name) + '</span>' +
              (p.minecraftUuid ? '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(p.minecraftUuid) + '">UUID</button>' : '') +
              '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="' + esc(p.minecraftName || p.name) + '">Ник</button>' +
              (p.lastCoords ? '<button type="button" class="cmdos-inline-btn" data-cmdos-copy="/tp ' + esc(p.minecraftName || p.name) + ' ' + esc(p.lastCoords.replace(/,/g, '')) + '">Копировать /tp</button>' : '') +
            '</div>' +
          '</div>' +
        '</div>' +
        '<div style="display:flex;flex-wrap:wrap;gap:6px;align-items:center">' +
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
          ['crashes','Краши и лаунчер (' + crashCount + ')'],
          ...(d.anticheatAttempts && d.permissions?.isAdmin && d.permissions?.canLogs ? [['anticheat','Античит (' + Number(d.anticheatAttempts.total || 0) + ')']] : []),
          ['chat','Чат (' + (d.chat?.length || 0) + ')'],
          ['locations','Где был (' + (d.locations?.length || 0) + ')'],
          ['snapshots','Инвентарь (' + (d.snapshots?.length || 0) + ')'],
          ['finance','Финансы'],
          ['tickets','Тикеты (' + (d.tickets?.length || 0) + ')'],
          ['sessions','Сессии (' + (d.sessions?.length || 0) + ')'],
          ['actions','Действия'],
          ...(window.CM6?.can?.('accounts.manage') ? [['account','Данные аккаунта']] : []),
        ].map(([id, lbl]) =>
          '<button type="button" class="cmdos-tab ' + (curTab === id ? 'active' : '') + '" data-cmdos-tab="' + id + '">' + lbl + '</button>'
        ).join('') +
      '</div>' +
      ((curTab === 'timeline' || curTab === 'chat')
        ? '<div class="cmdos-search-row"><input id="cmdos-q" placeholder="Поиск по чату, командам, аудиту, координатам..." value="' + esc(curQuery) + '"><button type="button" class="cmdos-act-btn is-good" data-cmdos-search="1">Найти</button></div>'
        : '') +
      '<div id="cmdos-body">' + (curTab==='account' ? '' : renderBody(d)) + '</div>';

    wireEvents(host, d);
    if(curTab==='account') mountAccount(host,d);
  }

  async function mountAccount(host,d) {
    const box=host.querySelector('#cmdos-body');if(!box)return;
    const base='/api/v6/admin/accounts/'+encodeURIComponent(d.player.id);
    async function req(path,method='GET',body){const headers={Accept:'application/json'};if(body){headers['Content-Type']='application/json';headers['X-CSRF-Token']=await csrf();}const r=await fetch(base+path,{method,headers,credentials:'same-origin',cache:'no-store',...(body?{body:JSON.stringify(body)}:{})});const data=await r.json();if(!r.ok)throw Error(data.error?.message||data.message||'Ошибка запроса');return data;}
    try{const account=await req('/contact');if(!box.isConnected)return;
      box.innerHTML='<form id="cmdos-contact"><h3>Данные аккаунта</h3><label>Имя профиля <input name="displayName" required maxlength="32" value="'+esc(account.displayName)+'"></label><label>Почта <input type="email" name="email" required value="'+esc(account.email)+'"></label><p>'+ (account.emailVerified?'Почта подтверждена.':'Почта не подтверждена.')+' Новый адрес нужно подтвердить игроку.</p><label>Причина <input name="reason" minlength="3" required></label><label><input type="checkbox" name="confirmed" required> Подтвердить изменение</label><button type="submit" class="cmdos-act-btn">Сохранить</button></form><hr><form id="cmdos-letter"><h3>Письмо от CopiMine</h3><p>Только на подтверждённый адрес. Входящие ответы не обслуживаются.</p><label>Тема <input name="subject" required maxlength="160"></label><label>Текст <textarea name="body" required maxlength="8000" rows="6"></textarea></label><label>Причина <input name="reason" minlength="3" required></label><button type="submit" class="cmdos-act-btn" '+(account.emailVerified?'':'disabled')+'>Предпросмотр</button></form><div id="cmdos-letter-preview"></div>'+(account.minecraftName?'<hr><form id="cmdos-game-password"><h3>Пароль Minecraft</h3><p>Игрок должен выйти с сервера. Пароль сайта не изменится.</p><label>Новый игровой пароль <input type="password" name="newGamePassword" minlength="8" maxlength="64" required autocomplete="new-password"></label><label>Повтори пароль <input type="password" name="repeatPassword" minlength="8" maxlength="64" required autocomplete="new-password"></label><label>Причина <input name="reason" minlength="3" required></label><label><input type="checkbox" name="confirmed" required> Подтвердить изменение пароля</label><button type="submit" class="cmdos-act-btn">Сменить игровой пароль</button></form>':'')+'<p role="status" id="cmdos-account-status"></p>';
      const status=box.querySelector('#cmdos-account-status');const msg=t=>status.textContent=t;
      box.querySelector('#cmdos-contact').onsubmit=async ev=>{ev.preventDefault();const f=ev.currentTarget,button=f.querySelector('button');const fields=Object.fromEntries(new FormData(f));button.disabled=true;try{await req('/contact','PATCH',{...fields,confirmed:fields.confirmed==='on'});msg('Изменения сохранены.');await mountAccount(host,d);}catch(e){msg(e.message);}finally{button.disabled=false;}};
      const gameForm=box.querySelector('#cmdos-game-password');if(gameForm)gameForm.onsubmit=async ev=>{ev.preventDefault();const f=ev.currentTarget,fields=Object.fromEntries(new FormData(f)),button=f.querySelector('button');if(fields.newGamePassword!==fields.repeatPassword){msg('Пароли не совпадают.');return;}button.disabled=true;try{const r=await req('/game-password','POST',{newGamePassword:fields.newGamePassword,reason:fields.reason,confirmed:fields.confirmed==='on'});f.reset();msg(r.message||'Игровой пароль изменён.');}catch(e){msg(e.message);}finally{button.disabled=false;}};
      box.querySelector('#cmdos-letter').onsubmit=async ev=>{ev.preventDefault();const form=ev.currentTarget,button=form.querySelector('button'),payload=Object.fromEntries(new FormData(form));button.disabled=true;try{const preview=await req('/mail/preview','POST',payload);const panel=box.querySelector('#cmdos-letter-preview');panel.replaceChildren();const pre=document.createElement('pre');pre.style.whiteSpace='pre-wrap';pre.textContent='От: '+preview.sender+'\nКому: '+preview.recipient+'\nТема: '+preview.subject+'\n\n'+preview.body+'\n\nВходящие ответы не обслуживаются.';panel.append(pre);const send=document.createElement('button');send.className='cmdos-act-btn';send.type='button';send.textContent='Подтвердить и отправить';panel.append(send);send.onclick=async()=>{send.disabled=true;try{await req('/mail/send','POST',{...payload,confirmation:preview.confirmation,confirmed:true});msg('Письмо поставлено в очередь. Это ещё не подтверждение доставки.');panel.replaceChildren();form.reset();}catch(e){msg(e.message);send.disabled=false;}};form.oninput=()=>{panel.replaceChildren();};}catch(e){msg(e.message);}finally{button.disabled=false;}};
    }catch(e){box.textContent=e.message;}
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
    host.querySelectorAll('[data-cmdos-tab]').forEach(b => b.addEventListener('click', () => { curTab = b.dataset.cmdosTab; renderInto(host, d, !!host.closest('.cmdos-modal-bg')); }));
    host.querySelectorAll('[data-cmdos-filter]').forEach(b => b.addEventListener('click', async () => {
      curFilter = b.dataset.cmdosFilter;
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
    if (!pid) return;
    const view = document.getElementById('view');
    if (!view) return;
    const existing = document.getElementById('cmdos-root');
    if (existing && existing.dataset.pid === pid) return;
    if (existing) existing.remove();
    const box = document.createElement('section');
    box.id = 'cmdos-root';
    box.dataset.pid = pid;
    box.className = 'cmdos-wrap';
    box.innerHTML = '<p style="margin:0;color:#9bb5aa">Загружаем полное досье (чат, лаунчер, краши, координаты, действия)...</p>';
    view.appendChild(box);
    try {
      curPlayerId = pid;
      curFilter = 'all';
      curQuery = '';
      curData = await fetchDossier(pid, '', 'all');
      if (box.isConnected) renderInto(box, curData, false);
    } catch (e) {
      box.innerHTML = '<p style="color:#ff99a8">Досье: ' + esc(e.message) + '</p>';
    }
  }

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
