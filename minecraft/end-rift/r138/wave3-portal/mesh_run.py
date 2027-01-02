from build_portal import *
cp=[Path(sys.argv[1]) if len(sys.argv)>1 else Q/'portal-v2.jar',CLIENT/'versions/26.4/26.4.jar',*jars(CLIENT/'libraries'),*jars(LAB/'api')]
dest=Q/'mesh-classes';compile_java(JDK,cp,[Q/'PortalMeshTrial.java'],dest,Q/'meshcompile.args')
args=['-Djava.awt.headless=true','-Xmx512m','-XX:ActiveProcessorCount=2','-cp',os.pathsep.join(map(str,[dest,*cp])),'me.copimine.client.PortalMeshTrial',str(Q/'portal-mesh-proof.png')]
fn=Q/'mesh-java.args';fn.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args))
subprocess.run([str(JDK/'bin/java'), '@'+str(fn)],check=True)
