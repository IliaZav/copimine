/* CopiMine v6: public interaction and shared UI. */
(function(){
'use strict';
const M=CM,V=CMV4,D=CM6Domain,E=M.esc,H=M.handlers,F=M.forms,R=M.renderers,s=()=>M.state;
const X=window.CM6={live:window.CM_SERVER_MODE===true,ready:window.CM_SERVER_MODE!==true,actions:[],uid:(prefix='id')=>prefix+'-'+(crypto.randomUUID?crypto.randomUUID():Date.now().toString(36)+'-'+Math.random().toString(36).slice(2))};
X.canAdmin=()=>!!M.me()&&D.roleLevel(M.me().role)>=10;
X.previewNote=()=>X.live?'':'<div class="notice v6-preview-note">'+icon('monitor')+'Нет связи с игровым сервером: ниже последние полученные данные.</div>';
for(const key of ['sanctions','playerActions','analyticsEvents'])if(!Array.isArray(s()[key]))s()[key]=[];
s().mapSettings||={enabled:true,autoRefresh:true,intervalMinutes:720,minAgeMinutes:0,playerDelayMinutes:5,showPlayers:false};
for(const p of s().players)p.purchaseLimits||=[];
if(!s().v6Ready){if(Array.isArray(window.CM6_CATALOG_SOURCE)){const privateItems=s().catalog.filter(p=>(p.visibility||'public')!=='public');s().catalog=[...M.clone(CM6_CATALOG_SOURCE),...privateItems];}s().v6Ready=true;M.save();}
if(!X.live&&!s().v6EnderExample){const p=s().players.find(p=>p.id==='demo-001');if(p){const items=[{slot:0,id:'minecraft:ender_pearl',qty:16},{slot:1,id:'minecraft:diamond',qty:12},{slot:4,id:'minecraft:elytra',qty:1,durability:.82},{slot:9,id:'minecraft:shulker_box',qty:1},{slot:10,id:'minecraft:totem_of_undying',qty:1},{slot:18,id:'minecraft:golden_apple',qty:8}];const snap=CM5Domain.inventory({player:p.name,at:Date.UTC(2026,9,16,8),items,source:'demo'});snap.id='example-ender-v6';snap.kind='ender';snap.playerId=p.id;(s().playerSnapshots||=[]).push(snap);}s().v6EnderExample=true;M.save();}
const oldHeader=header;
header=function(page){let html=oldHeader(page);if(X.canAdmin())html=html.replace('<div class="header-actions">','<div class="header-actions"><a href="#admin/overview" class="btn ghost v6-admin-entry">'+icon('shield')+'<span>Управление</span></a>');return html;};
dock=function(){return X.live?'':'<div class="demo-dock"><span>'+icon('monitor')+'Просмотр сайта</span><button type="button" data-action="demo-player">Игрок</button><button type="button" data-action="v6-demo-admin">Администратор</button><button class="dock-extra" type="button" data-action="export">Экспорт</button><button type="button" data-action="reset">Сброс</button></div>';};
H['v6-demo-admin']=()=>{if(X.live)return;M.startSession('demo-admin');M.navTo('admin/players?player=demo-001');};
footer=function(){return '<footer class="site-footer"><div>CopiMine <span class="quiet">/ Minecraft-сервер</span></div><div class="links"><a href="#rules">Правила</a><button type="button" data-action="discord">Discord</button><a href="#account/support">Помощь</a><button type="button" data-action="v6-cookies">Cookies</button></div><span>Не связан с Mojang и Microsoft.</span></footer>';};
accountTabs=function(tab){return '<nav class="tabs" aria-label="Личный кабинет">'+[['overview','Профиль и инвентари','user'],['orders','Покупки','bag'],['payments','Донаты','wallet'],['support','Обращения','chat']].map(([id,name,ic])=>'<a href="#account/'+id+'" class="'+(tab===id?'active':'')+'">'+icon(ic)+name+'</a>').join('')+'<a href="#settings/profile" class="push-right">'+icon('settings')+'Настройки</a></nav>';};
M.accountTabs=accountTabs;
function orderGroups(orders){const groups=new Map();for(const o of orders){if(!groups.has(o.id))groups.set(o.id,[]);groups.get(o.id).push(o);}return [...groups.values()];}
const renderOrders=orders=>orderGroups(orders).map(lines=>{const o=lines[0],totals={};for(const row of lines)totals[row.currency]=(totals[row.currency]||0)+Number(row.total||0);return '<div class="list-row">'+CM5.texture(o.item||o.itemId,36)+'<div><strong>'+E(o.name)+(lines.length>1?' <span class="hint">и ещё '+(lines.length-1)+'</span>':o.qty>1?' × '+o.qty:'')+'</strong><small>'+E(o.id)+' · '+M.date(o.at,true)+' · '+Object.entries(totals).map(([c,v])=>M.money(v,c)).join(' + ')+'</small></div>'+M.status(o.orderStatus||o.status)+M.iconBtn('chevron-right','Подробнее о заказе','order-detail','data-id="'+E(o.id)+'"')+'</div>';}).join('');
M.orderRows=renderOrders;orderRows=renderOrders;
H['order-detail']=b=>{
 const owner=M.me(),lines=s().orders.filter(o=>o.id===b.dataset.id&&(X.canAdmin()||o.playerId===owner?.id||o.player===owner?.name));if(!lines.length)return;
 const o=lines[0],totals={},refunds={},overall=o.orderStatus||o.status;
 for(const line of lines){totals[line.currency]=(totals[line.currency]||0)+Number(line.total||0);if(Number(line.refundedAmount)>0)refunds[line.currency]=(refunds[line.currency]||0)+Number(line.refundedAmount);}
 const copy=overall==='delivered'?(X.live?'Игровой сервер подтвердил выдачу предметов.':'Выданный заказ из набора для просмотра.'):overall==='refunded'?'Средства за невыданные предметы возвращены на баланс.':overall==='partially_failed'?'Часть заказа выдана. За подтверждённо невыданные предметы средства возвращены на баланс. Результат каждой позиции указан выше.':overall==='cancelled'?'Заказ отменён.':overall==='failed'?'Выдача требует проверки администратора. Если результат операции неизвестен, возврат выполняется после проверки, чтобы не списать и не выдать предмет повторно.':'Выдача происходит автоматически, когда игрок в сети и в инвентаре достаточно места. Пока подтверждение не получено, заказ остаётся в очереди.';
 const amount=entries=>Object.entries(entries).map(([currency,value])=>M.money(value,currency)).join(' + ');
 M.openModal('Заказ '+E(o.id),lines.map(line=>'<div class="list-row">'+CM5.texture(line.item||line.itemId,40)+'<div><strong>'+E(line.name)+'</strong><small>'+line.qty+' шт. · '+M.money(line.total,line.currency)+'</small>'+(Number(line.refundedQuantity)>0?'<small>Возвращено за '+Number(line.refundedQuantity)+' шт.: '+M.money(line.refundedAmount,line.currency)+'</small>':'')+'</div>'+M.status(line.status)+'</div>').join('')+'<dl class="detail-specs"><div><dt>Получатель</dt><dd>'+E(o.player)+'</dd></div><div><dt>Создан</dt><dd>'+M.date(o.at)+'</dd></div><div><dt>Статус заказа</dt><dd>'+M.status(overall)+'</dd></div><div><dt>Стоимость</dt><dd>'+amount(totals)+'</dd></div>'+(Object.keys(refunds).length?'<div><dt>Возвращено на баланс</dt><dd>'+amount(refunds)+'</dd></div>':'')+'</dl><p class="mt">'+copy+'</p><div class="actions mt">'+M.btn('Вопрос по заказу','order-help','chat','','data-id="'+E(o.id)+'"')+'</div>');
};
H['order-help']=b=>{const owner=M.me(),lines=s().orders.filter(o=>o.id===b.dataset.id&&(X.canAdmin()||o.playerId===owner?.id||o.player===owner?.name));if(!owner)return M.navTo('auth/login');if(!lines.length)return;const o=lines[0];M.openModal('Вопрос по заказу','<form data-form="ticket">'+V.select('Категория','type',['Покупка'],'Покупка')+V.field('Тема','title','Заказ '+o.id,'text','required maxlength="160"')+V.area('Что нужно проверить','body','Заказ: '+o.id+'\nПредметы: '+lines.map(l=>l.name+' × '+l.qty).join(', ')+'\n',4,'required minlength="10" maxlength="3000"')+V.actions('Отправить')+'</form>');};
const oldAccount=R.account;
R.account=tab=>{if(['','overview','profile','inventory'].includes(tab||'')&&M.me()&&X.profile)return '<div class="page-head"><div><h1>Личный кабинет</h1><p>Твой профиль, предметы и история на сервере.</p></div>'+(X.canAdmin()?M.link('Управление','#admin/overview','shield','primary'):'')+'</div>'+accountTabs('overview')+X.profile(M.me(),false);return oldAccount(tab);};
const oldHome=R.home;
R.home=()=>{const cfg=s().mapSettings;return oldHome().replace(/Обновление (?:раз в|каждые) 12 часов/g,E(D.mapInterval(cfg.intervalMinutes,cfg.enabled&&cfg.autoRefresh!==false))).replace(/Участок 1024 × 1024 блока/g,'Полная карта сохранённого мира').replace(/Без позиций игроков/g,cfg.showPlayers?'Позиции игроков включены':'Позиции игроков скрыты').replace(/Публичные ориентиры и территории\. Без позиций игроков[^<]*/g,'Основной мир, Незер и Энд. Масштабируй карту и находи нужные координаты.');};
X.cartControl=id=>{const q=s().cart.find(x=>x.id===id)?.qty||0;let canAdd=true;try{D.validateCart(s().cart.filter(x=>x.id!==id).concat({id,qty:q+1}),s().catalog,M.me(),s().orders);}catch(_){canAdd=false;}return '<span class="v6-cart-control" data-cart-control="'+E(id)+'">'+(q?'<span class="v6-quantity" role="group" aria-label="Количество в корзине"><button type="button" data-action="v6-cart-minus" data-id="'+E(id)+'" aria-label="Уменьшить количество">'+icon('minus')+'</button><output aria-live="polite">'+q+'</output><button type="button" data-action="v6-cart-plus" data-id="'+E(id)+'" aria-label="Увеличить количество" '+(canAdd?'':'disabled title="Достигнут лимит покупки"')+'>'+icon('plus')+'</button></span>':M.btn('В корзину','add-cart','plus','', 'data-id="'+E(id)+'" '+(canAdd?'':'disabled title="Достигнут лимит покупки"')))+'</span>';};
productCard=function(p){return '<article class="product reveal seen"><div class="product-image"><span class="tag">'+E(p.category)+'</span><img src="'+M.artifactArt(p)+'" alt="'+E(p.name)+'" width="86" height="86" loading="lazy" decoding="async">'+M.iconBtn('arrow-up-right','Подробнее: '+E(p.name),'product','data-id="'+E(p.id)+'"')+'</div><div class="product-body"><h3><button type="button" data-action="product" data-id="'+E(p.id)+'">'+E(p.name)+'</button></h3><p>'+E(p.description)+'</p>'+arOfferButton(p)+'<div class="product-bottom"><span class="price">'+Number(p.price).toLocaleString('ru-RU')+' <small>'+E(p.currency)+'</small></span>'+X.cartControl(p.id)+'</div></div></article>';};
M.productCard=productCard;
X.updateCart=()=>{
 const active=document.activeElement,control=active?.closest('[data-cart-control]'),target=active?.dataset.action,keep=control?.dataset.cartControl,focusScope=active?.closest('#modal, .cm-ar-product-dialog')||document;
 document.querySelectorAll('[data-cart-control]').forEach(node=>{const id=node.dataset.cartControl;const t=document.createElement('template');t.innerHTML=X.cartControl(id);node.replaceWith(t.content);});
 const count=s().cart.reduce((n,x)=>n+x.qty,0);document.querySelectorAll('[data-cart-badge],#cart-count').forEach(n=>{n.textContent=count;n.classList.toggle('hidden',count===0);});
 document.querySelector('.header-cart')?.setAttribute('aria-label','Корзина, '+count+' товаров');
 if(keep){const next=[...focusScope.querySelectorAll('[data-cart-control]')].find(n=>n.dataset.cartControl===keep);(next?.querySelector('[data-action="'+target+'"]')||next?.querySelector('button'))?.focus({preventScroll:true});}
};
function setQuantity(id,delta){const row=s().cart.find(x=>x.id===id),qty=(row?.qty||0)+delta,next=s().cart.filter(x=>x.id!==id).map(x=>({...x}));if(qty>0)next.push({id,qty});D.validateCart(next,s().catalog,M.me(),s().orders);s().cart=next;M.save();if(M.UI.page==='cart')M.render();else X.updateCart();if(delta>0)X.track?.('add_to_cart',{itemId:id,quantity:delta});else if(delta<0)X.track?.('cart_remove',{itemId:id,quantity:Math.abs(delta)});}
H['add-cart']=b=>setQuantity(b.dataset.id,1);H['v6-cart-plus']=H['add-cart'];H['v6-cart-minus']=b=>setQuantity(b.dataset.id,-1);
function videoEmbed(url){const safe=String(url||'').trim();const local=/^\/api\/v6\/media\/[a-f0-9]{24}\.(?:mp4|webm)$/.test(safe);if(!local&&!/^https:\/\//i.test(safe))return '';const yt=safe.match(/(?:youtube\.com\/(?:watch\?(?:[^#]*&)?v=|shorts\/|embed\/)|youtu\.be\/)([\w-]{6,})/i);if(yt)return '<iframe class="cm-product-video-frame" src="https://www.youtube.com/embed/'+E(yt[1])+'" title="Видео о товаре" loading="lazy" allow="accelerometer; encrypted-media; gyroscope; picture-in-picture" allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe>';const rt=safe.match(/rutube\.ru\/(?:video|play\/embed)\/([\w-]+)/i);if(rt)return '<iframe class="cm-product-video-frame" src="https://rutube.ru/play/embed/'+E(rt[1])+'/" title="Видео о товаре" loading="lazy" allow="clipboard-write; autoplay; encrypted-media; picture-in-picture" allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe>';if(/\.(mp4|webm)(?:[?#].*)?$/i.test(safe))return '<video class="cm-product-video-frame" src="'+E(safe)+'" controls preload="metadata" playsinline></video>';return '<a class="cm-product-video-link" href="'+E(safe)+'" target="_blank" rel="noopener noreferrer">Смотреть видео</a>';}
H.product=b=>{const p=M.item(b.dataset.id);if(!p||((p.visibility||'public')!=='public'&&!X.canAdmin()))return;X.track?.('product_view',{itemId:p.id});if(M.UI.page==='shop'&&publicArOffer(p)){showArOffer(p);return;}M.openModal(E(p.name),'<div class="product-detail-v6"><img class="v6-detail-item" src="'+M.artifactArt(p)+'" width="112" height="112" alt="'+E(p.name)+'"><p>'+E(p.description)+'</p>'+(p.video?'<div class="cm-product-video">'+videoEmbed(p.video)+'</div>':'')+'<dl class="detail-specs"><div><dt>Категория</dt><dd>'+E(p.category)+'</dd></div><div><dt>Цена</dt><dd>'+M.money(p.price,p.currency)+'</dd></div>'+(p.cooldown?'<div><dt>Перезарядка</dt><dd>'+p.cooldown+' с</dd></div>':'')+(p.ownerBound?'<div><dt>Привязка</dt><dd>К владельцу</dd></div>':'')+'</dl>'+(p.enabled&&(p.visibility||'public')==='public'?X.cartControl(p.id):M.pill('Недоступен для покупки'))+'</div>');};
// The Fabric client links to this catalog, never to checkout. Resolve the ID only
// after server-backed catalog input is ready, and never leak a hidden SKU.
const nativeOfferParam='catalog_item';
let arOfferLinkNotice='';
function arOfferId(id){return typeof id==='string'&&/^[a-z0-9][a-z0-9_-]{0,95}$/.test(id);}
function publicArOffer(p){
 return !!p&&arOfferId(p.id)&&p.currency==='AR'&&p.enabled===true&&(p.visibility||'public')==='public'
   &&Number.isSafeInteger(Number(p.price))&&Number(p.price)>=0;
}
function arOfferButton(p){
 if(M.UI.page!=='shop'||!publicArOffer(p))return '';
 return '<button type="button" class="cm-ar-offer-link" data-cm-ar-opener data-action="product" data-id="'+E(p.id)
  +'" aria-label="Свойства '+E(p.name)+'">Свойства <span aria-hidden="true">›</span></button>';
}
function arOfferUrl(id){
 const url=new URL('/',location.origin);
 url.searchParams.set(nativeOfferParam,id);
 url.hash='shop';
 return url.href;
}
function showArOffer(p){
 const cooldown=Number(p.cooldown), hasCooldown=Number.isFinite(cooldown)&&cooldown>0;
 const artwork=E(M.artifactArt(p));
 const d=document.createElement('dialog');
 const original=document.activeElement;
 d.className='cm-ar-product-dialog';
 d.dataset.offerId=p.id;
 d.setAttribute('aria-labelledby','cm-ar-product-title');
 d.innerHTML='<div class="dialog-head"><h2 id="cm-ar-product-title">'+E(p.name)+'</h2>'
  +'<button type="button" class="icon-btn" aria-label="Закрыть окно" data-cm-ar-close>'+icon('x')+'</button></div><div class="dialog-content">'
  +'<div class="cm-ar-product-layout"><div class="cm-ar-product-art"><img alt="" width="128" height="128" src="'+artwork+'"></div>'
  +'<div class="cm-ar-product-facts"><span class="cm-ar-product-category">'+E(p.category||'Игровой предмет')+'</span>'
  +'<p>'+E(p.description||'Особые свойства показаны в подсказке предмета в игре.')+'</p>'
  +'<dl><div><dt>Цена</dt><dd class="cm-ar-product-price">'+Number(p.price).toLocaleString('ru-RU')+' AR</dd></div>'
  +(hasCooldown?'<div><dt>Перезарядка</dt><dd>'+E(String(cooldown))+' с</dd></div>':'')
  +(p.ownerBound?'<div><dt>Привязка</dt><dd>К владельцу</dd></div>':'')+'</dl></div></div>'
  +(p.video?'<div class="cm-product-video">'+videoEmbed(p.video)+'</div>':'')
  +'<section class="cm-ar-product-pickup" aria-label="Как получить предмет"><strong>Выдача в игре</strong>'
  +'<p>Оплати заказ на сайте. В Minecraft: прилавок лавки → «Выдача».</p><p>Меню не открывается? Обнови сборку CopiMine в Prism Launcher.</p></section>'
  +'<div class="cm-ar-product-actions">'+X.cartControl(p.id)
  +'<button type="button" class="cm-ar-offer-link" data-action="ar-offer-copy" data-id="'+E(p.id)+'">Копировать ссылку</button>'
  +'<span class="cm-ar-offer-status" role="status" aria-live="polite"></span></div></div>';
 d.addEventListener('click',event=>{
  if(event.target.closest('[data-cm-ar-close]')){d.close();return;}
  if(event.target===d){
   const r=d.getBoundingClientRect();
   if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)d.close();
  }
 });
 d.addEventListener('close',()=>{
  d.remove();
  if(M.UI.page!=='shop'||document.querySelector('dialog[open]'))return;
  const opener=original?.isConnected&&original.matches?.('[data-cm-ar-opener]')?original:
   [...document.querySelectorAll('#view [data-cm-ar-opener]')].find(el=>el.dataset.id===p.id);
  if(opener){opener.focus({preventScroll:true});return;}
  const heading=document.querySelector('#view h1');
  if(heading){heading.tabIndex=-1;heading.focus({preventScroll:true});}
 },{once:true});
 document.body.append(d);
 d.showModal();
}
addEventListener('hashchange',()=>{
 if(location.hash.slice(1).split(/[/?]/,1)[0]!=='shop'){
  arOfferLinkNotice='';
  document.querySelector('dialog.cm-ar-product-dialog[open]')?.close();
 }
});
H['ar-offer-copy']=async b=>{
 const d=b.closest('dialog.cm-ar-product-dialog');
 if(!d||!d.open||!publicArOffer(M.item(b.dataset.id)))return;
 const result=d.querySelector('.cm-ar-offer-status'), value=arOfferUrl(b.dataset.id);
 let copied=false;
 try{await navigator.clipboard.writeText(value);copied=true;}catch(_){
  const fallback=document.createElement('textarea');
  fallback.value=value;fallback.readOnly=true;fallback.className='cm-ar-copy-fallback';d.append(fallback);
  try{fallback.select();copied=document.execCommand('copy');}catch(_error){}finally{fallback.remove();}
 }
 if(d.open&&b.isConnected){result.textContent=copied?'Ссылка скопирована.':'Не удалось скопировать ссылку.';}
};
function presentArOfferNotice(){
 if(!arOfferLinkNotice||document.getElementById('cm-offer-link-unavailable'))return;
 const heading=document.querySelector('#view h1');
 if(!heading)return;
 // The original theme rewrites the shop's lead paragraph. Keep this live
 // status outside that paragraph and below the normal heading copy.
 const note=document.createElement('aside');
 note.id='cm-offer-link-unavailable';note.className='cm-ar-offer-unavailable';note.setAttribute('role','status');
 note.textContent=arOfferLinkNotice;
 heading.parentElement?.append(note);
}
V.after.push(page=>{
 if(page!=='shop'||!X.live||!X.ready)return;
 const url=new URL(location.href), id=url.searchParams.get(nativeOfferParam);
 if(id===null){presentArOfferNotice();return;}
 arOfferLinkNotice='';
 url.searchParams.delete(nativeOfferParam);
 history.replaceState(history.state,'',url);
 const offer=arOfferId(id)&&!X.connectionError?M.item(id):null;
 if(publicArOffer(offer)){
  const opener=[...document.querySelectorAll('#view [data-cm-ar-opener]')].find(el=>el.dataset.id===id);
  opener?.focus({preventScroll:true});
  if(document.activeElement!==opener&&!document.activeElement?.closest?.('#view')){
   const heading=document.querySelector('#view h1');
   if(heading){heading.tabIndex=-1;heading.focus({preventScroll:true});}
  }
  H.product({dataset:{id}});
  return;
 }
 arOfferLinkNotice=X.connectionError?'Витрина временно недоступна.':'Этого товара сейчас нет в витрине.';
 presentArOfferNotice();
});
const previewCheckout=H.checkout;
H.checkout=async()=>{if(!M.me())return M.navTo('auth/login');D.validateCart(s().cart,s().catalog,M.me(),s().orders);X.track?.('checkout_start');if(!X.live)return previewCheckout();const signature=JSON.stringify(s().cart);if(X.checkoutSignature!==signature){X.checkoutSignature=signature;X.checkoutKey=X.uid('checkout');}await X.request('/checkout',{method:'POST',body:{items:s().cart.map(x=>({id:x.id,qty:x.qty})),idempotencyKey:X.checkoutKey}});s().cart=[];X.checkoutKey=null;await X.refresh();X.track?.('checkout_completed');M.navTo('account/orders');M.toast('Заказ создан. Статус выдачи появится в покупках.');};
let donationAmount=Number(s().config.topupPacks?.[2]||250),donationMethod='sbp';
function validDonation(){return Number.isSafeInteger(donationAmount)&&donationAmount>=1&&donationAmount<=100000;}
function donationUpdate(){
 document.querySelectorAll('[data-action="donate-pack"]').forEach(b=>{const active=Number(b.dataset.value)===donationAmount;b.classList.toggle('selected',active);b.setAttribute('aria-pressed',String(active));});
 document.querySelectorAll('[data-action="payment-method"]').forEach(b=>{const active=b.dataset.method===donationMethod;b.classList.toggle('selected',active);b.setAttribute('aria-pressed',String(active));});
 const valid=validDonation(),cm=document.getElementById('donate-total-cm'),rub=document.getElementById('donate-total-rub'),method=document.getElementById('donate-method'),input=document.getElementById('donation-amount');
 if(cm)cm.innerHTML=valid?M.money(donationAmount,'CM'):'—';if(rub)rub.innerHTML=valid?M.money(donationAmount*Number(s().config.cmRate||1),'₽'):'—';if(method)method.textContent=donationMethod==='sbp'?'СБП':'Банковская карта';if(input)input.setAttribute('aria-invalid',String(!valid));
 const submit=document.querySelector('[data-form="create-payment"] [type="submit"]');if(submit)submit.disabled=!valid;
}
function payBrand(id){return '<img class="payment-brand payment-brand-'+id+'" src="'+M.asset('assets/img/brands/'+(id==='sbp'?'sbp.webp':'mir.webp'))+'" alt="" aria-hidden="true">';}
R.donate=()=>'<div class="page-head"><div><h1>Донат</h1><p>Пополнение CM для покупок в магазине.</p></div>'+M.link('История донатов','#account/payments','history','ghost')+'</div><div class="donation-layout"><section><div class="donation-intro"><div class="donation-symbol">'+icon('wallet')+'</div><div><h2>Сколько CM добавить?</h2><p>Проверь сумму и получателя перед оплатой.</p></div></div><div class="donation-packs">'+(s().config.topupPacks||[50,100,250,500,1000]).map(n=>'<button type="button" data-action="donate-pack" data-value="'+n+'" class="donation-pack '+(n===donationAmount?'selected':'')+'" aria-pressed="'+(n===donationAmount)+'"><strong>'+n+'</strong><span>CM</span><small>'+M.money(n*s().config.cmRate,'₽')+'</small><span class="v6-pack-check">'+icon('check')+'</span></button>').join('')+'</div><label class="field custom-amount">Другая сумма, CM<input id="donation-amount" type="number" min="1" max="100000" step="1" value="'+donationAmount+'" inputmode="numeric"></label><h3 class="mt">Способ оплаты</h3><div class="payment-methods mt12">'+[['sbp','СБП','Через приложение банка','phone'],['card','Банковская карта','На странице платёжного сервиса','wallet']].map(([id,name,description,ic])=>'<button type="button" data-action="payment-method" data-method="'+id+'" class="'+(donationMethod===id?'selected':'')+'" aria-pressed="'+(donationMethod===id)+'">'+payBrand(id)+'<span><strong>'+name+'</strong><small>'+description+'</small></span><span class="v6-pack-check">'+icon('check')+'</span></button>').join('')+'</div><div class="donation-info"><h3>После оплаты</h3><p>Подтверждённый платёж появится в кабинете. CM поступят на счёт после подтверждения платёжного сервиса.</p><p>AR и CM — отдельные балансы. Пополнение CM не изменяет AR.</p></div></section><aside class="panel donation-summary"><div class="label">Получатель</div><div class="recipient-line">'+icon('user')+'<strong>'+E(M.me()?.name||'Войди в аккаунт')+'</strong></div><dl class="detail-specs"><div><dt>Будет зачислено</dt><dd id="donate-total-cm">'+M.money(donationAmount,'CM')+'</dd></div><div><dt>К оплате</dt><dd id="donate-total-rub">'+M.money(donationAmount*s().config.cmRate,'₽')+'</dd></div><div><dt>Способ</dt><dd id="donate-method">'+(donationMethod==='sbp'?'СБП':'Банковская карта')+'</dd></div></dl>'+(M.me()?'<form data-form="create-payment"><label class="radio-line mb"><input type="checkbox" name="agree" required>Проверил получателя и сумму</label><div class="form-error" role="alert"></div><button type="submit" class="btn primary wide">'+(X.live?'Продолжить':'Проверить оформление')+'</button></form>':M.btn('Войти и продолжить','donate-login','user','primary wide'))+(X.live?'':'<p class="demo-note mt">Просмотр оформления. В этом режиме деньги не списываются.</p>')+'</aside></div>';
H['donate-pack']=b=>{donationAmount=Number(b.dataset.value);const input=document.getElementById('donation-amount');if(input)input.value=donationAmount;donationUpdate();};
H['payment-method']=b=>{donationMethod=b.dataset.method;donationUpdate();};
F['create-payment']=async(f,d)=>{if(!M.me())throw Error('Войди в аккаунт.');if(!validDonation())throw Error('Укажи целую сумму от 1 до 100 000 CM.');if(!d.get('agree'))throw Error('Подтверди сумму и получателя.');X.track?.('donation_start');if(!X.live){M.openModal('Оформление доната','<div class="success-check">'+icon('check')+'</div><h3>Сумма и получатель проверены.</h3><dl class="detail-specs"><div><dt>Аккаунт</dt><dd>'+E(M.me().name)+'</dd></div><div><dt>Пополнение</dt><dd>'+M.money(donationAmount,'CM')+'</dd></div></dl><p>В рабочем режиме здесь открывается защищённая страница оплаты. Сейчас платёж не создан.</p>');return;}const signature=JSON.stringify([M.me().id,donationAmount,donationMethod]);if(X.paymentSignature!==signature){X.paymentSignature=signature;X.paymentKey=X.uid('payment');}const result=await X.request('/payments',{method:'POST',body:{amount:donationAmount,method:donationMethod,idempotencyKey:X.paymentKey}});if(result.checkoutUrl){const url=new URL(result.checkoutUrl);if(url.protocol!=='https:')throw Error('Платёжный сервис вернул некорректный адрес.');location.assign(url.href);}else if(result.id)M.navTo('payment/'+result.id);else throw Error('Не удалось открыть оплату.');};
const CONSENT_KEY='copimine.consent.v2',CONSENT_POLICY='2026-10-27';
function readCookie(name){const match=document.cookie.split('; ').find(row=>row.indexOf(name+'=')===0);if(!match)return '';try{return decodeURIComponent(match.slice(name.length+1));}catch{return '';}}
function writeCookie(name,value,days){document.cookie=name+'='+encodeURIComponent(value)+'; Path=/; Max-Age='+Math.round(days*86400)+'; SameSite=Lax'+(location.protocol==='https:'?'; Secure':'');}
function consentId(){try{const existing=readCookie('cm_consent_id');if(/^[a-z0-9-]{16,80}$/i.test(existing))return existing;const id=crypto.randomUUID?crypto.randomUUID():'c'+Date.now().toString(36)+Math.random().toString(36).slice(2,12);writeCookie('cm_consent_id',id,365);return id;}catch{return 'c'+Date.now().toString(36)+Math.random().toString(36).slice(2,12);}}
function loadConsent(){let value=null;try{const raw=readCookie('cm_consent')||localStorage.getItem(CONSENT_KEY);value=JSON.parse(raw||'null');}catch{value=null;}if(!value||value.version!==2)return null;return{version:2,necessary:true,analytics:value.analytics===true,preferences:value.preferences===true,policyVersion:CONSENT_POLICY,id:value.id||consentId(),at:Number(value.at)||Date.now()};}
X.consent=loadConsent();
function setConsent(analytics,preferences,source){X.consent={version:2,necessary:true,analytics:!!analytics,preferences:!!preferences,policyVersion:CONSENT_POLICY,id:consentId(),at:Date.now()};try{localStorage.setItem(CONSENT_KEY,JSON.stringify(X.consent));writeCookie('cm_consent',JSON.stringify(X.consent),365);if(!analytics){for(const key of ['cm_visitor','copimine.analytics.visitor','copimine.analytics.visitor.v6','copimine.analytics.session','copimine.analytics.session.v6'])try{sessionStorage.removeItem(key);}catch{}document.cookie='cm_visitor=; Path=/; Max-Age=0; SameSite=Lax';if(Array.isArray(M.state.analyticsEvents)){M.state.analyticsEvents=[];M.save();}}}catch{}const visitor=analytics&&typeof X.analyticsVisitor==='function'?X.analyticsVisitor():'';if(X.live&&typeof X.request==='function')X.request('/analytics/consent',{method:'POST',body:{consentId:X.consent.id,analytics:X.consent.analytics,preferences:X.consent.preferences,policyVersion:CONSENT_POLICY,source:source||'banner',visitor}}).catch(()=>{});document.getElementById('v6-cookie-banner')?.remove();document.dispatchEvent(new CustomEvent('cm-consent',{detail:X.consent}));M.closeModal();}
H['v6-cookies-all']=()=>setConsent(true,true,'banner');H['v6-cookies-essential']=()=>setConsent(false,false,'banner');
H['v6-cookies']=()=>M.openModal('Настройки файлов cookie','<div class="v6-cookie-settings"><p>Обязательные cookie нужны для входа, защиты форм и запоминания твоего выбора. Аналитика и настройки интерфейса включаются только с согласия и работают отдельно.</p><form data-form="v6-cookie-settings"><label class="v6-check-row"><input type="checkbox" checked disabled><span><strong>Обязательные</strong><small>Сеанс входа, защита запросов, язык и выбранный вариант cookie.</small></span></label><label class="v6-check-row"><input name="analytics" type="checkbox" '+(X.consent?.analytics?'checked':'')+'><span><strong>Аналитика</strong><small>Обезличенная статистика: страницы, действия в магазине, тип устройства, браузер, язык, размер экрана и источник перехода.</small></span></label><label class="v6-check-row"><input name="preferences" type="checkbox" '+(X.consent?.preferences?'checked':'')+'><span><strong>Настройки интерфейса</strong><small>Тема, анимации, корзина и последние открытые разделы на этом устройстве.</small></span></label><a class="v6-cookie-info" href="#privacy">Политика конфиденциальности и таблица cookie</a><button class="btn primary wide" type="submit">Сохранить выбор</button></form></div>');
F['v6-cookie-settings']=(f,d)=>setConsent(!!d.get('analytics'),!!d.get('preferences'),'settings');
function cookieBanner(){const user=window.CMAccountLink?.state?.()?.user,gate=!!user&&!user.gameLinkVerified,existing=document.getElementById('v6-cookie-banner');if(gate){existing?.remove();return;}if(X.consent||existing)return;const b=document.createElement('section');b.id='v6-cookie-banner';b.className='v6-cookie-banner';b.setAttribute('aria-label','Настройки файлов cookie');b.innerHTML='<img class="v6-cookie-illustration" src="'+M.asset('assets/img/cookie-illustration-204.webp')+'" width="72" height="72" alt="" aria-hidden="true"><div class="v6-cookie-copy"><h2>Файлы cookie</h2><p>Обязательные нужны для входа и защиты аккаунта. С твоего согласия сохраняем обезличенную статистику посещений и настройки интерфейса.</p><a class="v6-cookie-info" href="#privacy">Узнать больше</a><div class="v6-cookie-actions">'+M.btn('Принять всё','v6-cookies-all','','primary small')+M.btn('Только необходимые','v6-cookies-essential','','small')+'</div></div>';document.body.append(b);}
V.after.push((page)=>{cookieBanner();document.querySelectorAll('img').forEach(img=>img.decoding='async');if(page==='donate'){document.getElementById('donation-amount')?.addEventListener('input',e=>{donationAmount=e.target.value===''?NaN:Number(e.target.value);donationUpdate();});donationUpdate();}if(page==='home'&&!window.CM71){const dim=window.CM6_MAP_MANIFEST?.dimensions?.find(x=>x.id==='overworld'),img=document.querySelector('.map-teaser-image img');if(img&&dim){img.src=M.asset(dim.overview);img.alt='Полная карта CopiMine';}const credit=document.querySelector('.map-teaser .image-credit');if(credit)credit.textContent='Сохранённый мир CopiMine';}});
})();
