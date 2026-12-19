import assert from 'node:assert/strict';
import { test } from 'node:test';
import fs from 'node:fs';
import vm from 'node:vm';

const full=fs.readFileSync(new URL('../frontend/assets/js/production.js',import.meta.url),'utf8');
const core=full.slice(full.indexOf('const arWallet='),full.indexOf("H['cm-bank-pin']"));
assert.ok(core.includes('refreshShopAccount'));
const payload=(id,claimable=true)=>({balance:321,orders:[{id,itemId:id,total:5,at:1,claimable}]});
const reply=body=>({ok:true,status:200,json:async()=>body});

function setup(){
 let me={id:'website-1',gameLinkVerified:true,minecraftUuid:'mc-link-A'};
 let tick=0, seq=0, renders=0;
 const queue=new Map(), listeners={}, requests=[];
 const V={after:[],table:(_headers,rows)=>JSON.stringify(rows)};
 const CM71={copyPrivateLabel:async()=>true};
 const M={me:()=>me,UI:{page:'account',tab:'orders'},link:label=>label,accountTabs:()=>'',date:()=>'',item:v=>({name:v}),toast:()=>{},renderers:{account:()=>'',shop:()=>'',cart:()=>''}};
 const document={hidden:false,querySelector:()=>null,addEventListener:(k,fn)=>{listeners[k]=fn}};
 const window={addEventListener:(k,fn)=>{listeners[k]=fn}};
 const render=()=>{renders++;for(const fn of V.after) fn(M.UI.page,M.UI.tab);};
 M.render=render;
 const sandbox=vm.createContext({document,window,M,V,CM71,H:{},Q:{csrf:'test'},E:x=>String(x),button:x=>x,
    AbortController,fetch:(url,opts)=>new Promise(resolve=>requests.push({url,opts,resolve})),
    Date:{now:()=>tick},setTimeout:(fn,delay)=>{queue.set(++seq,{fn,at:tick+delay});return seq;},clearTimeout:id=>queue.delete(id)});
 vm.runInContext(core,sandbox);
 const flush=()=>new Promise(resolve=>setImmediate(resolve));
 async function advance(ms) {
    tick+=ms;
    for(const [id,t] of [...queue]) if(t.at<=tick){queue.delete(id);t.fn();}
    await flush();
 }
 return {requests,render,advance,flush,document,listeners,M,CM71,show:()=>M.renderers.account('orders'),
   relink(uuid){me={...me,minecraftUuid:uuid,gameLinkVerified:!!uuid};render();},renders:()=>renders};
}

test('orders refresh when Minecraft confirms delivery, but stop when the order view is hidden',async()=>{
 const s=setup();
 s.render();
 s.requests[0].resolve(reply(payload('item',true)));
 await s.flush();
 assert.match(s.show(),/Забрать в Minecraft/);
 await s.advance(20_000);
 assert.equal(s.requests.length,2,'visible purchases must follow the actual current game order state');
 s.requests[1].resolve(reply({balance:321,orders:[{...payload('item').orders[0],claimable:false,deliveryStatus:'DELIVERED'}]}));
 await s.flush();
 assert.match(s.show(),/Выдано/);
 s.document.hidden=true;s.listeners.visibilitychange?.();
 await s.advance(180_000);
 assert.equal(s.requests.length,2,'no private traffic in a hidden pane');
 s.document.hidden=false;s.listeners.visibilitychange?.();
 await s.flush();
 assert.equal(s.requests.length,3,'returning to the tab checks the game immediately');
 s.requests[2].resolve(reply({balance:321,orders:[]}));
 await s.flush();
 s.M.UI.page='settings';s.render();
 await s.advance(180_000);
 assert.equal(s.requests.length,3,'no private shop polling outside the account views');
});

test('same site account relink clears orders and discards a late response from the previous Minecraft profile',async()=>{
 const s=setup();
 s.render();
 const old=s.requests[0];
 s.relink('mc-link-B');
 assert.doesNotMatch(s.show(),/previous-profile-item/);
 assert.equal(s.requests.length,2,'same website ID is not the same verified game profile');
 s.requests[1].resolve(reply(payload('current-profile-item',false)));
 await s.flush();
 old.resolve(reply(payload('previous-profile-item')));
 await s.flush();
 assert.match(s.show(),/current-profile-item/);
 assert.doesNotMatch(s.show(),/previous-profile-item/);
 s.relink('');
 assert.doesNotMatch(s.show(),/current-profile-item/);
 assert.equal(s.requests.length,2,'never fetch another profile after unlink');
});


test('player collection copy routes through the physical counter and terminal',async()=>{
 const s=setup();s.render();
 s.requests[0].resolve(reply(payload('item',true)));await s.flush();
 const summary=s.CM71.pickupSummary(s.M.me());
 const orders=s.show();
 const shop=s.M.renderers.shop();
 assert.match(summary,/прилавок лавки → «Выдача»/);
 assert.match(orders,/Прилавок лавки → «Выдача»/);
 assert.match(orders,/Prism Launcher/);
 assert.match(shop,/банковский терминал/);
 for(const message of [summary,orders,shop]) assert.doesNotMatch(message,/\/cm(?:shop|eco)\b/);
});
