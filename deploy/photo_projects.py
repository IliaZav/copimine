"""Game-side read model for whole approved works. Caller authenticates the loopback request."""
from base64 import b64encode

# Check every fragment in one snapshot. Maintain the project's original row-major order.
# Standalone pre-mosaic maps remain printable as 1x1 works.
_VISIBLE = """
WITH visible AS (
    SELECT p.id,p.title,p.cols,p.rows,p.tiles,coalesce(r.accepted_s,p.created_s) AS stamp
    FROM cm_photo_projects p LEFT JOIN cm_photo_receipts r
      ON r.project=p.id AND r.recipient=%s
    WHERE (p.owner_uuid=%s OR r.project IS NOT NULL)
      AND cardinality(p.tiles)=(SELECT count(*) FROM cm_photo_maps m
          WHERE m.owner_uuid=p.owner_uuid AND m.id=ANY(p.tiles) AND m.status='APPROVED')
    UNION ALL
    SELECT m.id,m.title,1,1,ARRAY[m.id::text],m.updated_s
    FROM cm_photo_maps m WHERE m.owner_uuid=%s AND m.status='APPROVED'
      AND NOT EXISTS (SELECT 1 FROM cm_photo_projects p
          WHERE p.owner_uuid=m.owner_uuid AND m.id=ANY(p.tiles))
)
"""


def projects(db, uid, linked_sql, now, prefix=None):
    query = _VISIBLE + " SELECT id,title,cols,rows,tiles FROM visible WHERE " + linked_sql
    args = (uid, uid, uid, uid, now)
    if prefix is None:
        return db.execute("SELECT id,title,cols,rows FROM (" + query +
                          " ORDER BY stamp DESC,id DESC LIMIT 12) catalog", args).fetchall()
    # Accept earlier fragment codes, but never silently choose between two matches.
    query += """ AND (id LIKE %s OR EXISTS (
        SELECT 1 FROM unnest(tiles) t WHERE t LIKE %s)) LIMIT 2"""
    rows = db.execute("""
        SELECT p.id AS project,p.title AS name,p.cols,p.rows,
               m.id,m.title,m.pixels
        FROM (""" + query + """) p
        CROSS JOIN LATERAL unnest(p.tiles) WITH ORDINALITY AS tile(mid,idx)
        JOIN cm_photo_maps m ON m.id=tile.mid AND m.status='APPROVED'
        ORDER BY p.id,tile.idx""", (*args, prefix+"%", prefix+"%")).fetchall()
    if not rows or rows[0]["project"] != rows[-1]["project"]:
        return None
    p = rows[0]
    if len(rows) != p["cols"] * p["rows"] or not 1 <= len(rows) <= 256:
        return None
    return dict(id=p["project"], title=p["name"], cols=p["cols"], rows=p["rows"],
                parts=[dict(id=r["id"], title=r["title"], pixels=b64encode(r["pixels"]).decode("ascii"))
                       for r in rows])
