from build import *
def main():
 candidate,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:]);dest=Q/'checks';dest.mkdir(exist_ok=True)
 deps=[candidate,lab/'client-api.jar',*jars(lab/'libraries'),*jars(lab/'api')];cp=os.pathsep.join(map(str,deps))
 tests=['ZhuzevoTrial','TripLifecycleTrial','TripCameraTrial','TripNativeCollisionTrial','BindingTrial']
 run(jdk,'javac',['--release','25','-proc:none','-d',dest,'-cp',cp,*[Q/(t+'.java') for t in tests]],dest)
 opts=['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx650m','-Xverify:all','-cp',os.pathsep.join(map(str,[dest,*deps]))]
 for t in tests[:4]:run(jdk,'java',[*opts,'me.copimine.client.'+t],dest)
 run(jdk,'java',[*opts,'BindingTrial',lab/'client-api.jar',candidate],dest)
if __name__=='__main__':main()
