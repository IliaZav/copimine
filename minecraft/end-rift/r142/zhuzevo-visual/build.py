"""Create a scoped client-only ZHUZEVO overlay from the exact R141 deployed transport."""
from pathlib import Path
import hashlib,zipfile,subprocess,sys,os,json,copy,tempfile
Q=Path(__file__).resolve().parent
BASE='d58e9ac955b96f3fadbe9d1af72679ba47369d76a9b2f1ec9afac878e982cbcf'
CLIENT='14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3'
V='me/copimine/client/TripVisuals.class'; M='me/copimine/client/brew/mixin/BatchGradePostMixin.class'; H='me/copimine/client/ZhuzevoLease.class'; J='assets/copimine/post_effect/trip_zhuzevo.json'; S='assets/copimine/shaders/post/zhuzevo.fsh'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def jars(d):return sorted(d.rglob('*.jar'))
def run(jdk,kind,args,d):
 f=d/'args';f.write_text('\n'.join('"'+str(x).replace('\\','/')+'"' for x in args));subprocess.run([str(jdk/'bin'/kind),*(['-J-Xmx650m','-J-XX:ActiveProcessorCount=2'] if kind=='javac' else []),'@'+str(f)],check=True)
def main():
 base,out,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:]);assert sha(base)==BASE and sha(lab/'client-api.jar')==CLIENT and out.parent==Q and not out.exists()
 deps=[base,lab/'client-api.jar',*jars(lab/'libraries'),*jars(lab/'api')];asm=[p for p in jars(lab/'libraries') if p.name.startswith('asm')]
 with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(base) as z:
  t=Path(td);cls=t/'classes';cls.mkdir(); ed={}
  run(jdk,'javac',['--release','25','-proc:none','-d',cls,'-cp',os.pathsep.join(map(str,deps)),Q/'ZhuzevoLease.java'],t)
  run(jdk,'javac',['--release','25','-proc:none','-d',cls,'-cp',os.pathsep.join(map(str,asm)),Q/'PatchZhuzevo.java'],t)
  ed[H]=(cls/H).read_bytes();ed[S]=(Q/'zhuzevo.fsh').read_bytes()
  for k in (V,M):
   orig=t/'in.class';dest=t/'out.class';orig.write_bytes(z.read(k));run(jdk,'java',['-cp',os.pathsep.join(map(str,[cls,*asm])),'PatchZhuzevo',orig,dest],t);ed[k]=dest.read_bytes()
  data=json.loads(z.read(J));p=data['passes'][0];assert p['fragment_shader']=='copimine:post/batch_profile';p['fragment_shader']='copimine:post/zhuzevo';ed[J]=(json.dumps(data,ensure_ascii=False,indent=2)+'\n').encode()
  assert all(k not in z.namelist() for k in (S,H))
  with zipfile.ZipFile(out,'x') as w:
   for i in z.infolist():w.writestr(copy.copy(i),ed[i.filename] if i.filename in ed else z.read(i))
   for k in (S,H):
    info=zipfile.ZipInfo(k,(2027,1,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;w.writestr(info,ed[k])
   w.comment=z.comment
  with zipfile.ZipFile(out) as v:
   assert v.testzip() is None and len(set(v.namelist()))==len(v.namelist());assert set(v.namelist())-set(z.namelist())=={S,H};assert not (set(z.namelist())-set(v.namelist()));assert {k for k in z.namelist() if z.read(k)!=v.read(k)}=={V,M,J}
  meta={'base':BASE,'sha256':sha(out),'added':[S,H],'changed':[V,M,J],'shaderSHA':sha(Q/'zhuzevo.fsh')};out.with_suffix('.json').write_text(json.dumps(meta,indent=2)+'\n');print(json.dumps(meta),flush=True)
if __name__=='__main__':main()
