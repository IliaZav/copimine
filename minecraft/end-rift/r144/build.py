"""Shared isolated javac helper for Wave I patch/test scripts."""
import os,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parent
def compile_java(jdk,cp,src,output,argfile):
    output.mkdir(exist_ok=True,parents=True)
    args=['--release','25','-proc:none','-encoding','UTF-8',
          '-cp',os.pathsep.join(map(str,cp)),'-d',str(output),*map(str,src)]
    argfile.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),encoding='utf-8')
    subprocess.run([str(jdk/('bin/javac.exe' if os.name=='nt' else 'bin/javac')),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','@'+str(argfile)],check=True)
