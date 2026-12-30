"""Use a fresh loopback-only PG cluster and the shipped bank classes; never use any real server/DSN."""
import os,secrets,subprocess,tempfile,socket,pathlib,sys
P=pathlib.Path
pg,lab,mod,driver=map(lambda x:P(x).resolve(strict=True),sys.argv[1:]);src=P(__file__).parent
j=P(os.environ["JAVA_HOME"])/"bin"
def run(args,**kw):
 return subprocess.run(list(map(str,args)),check=True,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0),**kw)
with tempfile.TemporaryDirectory(prefix="copimine-pg-scythe-") as name:
 t=P(name);data=t/"cluster";pw=secrets.token_urlsafe(34);pf=t/"ephemeral-password";pf.write_text(pw,encoding="ascii")
 run([pg/"initdb.exe","-D",data,"-U","qa","--pwfile="+str(pf),"--auth=scram-sha-256","--encoding=UTF8","--no-locale"],stdout=subprocess.DEVNULL);pf.unlink()
 with socket.socket() as s:s.bind(("127.0.0.1",0));port=s.getsockname()[1]
 run([pg/"pg_ctl.exe","-D",data,"-l",t/"db.log","-o",f"-h 127.0.0.1 -p {port} -c shared_buffers=16MB -c max_connections=12","-w","start"],stdout=subprocess.DEVNULL)
 try:
  cp=[t,mod,driver,*[p for d in ("versions","libraries","api") for p in (lab/d).rglob("*.jar")]]
  cp=os.pathsep.join(map(str,cp))
  run([j/"javac.exe","--release","25","-proc:none","-cp",cp,"-d",t,src/"ScythePgTrial.java"])
  res=run([j/"java.exe","-XX:ActiveProcessorCount=2","-cp",cp,"me.copimine.fabric.economy.ScythePgTrial"],env={**os.environ,"SCYTHE_TEST_PASSWORD":pw,"SCYTHE_TEST_JDBC":f"jdbc:postgresql://127.0.0.1:{port}/postgres"},stdout=subprocess.PIPE,text=True)
  assert "SCYTHE_PG_PASS " in res.stdout,res.stdout
  print(res.stdout.strip(),flush=True)
 finally:run([pg/"pg_ctl.exe","-D",data,"-w","stop"],stdout=subprocess.DEVNULL)
