"""Private per-address registration ledger. Never imports forwarding headers."""
from dataclasses import dataclass
import hashlib, hmac, ipaddress, json, os, re, secrets

_BASE_LIMIT = 3
_MAX_LIMIT = 100
_ID = re.compile(r"[0-9a-f]{32}\Z")
_BUCKET = re.compile(r"[0-9a-f]{64}\Z")
_RECEIPT = re.compile(r"[A-Za-z0-9_.:-]{8,100}\Z")

class QuotaUnavailable(RuntimeError): pass
class RevisionConflict(RuntimeError): pass

@dataclass(frozen=True)
class Policy:
    mode: str = 'observe'
    source_verified: bool = False
    key: bytes | None = None

    @classmethod
    def from_environ(cls, environ=None):
        e = os.environ if environ is None else environ
        mode = e.get('CPM_NEW_ACCOUNT_QUOTA_MODE', 'observe')
        if mode not in ('observe', 'enforce', 'disabled'):
            raise QuotaUnavailable('invalid mode')
        value = e.get('CPM_NEW_ACCOUNT_QUOTA_KEY', '')
        key = bytes.fromhex(value) if _BUCKET.fullmatch(value) else None
        return cls(mode, e.get('CPM_NEW_ACCOUNT_QUOTA_VERIFIED_EDGE', '') == '1', key)

@dataclass(frozen=True)
class Decision:
    allowed: bool
    code: str
    support_ref: str = ""

def source_bucket(host, policy):
    if (not policy.source_verified or not isinstance(policy.key, bytes) or len(policy.key) != 32
        or not isinstance(host, str) or not 1 <= len(host) <= 45 or '%' in host or host != host.strip()):
        return None
    try: address = ipaddress.ip_address(host)
    except ValueError: return None
    if isinstance(address, ipaddress.IPv6Address) and address.ipv4_mapped is not None:
        address = address.ipv4_mapped
    if (not address.is_global or address.is_multicast or address.is_reserved
        or address.is_loopback or address.is_link_local or address.is_unspecified):
        return None
    return hmac.new(policy.key, b'copimine/new-account/edge-v1\x00' + bytes([address.version])+address.packed, hashlib.sha256).hexdigest()

def _known_bucket(bucket):
    if not isinstance(bucket,str) or not _BUCKET.fullmatch(bucket): raise ValueError('opaque bucket required')
    return bucket

def _subject(subject):
    if not isinstance(subject,str) or not _ID.fullmatch(subject): raise ValueError('opaque account id required')
    return subject

def _audit(db, now, action, actor, bucket, details):
    db.execute("""INSERT INTO cm_net_quota_audit (created_s,action,actor_id,bucket,details)
        VALUES(%s,%s,%s,%s,%s::jsonb)""",(now,action,actor,bucket,json.dumps(details,separators=(',',':'))))

def _lock(db, bucket, now):
    db.execute("INSERT INTO cm_net_quota_buckets(bucket,last_seen_s) VALUES(%s,%s) ON CONFLICT DO NOTHING",(bucket,now))
    return db.execute("""SELECT base_override,revision FROM cm_net_quota_buckets WHERE bucket=%s FOR UPDATE""",(bucket,)).fetchone()

def _totals(db,bucket,override):
    row=db.execute("""SELECT (SELECT count(*) FROM cm_net_quota_claims WHERE bucket=%s) AS occupied,
        (SELECT count(*) FROM cm_net_quota_entitlements WHERE bucket=%s) AS purchased""",(bucket,bucket)).fetchone()
    return int(row['occupied']),min(_MAX_LIMIT,(_BASE_LIMIT if override is None else int(override))+int(row['purchased']))

def claim_new_account(db, policy, verified_host, subject, now):
    """Call only for the newly verified subject, in the account INSERT transaction.

    Never call on login, recovery, linking, profile access or historical accounts.
    Never pass a request header, account-provided role or a public callback here.
    """
    if policy.mode=='disabled': return Decision(True,'disabled')
    _subject(subject)
    bucket=source_bucket(verified_host,policy)
    if bucket is None:
        if policy.mode=='enforce': raise QuotaUnavailable('verified peer unavailable')
        return Decision(True,'unverified-observe')
    row=_lock(db,bucket,now)
    # This first check avoids overcounting a durable retry; uniqueness below settles
    # a duplicate subject racing under a different, independently locked network.
    prior=db.execute("SELECT bucket FROM cm_net_quota_claims WHERE subject_id=%s",(subject,)).fetchone()
    if prior: return Decision(prior['bucket']==bucket,'already-claimed')
    occupied,capacity=_totals(db,bucket,row['base_override'])
    if occupied>=capacity:
        enforcing=policy.mode=='enforce'
        reference=secrets.token_hex(8) if enforcing else ''
        _audit(db,now,'quota.denied' if enforcing else 'quota.would-deny',None,bucket,
            {'occupied':occupied,'limit':capacity,'reference':reference})
        if enforcing: return Decision(False,'quota-reached',reference)
    saved=db.execute("""INSERT INTO cm_net_quota_claims(subject_id,bucket,created_s)
        VALUES(%s,%s,%s) ON CONFLICT (subject_id) DO NOTHING RETURNING subject_id""",(subject,bucket,now)).fetchone()
    if not saved: return Decision(False,'already-claimed')
    db.execute("UPDATE cm_net_quota_buckets SET last_seen_s=greatest(last_seen_s,%s) WHERE bucket=%s",(now,bucket))
    return Decision(True,'registered')

