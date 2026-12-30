from pathlib import Path
import tempfile,subprocess,sys,os
mod,lab,dest,ff=[Path(x).resolve() for x in sys.argv[1:5]]
dest.mkdir(exist_ok=True,parents=True);src=Path(__file__).parent.resolve()
cp=[mod,Path(os.environ['COPIMINE_CLIENT_API']),*[p for d in ('api','libraries','versions') for p in (lab/d).rglob('*.jar')]];jdk=Path(os.environ['JAVA_HOME'])/'bin'
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam)
 def run(prog,args):
  a=t/'args';a.write_text('\n'.join('"'+str(x).replace('\\','/')+'"' for x in args),encoding='utf8')
  return subprocess.run([jdk/(prog+'.exe'),'@'+str(a)],check=True)
 run('javac',['--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',t,src/'SpellRenderFilm.java',src/'ArtistGripFilm.java'])
 for k in ['grab','sweep']:
  out=dest/('IV-artist-'+k+'.mp4');assert not out.exists()
  run('java',['-Djava.awt.headless=true','-Xmx850m','-cp',os.pathsep.join(map(str,[t,*cp])),'me.copimine.client.ArtistGripFilm',k,out,ff])
