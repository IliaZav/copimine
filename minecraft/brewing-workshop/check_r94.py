"""Offline Workshop UI and a voxel-for-voxel parity fixture for tests/BrewLabTrial#r94Capacity."""
from pathlib import Path
import json,shutil,os
from playwright.sync_api import sync_playwright
here=Path(__file__).resolve().parent
def piece(x,y,z,t,r=0):return dict(x=x,y=y,z=z,t=t,r=r,s=1)
small=[piece(0,0,0,'magma_block'),piece(0,1,0,'water_cauldron'),piece(0,1,-1,'copper_block'),piece(0,1,-2,'lever',2),piece(1,1,0,'lightning_rod'),piece(2,1,0,'lightning_rod')]
medium=small+[piece(-1,1,0,'cauldron')]
large=small+[piece(-1,1,0,'water_cauldron')]+[piece(x,1,0,'lightning_rod') for x in range(3,7)]
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader'])
 p=b.new_page(viewport={'width':1180,'height':750})
 failed=[];p.on('pageerror',lambda e:failed.append(str(e)))
 p.set_default_timeout(60000)
 p.route('http://**/*',lambda route:route.abort());p.route('https://**/*',lambda route:route.abort())
 p.goto((here/'CopiMine.html').as_uri());p.wait_for_selector('#loading',state='hidden')
 vals=p.evaluate("""xs=>xs.map(parts=>{const t=analyzeRig(parts);return [t.vats.length,t.wetCapacity,t.pipes.length,+t.cooling.toFixed(3),+t.purity.toFixed(3)]})""",[small,medium,large])
 assert vals==[[1,1,2,.024,.008],[2,1,2,.024,.008],[2,2,6,.072,.024]],vals
 p.click('#sim');p.wait_for_timeout(450)
 for i in range(4):
  result=p.evaluate("""i=>{loadPreset(i);return [rigInfo.vats.length,rigInfo.wetCapacity,!!simRefs.gaugeGroup,!!simRefs.valveWheel,rigInfo.assembled]}""",i)
  assert result[0]>0 and result[1]>0 and result[2:] == [True,True,True],result
 p.evaluate('loadPreset(1)');p.wait_for_timeout(550)
 # Exercise the actual wheel and renderer on a dedicated local guide; not proof of a server-side tick.
 result=p.evaluate("""()=>{sim.running=false;sim.commissioned=true;sim.pressure=71;sim.progress=0;sim.barrelFill=sim.trayCrystals=sim.rackHerbs=sim.pressStage=0;simAction('commission');const hotBlocked=sim.commissioned;sim.pressure=18;simAction('commission');const intact=!sim.commissioned;simAction('commission');return [hotBlocked,intact,sim.commissioned]}""");assert result==[True,True,True],result
 if os.environ.get('COPIMINE_REVIEW_DIR'):
  out=Path(os.environ['COPIMINE_REVIEW_DIR']);out.mkdir(exist_ok=True,parents=True)
  p.screenshot(path=str(out/'CopiMine-R94-Workshop.png'))
 print('WORKSHOP_3D_PASS topology=',json.dumps(vals),'hotTeardownBlocked=',result,'presets=4','pageErrors=',len(failed),flush=True)
 assert not failed,failed
 b.close()
