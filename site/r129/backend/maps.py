"""BlueMap publication boundary: immutable, scoped snapshots and durable jobs.

The renderer writes only to its private work directory. A single worker waits for
the renderer to quiesce, copies changed content into immutable blobs, validates
both scopes, and atomically promotes ONE pointer for the complete publication.
No route exposes BlueMap's work directory or the publication control files.
"""
from pathlib import Path, PurePosixPath
import gzip
import hashlib
import io
import json
import mimetypes
import os
import re
import shutil
import threading
import time
import uuid

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse, JSONResponse, Response
from .security import current_user, fail, throttle

router = APIRouter()
DIMENSIONS = [('overworld', 'Обычный мир'), ('nether', 'Незер'), ('end', 'Энд')]
# BlueMap may name a map "public_overworld" or "public-overworld"; this is the
# one explicit table both the publisher and the asset scope check read.
MAP_IDS = {scope: {dim: (scope + '-' + dim, scope + '_' + dim) for dim, _ in DIMENSIONS}
           for scope in ('public', 'admin')}
ACTIVE = ('queued', 'waiting_for_resources', 'running', 'validating', 'publishing')
DEFAULTS = dict(enabled=True, autoRefresh=True, intervalMinutes=720, minAgeMinutes=0,
                showPlayers=False, positionDelaySeconds=0, perspective=False, firstPerson=False)
VERSION = re.compile(r'[a-f0-9]{32}\Z')

_HEAD_PNG_RE = re.compile(r'maps/[^/]+/assets/playerheads/([0-9a-fA-F-]{32,36})\.png\Z')
_TRAIL_PALETTE = (
    (62, 232, 158),   # emerald
    (77, 198, 255),   # sky
    (246, 201, 88),   # amber
    (255, 134, 154),  # coral
    (198, 146, 255),  # violet
    (120, 240, 224),  # aqua
    (255, 168, 92),   # tangerine
)


class PublicationError(Exception):
    pass


def encoded(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':'))


def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_name('.' + path.name + '.' + uuid.uuid4().hex)
    try:
        with temp.open('x', encoding='utf-8') as stream:
            stream.write(encoded(value)); stream.flush(); os.fsync(stream.fileno())
        os.replace(temp, path)
        if os.name != 'nt':
            fd = os.open(path.parent, os.O_RDONLY | os.O_DIRECTORY)
            try: os.fsync(fd)
            finally: os.close(fd)
    finally:
        temp.unlink(missing_ok=True)


