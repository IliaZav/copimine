from pathlib import Path
import tempfile,subprocess,sys,os
before,after,lab,trace,out,ff=[Path(x).resolve() for x in sys.argv[1:]]
src=Path(__file__).parent.resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin'
assert not out.exists();out.mkdir();raw=out/'walk.tsv'
with raw.open('x',encoding='utf8') as fp:
 print('META',-1,33502,33502,33642,sep='\t',file=fp)
 for line in trace.open(encoding='utf8'):
  if line.startswith(('P\t','B\t')) and 33502<=int(line.split('\t',2)[1])<=33642:fp.write(line)
for mode,mod in [('prior',before),('heavy',after)]:
 with tempfile.TemporaryDirectory() as nam:
  t=Path(nam)
  cp=[mod,Path(os.environ['COPIMINE_CLIENT_API']),*[p for d in ('api','libraries','versions') for p in (lab/d).rglob('*.jar')]]
  def run(prog,args):
   a=t/'args';a.write_text('\n'.join('"'+str(x).replace('\\','/')+'"' for x in args),encoding='utf8')
   return subprocess.run([jdk/(prog+'.exe'),'@'+str(a)],check=True)
  run('javac',['--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',t,src/'SpellRenderFilm.java',src/'ReplayGripFilm.java',src/'StrideFilm.java',src/'BuildOfflineArtist.java'])
  run('java',['-cp',os.pathsep.join(map(str,[t,*cp])),'BuildOfflineArtist',mod,t])
  run('java',['-Djava.awt.headless=true','-Xmx850m','-cp',os.pathsep.join(map(str,[t,*cp])),'me.copimine.client.StrideFilm',raw,out/(mode+'.mp4'),ff,mode])
subprocess.run([ff,'-n','-loglevel','error','-i',out/'prior.mp4','-i',out/'heavy.mp4','-filter_complex','[0:v]scale=720:404[a];[1:v]scale=720:404[b];[a][b]hstack=inputs=2[v]','-map','[v]','-c:v','libx264','-preset','fast','-crf','16','-movflags','+faststart',out/'IV-walk-side-comparison.mp4'],check=True)
