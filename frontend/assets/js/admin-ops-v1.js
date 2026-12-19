/* CopiMine: админка — поиск игроков, рассылка, бэкапы, бизнес-аналитика. */
(function () {
  'use strict';
  if (typeof window.CM === 'undefined' || typeof window.CM5 === 'undefined' || typeof window.CM6 === 'undefined') return;
  const M = window.CM, W = window.CM5, X = window.CM6;
  const H = M.handlers, F = M.forms;
  const icon = M.icon;
  const can = permission => ((M.me()?.permissions) || []).includes(permission);
  const denied = () => M.empty('Недостаточно прав', 'Этот раздел доступен не всем ролям.', 'lock');

  function sectionHead(title, note, actions) {
    return '<div class="v7-section-label"><div><h2>' + title + '</h2>' +
      (note ? '<p class="hint">' + note + '</p>' : '') + '</div>' + (actions || '') + '</div>';
  }

  W.adminExtensions = W.adminExtensions || {};

  // ---- Поиск игроков -------------------------------------------------------
  const search = { query: '', only: '', result: null, busy: false };

  const priorPlayers = W.adminExtensions.players;
  W.adminExtensions.players = function (sub) {
    const base = priorPlayers ? priorPlayers(sub) : '';
    const filters = [['', 'Все'], ['linked', 'Привязаны к Minecraft'], ['unlinked', 'Без Minecraft'],
      ['verified', 'Почта подтверждена'], ['unverified', 'Почта не подтверждена'], ['blocked', 'Заблокированы']]
      .map(([id, label]) => '<option value="' + id + '"' + (search.only === id ? ' selected' : '') + '>' + label + '</option>').join('');
    const rows = (search.result?.players || []).map(p =>
      '<tr><td><a href="#admin/players?player=' + encodeURIComponent(p.id) + '">' + M.esc(p.name) + '</a></td>' +
      '<td>' + M.esc(p.email || '—') + '</td>' +
      '<td>' + (p.emailVerified ? 'да' : '<span class="muted">нет</span>') + '</td>' +
      '<td>' + M.esc(p.minecraftName || '—') + '</td>' +
      '<td>' + M.esc(p.role) + '</td></tr>').join('');
    const exportHref = '/api/v6/admin/players/export?q=' + encodeURIComponent(search.query) +
      '&only=' + encodeURIComponent(search.only);
    const panel = '<section class="v7-admin-section">' +
      sectionHead('Найти игрока', 'Поиск по логину, почте, нику Minecraft или UUID.',
        '<a class="btn small ghost" href="' + exportHref + '" download>' + icon('download') + 'Выгрузить в CSV</a>') +
      '<form data-form="admin-player-search" class="v7-filter-row">' +
      '<label class="input-wrap">' + icon('search') +
      '<input type="search" name="q" value="' + M.esc(search.query) +
      '" placeholder="Логин, почта или ник" aria-label="Поиск игроков"></label>' +
      '<select name="only" aria-label="Фильтр">' + filters + '</select>' +
      '<button class="btn small" type="submit">Найти</button></form>' +
      (search.result
        ? '<p class="hint">Найдено: ' + search.result.total + '</p>' +
          (rows ? '<table class="table"><thead><tr><th>Логин</th><th>Почта</th><th>Подтверждена</th><th>Minecraft</th><th>Роль</th></tr></thead><tbody>' +
            rows + '</tbody></table>'
            : M.empty('Ничего не найдено', 'Попробуй другой запрос или сними фильтр.', 'search'))
        : '<p class="hint">Введи запрос и нажми «Найти». Без запроса выгрузка вернёт всех игроков.</p>') +
      '</section>';
    return base + panel;
  };

  // ---- Рассылка ------------------------------------------------------------
  W.adminExtensions.broadcast = function () {
    if (!can('players.view')) return denied();
    return '<section class="v7-admin-section">' +
      sectionHead('Рассылка игрокам', 'Письмо уходит только на подтверждённые адреса. Сначала отправь тест себе.') +
      '<form data-form="admin-broadcast">' +
      '<label class="field">Тема<input name="subject" type="text" required maxlength="140" placeholder="Сервер открыт"></label>' +
      '<label class="field">Текст письма<textarea name="body" required rows="10" maxlength="8000" ' +
      'placeholder="Заходите в игру. Быстрый старт займёт пару минут."></textarea></label>' +
      '<label class="check-row"><input type="checkbox" name="testonly"><span>Отправить только мне (тест)</span></label>' +
      '<div class="form-error" role="alert"></div>' +
      '<div class="actions"><button class="btn primary" type="submit">Поставить в очередь</button></div>' +
      '</form><p class="hint">Письма уходят очередью, чтобы не упереться в лимит почтового сервиса.</p></section>';
  };

  // ---- Бэкапы --------------------------------------------------------------
  const backups = { list: null, busy: false };

  W.adminExtensions.backups = function () {
    if (!can('release.manage')) return denied();
    const items = (backups.list?.backups || []).map(b =>
      '<tr><td>' + M.esc(b.name) + '</td><td>' + (b.bytes / 1048576).toFixed(1) + ' МБ</td>' +
      '<td>' + M.date(b.at) + '</td></tr>').join('');
    return '<section class="v7-admin-section">' +
      sectionHead('Резервные копии базы', 'Копии создаются автоматически каждый день. Здесь можно сделать внеплановую.',
        '<button class="btn small" type="button" data-action="admin-backup-run">Создать копию</button>') +
      (items ? '<table class="table"><thead><tr><th>Файл</th><th>Размер</th><th>Создан</th></tr></thead><tbody>' + items + '</tbody></table>'
        : '<p class="hint">' + (backups.list === null ? 'Открываем список…' : 'Копий пока нет.') + '</p>') +
      '</section>';
  };

  // ---- Бизнес-аналитика ----------------------------------------------------
  const business = { data: null, days: 30 };

  function sparkline(series) {
    if (!series || !series.length) return '<p class="hint">Нет данных за период.</p>';
    const max = Math.max(1, ...series.map(p => p.count));
    return '<div class="v7-bars" role="img" aria-label="График по дням">' +
      series.map(p => '<span title="' + p.day + ': ' + p.count + '" style="height:' +
        Math.round(6 + 36 * p.count / max) + '%"></span>').join('') + '</div>';
  }

  const priorStatistics = W.adminExtensions.statistics;
  W.adminExtensions.statistics = function (sub) {
    const data = business.data;
    const base = priorStatistics ? priorStatistics(sub) : '';
    if (!data) return base + '<section class="v7-admin-section">' + sectionHead('Аналитика проекта', 'Считаем показатели…') + '</section>';
    const t = data.totals || {};
    const cards = [['Аккаунты', t.users ?? 0], ['Почта подтверждена', t.verified ?? 0],
      ['Привязаны к игре', t.linked ?? 0], ['Активны за неделю', t.active ?? 0],
      ['Открытых обращений', t.open_tickets ?? 0]];
    return base + '<section class="v7-admin-section">' +
      sectionHead('Аналитика проекта', 'Период: последние ' + data.days + ' дней',
        '<form data-form="admin-business-period" class="v7-filter-row"><select name="days" aria-label="Период">' +
        [7, 30, 90, 365].map(d => '<option value="' + d + '"' + (business.days === d ? ' selected' : '') + '>' +
          d + ' дней</option>').join('') + '</select>' +
        '<button class="btn small" type="submit">Показать</button></form>') +
      '<div class="v7-metric-strip">' + cards.map(([label, value]) =>
        '<div><span>' + label + '</span><strong>' + value + '</strong></div>').join('') + '</div>' +
      '<div class="v7-dashboard-grid">' +
      '<div><h3>Регистрации</h3>' + sparkline(data.series?.registrations) + '</div>' +
      '<div><h3>Привязки Minecraft</h3>' + sparkline(data.series?.linked) + '</div>' +
      '<div><h3>Подтверждения почты</h3>' + sparkline(data.series?.verified) + '</div>' +
      '<div><h3>Обращения</h3>' + sparkline(data.series?.tickets) + '</div>' +
      '</div></section>';
  };

  // ---- Загрузка данных при открытии разделов -------------------------------
  W.after = W.after || [];
  W.after.push(() => {
    if (!X.canAdmin || !X.canAdmin()) return;
    const route = (location.hash.slice(1) || 'home').split('?')[0];
    if (route === 'admin/players' && search.result === null && !search.busy) {
      search.busy = true;
      X.request('/admin/players/search?limit=200')
        .then(data => { search.result = data; })
        .catch(() => { search.result = { total: 0, players: [] }; })
        .finally(() => { search.busy = false; M.render(); });
    }
    if (route === 'admin/backups' && backups.list === null && !backups.busy) {
      backups.busy = true;
      X.request('/admin/backups')
        .then(data => { backups.list = data; })
        .catch(() => { backups.list = { backups: [] }; })
        .finally(() => { backups.busy = false; M.render(); });
    }
    if (route === 'admin/statistics' && business.data === null && !business.busy) {
      business.busy = true;
      X.request('/admin/analytics/business?days=' + business.days)
        .then(data => { business.data = data; })
        .catch(() => { business.data = { days: business.days, totals: {}, series: {} }; })
        .finally(() => { business.busy = false; M.render(); });
    }
  });

  // ---- Формы ---------------------------------------------------------------
  F['admin-player-search'] = async (form, data) => {
    search.query = String(data.get('q') || '').trim();
    search.only = String(data.get('only') || '');
    search.result = await X.request('/admin/players/search?limit=200&q=' + encodeURIComponent(search.query) +
      '&only=' + encodeURIComponent(search.only));
    M.render();
  };

  F['admin-broadcast'] = async (form, data) => {
    const testonly = Boolean(data.get('testonly'));
    const payload = { subject: data.get('subject'), body: data.get('body') };
    if (testonly) {
      payload.test = M.me()?.email || '';
      if (!payload.test) throw Error('У твоего аккаунта нет почты — тест отправить некуда.');
    }
    const result = await X.request('/admin/broadcast', { method: 'POST', body: payload });
    M.toast(result.message || 'Письма поставлены в очередь.');
    form.reset();
  };

  F['admin-business-period'] = async (form, data) => {
    business.days = Number(data.get('days')) || 30;
    business.data = null;
    business.busy = false;
    M.render();
  };

  // ---- Кнопки --------------------------------------------------------------
  H['admin-backup-run'] = async () => {
    const result = await X.request('/admin/backups', { method: 'POST', body: {} });
    M.toast(result.message || 'Копия создана.');
    backups.list = await X.request('/admin/backups');
    M.render();
  };
}());
/* Private live desk; only the backend determines game permissions and completion. */
(function () {
  'use strict';
  const M = window.CM, V = window.CMV4, X = window.CM6;
  if (!M || !V || !X) return;
  const labels = { heal: 'Восстановить здоровье', feed: 'Восполнить голод', kick: 'Отключить игрока' };
  const outcomes = { pending: 'Ждём ответ игры', done: 'Выполнено', error: 'Отклонено', unknown: 'Не подтверждено' };
  const errors = {
    player_offline: 'Игрок вышел с сервера.', player_not_authenticated: 'Игрок ещё не вошёл в Minecraft.',
    operator_protected: 'Игровой оператор защищён.', player_inactive: 'Игрок сейчас недоступен.',
    unsupported_action: 'Действие больше недоступно.', unconfirmed: 'Не повторяй, пока не проверишь состояние в игре.'
  };
  const paths = new Set(['overview', 'monitor']);
  const e = M.esc, fmt = new Intl.NumberFormat('ru', { maximumFractionDigits: 2 });
  const hour = new Intl.DateTimeFormat('ru', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  const when = n => Number.isFinite(n) && n > 0 ? hour.format(n) : '—';
  const number = n => Number.isFinite(n) ? fmt.format(n) : '—';
  const can = p => (M.me()?.permissions || []).includes(p);
  const el = () => document.getElementById('cm-live-operations');
  let active = false, owner = '', ctrl = null, timer, watchdog, retries = 0;
  let data = null, observed = 0, transport = 'loading', draft = {}, pending = null, sending = false;
  const visible = () => active && owner === M.me()?.id && can('server.monitor') && !document.hidden && navigator.onLine !== false;
  const markup = () => `<section class="cm-live-desk" id="cm-live-operations" aria-labelledby="cm-live-title">
    <header class="cm-live-head"><div class="cm-live-heading"><p class="cm-live-kicker">Управление · Fabric</p><h2 id="cm-live-title">Игровой сервер</h2><p class="hint">Онлайн, Разлом и подтверждённые операции.</p></div><div class="cm-live-connection"><span data-live="connection" role="status">Подключаемся</span><small data-live="stamp"></small></div></header>
    <dl class="cm-live-metrics">${[['online','Игроки онлайн'],['tps','TPS'],['mspt','Время тика'],['event','Разлом']].map(([key,title]) => `<div><dt>${title}</dt><dd data-live="${key}">—</dd></div>`).join('')}</dl>
    <div class="cm-live-workspace"><section><div class="cm-live-subhead"><h3>Игроки в игре</h3><span data-live="build"></span></div><div data-live="roster" class="cm-live-roster"></div>
    <form data-form="admin-live-action" class="cm-live-form"><label>Игрок<select name="player" aria-label="Игрок в игре" required></select></label><label>Действие<select name="action" aria-label="Действие в игре" required></select></label>
    <label class="cm-live-reason">Причина<input name="reason" minlength="3" maxlength="500" required placeholder="Коротко для журнала" autocomplete="off"></label>
    <label class="cm-live-reason" data-live="confirm-label" hidden>Подтверди игровой ник<input name="confirm" maxlength="32" autocomplete="off"></label><button type="submit" class="btn small primary">Отправить в игру</button><p class="form-error cm-live-error" role="alert"></p></form></section>
    <section><div class="cm-live-subhead"><h3>Мои операции</h3><a href="#admin/audit">Общий журнал</a></div><ol data-live="history" class="cm-live-history" aria-label="Результаты операций"></ol></section></div></section>`;

  function content(node, html) {
    if (node.dataset.content !== html) { node.dataset.content = html; node.innerHTML = html; }
  }
  function options(node, list, hint, prior) {
    const current = JSON.stringify(list);
    if (node.dataset.options === current) return;
    const value = node.value || prior;
    node.dataset.options = current;
    const empty = new Option(hint, '', true, true);
    empty.disabled = true;
    node.replaceChildren(empty, ...list.map(([id, name]) => new Option(name, id)));
    if (list.some(([id]) => id === value)) node.value = value;
  }
  function paint() {
    const root = el();
    if (!active || !root) return;
    root.dataset.connection = transport;
    const get = key => root.querySelector('[data-live="' + key + '"]');
    const set = (key, value) => { if (get(key).textContent !== value) get(key).textContent = value; };
    set('connection', ({ loading:'Подключаемся', live:'В реальном времени', retry:'Связь прервалась', paused:'Пауза в фоне', denied:'Доступ к потоку закрыт' })[transport]);
    set('stamp', observed ? 'Получено в ' + when(observed) : 'Первый снимок ещё не получен');
    set('online', data?.online == null ? '—' : number(data.online) + (data.maxPlayers == null ? '' : ' / ' + number(data.maxPlayers)));
    set('tps', number(data?.tps));
    set('mspt', data?.mspt == null ? '—' : number(data.mspt) + ' мс');
    const event = data?.event, phases = { BOSS_ACTIVE:'Страж', BOSS_FINISH:'Финал', RECOVERY_REQUIRED:'Требует восстановления', UNCONFIGURED:'Не запущен' };
    set('event', event ? (phases[event.phase] || (event.active ? (event.wave ? 'Волна ' + event.wave : 'Идёт') : 'Не запущен')) : '—');
    set('build', data?.ready ? (data.build || 'Fabric') : data?.gameOnline ? 'Мост недоступен' : data ? 'Игра недоступна' : '');
    const players = data?.roster || [], extra = (data?.online || 0) - players.length;
    content(get('roster'), (players.length ? '<ul>' + players.map(x => '<li>' + e(x.name) + '</li>').join('') + '</ul>' :
      '<p class="hint">' + (data?.ready ? 'Нет доступных игровых профилей.' : 'Ждём снимок игрового онлайна.') + '</p>') +
      (data?.ready && extra > 0 ? '<p class="hint">В списке не показано: ' + extra + '</p>' : ''));
    const form = root.querySelector('form'), player = form.elements.player, action = form.elements.action;
    form.hidden = !can('players.moderate');
    options(player, players.map(x => [x.uuid, x.name]), 'Выбери игрока', draft.player);
    options(action, (data?.capabilities || []).filter(x => Object.hasOwn(labels, x)).map(x => [x, labels[x]]), 'Выбери действие', draft.action);
    get('confirm-label').hidden = action.value !== 'kick';
    form.elements.confirm.required = action.value === 'kick';
    form.querySelector('button').disabled = transport !== 'live' || !data?.ready || !player.value || !action.value || sending;
    const rows = [...(data?.actions || [])];
    if (pending && !rows.some(row => row.id === pending.id)) rows.unshift(pending);
    content(get('history'), rows.length ? rows.slice(0, 12).map(row =>
      '<li><div><strong>' + e(labels[row.kind] || 'Игровое действие') + '</strong><small>' + e(row.target) + ' · ' + when(row.at * 1000) + '</small></div><span class="cm-live-result" data-status="' + e(row.status) + '">' + e(outcomes[row.status] || outcomes.unknown) + '</span>' +
      (errors[row.code] ? '<p>' + e(errors[row.code]) + '</p>' : '') + '</li>').join('') :
      '<li class="hint">Подтверждения появятся после отправки операции.</li>');
  }
  function close() {
    if (ctrl) ctrl.abort();
    ctrl = null;
    clearTimeout(watchdog);
    clearTimeout(timer);
    timer = null;
  }
  function denied() {
    close(); transport = 'denied'; observed = 0; data = pending = null; draft = {}; paint();
  }
  function reconnect(clean) {
    close();
    if (!visible()) return;
    transport = clean ? 'loading' : 'retry';
    paint();
    timer = setTimeout(connect, (clean ? 650 : Math.min(16000, 800 * 2 ** Math.min(retries++, 5))) + Math.random() * 250);
  }
  function frame(raw, current) {
    if (ctrl !== current || !visible()) return;
    let kind = '', value;
    for (const line of raw.split('\n')) {
      if (line.startsWith('event: ')) kind = line.slice(7);
      if (line.startsWith('data: ')) value = JSON.parse(line.slice(6));
    }
    if (kind === 'revoked') return denied();
    if (kind === 'rotate') return reconnect(true);
    if (kind === 'unavailable') return reconnect(false);
    if (!value || !['snapshot','heartbeat'].includes(kind)) return;
    clearTimeout(watchdog);
    watchdog = setTimeout(() => reconnect(false), 18000);
    retries = 0; transport = 'live'; observed = value.observedAt;
    if (kind === 'snapshot') {
      data = value;
      if (pending && value.actions.some(row => row.id === pending.id)) pending = null;
    }
    paint();
  }
  async function connect() {
    timer = null;
    if (!visible() || ctrl || transport === 'denied') return;
    const current = ctrl = new AbortController();
    watchdog = setTimeout(() => reconnect(false), 18000);
    try {
      const r = await fetch('/api/v6/admin/live', { credentials: 'same-origin', cache: 'no-store',
        headers: { Accept: 'text/event-stream' }, signal: current.signal });
      if (ctrl !== current) return;
      if ([401,403,404].includes(r.status)) return denied();
      if (!r.ok || !r.headers.get('content-type')?.startsWith('text/event-stream') || !r.body) return reconnect(false);
      const reader = r.body.getReader(), decode = new TextDecoder();
      let buffer = '';
      while (ctrl === current) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decode.decode(value, { stream:true });
        let i;
        while ((i = buffer.indexOf('\n\n')) >= 0) {
          if (i > 17000) throw Error('Oversized frame');
          frame(buffer.slice(0, i), current);
          buffer = buffer.slice(i + 2);
        }
        if (buffer.length > 17000) throw Error('Oversized frame');
      }
      if (ctrl === current) reconnect(false);
    } catch (error) {
      if (ctrl === current) reconnect(false);
    }
  }
  function mount(page, tab) {
    const id = M.me()?.id || '';
    if (owner !== id || !can('server.monitor')) {
      close(); owner = id; retries = observed = 0; data = pending = null; draft = {}; sending = false; transport = 'loading';
      if (!can('server.monitor')) el()?.remove();
    }
    active = Boolean(id && X.live && page === 'admin' && paths.has(tab || 'overview') && can('server.monitor'));
    if (!active) return close();
    const host = document.querySelector('.admin-content');
    if (!host) return;
    if (!el()) {
      const heading = host.querySelector(':scope > .v71-admin-heading, :scope > .v7-admin-heading, :scope > .admin-heading');
      if (heading) heading.insertAdjacentHTML('afterend', markup());
      else host.insertAdjacentHTML('afterbegin', markup());
      const form = el().querySelector('form');
      form.elements.reason.value = draft.reason || '';
      form.elements.confirm.value = draft.confirm || '';
      form.addEventListener('input', () => { draft = Object.fromEntries(new FormData(form)); paint(); });
    }
    for (const label of host.querySelectorAll('[aria-labelledby="rd-integrations-heading"] dt')) {
      if (label.textContent === 'Разлом') label.parentElement.dataset.liveDuplicate = 'event';
    }
    paint();
    if (visible() && !ctrl && !timer) connect();
  }
  function visibility() {
    if (!active || transport === 'denied') return;
    close(); transport = visible() ? 'loading' : 'paused'; paint();
    if (visible()) connect();
  }
  document.addEventListener('visibilitychange', visibility);
  addEventListener('online', visibility);
  addEventListener('offline', visibility);
  addEventListener('pagehide', close);
  V.after.push(mount);
  M.forms['admin-live-action'] = async (form, fields) => {
    if (!visible() || transport !== 'live' || !data?.ready || sending) throw Error('Дождись связи с сервером.');
    const kind = fields.get('action'), player = fields.get('player'), target = data.roster.find(row => row.uuid === player);
    if (!target || !data.capabilities.includes(kind)) throw Error('Игрок или действие больше недоступны.');
    const confirm = String(fields.get('confirm') || '').trim();
    if (kind === 'kick' && confirm !== target.name) throw Error('Введи игровой ник: ' + target.name);
    const key = Array.from(crypto.getRandomValues(new Uint8Array(16)), x => x.toString(16).padStart(2, '0')).join('');
    const local = { id:key, kind, target:target.name, status:'pending', at:Math.floor(Date.now()/1000) };
    const actor = owner;
    sending = true; pending = local; paint();
    try {
      const { action } = await X.request('/admin/live/actions', { method:'POST',
        body:{ action:kind, player, reason:fields.get('reason'), key, confirm } });
      if (owner !== actor) return;
      if (pending?.id === key) pending = action;
      if (form.isConnected) { form.elements.reason.value = ''; form.elements.confirm.value = ''; }
      draft.reason = draft.confirm = '';
    } catch (error) {
      if (owner !== actor) return;
      if (pending?.id === key) pending = error.status && error.status < 500 ? null : { ...local, status:'unknown', code:'unconfirmed' };
      throw error;
    } finally {
      if (owner === actor) { sending = false; paint(); }
    }
  };
}());
