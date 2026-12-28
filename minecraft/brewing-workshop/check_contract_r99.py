"""Offline Workshop smoke and exact-block identity/gesture tests; no game or network is emulated as live."""
from pathlib import Path
import os,json,shutil
from playwright.sync_api import sync_playwright
here=Path(__file__).resolve().parent
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader'])
 p=b.new_page(viewport={'width':1020,'height':660});errs=[];p.on('pageerror',lambda e:errs.append(str(e)));p.route('http://**/*',lambda r:r.abort());p.route('https://**/*',lambda r:r.abort());p.goto((here/'CopiMine.html').as_uri());p.wait_for_selector('#loading',state='hidden',timeout=65000);p.click('#sim')
 p.evaluate('()=>{loadPreset(1);sim.running=true;sim.commissioned=true;simRebuild();simPanel()}');p.click('#opExample')
 opts=p.locator('#opInput option').all_text_contents();assert len(opts)>=2,opts;p.select_option('#opInput',index=0);p.select_option('#opOut',index=1);p.click('#operatorAssign')
 a=p.evaluate("""()=>{const c=assignedParts();if(!c||!worker.body)throw Error('no real assignment');return {a:at(c.a),i:at(c.i),o:at(c.o),src:worker.body.bin.toArray().join(','),dst:worker.body.outputBin.toArray().join(',')}}""");assert a['i']!=a['o'] and a['src']==a['i'] and a['dst']==a['o'],a
 p.evaluate('()=>{worker.soot=.9;worker.rust=.4;simPanel()}');box=p.locator('#opBrush').bounding_box();p.mouse.move(box['x']+8,box['y']+7);p.mouse.down();p.wait_for_timeout(1450);p.mouse.up()
 early=p.evaluate('()=>[worker.soot,worker.rust]');assert 0<early[0]<.9 and abs(early[1]-.4)<.02,early
 box=p.locator('#opBrush').bounding_box();p.mouse.move(box['x']+8,box['y']+7);p.mouse.down();started=p.evaluate('()=>!!worker.brush');p.wait_for_timeout(6400);p.mouse.up()
 final=p.evaluate('()=>[worker.soot,worker.rust,sim.roomSteam,!!worker.brush]');assert started and final[0]<.006 and abs(final[1]-.4)<.02,(started,final,early)
 assert p.evaluate("""()=>{const a=assignedParts(),old=at(a.i);blocks=blocks.map(b=>at(b)===old?{x:b.x,y:b.y,z:b.z,t:b.t,r:b.r,s:b.s}:b);rigInfo=analyzeRig();return assignedParts()===null&&worker.enabled}""")
 p.evaluate('()=>simPanel()');p.click('#operatorAssign');assert p.evaluate('()=>!!assignedParts()');p.click('#operator');assert p.evaluate('()=>!worker.enabled&&!worker.assignment');assert not errs,errs;print('WORKSHOP_R99_PASS',json.dumps({'stores':a,'partialBrush':early,'replacementRequiresRebind':True,'grimeIndependentOfCopper':True},ensure_ascii=False));b.close()
