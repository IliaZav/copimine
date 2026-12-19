/* Design-review economy transport. Replace /review/economy and /review/transfer
   with the authenticated EconomyCore adapter in Codex. Never post to Minecraft
   from the browser and never promote this demo ledger to a production balance. */
(function(){
'use strict';
const M=CM,A=CM71,Q=CMReview,W=CM5,V=CMV4,E=M.esc,H=M.handlers,F=M.forms,s=()=>M.state;
const historyFilterKey=()=>`copimine.transfer.filter.v1.${M.me()?.id||'guest'}`;
const savedHistoryFilter=()=>{try{return ['all','in','out'].includes(sessionStorage.getItem(historyFilterKey()))?sessionStorage.getItem(historyFilterKey()):'all';}catch{return 'all';}};
let walletOwner='',loading=false,error='',draft={to:'',amount:'',note:''},pending=null,filter=savedHistoryFilter();
let historyPeriod='all',historyQuery='',walletUpdated=0,sending=null;
const pendingKeys=new Map();
const ranges=[['week','7 дней'],['month','30 дней'],['all','Все даты']];
A.walletState=()=>loading?'loading':A.wallet?'ready':error?'error':'loading';
const hasModal=()=>Boolean(document.querySelector('#modal[open]'));
A.wallet=null;
// Уведомления живут отдельно от игрового счёта: они нужны и без привязки Minecraft.
A.notices={items:[],unread:0};
let noticesAt=0, noticesOwner='';
let bankPeriod='week';
let openedOp=null;
const player=id=>s().players.find(p=>p.id===id);
const number=n=>Number(n||0).toLocaleString('ru-RU');
const uid=()=>CM6.uid('transfer');
const feePercent=()=>Q.offline?Number(s().config.transferFeePercent||0):Number(A.wallet?.feePercent||0);
const feeQuote=amount=>CM73Domain.quote(amount,feePercent());
// Intermediate input (minus sign, decimals, pasted text) is not a valid quote.
const previewQuote=amount=>{try{return feeQuote(amount);}catch{return {amount:0,fee:0,total:0,percent:feePercent(),invalid:true};}};
// A zero fee is deliberately absent from the interface, not shown as a badge or row.
const feeRows=(amount,fee,percent)=>fee>0?`<div class="cm73-fee-row"><dt>Комиссия ${percent}% ${A.help('Списывается с отправителя дополнительно. Дробную часть округляет игровая экономика.')}</dt><dd>${number(fee)} АР</dd></div><div><dt>Всего спишется</dt><dd>${number(amount+fee)} АР</dd></div>`:'';

function clearTransferError(){const alert=document.querySelector('#v71-transfer-form .form-error');if(alert)alert.textContent='';}
function offlineLedger(){return s().reviewEconomy||(s().reviewEconomy={balances:Object.fromEntries(s().players.map(p=>[p.id,Number(p.AR||0)])),transfers:[]});}
function offlineView(id){const ledger=offlineLedger();return {feePercent:Number(s().config.transferFeePercent||0),balance:ledger.balances[id]||0,recipients:s().players.filter(p=>p.id!==id).map(p=>({id:p.id,name:p.displayName||p.name,online:false})),transfers:ledger.transfers.filter(t=>t.sender===id||t.recipient===id).map(t=>({...t,incoming:t.recipient===id})),unread:ledger.transfers.filter(t=>t.recipient===id&&!t.seen).length,review_only:true};}
// Настройки уведомлений: transfer — входящие переводы, replies — ответы поддержки.
A.muted=kind=>(kind==='transfer'?s().reviewPersonal?.notifyTransfers===false:kind==='ticket-reply'?s().reviewPersonal?.notifyReplies===false:false);
A.unreadCount=()=>{const items=A.notices?.items||[];return items.filter(x=>!x.read&&!A.muted(x.type)).length;};
A.refreshNotices=async(force=false)=>{
 resetWalletOwner();
 if(!Q.ready||!M.me()||Q.offline)return;if(!force&&Date.now()-noticesAt<15000)return;noticesAt=Date.now();
 const owner=M.me()?.id;try{const feed=await Q.request('notifications');if(owner===M.me()?.id&&Array.isArray(feed?.notifications)){A.notices={items:feed.notifications,unread:Number(feed.unread)||0};A.updateBadge();}}catch{}
};
function walletBinding(user){
 const uuid=user?.minecraftUuid||user?.gameUUID;
 if(user?.id&&Q.offline)return 'offline:'+user.id;
 return user?.id&&user.gameLinkVerified===true&&uuid?JSON.stringify([user.id,String(uuid).toLowerCase()]):'';
}
function resetWalletOwner(){
 const user=M.me(), scope=walletBinding(user), id=user?.id||'';
 if(id!==noticesOwner){noticesOwner=id;A.notices={items:[],unread:0};noticesAt=0;}
 if(scope!==walletOwner){
  walletOwner=scope;A.wallet=null;loading=false;error='';
  draft={to:'',amount:'',note:''};pending=null;filter=savedHistoryFilter();
  pendingKeys.clear();sending=null;walletUpdated=0;historyPeriod='all';historyQuery='';bankPeriod='week';
 }
 return scope;
}
A.refreshWallet=async(force=false)=>{
 const scope=resetWalletOwner(),p=M.me();
 if(!Q.ready||!scope||p.gameLinkVerified!==true||loading||(!force&&(A.wallet||error)))return;
 loading=true;
 try{
  const result=Q.offline?offlineView(p.id):await Q.request('economy');
  if(walletOwner===scope&&walletBinding(M.me())===scope){
   if(!Number.isSafeInteger(result?.balance)||result.balance<0)throw Error('Банк не смог подтвердить остаток.');
   A.wallet=result;M.me().AR=result.balance;error='';walletUpdated=Date.now();
  }
 }catch(e){if(walletOwner===scope&&walletBinding(M.me())===scope){A.wallet=null;error=e.message||'Банк временно недоступен.';}}
 finally{if(walletOwner===scope&&walletBinding(M.me())===scope){loading=false;if(['account','settings'].includes(M.UI.page)&&!hasModal())M.render();}}
};
H['cm-bank-reload']=()=>{error='';const task=A.refreshWallet(true);M.render();return task;};
A.updateBadge=()=>{const n=A.unreadCount(),old=document.querySelector('.v71-notification-button');if(old){old.querySelector('b')?.remove();if(n){const b=document.createElement('b');b.textContent=String(n);old.append(b);old.setAttribute('aria-label','Уведомления: '+n+' непрочитанных');}else old.setAttribute('aria-label','Уведомления');}tabsBadge(n);};
// Счётчики на вкладках кабинета и в заголовке окна считаются по href непрочитанных уведомлений.
function routeOf(href){const m=String(href||'').match(/^#((?:account|settings)\/[a-z0-9-]+)/i);return m?m[1]:'';}
function tabsBadge(n){
 const items=A.notices?.items||[];
 const counts={};
 items.filter(x=>!x.read&&!A.muted(x.type)).forEach(x=>{const key=routeOf(x.href)||(String(x.href||'')==='#account'?'account/overview':'');if(key)counts[key]=(counts[key]||0)+1;});
 document.querySelectorAll('.v71-tabs>a[href^="#account/"],.v71-settings-side nav a[href^="#settings/"]').forEach(link=>{
  const here=routeOf(link.getAttribute('href'));
  const count=here==='settings/notifications'?n:(counts[here]||0);
  let badge=link.querySelector('.v71-tab-count');
  if(count){if(!badge){badge=document.createElement('span');badge.className='v71-tab-count';link.append(badge);}badge.textContent=String(count);}else badge?.remove();
 });
 const html=document.documentElement;
 if(!html.dataset.baseTitle)html.dataset.baseTitle=document.title;
 document.title=n?`(${n}) ${html.dataset.baseTitle}`:html.dataset.baseTitle;
}
function recipientList(query=''){
 const list=(A.wallet?.recipients||s().players.filter(p=>p.id!==M.me()?.id).map(p=>({id:p.id,name:p.displayName||p.name}))).filter(p=>(p.name+' '+(player(p.id)?.name||'')).toLowerCase().includes(query.trim().toLowerCase()));
 return list.length?list.map(p=>`<button type="button" data-action="v71-select-recipient" data-id="${E(p.id)}" class="v71-recipient ${draft.to===p.id?'selected':''}" aria-pressed="${draft.to===p.id}">${W.head(player(p.id),38)}<span><strong>${E(p.name)}</strong><small>${E(player(p.id)?.name||p.name)}</small></span>${icon(draft.to===p.id?'check-circle':'plus')}</button>`).join(''):`<div class="v71-recipient-empty">${icon('search')}<strong>Игрок не найден</strong><p>Проверь ник или выбери игрока из списка.</p></div>`;
}
function selectedRecipient(){return (A.wallet?.recipients||[]).find(p=>p.id===draft.to);}

function summary(){const p=selectedRecipient();return `<span class="label">Получатель</span><div class="v71-recipient-summary">${p?W.head(player(p.id),52):`<span class="v71-placeholder-avatar">${icon('user')}</span>`}<div><strong>${p?E(p.name):'Выбери игрока'}</strong><small>${p?'Получатель увидит твой ник':'Начни с ника в форме слева'}</small></div></div><dl class="v71-transfer-totals"><div><dt>Доступно</dt><dd>${number(A.wallet?.balance??M.me()?.AR)} АР</dd></div>${feeRows(Number(draft.amount)||0,previewQuote(Number(draft.amount)||0).fee,feePercent())}<div class="v71-total"><dt>Получит игрок</dt><dd id="v71-summary-amount">${number(Number(draft.amount)||0)} АР</dd></div></dl>`;}
// Банк: слева разделы, справа круговая диаграмма. Счета AR и донат видны
// сразу, таблица отвечает «что и когда», детали открываются по клику.
function bankTab(){
 const tab=M.UI?.params?.get('tab');
 return ['overview','transfer','history'].includes(tab)?tab:
  ['transfers','history'].includes(M.UI.tab)?'history':M.UI.tab==='transfer'?'transfer':'overview';
}
// Иконка есть только у АР: донат переводят счётом, а не предметом, и в
// переводе он не участвует вовсе.
function currencyIcon(kind){
 if(kind!=='ar')return '';
 return '<img class="money-icon" src="'+M.asset('assets/img/currency/ar-ore.png')+'" alt="" width="14" height="14" loading="lazy">';
}
const timeOf=t=>Number(t.at||(t.created||0)*1000);
function periodRows(period=bankPeriod){
 const rows=Array.isArray(A.wallet?.transfers)?A.wallet.transfers.slice():[];
 const days=period==='week'?7:period==='month'?30:0;
 const edge=Date.now()-days*86400000;
 return (days?rows.filter(t=>timeOf(t)>=edge):rows).sort((a,b)=>timeOf(b)-timeOf(a));
}
function normalizeQuery(value){return String(value||'').normalize('NFKC').trim().toLocaleLowerCase('ru');}
function historyRows(){
 const q=normalizeQuery(historyQuery);
 return periodRows(historyPeriod).filter(t=>(filter==='all'||(filter==='in'?t.incoming:!t.incoming))
  &&(!q||[t.note,t.fromName,t.toName,t.id].some(value=>normalizeQuery(value).includes(q))));
}
function historyCount(rows){
 return rows.length?('Показано '+rows.length):'Нет операций по этим условиям.';
}
function paintHistory(){
 const list=document.getElementById('v71-history-rows'),count=document.getElementById('cm-history-count');
 if(!list||!count)return;
 const rows=historyRows();
 list.innerHTML=rows.length?A.transferRows(rows):
  '<p class="bank-empty">Нет подходящих операций. Попробуй другие даты или убери поиск.</p>';
 count.textContent=historyCount(rows);
 const clear=document.querySelector('[data-action="cm-history-clear"]');
 if(clear)clear.disabled=historyPeriod==='all'&&filter==='all'&&!historyQuery;
 const download=document.querySelector('[data-action="v71-export-transfers"]');
 if(download)download.disabled=rows.length===0;
}
function totals(rows){let inc=0,out=0;for(const t of rows){const n=Number(t.amount||0);if(t.incoming)inc+=n;else out+=n;}return{incoming:inc,outgoing:out,net:inc-out};}
function opTitle(t){return t.note||(t.incoming?'Входящий перевод':'Исходящий перевод');}
// Голова игрока — как .mc-head на остальном сайте: та же картинка и тот же
// вид, чтобы лицо не выглядело по-разному в разных местах.
function skinHead(p){
 return p?.skin?.avatar||p?.skin?.head||M.asset('assets/skins/steve-head.png');
}
function opIcon(t){
 return skinHead(player(t.incoming?t.fromId:t.toId));
}
function opRow(t){
 const inc=!!t.incoming,who=inc?t.fromName:t.toName;
 return '<tr class="op">'
  +'<td><div class="bank-what"><img src="'+E(opIcon(t))+'" alt="" loading="lazy"><div><button class="cm-bank-op-link" type="button" data-action="bank-op" data-id="'+E(t.id)+'">'+E(opTitle(t))+'</button><small>'+E(who||'—')+' · '+M.date(t.at||t.created*1000,true)+'</small></div></div></td>'
  +'<td class="bank-amt '+(inc?'in':'out')+'">'+(inc?'+':'−')+number(t.amount)+' <small>'+currencyIcon('ar')+'АР</small></td></tr>';
}
A.transferRows=(rows,small=false)=>rows.length
 ?'<table class="bank-table"><thead><tr><th>За что</th><th class="right">Сумма</th></tr></thead><tbody>'+rows.map(opRow).join('')+'</tbody></table>'
 :'<p class="bank-empty">Операций нет</p>';


// Донат показывается только там, где им можно распорядиться. На вкладке
// перевода его нет: донат не переводится, и число вводило людей в заблуждение.
function accounts(){
 const ar=A.wallet?.balance,donation=A.wallet?.donation??M.me()?.CM, cm=Number.isFinite(donation)?number(donation):'—';
 const onlyAr=bankTab()==='transfer';
 return '<section class="bank-accounts">'
  +'<div class="bank-acc"><div class="bank-acc-lbl">Игровые</div><div class="bank-acc-sum"><b>'+(Number.isInteger(ar)?number(ar)+' АР':'—')+'</b></div><small>Валюта сервера для торговли</small></div>'
  +(onlyAr
    ?'<div class="bank-acc"><div class="bank-acc-lbl">Перевод внутри сервера</div><strong>Только АР</strong><small>Донатный баланс в переводах не участвует</small></div>'
    :'<div class="bank-acc"><div class="bank-acc-lbl">Донат</div><div class="bank-acc-sum"><b>'+cm+'</b></div><small>Для покупок в магазине, не для перевода</small></div>')
 +'</section>';
}
function recipientSelect(){
 const list=A.wallet?.recipients||[];
 const cur=selectedRecipient();
 return '<div class="bank-pick" id="bank-pick"><button type="button" class="bank-pick-btn" data-action="bank-pick-toggle" aria-expanded="false" aria-controls="bank-recipient-list" aria-label="'+E(cur?'Получатель: '+(cur.displayName||cur.name):'Выбери игрока')+'">'
  +(cur?'<img src="'+E(skinHead(cur))+'" alt="">':'<span class="bank-pick-face">'+icon('user')+'</span>')
  +'<span>'+(cur?E(cur.name):'Выбери игрока')+'</span>'+icon('chevron-down','bank-pick-caret')+'</button>'
  +'<div class="bank-pick-list" id="bank-recipient-list">'
  +'<label class="bank-pick-search">'+icon('search')+'<input id="bank-pick-query" aria-label="Найти игрока" placeholder="Найти игрока" autocomplete="off"></label>'
  +(list.length?list.map(p=>'<button type="button" data-action="bank-pick" data-id="'+E(p.id)+'"><img src="'+E(skinHead(p))+'" alt="" loading="lazy"><span>'+E(p.displayName||p.name)+'</span>'+(p.online?'<small>В сети</small>':'')+'</button>').join(''):'<p class="hint">Нет привязанных получателей</p>')
  +'<p class="hint cm-recipient-empty" role="status" hidden>По этому нику никого нет.</p></div></div>';
}
function summaryBox(){
 const p=selectedRecipient(),amt=Number(draft.amount)||0,q=previewQuote(amt);
 return '<dl class="bank-sum"><div><dt>Получатель</dt><dd>'+(p?E(p.name):'—')+'</dd></div><div><dt>Сумма</dt><dd>'+number(amt)+' '+currencyIcon('ar')+'АР</dd></div><div><dt>Комиссия</dt><dd>'+(q.fee?number(q.fee)+' '+currencyIcon('ar')+'АР':'нет')+'</dd></div><div class="total"><dt>Получит</dt><dd id="v71-summary-amount">'+number(q.net??amt)+' '+currencyIcon('ar')+'АР</dd></div></dl>';
}
function overviewTab(){
 const visible=periodRows(),rows=visible.slice(0,8),sum=totals(visible);
 const periods=[['week','Неделя'],['month','Месяц'],['all','Всё время']];
 return '<section class="bank-card bank-overview-journal"><div class="bank-card-head"><h2>Операции</h2>'
  +'<div class="bank-filters" role="group" aria-label="Период">'+periods.map(([k,l])=>'<button type="button" data-action="bank-period" data-key="'+k+'" aria-pressed="'+(bankPeriod===k)+'" class="'+(bankPeriod===k?'active':'')+'">'+l+'</button>').join('')+'</div></div>'
  +(visible.length?'<p class="bank-period-totals"><span>Входящие <strong>'+number(sum.incoming)+' АР</strong></span><span>Исходящие <strong>'+number(sum.outgoing)+' АР</strong></span></p>':'')
  +A.transferRows(rows)+(visible.length?'<div class="cm-bank-journal-foot">'+M.link('Вся история','#account/bank?tab=history','arrow-right','ghost small')+'</div>':'')+'</section>';
}
function transferTab(){
 return '<div class="bank-split"><div class="bank-main"><section class="bank-card"><h2>Новый перевод</h2><form data-form="v71-transfer" id="v71-transfer-form" class="bank-form">'
  +'<div class="field"><span>Кому</span>'+recipientSelect()+'</div>'
  +'<label class="field">Сумма<span class="bank-amount"><input id="v71-transfer-amount" name="amount" inputmode="numeric" autocomplete="off" required maxlength="10" placeholder="0" value="'+E(draft.amount)+'"><span>'+currencyIcon('ar')+'АР</span></span></label>'
  +'<div class="bank-presets">'+[50,100,250,500,1000].map(n=>'<button type="button" data-action="v71-amount" data-amount="'+n+'">'+n+'</button>').join('')+'</div>'
  +'<label class="field">Сообщение <span class="quiet">Необязательно</span><input id="v71-transfer-note" name="note" maxlength="140" placeholder="За что" value="'+E(draft.note)+'"></label>'
  +'<div class="form-error" role="alert">'+E(error)+'</div>'
  +'<button class="btn primary large" type="submit" '+(loading||!A.wallet?.recipients?.length?'disabled':'')+'>Продолжить'+icon('arrow-right')+'</button></form>'
  +'<p class="bank-note">Перевод необратим. Проверь получателя перед отправкой.</p></section></div>'
  +'<aside class="bank-side"><section class="bank-card" id="v71-transfer-summary"><h2>Что получится</h2>'+summaryBox()+'</section></aside></div>';
}
function historyTab(){
 const rows=historyRows();
 return '<section class="bank-card cm-bank-history"><div class="bank-card-head"><h2>История переводов</h2>'
  +M.btn('Скачать выборку','v71-export-transfers','download','small ghost',rows.length?'':'disabled')+'</div>'
  +'<div class="cm-bank-history-controls"><label>Поиск по истории<input id="cm-history-search" type="search" maxlength="64" placeholder="Игрок, комментарий или номер" value="'+E(historyQuery)+'" autocomplete="off"></label>'
  +'<label>Период<select id="cm-history-period">'+[ranges[2],ranges[1],ranges[0]].map(([k,label])=>'<option value="'+k+'" '+(historyPeriod===k?'selected':'')+'>'+label+'</option>').join('')+'</select></label></div>'
  +'<div class="cm-bank-history-tools"><div class="bank-filters" role="group" aria-label="Направление перевода">'+[['all','Все'],['in','Приход'],['out','Расход']].map(([k,l])=>'<button type="button" data-action="v71-history-filter" data-key="'+k+'" aria-pressed="'+(filter===k)+'" class="'+(filter===k?'active':'')+'">'+l+'</button>').join('')+'</div>'
  +M.btn('Сбросить','cm-history-clear','refresh','small ghost',(historyPeriod==='all'&&filter==='all'&&!historyQuery)?'disabled':'')+'</div>'
  +'<p id="cm-history-count" class="cm-player-note" role="status">'+E(historyCount(rows))+'</p>'
  +'<div id="v71-history-rows">'+(rows.length?A.transferRows(rows):'<p class="bank-empty">Нет подходящих операций. Попробуй другие даты или убери поиск.</p>')+'</div></section>';
}
A.transferPage=()=>{
 const scope=resetWalletOwner();
 const tab=bankTab();
 const body=!scope?'<section class="panel cm-bank-status"><h2>Привяжи Minecraft</h2><p>Банк показывает только остаток подтверждённого игрового профиля.</p>'+M.link('Привязать Minecraft','#account/link','link','primary small')+'</section>':!A.wallet?'<section class="panel cm-bank-status" role="status"><h2>'+(error?'Игровой банк недоступен':'Запрашиваем игровой банк')+'</h2><p>'+E(error||'Проверяем баланс и историю в Minecraft. Подождите немного.')+'</p>'+(error?M.btn('Повторить','cm-bank-reload','refresh','small'):'')+'</section>':tab==='transfer'?transferTab():tab==='history'?historyTab():overviewTab();
 return A.heading('Банк',A.wallet&&walletUpdated?'Остаток получен в '+new Date(walletUpdated).toLocaleTimeString('ru-RU',{hour:'2-digit',minute:'2-digit'}):'Баланс АР, переводы и история.','<div class="actions cm-bank-head-actions">'+M.link('В кабинет','#account','arrow-left','ghost small')+M.btn('Обновить баланс','cm-bank-reload','refresh','ghost small',loading?'disabled':'')+M.btn('PIN банка','cm-bank-pin','key','ghost small')+'</div>')
 +M.accountTabs('bank')
 +'<nav class="bank-switch" aria-label="Разделы банка">'+[['overview','Обзор'],['transfer','Перевод'],['history','История']].map(([k,l])=>'<a href="#account/bank?tab='+k+'" class="'+(tab===k?'on':'')+'" '+(tab===k?'aria-current="page"':'')+'>'+l+'</a>').join('')+'</nav>'
 +(A.wallet?accounts():'')+body;
};
// Выбор получателя из списка с головами.
// Период меняет и таблицу, и круг: это одно и то же окно времени.
H['bank-period']=b=>{bankPeriod=b.dataset.key||'week';M.render();};
function setPicker(open,restore=false){
 const pick=document.getElementById('bank-pick'),button=pick?.querySelector('.bank-pick-btn');
 if(!pick||!button)return;
 pick.classList.toggle('open',open);button.setAttribute('aria-expanded',String(open));
 if(open)document.getElementById('bank-pick-query')?.focus({preventScroll:true});
 else if(restore)button.focus({preventScroll:true});
}
H['bank-pick-toggle']=()=>setPicker(!document.getElementById('bank-pick')?.classList.contains('open'));
document.addEventListener('click',event=>{
 const pick=document.getElementById('bank-pick');
 if(pick?.classList.contains('open')&&!pick.contains(event.target))setPicker(false);
});
document.addEventListener('keydown',event=>{
 const pick=event.target?.closest?.('#bank-pick');
 if(!pick)return;
 const open=pick.classList.contains('open');
 if(event.key==='Escape'&&open){event.preventDefault();setPicker(false,true);return;}
 if(event.key==='ArrowDown'&&!open&&event.target.matches('.bank-pick-btn')){
  event.preventDefault();setPicker(true);return;
 }
 if(!open||!['ArrowDown','ArrowUp','Home','End','Enter'].includes(event.key))return;
 const query=pick.querySelector('#bank-pick-query'),choices=[...pick.querySelectorAll('.bank-pick-list button:not([hidden])')];
 if(!choices.length)return;
 if(event.target===query){
  if(event.key==='Enter'||event.key==='ArrowDown'||event.key==='ArrowUp'){
   event.preventDefault();
   const item=event.key==='ArrowUp'?choices.at(-1):choices[0];
   if(event.key==='Enter')item.click();else item.focus();
  }
  return;
 }
 const current=choices.indexOf(event.target);
 if(current<0||event.key==='Enter')return;
 event.preventDefault();
 if(event.key==='ArrowUp'&&current===0){query?.focus();return;}
 const index=event.key==='Home'?0:event.key==='End'?choices.length-1:
   Math.max(0,Math.min(choices.length-1,current+(event.key==='ArrowDown'?1:-1)));
 choices[index]?.focus();
});
H['bank-pick']=b=>{
  if(!A.wallet?.recipients?.some(p=>p.id===b.dataset.id))return;
  draft.to=b.dataset.id;
  const pick=document.getElementById('bank-pick');
  if(pick){
    pick.classList.remove('open');
    const btn=pick.querySelector('.bank-pick-btn');
    if(btn){
      const recipient=selectedRecipient(),pl=player(draft.to);
      btn.setAttribute('aria-expanded','false');btn.setAttribute('aria-label','Получатель: '+(recipient?.displayName||recipient?.name||''));
      btn.focus({preventScroll:true});
      btn.setAttribute('aria-label','Получатель: '+(recipient?.displayName||recipient?.name||''));
      btn.innerHTML='<img src="'+E(skinHead(pl))+'" alt=""><span>'+E(recipient?.displayName||recipient?.name||'')+'</span>'+icon('chevron-down','bank-pick-caret');
    }
  }
  const box=document.getElementById('v71-transfer-summary');
  if(box){
    const h=box.querySelector('h2');
    box.innerHTML='<h2>'+(h?h.textContent:'Что получится')+'</h2>'+summaryBox();
  }
};
// Детали операции: то, что строка не показывает — категория, точное время, комиссия.
H['bank-op']=b=>{
  const t=(A.wallet?.transfers||[]).find(row=>String(row.id)===b.dataset.id);
  if(!t)return;
  const inc=!!t.incoming, who=inc?t.fromName:t.toName, at=Number(t.at||t.created*1000);
  M.openModal('Операция',
    '<div class="bank-op-hero"><img src="'+E(opIcon(t))+'" alt=""><div class="bank-op-sum '+(inc?'in':'out')+'">'+number(t.amount)+' <small>АР</small></div><div class="bank-op-title">'+E(opTitle(t))+'</div></div>'
    +'<dl class="bank-op-rows">'
    +'<div><dt>Направление</dt><dd>'+(inc?'Зачисление':'Списание')+'</dd></div>'
    +'<div><dt>'+(inc?'От кого':'Кому')+'</dt><dd>'+E(who||'—')+'</dd></div>'
    +'<div><dt>Когда</dt><dd>'+new Date(at).toLocaleString('ru-RU',{day:'2-digit',month:'long',year:'numeric',hour:'2-digit',minute:'2-digit'})+'</dd></div>'
    +'<div><dt>Сумма</dt><dd>'+number(t.amount)+' АР</dd></div>'
    +(t.fee?('<div><dt>Комиссия</dt><dd>'+number(t.fee)+' АР</dd></div>'):'<div><dt>Комиссия</dt><dd>Нет</dd></div>')
    +'<div><dt>Номер</dt><dd class="mono">'+E(t.id||'—')+'</dd></div>'
    +'</dl><div class="v71-dialog-actions">'+(t.id?M.btn('Скопировать номер','cm-copy-operation','copy','ghost small','data-id="'+E(t.id)+'"'):'')+'</div>');
};
H['cm-copy-operation']=async b=>{
 const row=(A.wallet?.transfers||[]).find(t=>String(t.id)===b.dataset.id);
 if(!row)return;
 const copied=await A.copyPrivateLabel(row.id);
 M.toast(copied?'Номер операции скопирован':'Не удалось скопировать. Номер виден в деталях.');
};
H['v71-select-recipient']=b=>{draft.to=b.dataset.id;clearTransferError();document.querySelectorAll('.v71-recipient').forEach(n=>{n.classList.toggle('selected',n.dataset.id===draft.to);n.setAttribute('aria-pressed',String(n.dataset.id===draft.to));n.querySelector(':scope>svg:last-child').outerHTML=icon(n.dataset.id===draft.to?'check-circle':'plus');});document.getElementById('v71-transfer-summary').innerHTML=summary();document.getElementById('v71-transfer-amount')?.focus({preventScroll:true});};
H['v71-amount']=b=>{draft.amount=b.dataset.amount;const input=document.getElementById('v71-transfer-amount');input.value=draft.amount;input.dispatchEvent(new Event('input',{bubbles:true}));input.focus({preventScroll:true});};
function setHistoryFilter(value){
 filter=['all','in','out'].includes(value)?value:'all';
 try{sessionStorage.setItem(historyFilterKey(),filter);}catch{}
 document.querySelectorAll('[data-action="v71-history-filter"]').forEach(n=>{
  const active=n.dataset.key===filter;n.classList.toggle('active',active);n.setAttribute('aria-pressed',String(active));
 });
 paintHistory();
}
H['v71-history-filter']=b=>setHistoryFilter(b.dataset.key);
H['cm-history-clear']=()=>{
 historyPeriod='all';historyQuery='';
 const query=document.getElementById('cm-history-search'),period=document.getElementById('cm-history-period');
 if(query)query.value='';if(period)period.value='all';
 setHistoryFilter('all');query?.focus({preventScroll:true});
};
F['v71-transfer']=(form,data)=>{const owner=resetWalletOwner();if(!owner||!A.wallet)throw Error('Банк не подтвердил текущий игровой профиль.');const p=selectedRecipient(),raw=String(data.get('amount')||'').replace(/\s/g,''),amount=Number(raw);if(!p)throw Error('Сначала выбери получателя.');if(!/^\d+$/.test(raw)||!Number.isSafeInteger(amount)||amount<1||amount>1000000)throw Error('Введи целое количество АР от 1 до 1 000 000.');const quoted=feeQuote(amount);if(quoted.total>(A.wallet?.balance??M.me()?.AR))throw Error('Недостаточно АР. Уменьши сумму.');draft={to:p.id,amount:String(amount),note:String(data.get('note')||'').trim()};const identity=JSON.stringify([draft.to,amount,draft.note,quoted.fee]),prior=pendingKeys.get(identity);
 if(sending?.owner===owner)throw Error('Перевод уже проверяется. Подожди ответ банка.');
 pending={...draft,amount,key:prior?.key||uid(),expectedFee:quoted.fee,identity};
 M.openModal('Подтверди перевод',`<div class="v71-confirm-identity">${W.head(player(p.id),56)}<div><small>Получатель</small><strong>${E(p.name)}</strong><span>${E(player(p.id)?.name||p.name)}</span></div></div><div class="v71-confirm-amount">${number(amount)} <span>АР</span></div>${draft.note?`<blockquote class="v71-transfer-comment">${E(draft.note)}</blockquote>`:''}<dl class="v71-transfer-totals">${feeRows(amount,quoted.fee,quoted.percent)}<div><dt>Останется на счёте</dt><dd>${number((A.wallet?.balance??M.me()?.AR)-quoted.total)} АР</dd></div></dl><p class="v71-inline-info">${icon('shield')}Проверь данные. Отменить перевод нельзя.</p><label class="field">PIN игрового банка<input id="production-bank-pin" type="password" inputmode="numeric" pattern="[0-9]{4,8}" autocomplete="off" required></label><div class="form-error" id="v71-send-error" role="alert"></div><div class="v71-dialog-actions">${M.btn('Назад','close','','ghost')}${M.btn('Отправить '+number(amount)+' АР','v71-send','send','primary')}</div>`,'v71-transfer-dialog');
};
H['v71-send']=async b=>{
 const owner=resetWalletOwner();
 if(!owner||!pending||!A.wallet||b.disabled||sending?.owner===owner)return;
 const pin=document.getElementById('production-bank-pin');
 const alert=document.getElementById('v71-send-error');
 if(!pin||!pin.reportValidity())return;
 b.disabled=true;b.classList.add('is-loading');b.setAttribute('aria-busy','true');
 const {identity,...operation}=pending;
 const data={...operation,pin:pin.value};
 const reservation={owner,key:operation.key};
 sending=reservation;
 pendingKeys.set(identity,reservation);
 while(pendingKeys.size>12)pendingKeys.delete(pendingKeys.keys().next().value);
 const recipient=selectedRecipient();
 try{
  const receipt=(await Q.request('transfer',data)).transfer;
  if(walletBinding(M.me())!==owner||walletOwner!==owner||sending!==reservation)return;
  if(!receipt?.id)throw Error('Банк не вернул номер операции. Можно повторить подтверждение с теми же данными.');
  pin.value='';
  pendingKeys.delete(identity);pending=null;draft={to:'',amount:'',note:''};
  let refreshed=null;
  try{
   const next=await Q.request('economy');
   if(!Number.isSafeInteger(next?.balance)||next.balance<0)throw Error('Неверный остаток');
   refreshed=next;
  }catch{}
  if(walletBinding(M.me())!==owner||walletOwner!==owner||sending!==reservation)return;
  A.wallet=refreshed;
  error=refreshed?'':'Перевод принят, но баланс пока не обновился. Нажми «Повторить».';
  if(refreshed){M.me().AR=refreshed.balance;walletUpdated=Date.now();}
  if(pin.isConnected&&M.UI.page==='account'&&bankTab()==='transfer'){
   M.render();
   M.openModal('Перевод выполнен','<div class="v71-transfer-success"><div class="v71-success-mark">'+icon('check')+
     '</div><h2>'+number(data.amount)+' АР</h2><p>Отправлено <strong>'+E(recipient?.name||receipt?.toName||data.to)+
     '</strong></p><small>Номер операции: '+E(receipt.id)+'</small></div>');
  }else{
   if(!hasModal()&&M.UI.page==='account')M.render();
   M.toast('Перевод выполнен. Квитанция в истории банка.');
  }
 }catch(err){
  if(walletBinding(M.me())!==owner||sending!==reservation)return;
  if(alert?.isConnected)alert.textContent=err.message;
  if(pin.isConnected){pin.value='';pin.focus({preventScroll:true});}
  b.disabled=false;b.classList.remove('is-loading');b.setAttribute('aria-busy','false');
 }finally{
  if(sending===reservation)sending=null;
 }
};
H['v71-transfer-detail']=b=>{const t=A.wallet?.transfers.find(t=>t.id===b.dataset.id);if(!t)return;M.openModal('Детали перевода',`<div class="v71-transfer-success"><span class="v71-transaction-icon ${t.incoming?'incoming':''}">${icon(t.incoming?'arrow-down-left':'arrow-up-right')}</span><h2>${t.incoming?'+':'-'}${number(t.amount)} АР</h2><p>${t.incoming?'Входящий перевод':'Исходящий перевод'}</p></div><dl class="v71-transfer-totals">${t.incoming?'':feeRows(t.amount,t.fee||0,t.fee_percent||0)}<div><dt>Отправитель</dt><dd>${E(t.fromName)}</dd></div><div><dt>Получатель</dt><dd>${E(t.toName)}</dd></div><div><dt>Дата</dt><dd>${M.date(t.at||t.created*1000)}</dd></div><div><dt>Квитанция</dt><dd><code>${E(t.id)}</code></dd></div><div><dt>Статус</dt><dd class="green">Выполнен</dd></div></dl>${t.note?`<blockquote class="v71-transfer-comment">${E(t.note)}</blockquote>`:''}<div class="v71-dialog-actions">${M.btn('Закрыть','close','','ghost')}${M.btn(t.incoming?'Ответный перевод':'Повторить перевод','v71-repeat-transfer','transfer','primary',`data-id="${E(t.id)}"`)}</div>`,'v71-transfer-dialog');};
H['v71-repeat-transfer']=b=>{const t=A.wallet?.transfers.find(t=>t.id===b.dataset.id);if(!t)return;draft={to:t.incoming?t.sender:t.recipient,amount:String(t.amount),note:''};M.closeModal();M.navTo('account/bank?tab=transfer');M.render();document.getElementById('v71-transfer-amount')?.focus();};
H['v71-export-transfers']=()=>{
 if(!M.me()||walletOwner!==walletBinding(M.me())||!A.wallet)return;
 const rows=historyRows();
 if(!rows.length)return;
 const transfers=rows.map(t=>({id:t.id,at:timeOf(t),incoming:!!t.incoming,amount:t.amount,fee:t.fee||0,from:t.fromName,to:t.toName,note:t.note||''}));
 M.downloadFile('CopiMine-AR-'+new Date().toISOString().slice(0,10)+'.json',JSON.stringify({currency:'AR',period:historyPeriod,direction:filter,transfers},null,2));
 M.toast('Выборка операций скачана.');
};
// Список уведомлений в окне «Уведомления». Каждая строка ведёт туда, куда
// указывает href: переводы — в историю, ответы и системные записи — в свой раздел.
function notificationRows(){
 const items=(A.notices?.items||[]).filter(n=>!A.muted(n.type));
 if(!items.length)return M.empty('Новых уведомлений нет','Здесь появятся переводы, ответы и важные записи.','check');
 return '<ul class="v71-notification-list">'+items.slice(0,40).map(n=>{
  const href=String(n.href||'').trim();
  const where=href.startsWith('#')?M.link('Открыть',href,'arrow-right','ghost small'):'';
  return '<li class="v71-notification-row '+(n.read?'is-read':'is-new')+'">'
   +'<div class="v71-notification-text"><strong>'+(n.read?'':icon('check'))+E(n.title||'Уведомление')+'</strong>'
   +'<span>'+E(n.body||'')+'</span>'
   +'<small>'+(n.createdAt?new Date(n.createdAt).toLocaleString('ru-RU',{day:'2-digit',month:'long',hour:'2-digit',minute:'2-digit'}):'')+'</small></div>'
   +where+'</li>';
 }).join('')+'</ul>';
}
H['v71-notifications']=async()=>{await A.refreshNotices(true);const isOff=s().reviewPersonal?.notifyTransfers===false,unread=A.unreadCount();
 M.openModal('Уведомления',`<div class="v71-notification-head"><span>${unread} непрочитанных</span>${M.link('Настройки','#settings/notifications','settings','ghost small')}</div>${isOff||s().reviewPersonal?.notifyReplies===false?`<p class="v71-inline-info">Часть уведомлений отключена в настройках.</p>`:''}${notificationRows()}<div class="v71-dialog-actions">${M.btn('Прочитать всё','v71-notifications-read','check','ghost small')}${M.link('История переводов','#account/transfers?history=1','arrow-right','small')}</div>`,'v71-notification-dialog');};
H['v71-notification-open']=b=>{const n=(A.notices?.items||[]).find(item=>item.id===b.dataset.id);if(!n){H['v71-transfer-detail']?.(b);return;}if(!n.read&&!Q.offline){n.read=true;A.updateBadge();void Q.request('notifications/'+encodeURIComponent(n.id)+'/read',{}).catch(()=>{n.read=false;A.updateBadge();});}const href=String(n.href||'');if(/^#(?:account|settings|admin)\/[a-z0-9-]+(?:\?[a-z0-9_=&%.-]*)?$/i.test(href)){M.closeModal();M.navTo(href.slice(1));return;}M.openModal(n.title,`<p>${E(n.body)}</p><p class="hint mt">${M.date(n.createdAt)}</p><div class="v71-dialog-actions">${M.btn('Закрыть','close','','primary small')}</div>`);};
H['v71-notifications-read']=async()=>{if(Q.offline){offlineLedger().transfers.filter(t=>t.recipient===M.me().id).forEach(t=>t.seen=true);A.wallet=offlineView(M.me().id);M.save();}else{await Q.request('transfers-read',{});A.notices={items:(A.notices?.items||[]).map(n=>({...n,read:true})),unread:0};}A.updateBadge();M.toast('Уведомления прочитаны');H['v71-notifications']();};
V.after.push((page,tab)=>{
 resetWalletOwner();
 if(M.me()&&Q.ready&&!loading)void A.refreshWallet();
 if(M.me()&&Q.ready)void A.refreshNotices();
 setTimeout(()=>A.updateBadge(),0);
 // Пересчёт итога при вводе суммы: считаем до отрисовки, чтобы поле не дёргалось.
 document.getElementById('v71-transfer-amount')?.addEventListener('input',e=>{
  clearTransferError();
  draft.amount=e.target.value;
  const raw=e.target.value.replace(/\s/g,'');
  const box=document.getElementById('v71-transfer-summary');
  if(box){const h=box.querySelector('h2');box.innerHTML='<h2>'+(h?h.textContent:'Что получится')+'</h2>'+summaryBox();}
  const quoted=previewQuote(Number(raw)||0);
  e.target.setAttribute('aria-invalid',String(Boolean(raw)&&(quoted.invalid||quoted.total>(A.wallet?.balance??M.me()?.AR))));
 });
 document.getElementById('v71-transfer-note')?.addEventListener('input',e=>{draft.note=e.target.value;});
 document.getElementById('cm-history-search')?.addEventListener('input',event=>{historyQuery=event.target.value;paintHistory();});
 document.getElementById('cm-history-period')?.addEventListener('change',event=>{
  const next=event.target.value;historyPeriod=ranges.some(([k])=>k===next)?next:'all';paintHistory();
 });
 document.getElementById('bank-pick-query')?.addEventListener('input',event=>{
  const q=normalizeQuery(event.target.value);
  const items=[...document.querySelectorAll('#bank-pick .bank-pick-list button')];
  for(const item of items){
   const p=(A.wallet?.recipients||[]).find(row=>row.id===item.dataset.id);
   item.hidden=!q||!p?false:![p.name,p.displayName,player(p.id)?.name].some(value=>normalizeQuery(value).includes(q));
  }
  const empty=document.querySelector('.cm-recipient-empty');
  if(empty)empty.hidden=!items.length||items.some(item=>!item.hidden);
 });
});
let openedTransferRoute='';
V.after.push((page,tab)=>{const id=M.UI.params.get('transfer');if(page==='account'&&['transfers','bank','history'].includes(tab)&&bankTab()==='history'&&id&&A.wallet?.transfers&&openedTransferRoute!==id){const transfer=A.wallet.transfers.find(row=>row.id===id);if(transfer){openedTransferRoute=id;setTimeout(()=>{if(M.UI.page==='account'&&M.UI.params.get('transfer')===id)H['bank-op']?.({dataset:{id}});},0);}}if(!id)openedTransferRoute='';});
// Refresh on return to the tab, not constant polling of the game server.
document.addEventListener('visibilitychange',()=>{if(!document.hidden&&M.me()){if(!hasModal()&&!sending)void A.refreshWallet(true);void A.refreshNotices(true);}});
})();