class MapStorage:
    def __init__(self, root, minimum_free=5 * 1024**3):
        self.root, self.minimum_free = Path(root), minimum_free
        self._source_index={}

    def _remove_generated(self,path):
        resolved=path.resolve()
        if path.is_symlink() or resolved==self.root.resolve() or not resolved.is_relative_to(self.root.resolve()):
            raise PublicationError('unsafe_cleanup_target')
        shutil.rmtree(resolved)

    def current(self):
        try:
            data = json.loads((self.root / 'current.json').read_text(encoding='utf-8'))
            return data if VERSION.fullmatch(data.get('version', '')) else {}
        except (OSError, ValueError):
            return {}

    @staticmethod
    def relative(asset):
        if not asset or any(c in asset for c in ('\\', '%', '\x00', ':')):
            raise PublicationError('invalid_path')
        parts = asset.split('/')
        if any(not p or p.startswith('.') for p in parts):
            raise PublicationError('invalid_path')
        return PurePosixPath(asset)

    def asset(self, scope, version, asset):
        if scope not in ('public', 'private') or not VERSION.fullmatch(version):
            raise PublicationError('invalid_path')
        relative = self.relative(asset)
        expected = 'public' if scope == 'public' else 'admin'
        allowed_ids = {name for pair in MAP_IDS[expected].values() for name in pair}
        if relative.parts[0] == 'maps' and (len(relative.parts) < 3 or relative.parts[1] not in allowed_ids):
            raise PublicationError('wrong_scope')
        base = self.root / 'versions' / version / scope
        path = base.joinpath(*relative.parts)
        if not path.resolve().is_relative_to(base.resolve()) or path.is_symlink():
            raise PublicationError('invalid_path')
        if not path.is_file() and path.with_name(path.name + '.gz').is_file():
            path = path.with_name(path.name + '.gz')
        if not path.is_file():
            raise PublicationError('missing_asset')
        return path

    def _blob(self, source, destination, stats):
        for attempt in range(3):
            try:
                self._blob_once(source, destination, stats)
                return
            except PublicationError as err:
                if str(err) == 'source_changed_during_copy' and attempt < 2:
                    time.sleep(0.2 * (attempt + 1))
                    continue
                raise

    def _blob_once(self, source, destination, stats):
        if source.is_symlink() or not source.is_file():
            raise PublicationError('unsafe_source')
        before = source.stat()
        identity=[before.st_size,before.st_mtime_ns,before.st_ctime_ns,before.st_ino]
        cache_key=str(source.resolve())
        cached=self._source_index.get(cache_key,{})
        if cached.get('identity')==identity and re.fullmatch('[a-f0-9]{64}',str(cached.get('hash',''))):
            blob=self.root/'blobs'/cached['hash']
            if blob.is_file() and blob.stat().st_size==before.st_size:
                destination.parent.mkdir(parents=True,exist_ok=True)
                os.link(blob,destination)
                stats['reusedFiles']+=1;stats['files']+=1
                return
        if before.st_size > 256 * 1024**2:
            raise PublicationError('oversized_asset')
        if shutil.disk_usage(self.root).free < self.minimum_free + before.st_size * 2:
            raise PublicationError('low_disk_space')
        temp = self.root / 'blobs' / ('.' + uuid.uuid4().hex)
        hasher = hashlib.sha256()
        try:
            with source.open('rb') as reader, temp.open('xb') as writer:
                while block := reader.read(1024 * 1024):
                    hasher.update(block); writer.write(block);stats['sourceBytesRead']+=len(block)
                writer.flush(); os.fsync(writer.fileno())
            after = source.stat()
            if (before.st_size, before.st_mtime_ns) != (after.st_size, after.st_mtime_ns):
                raise PublicationError('source_changed_during_copy')
            if source.name.endswith(('.json', '.json.gz')):
                opener = gzip.open if source.suffix == '.gz' else open
                with opener(temp, 'rt', encoding='utf-8') as file:
                    json.load(file)
            elif source.name.endswith('.gz'):
                with gzip.open(temp, 'rb') as file:
                    while file.read(1024 * 1024): pass  # Verify gzip CRC before promotion.
            blob = temp.parent / hasher.hexdigest()
            if blob.exists():
                stats['reusedFiles'] += 1
            else:
                if os.name != 'nt': os.chmod(temp, 0o440)
                os.replace(temp, blob)
                stats['newBytes'] += before.st_size
            destination.parent.mkdir(parents=True, exist_ok=True)
            os.link(blob, destination)
            stats['files'] += 1
            self._source_index[cache_key]={'identity':identity,'hash':hasher.hexdigest()}
        except PublicationError:
            raise
        except (OSError, ValueError, EOFError) as error:
            raise PublicationError('invalid_asset') from error
        finally:
            temp.unlink(missing_ok=True)

    def publish(self, source, version, on_phase=lambda phase: None):
        if not VERSION.fullmatch(version):
            raise PublicationError('invalid_version')
        source = Path(source)
        self.root.mkdir(parents=True, exist_ok=True)
        (self.root / 'blobs').mkdir(exist_ok=True)
        stage = self.root / 'staging' / version
        if stage.exists():
            self._remove_generated(stage)
        stage.mkdir(parents=True)
        stats = dict(version=version, publishedAt=int(time.time()), files=0, newBytes=0, reusedFiles=0, sourceBytesRead=0, dimensions={}, scopeFiles={'public': 0, 'private': 0})
        try:self._source_index=json.loads((self.root/'source-index.json').read_text(encoding='utf-8'))
        except (OSError,ValueError):self._source_index={}
        try:
            if shutil.disk_usage(self.root).free < self.minimum_free:
                raise PublicationError('low_disk_space')
            settings = json.loads((source / 'settings.json').read_text(encoding='utf-8'))
            if not (source / 'index.html').is_file() or not isinstance(settings.get('maps'), list):
                raise PublicationError('missing_webapp')
            raw_ids = [m if isinstance(m, str) else m.get('id') for m in settings['maps']]
            for scope, prefix in [('public', 'public-'), ('private', 'admin-')]:
                target = stage / scope; target.mkdir()
                ids = [candidate for d,_ in DIMENSIONS
                       for candidate in MAP_IDS['public' if scope == 'public' else 'admin'][d]
                       if candidate in raw_ids]
                if not ids:
                    raise PublicationError('no_maps_in_scope')
                # Explicit viewer settings only: no scripts, external map roots or private IDs.
                safe = {k: v for k, v in settings.items() if k in {'version', 'resolutionDefault', 'minZoomDistance', 'maxZoomDistance', 'hiresSliderMax', 'hiresSliderDefault', 'hiresSliderMin', 'lowresSliderMax', 'lowresSliderDefault', 'lowresSliderMin'}}
                safe.update(maps=ids, mapDataRoot='maps', liveDataRoot='maps', useCookies=False, scripts=[], styles=[], clientDecompression=False, defaultToFlatView=True)
                atomic_json(target / 'settings.json', safe)
                for file in source.rglob('*'):
                    if not file.is_file():
                        if file.is_symlink(): raise PublicationError('unsafe_source')
                        continue
                    rel = file.relative_to(source)
                    if file.is_symlink(): raise PublicationError('unsafe_source')
                    if any(p.startswith('.') for p in rel.parts): continue
                    if rel.parts[0] == 'maps':
                        if len(rel.parts) < 3 or rel.parts[1] not in ids: continue
                        if 'live' in rel.parts or file.name in ('players.json', 'markers.json', 'players.json.gz', 'markers.json.gz'): continue
                    elif rel.as_posix() == 'settings.json':
                        continue
                    elif rel.parts[0] not in ('assets', 'lang', 'index.html', 'favicon.png', 'favicon.ico', 'manifest.webmanifest', 'robots.txt'):
                        continue
                    if stats['files'] > 2500000: raise PublicationError('asset_limit')
                    self._blob(file, target / rel, stats)
                    if rel.parts[0] == 'maps':
                        stats['scopeFiles'][scope] = stats['scopeFiles'].get(scope, 0) + 1
                for map_id in ids:
                    metadata = target / 'maps' / map_id / 'settings.json'
                    if not metadata.is_file(): raise PublicationError('missing_map_metadata')
                    content = json.loads(metadata.read_text(encoding='utf-8'))
                    if not isinstance(content, dict): raise PublicationError('invalid_map_metadata')
                stats['dimensions'][scope] = ids
            on_phase('validating')
            atomic_json(stage / 'manifest.json', stats)
            (self.root / 'versions').mkdir(exist_ok=True)
            final = self.root / 'versions' / version
            if final.exists(): raise PublicationError('version_exists')
            os.replace(stage, final)
            on_phase('publishing')
            previous = self.current()
            if previous: atomic_json(self.root / 'previous.json', previous)
            atomic_json(self.root / 'current.json', stats)
            atomic_json(self.root / 'source-index.json', self._source_index)
            return stats
        except PublicationError:
            raise
        except (OSError, ValueError, KeyError) as error:
            raise PublicationError('invalid_publication') from error
        finally:
            if stage.exists(): self._remove_generated(stage)

    def cleanup(self, keep=2):
        """Delete only expired immutable publications, then unreachable immutable blobs."""
        versions = self.root / 'versions'
        current = self.current().get('version')
        if not versions.is_dir(): return
        ordered = sorted((p for p in versions.iterdir() if p.is_dir() and VERSION.fullmatch(p.name)), key=lambda p:p.stat().st_mtime, reverse=True)
        protected = {p.name for p in ordered[:max(2, keep)]} | {current}
        try: protected.add(json.loads((self.root/'previous.json').read_text())['version'])
        except (OSError,ValueError,KeyError): pass
        for path in ordered:
            if path.name not in protected: self._remove_generated(path)
        for blob in (self.root / 'blobs').iterdir():
            if re.fullmatch('[a-f0-9]{64}',blob.name) and blob.stat().st_nlink == 1:
                blob.unlink()


