"""Separate opt-in, server-only loopback visual QA companion. NEVER include in distribution."""
from pathlib import Path
import tempfile, json, zipfile, subprocess, sys, os
base,lab,out=[Path(x).resolve() for x in sys.argv[1:]]
assert not out.exists() and out.name.startswith("LAB-ONLY-")
src=Path(__file__).parent.resolve()
cp=[base,*[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);c=t/'c';c.mkdir();j=t/'args';j.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in ('-proc:none','--release','25','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',c,src/'SpellReview.java',src/'ReviewSpellSlots.java')),encoding='utf-8')
 subprocess.run([str(Path(os.environ['JAVA_HOME'])/'bin/javac.exe'),'@'+str(j)],check=True)
 meta={'schemaVersion':1,'id':'copimine_loopback_spell_review','version':'1.0.0','environment':'server','entrypoints':{'server':['me.copimine.fabric.event.SpellReview']},'mixins':['cm-qa-only.mixins.json'],'depends':{'fabricloader':'>=0.18','copimine_rift':'*'}}
 cfg={'required':True,'package':'me.copimine.reviewlab','compatibilityLevel':'JAVA_25','mixins':['ReviewMelee','ReviewGeysers','ReviewBody','ReviewTentacle'],'injectors':{'defaultRequire':1}}
 with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
  for p in c.rglob('*.class'):z.write(p,p.relative_to(c).as_posix())
  z.writestr('fabric.mod.json',json.dumps(meta));z.writestr('cm-qa-only.mixins.json',json.dumps(cfg))
 print(out)

