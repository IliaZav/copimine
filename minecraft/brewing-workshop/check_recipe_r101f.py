"""Offline DOM + game catalog physical accountancy. This tests the Workshop, not Minecraft."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json,shutil,os
here=Path(__file__).resolve().parent
def piece(x,y,z,t):return dict(x=x,y=y,z=z,t=t,r=0,s=1)
small=[piece(0,0,0,'campfire'),piece(0,1,0,'water_cauldron'),piece(1,1,0,'lightning_rod'),piece(2,1,0,'lightning_rod')]
cap=json.loads((here/'brew-recipes.json').read_text())
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.environ.get('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader','--use-angle=swiftshader','--no-sandbox'])
 p=b.new_page(viewport={'width':1180,'height':750});errs=[];p.on('pageerror',lambda e:errs.append(str(e)));p.route('http://**/*',lambda route:route.abort());p.route('https://**/*',lambda route:route.abort())
 p.goto((here/'CopiMine.html').as_uri());p.wait_for_selector('#loading',state='hidden')
 assert p.evaluate('Object.keys(DB.brewRecipes).length')==11
 # Existing Workshop menu selects product in the actual DOM. No network used for any asset.
 p.evaluate("""cfg=>{simMode=true;blocks.length=0;blocks.push(...cfg);sim.running=false;sim.commissioned=true;sim.progress=0;sim.handRemaining=0;sim.waitingUnits=0;sim.barrelFill=sim.trayCrystals=sim.rackHerbs=sim.pressStage=0;simRebuild();simPanel();}""",small)
 for i,(name,desc) in enumerate(cap.items()):
  p.locator('#simProduct').select_option(str(i));quote=p.locator('#recipeQuote').inner_text();assert str(desc['seconds'])+' с' in quote and str(desc['yield'])+' шт.' in quote and ('Огонь душ' if desc['soul'] else 'Обычный жар') in quote,(name,quote)
 assert p.evaluate("""()=>{sim.recipe=0;sim.product=1;sim.portions=9;sim.handRemaining=3;for(let i=0;i<3;i++)simAction('collect');return [sim.handRemaining,sim.produced]}""")==[0,3]
 result=p.evaluate("""()=>{sim.barrelFill=0;sim.waitingUnits=27;sim.waitingForm=0;let taken=0,peak=0;for(let i=0;i<30;i++){flushPaidReceivers();peak=Math.max(peak,sim.barrelFill);if(sim.barrelFill){sim.barrelFill--;taken++}}return [peak,taken,sim.waitingUnits,sim.barrelFill]}""");assert result==[4,27,0,0],result
 shape=p.evaluate("""()=>{let mk=(x,y,z,t)=>({x,y,z,t,r:0,s:1}),v=[mk(0,0,0,'campfire'),...Array.from({length:10},(_,i)=>mk(i,1,0,'water_cauldron'))];let a=analyzeRig(v);return [a.vats.length,a.limit,a.assembled]}""");assert shape[0]==9 and '9' in shape[1] and not shape[2]
 assert not errs,errs;print('WORKSHOP_R101F_PASS actual DOM: 11 game recipes, full heat/time/yield, direct 3 paid units, multi 27 through four-slot barrel, 10-vat rejection');b.close()
