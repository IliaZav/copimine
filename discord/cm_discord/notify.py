"""Durable at-most-once state; no Discord user or CopiMine ballot identifiers."""
import hashlib
import sqlite3
from contextlib import closing
from dataclasses import dataclass
from .views import RANK, link


@dataclass(frozen=True)
class Notice:
    text: str
    nonce: str


class Announcements:
    def __init__(self, path):
        self.path = path

    def claim(self, guild, channel, snap):
        scope = str(guild), str(channel)
        detail = None
        suffix = ""
        stage = snap.cycle, snap.round, snap.phase
        with closing(sqlite3.connect(self.path, timeout=3.0)) as db, db:
            db.execute("PRAGMA synchronous=FULL")
            db.execute("BEGIN IMMEDIATE")
            db.execute("""CREATE TABLE IF NOT EXISTS civic_checkpoint (
                guild TEXT NOT NULL, channel TEXT NOT NULL, cycle INTEGER NOT NULL,
                round INTEGER NOT NULL, phase TEXT NOT NULL, PRIMARY KEY (guild, channel))
                WITHOUT ROWID""")
            prev = db.execute("SELECT cycle,round,phase FROM civic_checkpoint WHERE guild=? AND channel=?", scope).fetchone()
            if prev is not None and order(stage) < order(prev):
                return None
            if snap.phase == "PRESIDENT":
                db.execute("""CREATE TABLE IF NOT EXISTS civic_laws (
                    guild TEXT, channel TEXT, cycle INTEGER, digest TEXT,
                    PRIMARY KEY (guild,channel,cycle,digest)) WITHOUT ROWID""")
                additions = []
                for stamp, title in snap.laws:
                    digest = hashlib.sha256(f"{stamp}:{title}".encode()).hexdigest()
                    inserted = db.execute("INSERT OR IGNORE INTO civic_laws VALUES (?,?,?,?)",
                                          (*scope, snap.cycle, digest)).rowcount
                    if inserted:
                        additions.append((digest, title))
                if prev == stage and additions:
                    suffix = ":" + ":".join(key for key, _ in additions)
                    detail = "**Решения президента**\n" + "\n".join("• " + title for _, title in additions)
                    detail += "\n" + link("/elections")
            if prev == stage and not detail:
                return None
            db.execute("""INSERT INTO civic_checkpoint VALUES (?,?,?,?,?) ON CONFLICT(guild,channel)
                DO UPDATE SET cycle=excluded.cycle,round=excluded.round,phase=excluded.phase""", (*scope, *stage))
            if prev is not None and prev != stage:
                if snap.phase != "IDLE":
                    detail = snap.text()
                elif prev[0] + 1 == snap.cycle:
                    cancelled = [rnd for cyc, rnd in snap.annulled if cyc == prev[0]]
                    if cancelled:
                        detail = f"**Тур аннулирован комиссией.**\nЦикл {prev[0]} · тур {max(cancelled)}\n{link('/elections')}"
        if detail is None:
            return None
        key = ":".join(map(str, (*scope, *stage))) + suffix
        return Notice(detail, hashlib.sha256(key.encode()).hexdigest()[:24])


def order(stage):
    cycle, round_no, phase = stage
    return cycle, round_no, RANK[phase]
