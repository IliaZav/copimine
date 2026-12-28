"""Read-only acceptance: compare exact local server artifacts, authoritative outputs and unmodified subsystems."""
from __future__ import annotations
import argparse, collections, hashlib, json, re, zipfile
from pathlib import Path
G='71bfe9f5c7c364ff025d46546a0735d9b5f0cdd93201fbf5853c031515af0dbf'
P='bbb7d763b07eaf4cb82e46d5dd20d1a03dd402cea7f98aa0c796ae8cfb2235f0'
def require(cond, msg):
    if not cond: raise ValueError(msg)
def sha(f): return hashlib.sha256(f.read_bytes()).hexdigest()
def native_log(path, jar, patterns):
    root=path.parent; require(sha(root/'mods/CopiMine.jar')==sha(jar),'test fixture installed a different JAR: '+root.name)
    s=path.read_text(encoding='utf-8',errors='replace')
    require(not re.search(r'(?:MAP_NATIVE|FULL_NATIVE|R104_COLD) FAIL|R104_COLD_FAIL|java.lang.AssertionError|NoSuchMethodError|VerifyError',s),'fixture failed: '+root.name)
    for pattern in patterns: require(re.search(pattern,s),root.name+': missing '+pattern)
    return s
def read_measure(s):
    pairs=collections.defaultdict(dict)
    for run,name,role,delta in re.findall(r'R104_SECTOR_MEASURE cycle=(\d+) player=(\w+) role=(inside|outside) registered=true warned=true hpAndAbsorptionDelta=([\d.\-]+)',s):
        v=float(delta);require(v>=0 and (role!='outside' or v==0),'unapproved healing/outside hit')
        pairs[int(run)][role]=(name,v)
    require(any(p.get('inside',('',0))[1]>0 for p in pairs.values()),'no real HP/absorption loss inside')
    require(any('outside' in p for p in pairs.values()),'no genuine outside comparison')
    require('R81_SEAL_COLLECT' not in s and 'R81_OUTER_RESCUE PASS' not in s,'rejected healing seal activated')
    return pairs
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('--jar',type=Path,required=True);a.add_argument('--base',type=Path,required=True);a.add_argument('--full-log',type=Path,required=True);a.add_argument('--cold-log',type=Path,required=True);a.add_argument('--map-log',type=Path);o=a.parse_args()
    require(sha(o.jar)==G and sha(o.base)==P,'unrecognized reviewed G or parent')
    with zipfile.ZipFile(o.jar) as z, zipfile.ZipFile(o.base) as b:
        require(z.testzip() is None and not(set(b.namelist())-set(z.namelist())),'artifact CRC or missing entry')
        rows=lambda v:{i.filename:i.CRC for i in v.infolist()}
        rn,old=rows(z),rows(b);changed={n for n in rn if rn[n]!=old.get(n)}
        require(len(changed)==19,'unexpected artifact delta: '+repr(sorted(changed)))
        require(all(not re.search(r'(?:qa/|/test/|FullBridgeTrial|MapTrial|LightSettling|LaneWalker|ColdGateAudit|META-INF/versions/.*/jdk)',n) for n in changed),'QA class in candidate')
        require(not any(n.startswith('assets/') for n in changed),'assets, terrain, or audio changed')
        require('me/copimine/fabric/event/DungeonRiftEntry.class' in rn and rn['me/copimine/fabric/event/DungeonRiftEntry.class']==old['me/copimine/fabric/event/DungeonRiftEntry.class'],'admission/seals changed')
        for n in ('FurnaceLease','CalderaDuel','ForgeChains','ArenaSafety','VaultSector'):
            nm=f'me/copimine/fabric/event/{n}.class'
            if n!='ArenaSafety' or nm in old: require(nm in old and rn[nm]==old[nm],'unapproved change: '+n)
        require(not set(n for n in changed if '/brew/' in n),'factory regression: class changed')
        meta=json.loads(z.read('fabric.mod.json')); require(meta['id']=='copimine_rift' and meta['version']=='0.15.2+26.4','wrong runtime metadata')
    full=native_log(o.full_log,o.jar,[r'FULL_NATIVE PASS .*allSeven=\[1, 2, 3, 4, 5, 6, 7\].*allBossPhases=\[0, 1, 2, 3\].*sameRoster=10 .*endOpen=true gates=21 statues=10',r'PVP_SCOPE PASS',r'R104_LIGHT_SETTLE elapsed=200',r'REFERENCE_PATH_LIGHT .*safeLandingSamples=2095 min=(?:[7-9]|1\d)\b'])
    pairs=read_measure(full);require(any(set(p)=={'inside','outside'} and p['inside'][1]>0 and p['inside'][0]!=p['outside'][0] for p in pairs.values()),'no simultaneous distinct registered peers')
    cold=native_log(o.cold_log,o.jar,[r'R104_COLD_PASS phase=UNLOCKED endOpen=true signedGates=35 identicalStatueUuids=1 portal=9 frames=12 rewardAndGateReceipts=4/4 noNewAction=true'])
    if o.map_log is not None:
        mapped=native_log(o.map_log,o.jar,[r'MAP_NATIVE PASS halls=2 admission=1 wave=1 official=true',r'MAP_NATIVE VICTORY PASS portal=9 gates=35 official=true',r'MAP_NATIVE CROSS minecraft:the_end'])
        read_measure(mapped)
    print(f'R104g {G}: exact parent, CRC/metadata, 19 entries, no QA/asset leakage; ten Survival, inside/outside, no pickup/heal, four cold receipts, preserved UUID. Physical map:', 'passed separately' if o.map_log else 'not included in this invocation')
if __name__=='__main__':main()
