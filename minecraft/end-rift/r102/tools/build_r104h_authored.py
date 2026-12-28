"""Client-only authorized artist binding on the frozen R104g checkpoint. No network or world writes.
Run check_kagune_artist.py separately with the artist's own unmodified source folder."""
import argparse,hashlib,os,subprocess,tempfile,zipfile
from pathlib import Path
hashb=lambda b:hashlib.sha256(b).hexdigest()
ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--base',required=True,type=Path);ap.add_argument('--out',required=True,type=Path);ap.add_argument('--classpath',required=True);ap.add_argument('--javac',default='javac');a=ap.parse_args()
r=Path(__file__).resolve().parents[1]
if a.out.exists() or a.out.resolve()==a.base.resolve():raise SystemExit('Refusing to overwrite an existing artifact.')
if hashb(a.base.read_bytes())!='71bfe9f5c7c364ff025d46546a0735d9b5f0cdd93201fbf5853c031515af0dbf':raise SystemExit('Base is not the frozen R104g.')
with tempfile.TemporaryDirectory() as work:
 p=Path(work);subprocess.run([a.javac,'--release','25','-proc:none','-encoding','UTF-8','-d',str(p),'-cp',str(a.base)+os.pathsep+a.classpath,str(r/'client/Sovereign.java'),str(r/'client/me/copimine/client/LastSealTentacleOverhaul.java')],check=True)
 changed={f.relative_to(p).as_posix():f.read_bytes() for f in p.rglob('*.class')}
 assert set(changed)=={'me/copimine/client/LastSealTentacleOverhaul.class','me/copimine/client/Sovereign.class'}
 mesh="me/copimine/client/SealSceneKaguneMesh.class"
 with zipfile.ZipFile(a.base) as z:
  prior=z.read(mesh)
  assert hashb(prior)=="bf33abe31806b2ee5b6f724ab1a98fee2589e5d38bd796f64433888dd618dc35"
  assert hashb(z.read("assets/copimine/scene/seal_grip_kagune.json"))=="674564e16f930a9edaeea464052741eba5fb226e52b8c05ad4f6cb95543601ad"
  assert hashb(z.read("assets/copimine/scene/kagune_artist_clips.json"))=="95d7926b142feda4e73ec715f0513eeb598e70c8262b811d1e4f006647907edf"
 (p/'old.class').write_bytes(prior)
 subprocess.run([a.javac,'--release','25','-proc:none','-d',str(p),'-cp',a.classpath,str(r/'tools/BindAuthoredKagune.java')],check=True)
 java=str(Path(a.javac).with_name('java')) if Path(a.javac).parent!=Path('.') else 'java'
 subprocess.run([java,'-cp',str(p)+os.pathsep+a.classpath,'BindAuthoredKagune',str(p/'old.class'),str(p/'mesh.class')],check=True)
 changed[mesh]=(p/'mesh.class').read_bytes()
 with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.out,'x') as out:
  assert hashb(z.read('assets/copimineclient/textures/entity/end_rift_tentacle_hd.png'))=='5817936653025968abdd07003eba29e4820b09b33ebac4708e463f3b8b4f6bbc'
  for info in z.infolist():out.writestr(info, changed.get(info.filename) if info.filename in changed else z.read(info))
  out.comment=z.comment
print('SHA256',hashb(a.out.read_bytes()),a.out)
