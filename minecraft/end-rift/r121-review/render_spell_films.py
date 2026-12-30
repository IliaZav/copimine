from pathlib import Path
import tempfile,subprocess,sys,os
mod,lab,dest,ff=[Path(x).resolve() for x in sys.argv[1:5]]
dest.mkdir(exist_ok=True,parents=True)
src=Path(__file__).parent.resolve();cp=[mod,Path(os.environ['COPIMINE_CLIENT_API']),*[p for d in ('api','libraries','versions') for p in (lab/d).rglob('*.jar')]];jdk=Path(os.environ['JAVA_HOME'])/'bin'
clips=[("i-swipe",8,1,23,"I • Быстрый мах"),("i-cleave",9,1,33,"I • Размашистый удар"),("i-crush",10,1,39,"I • Тяжёлый удар"),("i-shove",11,1,28,"I • Толчок"),("i-slam",2,1,58,"I • Ударная волна: движение босса"),("i-fan",3,1,51,"I • Веер: движение босса"),("i-beam",1,1,440,"I • Большой луч: раскрытие корпуса"),("iv-cross",7,4,125,"IV • Крест"),("iv-implosion",8,4,120,"IV • Схлопывание"),("iv-storm",9,4,158,"IV • Шторм")]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam)
 def run(prog,args):
  a=t/'args';a.write_text('\n'.join('"'+str(x).replace('\\','/')+'"' for x in args),encoding='utf8')
  return subprocess.run([jdk/(prog+'.exe'),'@'+str(a)],check=True)
 run('javac',['--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',t,src/'SpellRenderFilm.java'])
 for k,i,p,d,title in clips:
  if sys.argv[5:] and k not in sys.argv[5:]:continue
  out=dest/(k+'.mp4')
  if out.exists():raise ValueError(out)
  run('java',['-Djava.awt.headless=true','-Xmx850m','-cp',os.pathsep.join(map(str,[t,*cp])),'me.copimine.client.SpellRenderFilm',k,out,i,p,d,title,ff])

