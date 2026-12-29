"""Read-only preflight. Compare a stable copy of all affected region files and the signed upper sidecars."""
import hashlib,shutil,tempfile,sys
from pathlib import Path
from preflight_arena_snapshot import sample
from prepare_upper_forge import run
from doorway105 import REG
if __name__=="__main__":
    if not __debug__:raise SystemExit("optimization prohibited")
    base=Path(sys.argv[1])
    cfg=base/"config/copimine"
    world=base/"CopiMine"
    files=[REG/f"r.{x}.{z}.mca" for x in (3,4) for z in (3,4)]
    files.append(Path("data/copimine-dungeon-route/route.properties"))
    def digest(root):
        return [hashlib.sha256((root/name).read_bytes()).digest() for name in files]
    with tempfile.TemporaryDirectory() as tmp:
        shadow=Path(tmp)/"world"
        before=digest(world)
        for f in files:
            (shadow/f).parent.mkdir(exist_ok=True,parents=True)
            shutil.copyfile(world/f,shadow/f)
        assert before==digest(shadow)==digest(world),"region changed during survey"
        report=sample(shadow,cfg)
        assert report['ready'],report['mismatchBlockTypes']
        stage=Path(tmp)/"derive"
        assert run(shadow,cfg,stage)['realCells']==9113
        for f in ('upper-forge-v1.tsv','upper-forge-v1.properties'):
            assert (stage/f).read_bytes()==Path(f).read_bytes(),f
        print("PRECHECK_GEOMETRY_OK upper=9113 protect=33")
