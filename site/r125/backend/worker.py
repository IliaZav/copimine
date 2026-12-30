"""Single persistent systemd worker for map jobs, bridge retention and the transactional mail outbox."""
import json
import logging
import os
import shutil
import time

from fastapi import HTTPException
from .config import Settings
from .db import Database
from .game import GameAdapter
from .mail import pump_outbox
from .maps import MapJobs, MapStorage, PublicationError
from .map_publisher import run_once as publish_bluemap_once
from .ops import SAMPLE_SECONDS, sample, sample_interval

LOG = logging.getLogger('copimine.worker')


def prune_bridge(database, settings, now=None, keep_seconds=86400):
    """Удаляет отработавшие файлы моста; финансовые факты живут в cm_site_receipts.

    Плагин принимает запрос только 120 секунд и хранит ответ ради защиты от
    повторов, поэтому сутки — с большим запасом. Иначе каталог растёт на
    десятки тысяч файлов в день и тормозит `is_dir`/чтение на каждом запросе.
    """
    root = settings.game_root / "minecraft" / "server" / "plugins" / "CopiMineWebsiteBridge"
    horizon = (int(time.time()) if now is None else int(now)) - keep_seconds
    removed = 0
    for folder in ("requests", "responses"):
        path = root / folder
        if not path.is_dir():
            continue
        with os.scandir(path) as entries:
            for entry in entries:
                try:
                    if entry.is_file(follow_symlinks=False) and entry.stat(follow_symlinks=False).st_mtime < horizon:
                        os.unlink(entry.path)
                        removed += 1
                except OSError:
                    continue
    if removed:
        LOG.info("Bridge retention removed %s files", removed)
    return removed


class MapWorker:
    def __init__(self, database, settings, game):
        self.database,self.settings,self.game=database,settings,game
        self.jobs=MapJobs(database,settings)
        self.storage=MapStorage(settings.map_root,settings.map_minimum_free_bytes)

    def rpc(self, operation, params=None):
        return self.game.rpc(operation,{'id':'map-worker','name':'Публикация карты'},params or {})['data']

    def status(self, operation):
        return self.game.status(operation)['data']

    def tick(self, now=None):
        publish_bluemap_once(self.database, self.settings)

    def complete(self,job,publication):
        self.jobs.phase(job,'completed',result=publication)
        self.database.audit({'id':job['actor_id'],'name':job['actor_name']},'map.published',job['id'],job['reason'],publication)


def main():
    import fcntl
    settings=Settings.from_env()
    settings.map_root.mkdir(parents=True,exist_ok=True)
    lock=(settings.map_root/'worker.lock').open('a')
    fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    database=Database(settings.database_url);database.initialize()
    worker=MapWorker(database,settings,GameAdapter(settings,database))
    logging.basicConfig(level=logging.INFO)
    last_sample=0
    last_prune=0
    interval=SAMPLE_SECONDS
    while True:
        try:
            worker.tick()
            if time.time()-last_prune>=3600:
                try:
                    prune_bridge(database,settings)
                except Exception as error:
                    LOG.warning('Bridge retention failed type=%s',type(error).__name__)
                last_prune=time.time()
            if (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) and settings.mail_domain_ready:pump_outbox(database,settings)
            if time.time()-last_sample>=interval:
                try:
                    sample(database,settings,worker.game)
                except Exception as error:
                    LOG.warning('Metrics sample failed type=%s',type(error).__name__)
                last_sample=time.time()
                interval=sample_interval(database)
        except Exception as error:
            LOG.error('Worker iteration failed type=%s',type(error).__name__)
        time.sleep(1)


if __name__=='__main__':main()
