from pathlib import Path
import tempfile,os,subprocess
r=Path(__file__).resolve().parents[2]; j=Path(os.environ["JAVA_HOME"])/"bin"
libs=[p for d in ("versions","libraries","api") for p in (r/"lab"/d).rglob("*.jar")]
with tempfile.TemporaryDirectory() as td:
    cp=os.pathsep.join(map(str,[td,r/"CopiMine-R107.jar",*libs]))
    subprocess.run([j/"javac.exe","-proc:none","-cp",cp,"-d",td,r/"r107/tests/IdentityPolicy107.java"],check=True)
    base_env={k:v for k,v in os.environ.items() if k not in ("COPIMINE_VERIFIED_OWNERS","COPIMINE_BRIDGE_PRINCIPALS")}
    for setting,count in [("",0),("invalid",0),("00000000-0000-3000-8000-000000000101=SudoKillDash9,00000000-0000-4000-8000-000000000102=Alvarez_227",0),("6d14ed45-735b-4463-8e95-2a188ba30927=Alvarez_227,574931eb-fb30-42ca-b47c-6e29302db853=SudoKillDash9",2)]:
        env={**base_env,"COPIMINE_VERIFIED_OWNERS":setting}
        if count==2:
            env["COPIMINE_BRIDGE_PRINCIPALS"]="fixture_admin:"+setting.split("=")[0]+":admin,fixture_owner:"+setting.split(",")[1].split("=")[0]+":owner"
        subprocess.run([j/"java.exe","-cp",cp,"me.copimine.fabric.anticheat.IdentityPolicy107",str(count)],check=True,env=env)
