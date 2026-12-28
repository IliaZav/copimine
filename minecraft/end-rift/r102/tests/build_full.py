from pathlib import Path
import json, os, shutil, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "jar.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

base = Path.cwd()
jar = base / "CopiMine-R102.jar"
lab = base / "lab"
cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

def compile_java(files, output, extra=()):
    Path(output).mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", os.pathsep.join(map(str, [*extra, jar, *cp])), "-d", str(output), *map(str, files)],
        check=True,
    )

root = Path("source/EndRift/native-lab/event-dev")
d = root / "review/integrated55"
out = Path("full-src")
shutil.copytree(d / "fullqa", out, dirs_exist_ok=True)
flow = next(out.rglob("FullBridgeTrial.java"))
probe="""
long startedNs; boolean checkedPvP;
java.util.ArrayList<Long> tickCosts=new java.util.ArrayList<>();
void probe(){
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(s->startedNs=System.nanoTime());
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s->{
        if(current==1 && !checkedPvP && guest!=null && guest.p.isAlive() && players.size()>=2){
            var owner=players.getFirst().p;
            var peer=players.get(1).p;
            if(ArenaResonance.arenaPvP(guest.p,owner)&&ArenaResonance.arenaPvP(peer,owner)){
                float hp=guest.p.getHealth();
                if(guest.p.hurtServer(guest.p.level(),owner.damageSources().playerAttack(owner),1.0f)
                  || hp!=guest.p.getHealth() || ArenaResonance.arenaPvP(owner,owner)
                  || !ArenaResonance.arenaPvP(owner,guest.p))throw new AssertionError("event PvP filter");
                checkedPvP=true;
                System.out.println("PVP_SCOPE PASS");
            }
        }
        if(current==2)tickCosts.add((System.nanoTime()-startedNs)/1000);
        else if(!tickCosts.isEmpty()){
            tickCosts.sort(null);
            System.out.println("WAVE2_TIMING n="+tickCosts.size()+" p99_us="+tickCosts.get(tickCosts.size()*99/100)+" max_us="+tickCosts.getLast());
            tickCosts.clear();
        }
    });
    try{
        Class.forName("org.sqlite.JDBC");
        try(var db=java.sql.DriverManager.getConnection("jdbc:sqlite::memory:");var q=db.createStatement();
            var row=q.executeQuery("select sqlite_version()")){
            if(!row.next())throw new AssertionError();
            System.out.println("JDBC_OK "+row.getString(1));
        }
    }catch(Exception e){throw new IllegalStateException(e);}
}
public void onInitializeServer(){probe();
"""
flow.write_text(flow.read_text(encoding="utf-8").replace("tick rate 60","tick rate 160").replace("public void onInitializeServer(){",probe),encoding="utf-8")
# A lone pursuer can be pinned behind the core. Let the closest participant collect the real drop.
one = next(out.rglob("WaveOneNativeTrial.java"))
one.write_text(one.read_text(encoding="utf-8").replace(
    "move(main,q.position(),0);if(main.p.distanceTo(q)<1.1){q.playerTouch(main.p);",
    "for(var peer:peers)move(peer,q.position(),0);var nearest=peers.stream().min(Comparator.comparingDouble(p->p.p.distanceToSqr(q))).orElseThrow();if(nearest.p.distanceTo(q)<1.1){q.playerTouch(nearest.p);"),
    encoding="utf-8")
ram = next(out.rglob("WaveSixNativeTrial.java"))
text = ram.read_text(encoding="utf-8").replace("getHealth()<12", "getHealth()<15")
text = text.replace(
    "var goal=goal(ram,main,p.p);",
    """var goal=goal(ram,main,p.p);
if(main.form()==5){
 var axis=horizontal(main.position().subtract(ram.position())).normalize();
 var aim=main.position().add(axis.scale(8.7));
 if(radius(aim)<25.0)goal=aim;
}""",
)
ram.write_text(text, encoding="utf-8")
f = next(out.rglob("FurnaceFixture.java"))
t = next(Path("source/R71").rglob(f.name)).read_text(encoding="utf-8").replace("int Y=63", "int Y=72").replace("f.author.getOrDefault(p,Blocks.AIR.defaultBlockState())", "f.w.getBlockState(p)")
t = t.replace("boolean protectedLight=", "boolean protectedLight=old.hasBlockEntity()||!old.getFluidState().isEmpty()||!CalderaBlueprint.priorAllowed(old)||(p.getY()==Y-1&&old.isAir())||")
f.write_text(t, encoding="utf-8")

qa = Path("full-classes")
compile_java(sorted(out.rglob("*.java")), qa, [Path("classes102")])
(qa / "fabric.mod.json").write_text(
    json.dumps(
        dict(
            schemaVersion=1,
            id="full_bridge_native_fixture",
            version="0.1.0",
            environment="server",
            entrypoints={"server": ["me.copimine.fabric.event.FullBridgeTrial"]},
            mixins=["native-siege-witness.mixins.json"],
        )
    ),
    encoding="utf-8",
)
(qa / "native-siege-witness.mixins.json").write_text(
    '{"required":true,"package":"me.copimine.qa.siege","compatibilityLevel":"JAVA_25","mixins":["StompWitness"],"injectors":{"defaultRequire":1}}',
    encoding="utf-8",
)
subprocess.run([str(JDK25_BIN / "jar.exe"), "cf", "r102-full-only.jar", "-C", str(qa), "."], check=True)
