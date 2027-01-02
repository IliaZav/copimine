"""Run the W4 sprite regression with an explicitly provided mapped Minecraft 26.4 runtime."""
from pathlib import Path
import argparse, os, subprocess, tempfile
p = argparse.ArgumentParser()
p.add_argument("--jdk", type=Path, required=True)
p.add_argument("--classpath", required=True, help="Candidate jar and mapped Minecraft 26.4 + dependency jars")
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
suffix = ".exe" if os.name == "nt" else ""
def run(tool, args, w):
    f = w / (tool + ".args")
    f.write_text("\n".join('"'+str(arg).replace("\\","/")+'"' for arg in args),encoding="utf-8")
    subprocess.run([a.jdk/"bin"/(tool+suffix), "@"+str(f)],check=True)
with tempfile.TemporaryDirectory() as td:
    dest=Path(td)
    run("javac",["--release","25","-proc:none","-cp",a.classpath,"-d",dest,root/"public-tests/W4SpriteTrial.java"],dest)
    run("java",["-Djava.awt.headless=true","-cp",str(dest)+os.pathsep+a.classpath,"me.copimine.fabric.event.W4SpriteTrial"],dest)
