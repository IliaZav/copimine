"""Bounded, account-attributed launcher security reports. Never accept client identities."""
from __future__ import annotations
import json
import re
import uuid

CODES = frozenset('disallowed_jvm_flag dangerous_env forbidden_mod_executable modified_core_mod blacklisted_cheat_mod blacklisted_utility_mod forbidden_resourcepack_file xray_resourcepack forbidden_shaderpack_file xray_shaderpack runtime_forbidden_executable runtime_cheat_mod runtime_blocked_mod runtime_forbidden_rp runtime_xray_rp runtime_forbidden_shader runtime_xray_shader'.split())
FILE_CODES = CODES - {'disallowed_jvm_flag', 'dangerous_env'}
ENV_NAMES = {'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS', 'IBM_JAVA_OPTIONS'}
ATTEMPT_ID = re.compile(r'^[0-9a-f]{32}$')
FILE_NAME = re.compile(r'^[0-9A-Za-zА-Яа-яЁё._ +()\[\]-]{1,120}$')
VERSION = re.compile(r'^[a-zA-Z0-9._+-]{1,48}$')


def normalize_report(data: dict) -> dict:
    """Both 2.0.17 flat and modern nested payloads, with no arbitrary messages or paths."""
    nested = data.get('details')
    details = nested if isinstance(nested, dict) else {}
    raw = details.get('violations')
    if not isinstance(raw, list):
        raw = data.get('violations')
    if not isinstance(raw, list):
        raw = []
    findings = []
    for value in raw[:12]:
        if not isinstance(value, dict):
            continue
        code = value.get('code')
        code = code if isinstance(code, str) and code in CODES else 'unknown'
        severity = value.get('severity')
        severity = severity if severity in ('severe', 'blocked') else 'unknown'
        target = value.get('target')
        artifact = ''
        if isinstance(target, str):
            if code in FILE_CODES:
                # No drive name, home directory, user name, command arguments, or URL.
                leaf = re.split(r'[/\\]', target)[-1]
                if FILE_NAME.fullmatch(leaf) and re.search(r'\.(?:jar|zip|dll|exe|so|dylib|class|json)$',leaf,re.I):
                    artifact = leaf
            elif code == 'dangerous_env' and target in ENV_NAMES:
                artifact = target
            elif code == 'disallowed_jvm_flag':
                flag = target.split(':', 1)[0].split('=', 1)[0].lower()
                if flag in ('-javaagent', '-agentlib', '-agentpath', '-xbootclasspath'):
                    artifact = flag
        findings.append({'code': code, 'severity': severity, 'artifact': artifact})
    runtime = details.get('runtime', data.get('runtime')) is True
    stage_in = details.get('stage')
    stage = 'runtime' if runtime or stage_in == 'runtime' else ('prelaunch' if raw or stage_in == 'prelaunch' else 'unknown')
    stage = stage if findings else 'unknown'
    # No claim of actual game join or server-confirmed cheating. Legacy {} is unknown.
    result = {'schema': 1, 'source': 'launcher_report', 'stage': stage,
              'outcome': {'runtime':'terminated_reported','prelaunch':'blocked_reported'}.get(stage,'unknown'),
              'findings': findings, 'truncated': len(raw) > 12}
    attempt = details.get('attemptId', data.get('attemptId'))
    if isinstance(attempt, str) and ATTEMPT_ID.fullmatch(attempt):
        result['attemptId'] = attempt
    return result


def serialize_report(report: dict) -> str:
    # Valid JSON even on long input; no truncation across UTF-8/JSON boundaries.
    encoded = json.dumps(report, ensure_ascii=False, separators=(',', ':'))
    assert len(encoded.encode('utf8')) < 8192
    return encoded


def read_report(raw: str) -> dict:
    try:
        value = json.loads(raw or '{}')
    except (ValueError,TypeError):
        value = {}
    if not isinstance(value,dict):
        value={}
    if value.get('schema') == 1:
        # Revalidate stored sanitized values too, even if a historical client fed arbitrary fields.
        fields = value.get('findings') if isinstance(value.get('findings'),list) else []
        report = normalize_report({'details': {'violations': [{'code': row.get('code'),'severity':row.get('severity'),'target':row.get('artifact')} for row in fields if isinstance(row,dict)], 'stage':value.get('stage'), 'attemptId':value.get('attemptId')}})
        report['truncated'] = bool(report.get('truncated') or value.get('truncated') is True)
        return report
    return normalize_report({'details':value})


def report_event_id(user_id: str, report: dict) -> str:
    attempt = report.get('attemptId')
    # Idempotency is scoped to the immutable AUTHENTICATED account, not the nickname.
    return uuid.uuid5(uuid.NAMESPACE_URL, f'https://copimine.ru/launcher/security/{user_id}/{attempt}').hex if attempt else uuid.uuid4().hex


def list_reports(db, user_id: str, *, is_admin: bool, game_only: bool=False, limit: int=100, offset: int=0) -> dict | None:
    if not is_admin:
        return None
    if game_only:
        return {'total':0, 'reports':[], 'limit':limit, 'offset':offset, 'gameOnly': True}
    # A name can be renamed/rebound. Security reports must never follow a name or the account's later UUID.
    query = " FROM cm_launcher_events WHERE user_id=%s AND event_type='anticheat_violation'"
    total = int(db.execute('SELECT COUNT(*) AS n'+query, (user_id,)).fetchone()['n'])
    rows = db.execute('SELECT id, created_s, launcher_version, mod_version, details_json'+query+' ORDER BY created_s DESC,id DESC LIMIT %s OFFSET %s', (user_id,limit,offset)).fetchall()
    reports=[]
    for row in rows:
        report=read_report(row['details_json'])
        reports.append({'id':row['id'], 'receivedAt':int(row['created_s'])*1000,
                        'launcherVersion':row['launcher_version'] if VERSION.fullmatch(row['launcher_version'] or '') else '',
                        'modVersion':row['mod_version'] if VERSION.fullmatch(row['mod_version'] or '') else '',
                        **report})
    return {'total':total,'reports':reports,'limit':limit,'offset':offset,'gameOnly':False}
