from build import *
def main():
    candidate,client,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:])
    cp=[candidate,*paths(client,lab)];d=Q/'render';d.mkdir(exist_ok=True)
    compile(jdk,cp,[Q/'VictoryTrial.java'],d,d,'compile')
    java(jdk,'java',['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx650m','-Xverify:all','-cp',os.pathsep.join(map(str,[d,*cp])),'me.copimine.client.VictoryTrial',d/'victory-contact.jpg'],d,'run')
if __name__=='__main__':main()
