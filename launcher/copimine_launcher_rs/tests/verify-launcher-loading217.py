"""Headless fixture uses actual launcher HTML/CSS and its loading markup; never starts the actual launcher/client."""
from pathlib import Path
import re, json
from playwright.sync_api import sync_playwright
import argparse
ap=argparse.ArgumentParser()
ap.add_argument("--ui-root",type=Path,default=Path(__file__).resolve().parents[1]/"ui")
ap.add_argument("--out",type=Path,required=True)
ap.add_argument("--browser",default=r"C:\Program Files\Google\Chrome\Application\chrome.exe")
args=ap.parse_args();ROOT=args.out.resolve();ROOT.mkdir(parents=True,exist_ok=True);UI=args.ui_root.resolve(strict=True)
text=(UI/"index.html").read_text(encoding="utf-8")
text=re.sub(r"<script\b[^>]*>.*?</script>", "",text,flags=re.S|re.I)
text=text.replace("<head>", "<head><base href='"+UI.as_uri()+"/'>",1)
fixture=ROOT/"launcher-loading-fixture217.html";fixture.write_text(text,encoding="utf-8")
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=args.browser,headless=True,args=["--no-first-run","--disable-background-networking"])
 for viewport in ({"width":1200,"height":800},{"width":800,"height":570}):
  p=browser.new_page(viewport=viewport,device_scale_factor=1)
  p.route("**/*",lambda route:route.continue_() if route.request.url.startswith(("file:","data:")) else route.abort())
  p.goto(fixture.as_uri(),wait_until="load")
  p.evaluate("""() => {
      document.getElementById('cm-splash')?.remove();
      document.querySelectorAll('.ov').forEach(e => e.classList.add('hidden'));
      document.getElementById('ov-library').classList.remove('hidden');
      const list=document.getElementById('lib-list');
      list.innerHTML='<div class="lib-loading" role="status" aria-live="polite"><img src="assets/artist/loading_emblem.webp" alt=""><span>Загрузка из каталога Modrinth…</span></div>';
      document.getElementById('lib-status').textContent='';
    }""")
  p.wait_for_timeout(150)
  data=p.evaluate("""() => {
    const rect=(q)=>document.querySelector(q).getBoundingClientRect();
    const l=rect('#lib-list'), o=rect('.lib-loading'), t=rect('.lib-loading span'),im=rect('.lib-loading img');
    const plus=(r)=>({x:r.x,y:r.y,w:r.width,h:r.height,cx:r.x+r.width/2,cy:r.y+r.height/2});
    const cs=getComputedStyle(document.querySelector('.lib-loading span'));
    return {list:plus(l),group:plus(o),text:plus(t),image:plus(im),align:cs.textAlign,footer:document.querySelector('#lib-status').textContent,flow:getComputedStyle(document.querySelector('#lib-list')).display}
  }""")
  print("VIEWPORT",viewport,"LAYOUT",json.dumps(data,ensure_ascii=False))
  assert data["align"]=="center" and not data["footer"] and data["flow"]=="flex"
  assert data["list"]["w"]>300 and data["list"]["h"]>100
  assert abs(data["list"]["cx"]-data["text"]["cx"])<1.5
  assert abs(data["list"]["cx"]-data["image"]["cx"])<1.5
  assert abs(data["list"]["cy"]-data["group"]["cy"])<1.5
  p.locator('#ov-library').screenshot(path=str(ROOT/("launcher217-catalog-loading-"+str(viewport["width"])+".png")),animations="disabled")
  p.evaluate("() => document.querySelector('#lib-list').innerHTML='<div class=lib-card>one</div><div class=lib-card>two</div>'")
  assert p.evaluate("() => getComputedStyle(document.querySelector('#lib-list')).display")=="grid"
  p.close()
 browser.close()
print("LAYOUT_PASS actual CSS and result-grid restoration; mock UI, no local client opened")
