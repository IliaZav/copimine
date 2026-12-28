"""Offline R100 engineering guide only; never evidence of server deployment or a native Minecraft frame."""
import os,shutil,json
from pathlib import Path
from playwright.sync_api import sync_playwright
here=Path(__file__).resolve().parent
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1020,'height':660});errs=[];page.on('pageerror',lambda e:errs.append(str(e)))
 page.route('http://**/*',lambda r:r.abort());page.route('https://**/*',lambda r:r.abort());page.goto((here/'CopiMine.html').as_uri());page.wait_for_selector('#loading',state='hidden',timeout=65000);page.click('#sim')
 page.evaluate('()=>{loadPreset(1);sim.running=true;sim.commissioned=true;simRebuild();simPanel()}');page.click('#opExample')
 page.select_option('#opInput',index=0);page.select_option('#opOut',index=1);page.click('#operatorAssign')
 field=page.evaluate("""()=>{let a=rigInfo.vats[0];function project(room,fire){sim.room=room;sim.running=fire;sim.fuel=85;sim.pressure=33;sim.temp=115;for(let i=0;i<180;i++)airUpdate(1);return airAt(a.x,a.y,a.z)}sim.airCells.clear();let unvent=project(0,true),distant=airAt(a.x+32,a.y,a.z+32),rate=airWork(unvent),growth=airCrop(unvent),maxFilm=Math.max(...sim.filmByFace.values());let water=project(2,true);let clear=project(2,false);let before=[...sim.filmByFace.values()].reduce((x,y)=>x+y,0);brushFace();let after=[...sim.filmByFace.values()].reduce((x,y)=>x+y,0);return {unvent,water,clear,distant,rate,growth,maxFilm,brushed:before-after,layers:simRefs.stains.length,attached:simRefs.stains.every(m=>blocks.includes(m.userData.block))}}""")
 assert field['unvent']>field['water']*1.7 and field['clear']<.01 and field['distant']<.02 and .549<field['rate']<1 and .379<field['growth']<1 and field['maxFilm']>=5 and field['brushed']>0 and field['attached'],field
 gear=page.evaluate("""()=>{sim.running=false;worker.soot=.80;worker.rust=.4;simPanel();startBrush();let long=worker.brush.millis;brushClock(worker.brush.start+1300);worker.brush=null;let partial=worker.soot;startBrush();let rest=worker.brush.millis;brushClock(worker.brush.start+rest+1);let patina=worker.rust;worker.soot=.1;startBrush();let fast=worker.brush.millis;brushClock(worker.brush.start+fast+1);return {long,rest,partial,fast,zero:worker.soot,patina,label:document.querySelector('#opBrush').textContent}}""")
 assert gear['long']==6600 and gear['fast']==1700 and 0<gear['partial']<.8 and gear['rest']<gear['long'] and gear['zero']==0 and abs(gear['patina']-.4)<.001 and 'топором' in gear['label'],gear
 assert not errs,errs;print('WORKSHOP_R100_PASS',json.dumps({'field':field,'golem':gear},ensure_ascii=False));b.close()
