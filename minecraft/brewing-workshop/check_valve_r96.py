"""Checks the real Workshop JS decision loop and actual Three.js transforms, without web/network requests."""
from pathlib import Path
import os,json,shutil
from playwright.sync_api import sync_playwright
here=Path(__file__).resolve().parent
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader'])
 p=b.new_page(viewport={'width':1000,'height':660});errs=[];p.on('pageerror',lambda e:errs.append(str(e)))
 p.route('http://**/*',lambda route:route.abort());p.route('https://**/*',lambda route:route.abort())
 p.goto((here/'CopiMine.html').as_uri());p.wait_for_selector('#loading',state='hidden',timeout=65000);p.click('#sim')
 ret=p.evaluate("""()=>{loadPreset(1);sim.running=true;sim.commissioned=true;worker.rust=0;worker.charge=1;simRebuild();chooseExamples();let a=rigInfo.vats[0],choices=chestChoices(a);if(!appoint(a,choices[0],choices[1]||choices[0]))throw Error("explicit appointment failed");let b=worker.body;
 if(!b)throw Error('missing 3-D operator');
 let out={};function check(v,m){if(!v)throw Error(m);}
 sim.fuel=95;sim.running=true;sim.progress=12;sim.pressure=27.9;sim.valveOpen=0;worker.valveNext=0;worker.valveOwned=false;
 check(!valveRequest(true),'too early');sim.pressure=28;check(valveRequest(true),'normal threshold');
 let before=sim.pressure,x=[];for(let i=0;i<900&&!sim.valveOpen;i++){operate(.04);if(b.job?.angle!=null)x.push(b.job.angle);}
 check(sim.valveOpen&&sim.pressure===0&&worker.valveOwned&&Math.max(...x)>3&&Math.min(...x)<.05,'real gate during ordinary batch');
 check(!valveRequest(false),'opened but grace period');for(let i=0;i<600&&sim.valveOpen;i++)operate(.04);check(!sim.valveOpen&&!worker.valveOwned,'regulated close');
 out.normal={before,after:sim.pressure,samples:x.length,angle:[Math.min(...x),Math.max(...x)]};
 simAction('valve');worker.clock+=20;sim.pressure=0;check(!valveRequest(false),'must retain manual open');
 simAction('valve');sim.pressure=69;check(!valveRequest(true),'manual hold');sim.pressure=70;check(valveRequest(true),'emergency override');
 worker.clock+=9;sim.running=false;sim.pressure=17.9;check(!valveRequest(true),'idle early');sim.pressure=18;check(valveRequest(true),'residual vent');
 return {normal:out.normal,manual:true,hold:true,emergency:true,residual:true};}""")
 assert ret['manual'] and ret['residual'] and not errs,(ret,errs)
 print('WORKSHOP_REGULATOR_PASS '+json.dumps(ret,ensure_ascii=False));b.close()
