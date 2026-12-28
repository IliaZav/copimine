import os,shutil,tempfile
from pathlib import Path
from playwright.sync_api import sync_playwright
with tempfile.TemporaryDirectory(prefix='copimine-workshop-qa-') as tmp,sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),headless=True,args=['--enable-unsafe-swiftshader','--disable-background-networking'])
 p=b.new_page(viewport={'width':1366,'height':810})
 p.set_default_timeout(45000)
 errors=[]
 p.on('pageerror',lambda e: errors.append(str(e)))
 p.goto((Path(__file__).resolve().parent/'CopiMine.html').as_uri())
 p.wait_for_selector('#loading',state='hidden')
 ev=p.evaluate
 p.click('#sim')
 p.wait_for_timeout(1300)
 p.screenshot(path=str(Path(tmp)/'r93-preview.png'))
 data=ev("[0,1,2,3].map(buildPreset)")
 import json
 (Path(tmp)/'presets.json').write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf-8')
 for i in range(4):
  ev("loadPreset("+str(i)+");if(document.querySelector('#modal').open)document.querySelector('#confirm').click()")
  r=ev("({assembled:rigInfo.assembled,vats:rigInfo.vats.length,route:rigInfo.route.length,gauge:!!simRefs.gaugeGroup,lever:!!simRefs.valveWheel,modules:[rigInfo.barrels.length,rigInfo.trays.length,rigInfo.racks.length,rigInfo.presses.length],scrubber:rigInfo.hasScrubber})")
  print(i,r,flush=True)
  assert r['assembled'] and r['vats']>0 and r['gauge'] and r['lever']
  if i==0:
   assert r['route']>1
   assert ev("analyzeRig([...blocks,{t:'water_cauldron',x:42,y:2,z:23}]).loose>=1")
   assert ev("analyzeRig(blocks.filter(b=>b.t!=='barrel')).route.length===0")
   # The demonstration starts mid-batch. An active batch must resist disassembly.
   ev("sim.running=false;sim.pressure=0;sim.progress=20;simAction('commission')")
   assert ev("sim.commissioned")
   ev("sim.progress=0;sim.barrelFill=sim.trayCrystals=sim.rackHerbs=sim.pressStage=0;sim.pressure=76;sim.running=false")
   p.click('#quickValve')
   assert ev("sim.valveOpen===1&&sim.pressure<60")
   p.click('#quickValve')
   assert ev("sim.valveOpen===0")
   if ev("sim.pressure>25"):
    ev("simAction('commission')");assert ev("sim.commissioned"),"hot disassembly lost pressure"
   for _ in range(5):
    if ev("sim.pressure<=25"):break
    p.click('#quickValve');p.click('#quickValve')
   assert ev("sim.pressure<=25")
   ev("simAction('commission')")
   assert ev("!sim.commissioned&&!simRefs.gaugeGroup&&!simRefs.valveWheel")
   ev("simAction('commission')")
   p.click('#opExample');p.click('#operatorAssign')
   assert ev("worker.enabled&&!!worker.body&&catalog93.length===11")
   ev("sim.running=true")
   p.wait_for_timeout(650)
   assert ev("worker.clock>0")
   p.screenshot(path=str(Path(tmp)/'r93-worker.png'))
   ev("sim.running=false")
   p.click('#service')
   assert ev("worker.wax>0")
   p.click('#operator')
   # Start the safety trial on a cold empty station; do not rely on an unfinished demo batch toggling twice.
   ev("sim.running=false;sim.progress=0;sim.pressure=0;sim.barrelFill=sim.trayCrystals=sim.rackHerbs=sim.pressStage=0;if(!sim.commissioned)simAction('commission')")
   ev("sim.running=true;sim.lastTime=performance.now()-60;simAction('overstoke');simTick(performance.now())")
   assert ev("sim.dangerTime>0&&!sim.exploded"),ev("({running:sim.running,active:sim.commissioned,heat:sim.temp,p:sim.pressure,dt:sim.dangerTime})")
   ev("sim.dangerTime=15.5;simAction('stoke');sim.dangerTime=17;simTick(performance.now()+100)")
   assert ev('sim.exploded&&sim.heavy')
   ev("repairRig()")
 p.click('#edit')
 assert ev("editing&&!!simRefs.gaugeGroup")
 p.click('#stitchBtn')
 assert ev("simFx.children.length===0")
 p.click('#stitchBtn')
 assert ev("simFx.children.length>0")
 p.set_viewport_size({'width':390,'height':844})
 p.click('#sim')
 p.wait_for_timeout(700)
 p.screenshot(path=str(Path(tmp)/'r93-mobile.png'))
 assert ev("document.documentElement.scrollWidth<=innerWidth")
 assert not errors,errors
 print('WORKSHOP_93 PASS')
 b.close()