_MAP_CFG_CACHE = {'at': 0.0, 'val': None}

class MapJobs:
    def __init__(self, database, settings):
        self.database, self.settings = database, settings

    def config(self):
        now = time.monotonic()
        if _MAP_CFG_CACHE['val'] is not None and now - _MAP_CFG_CACHE['at'] < 10.0:
            return dict(_MAP_CFG_CACHE['val'])
        val = dict(DEFAULTS, **self.database.setting('map.settings', {}))
        _MAP_CFG_CACHE['at'] = now
        _MAP_CFG_CACHE['val'] = val
        return dict(val)

    def status(self):
        with self.database.transaction() as db:
            row = db.execute('SELECT * FROM cm_site_map_jobs ORDER BY created_s DESC,id DESC LIMIT 1').fetchone()
            success = db.execute("SELECT * FROM cm_site_map_jobs WHERE status='completed' ORDER BY updated_s DESC LIMIT 1").fetchone()
        return dict(settings=self.config(), job=dict(row) if row else None,
                    lastSuccessAt=success['updated_s'] if success else None,
                    nextScheduledAt=self.database.setting('map.next_due', 0) if self.config()['autoRefresh'] else None,
                    markerCapability=False)

    def configure(self, data, actor):
        data=dict(data)
        reason=data.pop('reason','Изменение настроек карты')
        if not isinstance(reason,str) or not 5 <= len(reason.strip()) <= 500: fail(400,'reason_required','Укажите причину изменения настроек карты.')
        if set(data) - set(DEFAULTS): fail(400,'map_settings','Неизвестный параметр карты.')
        config = self.config()
        for key in ('enabled','autoRefresh','showPlayers','perspective','firstPerson'):
            if key in data and type(data[key]) is not bool: fail(400,'map_settings','Ожидался переключатель.')
        for key, low, high in [('intervalMinutes',60,10080),('minAgeMinutes',0,1440),('positionDelaySeconds',0,3600)]:
            if key in data and (type(data[key]) is not int or not low <= data[key] <= high): fail(400,'map_settings','Проверьте интервал: от 60 минут до 7 дней; задержка публикации — до суток.')
        if data.get('showPlayers'): fail(409,'markers_unavailable','Метки игроков отключены до проверки vanish и приватности на сервере.')
        config.update(data)
        _MAP_CFG_CACHE['at']=0.0; self.database.set_setting('map.settings',config,actor['id'])
        if 'intervalMinutes' in data or 'autoRefresh' in data:
            self.database.set_setting('map.next_due',int(time.time())+config['intervalMinutes']*60,actor['id'])
        self.database.audit(actor,'map.settings',reason=reason.strip(),details=config)
        return config

    def enqueue(self, actor, key, reason, now=None):
        if not isinstance(key,str) or not re.fullmatch(r'[A-Za-z0-9:_-]{8,120}',key): fail(400,'idempotency_key','Обновите страницу и повторите запрос.')
        if not isinstance(reason,str) or not 5 <= len(reason.strip()) <= 500: fail(400,'reason_required','Укажите причину обновления карты (5–500 символов).')
        now = int(time.time()) if now is None else now
        with self.database.transaction() as db:
            if not self.database.sqlite: db.execute('SELECT pg_advisory_xact_lock(718204631)')
            old = db.execute('SELECT * FROM cm_site_map_jobs WHERE actor_id=%s AND request_key=%s',(actor['id'],key)).fetchone()
            if old: return dict(old),True
            active = db.execute("SELECT * FROM cm_site_map_jobs WHERE status IN ('queued','waiting_for_resources','running','validating','publishing') ORDER BY created_s LIMIT 1").fetchone()
            if active: return dict(active),True
            job=dict(id=uuid.uuid4().hex,actor_id=actor['id'],actor_name=actor['name'],reason=reason.strip(),request_key=key,status='queued',created_s=now,updated_s=now,error='',result='{}')
            db.execute('INSERT INTO cm_site_map_jobs(id,actor_id,actor_name,reason,request_key,status,created_s,updated_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)',tuple(job[k] for k in ('id','actor_id','actor_name','reason','request_key','status','created_s','updated_s')))
        self.database.audit(actor,'map.request',job['id'],reason,{'jobId':job['id'],'status':'queued'})
        return job,False

    def schedule(self, now=None):
        now=int(time.time()) if now is None else now
        config=self.config()
        if not config['autoRefresh']: return None
        # Serialize schedule ownership with the same database advisory lock as enqueue.
        due=self.database.setting('map.next_due',0)
        if not due:
            self.database.set_setting('map.next_due',now+config['intervalMinutes']*60,'scheduler');return None
        if now < due: return None
        actor={'id':'scheduler','name':'Расписание'}
        job,duplicate=self.enqueue(actor,'schedule:'+str(due),'Обновление по расписанию',now)
        self.database.set_setting('map.next_due',now+config['intervalMinutes']*60,'scheduler')
        return None if duplicate else job

    def phase(self, job, status, error='', result=None):
        with self.database.transaction() as db:
            db.execute('UPDATE cm_site_map_jobs SET status=%s,updated_s=%s,error=%s,result=%s WHERE id=%s',(status,int(time.time()),error,encoded(result or {}),job['id']))


