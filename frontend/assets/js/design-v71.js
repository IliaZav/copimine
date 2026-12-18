/* CopiMine v7.1. Design direction: the supplied v5, not a new template.
   This layer owns public navigation, account surfaces and interaction feedback.
   Review data is deliberately separated from any production Minecraft server. */
(function(){
'use strict';
const M=CM,V=CMV4,W=CM5,X=CM6,Q=CMReview,E=M.esc,R=M.renderers,H=M.handlers,F=M.forms,s=()=>M.state;
const A=window.CM71={};
A.help=text=>`<button class="v7-help" type="button" data-help="${E(text)}" aria-label="${E(text)}">?</button>`;
A.heading=(name,desc='',action='')=>`<div class="v71-page-head"><div><h1>${name}</h1>${desc?`<p>${desc}</p>`:''}</div>${action}</div>`;
A.clean=(html,selector='')=>{const t=document.createElement('template');t.innerHTML=html;const root=selector?t.content.querySelector(selector):t.content;if(!root)return html;root.querySelectorAll('.page-head,.v7-page-heading,.admin-heading,.v7-admin-heading,.v7-email-nudge').forEach(n=>n.remove());[...root.children].filter(n=>n.matches('nav.tabs,nav.v71-tabs,.tabs,.subtabs,.sub-tabs')).forEach(n=>n.remove());return root.innerHTML!==undefined?root.innerHTML:[...root.childNodes].map(n=>n.outerHTML||n.textContent).join('');};
A.publicPlayer=p=>E(p?.displayName||p?.name||'');
A.tabs=(base,items,active)=>`<nav class="v71-tabs" aria-label="Разделы кабинета">${items.map(([key,label,ic])=>`<a href="#${base}/${key}" class="${active===key?'active':''}" ${active===key?'aria-current="page"':''}>${icon(ic)}<span>${label}</span></a>`).join('')}</nav>`;
Object.assign(CMIcons,{
 bell:'<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4"/>',
 send:'<path d="m21 3-7 18-3-8-8-3 18-7Z"/><path d="m11 13 10-10"/>',
 transfer:'<path d="M4 7h16m-4-4 4 4-4 4M20 17H4m4-4-4 4 4 4"/>',
 vote:'<path d="m8 3 7 1 1 7-7-1-1-7ZM6 12H4v9h16v-9h-2M8 16h8"/>',
 bank:'<path d="m3 9 9-6 9 6H3Zm1 12h16M6 10v8m6-8v8m6-8v8"/>',
 eye:'<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/>',
 'arrow-left':'<path d="M20 12H4m6-6-6 6 6 6"/>',
 'chevron-down':'<path d="m6 9 6 6 6-6"/>',
 'log-out':'<path d="M10 3H4v18h6m4-14 5 5-5 5M9 12h12"/>',
 heart:'<path d="M20 5c-3-3-6-1-8 1-2-2-5-4-8-1-5 5 4 12 8 15 4-3 13-10 8-15Z"/>',
 sliders:'<path d="M4 7h7m4 0h5M4 17h3m4 0h9M11 4v6M7 14v6"/>',
 folder:'<path d="M3 6h7l2 3h9v11H3V6Z"/>',
 'check-circle':'<circle cx="12" cy="12" r="9"/><path d="m8 12 3 3 5-6"/>',
 'arrow-down-left':'<path d="M18 6 6 18M6 8v10h10"/>',
 'arrow-up-right':'<path d="M6 18 18 6M8 6h10v10"/>'
});
header=function(active){
 const p=M.me(),count=s().cart.reduce((n,x)=>n+x.qty,0),unread=A.unreadCount?A.unreadCount():0;
 const menu=p?`<div class="v71-user-menu"><button type="button" class="v71-user-trigger" data-action="v71-user-menu" aria-haspopup="menu" aria-expanded="false" aria-label="Меню аккаунта">${W.head(p,28)}<span>${A.publicPlayer(p)}</span>${icon('chevron-down')}</button><div class="v71-user-popover" role="menu" hidden><div class="v71-popover-user"><strong>${A.publicPlayer(p)}</strong><small>${E(Q.user?.email||'Почта не привязана')}</small></div><a role="menuitem" href="#account">${icon('user')}Личный кабинет</a><a role="menuitem" href="#account/transfers">${icon('transfer')}Переводы АР</a><a role="menuitem" href="#settings/profile">${icon('settings')}Настройки</a>${X.canAdmin()?`<a role="menuitem" href="#admin/overview">${icon('sliders')}Управление</a>`:''}<button role="menuitem" type="button" class="v71-exit-link" data-action="logout">${icon('log-out')}Выйти</button></div></div>`:`<a class="btn ghost login-link" href="#auth/login">Войти</a>`;
 return `<div class="container"><header class="site-header"><a class="brand" href="#home" aria-label="CopiMine"><img class="wordmark" src="${M.asset('assets/img/logo.webp')}" alt="CopiMine" width="166" height="34"></a><nav class="site-nav" aria-label="Основное меню">${[['home','Главная'],['shop','Магазин'],['donate','Донат'],['map','Карта']].map(([id,name])=>`<a href="#${id}" class="${active===id?'active':''}" ${active===id?'aria-current="page"':''}>${name}</a>`).join('')}</nav><div class="header-actions">${p?`<button type="button" class="v71-notification-button icon-btn" data-action="v71-notifications" aria-label="Уведомления${unread?': '+unread:''}" title="Уведомления">${icon('bell')}${unread?`<b>${unread}</b>`:''}</button>`:''}<a href="#cart" class="v7-cart-link" title="Корзина" aria-label="Корзина">${icon('bag')}<span data-cart-count ${!count?'hidden':''}>${count}</span></a>${menu}${p?`<button type="button" class="icon-btn v71-header-exit" data-action="logout" title="Выйти" aria-label="Выйти">${icon('log-out')}</button>`:''}${M.btn('Играть','play','play','primary')}<button class="icon-btn v7-menu-toggle" type="button" data-action="v7-menu" aria-label="Открыть меню">${icon('menu')}</button></div></header></div>`;
};
dock=function(){return `<div class="v7-reviewbar v71-reviewbar"><span><i></i>v7.1 <b>Локальный просмотр</b></span><span id="v7-save-status" data-status="${Q.status}">${({saved:'Сохранено',saving:'Сохраняем',error:'Не сохранено',offline:'Автономный просмотр'}[Q.status]||'Загружаем')}</span><div><a href="#inbox">${icon('mail')}Тестовая почта</a><button type="button" data-action="v7-feedback">${icon('edit')}Записать правку</button></div></div>`;};
footer=function(){return `<footer class="site-footer v71-footer"><a href="#home" class="v71-footer-logo"><img src="${M.asset('assets/img/logo.webp')}" alt="CopiMine"><small>Выживание, экономика и выборы.</small></a><div class="links"><a href="#rules">Правила</a><a href="#account/support">Помощь</a><button type="button" data-action="discord">Discord</button><button type="button" data-action="v6-cookies">Cookies</button></div><small>Не связан с Mojang и Microsoft.</small></footer>`;};
H['v71-user-menu']=b=>{const menu=document.querySelector('.v71-user-popover'),open=b.getAttribute('aria-expanded')==='true';b.setAttribute('aria-expanded',String(!open));menu.hidden=open;if(!open)menu.querySelector('a')?.focus({preventScroll:true});};
function closeUserMenu(){const menu=document.querySelector('.v71-user-popover');if(menu)menu.hidden=true;document.querySelector('.v71-user-trigger')?.setAttribute('aria-expanded','false');}
document.addEventListener('click',e=>{if(!e.target.closest('.v71-user-menu'))closeUserMenu();});
document.addEventListener('keydown',e=>{if(e.key==='Escape'){const open=document.querySelector('.v71-user-trigger')?.getAttribute('aria-expanded')==='true';closeUserMenu();if(open)document.querySelector('.v71-user-trigger')?.focus();}if(e.target.closest('.v71-user-popover')&&['ArrowDown','ArrowUp','Home','End'].includes(e.key)){e.preventDefault();const list=[...e.target.closest('.v71-user-popover').querySelectorAll('[role="menuitem"]')],i=list.indexOf(e.target);list[e.key==='Home'?0:e.key==='End'?list.length-1:(i+(e.key==='ArrowDown'?1:-1)+list.length)%list.length]?.focus();}});
H.logout=()=>{if(s().reviewPersonal?.confirmExit===false)return H['logout-commit']();return M.openModal('Выйти из аккаунта?',`<div class="v71-confirm-identity">${W.head(M.me(),48)}<div><strong>${A.publicPlayer(M.me())}</strong><p>Профиль, покупки и привязки останутся.</p></div></div><div class="v71-dialog-actions">${M.btn('Остаться','close','','ghost')}${M.btn('Выйти','logout-commit','log-out','v71-danger')}</div>`)};
H['v7-menu']=()=>M.openModal('Меню',`<nav class="v7-mobile-menu">${[['home','Главная','home'],['shop','Магазин','bag'],['donate','Донат','heart'],['map','Карта','map'],['rules','Правила','shield'],[M.me()?'account':'auth/login',M.me()?'Личный кабинет':'Войти','user']].map(([href,label,ic])=>`<a href="#${href}">${icon(ic)}${label}${icon('arrow-right')}</a>`).join('')}${X.canAdmin()?`<a href="#admin/overview">${icon('sliders')}Управление</a>`:''}</nav>`);
// Public event promotion was explicitly removed by the owner.
delete R.event;

function gallery(){const a=s().gallery.filter(x=>x.published).sort((a,b)=>(a.position||0)-(b.position||0));if(!a.length)return'';return`<section class="section gallery-section" aria-label="Галерея CopiMine"><div class="section-head"><div><h2>Кадры проекта</h2><p class="mt12">Открой кадр, чтобы рассмотреть детали.</p></div><div class="gallery-meta"><span class="tag green">${icon('images')}${a.length} фото</span></div></div><div class="photo-wall">${a.map((item,i)=>`<button class="gallery-card ${i===0?'featured':''} ${item.id.startsWith('map-')?'map-card':''}" data-action="gallery-open" data-id="${item.id}" aria-label="Открыть ${E(item.title)}"><img src="${M.asset(item.src)}" alt="${E(item.alt)}" loading="lazy" draggable="false"><span class="gallery-caption"><strong>${E(item.title)}</strong><span>${E(item.caption)}</span></span><span class="gallery-enlarge">${icon('fullscreen')}</span></button>`).join('')}</div></section>`;}

R.home=()=>`<section class="hero v71-hero"><img class="hero-photo" src="${M.asset('assets/img/world.webp')}" alt="Вечерний пейзаж CopiMine" fetchpriority="high"><div class="hero-copy"><h1>Строй. Торгуй.
Играй с друзьями.</h1><p>Minecraft-сервер с экономикой, выборами и своими предметами. Построй дом, открой лавку и найди своих.</p><div class="actions">${M.btn('Начать играть','play','play','primary large')}${M.link('В магазин','#shop','bag','large')}</div><button class="ip-copy" data-action="copy-ip" aria-label="Скопировать IP сервера"><span><small>Адрес сервера</small><strong>${E(s().config.serverIp)}</strong></span>${icon('copy')}</button></div></section><div class="intro-rail"><a href="#map">${icon('map')}<div><strong>Карта</strong><small>Метки и общие территории</small></div>${icon('arrow-up-right','push-right')}</a><a href="#rules">${icon('shield')}<div><strong>Правила</strong><small>Что нужно знать перед входом</small></div>${icon('arrow-up-right','push-right')}</a><button data-action="discord">${icon('discord')}<div><strong>Discord</strong><small>Общение и помощь</small></div>${icon('arrow-up-right','push-right')}</button></div><section class="v71-mechanics"><div class="v71-section-heading"><h2>Что есть на сервере</h2><span class="hint">Игровые системы CopiMine</span></div><div class="v71-mechanics-row"><a href="#account/transfers">${icon("bank")}<div><h3>Банк и торговля</h3><p>Переводи АР игрокам. Покупай и продавай предметы.</p></div>${icon("arrow-up-right")}</a><a href="#account/elections">${icon("vote")}<div><h3>Выборы и казна</h3><p>Программы кандидатов, заявки и расходы общей казны.</p></div>${icon("arrow-up-right")}</a><a href="#shop">${icon("bag")}<div><h3>Свои предметы</h3><p>Инструменты и снаряжение с собственными механиками.</p></div>${icon("arrow-up-right")}</a></div></section>${gallery()}<section class="section" style="padding-top:0"><div class="section-head"><div><h2>Предметы</h2><p class="mt12">Инструменты, снаряжение и предметы для путешествий.</p></div><a class="text-link" href="#shop">Весь магазин ${icon('arrow-right')}</a></div><div class="product-grid four">${['return_stone','infinite_torch','pohuy_na_debaffy_amulet','signal_bell'].map(M.item).filter(p=>p?.enabled).map(M.productCard).join('')}</div></section><section class="section home-map-section"><div class="map-teaser"><a class="map-teaser-image" href="#map"><img src="${M.asset('assets/img/map-world.webp')}" alt="Снимок поверхности из сохранения мира" loading="lazy"><span class="image-credit">Фрагмент обычного мира</span></a><div class="map-teaser-copy"><span class="tag green">${icon('clock')}${E(CM6Domain.mapInterval(s().mapSettings.intervalMinutes,s().mapSettings.enabled&&s().mapSettings.autoRefresh!==false))}</span><h2>Посмотри карту</h2><p>Найди место для базы и посмотри, что построили другие. Три мира, переход по координатам и масштабирование.</p><p class="hint">В локальной копии — полный сохранённый снимок из архива миров.</p>${M.link('Открыть карту','#map','arrow-up-right','primary')}</div></div><div class="protect-strip">${icon('shield')}<div><strong>Постройку сломали?</strong><p>Напиши администрации. Проверим историю действий.</p></div>${M.btn('Как подать жалобу','protection','arrow-up-right','ghost small')}</div></section><section class="section" style="padding-top:0"><div class="section-head"><h2>Вопросы перед входом</h2></div><div class="faq-list">${s().faq.filter(x=>x.published).map(x=>`<details><summary>${E(x.question)}${icon('plus')}</summary><p>${E(x.answer)}</p></details>`).join('')}</div></section><section class="discord-band"><div class="discord-identity">${icon('discord')}<div><h2>CopiMine в Discord</h2><p>Договорись об игре, покажи постройку или задай вопрос.</p></div></div><div class="discord-actions">${M.btn('Открыть Discord','discord','arrow-up-right','primary')}</div></section>`;


const inheritedAccount=R.account;
// Вкладок в кабинете много не нужно: всё про деньги и покупки живёт в «Кошельке»,
// Minecraft переехал в настройки. Осталось пять осмысленных пунктов.
// Вкладок в кабинете немного: всё про деньги живёт в «Банке», Minecraft — в настройках.
const accountNav=[['overview','Обзор','user'],['bank','Банк','transfer'],['orders','Покупки','package'],['elections','Выборы','vote'],['treasury','Казна','bank'],['support','Обращения','chat']];
accountTabs=tab=>A.tabs('account',accountNav,tab);M.accountTabs=accountTabs;
A.nudge=()=>Q.hint?`<div class="v7-email-nudge"><div class="v7-connection-icon">${icon('mail')}</div><div><strong>Добавь почту на всякий случай</strong><p>Ещё один способ вернуть доступ, если с входом через VK возникнут проблемы.</p></div>${M.link('Привязать почту','#settings/connections','arrow-right','small')}${M.iconBtn('x','Закрыть','v7-dismiss-hint')}</div>`:'';
function profileSummary(){
 const p=M.me(),linked=p.gameLinkVerified===true,wallet=linked?A.wallet:null;
 const bankPhase=linked?(A.walletState?.()||(wallet?'ready':'loading')):'unlinked';
 const nick=linked?p.minecraftName||p.minecraft_name||p.name:'';
 const profileName=p.displayName||p.name;
 const skin=M.asset(p.skin?.front||'assets/skins/steve-front.png');
 const ar=Number.isSafeInteger(wallet?.balance)&&wallet.balance>=0?wallet.balance:null;
 const cm=typeof p.CM==='number'&&Number.isFinite(p.CM)&&p.CM>=0?p.CM:null;
 const cash=n=>n.toLocaleString('ru-RU');
 const quiet=bankPhase==='error'?'Игровой банк недоступен.':bankPhase==='unlinked'?'Привяжи ник, чтобы увидеть баланс.':'Проверяем баланс в Minecraft.';
 const side=linked
   ? `<div class="cm-player-nick"><span class="cm-status-dot is-ready" aria-hidden="true"></span><span>Связано с Minecraft · <strong>${E(nick)}</strong></span>${M.btn('Скопировать ник','v71-copy-name','copy','ghost small')}</div>`
   : `<div class="cm-player-nick"><span class="cm-status-dot" aria-hidden="true"></span><span>Minecraft пока не привязан</span>${M.link('Привязать Minecraft','#account/link','link','primary small')}</div>`;
 const banking=ar!==null
    ? M.link('Перевести АР','#account/bank?tab=transfer','send','primary small')+M.link('Все операции','#account/bank?tab=history','history','ghost small')
    : bankPhase==='error'?M.btn('Повторить запрос','cm-bank-reload','refresh','small'):bankPhase==='unlinked'?M.link('Привязать Minecraft','#account/link','link','small'):'';
 const transfers=ar!==null&&A.transferRows
   ? A.transferRows((wallet.transfers||[]).slice(0,3),true)
   : '<p class="cm-player-note">'+E(quiet)+'</p>';
 return `<section class="v71-account-cover cm-player-desk" aria-label="Профиль CopiMine">
  <img class="v71-cover-scene" src="${M.asset('assets/img/world.webp')}" alt="">
  <div class="v71-account-intro"><h1>${E(profileName)}</h1>${side}<div class="actions">
  ${linked?M.link('Сменить скин','#settings/profile?section=skin','edit','small'):''}
  ${M.link('Настройки профиля','#settings/profile','settings','ghost small')}
  </div></div><img class="v71-account-skin" src="${skin}" alt="Скин ${E(nick||profileName)}"></section>
  ${accountTabs('overview')}${A.nudge()}
  <div class="cm-player-overview">
   <div class="cm-player-main">
    <section class="cm-player-ledger" aria-labelledby="cm-player-bank">
     <header><h2 id="cm-player-bank">Банк</h2>${linked&&ar!==null?M.link('Открыть банк','#account/bank','arrow-up-right','ghost small'):''}</header>
     <div class="cm-player-accounts">
      <div class="cm-player-account"><span>Игровой счёт</span><strong>${ar===null?'—':cash(ar)+' <small>АР</small>'}</strong>${ar===null?'<p role="status">'+E(quiet)+'</p>':''}</div>
      <div class="cm-player-account cm-player-cm"><span>Донатный счёт</span><strong>${cm===null?'—':cash(cm)+' <small>CM</small>'}</strong><p>Используется в отдельной лавке.</p></div>
     </div>
     ${banking?'<div class="actions cm-player-bank-actions">'+banking+'</div>':''}
    </section>
    <section class="cm-player-journal" aria-labelledby="cm-player-journal">
     <header><h2 id="cm-player-journal">Последние переводы</h2>${ar!==null?M.link('История','#account/bank?tab=history','arrow-right','ghost small'):''}</header>
     ${transfers}
    </section>
   </div>
   <aside class="cm-player-sidebar" aria-label="Игровые действия">
    ${A.pickupSummary?.(p)||''}
    <section class="cm-player-links"><h2>Сервер</h2>
      <a href="#account/elections">${icon('vote')} Выборы ${icon('chevron-right')}</a>
      <a href="#account/treasury">${icon('bank')} Казна ${icon('chevron-right')}</a>
      <a href="#account/support">${icon('chat')} Поддержка ${icon('chevron-right')}</a>
    </section>
   </aside>
  </div>`;
}
R.account=(tab='overview')=>{if(tab==='donations'||tab==='payments'||tab==='orders')tab='bank';
 if(!M.me())return R.auth('login');
 if(['','overview','profile','inventory','balance'].includes(tab))return profileSummary();
 // «Кошелёк» — переводы, покупки и траты на одном экране.
 if(['transfers','transfer','bank','history','wallet','bank'].includes(tab))return A.transferPage();
 const label=accountNav.find(x=>x[0]===tab)?.[1]||'Личный кабинет';
 return A.heading(label,'',M.link('Настройки','#settings/profile','settings','ghost'))+accountTabs(tab)+A.nudge()+`<div class="v71-account-content">${A.clean(inheritedAccount(tab))}</div>`;
};
A.copyPrivateLabel=async(value)=>{
 const text=String(value||'');
 if(!text)return false;
 try{await navigator.clipboard.writeText(text);return true;}catch{}
 const current=document.activeElement,field=document.createElement('textarea');
 field.value=text;field.setAttribute('readonly','');field.style.position='fixed';field.style.left='-10000px';
 const container=document.querySelector('dialog[open]')||document.body;
 container.append(field);field.select();
 try{return document.execCommand('copy')===true;}catch{return false;}
 finally{field.remove();current?.focus?.({preventScroll:true});}
};
H['v71-copy-name']=async()=>{
 const p=M.me();
 if(p?.gameLinkVerified!==true)return;
 const nick=p.minecraftName||p.minecraft_name||p.name;
 const copied=await A.copyPrivateLabel(nick);
 M.toast(copied?'Игровой ник скопирован':'Не удалось скопировать. Ник указан в профиле.');
};
const inheritedSettings=R.settings;
const settingsSections=[['profile','Профиль','user'],['security','Безопасность','shield'],['sessions','Устройства','monitor'],['notifications','Уведомления','bell'],['privacy','Приватность','eye'],['interface','Интерфейс','sliders']];
const pref=()=>s().reviewPersonal||(s().reviewPersonal={});
function toggle(key,label,description,defaultValue=true){return `<div class="v7-setting-row"><div><h3>${label}</h3><p>${description}</p></div><button type="button" role="switch" class="v7-switch" data-action="v71-preference" data-key="${key}" aria-label="${label}" aria-checked="${pref()[key]??defaultValue}"><span></span></button></div>`;}
R.settings=(tab='profile')=>{
 if(!M.me())return R.auth('login');let content='';
 if(tab==='notifications')content=`<section class="v7-settings-section"><h2>О чём сообщать</h2><p class="muted">Важные сообщения о безопасности нельзя отключить.</p>${toggle('notifyTransfers','Входящие переводы','Сумма, отправитель и комментарий в центре уведомлений.')}${toggle('notifyReplies','Ответы поддержки','Новые ответы по твоим обращениям.')}<div class="v71-inline-info">${icon('info')}Настройки сохраняются для твоего аккаунта.</div></section>`;
 else if(tab==='privacy')content=`<section class="v7-settings-section"><h2>Приватность и данные</h2>${toggle('publicProfile','Открытый профиль','Другие игроки смогут видеть имя и общую информацию.')}${toggle('showOnMap','Показывать меня на карте','Только если на сервере разрешены маркеры игроков.',false)}<div class="v7-setting-row"><div><h3>Согласие на cookies</h3><p>Необходимые cookies сохраняют вход. Аналитика — по желанию.</p></div>${M.btn('Настроить','v6-cookies','sliders','small')}</div><div class="v7-setting-row"><div><h3>Твои локальные данные</h3><p>Скачай настройки и историю переводов в JSON.</p></div>${M.btn('Скачать','v71-export-account','download','small')}</div></section>`;
 else if(tab==='interface')content=`<section class="v7-settings-section"><h2>Вид и удобство</h2>${toggle('reduceMotion','Меньше анимаций','Отключить движение. Состояния будут меняться сразу.',false)}${toggle('compactTables','Компактные таблицы','Больше строк на экране без уменьшения текста.',false)}${toggle('confirmExit','Подтверждать выход','Защита от случайного нажатия на кнопку выхода.')}<div class="v7-setting-row"><div><h3>Язык</h3><p>Русский</p></div>${M.pill('Выбран','green')}</div><div class="v7-setting-row"><div><h3>Сбросить настройки интерфейса</h3><p>Аккаунт, контакты и покупки останутся.</p></div>${M.btn('Сбросить','v71-reset-interface','refresh','small')}</div></section>`;
 else {const t=document.createElement('template');t.innerHTML=inheritedSettings(tab);content=t.content.querySelector('.v7-settings-layout>div')?.innerHTML||inheritedSettings(tab);}
 return A.heading('Настройки','Профиль и личные предпочтения.',M.link('В кабинет','#account','arrow-left','ghost'))+`<div class="v71-settings-layout"><aside class="v71-settings-side"><div class="v71-settings-identity">${W.head(M.me(),40)}<div><strong>${A.publicPlayer(M.me())}</strong><small>Твой аккаунт</small></div></div><nav aria-label="Настройки">${settingsSections.map(([key,name,ic])=>`<a class="${tab===key?'active':''}" href="#settings/${key}">${icon(ic)}${name}${icon('chevron-right')}</a>`).join('')}</nav></aside><div class="v71-settings-content">${content}<div class="v71-save-hint">${icon('check-circle')}Переключатели сохраняются сразу. Изменения в формах — по кнопке сохранения.</div></div></div>`;
};
H['v71-preference']=b=>{const key=b.dataset.key,checked=b.getAttribute('aria-checked')==='true';pref()[key]=!checked;b.setAttribute('aria-checked',String(!checked));if(key==='reduceMotion'){s().preferences.motion=checked;document.documentElement.dataset.motion=checked?'on':'off';}if(key==='compactTables')document.body.classList.toggle('v71-compact',!checked);M.save();M.toast('Настройка сохранена');};
H['v71-reset-interface']=()=>M.openModal('Сбросить оформление?',`<p>Сбросятся только анимации, плотность и подтверждение выхода.</p><div class="v71-dialog-actions">${M.btn('Отмена','close','','ghost')}${M.btn('Сбросить','v71-reset-interface-confirm','refresh','primary')}</div>`);
H['v71-reset-interface-confirm']=()=>{['reduceMotion','compactTables','confirmExit'].forEach(k=>delete pref()[k]);s().preferences.motion=true;M.save();M.render();M.toast('Настройки интерфейса сброшены');};
H['v71-export-account']=()=>{M.downloadFile('CopiMine-account-review.json',JSON.stringify({name:M.me()?.displayName||M.me()?.name,settings:pref(),transfers:A.wallet?.transfers||[],review_only:true},null,2));M.toast('Экспорт подготовлен');};
// Honest login UI: no public staff portal and no published admin shortcut.
V.after.push((page,tab)=>{
 document.body.dataset.surface=page;document.body.classList.toggle('v71-compact',!!pref().compactTables);
 document.querySelectorAll('.v7-test-hint,.event-rail').forEach(el=>el.remove());
 if(page==='auth'){document.querySelector('.v7-auth-lead')?.childNodes.forEach(n=>{if(n.nodeType===3)n.textContent=n.textContent.replace(/инвентари/gi,'балансы');});}
 if(page==='home')document.querySelector('.hero')?.classList.add('v71-hero');
 if(page==='account'&&M.UI.params.get('history'))setTimeout(()=>document.querySelector('#transfer-history')?.scrollIntoView({block:'start',behavior:'instant'}),80);
 document.querySelectorAll('button[data-action="logout"]').forEach(el=>el.classList.add('v71-danger'));
 document.querySelectorAll('[data-action="copy-ip"]').forEach(b=>b.setAttribute('title','Нажми, чтобы скопировать адрес сервера'));
});
const originalCopy=H['copy-ip'];H['copy-ip']=async b=>{await originalCopy(b);b.classList.add('v71-copied');const old=b.getAttribute('aria-label');b.setAttribute('aria-label','Адрес скопирован');setTimeout(()=>{b.classList.remove('v71-copied');b.setAttribute('aria-label',old||'Скопировать адрес');},1700);};
let openedTicketRoute='';
V.after.push((page,tab)=>{const id=M.UI.params.get('ticket');if(page==='account'&&tab==='support'&&id&&openedTicketRoute!==id){const ticket=s().tickets.find(row=>row.id===id);if(ticket){openedTicketRoute=id;setTimeout(()=>H['ticket-detail']?.({dataset:{id}}),0);}}if(!id)openedTicketRoute='';});
// Keep the last valid account screen, not a blank page, for old bookmark aliases.
R.transfer=()=>R.account('transfers');
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',()=>M.render(),{once:true});else M.render();
})();
