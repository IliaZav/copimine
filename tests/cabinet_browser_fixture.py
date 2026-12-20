from playwright.sync_api import sync_playwright
from pathlib import Path
import subprocess,json
root=Path(__file__).resolve().parents[1]/"frontend"
import tempfile
workspace=tempfile.TemporaryDirectory()
out=Path(workspace.name)
s=(root/"src/app.tsx").read_text("utf8")
s='import React,{useEffect,useState} from "react";import{createRoot}from"react-dom/client";\n'+s[s.index('type Pickup ='):s.index("function MapArtPage(")]+"""
window.CM={item:()=>({name:"Сигнальный колокол"})}
createRoot(document.getElementById("panel")).render(<ServiceLinks admin={location.search==="?admin"}/>)
"""
subprocess.run(['node','-e',"require('esbuild').buildSync({stdin:{contents:require('fs').readFileSync(0,'utf8'),loader:'tsx',resolveDir:process.cwd()},bundle:true,outfile:process.argv[1]})",str(out/'panel.js')],input=s.encode(),cwd=root,check=True)
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True)
 for staff in (False,True):
  for width in (375,1280):
   p=b.new_page(viewport=dict(width=width,height=820))
   errors=[]
   p.on("pageerror",lambda e: errors.append(str(e)))
   def respond(route):
    url=route.request.url
    if '/api/elections' in url:return route.fulfill(json=dict(cycle=2,round=1,turnout=9,president='Test',notice='Тест',label='Президент',candidates=[dict(name='Иван',program='Школа')],mandates=[dict(title='О площади',body='Строим мост',createdAt=23)]))
    if '/api/v7/shop/orders' in url:return route.fulfill(json=dict(balance=151,orders=[dict(id='abc',claimable=True,total=10,itemId='bell')]))
    return route.fulfill(body='<meta charset=utf-8><style>'+ (root/'assets/mosaics.css').read_text('utf8')+'</style><div id=panel></div>',content_type="text/html")
   p.route('**/*',respond)
   p.goto("http://test.local/"+("?admin" if staff else ""))
   p.add_script_tag(path=str(out/'panel.js'))
   p.set_default_timeout(3000)
   if not staff:
    p.get_by_text("Банк и выдача").click()
    p.get_by_text("151 АР").wait_for()
    p.locator("summary").click()
    p.get_by_text("abc").wait_for()
   else:
    assert not p.get_by_text("Банк и выдача").count()
   p.get_by_text("Выборы и законы").click()
   p.get_by_text("О площади").click()
   p.get_by_text("Строим мост").wait_for()
   assert not errors,errors
   assert p.evaluate("document.documentElement.scrollWidth<=innerWidth")
   p.close()
   print("PASS",staff,width)
 b.close()