def map_service(request):
    return MapJobs(request.app.state.database,request.app.state.settings)


@router.get('/api/v6/map')
def public_metadata(request: Request):
    settings=request.app.state.settings
    config=map_service(request).config()
    current=MapStorage(settings.map_root).current()
    ids=current.get('dimensions',{}).get('public',[]) if config['enabled'] else []
    version=current.get('version')
    return dict(enabled=config['enabled'],mode='explored_only',players=[],publishedAt=current.get('publishedAt'),version=version,
                perspective=bool(config['perspective']),firstPerson=bool(config['firstPerson']),
                dimensions=[dict(id=d,name=name,available=any(x+d in ids for x in ('public-','public_'))) for d,name in DIMENSIONS],
                viewerUrl=f'/maps/public/{version}/index.html' if version and config['enabled'] else None,
                privacy='Показаны только территории, открытые игроками (чанки с реальным присутствием игроков). Заранее прогруженные пустые чанки скрыты до исследования.')


@router.get('/api/v6/admin/map')
def admin_metadata(request: Request):
    current_user(request,'map.view')
    current=MapStorage(request.app.state.settings.map_root).current()
    version=current.get('version')
    pub_ids=current.get('dimensions',{}).get('public',[])
    adm_ids=current.get('dimensions',{}).get('private',[])
    return dict(map_service(request).status(),mode='full_pregenerated',publication=current,
                dimensionsPublic=[dict(id=d,name=name,available=any(x+d in pub_ids for x in ('public-','public_'))) for d,name in DIMENSIONS],
                dimensionsAdmin=[dict(id=d,name=name,available=any(x+d in adm_ids for x in ('admin-','admin_'))) for d,name in DIMENSIONS],
                scopeFiles=current.get('scopeFiles') or {},
                viewerUrl=f'/maps/private/{version}/index.html' if version else None)


