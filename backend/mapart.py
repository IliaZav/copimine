import asyncio
import base64
import binascii
import io
import re
import secrets
import time
from pathlib import Path
from urllib.parse import urlparse

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse
from PIL import Image, ImageOps, UnidentifiedImageError

from .security import current_user, digest, fail, throttle
from . import antivirus

router = APIRouter()

import hashlib
import subprocess
import unicodedata
from fastapi import Response
from . import photo_palette as palette


_FILENAME = re.compile(r"[a-f0-9]{32}\.png")
_MC_NAME = re.compile(r"[A-Za-z0-9_]{1,16}\Z")


def _root(request):
    root = (Path(request.app.state.settings.private) / "mapart-assets").resolve()
    root.mkdir(parents=True, exist_ok=True)
    return root


def scan(raw):
    try:
        result=subprocess.run(["/usr/bin/clamdscan","--stream","--no-summary","-"],input=raw,
                              stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,timeout=25)
    except (OSError,subprocess.SubprocessError):
        fail(503,"scanner","Проверка недоступна. Попробуйте позже.")
    if result.returncode==1:
        fail(422,"unsafe","Антивирус отклонил изображение.")
    if result.returncode or b"OK" not in result.stdout:
        fail(503,"scanner","Проверка недоступна. Попробуйте позже.")


_TITLE = re.compile(r"[A-Za-zА-Яа-яЁё0-9 _-]{1,26}")
_TITLE_CONTENT = re.compile(r"[A-Za-zА-Яа-яЁё0-9]")


def photo_title(value):
    """The same plain text becomes a web caption and the start of an in-game item name."""
    if isinstance(value, str) and len(value) <= 64:
        title = unicodedata.normalize("NFC", value).strip(" ")
        if _TITLE.fullmatch(title) and _TITLE_CONTENT.search(title):
            return title
    fail(400, "title", "От 1 до 26 символов. Используйте русские и латинские буквы, цифры, пробел, дефис или подчёркивание.")


def review_stats(db):
    # One project may contain 256 maps. Only its first map counts towards queue statistics.
    return db.execute("""
        WITH projects AS (
            SELECT p.created_s, m.status, m.updated_s
            FROM cm_photo_projects p
            JOIN cm_photo_maps m ON m.id=p.tiles[1] AND m.owner_uuid=p.owner_uuid
        ), recent AS (
            SELECT updated_s-created_s AS elapsed FROM projects
            WHERE status IN ('APPROVED','DECLINED') AND updated_s>=created_s AND updated_s>=%s
            ORDER BY updated_s DESC LIMIT 50
        )
        SELECT (SELECT count(*) FROM projects WHERE status='PENDING') AS waiting,
               count(*) AS samples,
               percentile_disc(0.5) WITHIN GROUP (ORDER BY elapsed) AS median_s
        FROM recent""", (int(time.time()) - 30*86400,)).fetchone()


def owner_of(user):
    if user.get("email_verified")!=1 or not user.get("minecraft_uuid"):
        fail(403,"link","Подтвердите почту и привяжите Minecraft.")
    return str(user["minecraft_uuid"])


def limit_for(db,uid,role):
    if role in {"admin","owner"}:return None
    row=db.execute("SELECT limit_images FROM cm_photo_limits WHERE owner_uuid=%s",(uid,)).fetchone()
    if row:return row["limit_images"] or None
    return 500 if role=="president" else 100


def split_tiles(pixels,w,h):
    if not (1<=w<=16 and 1<=h<=16 and len(pixels)==w*h*16384):
        raise ValueError("Invalid map grid")
    for row in range(h):
        for col in range(w):
            yield col,row,b"".join(pixels[i:i+128] for i in
                ((row*128+y)*128*w+col*128 for y in range(128)))


def store(request,user,uid,title,w,h,raw):
    scan(raw)
    try:pixels=palette.normalize(raw,w,h)
    except ValueError as exc:fail(422,"invalid",str(exc))
    return store_pixels(request,user,uid,title,w,h,pixels)


