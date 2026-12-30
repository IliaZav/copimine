"""One daily synthetic mail through the actual CopiMine provider outbox."""
from datetime import datetime
from zoneinfo import ZoneInfo
import json
import os
import time

from .security import normalize_email


def enqueue(database, settings, recipient, now=None, slot="morning"):
    if slot not in {"morning", "evening"}:
        raise ValueError("Invalid mail check slot")
    if not settings.mail_domain_ready or not (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()):
        raise RuntimeError("CopiMine mail transport is not configured")
    email = normalize_email(recipient)
    now = now or datetime.now(ZoneInfo("Europe/Moscow"))
    if now.tzinfo is None:
        raise ValueError("Timezone required")
    date = now.date().isoformat()
    stamp = int(now.timestamp())
    identifier = ("mail-health-" if slot == "morning" else "mail-health-evening-slot-") + date
    subject = "CopiMine — ежедневная проверка почты"
    body = ("Проверочное письмо CopiMine за " + date + ".\n"
            "Если оно пришло, почтовый канал сайта работает.\n" +
            ("Письмо отправляется системой автоматически каждый день в 10:00 по Москве.\n" if slot == "morning" else "Это вечерняя автоматическая проверка.\n") +
            "Ответ не требуется.\n")
    with database.transaction() as db:
        db.execute("INSERT INTO cm_site_mail_outbox(id,recipient,subject,body,html,created_s,expires_s) "
                   "VALUES(%s,%s,%s,%s,'',%s,%s) ON CONFLICT(id) DO NOTHING",
                   (identifier, email, subject, body, stamp, stamp + 12 * 3600))
        row = db.execute("SELECT id,sent_s,attempts,last_error FROM cm_site_mail_outbox WHERE id=%s", (identifier,)).fetchone()
    return {"id": row["id"], "state": "sent" if row["sent_s"] else "queued", "attempts": row["attempts"], "lastError": row["last_error"]}


def main():
    from .config import Settings
    from .db import Database
    settings = Settings.from_env()
    recipient = os.environ.get("COPIMINE_MAIL_KEEPALIVE_RECIPIENT", "")
    if not recipient:
        raise RuntimeError("Mail keepalive recipient has not been configured")
    print(json.dumps(enqueue(Database(settings.database_url), settings, recipient, slot=os.environ.get("COPIMINE_MAIL_KEEPALIVE_SLOT", "morning")), ensure_ascii=False))


if __name__ == "__main__":
    main()
