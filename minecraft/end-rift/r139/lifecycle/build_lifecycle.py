from pathlib import Path
import zipfile,copy,subprocess,hashlib,os,sys,tempfile
Q=Path(__file__).resolve().parent
S='me/copimine/fabric/event/CalderaDuel.class'
def digest(b):return hashlib.sha256(b).hexdigest()
def build(base,out,lab,jdk):
    if digest(base.read_bytes())!='22636310039f2ff08790ad631032457fb7eab879ab1a0d97074cc1dccee8722e':raise ValueError('unexpected input JAR')
    asm=sorted(p for p in (lab/'libraries').rglob('asm*.jar') if 'org' in p.parts)
    with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(base) as old:
        t=Path(td);a,b=t/'base.class',t/'fixed.class';a.write_bytes(old.read(S))
        cp=os.pathsep.join(map(str,asm));subprocess.run([str(jdk/'bin/javac'),'-cp',cp,'-d',str(t),str(Q/'CalderaAudienceGuard.java')],check=True)
        subprocess.run([str(jdk/'bin/java'),'-cp',str(t)+os.pathsep+cp,'CalderaAudienceGuard',str(a),str(b)],check=True)
        fixed=b.read_bytes()
        with zipfile.ZipFile(out,'x') as nz:
            for info in old.infolist():nz.writestr(copy.copy(info),fixed if info.filename==S else old.read(info))
            nz.comment=old.comment
        with zipfile.ZipFile(out) as n:
            assert n.testzip() is None and old.namelist()==n.namelist()
            assert [i for i in old.namelist() if old.read(i)!=n.read(i)]==[S]
        print('sole changed entry:',S,digest(a.read_bytes()),'->',digest(fixed))
    print('final jar:',digest(out.read_bytes()))
if __name__=='__main__':build(*(Path(s).resolve() for s in sys.argv[1:]))
