#!/usr/bin/env python3
"""Build a test copy only; refuses to edit the input Black tree."""
import argparse,pathlib,shutil
here=pathlib.Path(__file__).absolute().parent
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('source',type=pathlib.Path);p.add_argument('destination',type=pathlib.Path)
a=p.parse_args()
source=a.source.resolve(); out=a.destination.resolve()
if out.exists() or out==source or source in out.parents:raise SystemExit('destination must be a new independent path')
known=('web','templates','static','deploy','tests','requirements.txt','requirements-test.txt','constraints-verified.txt')
out.mkdir()
for name in known:
    item=source/name
    if not item.exists(): continue
    if item.is_dir():shutil.copytree(item,out/name,ignore=shutil.ignore_patterns('__pycache__','.pytest_cache','*.pyc'))
    else:shutil.copy2(item,out/name)
for name in ('quota.py','quota_admin.py','quota.sql'):shutil.copy2(here/'web'/name,out/'web'/name)
shutil.copy2(here/'web/admin-quota.html',out/'templates/admin-quota.html')
def edit(path,*rules):
    target=out/path
    s=target.read_text()
    for before,after in rules:
        if s.count(before)!=1:raise SystemExit(f'input contract changed: {path} ({before[:65]})')
        s=s.replace(before,after)
    target.write_text(s)
edit('web/migrate.py',('db.execute(Path(__file__).with_name("schema.sql").read_text())',
    'db.execute(Path(__file__).with_name("schema.sql").read_text())\n        db.execute(Path(__file__).with_name("quota.sql").read_text())'))
edit('web/account.py',('from .core import audit,bounded,digest,fail,ident,seconds',
    'from .core import audit,bounded,digest,fail,ident,seconds\nfrom .quota import Policy,QuotaUnavailable,claim_new_account'),
    ('now=seconds();confirmed=False','now=seconds();confirmed=False;quota_denied=None'),
    ('                        user=db.execute("INSERT INTO cm_site_users(id,name,name_norm,display_name,email,email_norm,password_hash,email_verified,created_s,updated_s) VALUES(%s,%s,%s,%s,%s,%s,%s,1,%s,%s) RETURNING *",(ident(),info["name"],info["name"].lower(),info["name"],row["email"],row["email"],info["password_hash"],now,now)).fetchone()\n                        confirmed=True',
     '''                        subject=ident()
                        policy=Policy.from_environ()
                        decision=claim_new_account(db,policy,request.client.host if request.client and not cfg.insecure else None,subject,now)
                        if decision.allowed:
                            user=db.execute("INSERT INTO cm_site_users(id,name,name_norm,display_name,email,email_norm,password_hash,email_verified,created_s,updated_s) VALUES(%s,%s,%s,%s,%s,%s,%s,1,%s,%s) RETURNING *",(subject,info["name"],info["name"].lower(),info["name"],row["email"],row["email"],info["password_hash"],now,now)).fetchone()
                            confirmed=True
                        else:
                            quota_denied=decision'''),
    ('    if not confirmed:fail(400,"Код не подошёл, истёк или необходим второй фактор. Запросите новый при необходимости.")',
     '''    except QuotaUnavailable:fail(503,"Лимит регистрации временно не может быть проверен. Вход и восстановление доступны.")
    if quota_denied:
        note=f" Код для администратора: {quota_denied.support_ref}." if quota_denied.support_ref else ""
        fail(429,"Для этой сети достигнут лимит новых регистраций."+note)
    if not confirmed:fail(400,"Код не подошёл, истёк или необходим второй фактор. Запросите новый при необходимости.")'''))
edit('web/app.py',('from . import account,admin,bank,bridge,web_accounts','from . import account,admin,bank,bridge,web_accounts,quota_admin'),
    ("maintenance=admin.maintenance(cfg) if view=='settings' else None,labels=admin.ACTIONS,",
     "maintenance=admin.maintenance(cfg) if view=='settings' else None,labels=admin.ACTIONS,\n                      net_quota=quota_admin.display(cfg,u,r.query_params.get('quota_ref','').strip()) if view=='settings' else None,"),
    ("                if operation=='maintenance':",
     """                if operation=='account-quota':
                    quota_admin.change(cfg,u2,field('bucket'),field('capacity'),field('revision'),field('ticket'),field('confirm'))
                    return notice('/admin?view=settings')
                if operation=='maintenance':"""))
edit('templates/admin.html',("{% endif %}\n</div></div></section>",
    "{% include 'admin-quota.html' %}\n{% endif %}\n</div></div></section>"))
