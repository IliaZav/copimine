from playwright.sync_api import sync_playwright
from pathlib import Path
from urllib.parse import urlparse

root=Path(__file__).resolve().parents[1]/"frontend"
user=dict(username="Admin",display_name="Админ",email_verified=True,id="demo-user",name="Админ",role="owner",gameLinkVerified=True,emailVerified=True,permissions="players.view players.moderate inventory.view inventory.manage tickets.manage catalog.manage content.manage logs.view analytics.read map.view map.manage server.monitor server.manage accounts.manage recovery.manage economy.manage settings.manage release.manage".split())
def serve(route):
 path=urlparse(route.request.url).path.lstrip("/") or "index.html"
 if route.request.method!="GET":return route.abort()
 if path.startswith("api/"):
  data={"ok":True,"user":user,"actions":[],"players":[user],"orders":[],"payments":[],"catalog":[],"ledger":[],"tickets":[],"photos":[],"more":False,"stats":{"waiting":0,"samples":0},"items":[],"roles":[],"records":[],"data":{}}
  data.update(workspace=dict(players=[user],tickets=[],orders=[]),versions={},version="abc",document=dict(items={"test":dict(name="Тест",recipe=[],normal_effects=[],overdose_effects=[])}))
  if path.endswith('/content'): data["data"]={"pages":[],"faq":[],"gallery":[],"navigation":[]}
  return route.fulfill(json=data)
 f=root/path
 if not f.is_file() or root not in f.resolve().parents:return route.abort()
 return route.fulfill(path=f,content_type="text/javascript" if path.endswith((".js",".mjs")) else None)
with sync_playwright() as pw:
 b=pw.chromium.launch()
 p=b.new_page(viewport=dict(width=1380,height=920))
 errors=[]
 p.on('pageerror',lambda e:errors.append(str(e)[:150]))
 p.route('**/*',serve)
 p.goto("https://test.local/#admin/overview",wait_until="domcontentloaded")
 p.wait_for_timeout(900)
 links=p.locator(".v71-admin-nav a[href]").evaluate_all("aa=>aa.map(a=>a.hash)")
 assert len(links)==18 and p.evaluate("CMReview.user?.role")==user["role"] and not errors,errors
 for width in (1380,390):
  p.set_viewport_size(dict(width=width,height=920))
  for url in links:
   p.evaluate("u=>location.hash=u",url)
   section=url.split("/")[1]
   p.locator('[data-admin-section="'+section+'"]').wait_for(state="attached",timeout=4500)
   p.wait_for_timeout(300)
   result=p.evaluate("""()=>{
     const root=document.querySelector('.v71-admin-surface');
     const missing=(selector,key,handlers)=>[...new Set(Array.from(root.querySelectorAll(selector),n=>n.dataset[key]).filter(k=>!handlers[k]))];
     return [root.dataset.adminSection, root.innerText.trim().slice(0,85),missing('[data-action]','action',CM.handlers),missing('[data-form]','form',CM.forms),document.documentElement.scrollWidth>innerWidth]
   }""")
   assert not errors and result[0]==section and result[1] and not any(result[2:]),(width,result,errors)
   assert not any(word in result[1] for word in ("раздел не открылся","Нет доступа","Настройки сайта недоступны","Раздел не открылся")),result
  print("PASS 18 staff sections, controls, page width",width)
 user.update(role="junior_admin",permissions=["players.view","players.moderate","tickets.manage"])
 p.reload(wait_until="domcontentloaded")
 p.wait_for_timeout(850)
 limited=p.locator(".v71-admin-nav a[href]").evaluate_all("aa=>aa.map(a=>a.hash)")
 assert set(limited)=={"#admin/overview","#admin/players","#admin/requests","#admin/moderation"},limited
 p.locator(".staff-denied").wait_for(state="attached",timeout=3500)
 assert not errors,errors
 print("PASS junior admin navigation, restricted direct link")
 b.close()
