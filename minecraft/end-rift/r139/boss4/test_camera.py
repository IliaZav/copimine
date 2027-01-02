from build import *
def main():
    old,new,client,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:])
    deps=paths(client,lab);asm=[p for p in jars(lab/'libraries') if p.name.startswith('asm')]
    tool=Q/'camera-test-bind'
    compile(jdk,asm,[Q/'CameraTrialBind.java'],tool,Q,'ct-bind')
    rel='me/copimine/client/input/SealSceneCameraMixin.class'
    for mode,candidate in [('red',old),('green',new)]:
        cp=[candidate,*deps];d=Q/('dock-'+mode);d.mkdir(exist_ok=True)
        dst=d/rel;dst.parent.mkdir(parents=True,exist_ok=True)
        with zipfile.ZipFile(candidate) as z:(d/'in.class').write_bytes(z.read(rel))
        java(jdk,'java',['-cp',os.pathsep.join(map(str,[tool,*asm])),'CameraTrialBind',d/'in.class',dst],d,'bind')
        compile(jdk,[d,*cp],[Q/'CameraDockTrial.java'],d,d,'compile')
        java(jdk,'java',['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx512m','-Xverify:all','-cp',os.pathsep.join(map(str,[d,*cp])),'me.copimine.client.input.CameraDockTrial',mode],d,'run')
if __name__=='__main__':main()
