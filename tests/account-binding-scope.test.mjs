import assert from 'node:assert/strict';
import test from 'node:test';
import fs from 'node:fs';
import vm from 'node:vm';
const source=name=>fs.readFileSync(new URL('../frontend/assets/js/'+name,import.meta.url),'utf8');

test('bank never reads or applies the balance of a broken or replaced Minecraft binding',async()=>{
 const raw=source('wallet-v71.js');
 const wallet=raw.slice(raw.indexOf('const M=CM'),raw.indexOf("H['cm-bank-reload']"));
 let user={id:'same-site',gameLinkVerified:true,minecraftUuid:'mc-before'};
 const expected=[];
 const cm={me:()=>user,esc:x=>x,state:{},UI:{page:'settings'},render(){},handlers:{},forms:{}};
 const bank={};
 const q={ready:true,offline:false,request:(which)=>new Promise(resolve=>expected.push({which,resolve}))};
 vm.runInNewContext(wallet,{CM:cm,CM71:bank,CMReview:q,CM5:{},CMV4:{},document:{querySelector:()=>null},sessionStorage:{getItem:()=>null}});
 const old=bank.refreshWallet();
 user={...user,minecraftUuid:'mc-after'};
 const current=bank.refreshWallet();
 assert.equal(expected.length,2);
 expected[1].resolve({balance:12});
 await current;
 expected[0].resolve({balance:321});
 await old;
 assert.equal(user.AR,12);
 assert.equal(bank.wallet.balance,12);
 user={...user,minecraftUuid:'',gameLinkVerified:false};
 await bank.refreshWallet();
 assert.equal(bank.wallet,null);
 assert.equal(expected.length,2);
});

test('skin panel does not reuse an old resolved or inflight skin after relink',async()=>{
 const raw=source('design-v72.js');
 const part=raw.slice(raw.indexOf('const skinState'),raw.indexOf('async function bindSkinPresets'));
 let user={id:'same-site',gameLinkVerified:true,minecraftUuid:'mc-before'};
 const queue=[];
 const root={isConnected:true,querySelector:q=>q==='#cm-upload-skin'?{}:null};
 const c=vm.createContext({M:{me:()=>user},asset:x=>x,X:{request:()=>new Promise(resolve=>queue.push(resolve))}});
 vm.runInContext(part+'\nglobalThis.load=loadSkinPanel;',c);
 const first=c.load(root);
 user={...user,minecraftUuid:'mc-after'};
 const second=c.load(root);
 assert.equal(queue.length,2);
 queue[1]({skin:{texture:'/current-profile.png'}});
 await second;
 queue[0]({skin:{texture:'/old-profile.png'}});
 await first;
 assert.equal(user.skin.texture,'/current-profile.png');
});
