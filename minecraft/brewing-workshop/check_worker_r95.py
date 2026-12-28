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
 let poses={},proof={};function goal(key,setup,expect){setup();b.job=null;b.idle=0;let start=b.history.length,seen=false,coordinates=[];
 for(let i=0;i<1600;i++){operate(.04);if(b.job&&b.job.type===key&&b.job.at>=b.job.path.length){
   coordinates.push(b.arms[1].rotation.x);if(key==='stir'&&b.paddle.visible||key==='stoke'&&b.flow.visible||key!=='stir'&&key!=='stoke')seen=true;
  }if(b.history.slice(start).includes(key)&&!b.job)break;}
 let spread=coordinates.length?Math.max(...coordinates)-Math.min(...coordinates):0;poses[key]=[+spread.toFixed(3),seen];proof[key]=[expect(),b.history.slice(start),b.tag,b.lastAt&&[b.lastAt.x,b.lastAt.y,b.lastAt.z]];
 if(!b.history.slice(start).includes(key)||!expect()||!seen||spread<.025)throw Error(key+': '+JSON.stringify([poses[key],proof[key]]));}
 sim.fuel=70;sim.pressure=76;sim.valveOpen=0;sim.progress=24;sim.stirs=[false,false,false];sim.trayCrystals=sim.barrelFill=sim.rackHerbs=sim.pressStage=0;
 goal('valve',()=>{},()=>!!sim.valveOpen&&sim.pressure<75);
 goal('stir',()=>{sim.pressure=40;sim.progress=25},()=>sim.stirs[0]);
 goal('stoke',()=>{sim.fuel=12;sim.progress=37;sim.pressure=30},()=>sim.fuel>12);
 loadPreset(3);if(document.querySelector('#modal').open)document.querySelector('#confirm').click();sim.recipe=3;sim.commissioned=true;simRebuild();chooseExamples();{let pressVat=rigInfo.vats[0],stores=chestChoices(pressVat);if(!appoint(pressVat,stores[0],stores[1]||stores[0]))throw Error("new press must be assigned explicitly");}sim.recipe=3;sim.commissioned=true;sim.running=true;sim.progress=39;sim.stirs=[true,false,false];sim.fuel=85;sim.pressure=16;sim.valveOpen=0;sim.pressStage=2;sim.trayCrystals=1;simRebuild();b=worker.body;
 let prior=sim.produced;goal('press',()=>{},()=>sim.produced>prior&&!!b.carry);
 goal('deposit',()=>{},()=>!b.carry);
 return {poses,proof,geometry:b.paddle.children.length>0&&b.cup.children.length>0};}""")
 assert ret['geometry'] and not errs,(ret,errs)
 print('WORKSHOP_WORKER_PASS '+json.dumps(ret,ensure_ascii=False));b.close()
