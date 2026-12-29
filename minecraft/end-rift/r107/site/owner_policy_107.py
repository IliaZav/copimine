"""Trusted records, not display names. Provision only on host after owner verification."""
from __future__ import annotations
import os, re, uuid

def _uuid(value):
    if not isinstance(value, str): value=str(value or "")
    try:
        result=uuid.UUID(value)
        if result.variant!=uuid.RFC_4122 or result.version not in (4,7):return ""
        normalized=str(result)
    except ValueError: return ""
    return normalized if value.lower()==normalized else ""

def verified_owners():
    owners={}; acl={}; ids=set()
    try:
        for record in os.environ.get("COPIMINE_VERIFIED_OWNERS","").split(","):
            key,name=record.split("=");uid=_uuid(key);name=name.lower()
            if not uid or uid in owners: return {}
            owners[uid]=name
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
        actual=(_uuid(row["minecraft_uuid"]),str(row["minecraft_name"] or "").lower(),str(row["id"]),str(row["role"]))
    except (KeyError,IndexError,TypeError):return False
    return verified_owners().get(actual[0])==actual[1:]

def protected_game_target(database, target_uuid):
    uid=_uuid(target_uuid)
    if not uid or uid not in verified_owners():return False
    with database.transaction() as con:
        rows=con.execute("SELECT id,role,minecraft_name,minecraft_uuid FROM cm_site_users WHERE lower(CAST(minecraft_uuid AS TEXT))=lower(%s)",(uid,)).fetchall()
    return len(rows)==1 and protected_site_row(rows[0])
