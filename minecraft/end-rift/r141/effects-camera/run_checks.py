from build import *
import re
def run():
  candidate,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:])
  root=Q/'checks';root.mkdir(exist_ok=True)
  c=paths(lab);deps=[candidate,*c];asm=[p for p in jars(lab/'libraries') if p.name.startswith('asm')]
  compile(jdk,[*deps,*asm],[Q/'TripCameraTrial.java',Q/'TripLifecycleTrial.java',Q/'BindingTrial.java',Q/'TripNativeCollisionTrial.java'],root,root,'compile')
  cp=os.pathsep.join(map(str,[root,*deps,*asm]))
  opt=['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx650m','-Xverify:all','-cp',cp]
  for mode in ('TripCameraTrial','TripLifecycleTrial','TripNativeCollisionTrial'):
    java(jdk,'java',[*opt,'me.copimine.client.'+mode],root,mode)
  java(jdk,'java',[*opt,'BindingTrial',lab/'client-api.jar',candidate],root,'bindings')
  with zipfile.ZipFile(candidate) as z:
    assert z.read(SHADER)==(Q/'batch_profile.fsh').read_bytes()
    styles=[]
    for name,mode in MODES.items():
        p=json.loads(z.read(P+'trip_'+name+'.json'))['passes'][0]
        u=p['uniforms'];assert p['fragment_shader']=='copimine:post/batch_profile'
        assert [x['name'] for x in u['TripConfig']]==['Dye','Drift','Style']
        assert u['TripConfig'][2]['value'][0]==mode
        assert u['CopimineTripEnvelope'][0]['value']==[0.,0.,1.,0.]
        styles.append(mode)
    assert len(set(styles))==16
  print("PROFILE_BINDINGS_PASS 16 JSON profiles; one dynamic envelope; neutral fallback; exact compiled shader asset; candidate="+sha(candidate),flush=True)
if __name__=='__main__':run()