@router.post('/api/v6/admin/map/settings')
async def configure_map(request: Request):
    actor=current_user(request,'map.manage',fresh=True)
    return dict(settings=map_service(request).configure(await request.json(),actor),ok=True)


@router.post('/api/v6/admin/map/refresh',status_code=202)
async def refresh_map(request: Request):
    actor=current_user(request,'map.manage',fresh=True)
    data=await request.json()
    throttle(request.app.state.database,'map-refresh:'+actor['id'],30,60)
    job,duplicate=map_service(request).enqueue(actor,data.get('key'),data.get('reason'))
    return dict(job=job,duplicate=duplicate,message='Обновление уже выполняется.' if duplicate else 'Поставлено в очередь.')


_LIVE_MAP_LOCK = threading.Lock()
_LIVE_MAP_CACHE: dict = {"at": 0.0, "data": None}
_HEAD_PNG_CACHE: dict[str, tuple[float, bytes]] = {}
_HEAD_PNG_LOCK = threading.Lock()
_STEVE_FALLBACK_PNG: bytes | None = None


def _default_steve_head_png(seed_key: str = "") -> bytes:
    """Crisp 32x32 nearest-neighbor Minecraft head fallback (local PIL, zero external latency)."""
    global _STEVE_FALLBACK_PNG
    try:
        from PIL import Image
        # Subtle deterministic hair/eye tint variation per UUID if seed given, else classic Steve
        h = int(hashlib.sha256(seed_key.encode()).hexdigest()[:6], 16) if seed_key else 0
        hair_pal = [(61, 39, 24), (44, 34, 28), (112, 68, 34), (72, 46, 78), (34, 52, 64), (92, 40, 32)]
        eye_pal = [(61, 75, 140), (42, 138, 96), (124, 72, 168), (58, 128, 162), (168, 114, 48)]
        hair = hair_pal[h % len(hair_pal)] if seed_key else (61, 39, 24)
        eye = eye_pal[(h >> 4) % len(eye_pal)] if seed_key else (61, 75, 140)
        skin = (198, 144, 107)
        nose = (155, 105, 74)
        mouth = (99, 60, 38)
        white = (248, 250, 252)
        img = Image.new("RGBA", (8, 8), (*skin, 255))
        px = img.load()
        for x in range(8):
            px[x, 0] = (*hair, 255)
            px[x, 1] = (*hair, 255)
        px[0, 2] = (*hair, 255)
        px[7, 2] = (*hair, 255)
        px[1, 4] = (*white, 255); px[2, 4] = (*eye, 255)
        px[5, 4] = (*eye, 255); px[6, 4] = (*white, 255)
        px[3, 5] = (*nose, 255); px[4, 5] = (*nose, 255)
        for x in range(2, 6):
            px[x, 6] = (*mouth, 255)
        out = img.resize((32, 32), Image.NEAREST)
        buf = io.BytesIO()
        out.save(buf, "PNG")
        return buf.getvalue()
    except Exception:
        if _STEVE_FALLBACK_PNG is None:
            # Minimal valid 1x1 emerald PNG fallback if Pillow absent
            _STEVE_FALLBACK_PNG = (
                b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
                b"\x08\x02\x00\x00\x00\x90wS\xde\x00\x00\x00\x0cIDATx\x9cc\x64\xf8\xcf"
                b"\x00\x00\x02\x02\x01\x01\xe2\x21\xbc\x33\x00\x00\x00\x00IEND\xaeB`\x82"
            )
        return _STEVE_FALLBACK_PNG


