from playwright.sync_api import sync_playwright
from pathlib import Path
import sys
with sync_playwright() as pw:
 b=pw.chromium.launch(channel='chrome',headless=True,args=['--enable-unsafe-swiftshader','--disable-background-networking'])
 p=b.new_page(viewport={'width':1366,'height':810},device_scale_factor=1)
 p.on('pageerror',lambda e:print('ERR',e))
 p.on('console',lambda msg:print(msg.type,msg.text[:180]) if msg.type in ['error','warning'] else None)
 p.goto(Path('CopiMine.html').resolve().as_uri())
 p.wait_for_timeout(900)
 def snap(name):
    p.wait_for_timeout(350)
    p.screenshot(path=name+'.png')
 exec(sys.argv[1] if len(sys.argv)>1 else 'snap("preview")')
 b.close()
