"""Patch only three exact R137 portal classes; writes isolated candidate plus class overlay."""
from pathlib import Path
import copy, tempfile, hashlib, subprocess, zipfile, json, os, sys
from build import compile_java
Q=Path(__file__).resolve().parent
R=Path(os.environ["COPIMINE_WORKSPACE"]) if "COPIMINE_WORKSPACE" in os.environ else next((d for d in Q.parents if (d/"event-2612"/"lab").is_dir()),Q.parent)
JDK=Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot')
LAB=R/'event-2612/lab'
CLIENT=Path(r'D:\Games\CopiMine')
REF=R/'dot-r137-integration-20270102/v2-release/CopiMine-R137-26.4.jar'
BASE_SHA='130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd'
S="me/copimine/fabric/event/";C="me/copimine/client/"
CHANGED=[S+'WaveThreeHold.class',S+'WaveThreePortalEncounter.class',C+'WaveThreePortalRenderer.class']
ADDED=[S+'PortalSealPulse.class',C+'PortalSealMesh.class']
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def jars(root):return list(root.rglob('*.jar'))
def main():
  assert sha(REF)==BASE_SHA
  deps=[p for d in ('versions','libraries','api') for p in jars(LAB/d)]
  asm=[p for p in deps if p.name.startswith('asm') and 'org' in p.parts]
  base=Path(sys.argv[1]) if len(sys.argv)>1 else REF
  out=Path(sys.argv[2]) if len(sys.argv)>2 else Q/'portal-only.jar'
  assert base.resolve()!=out.resolve() and not out.exists()
  client=CLIENT/'versions/26.4/26.4.jar'
  with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(base) as z,zipfile.ZipFile(REF) as ref:
    tmp=Path(td);cls=tmp/'c';tool=tmp/'t'
    compile_java(JDK,[base,*deps],[Q/'PortalSealPulse.java'],cls,tmp/'s.args')
    compile_java(JDK,[base,client,*deps,*jars(CLIENT/'libraries')],[Q/'PortalSealMesh.java'],cls,tmp/'c.args')
    compile_java(JDK,asm,[Q/'PatchPortal.java'],tool,tmp/'asm.args')
    repl={k:(cls/k).read_bytes() for k in ADDED}
    for k in CHANGED:
      assert z.read(k)==ref.read(k),k
      inp=tmp/'in.class';dst=tmp/'out.class';inp.write_bytes(z.read(k))
      subprocess.run([str(JDK/'bin/java'),'-cp',os.pathsep.join(map(str,[tool,*asm])),'PatchPortal',str(inp),str(dst)],check=True)
      repl[k]=dst.read_bytes()
    assert not (set(ADDED)&set(z.namelist()))
    def add(t,k):
      info=zipfile.ZipInfo(k,date_time=(2027,1,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;t.writestr(info,repl[k])
    with zipfile.ZipFile(out,'x') as outz:
      for i in z.infolist():outz.writestr(copy.copy(i),repl.get(i.filename,z.read(i)))
      for k in ADDED:add(outz,k)
      outz.comment=z.comment
    with zipfile.ZipFile(out) as n:
      assert n.testzip() is None and len(n.namelist())==len(set(n.namelist()))
      assert sorted(set(n.namelist())-set(z.namelist()))==sorted(ADDED)
      assert sorted(k for k in z.namelist() if z.read(k)!=n.read(k))==sorted(CHANGED)
    overlay=out.with_suffix('.overlay.zip')
    with zipfile.ZipFile(overlay,'w') as t:
      for k in sorted(repl):add(t,k)
    result=dict(base=sha(base),jar=sha(out),overlay=sha(overlay),added=ADDED,changed=CHANGED)
    out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
if __name__=='__main__':main()