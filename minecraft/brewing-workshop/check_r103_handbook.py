"""Offline Chromium smoke test. Does not read the user's browser profile or contact external sites."""
from pathlib import Path
import os,shutil
from playwright.sync_api import sync_playwright
ROOT=Path(__file__).resolve().parent
with sync_playwright() as pw:
 b=pw.chromium.launch(headless=True,executable_path=os.getenv('CHROMIUM_BIN') or shutil.which('chromium'),args=['--disable-background-networking','--enable-unsafe-swiftshader','--use-angle=swiftshader'])
 p=b.new_page(viewport={'width':1366,'height':768});errors=[];remote=[]
 p.on('pageerror',lambda e: errors.append(str(e)));p.on('request',lambda r: remote.append(r.url) if r.url.startswith(('http:','https:')) else None)
 p.goto((ROOT/"CopiMine.html").as_uri());p.wait_for_selector('#loading',state='hidden',timeout=65000);p.locator('#readBook').click();p.wait_for_selector('dialog[open] #bookText p')
 page=p.locator('#bookText').inner_text();assert '25' in page and 'тройнике' in page and 'СБП' in page and 'без' in page;assert len(p.locator('#bookText h3').all())>=5
 p.keyboard.press('Escape');assert not p.locator('#mechanicsHelp').is_visible()
 assert p.evaluate("Object.keys(DB.brewRecipes).length")>=11
 assert p.evaluate("!steps.join(' ').includes('девять котлов') && !String(diagnostics).includes('до 9 котлов')")
 assert not errors,errors;assert not remote,remote
 print("WORKSHOP_R103_PASS offline=true modal=open/escape entries="+str(len(page.splitlines()))+" profiles="+str(p.evaluate('Object.keys(DB.brewRecipes).length'))+" JS="+str(errors))
 b.close()
