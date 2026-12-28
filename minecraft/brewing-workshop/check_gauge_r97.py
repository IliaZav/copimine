"""Offline WebGL and identical native pressure-sprite contract."""
from pathlib import Path
import os,json,shutil
from playwright.sync_api import sync_playwright
here=Path(__file__).resolve().parent
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader'])
 p=b.new_page(viewport={'width':1000,'height':660});errs=[];p.on('pageerror',lambda e:errs.append(str(e)))
 p.route('http://**/*',lambda route:route.abort());p.route('https://**/*',lambda route:route.abort())
 p.goto((here/'CopiMine.html').as_uri());p.wait_for_selector('#loading',state='hidden',timeout=65000);p.click('#sim')
 p.evaluate("()=>{loadPreset(1);sim.commissioned=true;simRebuild();}")
 p.wait_for_function("pxTex.pressureAtlas?.image?.width===256")
 ret=p.evaluate("""()=>{const t=simRefs.needle.material.map;const result=[];
 for(const value of [0,30,70]){setWorkshopDial(t,value);result.push([t.userData.pressureFrame,t.offset.x,t.offset.y]);}
 const outputs=[sim.barrelFill,sim.trayCrystals,sim.rackHerbs,sim.pressStage];return{nativeAtlas:t.image.width===256&&t.image.height===256,frame:result,outputs,solid:simRefs.needle.material.depthWrite&& !simRefs.needle.material.transparent};}""")
 assert ret['nativeAtlas'] and ret['solid'] and [x[0] for x in ret['frame']]==[0,19,44] and ret['outputs']==[0,0,0,0] and not errs,(ret,errs)
 tray=p.evaluate("""()=>{return [['heavy_weighted_pressure_plate',0,'bottom',false],['heavy_weighted_pressure_plate',5,'bottom',false],['smooth_quartz_slab',0,'bottom',false],['quartz_slab',0,'top',false],['iron_trapdoor',0,'bottom',false],['iron_trapdoor',0,'top',false]].map(([t,power,half,open])=>Math.round((workshopTraySeat({t,power,half,open,x:0,y:0,z:0}).y+.499)*32));}""")
 assert tray==[2,1,16,32,6,32],tray
 print('WORKSHOP_R97_TRAY_PASS plate_free/pressed,slab_low/high,trapdoor_low/high, surface in 1/32:',tray)
 print('WORKSHOP_R97_GAUGE_PASS',json.dumps(ret));b.close()
