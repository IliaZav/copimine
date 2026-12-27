from playwright.sync_api import sync_playwright
from pathlib import Path
import json
with sync_playwright() as pw:
 b=pw.chromium.launch(channel='chrome',headless=True,args=['--enable-unsafe-swiftshader','--disable-background-networking'])
 errors=[]; extern=[]
 p=b.new_page(viewport={'width':1366,'height':768},device_scale_factor=1)
 p.set_default_timeout(35000)
 p.on('pageerror',lambda e: errors.append(str(e)))
 p.on('request',lambda r:extern.append(r.url[:70]) if r.url.startswith("http") else None)
 def visit():
    p.goto(Path('CopiMine.html').resolve().as_uri());p.wait_for_selector('#loading',state='hidden')
 visit()
 ev=p.evaluate
 click=p.click
 def stageClick(x,y,z,**kw):
    p.wait_for_timeout(120)
    x1,y1=ev('project(V(%s,%s,%s))'%(x,y,z))
    r=p.locator('#world').bounding_box()
    p.mouse.click(r["x"]+x1,r["y"]+y1,**kw)
 assert ev("blocks.length===97&&objects.size===97&&document.querySelectorAll('.pin').length===6")
 for i in [1,2,3,0]:
    click('#choose');click('[data-preset="%d"]'%i)
    assert ev('diagnostics()')==[]
    assert ev("blocks.filter(b=>b.t==='water_cauldron').length")==[3,1,9,5][i]
    click('#start')
    for s in range(1,7):
        assert ev("step")==s
        click("#blockMode")
        assert ev("tracer.visible&&cursor===1")
        if ev("sequence().length>1"):
            click("#blockNext");assert ev("cursor")==2;click("#blockPrev")
        click("#blockMode")
        assert ev("objects.size===blocks.filter(b=>b.s<=step).length")
        click('#next')
    assert ev('completed&&step===0')
 print("GUIDE PASS presets=4 steps=24 individual=true")
 click('.pin[data-step="5"]');assert ev('step===5')
 click('#overview');click('#matsTab');click('.item[data-type="barrel"]')
 assert ev('highlight==="barrel"')
 click('#stepsTab')
 click('#levels');p.locator('#cut').fill('1');assert ev('Array.from(world.values()).every(b=>b.y<=1)')
 click('#explode');assert ev('spread')
 click('#top');assert ev('pitch>1.5')
 click('#home');click('#in');assert ev('zoom>1')
 click('#pct')
 click('#screen');assert ev('document.body.classList.contains("wide")')
 p.keyboard.press('Escape');click('#edit')
 p.fill('#search','медный');click('.palette button[data-t="copper_block"]')
 stageClick(3,.5,2)
 assert ev("blocks.length===98&&blocks.some(b=>b.x===3&&b.z===2&&b.y===1&&b.t==='copper_block')"),ev('blocks.at(-1)')
 click('#undo');assert ev('blocks.length===97')
 click('#redo');assert ev('blocks.length===98')
 click('#turn');stageClick(3,1.49,.86)
 assert ev('blocks.some(b=>b.t==="barrel"&&b.r===1)')
 click('#erase');stageClick(3,1.49,2)
 assert ev("blocks.length===97")
 click('#undo');assert ev('blocks.length===98')
 click('#diagnostics');click('#close')
 click('#note');p.fill('#noteText','Второй рычаг <img src=oops>');click('#confirm')
 click('#guide');click('.row[data-step="4"]')
 assert p.locator('.note').inner_text()=='Второй рычаг <img src=oops>' and p.locator('.note img').count()==0
 click('#edit')
 with p.expect_download() as dl:click('#save')
 obj=json.loads(dl.value.path().read_text(encoding="utf-8"))
 assert len(obj['blocks'])==98 and obj['notes'][3].startswith('Второй рычаг')
 visit();assert ev('blocks.length===98')
 click('#edit');click('#empty');click('#confirm');assert ev('blocks.length===0')
 p.set_input_files('#file',dl.value.path())
 p.wait_for_function('blocks.length===98')
 p.set_input_files('#file',{"name":"bad.json","mimeType":"application/json","buffer":b'{"kind":22,"blocks":[]}'})
 p.wait_for_timeout(100)
 assert ev('blocks.length===98 && notes[3].length>5')
 print("EDITOR PASS add rotate remove undo redo localStorage download import invalidFile")
 for w,h in [(1920,1080),(1280,720),(1024,768),(820,1180),(390,844),(360,700)]:
    p.set_viewport_size({"width":w,"height":h});p.wait_for_timeout(130)
    assert ev("document.documentElement.scrollWidth<=innerWidth"),w
    click('#guide')
    p.wait_for_timeout(90)
    assert ev('document.documentElement.scrollWidth<=innerWidth'),w
 assert not errors,errors
 assert not extern,extern
 print("LAYOUT PASS sizes=6 errors=0 externalRequests=0")
 b.close()
