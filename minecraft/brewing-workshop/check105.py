from playwright.sync_api import sync_playwright
from pathlib import Path
w=Path(__file__).resolve().parent
(w/'qa').mkdir(exist_ok=True)
with sync_playwright() as pw:
 b=pw.chromium.launch(channel='msedge',headless=True,args=['--enable-unsafe-swiftshader','--disable-background-networking'])
 p=b.new_page(viewport={'width':1420,'height':860})
 errors=[]
 p.on('pageerror',lambda error:errors.append(str(error)[:150]))
 p.set_default_timeout(12000)
 try:
  p.goto((w/'CopiMine.html').as_uri())
  p.wait_for_selector('#loading',state='hidden')
  p.click('#learn')
  p.click('[data-field="2"]')
  print('OUTLETS',p.locator('[data-out]').all_text_contents())
  print('GATES',p.locator('[data-gate]').all_text_contents())
  print('before',p.locator('.field105 [role=status]').inner_text())
  p.wait_for_timeout(340)
  p.screenshot(path=str(w/'qa'/'field105.png'))
  p.click('[data-gate="0"]')
  print('after',p.locator('.field105 [role=status]').inner_text())
  assert 'перекрыт' in p.locator('.field105 [role=status]').inner_text()
  p.click('[data-out="2"]')
  assert 'идёт' in p.locator('.field105 [role=status]').inner_text()
  p.click('[data-gate="1"]')
  assert 'перекрыт' in p.locator('.field105 [role=status]').inner_text()
  for i in [3,4,5,0,1,2]:p.click(f'[data-field="{i}"]')
  p.click('[data-field="5"]')
  p.click('.field105 [data-act="run-golem"]')
  p.wait_for_timeout(900)
  print('worker',p.locator('#sim').get_attribute('class'),p.locator('#notice').inner_text()[:100])
  assert 'selected' in p.locator('#sim').get_attribute('class')
  assert p.evaluate("""() => {
   const {valves}=fieldCircuit(blocks,rigInfo);
   sim.waitingUnits=2;sim.waitingForm=0;sim.barrelFill=0;flushPaidReceivers();
   if(sim.barrelFill!==0||sim.waitingUnits!==2)return false;
   simClickBlock(valves[0].v);flushPaidReceivers();
   return sim.barrelFill===2&&sim.waitingUnits===0;
  }""")
  assert not errors,errors[:2]
  print("WORKSHOP PASS")
 finally:
  print('errors',errors[:2]);b.close()
