const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const script=fs.readFileSync(path.join(__dirname,'../ui/scripts/features-v2.js'),'utf8');
class E {
 constructor(hidden=false){this.set=new Set(hidden?['hidden']:[]);this.listeners={};this.children=[];this.attrs={};this.value='';this.textContent='';this.innerHTML='';this.classList={contains:x=>this.set.has(x),add:x=>this.set.add(x),remove:x=>this.set.delete(x),toggle:(x,v)=>{if(v===undefined)v=!this.set.has(x);v?this.set.add(x):this.set.delete(x);return v;}};}
 addEventListener(k,f){(this.listeners[k]??=[]).push(f)}; click(){this.listeners.click?.forEach(f=>f({target:this}));}
 setAttribute(k,v){this.attrs[k]=String(v)}; appendChild(c){this.children.push(c)}; remove(){}; querySelectorAll(){return []};
}
function harness({locked=false,fastTimer=false}={}){
 const elems={'btn-library':new E(),'ov-library':new E(true),'btn-close-library':new E(),'btn-lib-close-foot':new E(),'lib-list':new E(),'lib-status':new E(),'lib-query':new E()};
 const pending=[];let calls=0;
 const window={__CMLauncher:{closeModals(){if(locked)return false;elems['ov-library'].classList.add('hidden');return true;},getState(){return {}}},__CMNative:{librarySearch(){calls++;return new Promise((resolve,reject)=>pending.push({resolve,reject}));}},addEventListener(){}};
 const document={readyState:'complete',getElementById:id=>elems[id]||null,createElement:()=>new E()};
 vm.runInNewContext(script,{window,document,console,setTimeout:fastTimer?(fn,ms)=>setTimeout(fn,Math.min(ms,5)):setTimeout,clearTimeout,Promise,Set});
 return {elems,pending,calls:()=>calls};
}
const tick=()=>new Promise(r=>setImmediate(r));
test('second catalogue click closes it and does not issue another search',async()=>{const h=harness();h.elems['btn-library'].click();assert.equal(h.elems['ov-library'].classList.contains('hidden'),false);assert.equal(h.calls(),1);h.elems['btn-library'].click();assert.equal(h.elems['ov-library'].classList.contains('hidden'),true);assert.equal(h.calls(),1);h.pending[0].resolve({items:[],totalHits:0});await tick();});
test('catalogue cannot open above a mandatory update',()=>{const h=harness({locked:true});h.elems['btn-library'].click();assert.equal(h.elems['ov-library'].classList.contains('hidden'),true);assert.equal(h.calls(),0)});
test('late search result cannot populate a closed catalogue',async()=>{const h=harness();h.elems['btn-library'].click();h.elems['btn-close-library'].click();const before=h.elems['lib-list'].children.length;h.pending[0].resolve({items:[],totalHits:0});await tick();assert.equal(h.elems['lib-list'].children.length,before)});

test('reopen ignores old reply and keeps the new request',async()=>{const h=harness();h.elems['btn-library'].click();h.elems['btn-library'].click();h.elems['btn-library'].click();assert.equal(h.calls(),2);h.pending[0].resolve({items:[],totalHits:0});await tick();assert.equal(h.elems['lib-list'].children.length,0);h.pending[1].resolve({items:[],totalHits:0});await tick();assert.equal(h.elems['lib-list'].children.length,1);assert.equal(h.elems['btn-library'].attrs['aria-expanded'],'true')});
test('unresponsive catalog escapes loading with an actionable error',async()=>{const h=harness({fastTimer:true});h.elems['btn-library'].click();await new Promise(r=>setTimeout(r,25));assert.equal(h.calls(),1);assert.equal(h.elems['lib-list'].children.length,1);assert.match(h.elems['lib-list'].children[0].textContent,/Повторите поиск/);h.elems['btn-library'].click();assert.equal(h.elems['ov-library'].classList.contains('hidden'),true)});