def _admin_playerhead_png(database, raw_uuid: str) -> bytes:
    """Render 32x32 Minecraft head PNG for BlueMap admin layer from cm_site_skins or crisp local fallback."""
    from .domain import _render_head, _skin_cache_get, _skin_key, _texture_bytes
    key = _skin_key(raw_uuid)
    if not key:
        return _default_steve_head_png("")
    now = time.monotonic()
    with _HEAD_PNG_LOCK:
        hit = _HEAD_PNG_CACHE.get(key)
        if hit and (now - hit[0]) < 180.0:
            return hit[1]
    png = None
    uuid_full = f"{key[:8]}-{key[8:12]}-{key[12:16]}-{key[16:20]}-{key[20:]}"
    try:
        with database.transaction() as db:
            row = db.execute("SELECT texture FROM cm_site_skins WHERE player_uuid=%s", (uuid_full,)).fetchone()
        if row and row["texture"]:
            png = _render_head(_texture_bytes(row["texture"]), scale=4)
    except Exception:
        png = None
    if not png:
        cached_tex, _ = _skin_cache_get("t:" + key)
        if cached_tex:
            png = _render_head(cached_tex, scale=4)
    if not png:
        cached_av, mime = _skin_cache_get("a:" + key)
        if cached_av and mime == "image/png" and cached_av.startswith(b"\x89PNG"):
            png = cached_av
    if not png:
        png = _default_steve_head_png(key)
    with _HEAD_PNG_LOCK:
        if len(_HEAD_PNG_CACHE) > 256:
            _HEAD_PNG_CACHE.clear()
        _HEAD_PNG_CACHE[key] = (now, png)
    return png


def _trail_color_for_uuid(uid: str, trip_active: bool) -> dict:
    if trip_active:
        return {'r': 206, 'g': 122, 'b': 255, 'a': 0.94}
    idx = int(hashlib.sha256(uid.encode()).hexdigest()[:4], 16) % len(_TRAIL_PALETTE)
    r, g, b = _TRAIL_PALETTE[idx]
    return {'r': r, 'g': g, 'b': b, 'a': 0.90}


