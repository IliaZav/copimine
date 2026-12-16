"""Run with Python 3 and JDK 25 on PATH. No server, client or world is started."""
from pathlib import Path
from hashlib import sha256, sha1
import json, os, subprocess, tempfile, zipfile

src = Path(__file__).resolve().parent
repo = src.parents[1]
work = repo/'build/fabric-26.4'
work.mkdir(parents=True,exist_ok=True)
os.chdir(work)

def require(file, digest):
    data = Path(file).read_bytes()
    if (sha1 if len(digest)==40 else sha256)(data).hexdigest()!=digest:
        raise ValueError(file)

def fetch(file,url,digest):
    if not Path(file).exists():
        subprocess.run(['curl','-fsSL','--retry','2',url,'-o',file],check=True)
    require(file,digest)

maven='https://maven.fabricmc.net/net/fabricmc/'
api='fabric-api-0.169.4+26.4.jar'
fetch(api,maven+'fabric-api/fabric-api/0.169.4+26.4/'+api,'789eaeb483dc47eb26946550e3df675c44051d92f7c5d1658a585e9c5fcc29a7')
installer='fabric-installer-1.1.2.jar'
fetch(installer,maven+'fabric-installer/1.1.2/'+installer,'61e035bf7bf70153e127440ce34de47c9036f0a2d0c65d1529454bd35ceefe4f')
if not Path('fabric-server-launch.jar').exists():
    subprocess.run(['java','-jar',installer,'server','-mcversion','26.4','-loader','0.20.1'],check=True)
for kind,digest in [('server','61082a6d523bb729ae1e775a0c3c74bdee576c27'),('client','4c2bf9e253762186ec9d85a4583ace96caa2a82e')]:
    fetch(kind+'.jar',f'https://piston-data.mojang.com/v1/objects/{digest}/{kind}.jar',digest)
with tempfile.TemporaryDirectory(dir=work) as tmp:
    root=Path(tmp)
    for jar in ['server.jar',api]:
        with zipfile.ZipFile(jar) as z:
            for n in z.namelist():
                if n.startswith('META-INF/') and n.endswith('.jar'): z.extract(n,root)
    cp=os.pathsep.join(map(str,[*root.rglob('*.jar'),*Path('libraries').rglob('*.jar'),'client.jar']))
    classes=root/'out'
    domain=repo/'copimine-end-event/src/me/copimine/endevent/domain/RamMovingEarthquakePolicy.java'
    subprocess.run(['javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',classes,domain,*sorted((src/'src').glob('*.java')),src/'TrampleTest.java'],check=True)
    subprocess.run(['java','-cp',classes,'me.copimine.fabric.TrampleTest'],check=True)
    out=work/'CopiMine-26.4-preview.jar'
    with zipfile.ZipFile(out,'w') as z:
        def add(name,path):
            z.writestr(zipfile.ZipInfo(name),path.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
        add('fabric.mod.json',src/'fabric.mod.json')
        add('META-INF/jars/'+api,Path(api))
        add('assets/copimine/textures/ram_fault.png',repo/'tools/minecraft-26.3/client/src/main/resources/assets/copimineclient/textures/entity/ram_fault.png')
        for f in sorted(classes.rglob('*.class')):
            if not f.name.startswith('TrampleTest'): add(f.relative_to(classes).as_posix(),f)
    with zipfile.ZipFile(out) as z:
        if z.testzip(): raise ValueError('bad archive')
        meta=json.loads(z.read('fabric.mod.json'))
        for entries in meta['entrypoints'].values():
            for e in entries: z.getinfo(e.replace('.','/')+'.class')
        for jar in meta['jars']: z.getinfo(jar['file'])
    print(out,sha256(out.read_bytes()).hexdigest())
