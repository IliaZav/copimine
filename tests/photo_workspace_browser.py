"""Exercise the actual October workspace components offline with synthetic projects."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
from playwright.sync_api import sync_playwright,expect

root=Path(__file__).resolve().parents[1]/"frontend"
src=(root/"src/app.tsx").read_text("utf8")
bundle="""import React,{useEffect,useLayoutEffect,useRef,useState} from 'react';
import {createRoot} from 'react-dom/client';
import {createPortal} from 'react-dom';
""" + src[src.index("function fileBase64"):src.index("function MapArtPage(")] + src[src.index("function MapArtPage("):src.index("\n}\n",src.index("function MapArtPage("))+3]+src[src.index("function SectionFinder"):src.index("function LegacyPage")]+"""
const photo={id:"test",title:"Озеро",cols:3,rows:2,status:"PENDING"};
const html='<div class="v71-admin-shell"><aside class="admin-sidebar"><nav class="v71-admin-nav"><section class="v71-nav-group folded"><button>Контент</button><div><a href="#admin/mapart"><span>Картины</span></a><a href="#admin/shop">Лавка</a></div></section></nav></aside><div data-mapart-admin></div></div>';
window.CM={me:()=>({role:"admin"})};
window.decisions=[];
window.CM6={can:()=>true,request:async(path,options)=>{
 if(path.startsWith("/mapart/gallery"))return {photos:window.decisions.length?[]:[photo],more:false};
 if(path==="/mapart/review/test"){window.decisions.push(options.body);return {ok:true}}
 throw Error(path)
}};
createRoot(document.getElementById("panel")).render(<AccountWorkspace model={{revision:1,html,tab:"mapart"}} admin/>)
"""
with TemporaryDirectory() as output,sync_playwright() as pw:
 dest=Path(output)/"test.js"
 subprocess.run(["node","-e","require('esbuild').buildSync({stdin:{contents:require('fs').readFileSync(0,'utf8'),loader:'tsx',resolveDir:process.cwd()},bundle:true,outfile:process.argv[1]})",str(dest)],input=bundle.encode(),cwd=root,check=True)
 browser=pw.chromium.launch()
 for width in (375,1280):
  page=browser.new_page(viewport={"width":width,"height":920})
  page.set_default_timeout(3000)
  errors=[]
  page.on("pageerror",lambda e: errors.append(str(e)))
  def route(r):
   if "/view/" in r.request.url or r.request.url.endswith("png"):
    return r.fulfill(path=root/"assets/minecraft/block/stone_bricks.png",content_type="image/png")
   return r.fulfill(body='<meta charset=utf-8><style>*{box-sizing:border-box}'+(root/'assets/mosaics.css').read_text('utf8')+'</style><div id=panel></div>',content_type="text/html")
  page.route("**/*",route)
  page.goto("http://test.local/")
  page.add_script_tag(path=str(dest))
  search=page.get_by_role("searchbox")
  search.fill("фото")
  expect(page.get_by_text("Лавка")).to_be_hidden()
  expect(page.get_by_text("Фотокарты",exact=True)).to_be_visible()
  search.press("Escape")
  page.get_by_text("Разрешить печать").click()
  page.get_by_text("Отмена").click()
  page.get_by_text("Отклонить").click()
  confirm=page.get_by_text("Подтвердить решение")
  expect(confirm).to_be_disabled()
  assert page.evaluate("window.decisions.length")==0
  page.get_by_label("Причина отказа").fill("Тест")
  confirm.click()
  page.get_by_text("Все работы проверены.").wait_for()
  assert page.evaluate("window.decisions")==[{"decision":"DECLINED","reason":"Тест"}]
  assert not errors,errors
  page.close()
  print("PASS section filter, review, cancellation, reason and queue",width)
 browser.close()
