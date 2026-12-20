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
""" + src[src.index("function fileBase64"):src.index("function MapArtPage(")] + src[src.index("function MapArtPage("):src.index("\n}\n",src.index("function MapArtPage("))+3]+src[src.index("const staffRights"):src.index("function LegacyPage")]+"""
const photo={id:"test",title:"Озеро",cols:3,rows:2,status:"PENDING"};
const html='<div class="v71-admin-shell"><aside class="admin-sidebar"><nav class="v71-admin-nav"><section class="v71-nav-group folded"><button>Контент</button><div><a href="#admin/mapart"><span>Картины</span></a><a href="#admin/shop">Лавка</a></div></section></nav></aside><div data-mapart-admin></div></div>';
window.CM={me:()=>({role:"admin"})};
window.decisions=[]; window.uploads=[];
window.approve=()=>{photo.status="APPROVED";photo.tiles=Array.from({length:6},(_,i)=>"map"+i)};
window.CM6={can:()=>true,request:async(path,options)=>{
 if(path==="/mapart/image"){window.uploads.push(options.body);return {id:"new"}}
 if(path.startsWith("/mapart/gallery"))return {photos:window.decisions.length?[]:[photo],more:false,stats:{waiting:1,samples:1,median_s:56}};
 if(path==="/mapart/review/test"){window.decisions.push(options.body);return {ok:true}}
 throw Error(path)
}};
createRoot(document.getElementById("panel")).render(location.hash==="#editor"?<MapArtPage/>:<AccountWorkspace model={{revision:1,html,tab:"mapart"}} admin/>)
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
  # Exercise the picker with the real production bridge selector. This must
  # stay usable even if an old page script disables unsupported uploads.
  page=browser.new_page(viewport={"width":width,"height":920})
  page.route("**/*",route)
  page.set_default_timeout(4000)
  page.on("pageerror",lambda e: errors.append(str(e)))
  page.goto("http://test.local/#editor")
  page.add_script_tag(path=str(dest))
  picker=page.get_by_role("button",name="Выбрать фото")
  picker.wait_for()
  bridge=(root/"assets/js/bridge-v6.js").read_text("utf8")
  guard=next(line for line in bridge.splitlines() if line.startswith("document.querySelectorAll('input[type=file]:not("))
  page.evaluate("()=>{"+guard.split(";}if(page===")[0]+";}")
  image=root/"assets/minecraft/block/stone_bricks.png"
  with page.expect_file_chooser() as chooser:
   picker.click()
  chooser.value.set_files(image)
  expect(page.locator(".photo-tiles button")).to_have_count(6)
  page.get_by_text("Убрать",exact=True).click()
  def transfer(event,content,mime):
   page.evaluate("""([event,data,type])=>{
    const dt=new DataTransfer()
    dt.items.add(new File([new Uint8Array(data)],"Тест.png",{type}))
    const target=document.querySelector(".studio-canvas")
    target.dispatchEvent(event==="paste"?new ClipboardEvent("paste",{clipboardData:dt,bubbles:true}):
      new DragEvent("drop",{dataTransfer:dt,bubbles:true,cancelable:true}))
   }""",[event,list(content),mime])
  transfer("drop",b"not an image","text/plain")
  page.get_by_role("alert").wait_for()
  transfer("drop",image.read_bytes(),"image/png")
  page.locator(".photo-tiles").wait_for()
  page.get_by_text("Убрать",exact=True).click()
  transfer("paste",image.read_bytes(),"image/png")
  page.locator(".photo-tiles").wait_for()
  page.get_by_text("4 × 3",exact=True).click()
  expect(page.locator(".cost-total strong")).to_have_text("12")
  for select in page.locator(".studio-size select").all():select.select_option("16")
  expect(page.locator(".cost-total strong")).to_have_text("256")
  expect(page.locator(".print-cost")).to_contain_text("4 шт.")
  page.get_by_text("4 × 3",exact=True).click()
  title=page.get_by_placeholder("Например, Дом у озера")
  title.fill("Тест<>")
  expect(page.get_by_text("Отправить на проверку",exact=True)).to_be_disabled()
  expect(title).to_have_attribute("aria-invalid","true")
  title.fill("Тест")
  before=page.url
  page.locator(".photo-tiles button").last.click()
  page.mouse.move(0,0)
  assert page.url==before
  page.get_by_text("Тест · Р3 К4",exact=True).wait_for()
  assert page.evaluate("window.uploads.length")==0
  page.get_by_text("Отправить на проверку",exact=True).click()
  page.get_by_text("Работа отправлена на проверку.").wait_for()
  expect(page.locator(".work-name")).to_have_text("Тест")
  expect(page.locator(".review-info")).to_contain_text("30 секунд")
  uploads=page.evaluate("window.uploads")
  assert len(uploads)==1
  import base64
  assert uploads[0]==dict(width=4,height=3,name="Тест",image=base64.b64encode(image.read_bytes()).decode())
  expect(page.locator(".review-info")).to_contain_text("56 сек.")
  page.locator(".photo-album button").first.click()
  page.evaluate("()=>{window.approve();document.dispatchEvent(new Event('visibilitychange'))}")
  page.get_by_text("Показать команду", exact=True).wait_for()
  page.locator(".photo-tiles button").last.click()
  expect(page.locator(".tile-callout strong")).to_have_text("Озеро · Р2 К3")
  expect(page.get_by_label("Команда печати")).to_have_count(0)
  page.get_by_text("Показать команду",exact=True).click()
  expect(page.get_by_label("Команда печати")).to_have_value("/cmphoto test")
  page.locator(".photo-tiles button").first.click()
  expect(page.get_by_label("Команда печати")).to_have_value("/cmphoto test")
  assert page.url==before
  assert not errors,errors
  page.close()
  print("PASS upload guard, picker, drop, clipboard, tile names and explicit submission",width)
 browser.close()
