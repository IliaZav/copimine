from build import *
def main():
 base,candidate,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:]);assert sha(base)==BASE
 deps=[lab/'client-api.jar',*sorted((lab/'libraries').rglob('*.jar')),*sorted((lab/'api').rglob('*.jar'))];d=Q/'test-out';d.mkdir(exist_ok=True)
 cp=lambda p:os.pathsep.join(map(str,[p,*deps]));subprocess.run([str(jdk/'bin/javac'),'-J-Xmx650m','-J-XX:ActiveProcessorCount=2','--release','25','-proc:none','-d',str(d),'-cp',cp(base),str(Q/'GripPassiveTrial.java')],check=True)
 for jar,red in ((base,True),(candidate,False)):
  x=subprocess.run([str(jdk/'bin/java'),'-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx650m','-Xverify:all','-cp',os.pathsep.join((str(d),cp(jar))),'GripPassiveTrial'],capture_output=True,text=True,timeout=90);print(x.stdout);print(x.stderr)
  if red:assert x.returncode!=0 and 'RED: nonpushable role21' in x.stderr+x.stdout
  else:assert x.returncode==0 and 'GRIP_PASSIVE_PASS' in x.stdout
 with zipfile.ZipFile(base) as b,zipfile.ZipFile(candidate) as c:
  assert b.namelist()==c.namelist() and [k for k in b.namelist() if b.read(k)!=c.read(k)]==[ENTRY]
 print('GRIP_DELTA_PASS one shared class; all explicit motion, damage and Grim class entries untouched')
if __name__=='__main__':main()
