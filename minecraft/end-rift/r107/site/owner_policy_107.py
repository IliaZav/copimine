"""Trusted records, not display names. Provision only on host after owner verification."""
from __future__ import annotations
import os, re, uuid, hashlib

def _uuid(value):
    if not isinstance(value, str): value=str(value or "")
    try:
        result=uuid.UUID(value)
        if result.variant!=uuid.RFC_4122 or result.version not in (3,4,7):return ""
        normalized=str(result)
    except ValueError: return ""
    return normalized if value.lower()==normalized else ""

def site_principal(site_id):
    return "p_"+hashlib.sha256(b"copimine-site-principal-v1\x00"+str(site_id).encode("utf-8")).hexdigest()

def offline_id(name):
    raw=bytearray(hashlib.md5(("OfflinePlayer:"+name).encode("utf-8")).digest())
    raw[6]=(raw[6]&15)|48;raw[8]=(raw[8]&63)|128
    return str(uuid.UUID(bytes=bytes(raw)))

def verified_owners():
    owners={}; acl={}; ids=set()
    try:
        for record in os.environ.get("COPIMINE_VERIFIED_OWNERS","").split(","):
            key,name=record.split("=");uid=_uuid(key)
            if not uid or uid in owners: return {}
            if uuid.UUID(uid).version==3 and uid!=offline_id(name): return {}
            owners[uid]=name.lower()
        if set(owners.values())!={"sudokilldash9","alvarez_227"} or len(owners)!=2: return {}
        for record in os.environ.get("COPIMINE_BRIDGE_PRINCIPALS","").split(","):
            principal,key,role=record.split(":");uid=_uuid(key)
            if not re.fullmatch(r"[A-Za-z0-9_-]{1,100}",principal) or not uid or uid in acl or principal in ids or role not in {"owner","admin","moderator"}: return {}
            acl[uid]=(principal,role);ids.add(principal)
        if any(k not in acl or acl[k][1] not in {"owner","admin"} for k in owners):return {}
        return {k:(names,*acl[k]) for k,names in owners.items()}
    except (ValueError,TypeError):return {}

def protected_site_row(row):
    # row comes from the current authenticated/queried DB record, never browser fields.
    try:
        active=row["enabled"]
        actual=(_uuid(row["minecraft_uuid"]),str(row["minecraft_name"] or "").lower(),site_principal(row["id"]),str(row["role"]))
    except (KeyError,IndexError,TypeError):return False
    return active==1 and verified_owners().get(actual[0])==actual[1:]

def protected_game_target(database, target_uuid):
    uid=_uuid(target_uuid)
    if not uid or uid not in verified_owners():return False
    with database.transaction() as con:
        rows=con.execute("SELECT id,role,minecraft_name,minecraft_uuid,enabled FROM cm_site_users WHERE lower(CAST(minecraft_uuid AS TEXT))=lower(%s)",(uid,)).fetchall()
    return len(rows)==1 and protected_site_row(rows[0])
