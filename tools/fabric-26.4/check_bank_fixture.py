"""Run the bank integration contract only against a NEW disposable localhost DB.
The Java fixture also refuses a database whose copimine schema already exists.
This command never creates databases, starts services or accepts a host/DSN.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile
import zipfile

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-port",required=True,type=int)
    args=parser.parse_args()
    if not 50000<=args.disposable_port<=59999:
        parser.error("Provide the 5xxxx port of a new disposable PostgreSQL cluster")
    src=Path(__file__).resolve().parent
    repo=src.parents[1]
    build=repo/"build/fabric-26.4"
    jars=[build/"CopiMine-26.4-preview.jar",build/"postgresql-42.7.5.jar"]
    if not all(j.is_file() for j in jars): parser.error("Build the Fabric jar first")
    home=os.environ.get("JAVA_HOME")
    def jdk(tool):return str(Path(home)/"bin"/(tool+(".exe" if os.name=="nt" else ""))) if home else tool
    with tempfile.TemporaryDirectory() as classes:
        temp=Path(classes)
        runtime=[*jars,build/"client.jar",*(build/"libraries").rglob("*.jar")]
        for n,bundle in enumerate([build/"server.jar",build/"fabric-api-0.169.4+26.4.jar"]):
            with zipfile.ZipFile(bundle) as archive:
                for i,entry in enumerate(archive.infolist()):
                    if entry.filename.startswith("META-INF/") and entry.filename.endswith(".jar"):
                        out=temp/f"embedded-{n}-{i}.jar"
                        out.write_bytes(archive.read(entry))
                        runtime.append(out)
        cp=os.pathsep.join(map(str,[*runtime,classes]))
        def run(tool,values):
            argfile=temp/(tool+".args")
            argfile.write_text("\n".join('"'+str(v).replace("\\","/")+'"' for v in values),encoding="utf-8")
            subprocess.run([jdk(tool),"@"+str(argfile)],check=True,cwd=repo)
        run("javac",["--release","25","-proc:none","-encoding","UTF-8","-cp",cp,"-d",classes,src/"BankDatabaseTest.java"])
        run("java",["-cp",cp,"me.copimine.fabric.economy.BankDatabaseTest",str(args.disposable_port)])

if __name__=="__main__":
    main()
