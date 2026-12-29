const {test}=require('node:test');const assert=require('node:assert/strict');const fs=require('node:fs');const vm=require('node:vm');const path=require('node:path');
const raw=fs.readFileSync(path.join(__dirname,process.env.ACCOUNT_SCRIPT || 'player-ux-20261222.js'),'utf8');
const src=raw.replace(/\}\)\(\);\s*$/, 'window.__test={mountAccountHub,mountShopWalletStrip};})();');
const linked={id:'a',gameLinkVerified:true,minecraftUuid:'1e2c70a9-17c0-469d-9dea-100f55232a8e'};
function make(initial={}){
 const data={...initial};const window={addEventListener(){}};const elements={};const location={hash:'#account',pathname:'/'};
 const anchor={insertAdjacentElement(_,el){elements[el.id]=el}};
 const document={readyState:'loading',getElementById:id=>id==='app'?{}:elements[id]||null,querySelector(sel){return sel.includes('.v71-account-cover')?anchor:null},addEventListener(){},createElement(){return {id:'',dataset:{},innerHTML:'',setAttribute(){},remove(){delete elements[this.id]}}}};
 const fetch=async p=>{if(data[p] instanceof Error)throw data[p];const d=data[p];return {ok:d!==undefined&&d!==null,json:async()=>d}};
 vm.runInNewContext(src,{window,document,location,fetch,MutationObserver:class{},setTimeout(){return 1},clearTimeout(){},requestAnimationFrame(){},Date,Number,URLSearchParams,console});
 return{ux:window.CMPlayerUX,render:window.__test,data,elements,location};}
test('linked player is not marked unlinked when PIN lookup fails',async()=>{const {ux}=make({'/api/v6/session':{user:linked}});await ux.refresh();assert.equal(ux.state.minecraftLinked,true);assert.equal(ux.state.linkKnown,true);assert.equal(ux.state.pinKnown,false)});
test('contradictory link state cannot become false onboarding',async()=>{const {ux}=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:false,pin:false}});await ux.refresh();assert.equal(ux.state.minecraftLinked,true);assert.equal(ux.state.pinKnown,false)});
test('missing PIN field is not false',async()=>{const {ux}=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:true}});await ux.refresh();assert.equal(ux.state.pinKnown,false)});
test('explicit missing PIN remains visible for linked account',async()=>{const {ux}=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:true,pin:false}});await ux.refresh();assert.equal(ux.state.pinKnown,true);assert.equal(ux.state.pinSet,false)});
test('owner change/logout does not keep the previous user balance',async()=>{const {ux,data}=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:true,pin:true},'/api/v7/shop/orders':{balance:99,cmBalance:2}});await ux.refresh();assert.equal(ux.state.arBalance,99);data['/api/v6/session']={user:{id:'b',gameLinkVerified:true,minecraftUuid:'6e9a1d5e-86f5-48a5-a346-618d0aacc0de'}};data['/api/v7/shop/orders']=null;await ux.refresh();assert.equal(ux.state.arBalance,null);assert.equal(ux.state.userId,'b')});

test('unknown PIN does not render a false setup banner',async()=>{const h=make({'/api/v6/session':{user:linked}});await h.ux.refresh();h.render.mountAccountHub();assert.equal(h.elements['cmux-account-hub'],undefined)});
test('completed account does not keep a setup banner',async()=>{const h=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:true,pin:true}});await h.ux.refresh();h.render.mountAccountHub();assert.equal(h.elements['cmux-account-hub'],undefined)});
test('confirmed incomplete account gets contextual PIN action, removed on navigation',async()=>{const h=make({'/api/v6/session':{user:linked},'/api/v7/bank/pin':{minecraft:true,pin:false}});await h.ux.refresh();h.render.mountAccountHub();assert.match(h.elements['cmux-account-hub'].innerHTML,/Задать PIN/);h.location.hash='#home';h.render.mountAccountHub();assert.equal(h.elements['cmux-account-hub'],undefined)});
