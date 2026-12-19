/* Production bindings for the approved v7.3.2 presentation. */
(function(){
'use strict';
const M=CM,V=CMV4,X=CM6,W=CM5,Q=CMReview,E=M.esc,H=M.handlers,F=M.forms;
const P=window.CMProduction={health:null};
const field=V.field,button=(label,action,iconName='refresh',className='')=>M.btn(label,action,iconName,className);
M.audit=()=>{};Q.scheduleSave=()=>{};Q.offline=false;
const allowedForms=new Set(['v7-login','v7-register','v7-code','v7-reset','v7-confirm-code','v7-link-email','v7-profile','v7-password','v7-maintenance','v7-site-ban','v73-recovery','v73-inv-remove','v71-transfer','v6-reauth','v6-profile','v6-password','v6-totp-setup','v6-totp-confirm','v6-cookie-settings','v6-player-action','v6-server-action','ticket','reply','v6-map-settings','catalog-save','v6-role','ticket-answer','ticket-message','ticket-template-save','production-account','production-account-edit','production-mc-code','production-mc-confirm','production-checkout','production-content','production-totp-disable','production-release','production-release-apply','production-release-rollback','production-release-report','production-monitor-interval','narcotics-save']);
for(const key of Object.keys(F))if(!allowedForms.has(key))F[key]=()=>{throw Error('Действие недоступно. Изменения не сохранены.');};
for(const key of Object.keys(H))if(/^(demo|v6-demo|v7-test|payment-(success|simulate)|balance-|mark-delivered|delivery-|recipe-(save|publish|delete|import)|v7-feedback|v7-inbox|reset)/.test(key))H[key]=()=>M.toast('Операция недоступна.',true);
Q.request=(function(original){return async(path,body)=>{

 try{return await original(path,body);}catch(error){
   if(/Подтвердите пароль/.test(error.message))M.toast('Подтвердите вход в настройках безопасности и повторите действие.',true);
   throw error;
 }
};})(Q.request);
H['v7-vk']=undefined;
H['v7-totp']=()=>H['v6-totp-setup']();
H['v7-game-link']=()=>M.openModal('Связать Minecraft','<p>Зайдите на сервер и войдите через AuthMe. Код появится в личном сообщении в игре.</p><form data-form="production-mc-code">'+field('Ник Minecraft','name','','text','required pattern="[A-Za-z0-9_]{3,16}" autocomplete="off"')+V.actions('Получить код в игре')+'</form>');
F['production-mc-code']=async(f,d)=>{
 const name=String(d.get('name')||'').trim();
 try{await X.request('/account/minecraft/request',{method:'POST',body:{name}});}
 catch(error){
  // Код уходит в чат живой игры: без зашедшего игрока доставлять некуда.
  if(error&&error.code==='player_offline')throw Error('Игрок '+name+' не на сервере. Зайди в игру под этим ником и повтори — код придёт в чат.');
  throw error;
 }
 M.openModal('Введите код из Minecraft','<p>Код отправлен в игровой чат для <strong>'+E(name)+'</strong>. Не выходя с сервера, открой чат и введи код здесь.</p><form data-form="production-mc-confirm">'+field('Код из личного сообщения','code','','text','required minlength="6" maxlength="12" autocomplete="one-time-code"')+V.actions('Подтвердить привязку')+'</form>');
};
F['production-mc-confirm']=async(f,d)=>{
 const code=String(d.get('code')||'').trim();
 const pin=String(d.get('pin')||'').trim();
 const repeat=String(d.get('pinRepeat')||'').trim();
 if(!/^[0-9]{4,8}$/.test(pin))throw Error('PIN состоит из 4–8 цифр.');
 if(pin!==repeat)throw Error('PIN не совпадает: введи одинаково в оба поля.');
 if(new Set(pin).size===1)throw Error('PIN из одинаковых цифр слишком простой.');
 // Сначала ник: без привязанного аккаунта банковский PIN привязать не к чему.
 await X.request('/account/minecraft/confirm',{method:'POST',body:{code}});
 await Q.reload();
 try{const r=await fetch('/api/v7/bank/pin',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json','X-Review-CSRF':Q.csrf},body:JSON.stringify({pin})});const j=await r.json();if(!r.ok)throw Error((j&&j.error&&j.error.message)||'PIN не сохранён.');}
 catch(err){M.closeModal();M.toast('Ник привязан, но PIN не сохранился: '+((err&&err.message)||'повтори в настройках банка'),true);M.navTo('account');return;}
 M.closeModal();M.toast('Ник привязан, PIN сохранён. Кабинет открыт.');M.navTo('account');
};

P.refreshInventory=async id=>{
 const r=await X.request('/admin/players/'+encodeURIComponent(id)+'/inventory'),p=M.state.players.find(p=>p.id===id),snap=r.snapshot;
 if(!snap)throw Error('Снимок инвентаря не получен.');
 M.state.playerSnapshots=M.state.playerSnapshots.filter(x=>x.playerId!==id);
 if(snap.readOnly){
  for(const [kind,key] of [['inventory','inventory'],['ender','ender'],['equipment','equipment']]){
     const gear={feet:36,legs:37,chest:38,head:39,offhand:40,off_hand:40};
   const slots=(snap[key]||[]).map(x=>({...x,slot:typeof x.slot==='number'?x.slot:gear[String(x.slot).toLowerCase()]}));
   if(kind==='inventory')for(const x of (snap.equipment||[])){
    const slot=typeof x.slot==='number'?x.slot:gear[String(x.slot).toLowerCase()];
    if(Number.isInteger(slot)&&slot>=36&&slot<=40&&!slots.some(row=>row.slot===slot))slots.push({...x,slot});
   }
   const rows=slots.filter(row=>Number.isSafeInteger(row.count)&&row.count>0&&Number.isInteger(row.slot));
   M.state.playerSnapshots.push({id:id+'-'+kind+'-'+snap.updatedAt,playerId:id,player:p?.name||snap.name,kind,at:snap.updatedAt,source:'live',
      readOnly:true,version:snap.version||'',slots:rows.map(x=>({...x,id:x.itemId,qty:x.count}))});
  }
 }else{
  for(const [kind,key,version] of [['inventory','inventory','inventoryVersion'],['ender','enderChest','enderVersion']]){
   M.state.playerSnapshots.push({id:snap.id+'-'+kind,playerId:id,player:p?.name||snap.player,kind,at:snap.capturedAt,source:'live',version:snap[version],
      slots:(snap[key]||[]).filter(x=>x.amount>0&&x.material!=='AIR').map(x=>({...x,id:'minecraft:'+x.material.toLowerCase(),qty:x.amount}))});
  }
 }
 return snap;
};

H['production-inventory-refresh']=async b=>{
 try{await P.refreshInventory(b.dataset.player);M.render();M.toast('Получен снимок Minecraft.');}
 catch(e){M.toast(e.message,true);}
};
H['v6-inventory-refresh']=H['production-inventory-refresh'];
const originalInventory=window.CM73?.inventory;

function metric(label,value){return '<section class="panel"><span class="label">'+label+'</span><strong class="production-metric">'+E(value)+'</strong></section>';}
P.refreshHealth=async()=>{
 const owner=M.me()?.id;
 const [health,capabilities]=await Promise.allSettled([X.request('/admin/health'),X.request('/admin/actions')]);
 if(owner!==M.me()?.id)return;
 if(capabilities.status==='fulfilled'){
  P.capabilities=capabilities.value;
  X.applyActionRegistry?.(P.capabilities.actions||[]);
 }else{
  P.capabilities={actions:[],inventoryView:false,inventoryMutation:false,unsupportedReason:'Список действий недоступен.'};
  X.applyActionRegistry?.([]);
 }
 const checkedAt=Date.now();
 if(health.status==='rejected'){
  P.health={error:true,checkedAt};
  return;
 }
 P.health={...health.value,checkedAt,actionCheck:capabilities.status==='fulfilled'};
};

function healthState(game,h=P.health){
 if(h?.error)return ['bad','Проверка недоступна'];
 if(!h)return ['unknown','Проверяем'];
 if(game.ready)return ['ok','Подключён'];
 if(game.online)return ['warn','Игровой мост не готов'];
 return ['bad','Нет связи с Minecraft'];
}
function stateLabel(state,label){return '<span class="rd-status" data-state="'+state+'">'+E(label)+'</span>';}
function databaseStatus(h){
 if(h?.error||!h)return ['unknown','Не проверена'];
 if(h.database==='postgresql')return ['ok','PostgreSQL'];
 if(h.database==='sqlite-test')return ['warn','Тестовая база'];
 return ['unknown','Нет данных'];
}
function capability(value){
 return value===true||value?.ready===true?['ok','Готово']:value===false||value?.ready===false?['warn','Недоступно']:['unknown','Не проверено'];
}
function healthBar(active,game){
 const h=P.health;
 return '<section class="rd-admin-status" aria-label="Состояние служб"><div class="rd-admin-status-line">'
  +'<strong>Minecraft</strong>'+stateLabel(...healthState(game))
  +'<span class="rd-admin-online">'+(h&&!h.error&&Number.isInteger(game.players)?'Игроков: '+game.players:'Онлайн не проверен')+'</span>'
  +'<span class="rd-admin-db">База: '+stateLabel(...databaseStatus(h))+'</span>'
  +'<span class="rd-admin-stamp">'+(h?.checkedAt?'Проверено '+E(new Intl.DateTimeFormat('ru-RU',{hour:'2-digit',minute:'2-digit',second:'2-digit'}).format(h.checkedAt)):'Проверяем подключения')+'</span>'
  +button('Проверить','production-health','refresh','ghost small')+'</div>'
  +'<nav aria-label="Диагностика">'+[['overview','Сводка'],['system','Интеграции'],['monitor','Мониторинг и ошибки']].map(([id,label])=>
    '<a href="#admin/'+id+'"'+(active===id?' aria-current="page"':'')+'>'+label+'</a>').join('')+'</nav>'
  +(h?.error?'<p role="status" class="rd-admin-warning">Не удалось проверить подключения. Это не подтверждает остановку сервера. Повтори проверку.</p>':'')
  +(h?.actionCheck===false?'<p role="status" class="rd-admin-warning">Список разрешённых действий не получен. Игровые действия недоступны до следующей проверки.</p>':'')
  +'</section>';
}
function integrationPanel(game){
 const known=[['Привязка Minecraft',game.linkReady],['Игровой банк',game.bank],['Скины',game.gameSkinSync],
  ['Карта',game.map],['Просмотр инвентаря',game.inventoryView]];
 const event=game.event?.active===true?['warn','Волна '+(game.event.wave??'—')+', '+(game.event.phase||'идёт')]
  :game.event?.active===false?['ok','Не запущен']:['unknown','Не проверен'];
 return '<section class="rd-admin-table" aria-labelledby="rd-integrations-heading"><div class="rd-admin-table-title"><h2 id="rd-integrations-heading">Интеграции Fabric</h2>'
  +'<small>Сборка: '+E(game.build||'не проверена')+'</small></div><dl>'
  +known.map(([label,value])=>'<div><dt>'+label+'</dt><dd>'+stateLabel(...capability(value))+'</dd></div>').join('')
  +'<div><dt>Разлом</dt><dd>'+stateLabel(...event)+'</dd></div></dl></section>';
}
function needs(){
 const st=M.state;
 return [
  ['Обращения',(st.tickets||[]).filter(t=>!['closed','resolved'].includes(t.status)).length,'#admin/requests','Ждут ответа','chat'],
  ['Выдача заказов',(st.orders||[]).filter(o=>['queued','pending','awaiting_delivery'].includes(o.status)).length,'#admin/finance?sub=orders','Ожидают выдачи','package'],
  ['Черновики',(st.pages||[]).filter(p=>p.publishedRevision!==p.revision).length,'#admin/content','Не опубликованы','file']
 ].sort((a,b)=>Number(b[1]>0)-Number(a[1]>0));
}
W.adminExtensions.overview=()=>{
 const game=P.health&&!P.health.error?P.health.game||{}:{};
 const recent=(M.state.audit||[]).filter(r=>r.action!=='auth.login').slice(0,10);
 return healthBar('overview',game)
  +'<section class="rd-admin-table" aria-labelledby="rd-queue-heading"><div class="rd-admin-table-title"><h2 id="rd-queue-heading">Рабочая очередь</h2><small>Пустые очереди ниже активных</small></div><ul class="rd-admin-queue">'
  +needs().map(([label,count,href,action,ic])=>'<li><a href="'+href+'">'+icon(ic)+'<strong>'+label+'</strong>'+stateLabel(count?'warn':'unknown',count?count+' · '+action:'Нет задач')+icon('chevron-right')+'</a></li>').join('')
  +'</ul></section>'+integrationPanel(game)
  +'<section class="panel mt"><div class="panel-head"><h2>Последние действия</h2>'+M.link('Журнал','#admin/audit','arrow-right','ghost small')+'</div>'+(recent.length?V.table(['Время','Действие','Кто','Объект'],recent.map(r=>[M.date(r.at,true),E(r.action),E(r.actor),E(r.target||'—')])):M.empty('Записей пока нет','Здесь появятся подтверждённые действия.','history'))+'</section>'
  +(W.adminExtensions.dashboardAnalytics?W.adminExtensions.dashboardAnalytics():'');
};
W.adminExtensions.system=()=>{
 const h=P.health,g=h&&!h.error?h.game||{}:{};
 return healthBar('system',g)+integrationPanel(g)
  +'<section class="rd-admin-table"><div class="rd-admin-table-title"><h2>Службы сайта</h2></div><dl><div><dt>База сайта</dt><dd>'+stateLabel(...databaseStatus(h))+'</dd></div><div><dt>Сервис платежей</dt><dd>'+stateLabel(...capability(h?.payments?.configured))+'</dd></div></dl></section>'
  +(X.can('accounts.manage')?'<section class="panel mt"><h2>Аккаунты сайта</h2><p class="hint">Создай аккаунт или измени роль и доступ. Все изменения записываются в журнал.</p>'+button('Создать аккаунт','production-account-new','plus','primary mt')+V.table(['Аккаунт','Роль','Доступ',''],M.state.players.filter(p=>!p.gameOnly).map(p=>[E(p.displayName||p.name),E(p.serverRole||p.role),p.enabled?'Открыт':'Закрыт',p.id!==M.me()?.id?button('Изменить','production-account-edit','edit','small').replace('data-action="production-account-edit"','data-action="production-account-edit" data-id="'+E(p.id)+'"'):'Текущий аккаунт']))+'</section>':'')+(X.serverActionsPanel?X.serverActionsPanel():'');
};
H['production-health']=async b=>{
 if(b)b.disabled=true;
 try{await P.refreshHealth();}finally{M.render();}
};
H['production-account-new']=()=>M.openModal('Создать аккаунт','<div class="cm-danger-note" role="alert">'+icon('alert')+'<div><strong>Обрати внимание</strong><p>Аккаунт получит доступ сразу после создания с выбранной ролью. Пароль передайте лично: сменить его владелец сможет только через восстановление доступа.</p></div></div><form data-form="production-account">'+field('Логин','name','','text','required pattern="[A-Za-z0-9_]{3,32}"')+field('Временный пароль','password','','password','required minlength="10" autocomplete="new-password"')+V.select('Роль','role',[['player','Игрок'],['helper','Помощник'],['moderator','Модератор'],['admin','Администратор']],'player')+field('Причина','reason','','text','required minlength="3"')+V.actions('Создать аккаунт')+'</form>');
F['production-account']=async(f,d)=>{await X.request('/admin/accounts',{method:'POST',body:Object.fromEntries(d)});await Q.reload();M.closeModal();M.toast('Аккаунт создан.');};
H['production-account-edit']=b=>{const p=M.state.players.find(x=>x.id===b.dataset.id);if(!p)return;M.openModal('Доступ: '+E(p.name),'<div class="cm-danger-note" role="alert">'+icon('alert')+'<div><strong>Изменение доступа</strong><p>Новая роль и закрытие доступа применяются сразу, а все сеансы этого аккаунта завершаются — человеку придётся войти заново. Роль «Администратор» даёт доступ почти ко всей админке.</p></div></div><form data-form="production-account-edit"><input type="hidden" name="id" value="'+E(p.id)+'">'+V.select('Роль','role',[['player','Игрок'],['helper','Помощник'],['moderator','Модератор'],['admin','Администратор']],p.serverRole||p.role)+'<label class="check-row"><input type="checkbox" name="enabled" '+(p.enabled?'checked':'')+'>Доступ к сайту открыт</label>'+field('Причина','reason','','text','required minlength="3"')+field('Введите имя «'+E(p.name)+'» для подтверждения','confirmName','','text','required autocomplete="off" spellcheck="false" placeholder="'+E(p.name)+'"')+V.actions('Сохранить доступ')+'</form>');};
F['production-account-edit']=async(f,d)=>{const p=M.state.players.find(x=>x.id===d.get('id'));const name=String(d.get('confirmName')||'').trim();if(!p||name.toLowerCase()!==String(p.name).toLowerCase())throw Error('Для подтверждения введите имя аккаунта: '+((p&&p.name)||''));await X.request('/admin/accounts/'+encodeURIComponent(d.get('id')),{method:'PATCH',body:{role:d.get('role'),enabled:!!d.get('enabled'),reason:d.get('reason')}});await Q.reload();M.closeModal();M.toast('Доступ обновлён.');};

// Poll only while viewing the linked account.
const arWallet={scope:null,data:null,error:'',loading:null,checked:false,timer:null,signature:''};
const SHOP_POLL_MS=15_000;
const currencyLabel=n=>Number(n).toLocaleString('ru-RU')+' AR';
const pickupLabels={PENDING_DELIVERY:'Ожидает выдачи',DELIVERING:'Выдаётся или ожидает сверки',
 DELIVERED:'Выдано',CANCELLED:'Отменено',REFUNDED:'Возвращено',FAILED:'Ошибка выдачи'};
async function shopRequest(path,body,signal){
 const headers={'Accept':'application/json'};
 if(body){headers['Content-Type']='application/json';headers['X-Review-CSRF']=Q.csrf||'';}
 const r=await fetch('/api/v7/shop/'+path,{method:body?'POST':'GET',credentials:'same-origin',cache:'no-store',headers,body:body?JSON.stringify(body):undefined,signal});
 let j;
 try{j=await r.json();}catch{throw Object.assign(Error('Лавка временно недоступна.'),{status:r.status});}
 if(!r.ok)throw Object.assign(Error(j.error?.message||j.detail||'Лавка временно недоступна.'),{code:j.error?.code,status:r.status});
 return j;
}
function shopScope(user){
 const uuid=user?.minecraftUuid||user?.gameUUID;
 return user?.id&&user.gameLinkVerified===true&&uuid?JSON.stringify([user.id,String(uuid).toLowerCase()]):null;
}
function clearShopTimer(){
 if(arWallet.timer!==null)clearTimeout(arWallet.timer);
 arWallet.timer=null;
}
function syncShopScope(user=M.me()){
 const scope=shopScope(user);
 if(arWallet.scope!==scope){
  clearShopTimer();
  arWallet.loading?.abort();
  Object.assign(arWallet,{scope,data:null,error:'',loading:null,checked:false,signature:''});
 }
 return scope;
}
const orderTab=tab=>['orders','','overview','profile'].includes(tab||'');
const shopViewVisible=()=>!document.hidden&&M.UI.page==='account'&&orderTab(M.UI.tab);
function scheduleShopRefresh(){
 if(arWallet.timer!==null||!arWallet.scope||arWallet.loading||!shopViewVisible())return;
 arWallet.timer=setTimeout(()=>{
  arWallet.timer=null;
  void refreshShopAccount();
 },SHOP_POLL_MS);
}
async function refreshShopAccount(){
 const scope=syncShopScope();
 if(!scope||arWallet.loading||!shopViewVisible())return;
 clearShopTimer();
 const controller=new AbortController();
 arWallet.loading=controller;
 const deadline=setTimeout(()=>controller.abort(),8000);
 const isCurrent=()=>arWallet.loading===controller&&arWallet.scope===scope&&shopScope(M.me())===scope;
 const previous=arWallet.signature;
 try{
  const result=await shopRequest('orders',undefined,controller.signal);
  if(isCurrent()){
   arWallet.data=result; arWallet.error='';
   arWallet.signature=JSON.stringify(result);
  }
 }catch(error){
  if(isCurrent()){
   arWallet.data=null;
   arWallet.error=error.code==='game_link_required'?'Привяжите Minecraft в настройках, чтобы увидеть баланс и покупки.':
    error.name==='AbortError'?'Игровой сервер пока не ответил.':error.message;
   arWallet.signature='error:'+arWallet.error;
  }
 }finally{
  clearTimeout(deadline);
  if(isCurrent()){
   arWallet.loading=null;
   arWallet.checked=true;
   // Do not rerender unchanged pages or interrupt an open confirmation form.
   if(previous!==arWallet.signature&&shopViewVisible()&&!document.querySelector('#modal[open]'))M.render();
   scheduleShopRefresh();
  }
 }
}
H['production-ar-refresh']=refreshShopAccount;
CM71.pickupSummary=p=>{
 if(p?.gameLinkVerified!==true)return '';
 if(!syncShopScope(p))return '';
 const pending=(arWallet.data?.orders||[]).filter(row=>row.claimable===true).length;
 const link=M.link(pending?'Открыть заказы':'Мои покупки','#account/orders','arrow-right','small ghost');
 const state=arWallet.error
    ?'<p role="status">Заказы не загрузились.</p>'+button('Повторить','production-ar-refresh','refresh','ghost small')
    :!arWallet.data?'<p role="status">Проверяем выдачу.</p>'
     :pending?'<strong class="cm-player-pickup-count">'+pending+'</strong><p>Можно забрать в Minecraft. Открой <code>/cmshop</code>.</p>'
     :'<p>Сейчас нечего забирать.</p>';
 return '<section class="cm-player-links cm-player-pickup"><h2>Выдача в игре</h2>'+state+
   '<div class="actions">'+link+(pending?button('Копировать /cmshop','cm-copy-pickup-command','copy','ghost small'):'')+'</div></section>';
};
H['cm-copy-pickup-command']=async()=>{
 const p=M.me();
 if(!p||shopScope(p)!==arWallet.scope||!(arWallet.data?.orders||[]).some(row=>row.claimable===true))return;
 const copied=await CM71.copyPrivateLabel('/cmshop');
 M.toast(copied?'Команда /cmshop скопирована':'Не удалось скопировать. Введи /cmshop в игре.');
};
const previousAccount=M.renderers.account, previousShop=M.renderers.shop, previousCart=M.renderers.cart;
M.renderers.account=tab=>{
 const owner=M.me();
 const scope=syncShopScope(owner);
 if(!owner||tab!=='orders')return previousAccount(tab);
 const model=arWallet.data, pending=(model?.orders||[]).filter(row=>row.claimable).length;
 const rows=(model?.orders||[]).map(x=>[E(M.item(x.itemId)?.name||x.itemId),E(currencyLabel(x.total)),
  (x.claimable?'<span class="cm-pickup-ready">Забрать в Minecraft</span>':E(pickupLabels[x.deliveryStatus]||pickupLabels[x.status]||'Уточняется')),
  E(M.date(x.at,true))]);
 const panel='<section id="cm-order-panel" class="panel cm-order-panel" aria-label="Заказы за АР"><div class="panel-head"><h2>'+(tab==='orders'?'Покупки за АР':'Получение покупок')+'</h2>'
  +button('Обновить','production-ar-refresh','refresh','ghost small')+'</div>'
  +'<div role="status">'+(arWallet.error?'<p>'+E(arWallet.error)+'</p>':!scope?'<p>Привяжи Minecraft в настройках, чтобы увидеть баланс и покупки.</p>':model?'<span class="label">Доступно в банке</span><div class="cm-order-balance">'+E(currencyLabel(model.balance))+'</div>'+(model.walletStatus&&model.walletStatus!=='ACTIVE'?'<p>Операции по счёту ограничены.</p>':''):'<p>Запрашиваем игровой баланс…</p>')+'</div>'
  +(model?'<p class="hint">'+(pending?'<strong>Готово к выдаче: '+pending+'</strong>. ':'')+'Зайди в Minecraft под привязанным ником, открой <code>/cmshop</code> и выбери заказ. Предмет останется в списке, если инвентарь заполнен.</p>'
    +(rows.length?V.table(['Предмет','Оплачено','Статус','Дата'],rows):'<p>Заказов за АР ещё нет.</p>'):'')
  +M.link('В лавку','#shop','arrow-right','small')+'</section>';
 return '<header class="page-head"><div><h1>Покупки</h1><p>Заказы и получение предметов в Minecraft.</p></div></header>'+M.accountTabs('orders')+panel
  +'<section class="panel mt cm-shop-ledger"><p>Пополнения CM и прежние операции хранятся отдельно в разделе доната.</p>'+M.link('Донат','#donate','arrow-right','ghost small')+'</section>';
};
function shopGuide(){
 const owner=M.me()?.id||null;
 return '<aside class="cm-shop-ledger" aria-label="Как работает покупка"><p><strong>АР</strong> списываются с игрового счёта. Предметы за АР выдаются через <code>/cmshop</code>. <strong>CM</strong> — отдельный баланс.</p>'
  +M.link(owner?'Мои покупки':'Войти','#'+(owner?'account/orders':'auth/login'),'arrow-right','ghost small')+'</aside>';
}
M.renderers.shop=(...args)=>shopGuide()+previousShop(...args);
M.renderers.cart=(...args)=>shopGuide()+previousCart(...args);
V.after.push(()=>{
 const scope=syncShopScope();
 if(!scope||!shopViewVisible()){clearShopTimer();return;}
 if(!arWallet.checked&&!arWallet.loading)void refreshShopAccount();
 else scheduleShopRefresh();
});
document.addEventListener('visibilitychange',()=>{
 if(shopViewVisible())void refreshShopAccount();
 else clearShopTimer();
});
H['cm-bank-pin']=async()=>{
 const wallet=await Q.request('bank/pin');
 if(!wallet.minecraft)return M.navTo('account/link');
 M.openModal(wallet.pin?'Сменить PIN игрового банка':'Установить PIN игрового банка',
  '<p>PIN нужен для подтверждения перевода и покупки. Используй 4–8 цифр, не пароль от сайта.</p><form data-form="cm-bank-pin">'
  +(wallet.pin?field('Текущий PIN','oldPin','','password','required pattern="[0-9]{4,8}" inputmode="numeric" autocomplete="off"'):'')
  +field('Новый PIN','pin','','password','required pattern="[0-9]{4,8}" inputmode="numeric" autocomplete="new-password"')
  +field('Повтори новый PIN','again','','password','required pattern="[0-9]{4,8}" inputmode="numeric" autocomplete="new-password"')+V.actions('Сохранить PIN')+'</form>');
};
F['cm-bank-pin']=async(form,data)=>{
 const pin=String(data.get('pin')||'');
 if(!/^\d{4,8}$/.test(pin)||new Set(pin).size===1)throw Error('Выбери от 4 до 8 цифр, не все одинаковые.');
 if(pin!==data.get('again'))throw Error('Введённые PIN не совпадают.');
 await Q.request('bank/pin',{pin,oldPin:String(data.get('oldPin')||'')});
 M.closeModal();M.toast('PIN сохранён.');await window.CM71?.refreshWallet?.(true);
};
document.querySelector('[data-cm-skip]')?.addEventListener('click',e=>{
 const target=document.getElementById('view');if(!target)return;
 e.preventDefault();target.setAttribute('tabindex','-1');target.focus();target.scrollIntoView({block:'start'});
});

H['checkout']=()=>{
 if(!M.me()){window.CMAuthReturn?.('cart');return M.navTo('auth/login');}
 const items=M.state.cart.map(x=>({id:x.id,qty:x.qty}));
 if(!items.length)return M.toast('Корзина пуста.',true);
 const currencies=new Set(items.map(x=>M.item(x.id)?.currency));
 if(currencies.size!==1)return M.toast('Покупки за AR и CM нужно оформить отдельно.',true);
 const total=items.reduce((n,x)=>n+(M.item(x.id)?.price||0)*x.qty,0);
 const isAr=currencies.has('AR');
 const contents=JSON.stringify(items.map(x=>[x.id,x.qty]).sort());
 M.openModal('Подтвердить покупку','<p>Подтверди списание: <strong>'+E(isAr?currencyLabel(total):total+' CM')
  +'</strong>. '+(isAr?'Получение в Minecraft: <code>/cmshop</code>.':'Получите предметы в игре.')
  +'</p><form data-form="production-checkout" data-total="'+total+'" data-contents="'+E(contents)+'">'
  +field('PIN игрового банка','pin','','password','required pattern="[0-9]{4,8}" inputmode="numeric" autocomplete="off"')+V.actions('Купить')+'</form>');
};
F['production-checkout']=async(f,d)=>{
 const owner=M.me()?.id;
 const scope=shopScope(M.me());
 if(!owner)throw Error('Войдите в аккаунт.');
 const items=M.state.cart.map(x=>({id:x.id,qty:x.qty}));
 const total=Number(f.dataset.total);
 const isAr=items.every(x=>M.item(x.id)?.currency==='AR');
 if(!items.length||JSON.stringify(items.map(x=>[x.id,x.qty]).sort())!==f.dataset.contents||total!==items.reduce((n,x)=>n+(M.item(x.id)?.price||0)*x.qty,0))
  throw Error('Корзина изменилась. Закрой окно и подтверди покупку ещё раз.');
 const slot='copimine-ar-checkout:'+owner+':'+JSON.stringify([total,items.map(x=>[x.id,x.qty]).sort()]);
 let key=f.dataset.key;
 if(isAr){try{key=sessionStorage.getItem(slot)||key;}catch{}}
 key=key||X.uid('checkout');
 f.dataset.key=key;
 if(isAr){try{sessionStorage.setItem(slot,key);}catch{}}
 const body={items,pin:d.get('pin'),expectedTotal:total,idempotencyKey:key};
 const result=isAr?await shopRequest('ar/checkout',body):await X.request('/checkout',{method:'POST',body});
 if(isAr){try{sessionStorage.removeItem(slot);}catch{}}
 if(M.me()?.id!==owner||(isAr&&shopScope(M.me())!==scope))return;
 M.state.cart=[];M.closeModal();
 M.toast(result.message||'Игровой банк подтвердил покупку.');
 if(isAr){arWallet.data=null;arWallet.error='';arWallet.checked=false;arWallet.signature='';M.navTo('account/orders');void CM71.refreshWallet?.(true);}
 try{await X.refresh();}catch{} // a refresh failure is not a failed payment
};
F['v6-totp-confirm']=async(f,d)=>{const r=await X.request('/auth/totp/confirm',{method:'POST',body:{totp:d.get('totp')}});await Q.reload();M.openModal('Резервные коды 2FA','<p>Сохраните эти одноразовые коды. Повторно они показаны не будут.</p><pre class="production-codes">'+E((r.backupCodes||[]).join('\n'))+'</pre>'+button('Сохранил коды','close','check','primary'));};

const bytes=n=>{if(n==null)return '—';const units=['Б','КБ','МБ','ГБ','ТБ'];let v=Number(n),i=0;while(v>=1024&&i<units.length-1){v/=1024;i++;}return v.toFixed(v>=10||i===0?0:1)+' '+units[i];};
const can=permission=>!X.live?X.canAdmin():X.can(permission);
const releaseStatus={prepared:'Подготовлен',backed_up:'Копия создана',checked:'Проверен',blocked:'Есть ошибки',armed:'Ждёт установки',rollback_armed:'Ждёт отката'};
const ciStatus={pass:'Пройден',fail:'Ошибка',running:'Выполняется',skipped:'Не запускался'};
function spark(points){
 if(!points.length)return '';
 const step=100/Math.max(1,points.length-1);
 // Шкала 15–20 TPS: иначе ровные 20 рисуют линию по самому краю и график выглядит пустым.
 const y=t=>{const v=Math.min(20,Math.max(15,Number(t.tps)||0));return (8+(20-v)/5*20).toFixed(2);};
 const line=points.map((p,i)=>(i?'L':'M')+(i*step).toFixed(2)+' '+y(p)).join(' ');
 const tps=points.map(p=>Number(p.tps)||0),last=tps[tps.length-1];
 const lows=points.map(p=>p.low!=null?Number(p.low):Number(p.tps)||0);
 const cpu=points.map(p=>p.cpu).filter(v=>v!=null).map(Number);
 // CPU игры рисуем по его собственной шкале: 8% и 80% надо различать глазом.
 const cpuMax=cpu.length?Math.max(10,Math.ceil(Math.max(...cpu)/10)*10):0;
 const cpuLine=cpuMax?points.map((p,i)=>(i?'L':'M')+(i*step).toFixed(2)+' '+(28-Math.min(cpuMax,Math.max(0,Number(p.cpu)||0))/cpuMax*20).toFixed(2)).join(' '):'';
 return '<svg class="v6-spark" viewBox="0 0 100 30" preserveAspectRatio="none" width="100%" height="90" role="img" aria-label="TPS за последние '+points.length+' минут: от '+Math.min(...lows).toFixed(1)+' до '+Math.max(...tps).toFixed(1)+'">'
  +'<line x1="0" y1="8" x2="100" y2="8" class="v6-spark-grid" vector-effect="non-scaling-stroke"/>'
  +'<line x1="0" y1="28" x2="100" y2="28" class="v6-spark-grid" vector-effect="non-scaling-stroke"/>'
  +(cpuLine?'<path d="'+cpuLine+'" fill="none" stroke="#7aa6c9" stroke-width="1.2" opacity=".9" vector-effect="non-scaling-stroke"/>':'')
  +'<path d="'+line+'" fill="none" stroke="currentColor" stroke-width="1.8" vector-effect="non-scaling-stroke"/>'
  +'</svg>'
  +'<p class="hint v6-spark-legend">TPS сейчас '+last.toFixed(1)+' · минимум '+Math.min(...lows).toFixed(1)+' · максимум '+Math.max(...tps).toFixed(1)
  +(cpuMax?' · <span class="v6-spark-cpu">CPU игры</span> до '+Math.max(...cpu).toFixed(0)+'% из '+cpuMax+'% на шкале':'')+' за '+points.length+' минут</p>';
}
P.refreshMonitor=async()=>{P.monitor=await X.request('/admin/monitor');};
P.refreshReleases=async()=>{P.releases=await X.request('/admin/releases');};

W.adminExtensions.monitor=()=>healthBar('monitor',P.health&&!P.health.error?P.health.game||{}:{})+'<div id="v6-monitor-body">'+monitorBody()+'</div>';

function monitorBody(){
 if(!can('server.monitor'))return M.empty('Нужны права администратора','Мониторинг доступен администраторам и владельцу.','lock');
 const r=P.monitor;
 if(!r)return '<section class="panel" role="status"><h2>Мониторинг сервера</h2><p>Загружаем последний замер. Сборщик пишет его раз в полминуты, а панель подставляет свежие данные без перезагрузки страницы.</p></section>';
 if(r.error)return '<section class="panel"><h2>Мониторинг сервера</h2><p class="hint">'+E(r.error)+'</p><div class="actions mt">'+button('Повторить','production-monitor-refresh','refresh','ghost small')+'</div></section>';
 const s=r.sample;
 if(!s)return '<section class="panel"><h2>Замеров пока нет</h2><p class="hint">Сборщик запускается вместе с сайтом. Первый замер появится в течение тридцати секунд.</p><div class="actions mt">'+button('Обновить','production-monitor-refresh','refresh','ghost small')+'</div></section>';
 const process=s.host?.process||{},system=s.host?.system||{},db=s.database||{},errors=s.errors||{};
 const worlds=s.worlds||[],history=r.history||[];
 const ages=r.stale==null?'—':r.stale<120?r.stale+' сек назад':Math.round(r.stale/60)+' мин назад';
 return '<div class="v6-server-summary v6-server-summary-4">'
  +metric('TPS',s.tps==null?'—':Number(s.tps).toFixed(1))
  +metric('MSPT',s.mspt==null?'—':Number(s.mspt).toFixed(2)+' мс')
  +metric('Игроков онлайн',s.players)
  +metric('Служба',process.activeState==='active'?'Работает':E(process.activeState||'Нет данных'))
  +'</div>'
  +'<section class="panel mt"><div class="panel-head"><div><h2>TPS и задержка тика</h2><p class="hint">Замер '+(s.sampled_s?M.date(s.sampled_s*1000,true):'—')+' · обновляется на месте, замер раз в '+Math.round(r.intervalSeconds||3)+' сек · '+'<span id="v6-monitor-age">'+ages+'</span>'+(r.stale>300?' · сборщик молчит':'')+' · зелёная линия — TPS, синяя — загрузка игры</p></div>'+button('Обновить','production-monitor-refresh','refresh','ghost small')+'</div>'+spark(history)+'</section>'
  +'<div class="admin-grid mt">'
  +'<section class="panel"><h2>Память и диск</h2>'+V.table(['Показатель','Значение'],[
    ['Память сервера, всего',bytes(system.memoryTotal)],
    ['Занято на сервере',bytes(system.memoryUsed)+(system.memoryPercent!=null?' · '+system.memoryPercent+'%':'')],
    ['Процесс Minecraft',bytes(process.memoryBytes)],
    ['Свободно на диске',bytes(system.disk?.free)+(system.disk?' · занято '+system.disk.percent+'%':'')],
    ['Загрузка CPU',(system.load||[]).map(x=>x.toFixed(2)).join(' / ')||'—'],
    ['Ядер',system.cpuCount??'—'],
    ['Аптайм сервера',system.uptimeSeconds!=null?Math.floor(system.uptimeSeconds/86400)+' д '+Math.floor(system.uptimeSeconds%86400/3600)+' ч':'—'],
    ['Перезапусков службы',process.restarts??'—'],
    ['Служба запущена',E(process.startedAt||'—')]
  ])+'</section>'
  +'<section class="panel"><h2>База сайта</h2>'+V.table(['Показатель','Значение'],[
    ['Движок',db.engine==='postgresql'?'PostgreSQL':'SQLite (тест)'],
    ['Доступна',db.ok===false?'Нет':db.engine==='postgresql'?'Да':'—'],
    ['Соединений',db.connections!=null?db.connections+' из '+(db.maxConnections??'—'):'—'],
    ['Самое старое соединение',db.oldestSeconds!=null?db.oldestSeconds+' сек':'—'],
    ['Размер',bytes(db.bytes)]
  ])+'</section></div>'
  +'<section class="panel mt"><h2>Нагрузка по мирам</h2>'+(worlds.length?V.table(['Мир','Измерение','Загружено чанков'],worlds.map(w=>[E(w.name||'—'),E(w.dimension||'—'),w.chunks??'—'])):M.empty('Нет данных по мирам','Ответ игрового моста не содержит списка миров.','map'))+'<p class="hint mt">Количество сущностей игровой сервер пока не отдаёт: плагин-мост его не считает. Показаны загруженные чанки.</p></section>'
  +'<section class="panel mt"><h2>Ошибки плагинов</h2>'+(errors.available?(errors.count?V.table(['Источник','Предупреждений и ошибок'],Object.entries(errors.bySource||{}).sort((a,b)=>b[1]-a[1]).map(([k,v])=>[E(k),v]))+(errors.samples||[]).length?'<pre class="v6-log-samples">'+errors.samples.map(l=>E(l)).join('\n')+'</pre>':'':'<p class="hint">В последних '+errors.tail+' строках журнала предупреждений нет.</p>'):'<p class="hint">Журнал игры недоступен для чтения.</p>')+'</section>'
  +'<section class="panel mt"><h2>Плагины</h2><p class="hint">Версии читаются из установленных jar при каждом замере: '+s.plugins+' шт. Полный список с контрольными суммами — в разделе «Релизы».</p></section>'
  +'<section class="panel mt"><div class="panel-head"><div><h2>Журнал нагрузки</h2><p class="hint">Просадки TPS ниже 18 или тик дольше 40 мс. Рядом — что было в этот момент.</p></div></div>'+incidentsTable(r.incidents||[])+'</section>'
  +'<section class="panel mt"><div class="panel-head"><div><h2>Интервал замера</h2><p class="hint">Сборщик пишет замер с этой частотой, панель подтягивает его без перезагрузки страницы.</p></div></div>'
  +'<form data-form="production-monitor-interval" class="v6-inline-form">'+field('Секунды','seconds',String(r.intervalSeconds||3),'number','min="2" max="300" required step="1"')+V.actions('Сохранить интервал')+'</form></section>';
}

function incidentsTable(list){
 if(!list.length)return '<p class="hint">За сутки просадок не было.</p>';
 return V.table(['Начало','Длительность','TPS','Тик','Игроков','CPU игры'],list.slice().reverse().map(x=>[
  M.date(x.from*1000,true),
  Math.max(1,x.to-x.from)+' сек',
  x.tps==null?'—':Number(x.tps).toFixed(1),
  x.mspt==null?'—':Number(x.mspt).toFixed(0)+' мс',
  x.players??'—',
  x.cpu==null?'—':Number(x.cpu).toFixed(0)+'%'
 ]));
}

W.adminExtensions.releases=()=>{
 if(!can('release.manage'))return M.empty('Нужен доступ владельца','Управление релизами доступно только владельцу: установка меняет игровой сервер.','lock');
 const r=P.releases;
 if(!r)return '<section class="panel" role="status"><h2>Центр управления релизами</h2><p>Читаем установленные плагины и контрольные суммы.</p></section>';
 if(r.error)return '<section class="panel"><h2>Центр управления релизами</h2><p class="hint">'+E(r.error)+'</p><div class="actions mt">'+button('Повторить','production-release-refresh','refresh','ghost small')+'</div></section>';
 const i=r.installed||{},plugins=i.plugins||[],staging=r.staging||[],ci=i.ci||null;
 if(r.canDeploy===false||i.platform==='Fabric'){
  const history=(r.releases||[]).map(row=>[E(row.version),E(releaseStatus[row.status]||row.status||'—'),E(row.actor_name||'—'),E(row.reason||'—')]);
  return '<section class="panel cm-admin-integrations"><div class="panel-head"><h2>Сборка Fabric</h2>'+button('Обновить','production-release-refresh','refresh','ghost small')+'</div>'
   +V.table(['Параметр','Фактическое состояние'],[['Платформа','Fabric'],['Minecraft',E(i.minecraft||'—')],['Версия сборки',E(i.build||'—')],['Источник',i.verifiedByGame?'Подтверждена игровым сервером':'Игровой сервер не подтвердил версию']])
   +'<p class="hint">'+E(r.reason||'Установка Fabric через сайт недоступна. Обновляй сборку отдельным проверенным релизом на сервере.')+'</p></section>'
   +(history.length?'<section class="panel mt"><h2>Журнал версий</h2>'+V.table(['Версия','Состояние','Кто','Причина'],history)+'</section>':'');
 }
 const rows=(r.releases||[]).map(x=>{
  const id=E(x.id),state=releaseStatus[x.status]||x.status;
  const actions=(x.status==='blocked'?'':M.btn('Копия','production-release-backup','package','small','data-id="'+id+'"'))+(x.status==='prepared'||x.status==='blocked'?M.btn('Проверить','production-release-check','check','small','data-id="'+id+'"'):'')+(x.status==='checked'?M.btn('Установить','production-release-apply','server','small','data-id="'+id+'"'):'')+(x.backup?.jars?M.btn('Откатить','production-release-rollback','undo','small','data-id="'+id+'"'):'');
  return [E(x.version)+'<small>'+M.date(x.created_s*1000,true)+'</small>',M.pill(state,x.status==='blocked'?'danger':x.status==='armed'||x.status==='rollback_armed'?'':'green'),E(x.actor_name),E(x.reason||''),actions||'—'];
 });
 return '<section class="panel"><h2>Что установлено</h2>'+V.table(['Показатель','Значение'],[
   ['Коммит GitHub',i.commit?E(i.commit)+(i.commitSource?' <small>'+E(i.commitSource)+'</small>':''):'<span class="hint">не указан</span>'],
   ['Результат CI',ci?M.pill(ciStatus[ci.status]||ci.status,ci.status==='pass'?'green':ci.status==='fail'?'danger':'')+(ci.url?' '+M.link('Сборка',''+E(ci.url),'arrow-up-right','small'):''):'<span class="hint">не указан</span>'],
   ['Paper',E(i.paper||'—')],
   ['Minecraft',E(i.minecraft||'—')],
   ['Плагинов',plugins.length]
  ])+'<div class="actions mt">'+button('Обновить','production-release-refresh','refresh','ghost small')+button('Указать коммит и CI','production-release-report','edit','ghost small')+'</div><p class="hint mt">Коммит и CI берутся из данных деплоя: сайт не является git-репозиторием на сервере и не может узнать их сам.</p></section>'
  +'<section class="panel mt"><div class="panel-head"><div><h2>Установленные плагины</h2><p class="hint">Версии и SHA-256 читаются с диска.</p></div></div>'
  +V.table(['Плагин','Версия','API','Размер','SHA-256'],plugins.map(p=>[E(p.name)+'<small>'+E(p.file)+'</small>',E(p.version||'—'),E(p.apiVersion||'—'),bytes(p.size),'<code>'+E((p.sha256||'').slice(0,16))+'</code>']))+'</section>'
  +'<section class="panel mt"><div class="panel-head"><div><h2>Заготовка обновления</h2><p class="hint">Файлы из '+E(r.stagingPath||'')+'</p></div>'+button('Подготовить обновление','production-release-new','plus','primary small')+'</div>'
  +(staging.length?V.table(['Файл','Плагин','Версия','Проверка'],staging.map(p=>[E(p.file),E(p.name),E(p.version||'—'),p.expected?(p.verified?M.pill('Совпадает','green'):M.pill('Не совпадает','danger')):M.pill('Нет .sha256','')])):'<p class="hint">Каталог пуст. Положи новые jar в каталог заготовки на сервере — тогда кнопка соберёт из них релиз.</p>')+'</section>'
  +'<section class="panel mt"><h2>Релизы</h2>'+(rows.length?V.table(['Версия','Статус','Автор','Причина','Действия'],rows):M.empty('Релизов ещё не было','Подготовка, резервная копия и проверка выполняются по шагам.','history'))+'</section>'
  +'<section class="panel mt"><h2>Как применяется установка</h2><p class="hint">Кнопка «Установить» требует ввести слово подтверждения и создаёт задание. Файлы плагинов меняет отдельная команда на сервере от root — веб-приложение не имеет права писать в каталог плагинов, поэтому одно нажатие не может ничего сломать. Перед заменой команда сохраняет прежние jar и проверяет SHA-256.</p><pre class="v6-log-samples">'+E(r.installCommand||'')+'&lt;id&gt;</pre></section>';
};

H['production-monitor-refresh']=async()=>{try{await P.refreshMonitor();paintMonitor();M.toast('Данные обновлены.');}catch(e){M.toast(e.message,true);}};
F['production-monitor-interval']=async(f,d)=>{
 await X.request('/admin/monitor/interval',{method:'POST',body:{seconds:Number(d.get('seconds'))}});
 await P.refreshMonitor();
 paintMonitor();
 P.monitorLive();
 M.toast('Интервал сохранён: '+(P.monitor?.intervalSeconds||d.get('seconds'))+' сек.');
};

// Метрики обновляются на месте: страница не перерисовывается целиком.
let monitorTimer=0,ageTimer=0;
function paintMonitor(){
 const host=document.getElementById('v6-monitor-body');
 if(!host)return false;
 host.innerHTML=monitorBody();
 return true;
}
P.monitorStop=()=>{clearInterval(monitorTimer);clearInterval(ageTimer);monitorTimer=0;ageTimer=0;};
P.monitorLive=()=>{
 clearInterval(monitorTimer);clearInterval(ageTimer);
 // «N сек назад» тикает каждую секунду, но сам блок не перерисовывается.
 ageTimer=setInterval(()=>{
  const node=document.getElementById('v6-monitor-age'),stamp=P.monitor?.sample?.sampled_s;
  if(!node)return clearInterval(ageTimer);
  if(stamp)node.textContent=Math.max(0,Math.round(Date.now()/1000-stamp))+' сек назад';
 },1000);
 const tick=async()=>{
  if(document.hidden||!document.getElementById('v6-monitor-body'))return;
  // Перерисовываем только когда пришёл новый замер, чтобы блок не мигал.
  const before=P.monitor?.sample?.id;
  try{await P.refreshMonitor();if(P.monitor?.sample?.id!==before)paintMonitor();}catch{}
 };
 // Опрос с той же частотой, с какой сборщик пишет замер.
 const seconds=Math.max(2,Number(P.monitor?.intervalSeconds)||3);
 monitorTimer=setInterval(tick,seconds*1000);
};
H['production-release-refresh']=async()=>{try{await P.refreshReleases();M.render();M.toast('Данные обновлены.');}catch(e){M.toast(e.message,true);}};
H['production-release-new']=()=>M.openModal('Подготовить обновление','<p>Шаги выполнятся по порядку: релиз → резервная копия плагинов и базы → проверка совместимости. Установка запускается отдельно и только словом подтверждения.</p><form data-form="production-release">'+field('Версия','version','','text','required pattern="[0-9A-Za-z._-]{3,40}" placeholder="2026.10.28-1"')+field('Причина','reason','','text','required minlength="3" maxlength="240"')+V.actions('Подготовить, сохранить копию и проверить')+'</form>');
F['production-release']=async(f,d)=>{
 await X.request('/admin/releases',{method:'POST',body:{version:d.get('version'),reason:d.get('reason')}});
 const list=await X.request('/admin/releases'),latest=(list.releases||[])[0];
 if(!latest)throw Error('Релиз не создан.');
 await X.request('/admin/releases/'+encodeURIComponent(latest.id)+'/backup',{method:'POST',body:{}});
 const check=await X.request('/admin/releases/'+encodeURIComponent(latest.id)+'/check',{method:'POST',body:{}});
 await P.refreshReleases();M.closeModal();M.render();
 M.toast(check.ok?'Обновление проверено. Можно устанавливать.':'Проверка нашла проблемы: установка заблокирована.',!check.ok);
};
H['production-release-backup']=async b=>{try{await X.request('/admin/releases/'+encodeURIComponent(b.dataset.id)+'/backup',{method:'POST',body:{}});await P.refreshReleases();M.render();M.toast('Резервная копия создана.');}catch(e){M.toast(e.message,true);}};
H['production-release-check']=async b=>{try{const r=await X.request('/admin/releases/'+encodeURIComponent(b.dataset.id)+'/check',{method:'POST',body:{}});await P.refreshReleases();M.render();M.toast(r.ok?'Совместимость подтверждена.':'Установка заблокирована: есть ошибки проверки.',!r.ok);}catch(e){M.toast(e.message,true);}};
H['production-release-apply']=b=>M.openModal('Установить обновление','<p>Будут заменены файлы плагинов и перезапущен игровой сервер. Перед заменой сохраняются прежние jar, откат доступен в этом же списке.</p><form data-form="production-release-apply"><input type="hidden" name="id" value="'+E(b.dataset.id)+'">'+field('Введите УСТАНОВИТЬ','confirm','','text','required autocomplete="off" placeholder="УСТАНОВИТЬ"')+field('Причина','reason','','text','required minlength="3" maxlength="240"')+V.actions('Создать задание на установку')+'</form>');
F['production-release-apply']=async(f,d)=>{const r=await X.request('/admin/releases/'+encodeURIComponent(d.get('id'))+'/apply',{method:'POST',body:{confirm:d.get('confirm'),reason:d.get('reason')}});await P.refreshReleases();M.closeModal();M.render();M.toast('Задание создано. Запуск: '+r.command);};
H['production-release-rollback']=b=>M.openModal('Откатить релиз','<p>Плагины вернутся к резервной копии этого релиза. Файлы и база не удаляются.</p><form data-form="production-release-rollback"><input type="hidden" name="id" value="'+E(b.dataset.id)+'">'+field('Введите ОТКАТИТЬ','confirm','','text','required autocomplete="off" placeholder="ОТКАТИТЬ"')+field('Причина','reason','','text','required minlength="3" maxlength="240"')+V.actions('Создать задание на откат')+'</form>');
F['production-release-rollback']=async(f,d)=>{const r=await X.request('/admin/releases/'+encodeURIComponent(d.get('id'))+'/rollback',{method:'POST',body:{confirm:d.get('confirm'),reason:d.get('reason')}});await P.refreshReleases();M.closeModal();M.render();M.toast('Задание на откат создано. Запуск: '+r.command);};
H['production-release-report']=()=>{const i=P.releases?.installed||{},ci=i.ci||{};M.openModal('Коммит и результат CI','<form data-form="production-release-report">'+field('Коммит GitHub','commit',i.commit||'','text','pattern="[0-9a-fA-F]{7,40}" autocomplete="off" placeholder="a90108f"')+V.select('Результат CI','status',[['pass','Пройден'],['fail','Ошибка'],['running','Выполняется'],['skipped','Не запускался']],ci.status||'skipped')+field('Ссылка на сборку','url',ci.url||'','url','maxlength="500"')+field('Кто сообщил','source',i.commitSource||'deploy','text','maxlength="40"')+V.actions('Сохранить')+'</form>');};
F['production-release-report']=async(f,d)=>{const ci={status:d.get('status'),url:d.get('url')||''};await X.request('/admin/releases/report',{method:'POST',body:{commit:d.get('commit'),source:d.get('source')||'deploy',ci}});await P.refreshReleases();M.closeModal();M.render();M.toast('Данные о коммите сохранены.');};

V.after.push((page,tab)=>{
 document.querySelectorAll('.v7-reviewbar,.v7-test-hint,.v7-local-mail-note,[data-action="v7-feedback"],[data-action="v7-review-options"]').forEach(n=>n.remove());
 const send=document.getElementById('v71-send-error');
 if(send&&!document.getElementById('production-bank-pin'))send.insertAdjacentHTML('beforebegin',field('PIN игрового банка','pin','','password','id="production-bank-pin" inputmode="numeric" pattern="[0-9]{4,8}" autocomplete="off" required'));
 if(page==='admin'&&tab==='players'){
  document.querySelectorAll('.cm73-inventory').forEach(n=>{if(P.capabilities?.inventoryView!==false&&!n.querySelector('[data-action="production-inventory-refresh"]'))n.querySelector('.cm73-inventory-head')?.insertAdjacentHTML('beforeend',button('Обновить из игры','production-inventory-refresh','refresh','small').replace('data-action="production-inventory-refresh"','data-action="production-inventory-refresh" data-player="'+E(n.dataset.player)+'"'));});
 }
 // Каждая из этих загрузок заканчивается M.render(), поэтому повторный запрос
 // запускается только когда данных ещё нет — иначе страница рендерится по кругу.
 const owner=M.me()?.id||null;if(owner!==P.healthOwner){P.healthOwner=owner;P.health=null;P.capabilities=null;P.monitor=null;P.releases=null;}
 if(page==='admin'&&!P.health&&!P.loading){P.loading=true;P.refreshHealth().catch(()=>{P.health={error:true,checkedAt:Date.now()};}).finally(()=>{P.loading=false;M.render();});}
 if(page==='admin'&&tab==='monitor'&&!P.monitor&&!P.monitorLoad){P.monitorLoad=true;P.refreshMonitor().then(()=>{if(!paintMonitor())M.render();}).catch(e=>{P.monitor={sample:null,history:[],error:e.message};M.render();}).finally(()=>P.monitorLoad=false);}
 if(page==='admin'&&tab==='monitor')P.monitorLive();else P.monitorStop();
 if(page==='admin'&&tab==='releases'&&!P.releases&&!P.releasesLoad){P.releasesLoad=true;P.refreshReleases().then(()=>M.render()).catch(e=>{P.releases={error:e.message,installed:{},staging:[],releases:[]};}).finally(()=>P.releasesLoad=false);}
});
})();
