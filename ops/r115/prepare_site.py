"""Prepare R115 website patch against exact reviewed R114 production sources."""
from pathlib import Path
import hashlib,sys,shutil
base,out=map(Path,sys.argv[1:3]);out.mkdir(parents=True,exist_ok=True)
expected={'launcher.py':'7143736916ddab20584e7e85de8f43a4fcb2bbcdc730321e2f8a72d17224aa61','player_dossier.py':'28240c9bdb79524077b41c6feab90ddf516260553c2409ab8e61aa59dbb5962b','admin-dossier.js':'a3c8de6cbafee13e6503c2685f45b5590accd7475fef73e12d6e924b55a3404d','index.html':'de97d07c07ae66c95a4e790dec9c78df42674793d2d1334d8a783d7c18790688'}
def get(n):
 b=(base/n).read_bytes();assert hashlib.sha256(b).hexdigest()==expected[n],n;return b.decode('utf8')
def put(n,s):
 (out/n).write_bytes(s.encode('utf8'))
def sub(s,a,b):
 assert s.count(a)==1,(a[:120],s.count(a));return s.replace(a,b)
s=get('launcher.py')
s=sub(s,'from .security import current_user, digest, fail, throttle','from .security import current_user, digest, fail, throttle\nfrom .launcher_security import normalize_report, serialize_report, report_event_id')
s=sub(s,'    details_raw = json.dumps(details, ensure_ascii=False, separators=(",", ":"))[:4000]','''    security_report = normalize_report(data) if event_type == "anticheat_violation" else None
    details_raw = serialize_report(security_report) if security_report is not None else json.dumps(details, ensure_ascii=False, separators=(",", ":"))[:4000]''')
s=sub(s,'        event_id = uuid.uuid4().hex\n        db.execute(\n            "INSERT INTO cm_launcher_events','''        # A modern report is bound to the identity that originally triggered the scan.
        # Never use the supplied account as attribution; reject mismatch against authenticated session.
        if security_report is not None:
            claimed = data.get("reportAccountId")
            if claimed is not None and (not isinstance(claimed,str) or claimed != user["id"]):
                fail(403, "report_account_mismatch", "Событие античита принадлежит другой сессии.")
            if launcher_ver == "2.0.18" and (claimed != user["id"] or not security_report.get("attemptId")):
                fail(400, "invalid_security_report", "Не указана исходная сессия или идентификатор события.")
        event_id = report_event_id(user["id"], security_report) if security_report is not None else uuid.uuid4().hex
        added = db.execute(
            "INSERT INTO cm_launcher_events''')
s=sub(s,'            "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",\n            (\n                event_id,','            "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(id) DO NOTHING",\n            (\n                event_id,')
s=sub(s,'        if recorded_type == "anticheat_violation":\n            actor_name','        if recorded_type == "anticheat_violation" and added.rowcount == 1:\n            actor_name')
s=sub(s,'str(details.get("reason") or "Нарушение целостности клиента")','"Отчёт лаунчера о блокировке (не серверное доказательство)"')
s=sub(s,'or version != "2.0.17":','or version not in {"2.0.17", "2.0.18"}:')
put('launcher.py',s)
s=get('player_dossier.py')
s=sub(s,'from .security import PERMISSIONS, RANK, current_user, fail','from .security import PERMISSIONS, RANK, current_user, fail\nfrom .launcher_security import list_reports, read_report')
s=sub(s,'            "WHERE user_id=%s OR (mc_uuid<>\'\' AND LOWER(mc_uuid)=%s) OR LOWER(mc_name)=%s OR LOWER(mc_name)=%s "\n            "ORDER BY created_s DESC LIMIT 60",\n            (uid, mc_uuid.lower() if mc_uuid else "__none__", mc_name.lower(), uname.lower()),\n        )','''            "WHERE user_id=%s AND (event_type<>'anticheat_violation' OR %s=1) "
            "ORDER BY created_s DESC LIMIT 60",
            (uid, int(is_admin and can_logs)),
        ) if not u.get("game_only") else []
        ac_reports = list_reports(db, uid, is_admin=is_admin and can_logs, game_only=bool(u.get("game_only")))''')