def _fetch_live_map_players(database=None, force: bool = False) -> dict:
    """Zero-load 2-second cached snapshot of online players + trails + site IDs from Fabric loopback bridge."""
    now = time.monotonic()
    with _LIVE_MAP_LOCK:
        if not force and _LIVE_MAP_CACHE["data"] is not None and (now - _LIVE_MAP_CACHE["at"]) < 2.0:
            return _LIVE_MAP_CACHE["data"]
    from .admin_console import _bridge_request
    try:
        qs = "/internal/admin/live-world?includeItems=0" + ("&fresh=1" if force else "")
        status, data = _bridge_request("GET", qs)
        if status == 200 and isinstance(data, dict) and data.get("ok"):
            raw_players = data.get("players") if isinstance(data.get("players"), list) else []
            site_by_uuid: dict[str, dict] = {}
            site_by_name: dict[str, dict] = {}
            if database is not None and raw_players:
                uuids = [str(p.get("uuid") or "") for p in raw_players if p.get("uuid")]
                names = [str(p.get("name") or "").lower() for p in raw_players if p.get("name")]
                try:
                    with database.transaction() as db:
                        if uuids:
                            ph = ",".join(["%s"] * len(uuids))
                            for row in db.execute(
                                f"SELECT id, name, minecraft_uuid, minecraft_name, role FROM cm_site_users WHERE minecraft_uuid IN ({ph})",
                                tuple(uuids),
                            ).fetchall():
                                drow = dict(row)
                                site_by_uuid[str(drow.get("minecraft_uuid") or "")] = drow
                                if drow.get("minecraft_name"):
                                    site_by_name[str(drow["minecraft_name"]).lower()] = drow
                        if names:
                            ph = ",".join(["%s"] * len(names))
                            for row in db.execute(
                                f"SELECT id, name, minecraft_uuid, minecraft_name, role FROM cm_site_users WHERE LOWER(minecraft_name) IN ({ph}) OR name_norm IN ({ph})",
                                tuple(names) + tuple(names),
                            ).fetchall():
                                drow = dict(row)
                                if drow.get("minecraft_uuid"):
                                    site_by_uuid.setdefault(str(drow["minecraft_uuid"]), drow)
                                if drow.get("minecraft_name"):
                                    site_by_name.setdefault(str(drow["minecraft_name"]).lower(), drow)
                                if drow.get("name"):
                                    site_by_name.setdefault(str(drow["name"]).lower(), drow)
                except Exception:
                    pass
            enriched = []
            for p in raw_players:
                uid = str(p.get("uuid") or "")
                pname = str(p.get("name") or "")
                su = site_by_uuid.get(uid) or site_by_name.get(pname.lower())
                row = dict(p)
                row["siteUserId"] = str(su["id"]) if su else uid
                row["role"] = str(su.get("role") or "player") if su else "player"
                row["avatarUrl"] = f"/api/v6/skin/{uid}/avatar" if uid else ""
                enriched.append(row)
            payload = {
                "ok": True,
                "available": True,
                "release": data.get("release", "R129"),
                "tps": data.get("tps"),
                "mspt": data.get("mspt"),
                "capturedAtMs": data.get("capturedAtMs"),
                "onlineCount": len(enriched),
                "players": enriched,
            }
            with _LIVE_MAP_LOCK:
                _LIVE_MAP_CACHE["at"] = now
                _LIVE_MAP_CACHE["data"] = payload
            return payload
    except Exception:
        pass
    return {"ok": True, "available": False, "onlineCount": 0, "players": []}


def _bluemap_dim_from_asset(asset: str) -> str:
    low = asset.lower()
    if "_nether/" in low or "-nether/" in low or "/nether/" in low:
        return "nether"
    if "_end/" in low or "-end/" in low or "/end/" in low:
        return "end"
    return "overworld"


@router.get('/api/v6/admin/map/players')
def admin_map_players(request: Request, fresh: int = 0):
    current_user(request, 'map.view')
    return JSONResponse(
        _fetch_live_map_players(database=request.app.state.database, force=bool(fresh)),
        headers={'Cache-Control': 'private, no-store'},
    )


