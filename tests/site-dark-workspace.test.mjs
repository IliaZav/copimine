/* Chromium flow test. All identities and currency are synthetic, local only.
   Run from the repository with COPIMINE_PLAYWRIGHT resolving to playwright.
   Optional COPIMINE_ASSET_ROOT points to a copy of the exact baseline media. */
import assert from 'node:assert/strict';
import {readFile,mkdir} from 'node:fs/promises';
import {createServer} from 'node:http';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {createRequire} from 'node:module';
import {fileURLToPath} from 'node:url';
const require=createRequire(import.meta.url);
const {chromium}=require(process.env.COPIMINE_PLAYWRIGHT||'playwright');
const root=process.env.COPIMINE_RUNTIME_ROOT||path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../frontend');
const media=process.env.COPIMINE_ASSET_ROOT||root;
const canonical=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../frontend');
const evidence=process.env.COPIMINE_EVIDENCE||path.resolve('tmp-site-evidence');
const onePng=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAYAAACqaXHeAAAAK0lEQVR4nO3BAQ0AAADCoPdPbQ8HFAAAAAAAAAAAAAAAAAAAAADwbgBAAAFFZHWSAAAAAElFTkSuQmCC','base64');
const skinPng=process.env.COPIMINE_FIXTURE_SKIN?await readFile(process.env.COPIMINE_FIXTURE_SKIN):onePng;
await mkdir(evidence,{recursive:true});
const home=await readFile(path.join(root,'index.html'),'utf8');
const hashes=[...home.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(([,s])=>"'sha256-"+createHash('sha256').update(s).digest('base64')+"'");
assert.equal(hashes.length,4,'keep exactly the production inline script list');
const csp="default-src 'self'; script-src 'self' "+hashes.join(' ')+"; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; frame-src 'self'; media-src 'self'; worker-src 'self' blob:; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";
const product={id:'return_stone',name:'Камень возвращения',description:'Возвращает к точке возрождения.',category:'Инструменты',price:40,currency:'AR',enabled:true,visibility:'public',image:'assets/custom/return_stone.png',limit:3,maxQuantity:1,sourceType:'AR_SHOP'};
const principal=(name,role='player')=>({id:'cpm-test-'+name.toLowerCase(),name,username:name,display_name:name,displayName:name,role,enabled:true,minecraftName:name,minecraftUuid:'fake-'+name,gameLinkVerified:true,permissions:role==='owner'?['players.view','settings.manage','accounts.manage','release.manage']:[]});
const player=principal('Builder'),other=principal('Friend'),admin=principal('Operator','owner');
const oldTransfer={id:'tx-old',at:Date.now()-50*86400000,amount:6,note:'Фонари прошлой осенью',fromName:other.name,toName:player.name,incoming:true};
let AR=500, orders=[],transferred=[oldTransfer],skin=null,pinSet=false,unavailable=false,inventoryReads=0,transferCalls=0,expectedKey='',storedTransfer=null;
const inputs=[];
const fixture=(url,method,body,user)=>{
 const denied=(code,message,status=403)=>[status,{error:{code,message}}];
 if(url==='/api/v7/bootstrap')return [200,{user,csrf:'test-csrf',workspace:{catalog:[product],players:user?[user,other]:[]},maintenance:{enabled:false}}];
 if(url==='/api/v6/session')return [200,{user,csrf:'test-csrf'}];
 if(url==='/api/v7/login'||url==='/api/v6/auth/login'){
  const name=body.username||body.name;
  if(body.password!=='synthetic-only-123')return denied('invalid_credentials','Неверный логин или пароль.',401);
  return [200,{user:name===admin.name?admin:player,csrf:'test-csrf'},'user='+name+'; Path=/; HttpOnly; SameSite=Lax'];
 }
 if(url==='/api/v6/state')return [200,{catalog:[product],players:user?[user,other,{id:'unlinked',name:'Unlinked',gameLinkVerified:false,role:'player'}]:[],config:{serverIp:'copimine.ru'},gallery:[{id:'spot',src:'assets/photos/copimine-spawn-day.webp',position:1,published:true,title:'Спавн',alt:'Скриншот спавна'}],orders:[],faq:[{id:'start',question:'С чего начать?',answer:'Подключись к серверу.',published:true}]}];
 if(url==='/api/v6/game/status')return [200,{online:true,ready:true,players:2,maxPlayers:20,version:'26.4'}];
 if(url==='/api/v6/skins/presets')return [200,{presets:[{id:'alex',name:'Алекс',slim:true,texture:'/assets/skins/alex.png',avatar:'/assets/skins/alex-head.png'}]}];
 if(/^\/api\/v6\/skin\//.test(url))return [200,skinPng];
 if(url==='/api/v7/catalog')return [200,{catalog:[product],items:[product]}];
 if(url==='/api/v6/account/skin'){
  if(!user)return denied('unauthenticated','Войди',401);
  if(method==='POST'){
   assert.ok(body.preset==='alex'||(typeof body.image==='string'&&Buffer.from(body.image,'base64').length>0));
   skin={texture:'/api/v6/skin/builder/texture?v='+Date.now(),avatar:'/api/v6/skin/builder/avatar',slim:body.preset==='alex'||body.slim===true,source:'upload'};
  }
  if(method==='DELETE')skin=null;
  return [200,{linked:true,skin,gameSync:{available:true,intervalSeconds:5}}];
 }
 if(url==='/api/v7/bank/pin'){
  if(!user)return denied('unauthenticated','Войди',401);
  if(method==='POST'){assert.match(body.pin,/^\d{4,8}$/);pinSet=true;}
  return [200,{minecraft:true,pin:pinSet}];
 }
 if(url==='/api/v7/economy'){
  if(!user)return denied('unauthenticated','Войди',401);
  if(unavailable)return denied('backend_unavailable','Игровой сервер недоступен.',503);
  return [200,{balance:AR,currency:'AR',feePercent:0,recipients:[{id:other.id,name:other.name}],transfers:transferred,notifications:[],unread:0}];
 }
 if(url==='/api/v7/transfer'){
  assert.equal(body.to,other.id);assert.equal(body.pin,'3715');assert.equal(body.amount,7);assert.equal(body.note,'Факелы');
  transferCalls++;
  assert.match(body.key,/^[A-Za-z0-9._:-]+$/);
  if(storedTransfer){
   assert.equal(body.key,expectedKey,'Retry must retain its first transaction idempotency key');
   return [200,{transfer:storedTransfer}];
  }
  expectedKey=body.key;
  AR-=body.amount;
  const row={...body,id:'tx-outgoing-1',at:Date.now(),fromName:player.name,toName:other.name,incoming:false};delete row.pin;
  storedTransfer=row;
  transferred=[oldTransfer,{id:'tx-incoming-1',at:Date.now()+1000,amount:2,note:'Свежий приход',fromName:other.name,toName:player.name,incoming:true},row];
  return denied('temporary','Банк не смог вернуть квитанцию.',503);
 }
 if(url==='/api/v7/shop/orders')return user?[200,{balance:AR,walletStatus:'ACTIVE',orders}]:denied('unauthenticated','Войди',401);
 if(url==='/api/v7/shop/ar/checkout'){
  assert.equal(body.pin,'3715');assert.equal(body.expectedTotal,40);assert.ok(body.idempotencyKey);
  AR-=40;orders=[{itemId:product.id,total:40,status:'COMMITTED',deliveryStatus:'PENDING_DELIVERY',claimable:true,at:Date.now()}];
  return [200,{ok:true,message:'Готово к выдаче'}];
 }
 if(url==='/api/v6/admin/actions'||url==='/api/v6/admin/health'){
  if(user?.role!=='owner')return denied('forbidden','Нет доступа');
  if(url.endsWith('/actions'))return [200,{actions:[{id:'heal',scope:'player',available:true}],inventoryView:true,inventoryMutation:false}];
  return [200,{website:'ok',database:'postgresql',game:{platform:'Fabric',build:'fixture',online:true,ready:true,players:2,bank:true,map:false,linkReady:true,gameSkinSync:true,inventoryView:true,event:{active:true,wave:7,phase:'BOSS'}}}];
 }
 if(url==='/api/v6/admin/releases'){
  if(user?.role!=='owner')return denied('forbidden','Нет доступа');
  return [200,{installed:{platform:'Fabric',minecraft:'26.4',build:'fixture',verifiedByGame:true,plugins:[]},staging:[],releases:[],canDeploy:false,reason:'Сайт не устанавливает сборки Fabric.'}];
 }
 if(/^\/api\/v6\/admin\/players\/[^/]+\/inventory$/.test(url)){
  if(user?.role!=='owner')return denied('forbidden','Нет доступа');
  inventoryReads++;
  return [200,{ok:true,snapshot:{name:other.name,readOnly:true,updatedAt:Date.now(),inventory:[{slot:0,itemId:'minecraft:torch',name:'Факел',count:3}],equipment:[{slot:'head',itemId:'minecraft:iron_helmet',name:'Шлем',count:1}],ender:[]}}];
 }
 if(url.includes('notification'))return [200,{notifications:[],unread:0}];
 if(url.includes('map'))return [200,{dimensions:[],available:false}];
 return [200,{}];
};
const mime={'.html':'text/html;charset=utf-8','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.json':'application/json','.webmanifest':'application/manifest+json','.png':'image/png','.avif':'image/avif','.jpg':'image/jpeg','.webp':'image/webp','.woff2':'font/woff2'};
const server=createServer(async(req,res)=>{
 try{
  const pathname=new URL(req.url,'http://127.0.0.1').pathname;
  if(pathname.startsWith('/api/')){
   const who=(req.headers.cookie||'').match(/(?:^|; )user=([A-Za-z]+)/)?.[1];
   const actor=who===admin.name?admin:who===player.name?player:null;
   const body=[];for await(const chunk of req)body.push(chunk);
   const payload=body.length?JSON.parse(Buffer.concat(body)):{};
   inputs.push([req.method,pathname]);
   const [status,value,cookie]=fixture(pathname,req.method,payload,actor);
   res.writeHead(status,{'content-type':Buffer.isBuffer(value)?'image/png':'application/json','cache-control':'no-store',...(cookie?{'set-cookie':cookie}:{})});
   return res.end(Buffer.isBuffer(value)?value:JSON.stringify(value));
  }
  let file=pathname.replace(/^\//,'');
  if(!file||['auth','shop','account','cart','map','admin','donate','settings'].includes(file))file='index.html';
  if(!/^[a-zA-Z0-9._/-]+$/.test(file)||file.split('/').includes('..'))return res.writeHead(404).end();
  let bytes=null;
  for(const candidate of [path.join(root,file),path.join(canonical,file),path.join(media,file)]){
   bytes=await readFile(candidate).catch(()=>null);if(bytes)break;
  }
  if(!bytes&&file.endsWith('.avif'))bytes=await readFile(path.join(media,'assets/photos/copimine-spawn-day-1440.avif')).catch(()=>null);
  if(!bytes&&file.startsWith('assets/skins/')&&file.endsWith('.png'))bytes=skinPng;
  if(!bytes&&['assets/img/world.webp','assets/photos/copimine-night.webp'].includes(file))bytes=await readFile(path.join(media,'assets/photos/copimine-spawn-day.webp')).catch(()=>null);
  if(!bytes)return res.writeHead(404).end();
  res.writeHead(200,{'content-type':mime[path.extname(file)]||'application/octet-stream','content-security-policy':csp,'cache-control':'no-store'});res.end(bytes);
 }catch(e){console.error(e);res.writeHead(500).end();}
});
await new Promise(ok=>server.listen(0,'127.0.0.1',ok));
const port=server.address().port, origin='http://127.0.0.1:'+port;
const browser=await chromium.launch({executablePath:process.env.COPIMINE_CHROMIUM||undefined,headless:true,args:['--disable-dev-shm-usage']});
const errors=[];
const context=async(width,height)=>{const c=await browser.newContext({viewport:{width,height},reducedMotion:'reduce'});c.setDefaultTimeout(18000);await c.route('**/*',r=>new URL(r.request().url()).origin===origin?r.continue():r.abort());return c;};
const open=async(c,route)=>{const p=await c.newPage();p.on('pageerror',e=>errors.push(e.stack||String(e)));p.on('response',r=>{if(r.status()>=400&&['script','stylesheet'].includes(r.request().resourceType()))errors.push(r.status()+' '+r.url());});await p.goto(origin+route,{waitUntil:'domcontentloaded'});return p;};
const snap=async(p,id)=>{await p.screenshot({path:path.join(evidence,id+'.png'),animations:'disabled'});};
const noOverflow=async p=>{const width=await p.evaluate(()=>document.documentElement.scrollWidth);assert.ok(width<=p.viewportSize().width+1,`horizontal overflow: ${width} vs ${p.viewportSize().width}`);};
const skinFits=async(p)=>{
 const cover=p.locator('.cm-player-desk');
 await cover.locator('.cm72-cube:not(.cm72-overlay)').last().waitFor({state:'attached'});
 assert.ok(await cover.evaluate(node=>{
  const box=node.getBoundingClientRect();const cubes=[...node.querySelectorAll('.cm72-cube:not(.cm72-overlay)')].map(part=>part.getBoundingClientRect());
  return cubes.length===6&&cubes.every(cube=>cube.top>=box.top+2&&cube.bottom<=box.bottom-8);
 }),`the whole skin should fit in the player desk at ${p.viewportSize().width}px`);
 const coverScene=cover.locator('.v71-cover-scene');await coverScene.evaluate(img=>img.decode());
};
const readable=async(locator,pseudo=null)=>{
 const ratio=await locator.evaluate((node,pseudo)=>{
  const rgb=color=>[...color.matchAll(/[\d.]+/g)].map(m=>Number(m[0]));
  const lum=rgb=>rgb.slice(0,3).map(n=>n/255).map(n=>n<=.04045?n/12.92:((n+.055)/1.055)**2.4).reduce((t,n,i)=>t+n*[.2126,.7152,.0722][i],0);
  let bg=[255,255,255];
  const layers=[];
  for(let parent=node;parent;parent=parent.parentElement)layers.unshift(rgb(getComputedStyle(parent).backgroundColor));
  for(const color of layers)if(color.length>=3){const a=color[3]??1;bg=bg.map((n,i)=>n*(1-a)+color[i]*a);}
  const style=getComputedStyle(node,pseudo);
  const fg=rgb(style.color);const alpha=(fg[3]??1)*Number(style.opacity);
  const effective=bg.map((n,i)=>n*(1-alpha)+fg[i]*alpha);
  const values=[lum(bg),lum(effective)].sort((a,b)=>a-b);
  return (values[1]+.05)/(values[0]+.05);
 },pseudo);
 assert.ok(ratio>=4.5,`text contrast below 4.5:1 (${ratio.toFixed(2)}:1) for ${locator}`);
};
async function login(c,who){
 const p=await open(c,'/#auth/login');
 await p.getByRole('heading',{name:'Вход в CopiMine'}).waitFor();
 await p.getByLabel('Логин сайта',{exact:true}).fill(who);
 await p.locator('input[name=password]').fill('synthetic-only-123');
 await p.locator('button[type=submit]').filter({hasText:'Войти'}).click();
 await p.waitForURL(/#account/);
 await p.locator('.v71-account-cover').waitFor();
 return p;
}
try{
 const guest=await context(1440,940);
 const first=await open(guest,'/');
 await first.locator('.cm-react-hero h1').waitFor();
 assert.equal(await first.evaluate(()=>getComputedStyle(document.documentElement).colorScheme),'dark');
 await first.getByRole('button',{name:'Только необходимые'}).click({timeout:3000}).catch(()=>{});
 await noOverflow(first);await snap(first,'home-desktop');
 await first.getByRole('link',{name:'Начать играть',exact:true}).first().click();await first.getByRole('heading',{name:'Как зайти на CopiMine'}).waitFor();
 assert.equal(await first.getByRole('link',{name:'Скачать актуальную сборку ZIP'}).getAttribute('href'),'/downloads/copimine-mods.zip');
 await noOverflow(first);await snap(first,'install');
 const phone=await context(390,844);
 const mobile=await open(phone,'/');
 await mobile.locator('.cm-react-hero h1').waitFor();await noOverflow(mobile);
 await mobile.getByRole('button',{name:'Только необходимые'}).click({timeout:3000}).catch(()=>{});
 await snap(mobile,'home-phone');
 await mobile.goto(origin+'/#auth/login');await mobile.getByRole('heading',{name:'Вход в CopiMine'}).waitFor();
 await noOverflow(mobile);await readable(mobile.getByLabel('Логин сайта',{exact:true}),'::placeholder');await snap(mobile,'login-phone');
 const small=await context(320,700),narrow=await open(small,'/');
 await narrow.locator('.cm-react-hero h1').waitFor();await noOverflow(narrow);
 await narrow.goto(origin+'/#auth/login');await narrow.getByRole('heading',{name:'Вход в CopiMine'}).waitFor();await noOverflow(narrow);
 const p=await login(guest,player.name);
 await p.getByRole('heading',{name:'Выдача в игре',exact:true}).waitFor();
 await p.getByText('Сейчас нечего забирать.',{exact:true}).waitFor();
 await readable(p.locator('.cm-player-account>span').first());await skinFits(p);await snap(p,'cabinet');
 await guest.grantPermissions(['clipboard-read','clipboard-write'],{origin});
 await p.getByRole('button',{name:'Скопировать ник',exact:true}).first().click();
 await p.waitForFunction(()=>navigator.clipboard.readText().then(s=>s==='Builder'));
 await p.goto(origin+'/#account/bank');
 await p.getByText('500 АР',{exact:true}).waitFor();await readable(p.locator('.bank-acc-lbl').first());await snap(p,'bank');
 const pMobile=await login(phone,player.name); await skinFits(pMobile);await noOverflow(pMobile);await snap(pMobile,'cabinet-phone');
 const pNarrow=await login(small,player.name);await skinFits(pNarrow);await noOverflow(pNarrow);
 await pMobile.goto(origin+'/#account/bank');
 await pMobile.getByText('500 АР',{exact:true}).waitFor();await noOverflow(pMobile);await snap(pMobile,'bank-phone');
 await p.getByRole('button',{name:'PIN банка'}).click();
 await p.locator('input[name=pin]').fill('3715');await p.locator('input[name=again]').fill('3715');
 await p.getByRole('button',{name:'Сохранить PIN'}).click();
 await p.waitForFunction(()=>!document.querySelector('dialog[open]'));assert.ok(pinSet);
 await p.goto(origin+'/#account/bank?tab=transfer');
 const picker=p.getByRole('button',{name:'Выбери игрока'});
 await picker.focus();await picker.press('ArrowDown');
 await p.getByLabel('Найти игрока').fill('ник-которого-нет');
 await p.getByText('По этому нику никого нет.').waitFor();
 await p.keyboard.press('Escape');
 assert.equal(await picker.evaluate(el=>document.activeElement===el),true);
 await picker.press('ArrowDown');
 assert.equal(await p.getByText('Unlinked',{exact:true}).count(),0);
 await p.getByLabel('Найти игрока').fill('Friend');
 await p.getByLabel('Найти игрока').press('Enter');
 await p.getByRole('button',{name:'Получатель: Friend'}).waitFor();
 await p.locator('#v71-transfer-amount').fill('7');await p.locator('#v71-transfer-note').fill('Факелы');
 await p.getByRole('button',{name:'Продолжить'}).click();
 await p.locator('#production-bank-pin').fill('3715');
 await p.locator('[data-action=v71-send]').click();
 await p.getByRole('alert').getByText('Банк не смог вернуть квитанцию.').waitFor();
 assert.equal(AR,493);
 await p.getByRole('button',{name:'Назад',exact:true}).click();
 await p.getByRole('button',{name:'Продолжить'}).click();
 await p.locator('#production-bank-pin').fill('3715');
 await p.locator('[data-action=v71-send]').click();
 await p.getByRole('heading',{name:'Перевод выполнен'}).waitFor();
 assert.equal(AR,493);assert.equal(transferCalls,2);
 await p.goto(origin+'/#account/bank?tab=history');
 await p.getByRole('button',{name:'Фонари прошлой осенью',exact:true}).waitFor();
 await p.locator('#cm-history-period').selectOption('week');
 assert.equal(await p.getByRole('button',{name:'Фонари прошлой осенью',exact:true}).count(),0);
 await p.getByLabel('Поиск по истории').fill('Факелы');
 await p.getByRole('button',{name:'Факелы',exact:true}).waitFor();
 assert.equal(await p.getByRole('button',{name:'Свежий приход',exact:true}).count(),0);
 const downloadEvent=p.waitForEvent('download');
 await p.getByRole('button',{name:'Скачать выборку'}).click();
 const saved=JSON.parse(await readFile(await (await downloadEvent).path(),'utf8'));
 assert.equal(saved.currency,'AR');assert.deepEqual(saved.transfers.map(row=>row.id),['tx-outgoing-1']);
 await p.getByRole('button',{name:'Факелы',exact:true}).click();
 await p.getByText('tx-outgoing-1').waitFor();
 await p.getByRole('button',{name:'Скопировать номер',exact:true}).click();
 await p.waitForFunction(()=>navigator.clipboard.readText().then(s=>s==='tx-outgoing-1'));
 await snap(p,'transfer-receipt');
 await p.keyboard.press('Escape');
 await p.getByRole('button',{name:'Сбросить',exact:true}).click();
 await p.getByRole('button',{name:'Фонари прошлой осенью',exact:true}).waitFor();
 await snap(p,'bank-history');
 await p.goto(origin+'/#shop');
 await p.locator('.cm-shop-ledger').waitFor();await p.locator('img[src="/assets/craft/return_stone.png"]').first().waitFor();
 await readable(p.getByRole('heading',{name:'Магазин',exact:true}));await readable(p.getByRole('button',{name:'Камень возвращения',exact:true}));
 await readable(p.locator('#shop-search'),'::placeholder');await readable(p.locator('#currency-nav .active'));
 await snap(p,'shop');
 await p.locator('[data-action=add-cart][data-id=return_stone]').first().click();
 await p.goto(origin+'/#cart');
 await p.locator('[data-action=checkout]').click();
 await p.getByLabel('PIN игрового банка').fill('3715');
 await p.locator('form[data-form=production-checkout] button[type=submit]').click();
 await p.getByRole('heading',{name:'Покупки за АР'}).waitFor();
 await p.getByText('Забрать в Minecraft',{exact:true}).waitFor();assert.equal(AR,453);
 await readable(p.locator('.cm-order-panel thead th').first());await snap(p,'pickup');
 await p.goto(origin+'/#account');
 await p.locator('.cm-player-pickup-count').getByText('1',{exact:true}).waitFor();
 const pickupNotice=p.locator('.cm-player-pickup');
 assert.match(await pickupNotice.innerText(),/прилавок лавки → «Выдача»/);
 assert.equal(await pickupNotice.getByRole('button',{name:'Копировать /cmshop',exact:true}).count(),0);
 await pickupNotice.getByRole('link',{name:'Открыть заказы',exact:true}).waitFor();
 await snap(p,'cabinet-pickup');
 await p.goto(origin+'/#settings/profile?section=skin');
 await p.getByRole('heading',{name:'Скин Minecraft'}).waitFor();
 await p.locator('input[name=texture]').setInputFiles({name:'fixture.png',mimeType:'image/png',buffer:skinPng});
 await p.getByRole('button',{name:'Сохранить скин'}).click();
 await p.getByText(/Свой скин сохранён/).waitFor();assert.ok(skin);
 await p.locator('#cm72-skin-settings summary').press('Enter');await p.getByRole('button',{name:'Алекс',exact:true}).click();
 await p.waitForFunction(()=>document.querySelector('#cm72-skin-settings select')?.value==='slim');
 assert.equal(skin.slim,true);await p.locator('#cm72-skin-settings').evaluate(node=>node.scrollIntoView({block:'start',behavior:'instant'}));
 assert.ok(await p.getByRole('heading',{name:'Скин Minecraft'}).evaluate(node=>node.getBoundingClientRect().top>=85),'skin title must clear the sticky header');await readable(p.getByText('Файл PNG',{exact:true}));await snap(p,'skin');
 await p.getByRole('button',{name:'Вернуть стандартный'}).click();await p.getByText(/Используется стандартный скин/).waitFor();assert.equal(skin,null);
 await p.goto(origin+'/#admin');await p.getByText('Страница недоступна').waitFor();assert.equal(await p.locator('.cm-admin-integrations').count(),0);
 const adminc=await context(1440,940), staff=await login(adminc,admin.name);
 await staff.goto(origin+'/#admin');
 await staff.getByRole('heading',{name:'Интеграции Fabric'}).waitFor();
 const consent=staff.locator('#v6-cookie-banner');await consent.waitFor();
 await readable(consent.getByRole('heading'));await readable(consent.locator('p').first());
 await staff.waitForFunction(()=>Boolean(document.getElementById('rd-admin-css')?.sheet));
 await readable(staff.locator('#cm73-search-input'),'::placeholder');await snap(staff,'admin-consent');
 await staff.getByRole('button',{name:'Только необходимые'}).click();await snap(staff,'admin');
 await staff.goto(origin+'/#admin/releases');await staff.getByRole('heading',{name:'Сборка Fabric'}).waitFor();
 assert.equal(await staff.locator('[data-action=production-release-new],[data-action=production-release-apply]').count(),0);
 await snap(staff,'release');
 const snapshotCount=inventoryReads;
 await staff.goto(origin+'/#admin/players?player='+other.id+'&sub=profile');
 await staff.locator('[data-action=production-inventory-refresh]').first().click();
 await staff.getByRole('button',{name:/Факел, 3 шт/}).first().waitFor();
 await staff.getByRole('button',{name:/Шлем, 1 шт/}).first().waitFor();
 assert.ok(inventoryReads>snapshotCount);
 assert.equal(await staff.getByRole('button',{name:'Изъять предметы'}).count(),0);
 unavailable=true;
 await p.goto(origin+'/#account/bank');await p.getByRole('button',{name:'Обновить баланс'}).click();await p.getByRole('heading',{name:'Игровой банк недоступен'}).waitFor();
 assert.equal(await p.locator('.bank-acc-sum').count(),0);
 assert.deepEqual(errors,[]);
 console.log('PASS: original dark shell and responsive account, keyboard recipient, 4.5:1 tested contrast, PIN, same-key retry without second debit, complete available history, filtered receipt export/copy, AR pickup shortcut, PNG/preset/reset, protected read-only admin, outage without fake balance. Synthetic data only.');
}catch(e){console.error('UI errors:',errors);console.error('requests:',inputs.slice(-35));for(const c of browser.contexts())for(const p of c.pages())await p.locator('body').innerText({timeout:3000}).then(s=>console.error('View:',s.slice(0,800))).catch(()=>{});throw e;}
finally{await browser.close();await new Promise(ok=>server.close(ok));}