def set_override(db, *, actor_id, bucket, desired, expected_revision, ticket, now):
    """Application route MUST already require current operator role and fresh MFA."""
    _subject(actor_id); _known_bucket(bucket)
    if desired is not None and (type(desired) is not int or not 0<=desired<=_MAX_LIMIT):
        raise ValueError('invalid bound')
    if not isinstance(ticket,str) or not _RECEIPT.fullmatch(ticket): raise ValueError('audit ticket required')
    if type(expected_revision) is not int or expected_revision<0: raise ValueError('invalid policy revision')
    row=db.execute("SELECT base_override,revision FROM cm_net_quota_buckets WHERE bucket=%s FOR UPDATE",(bucket,)).fetchone()
    if not row or row['revision']!=expected_revision: raise RevisionConflict('refresh policy')
    if row['base_override']==desired: return expected_revision
    updated=db.execute("""UPDATE cm_net_quota_buckets SET base_override=%s,revision=revision+1
        WHERE bucket=%s AND revision=%s RETURNING revision""",(desired,bucket,expected_revision)).fetchone()
    if not updated: raise RevisionConflict('refresh policy')
    _audit(db,now,'quota.override',actor_id,bucket,{'from':row['base_override'],'to':desired,'ticket':ticket})
    return updated['revision']

def apply_verified_slot_receipt(db, *, subject_id, order_id, now):
    """NOT exposed to HTTP. Only an authoritative, paid CM worker may call this.

    Purchase receipt validation, amount, payer verification and refunds belong to
    that future worker. A request JSON claiming 'paid' is not a trusted receipt.
    The beneficiary must have an existing network claim; callers cannot supply
    an address or bucket to choose which network is credited.
    """
    _subject(subject_id)
    if not isinstance(order_id,str) or not _RECEIPT.fullmatch(order_id): raise ValueError('durable provider order required')
    prior=db.execute("SELECT bucket FROM cm_net_quota_claims WHERE subject_id=%s",(subject_id,)).fetchone()
    if not prior: raise ValueError('subject has no quota claim')
    bucket=prior['bucket']
    row=_lock(db,bucket,now)
    previous=db.execute("SELECT subject_id,bucket FROM cm_net_quota_entitlements WHERE order_id=%s",(order_id,)).fetchone()
    if previous:
        if previous['subject_id']!=subject_id or previous['bucket']!=bucket:raise RevisionConflict('receipt belongs to another subject')
        return False
    if _totals(db,bucket,row['base_override'])[1]>=_MAX_LIMIT:raise ValueError('capacity ceiling; do not settle payment')
    got=db.execute("""INSERT INTO cm_net_quota_entitlements(order_id,subject_id,bucket,created_s)
        VALUES(%s,%s,%s,%s) ON CONFLICT (order_id) DO NOTHING RETURNING order_id""",(order_id,subject_id,bucket,now)).fetchone()
    if got:
        _audit(db,now,'quota.slot-paid',subject_id,bucket,{'order':order_id,'extra':1})
        return True
    same=db.execute("SELECT subject_id,bucket FROM cm_net_quota_entitlements WHERE order_id=%s",(order_id,)).fetchone()
    if not same or same['subject_id']!=subject_id or same['bucket']!=bucket: raise RevisionConflict('receipt belongs to another subject')
    return False

def visible_buckets(db, limit=30):
    if type(limit) is not int or not 1<=limit<=50: raise ValueError('limit')
    return db.execute("""SELECT b.bucket,b.base_override,b.revision,b.last_seen_s,
        (SELECT count(*) FROM cm_net_quota_claims AS c WHERE c.bucket=b.bucket) AS occupied,
        least(100,coalesce(b.base_override,3)+(SELECT count(*) FROM cm_net_quota_entitlements AS e WHERE e.bucket=b.bucket)) AS capacity
        FROM cm_net_quota_buckets AS b ORDER BY b.last_seen_s DESC,b.bucket LIMIT %s""",(limit,)).fetchall()
