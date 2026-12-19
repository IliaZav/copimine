'use strict';
const by=(selector,root=document)=>root.querySelector(selector);
const put=(root,selector,value)=>{const node=by(selector,root);if(node)node.textContent=value;};
const el=(tag,text='',cls='')=>{const node=document.createElement(tag);node.textContent=text;if(cls)node.className=cls;return node;};
const uuid=/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
for(const btn of document.querySelectorAll('[data-copy]'))btn.addEventListener('click',async()=>{
  const text=btn.dataset.copy;
  try{
    await navigator.clipboard.writeText(text);
    if(!btn.dataset.original)btn.dataset.original=btn.textContent;
    btn.textContent='Скопировано';
    clearTimeout(btn.copyTimer);
    btn.copyTimer=setTimeout(()=>{btn.textContent=btn.dataset.original;},1600);
  }catch{
    const range=document.createRange();range.selectNodeContents(btn);
    const selection=window.getSelection();selection.removeAllRanges();selection.addRange(range);
  }
});
for(const link of document.querySelectorAll('[data-back]'))link.addEventListener('click',e=>{
  if(document.referrer&&new URL(document.referrer).origin===location.origin){e.preventDefault();history.back();}
});
const playerSearch=by('[data-player-filter]');
const filterRoster=()=>{
  const q=(playerSearch?.value||'').trim().toLowerCase();
  const body=by('[data-roster]');
  if(!body)return;
  by('[data-no-matches]',body)?.remove();
  const rows=[...body.querySelectorAll('[data-player]')];
  for(const tr of rows)tr.hidden=!(tr.dataset.player.toLowerCase().includes(q));
  if(rows.length&&!rows.some(tr=>!tr.hidden)){
    const row=el('tr');row.dataset.noMatches='';const cell=el('td','Не найдено');cell.colSpan=3;row.append(cell);body.append(row);
  }
};
playerSearch?.addEventListener('input',filterRoster);
function renderStatus(root,state){
  const online=state.online===true;
  const word=by('[data-status-word]',root);
  if(word){word.className=online?'is-up':'is-down';word.replaceChildren(el('i','','indicator'),document.createTextNode(online?'Сервер в сети':'Нет ответа'));}
  put(root,'[data-players]',online&&Number.isInteger(state.players)&&Number.isInteger(state.maxPlayers)?state.players+' / '+state.maxPlayers:'—');
  put(root,'[data-game-version]',online&&state.version?state.version:'—');
  put(root,'[data-tps]',online&&Number.isFinite(state.tps)?state.tps.toFixed(1):'—');
  put(root,'[data-mspt]',online&&Number.isFinite(state.mspt)?state.mspt.toFixed(1):'—');
  put(root,'[data-event]',!online?'Нет данных':!state.event?.active?'Не идёт':state.event.wave?'Волна '+state.event.wave:'Идёт');
  put(root,'[data-bank-state]',online?(state.bank?'Доступен':'Не готов'):'Нет данных');
  put(root,'[data-map-state]',online?(state.map?'Доступна':'Не готова'):'Нет данных');
  put(root,'[data-skin-state]',online?(state.skin?'Доступны':'Не готовы'):'Нет данных');
  const body=by('[data-roster]',root);
  if(!body)return;
  const rows=[];
  for(const p of online&&Array.isArray(state.onlinePlayers)?state.onlinePlayers:[]){
    if(typeof p.name!=='string'||!uuid.test(p.uuid))continue;
    const row=el('tr');row.dataset.player=p.name;
    const dest=el('a','Карточка ','text-link'), arrow=el('span','↗','arrow');arrow.setAttribute('aria-hidden','true');dest.append(arrow);dest.href='/admin/player/'+p.uuid;
    const a=el('td',p.name), b=el('td',p.uuid,'mono subtle'),c=el('td');c.append(dest);row.append(a,b,c);rows.push(row);
  }
  if(!rows.length){const row=el('tr'),cell=el('td',online?'Нет подтверждённых игроков.':'Нет свежих данных с сервера.');cell.colSpan=3;row.append(cell);rows.push(row);}
  const focused=body.contains(document.activeElement)?document.activeElement?.getAttribute('href'):null;
  body.replaceChildren(...rows);filterRoster();
  if(focused)for(const a of body.querySelectorAll('a'))if(a.getAttribute('href')===focused){a.focus({preventScroll:true});break;}
}
for(const root of document.querySelectorAll('[data-poll-public],[data-poll-admin]')){
  let pending=false;
  const refresh=async()=>{
    if(pending||document.hidden)return;
    pending=true;
    const ctl=new AbortController(),timer=setTimeout(()=>ctl.abort(),3600);
    try{
      const path=root.hasAttribute('data-poll-admin')?'/api/admin/live':'/api/status';
      const response=await fetch(path,{cache:'no-store',signal:ctl.signal,credentials:'same-origin'});
      if(!response.ok)throw Error('offline');
      renderStatus(root,await response.json());
    }catch{renderStatus(root,{online:false});}
    finally{clearTimeout(timer);pending=false;}
  };
  setInterval(refresh,5000);
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)refresh();});
}
const input=by('[data-skin-file]');
const skinSlim=by('[data-skin-slim]');
async function previewSkin(){
  const f=input.files[0], msg=by('[data-preview-text]'), current=by('[data-skin-current]'), canvas=by('[data-skin-preview]');
  const reveal=on=>{current.hidden=on;canvas.hidden=!on;};
  if(!f){reveal(false);return;}
  if(f.size>65536){msg.textContent='PNG должен быть до 64 КБ.';reveal(false);return;}
  try{
    const image=await createImageBitmap(f);
    if(input.files[0]!==f){image.close();return;}
    if(image.width!==64||![32,64].includes(image.height)){image.close();throw Error('size');}
    const ctx=canvas.getContext('2d');ctx.clearRect(0,0,96,192);ctx.imageSmoothingEnabled=false;
    const part=(x,y,w,h,dx,dy,mirror=false)=>{
      ctx.save();ctx.translate(6*(dx+(mirror?w:0)),6*dy);if(mirror)ctx.scale(-1,1);
      ctx.drawImage(image,x,y,w,h,0,0,w*6,h*6);ctx.restore();
    };
    const classic=image.height===32, arm=skinSlim?.checked&&!classic?3:4;
    part(8,8,8,8,4,0);part(40,8,8,8,4,0);
    part(20,20,8,12,4,8);part(44,20,arm,12,4-arm,8);part(4,20,4,12,4,20);
    if(classic){
      part(44,20,4,12,12,8,true);part(4,20,4,12,8,20,true);
    }else{
      part(36,52,arm,12,12,8);part(20,52,4,12,8,20);
      part(20,36,8,12,4,8);part(44,36,arm,12,4-arm,8);part(52,52,arm,12,12,8);
      part(4,36,4,12,4,20);part(4,52,4,12,8,20);
    }
    image.close();reveal(true);msg.textContent='Предпросмотр. Ещё не сохранён.';
  }catch{reveal(false);msg.textContent='Не удалось открыть PNG 64×64 или 64×32.';}
}
input?.addEventListener('change',previewSkin);
skinSlim?.addEventListener('change',()=>{if(input?.files.length)previewSkin();});
