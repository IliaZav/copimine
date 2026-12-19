"""Reproduce the Phase IV *review* JAR against the one exact public 0.13.7 release.
No downloads, production or player directories are accessed by this builder.
Runtime prepared from Minecraft 26.4 / Fabric Loader 0.20.1 / Java 25.
"""
from pathlib import Path
import argparse
import hashlib
import os
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
BASE = '504f57f79877fd58958e3d64810cfe064dfdfbf0753c52e62355248511dd485a'
CLIENT = '14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3'
SERVER = '1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d'
ALLOWED = {
    'me/copimine/fabric/event/GuardianStrikes',
    'me/copimine/fabric/event/LastSealController',
    'me/copimine/fabric/event/LastSealTerrain',
    'me/copimine/fabric/event/SealBattleTempo',
    'me/copimine/client/SealArenaRevealMesh',
    'me/copimine/client/SealArenaRevealRenderer',
    'me/copimine/client/SealVictoryMesh',
    'me/copimine/client/SealVictoryRenderer',
}

def sha(path):
    with open(path, 'rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()

def managed(name):
    return name.endswith('.class') and name[:-6].split('$', 1)[0] in ALLOWED

def build(runtime, output):
    base = runtime/'release.jar'
    java = runtime/'jdk/bin/java'
    javac = runtime/'jdk/bin/javac'
    client = runtime/'client.jar'
    if sha(base) != BASE or sha(client) != CLIENT or sha(runtime/'server.jar') != SERVER:
        raise SystemExit('Wrong production input; an unchanged pinned 0.13.7 and the pinned client are required.')
    jars = set()
    for prefix in ('mojang', 'fabric', 'compile-api'):
        group = set((runtime/'libraries'/prefix).rglob('*.jar'))
        if not group:
            raise SystemExit(f'Missing pinned classpath: {prefix}')
        jars.update(group)
    cp = os.pathsep.join(map(str, [base, client, *sorted(jars)]))
    src = sorted((HERE/'src').rglob('*.java'))
    if {str(p.relative_to(HERE/'src').with_suffix('')) for p in src} != ALLOWED:
        raise SystemExit('Source boundary changed.')
    if output.exists():
        raise SystemExit('Please name a new output file; never overwrite another JAR.')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.guardian-review.', dir=output.parent) as temp:
        t = Path(temp)
        compiled = t/'replacement'
        tests = t/'tests'
        args = ['--release', '25', '-encoding', 'UTF-8', '-proc:none']
        subprocess.run([javac,*args,'-cp',cp,'-d',compiled,*src],check=True)
        test_sources = sorted((HERE/'tests').rglob('*.java'))
        tcp = os.pathsep.join(map(str,[compiled,cp]))
        subprocess.run([javac,*args,'-cp',tcp,'-d',tests,*test_sources],check=True)
        testrun = os.pathsep.join(map(str,[tests,compiled,cp]))
        verdicts = [
            'me.copimine.fabric.event.SealBattleTempoTest',
            'me.copimine.fabric.event.LastSealPressureTest',
            'me.copimine.fabric.event.LastSealTerrainContractTest',
            'me.copimine.client.SealVictoryTest',
        ]
        for cls in verdicts:
            subprocess.run([java,'-XX:ActiveProcessorCount=2','-XX:+UseSerialGC','-cp',testrun,cls],check=True)
        replacements = {p.relative_to(compiled).as_posix():p for p in compiled.rglob('*.class')}
        if not all(managed(p) for p in replacements):
            raise SystemExit('Unexpected classes produced.')
        old_other, new_classes = {}, []
        crafted = t/'preview.jar'
        with zipfile.ZipFile(base) as original, zipfile.ZipFile(crafted, 'w', compression=zipfile.ZIP_DEFLATED) as result:
            for file in original.infolist():
                if managed(file.filename):
                    continue
                data = original.read(file)
                old_other[file.filename] = hashlib.sha256(data).hexdigest()
                result.writestr(file,data)
            for name,path in sorted(replacements.items()):
                result.writestr(zipfile.ZipInfo(name),path.read_bytes(), compress_type=zipfile.ZIP_DEFLATED)
                new_classes.append(name)
        with zipfile.ZipFile(crafted) as jar:
            assert jar.testzip() is None
            after = {e.filename:hashlib.sha256(jar.read(e)).hexdigest() for e in jar.infolist() if not managed(e.filename)}
            assert after == old_other
            assert len([e for e in jar.infolist() if e.filename.startswith('META-INF/jars/') and e.filename.endswith('.jar')]) == 1
        crafted.rename(output)
    print(f'GUARDIAN_REVIEW_OK outsideEntriesUnchanged={len(old_other)} replacementClasses={len(new_classes)}')
    print(f'{sha(output)}  {output}')

if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--runtime',type=lambda x:Path(x).resolve(),required=True)
    p.add_argument('--output',type=lambda x:Path(x).resolve(),required=True)
    opts=p.parse_args()
    build(opts.runtime,opts.output)
