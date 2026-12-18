/* Compare the real 49504 client runtime to the restored public pages using the
   same anonymous fixture. No HTTP request leaves the loopback browser context.
   COPIMINE_PUBLIC_BASELINE is the baseline tree's frontend directory. */
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const require=createRequire(import.meta.url);
const {chromium}=require(process.env.COPIMINE_PLAYWRIGHT||'playwright');
const candidate=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../frontend');
const baseline=process.env.COPIMINE_PUBLIC_BASELINE;
const media=process.env.COPIMINE_ASSET_ROOT||baseline;
const out=process.env.COPIMINE_EVIDENCE||path.resolve('tmp-public-restore-evidence');
assert.ok(baseline,'Set COPIMINE_PUBLIC_BASELINE to the verified original 49504 frontend');
await mkdir(out,{recursive:true});
const sha=b=>createHash('sha256').update(b).digest('hex');
const originalAssets={
 'index.html':'4efe00623fc295b047cdb588a71d11d0e41608661493c0f417177436a32f508f',
 'assets/js/app-bundle.js':'ef8c3952406349085afbe4db0c774864437f6430f39140da934f2485df17ed1e',
 'assets/js/copimine-react.v1.js':'fe1c4364c59d8dbfef5f7f53492e1a694fa7a1a4a832a4be0cc981fe7949f30f'
};
for(const [file,hash] of Object.entries(originalAssets))assert.equal(sha(await readFile(path.join(baseline,file))),hash,`Use exact old runtime for ${file}`);
const inline=html=>[...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(([,s])=>"'sha256-"+createHash('sha256').update(s).digest('base64')+"'");
const pins=inline(await readFile(path.join(baseline,'index.html'),'utf8'));
assert.equal(pins.length,4);
assert.deepEqual(inline(await readFile(path.join(candidate,'index.html'),'utf8')),pins);
const csp="default-src 'self'; script-src 'self' "+pins.join(' ')+"; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; frame-src 'self'; media-src 'self'; worker-src 'self' blob:; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";
const cfg={headline:'CopiMine —\nMinecraft-сервер.',serverIp:'copimine.ru',gameVersion:'26.4',topupPacks:[100,300],cmRate:1};
const product={id:'return_stone',name:'Камень возвращения',description:'Возвращает к точке возрождения.',category:'Инструменты',price:40,currency:'AR',enabled:true,visibility:'public',image:'assets/custom/return_stone.png',limit:3,maxQuantity:1,sourceType:'AR_SHOP'};
const gallery=['Спавн','Горы','Дом у реки'].map((title,i)=>({id:'photo-'+i,title,position:i+1,published:true,src:'assets/photos/copimine-'+['spawn-day','mountain','riverside-house'][i]+'.webp',alt:title}));
const state={config:cfg,gallery,catalog:[product],players:[],orders:[],faq:[{id:'one',question:'С чего начать?',answer:'Подключись к серверу.',published:true}]};
const api=url=>{
 if(url==='/api/v7/bootstrap')return {user:null,csrf:'test-csrf',workspace:{catalog:[product],players:[]},maintenance:{enabled:false}};
 if(url==='/api/v6/session')return {user:null,csrf:'test-csrf'};
 if(url==='/api/v6/state')return state;
 if(url==='/api/v6/game/status')return {online:true,ready:true,players:2,maxPlayers:20,version:'26.4'};
 if(url==='/api/v7/catalog')return {catalog:[product],items:[product]};
 if(url==='/api/v6/skins/presets')return {presets:[]};
 if(url.includes('map'))return {dimensions:[],available:false};
 return {};
};
const contentType={'.html':'text/html;charset=utf-8','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.json':'application/json','.webmanifest':'application/manifest+json','.png':'image/png','.avif':'image/avif','.jpg':'image/jpeg','.webp':'image/webp','.woff2':'font/woff2'};
const failures=[];
async function launch(root) {
 const server=createServer(async(req,res)=>{
  try{
   const url=new URL(req.url,'http://127.0.0.1');
   const headers={'cache-control':'no-store','content-security-policy':csp};
   if(url.pathname.startsWith('/api/')) {
    if(req.method!=='GET')return res.writeHead(405,headers).end();
    return res.writeHead(200,{...headers,'content-type':'application/json'}).end(JSON.stringify(api(url.pathname)));
   }
   const name=url.pathname==='/'?'index.html':url.pathname.slice(1);
   if(name.split('/').includes('..')||!/^[a-zA-Z0-9._/-]+$/.test(name))return res.writeHead(404,headers).end();
   const roots=root===candidate?[root,media]:[root,media,candidate];
   for(const base of roots) {
    const bytes=await readFile(path.join(base,name)).catch(()=>null);
    if(bytes)return res.writeHead(200,{...headers,'content-type':contentType[path.extname(name)]||'application/octet-stream'}).end(bytes);
   }
   res.writeHead(404,headers).end();
  }catch(e){failures.push(String(e));res.writeHead(500).end();}
 });
 await new Promise(ok=>server.listen(0,'127.0.0.1',ok));
 return {server,origin:'http://127.0.0.1:'+server.address().port};
}
const old=await launch(baseline), restored=await launch(candidate);
const browser=await chromium.launch({executablePath:process.env.COPIMINE_CHROMIUM||undefined,headless:true,args:['--disable-dev-shm-usage']});
const measured={};
try{
 for(const [which,{origin}] of Object.entries({original:old,restored})) {
  measured[which]={};
  for(const [width,height] of [[1440,940],[390,844],[320,720]]) {
   const context=await browser.newContext({viewport:{width,height},reducedMotion:'reduce',permissions:['clipboard-read','clipboard-write']});
   context.setDefaultTimeout(15000);
   await context.route('**/*',r=>new URL(r.request().url()).origin===origin?r.continue():r.abort());
   const page=await context.newPage();
   page.on('pageerror',e=>failures.push(String(e)));
   page.on('response',r=>{if(r.status()>=400&&['script','stylesheet'].includes(r.request().resourceType()))failures.push(r.status()+' '+r.url());});
   await page.goto(origin+'/',{waitUntil:'domcontentloaded'});
   const hero=page.locator('.cm-react-hero');
   await hero.getByRole('heading',{name:/CopiMine/}).waitFor();
   await page.getByRole('button',{name:'Только необходимые'}).click({timeout:3000}).catch(()=>{});
   await page.locator('.cm72-hero-photo[data-active=true]').evaluate(async img=>{await img.decode();});
   assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth)<=width+1,`${which} horizontal overflow at ${width}px`);
   assert.equal(await page.locator('meta[name=color-scheme]').getAttribute('content'),'dark');
   measured[which][width]=await page.evaluate(()=>{
    const rect=sel=>{const e=document.querySelector(sel),r=e.getBoundingClientRect();return [r.x,r.y,r.width,r.height].map(n=>Math.round(n*10)/10);};
    return {header:rect('#persistent-header'),hero:rect('.cm-react-hero'),title:rect('.cm-react-hero-title'),address:rect('.cm-react-hero .cm72-address'),background:getComputedStyle(document.body).backgroundColor};
   });
   await page.screenshot({path:path.join(out,`${which}-home-${width}.png`),animations:'disabled'});
   const carousel=page.getByRole('region',{name:'Скриншоты CopiMine'});
   await carousel.scrollIntoViewIfNeeded();
   if(width!==320)await page.screenshot({path:path.join(out,`${which}-gallery-${width}.png`),animations:'disabled'});
   if(which==='restored'){
    assert.equal(await page.locator('link[href*=world-workbook]').count(),0);
    const copy=hero.getByRole('button',{name:'Скопировать адрес сервера copimine.ru'});
    await copy.click();
    assert.equal(await page.evaluate(()=>navigator.clipboard.readText()),'copimine.ru');
    const active=carousel.locator('button[aria-current=true]');
    const initial=await active.getAttribute('data-index');
    await carousel.focus();await page.keyboard.press('ArrowRight');
    await page.waitForFunction(before=>document.querySelector('.cm-react-carousel-slide[aria-current=true]')?.getAttribute('data-index')!==before,initial);
    const title=await active.locator('strong').innerText();
    await active.focus();await page.keyboard.press('Enter');
    const lightbox=page.getByRole('dialog',{name:'Просмотр скриншота: '+title,exact:true});
    await lightbox.waitFor();await page.keyboard.press('Escape');await lightbox.waitFor({state:'hidden'});
    assert.ok(await active.evaluate(node=>document.activeElement===node),'lightbox returns focus to picture');
    const play=hero.getByRole('link',{name:'Начать играть'});
    await play.click();await page.getByRole('heading',{name:'Как зайти на CopiMine'}).waitFor();
    assert.equal(await page.getByRole('link',{name:'Скачать актуальную сборку ZIP'}).getAttribute('href'),'/downloads/copimine-mods.zip');
    assert.equal(await page.getByRole('link',{name:'Версии и контрольная сумма'}).getAttribute('href'),'/downloads/copimine-mods.manifest.json');
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth)<=width+1);
    if(width!==320)await page.screenshot({path:path.join(out,`install-${width}.png`),animations:'disabled'});
   }
   await context.close();
  }
 }
 for(const width of [1440,390,320]){
  const a=measured.original[width],b=measured.restored[width];
  assert.equal(a.background,b.background,`original background for ${width}px`);
  for(const part of ['header','hero','title','address'])assert.ok(a[part].every((n,i)=>Math.abs(n-b[part][i])<1.6),`${part} changed at ${width}px: ${a[part]} / ${b[part]}`);
 }
 assert.deepEqual(failures,[]);
 await writeFile(path.join(out,'comparison.json'),JSON.stringify(measured,null,2)+'\n');
 console.log('PASS: exact 49504 -> restored public shell/hero geometry at 1440/390/320; original dark background, clipboard, keyboard coverflow/focus, downloads and manifest links. Synthetic loopback only.');
}finally{
 await browser.close();await Promise.all([old.server,restored.server].map(s=>new Promise(ok=>s.close(ok))));
}
