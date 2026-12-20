"""Resolve classes with Fabric transformations. Exit before game initialization."""
import json, os, sys, tempfile, zipfile, shutil, subprocess
from pathlib import Path
sdk, prism, candidate = [Path(arg).resolve() for arg in sys.argv[1:]]
loader = list((sdk/'libraries').rglob('*.jar'))
cp = [sdk/'client.jar',*loader]
for source in ['net.minecraft/26.4','org.lwjgl3/3.4.3-mojang']:
    for entry in json.loads((prism/'meta'/(source+'.json')).read_text())['libraries']:
        group, artifact, version, *extra = entry['name'].split(':')
        file = prism/'libraries'/group.replace('.','/')/artifact/version/('-'.join([artifact,version,*extra])+'.jar')
        if file.is_file() and not extra:cp.append(file)
with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    mods = root/'mods'
    mods.mkdir()
    subprocess.run(['javac','--release','25','-proc:none','-cp',os.pathsep.join(map(str,loader)),
                    '-d',temp,str(Path(__file__).with_name('LinkProbe.java').resolve())],check=True)
    with zipfile.ZipFile(mods/'probe.jar','w') as archive:
        for path in root.rglob('*.class'):archive.write(path,path.relative_to(root))
        archive.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'civic_probe','version':'1.0.0',
            'entrypoints':{'preLaunch':['com.copimine.fixture.LinkProbe']}}))
    shutil.copyfile(candidate,mods/'copimine.jar')
    with zipfile.ZipFile(sdk/'server.jar') as archive:
        for name in archive.namelist():
            if name.startswith('META-INF/libraries/') and name.endswith('.jar'):
                dep=root/Path(name).name
                if dep.name not in {p.name for p in cp}:
                    dep.write_bytes(archive.read(name))
                    cp.append(dep)
    r=subprocess.run(['java','-Xmx650m','-Djava.awt.headless=true','-Dfabric.gameJarPath='+str(cp[0]),
        '-Dmixin.debug.verbose=true','-cp',os.pathsep.join(map(str,cp)),'net.fabricmc.loader.impl.launch.knot.KnotClient'],
        cwd=temp,timeout=50,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    log=r.stdout.decode(errors='replace')
    if r.returncode or 'LINK_PROBE_OK' not in log or 'Mixing LocalTripMixin' not in log:
        print(log[-3200:])
        sys.exit(1)
    print(*(line for line in log.splitlines() if 'Mixing LocalTripMixin' in line or 'LINK' in line),sep='\n')
