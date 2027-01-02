from build import *
import re
def run():
    old,new,client,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:])
    deps=paths(client,lab);result={}
    for mode,candidate in [('red',old),('green',new)]:
        cp=[candidate,*deps];dir=Q/mode;dir.mkdir(exist_ok=True)
        compile(jdk,cp,[Q/'ClarityTrial.java'],dir,dir,'compile')
        java(jdk,'java',['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx512m','-Xverify:all','-cp',os.pathsep.join(map(str,[dir,*cp])),'me.copimine.client.ClarityTrial',mode,dir/'geometry'],dir,'run')
if __name__=='__main__':run()