s=sub(s,'                "WHERE actor_id=%s OR target=%s OR LOWER(actor_name)=%s OR LOWER(target)=%s "\n                "ORDER BY created_s DESC LIMIT 180",\n                (uid, uid, uname.lower(), mc_name.lower()),','                "WHERE (actor_id=%s OR target=%s OR LOWER(actor_name)=%s OR LOWER(target)=%s) "\n                "AND (action<>\'launcher.anticheat_violation\' OR actor_id=%s) "\n                "ORDER BY created_s DESC LIMIT 180",\n                (uid, uid, uname.lower(), mc_name.lower(), uid),')
s=sub(s,'            "totalAnticheatFlags": total_ac_flags,','            "totalAnticheatFlags": ac_reports["total"] if ac_reports is not None else 0,')
s=sub(s,'                "details": ev.get("details_json") or "{}",','                "details": json.dumps(read_report(ev.get("details_json")), ensure_ascii=False) if ev["event_type"] == "anticheat_violation" else (ev.get("details_json") or "{}"),')
s=sub(s,'        "launcherEvents": [','        "anticheatAttempts": ac_reports,\n        "launcherEvents": [')
s=sub(s,'@router.get("/api/v6/admin/players/{identifier}/dossier/export")','''@router.get("/api/v6/admin/players/{identifier}/anticheat-attempts")
def anticheat_attempts(request: Request, identifier: str, response: Response, limit: int = 100, offset: int = 0):
    actor = current_user(request, "logs.view")
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав.")
    response.headers["Cache-Control"] = "private, no-store"
    with request.app.state.database.transaction() as db:
        target = _resolve_target(db, identifier)
        reports = list_reports(db, str(target["id"]), is_admin=True, game_only=bool(target.get("game_only")), limit=max(1,min(limit,100)), offset=max(0,min(offset,100000)))
    return {"ok":True, "anticheatAttempts":reports}

@router.get("/api/v6/admin/players/{identifier}/dossier/export")''')
put('player_dossier.py',s)
s=get('admin-dossier.js')
s=sub(s,'  function renderBody(d) {','''  function renderAnticheat(d) {
    const ac = d.anticheatAttempts;
    if (!ac || !d.permissions?.isAdmin || !d.permissions?.canLogs) return '';
    const reports = ac.reports || [];
    const when = v => { const date = new Date(Number(v)); return date.toLocaleString('ru-RU', {year:'numeric', month:'2-digit', day:'2-digit', hour:'2-digit', minute:'2-digit', second:'2-digit', timeZone:'Europe/Moscow'}) + ' МСК'; };
    const states = {blocked_reported:'Вход заблокирован до запуска игры (отчёт лаунчера)', terminated_reported:'Лаунчер сообщил об остановке запущенной игры', unknown:'Старый сигнал — этап и детали не сохранены'};
    const severity = {severe:'Серьёзное',blocked:'Запрещённое',unknown:'Неизвестно'};
    const code = {blacklisted_cheat_mod:'Запрещённый чит-мод', blacklisted_utility_mod:'Запрещённый мод', modified_core_mod:'Изменён основной мод', disallowed_jvm_flag:'Недопустимый JVM-флаг', dangerous_env:'Недопустимое окружение JVM', xray_resourcepack:'X-Ray ресурс-пак', xray_shaderpack:'X-Ray шейдер', runtime_cheat_mod:'Чит-мод во время игры', runtime_blocked_mod:'Запрещённый мод во время игры', forbidden_mod_executable:'Запрещённый файл',forbidden_resourcepack_file:'Запрещённый ресурс-пак',forbidden_shaderpack_file:'Запрещённый шейдер'};
    const start = Number(ac.offset || 0), total = Number(ac.total || 0);
    let html = '<h4 style="margin:8px 0 6px;font-size:14px;color:#dce7e1">Попытки входа с запрещёнными модификациями (' + total + ')</h4>' +
      '<p style="font-size:12px;color:#9bb5aa">Источник: авторизованный лаунчер. Не является подтверждением использования чита в мире или автоматическим баном. Время получения отчёта сервером. Отсутствие записей не означает отсутствие нарушений.</p>';
    if (!reports.length) return html + '<p style="color:#9bb5aa">Сохранённых отчётов для этого аккаунта нет.</p>';
    html += '<div class="cmdos-list">' + reports.map(r => '<div class="cmdos-row"><time>' + esc(when(r.receivedAt)) + '</time><span class="cmdos-tag k-anticheat">АНТИЧИТ</span><div class="cmdos-msg"><strong>' + esc(states[r.outcome] || states.unknown) + '</strong><small>CopiMine Launcher v' + esc(r.launcherVersion || '—') + ' · мод ' + esc(r.modVersion || '—') + ' · запись ' + esc(r.id) + '</small>' + (r.findings || []).map(f => '<p style="margin:4px 0">' + esc(severity[f.severity] || severity.unknown) + ' · ' + esc(code[f.code] || f.code) + (f.artifact ? ' · ' + esc(f.artifact) : '') + '</p>').join('') + (r.truncated ? '<small>Список ограничен</small>' : '') + '</div></div>').join('') + '</div>';
    html += '<div style="display:flex;gap:8px;align-items:center;margin-top:8px"><button type="button" class="cmdos-inline-btn" data-r115-ac-page="' + Math.max(0,start-100) + '" ' + (start===0?'disabled':'') + '>Назад</button><small>' + (start+1) + '–' + (start+reports.length) + ' из ' + total + '</small><button type="button" class="cmdos-inline-btn" data-r115-ac-page="' + (start+100) + '" ' + (start+reports.length>=total?'disabled':'') + '>Далее</button></div>';
    return html;
  }
  function renderBody(d) {
    if (curTab === 'anticheat') return renderAnticheat(d);''')
s=sub(s,"          ['crashes','Краши и лаунчер (' + crashCount + ')'],","          ['crashes','Краши и лаунчер (' + crashCount + ')'],\n          ...(d.anticheatAttempts && d.permissions?.isAdmin && d.permissions?.canLogs ? [['anticheat','Античит (' + Number(d.anticheatAttempts.total || 0) + ')']] : []),")
s=sub(s,'  function wireEvents(host, d) {','''  function wireEvents(host, d) {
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
    }));''')
put('admin-dossier.js',s)
s=get('index.html');s=sub(s,'admin-dossier-20261222.js?v=dossier-20261224a','admin-dossier-20261222.js?v=r115-anticheat-a');put('index.html',s)
shutil.copyfile(Path(__file__).with_name('launcher_security.py'),out/'launcher_security.py')
for p in sorted(out.iterdir()):
 if p.is_file():print(p.name,hashlib.sha256(p.read_bytes()).hexdigest())