@router.get('/maps/{scope}/{version}/{asset:path}')
def map_asset(scope: str, version: str, asset: str, request: Request):
    if scope == 'private': current_user(request,'map.view')
    elif scope != 'public': fail(404,'not_found','Карта не найдена.')
    config=map_service(request).config()
    if scope == 'public' and not config['enabled']: fail(404,'map_disabled','Публичная карта отключена.')

    # Real 32x32 Minecraft player head PNGs for BlueMap Admin live markers (NEVER exposed on public map!)
    head_m = _HEAD_PNG_RE.fullmatch(asset)
    if head_m:
        if scope != 'private':
            fail(404, 'not_found', 'Файл карты не найден.')
        png = _admin_playerhead_png(request.app.state.database, head_m.group(1))
        return Response(
            content=png,
            media_type='image/png',
            headers={'Cache-Control': 'private, max-age=120', 'X-Frame-Options': 'SAMEORIGIN'},
        )

    # Public map never exposes live player positions or trails; Admin (private) map serves live heads + trails!
    if '/live/' in '/'+asset or asset.endswith(('/players.json','/markers.json')):
        if scope == 'private' and asset.endswith('/players.json'):
            snap = _fetch_live_map_players(database=request.app.state.database)
            dim = _bluemap_dim_from_asset(asset)
            bm_players = []
            for p in snap.get('players') or []:
                pdim = str(p.get('dim') or 'overworld')
                bm_players.append({
                    'uuid': str(p.get('uuid') or ''),
                    'name': str(p.get('name') or 'Игрок'),
                    'foreign': pdim != dim,
                    'position': {'x': float(p.get('x') or 0), 'y': float(p.get('y') or 64), 'z': float(p.get('z') or 0)},
                    'rotation': {'pitch': float(p.get('pitch') or 0), 'yaw': float(p.get('yaw') or 0), 'roll': 0.0},
                })
            return JSONResponse({'players': bm_players}, headers={'Cache-Control': 'private, no-store', 'X-Frame-Options': 'SAMEORIGIN'})
        if scope == 'private' and asset.endswith('/markers.json'):
            snap = _fetch_live_map_players(database=request.app.state.database)
            dim = _bluemap_dim_from_asset(asset)
            trail_markers = {}
            for p in snap.get('players') or []:
                if str(p.get('dim') or 'overworld') != dim:
                    continue
                uid = str(p.get('uuid') or '')
                name = str(p.get('name') or 'Игрок')
                pts = p.get('trail') if isinstance(p.get('trail'), list) else []
                if len(pts) >= 2:
                    line = [
                        {'x': float(pt.get('x') or 0), 'y': float(pt.get('y') or 64) + 1.2, 'z': float(pt.get('z') or 0)}
                        for pt in pts
                    ]
                    last = line[-1]
                    trail_markers[f'trail-{uid}'] = {
                        'type': 'line',
                        'label': f'Путь {name}',
                        'detail': f'{name} · {len(line)} точек перемещения',
                        'position': {'x': last['x'], 'y': last['y'] + 0.5, 'z': last['z']},
                        'line': line,
                        'lineWidth': 3,
                        'lineColor': _trail_color_for_uuid(uid, bool(p.get('tripActive'))),
                        'depthTest': False,
                        'listed': True,
                        'minDistance': 0,
                        'maxDistance': 1000000,
                    }
            return JSONResponse(
                {
                    'copimine-live-trails': {
                        'label': 'Маршруты игроков',
                        'toggleable': True,
                        'defaultHidden': False,
                        'sorting': 0,
                        'markers': trail_markers,
                    }
                },
                headers={'Cache-Control': 'private, no-store', 'X-Frame-Options': 'SAMEORIGIN'},
            )
        return Response(status_code=204,headers={'Cache-Control':'no-store'})
    try: path=MapStorage(request.app.state.settings.map_root).asset(scope,version,asset)
    except PublicationError as error:
        if str(error)=='missing_asset' and '/tiles/' in asset:
            return Response(status_code=204,headers={'Cache-Control':'private, no-store' if scope=='private' else 'public, max-age=31536000, immutable'})
        fail(404,'not_found','Файл карты не найден.')
    # Publication flags are applied per request so the admin toggles work without a re-render.
    if path.name == 'settings.json':
        try: metadata = json.loads(path.read_text(encoding='utf-8'))
        except (OSError, ValueError): fail(404,'not_found','Файл карты не найден.')
        if not isinstance(metadata, dict): fail(404,'not_found','Файл карты не найден.')
        if scope == 'public':
            if asset == 'settings.json':
                metadata['defaultToFlatView'] = not bool(config['perspective'])
                metadata['scripts'] = []
                metadata['styles'] = []
            else:
                metadata['perspectiveView'] = bool(config['perspective'])
                metadata['freeFlightView'] = bool(config['firstPerson'])
                metadata['flatView'] = True
                if asset.split('/')[1].endswith(('_nether', '_end')):
                    metadata['ambientLight'] = max(float(metadata.get('ambientLight') or 0), 0.7)
        else:
            if asset == 'settings.json':
                metadata['defaultToFlatView'] = True
                metadata['scripts'] = ['/assets/js/bluemap-admin-live-r129.js?v=r129']
                metadata['styles'] = ['/assets/bluemap-admin-live-r129.css?v=r129']
            else:
                metadata['flatView'] = True
                if asset.split('/')[1].endswith(('_nether', '_end')):
                    metadata['ambientLight'] = max(float(metadata.get('ambientLight') or 0), 0.7)
        return JSONResponse(metadata, headers={'Cache-Control':'no-store','X-Frame-Options':'SAMEORIGIN'})
    headers={'Cache-Control':'private, no-store' if scope=='private' else 'public, max-age=31536000, immutable',
             'X-Frame-Options':'SAMEORIGIN','Content-Security-Policy':"default-src 'self' data: blob:; script-src 'self' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; frame-ancestors 'self'"}
    name=path.name
    if name.endswith('.gz'):
        headers['Content-Encoding']='gzip';name=name[:-3]
    media=mimetypes.guess_type(name)[0] or ('application/octet-stream' if name.endswith('.prbm') else None)
    return FileResponse(path,media_type=media,headers=headers)
