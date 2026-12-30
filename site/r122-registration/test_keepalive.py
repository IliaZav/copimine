"""No production email, no real account: isolated queue contract."""
from datetime import datetime, timezone, timedelta
from pathlib import Path
import tempfile
import unittest
from backend.config import Settings
from backend.db import Database
from backend.mail_keepalive import enqueue


class DailyMailTests(unittest.TestCase):
    def test_idempotent_per_local_date(self):
        with tempfile.TemporaryDirectory() as t:
            cfg = Settings(database_url='sqlite:///'+str(Path(t)/'fixture.db'),secret_key='fixture-only-not-live',smtp_host='localhost',mail_domain_ready=True)
            d = Database(cfg.database_url); d.initialize()
            x = datetime(2026,12,30,10,0,tzinfo=timezone(timedelta(hours=3)))
            self.assertEqual(enqueue(d,cfg,'test@example.invalid',x)['id'], 'mail-health-2026-12-30')
            self.assertEqual(enqueue(d,cfg,'test@example.invalid',x)['id'], 'mail-health-2026-12-30')
            self.assertEqual(enqueue(d,cfg,'test@example.invalid',x+timedelta(days=1))['id'], 'mail-health-2026-12-31')
            with d.transaction() as q:
                self.assertEqual(q.execute('select count(*) as n from cm_site_mail_outbox').fetchone()['n'],2)
            self.assertEqual(enqueue(d,cfg,'test2@example.invalid',x,slot='evening')['id'], 'mail-health-evening-slot-2026-12-30')
            self.assertEqual(enqueue(d,cfg,'test2@example.invalid',x,slot='evening')['id'], 'mail-health-evening-slot-2026-12-30')
            with d.transaction() as con:
                self.assertEqual(con.execute('select count(*) as n from cm_site_mail_outbox').fetchone()['n'],3)


if __name__ == '__main__':
    unittest.main()
