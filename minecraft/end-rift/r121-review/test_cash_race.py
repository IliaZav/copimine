"""Use disposable loopback PostgreSQL and ordinary authenticated Minecraft inventories; no prod or player secrets."""
from pathlib import Path
import os,subprocess,re,sys,tempfile,secrets,socket,zipfile
src=Path(__file__).parent.resolve();orig=src.parent/'r115/tests';pg=Path(sys.argv[1]).resolve(strict=True)
head=(orig/'AdminGrantTrial115.java').read_text(encoding='utf8').split('            if (step == 3) {')[0]
# Our embedded network peers bypass PrepareSpawnTask.Ready. On reconnect perform its exact
# vanilla disk load before placeNewPlayer, including saved inventory AND Fabric attachments.
old='s.getPlayerList().placeNewPlayer(conn, p, cookie);'
assert head.count(old)==1
head=head.replace(old,'''if(java.nio.file.Files.exists(java.nio.file.Path.of("escrow-crash-fixture.txt"))){
    s.getPlayerList().loadPlayerData(p.nameAndId()).ifPresent(tag->p.load(net.minecraft.world.level.storage.TagValueInput.create(
        net.minecraft.util.ProblemReporter.DISCARDING,s.registryAccess(),tag)));
}
'''+old)
trial=head+'''if(step==3&&tick-releaseTick>=140&&me.copimine.fabric.economy.EscrowRaceTrial.tick(admin,victim,regular,tick)){step=4;server.halt(false);}
 }catch(Throwable e){System.out.println("R121_SCYTHE_RACE_FAIL "+e.getClass().getName()+": "+e.getMessage());server.halt(false);}
 }}
'''
runner=(orig/'run_admin115_trial.py').read_text(encoding='utf8')
runner=runner.replace('"r109/tests/FixturePeer.java"',repr(str((src.parent/'r109/tests/FixturePeer.java').resolve()))+', '+repr(str(src/'EscrowRaceTrial.java')))
runner=runner.replace('shutil.copy("lab/eula.txt", trial)','(trial/"config/copimine/economy.properties").write_text("enabled=true\\njdbcUrl="+os.environ["SCYTHE_TEST_JDBC"]+"\\nuser=qa\\npassword="+os.environ["SCYTHE_TEST_PASSWORD"]+"\\n",encoding="ascii")\nshutil.copy("lab/eula.txt", trial)')
runner=runner[:runner.index('text = log_path.read_text')]+'''text=log_path.read_text(encoding="utf-8",errors="replace")
for l in text.splitlines():
 if "R121_SCYTHE_RACE_" in l:print(l)
if env.get("SCYTHE_COLD_BOOT")=="1":
 assert rc==91 and "R121_SCYTHE_RACE_PASS" in text,trial.name
 import nbtlib
 peek=[]; expected=set((trial/"escrow-crash-fixture.txt").read_text().splitlines())
 for file in trial.rglob("*.dat"):
  if file.parent.name!="playerdata" and file.parent.parts[-2:]!=("players","data"):continue
  t=nbtlib.load(file).get("fabric:attachments",{}).get("copimine:scythe_escrow_v1",{})
  if t:peek.extend(s for s in expected if s in str(t["stacks"]))
 assert len(peek)==2 and set(peek)==expected,("incomplete durable escrow before restart",trial.name)
 print("R121_SCYTHE_COLD_ON_DISK distinctClaims=2")
 with (trial/"cash-cold.log").open("wb") as w:
  again=subprocess.run(cmd,cwd=trial,env=env,stdout=w,stderr=subprocess.STDOUT,timeout=210)
 cold=(trial/"cash-cold.log").read_text(encoding="utf-8",errors="replace")
 print(next((l for l in cold.splitlines() if "R121_SCYTHE_COLD_PASS" in l or "R121_SCYTHE_RACE_FAIL" in l),"cold result missing"))
 assert again.returncode==0 and "R121_SCYTHE_COLD_PASS" in cold,trial.name
else:assert rc==0 and "R121_SCYTHE_RACE_PASS" in text,trial.name
(trial/"config/copimine/economy.properties").unlink(missing_ok=True)
'''
def run(cmd,**kw):return subprocess.run(list(map(str,cmd)),check=True,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0),**kw)
with tempfile.TemporaryDirectory(prefix='r121-cash-race-') as name:
 t=Path(name);data=t/'pg';pw=secrets.token_urlsafe(34);pf=t/'once';pf.write_text(pw,encoding='ascii')
 run([pg/'initdb.exe','-D',data,'-U','qa','--pwfile='+str(pf),'--auth=scram-sha-256','--encoding=UTF8','--no-locale'],stdout=subprocess.DEVNULL);pf.unlink()
 with socket.socket() as sock:sock.bind(('127.0.0.1',0));port=sock.getsockname()[1]
 run([pg/'pg_ctl.exe','-D',data,'-l',t/'db.log','-o',f'-h 127.0.0.1 -p {port} -c shared_buffers=16MB -c max_connections=12','-w','start'],stdout=subprocess.DEVNULL)
 try:
  env={**os.environ,'SCYTHE_TEST_JDBC':f'jdbc:postgresql://127.0.0.1:{port}/postgres','SCYTHE_TEST_PASSWORD':pw,'PGPASSWORD':pw}
  sql=';\n'.join(re.findall(r'sql\(c,"(CREATE TABLE [^"]+)"\);',(src/'ScythePgTrial.java').read_text(encoding='utf8')))+''';
CREATE TABLE cmv4_schema_migrations(version text primary key);
INSERT INTO cmv4_schema_migrations VALUES ('20261217_018_platform_bank_safety'),('20261218_019_fabric_pickup');
CREATE TABLE artifact_items_catalog(item_id text primary key);
CREATE TABLE artifact_pending_deliveries(delivery_id text, purchase_id text, unique_item_id text, item_id text, player_uuid text, status text, created_at bigint);
CREATE TABLE artifact_purchases(purchase_id text, player_uuid text, unique_item_id text, item_id text, status text);
CREATE TABLE artifact_item_instances(purchase_id text, unique_item_id text, item_id text, owner_uuid text, status text);
'''
  driver=t/'jdbc.jar';driver.write_bytes(zipfile.ZipFile(os.environ['COPIMINE_R115_JAR']).read('META-INF/copimine-libs/postgresql.jar'))
  setup=t/'SetupRace.java';setup.write_text('import java.sql.*; public class SetupRace {public static void main(String[] args)throws Exception{try(var c=DriverManager.getConnection(System.getenv("SCYTHE_TEST_JDBC"),"qa",System.getenv("SCYTHE_TEST_PASSWORD"));var s=c.createStatement()){s.execute(new String(System.in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}}}',encoding='ascii')
  run([Path(os.environ['JAVA_HOME'])/'bin/java.exe','-cp',driver,setup],input='CREATE SCHEMA copimine; SET search_path TO copimine; '+sql,env=env,text=True,stdout=subprocess.DEVNULL)
  (t/'AdminGrantTrial115.java').write_text(trial,encoding='utf8');f=t/'run.py';f.write_text(runner,encoding='utf8');run([sys.executable,f],env=env)
 finally:run([pg/'pg_ctl.exe','-D',data,'-w','stop'],stdout=subprocess.DEVNULL)
