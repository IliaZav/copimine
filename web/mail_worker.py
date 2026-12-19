"""Explicit SMTP outbox worker. The app does not send mail on startup."""
from email.message import EmailMessage
from email.utils import formatdate
import smtplib,ssl,time
from .core import Config,seconds
def pump(cfg):
    if not cfg.smtp_host:return False
    now=seconds()
    with cfg.db() as db:
        db.execute("UPDATE cm_site_mail_outbox SET body='',html='' WHERE expires_s<=%s AND (body<>'' OR html<>'')",(now,))
        row=db.execute("SELECT * FROM cm_site_mail_outbox WHERE sent_s=0 AND next_attempt_s<=%s AND expires_s>%s AND attempts<5 AND body<>'' ORDER BY created_s LIMIT 1 FOR UPDATE SKIP LOCKED",(now,now)).fetchone()
        if not row:return False
        db.execute("UPDATE cm_site_mail_outbox SET attempts=attempts+1,next_attempt_s=%s WHERE id=%s",(now+120,row["id"]))
    message=EmailMessage()
    message["From"],message["To"],message["Subject"]=cfg.smtp_from,row["recipient"],row["subject"]
    message["Date"],message["Message-ID"]=formatdate(),f"<{row['id']}@copimine.ru>"
    message.set_content(row["body"])
    try:
        with smtplib.SMTP(cfg.smtp_host,cfg.smtp_port,timeout=8) as smtp:
            smtp.ehlo()
            if cfg.smtp_tls:smtp.starttls(context=ssl.create_default_context());smtp.ehlo()
            if cfg.smtp_user:smtp.login(cfg.smtp_user,cfg.smtp_password)
            smtp.send_message(message)
    except (OSError,smtplib.SMTPException) as ex:
        with cfg.db() as db:db.execute("UPDATE cm_site_mail_outbox SET last_error=%s,next_attempt_s=%s WHERE id=%s",(type(ex).__name__,seconds()+min(300,30*2**row["attempts"]),row["id"]))
    else:
        with cfg.db() as db:db.execute("UPDATE cm_site_mail_outbox SET sent_s=%s,body='',html='',last_error='' WHERE id=%s",(seconds(),row["id"]))
    return True
if __name__=="__main__":
    cfg=Config.from_env()
    while True:
        try:
            if not pump(cfg):time.sleep(2)
        except Exception as error:print("mail cycle:",type(error).__name__,flush=True);time.sleep(5)