def store_pixels(request,user,uid,title,w,h,pixels,transaction=None):
    key=hashlib.sha256(title.encode()+bytes([0,w,h])+pixels).hexdigest()
    now=int(time.time())
    with (request.app.state.database.transaction() if transaction is None else transaction) as db:
        db.execute("SELECT pg_advisory_xact_lock(7319147)")
        live=db.execute("""SELECT u.role,u.email_verified,u.minecraft_uuid FROM cm_site_users u
           JOIN cm_site_sessions s ON s.user_id=u.id WHERE u.id=%s AND s.token_hash=%s AND
           s.revoked_s=0 AND s.expires_s>%s AND u.enabled=1 AND u.blocked_until_s<=%s FOR SHARE OF u,s""",
           (user["id"],request.state.session["token_hash"],now,now)).fetchone()
        if not live or owner_of(live)!=uid:fail(403,"link","Привязка изменилась.")
        old=db.execute("SELECT id FROM cm_photo_projects WHERE owner_uuid=%s AND fingerprint=%s",(uid,key)).fetchone()
        if old:return {"id":old["id"],"replay":True}
        cap=limit_for(db,uid,live["role"])
        count=db.execute("SELECT count(*) n FROM cm_photo_projects WHERE owner_uuid=%s",(uid,)).fetchone()["n"]
        if cap is not None and count>=cap:fail(409,"limit","Лимит сохранённых фотографий исчерпан.")
        project=secrets.token_hex(16)
        members=[]
        for x,y,tile in split_tiles(pixels,w,h):
            mid=secrets.token_hex(16)
            members.append(mid)
            label=f"{title} · Р{y+1} К{x+1}"
            db.execute("""INSERT INTO cm_photo_maps(id,owner_uuid,request_id,title,status,pixels,fingerprint,created_s,updated_s)
              VALUES(%s,%s,%s,%s,'PENDING',%s,%s,%s,%s)""",
              (mid,uid,mid,label,tile,hashlib.sha256(tile).hexdigest(),now,now))
        db.execute("""INSERT INTO cm_photo_projects(id,owner_uuid,title,cols,rows,tiles,fingerprint,created_s)
                      VALUES(%s,%s,%s,%s,%s,%s,%s,%s)""",(project,uid,title,w,h,members,key,now))
        return {"id":project,"tiles":len(members)}


@router.post("/api/v6/mapart/image")
async def upload(request:Request):
    user=current_user(request)
    uid=owner_of(user)
    throttle(request.app.state.database,"mosaic:"+uid,12,900)
    body=await request.json()
    if not isinstance(body,dict) or set(body)!={"width","height","name","image"}:
        fail(400,"shape","Выберите файл PNG или JPEG.")
    w,h,title,source=body["width"],body["height"],body["name"],body["image"]
    if any(type(n)!=int or not 1<=n<=16 for n in (w,h)):fail(400,"size","Размер от 1 до 16 карт на сторону.")
    title=photo_title(title)
    if not isinstance(source,str) or len(source)>1398104:fail(413,"size","Размер файла до 1 МБ.")
    try:raw=base64.b64decode(source,validate=True)
    except (ValueError,binascii.Error):fail(422,"invalid","Неверный формат.")
    if not 0<len(raw)<=palette.UPPER_BYTES:fail(413,"size","Размер файла до 1 МБ.")
    return await asyncio.to_thread(store,request,user,uid,title.strip(),w,h,raw)


@router.get("/api/v6/mapart/gallery")
def gallery(request:Request,review:bool=False,page:int=0):
    user=current_user(request,"content.manage" if review else None)
    uid=None if review else owner_of(user)
    with request.app.state.database.transaction() as db:
        if review:
            source="cm_photo_projects p"
            where="m.status='PENDING'"
            received="false"
            date="p.created_s"
            args=()
        else:
            source="""cm_photo_projects p LEFT JOIN cm_photo_received r
                      ON r.project=p.id AND r.recipient=%s"""
            where="(p.owner_uuid=%s OR r.project IS NOT NULL)"
            received="r.project IS NOT NULL"
            date="COALESCE(r.accepted_s,p.created_s)"
            args=(uid,uid)
        rows=db.execute(f"""SELECT p.id,p.title,p.cols,p.rows,p.created_s,p.tiles[1] first,p.tiles,m.status,m.reason,
             {received} AS received FROM {source} JOIN cm_photo_maps m ON m.id=p.tiles[1] AND m.owner_uuid=p.owner_uuid
             WHERE {where} ORDER BY {date} {"ASC" if review else "DESC"},p.id {"ASC" if review else "DESC"} LIMIT 13 OFFSET %s""",(*args,12*max(0,min(page,10000)))).fetchall()
        for row in rows:
            if review or row["status"]!="APPROVED":
                row.pop("tiles")
        total=None if review else db.execute("SELECT count(*) n FROM cm_photo_projects WHERE owner_uuid=%s",(uid,)).fetchone()["n"]
        return {"stats":dict(review_stats(db)),"photos":[dict(r) for r in rows[:12]],"more":len(rows)>12,"total":total,
                "limit":None if review else limit_for(db,uid,user["role"])}


@router.get("/api/v6/mapart/view/{project}")
def preview(request:Request,project:str):
    if not re.fullmatch("[a-f0-9]{32}",project):fail(404,"missing","Нет фото.")
    user=current_user(request)
    with request.app.state.database.transaction() as db:
        row=db.execute("SELECT * FROM cm_photo_projects WHERE id=%s",(project,)).fetchone()
        if not row:fail(404,"missing","Нет фото.")
        if str(row["owner_uuid"])!=str(user.get("minecraft_uuid")):
            uid=user.get("minecraft_uuid")
            if not uid or user.get("email_verified")!=1 or not db.execute(
                    "SELECT 1 FROM cm_photo_received WHERE recipient=%s AND project=%s",(uid,project)).fetchone():
                current_user(request,"content.manage")
        tiles=db.execute("SELECT id,pixels FROM cm_photo_maps WHERE owner_uuid=%s AND id=ANY(%s)",
                         (row["owner_uuid"],row["tiles"])).fetchall()
    data={t["id"]:bytes(t["pixels"]) for t in tiles}
    image=Image.new("RGB",(128*row["cols"],128*row["rows"]))
    for i,mid in enumerate(row["tiles"]):
        with Image.open(io.BytesIO(palette.preview(data[mid]))) as tile:
            image.paste(tile,(128*(i%row["cols"]),128*(i//row["cols"])))
    buf=io.BytesIO()
    image.save(buf,"PNG")
    return Response(buf.getvalue(),media_type="image/png",headers={"Cache-Control":"private, no-store"})


@router.post("/api/v6/mapart/share/{project}")
def share(request:Request,project:str):
    uid=owner_of(current_user(request))
    throttle(request.app.state.database,"photo-share:"+uid,30,900)
    code=secrets.token_hex(16)
    with request.app.state.database.transaction() as db:
        row=db.execute("""SELECT id FROM cm_photo_projects p WHERE id=%s AND owner_uuid=%s
            AND cardinality(tiles)=(SELECT count(*) FROM cm_photo_maps m WHERE m.owner_uuid=p.owner_uuid
            AND m.id=ANY(p.tiles) AND m.status='APPROVED')""",(project,uid)).fetchone()
        if not row:fail(404,"missing","Одобренная работа не найдена.")
        db.execute("""INSERT INTO cm_photo_invites(project,code_hash,expires_s) VALUES(%s,%s,%s)
          ON CONFLICT(project) DO UPDATE SET code_hash=EXCLUDED.code_hash,expires_s=EXCLUDED.expires_s""",
          (project,hashlib.sha256(code.encode()).hexdigest(),int(time.time())+86400))
    return {"code":code}


def import_project(request,user,code):
    uid=owner_of(user)
    if not isinstance(code,str) or not re.fullmatch("[a-f0-9]{32}",code):
        fail(400,"code","Введите код приглашения из альбома.")
    with request.app.state.database.transaction() as db:
        db.execute("SELECT pg_advisory_xact_lock(7319147)")
        p=db.execute("""SELECT p.* FROM cm_photo_invites i JOIN cm_photo_projects p ON p.id=i.project
            WHERE i.code_hash=%s AND i.expires_s>%s FOR SHARE""",
            (hashlib.sha256(code.encode()).hexdigest(),int(time.time()))).fetchone()
        if not p:fail(404,"expired","Код недействителен или устарел.")
        live=db.execute("""SELECT u.email_verified,u.minecraft_uuid FROM cm_site_users u
            JOIN cm_site_sessions s ON s.user_id=u.id WHERE u.id=%s AND s.token_hash=%s AND
            s.revoked_s=0 AND s.expires_s>%s AND u.enabled=1 AND u.blocked_until_s<=%s FOR SHARE OF u,s""",
            (user["id"],request.state.session["token_hash"],int(time.time()),int(time.time()))).fetchone()
        if not live or owner_of(live)!=uid:fail(403,"link","Привязка изменилась.")
        parts=db.execute("""SELECT id FROM cm_photo_maps WHERE owner_uuid=%s AND id=ANY(%s)
            AND status='APPROVED' FOR SHARE""",(p["owner_uuid"],p["tiles"])).fetchall()
        if len(parts)!=len(p["tiles"]):fail(409,"withdrawn","Изображение снято с публикации.")
        created=None
        if str(p["owner_uuid"])!=uid:
            created=db.execute("""INSERT INTO cm_photo_receipts(recipient,project,accepted_s)
                 VALUES(%s,%s,%s) ON CONFLICT(recipient,project) DO NOTHING RETURNING project""",
                 (uid,p["id"],int(time.time()))).fetchone()
        return {"id":p["id"],"tiles":len(parts),"replay":not created}


@router.post("/api/v6/mapart/import")
async def receive(request:Request):
    user=current_user(request)
    throttle(request.app.state.database,"photo-import:"+owner_of(user),12,900)
    data=await request.json()
    return await asyncio.to_thread(import_project,request,user,data.get("code") if isinstance(data,dict) else None)


@router.post("/api/v6/mapart/review/{project}")
async def moderate(request:Request,project:str):
    actor=current_user(request,"content.manage",fresh=True)
    if actor["role"] not in {"owner","admin"}:fail(403,"role","Нужны права администратора.")
    data=await request.json()
    action=data.get("decision") if isinstance(data,dict) else None
    if action not in ("APPROVED","DECLINED"):fail(400,"decision","Нет решения.")
    reason=str(data.get("reason","")).strip()
    if len(reason)>180 or (action=="DECLINED" and not reason):fail(400,"reason","Укажите причину.")
    now=int(time.time())
    with request.app.state.database.transaction() as db:
        db.execute("SELECT pg_advisory_xact_lock(7319147)")
        p=db.execute("SELECT * FROM cm_photo_projects WHERE id=%s FOR UPDATE",(project,)).fetchone()
        if not p:fail(404,"missing","Нет фото.")
        changed=db.execute("""UPDATE cm_photo_maps SET status=%s,reason=%s,revision=revision+1,updated_s=%s
           WHERE owner_uuid=%s AND id=ANY(%s) AND status='PENDING' RETURNING id,revision""",
           (action,reason,now,p["owner_uuid"],p["tiles"])).fetchall()
        if len(changed)!=len(p["tiles"]):fail(409,"changed","Решение уже принято или изменилось.")
        for t in changed:
            db.execute("INSERT INTO cm_photo_map_review(asset_id,revision,status,actor_id,reason,created_s) VALUES(%s,%s,%s,%s,%s,%s)",
                       (t["id"],t["revision"],action,actor["id"],reason,now))
    return {"ok":True}


@router.get("/api/v6/admin/mapart")
def admin_mapart(request: Request):
    current_user(request, "content.manage")
    try:
        limit = min(max(int(request.query_params.get("limit", "100")), 1), 200)
    except ValueError:
        limit = 100
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT id,image,url,name,width,height,command,author_id,author_name,world,x,y,z,created_s FROM cm_site_mapart_uploads ORDER BY created_s DESC LIMIT %s",
            (limit,),
        ).fetchall()
    return {"items": [dict(row) for row in rows]}


@router.get("/mapart/image/{filename}")
def mapart_image(filename: str, request: Request):
    if not _FILENAME.fullmatch(filename):
        fail(404, "mapart_image_not_found", "Картинка не найдена.")
    path = _root(request) / filename
    if not path.is_file():
        fail(404, "mapart_image_not_found", "Картинка не найдена.")
    return FileResponse(path, media_type="image/png", headers={"Cache-Control": "public, max-age=31536000, immutable"})
