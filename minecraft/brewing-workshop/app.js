const icon=(name)=>'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+DB.icons[name]+'</svg>';
$$('[data-i]').forEach(n=>n.innerHTML=icon(n.dataset.i));
const steps=[
 ['Основание','deepslate_bricks','Соберите ровную площадку по показанному контуру. Длинная сторона с печами будет передней.','Основание можно заменить своей площадкой. Сохраняйте высоту под котлами.'],
 ['Нагрев','furnace','Поставьте источник тепла под котлом. Печи разверните дверцами к себе и зажгите перед варкой.','Магма даёт много жара, но требует вёдер лавы; истощённая превращается в незерак. Огонь душ меняет тип нагрева и подходит только для соответствующих рецептов.'],
 ['Котлы','water_cauldron','Поставьте котлы вплотную на одном уровне. Заполните каждый водой из ведра. Все соседние котлы работают как одна ёмкость.','Каждый заполненный котёл добавляет место для одной порции. До 25 связанных котлов на одном уровне, в пределах 5×5.'],
 ['Корпус','chiseled_copper','Обложите котлы медью по бокам и сзади. Закрытый корпус обслуживают через резной медный люк. Смотровое стекло показывает уровень.','Держите корпус отдельно от медных стен соседних установок. Для сохранения цвета медь можно покрыть воском.'],
 ['Трубы и клапан','copper_grate','Проложите трубы от корпуса к бочке, выпаривателю или прессу. Shift + ПКМ рычагом прямо по трубе закрепляет запорный кран на выбранном отводе.','До 64 секций, только по граням. Два открытых приёмника делят продукцию. Круглый предохранительный вентиль на котле отдельно сбрасывает давление.'],
 ['Приёмники','barrel','Поставьте бочку вплотную к трубе или корпусу. Разместите остальные модули по схеме и проверьте доступ к ним.','Забирайте жидкость бутылкой. Если бочка заполнена, следующая порция подождёт в котле.']
];
const presets=['Варочная установка','Малая установка','Большая установка','Подпольный цех (скруббер)','Модульный цех (кожухи + голем)'];
const modes=['Инструкция','Редактор','Симуляция'];
const typeKeys=Object.keys(DB.blocks),group=t=>[7,12,14,24,34,44].findIndex(x=>typeKeys.indexOf(t)<x)+1;
const vat=t=>t==='cauldron'||t==='water_cauldron',heat=t=>['campfire','soul_campfire','magma_block','lava','fire','soul_fire','smoker','furnace','blast_furnace'].includes(t);
const countLabel=(n,a='блок',b='блока',c='блоков')=>n+' '+(n%100>=11&&n%100<=14?c:n%10===1?a:n%10>=2&&n%10<=4?b:c);
const thumb=t=>'<img alt="" src="'+thumbs[t]+'">';
const btn=(id,label,cls='secondary',title='')=>'<button id="'+id+'" class="'+cls+'" title="'+title+'">'+label+'</button>';
const action=(id,fn)=>{const a=$('#'+id);if(a)a.onclick=fn};
const info=(s,w=false)=>'<div class="info'+(w?' warn':'')+'">'+icon(w?'triangle-alert':'info')+' '+s+'</div>';
function buildPreset(kind){
 const a=new Map();
 function put(s,x,y,z,t,r=0){a.set(key(x,y,z),{x,y,z,t,r,s})}
 function deck(w,d){
   for(let x=-w;x<=w;x++)for(let z=-d;z<=d;z++){
     const edge=Math.abs(x)===w||Math.abs(z)===d;
     put(1,x,0,z,edge?(Math.abs(x)===w&&Math.abs(z)===d?'polished_deepslate':'deepslate_bricks'):'deepslate_tiles')
   }
 }
 if(kind===4){
   deck(6,4);
   for(let x=-3;x<=-2;x++)for(let z=0;z<=1;z++){
     put(2,x,1,z,z===1?'soul_campfire':'magma_block');
     put(3,x,2,z,'water_cauldron');
   }
   for(let x=-4;x<=-1;x++){
     put(4,x,1,-1,x===-2?'glowstone':'cut_copper');
     put(4,x,2,-1,x===-2?'cyan_stained_glass':'cut_copper');
     put(4,x,3,-1,'chiseled_copper');
   }
   for(let z=0;z<=1;z++){put(4,-4,1,z,'cut_copper');put(4,-4,2,z,'chiseled_copper');put(4,-1,1,z,'cut_copper');put(4,-1,2,z,'chiseled_copper');}
   put(5,-1,2,2,'lever');
   put(5,-2,4,-1,'copper_grate');put(5,-2,4,0,'copper_grate');put(5,-2,3,0,'copper_chain');
   put(5,-4,4,-1,'deepslate_brick_wall');put(5,-5,4,-1,'copper_grate');put(5,-5,3,-1,'copper_grate');put(5,-5,2,-1,'copper_grate');put(5,-5,1,-1,'water_cauldron');
   for(let x=-1;x<=5;x++)put(5,x,2,-2,'copper_grate');put(5,2,2,-1,'copper_grate');
   put(5,2,3,-1,'lever');
   put(5,4,3,-2,'lever');
   for(let x=0;x<=2;x++)for(let y=1;y<=3;y++)for(let z=0;z<=2;z++){
     if(x===1&&y===2&&z===1){put(6,x,y,z,'barrel');continue;}
     if(x===1&&y===2&&z===2){put(4,x,y,z,'chiseled_copper');continue;}
     if(x===0&&y===2&&z===1){put(4,x,y,z,'cyan_stained_glass');continue;}
     if(y===1||y===3||x===0||x===2||z===0||z===2){
       if(z===2&&y===2&&x===0)put(4,x,y,z,'cyan_stained_glass');
       else if(y===1&&z===2&&x===1)put(4,x,y,z,'polished_deepslate');
       else put(4,x,y,z,y===3?'oxidized_cut_copper':'cut_copper');
     }
   }

   put(6,5,1,-2,'smooth_quartz_slab');
   put(5,5,2,-1,'copper_grate');put(5,5,1,-1,'copper_grate');
   put(6,5,1,0,'anvil');
   for(const b of [...a.values()].filter(b=>b.x>=0&&b.x<=2&&b.y>=1&&b.z>=0&&b.z<=2).sort((a,b)=>b.x-a.x)){a.delete(key(b.x,b.y,b.z));put(b.s,b.x+1,b.y,b.z,b.t,b.r)}put(6,-3,1,3,'chest');
   put(6,2,1,3,'copper_chest');
   put(6,-4,3,1,'soul_lantern');put(6,5,2,1,'lantern');put(6,1,4,1,'lantern');
   return [...a.values()];
 }
 if(kind===3){
   deck(5,3);
   for(let x=-2;x<=-1;x++)for(let z=0;z<=1;z++){
     put(2,x,1,z,z===1?'soul_campfire':'magma_block');
     put(3,x,2,z,'water_cauldron');
   }
   for(let x=-3;x<=0;x++){
     put(4,x,1,-1,x===-1?'glowstone':'polished_blackstone_bricks');
     put(4,x,2,-1,x===-1?'cyan_stained_glass':'cut_copper');
   }
   for(let z=0;z<=1;z++){
     put(4,-3,1,z,'polished_blackstone_bricks');put(4,-3,2,z,z===1?'chiseled_copper':'cut_copper');
     put(4,0,1,z,'cut_copper');put(4,0,2,z,z===1?'chiseled_copper':'cut_copper');
   }
   for(const x of [-3,0]){put(4,x,3,-1,'chiseled_copper');put(4,x,4,-1,'exposed_cut_copper');put(4,x,5,-1,'oxidized_chiseled_copper')}
   for(let x=-2;x<=-1;x++)put(4,x,5,-1,'exposed_cut_copper');
   put(5,0,2,2,'lever');
   put(5,-1,5,0,'copper_grate');put(5,-1,5,1,'copper_grate');put(5,-1,4,1,'copper_chain');put(5,-1,3,1,'copper_chain');
   // Cooling spiral pipe to hidden water scrubber + output branch
   put(5,-3,6,-1,'deepslate_brick_wall');put(5,-4,6,-1,'copper_grate');put(5,-4,5,-1,'copper_grate');
   put(5,-4,4,-1,'copper_grate');put(5,-4,3,-1,'copper_grate');put(5,-4,2,-1,'copper_grate');
   put(5,-4,1,-1,'water_cauldron'); // Scrubber sink
   for(let x=1;x<=3;x++)put(5,x,4,-1,x===3?'oxidized_copper_grate':'copper_grate');
   put(5,3,3,-1,'deepslate_brick_wall');put(5,3,2,-1,'deepslate_brick_wall');
   put(5,3,2,0,'copper_grate');put(5,3,1,0,'copper_grate');put(5,2,1,0,'copper_grate');
   put(6,3,1,1,'barrel');put(6,4,1,1,'spruce_planks');put(6,2,1,1,'smooth_quartz_slab');
   put(6,1,1,0,'anvil');put(6,4,1,-1,'spruce_planks');
   put(6,-3,3,1,'soul_lantern');put(6,0,3,1,'soul_lantern');put(6,4,2,1,'lantern');
   return [...a.values()]
 }
 if(kind===1){
   deck(2,1);put(2,-1,1,0,'magma_block');put(3,-1,2,0,'water_cauldron');
   put(2,0,1,0,'furnace');put(4,0,2,0,'chiseled_copper');put(4,-2,1,0,'cut_copper');
   put(5,0,2,1,'lever');put(5,0,3,0,'copper_grate');put(5,0,4,0,'deepslate_brick_wall');
   put(5,0,5,0,'copper_grate');put(5,1,2,0,'copper_grate');put(6,1,1,0,'barrel');put(6,2,1,0,'lantern');
   return [...a.values()]
 }
 let large=kind===2;
 deck(large?5:4,large?3:2);
 for(let x=-2;x<=0;x++){
   for(let z=large?-1:1;z<=1;z++){
      put(2,x,1,z,z===1?(x===-1?'magma_block':'furnace'):'magma_block');
      put(3,x,2,z,'water_cauldron')
   }
 }
 const back=large?-2:0;
 for(let x=-3;x<=1;x++){
   put(4,x,1,back,x===-1?'glowstone':'cut_copper');
   put(4,x,2,back,x===-1?'cyan_stained_glass':'cut_copper');
   for(let z=back+1;z<=1;z++)if(x===-3||x===1){
     put(4,x,1,z,x===1?'cut_copper':'polished_blackstone_bricks');put(4,x,2,z,z===1?'chiseled_copper':'cut_copper');
   }
 }
 // Cast copper stays, a header, and the hanging stirrer.
 for(const x of [-3,1]){
   put(4,x,3,back,'chiseled_copper');put(4,x,4,back,'cut_copper');put(4,x,5,back,'oxidized_chiseled_copper');
 }
 for(let x=-2;x<=0;x++)put(4,x,5,back,'cut_copper');
 put(4,-3,3,1,'oxidized_cut_copper');
 put(4,1,3,1,'cut_copper');
 put(5,1,2,2,'lever');
 for(let z=back+1;z<=1;z++)put(5,-1,5,z,'copper_grate');
 for(let y=3;y<=4;y++)put(5,-1,y,1,'iron_chain');
 put(5,-3,6,back,'deepslate_brick_wall');put(5,-3,7,back,'copper_grate');
 put(5,1,6,back,'copper_grate');
 const right=large?4:3;
 for(let x=2;x<=right;x++)put(5,x,4,back,x===right?'oxidized_copper_grate':'copper_grate');
 for(let y=2;y<=3;y++)put(5,right,y,back,'deepslate_brick_wall');
 for(let z=back+1;z<=0;z++)put(5,right,2,z,'copper_grate');
 put(5,right,2,0,'copper_grate');put(5,right,1,0,'copper_grate');
 put(6,right,1,1,'barrel');put(6,right+1,1,1,'spruce_planks');
 put(6,2,1,1,'smooth_quartz_slab');
 put(6,2,1,0,'anvil');
 if(large){put(6,4,1,-1,'spruce_planks')}
 put(6,-3,4,1,'lantern');put(6,1,4,1,'lantern');
 put(6,-4,1,1,'spruce_planks');put(6,-4,2,1,'lantern');
 put(6,large?5:4,2,1,'lantern');
 return [...a.values()]
}
let cursor=0,notes=Array(6).fill('');
const escaped=s=>s.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
function openNote(n){
 display('<h2>'+n+'. '+steps[n-1][0]+'</h2><p>Заметка будет видна в инструкции и сохранится вместе со схемой.</p><textarea id="noteText" maxlength="800" aria-label="Заметка к этапу" rows="6" placeholder="Например, перенести рычаг на другую сторону…"></textarea>'+btn('confirm','Сохранить заметку','primary'),()=>{
   const value=$('#noteText').value.trim();
   if(value===notes[n-1])return;
   past.push(serial());future.length=0;notes=notes.slice();notes[n-1]=value;storeLocal();update(true);
   notify(value?'Заметка сохранена':'Заметка удалена')
 });
 $('#noteText').value=notes[n-1];$('#noteText').focus()
}
const sequence=()=>blocks.filter(b=>b.s===step).sort((a,b)=>a.y-b.y||a.z-b.z||a.x-b.x);
function instruction(){
 const list=sequence();
 if(!list.length)return '';
 let b=list[cursor-1];
 return '<div class="guideBlock">'+btn('blockMode',icon('boxes')+(cursor?'Показать весь этап':'Собрать по блокам'),'secondary')+
 (b?'<div class="blockLabel">'+thumb(b.t)+'<div>'+DB.blocks[b.t]+'<small>X '+b.x+' &nbsp; Y '+b.y+' &nbsp; Z '+b.z+'</small></div></div>'+
 '<div class="between">'+btn('blockPrev',icon('chevron-left'),'bare','Предыдущий блок')+'<input id="blockRange" type="range" min="1" max="'+list.length+'" value="'+cursor+'" aria-label="Номер блока">'+btn('blockNext',icon('chevron-right'),'bare','Следующий блок')+'<b>'+cursor+' / '+list.length+'</b></div>':'')+'</div>'
}
function showCursor(n){
 cursor=n;layer=99;spread=false;
 const panelScroll=panel.scrollTop;
 update();panel.scrollTop=panelScroll
}
function setupCursor(){
 action('blockMode',()=>showCursor(cursor?0:1));
 if(!cursor)return;
 const list=sequence();
 $('#blockPrev').disabled=cursor===1;$('#blockNext').disabled=cursor===list.length;
 action('blockPrev',()=>showCursor(Math.max(1,cursor-1)));
 action('blockNext',()=>showCursor(Math.min(list.length,cursor+1)));
 $('#blockRange').oninput=e=>{
  cursor=+e.target.value;
  const b=list[cursor-1];$('.blockLabel').innerHTML=thumb(b.t)+'<div>'+DB.blocks[b.t]+'<small>X '+b.x+' &nbsp; Y '+b.y+' &nbsp; Z '+b.z+'</small></div>';
  $('#blockPrev').disabled=cursor===1;$('#blockNext').disabled=cursor===list.length;
  $('.guideBlock .between b').textContent=cursor+' / '+list.length;
  layer=99;controls();rebuild()
 };
}
const tracer=new T.LineSegments(new T.EdgesGeometry(new T.BoxGeometry(1.035,1.035,1.035)),new T.LineBasicMaterial({color:0xb0f46c,transparent:true,opacity:.94,depthTest:false,depthWrite:false}));
tracer.visible=false;tracer.renderOrder=12;scene.add(tracer);

let kind=0,blocks=buildPreset(0),editing=false,step=0,tab='steps',layer=99,labels=true,selected='cut_copper',tool='add',chosenStep=4,dirty=false,completed=false;
const past=[],future=[],panel=$('#panel'),foot=$('#foot');
let highlight='',hoverStep=0,hoverKey='',checklist=new Set();
const storage='copimine.build.guide.v1';
const turns=t=>t==='barrel'||t==='lightning_rod'||t==='lever'?6:t.endsWith('chain')?3:4;
function validate(obj){
 if(obj?.format!=='CopiMine.Workshop/1'||!Array.isArray(obj.blocks)||obj.blocks.length>900||![0,1,2,3,4].includes(obj.kind))throw Error();
 if(obj.notes!==undefined&&(!Array.isArray(obj.notes)||obj.notes.length!==6||!obj.notes.every(s=>typeof s==='string'&&s.length<=800)))throw Error();
 const used=new Set();
 return obj.blocks.map(({x,y,z,t,r,s})=>{
   const k=key(x,y,z);
   if(![x,y,z,r,s].every(Number.isInteger)||typeof t!=='string'||!typeKeys.includes(t)||Math.abs(x)>20||Math.abs(z)>20||y<0||y>24||r<0||r>=turns(t)||s<1||s>6||used.has(k))throw Error();
   used.add(k);return {x,y,z,t,r,s}
 })
}
function serial(){return {format:'CopiMine.Workshop/1',kind,blocks,dirty,notes}}
function storeLocal(){
 try{localStorage.setItem(storage,JSON.stringify(serial()))}
 catch{notify('Автосохранение недоступно. Скачайте схему вручную.')}
}
function notify(text){
 const n=$('#notice');n.textContent=text;n.hidden=false;clearTimeout(n.timer);n.timer=setTimeout(()=>n.hidden=true,3200)
}
function counts(list){
 const m=new Map();for(let b of list)m.set(b.t,(m.get(b.t)||0)+1);
 return [...m].sort((a,b)=>b[1]-a[1])
}
function inventory(list){
 return counts(list).map(([t,n])=>'<button class="item" data-type="'+t+'">'+thumb(t)+DB.blocks[t]+'<b>× '+n+'</b></button>').join('');
}
function diagnostics(){
 const mapB=new Map(blocks.map(b=>[at(b),b]));
 const isScrubber=b=>b.t==='water_cauldron'&&!heat(mapB.get(next(b,DIR.down))?.t)&&/grate|wall|bars/.test(mapB.get(next(b,DIR.up))?.t||'');
 const v=blocks.filter(b=>vat(b.t)&&!isScrubber(b)),wet=v.filter(b=>b.t==='water_cauldron');
 const issues=[],found=new Set();
 function flood(seed,dirs,match){
   const queue=seed.slice(),seen=new Set(queue.map(at));
   for(const b of queue)for(const d of dirs){
     const n=mapB.get(next(b,d));if(n&&!seen.has(at(n))&&match(n)){seen.add(at(n));queue.push(n)}
   }
   return queue
 }
 const vs=flood(v.slice(0,1),sides,b=>vat(b.t));
 if(!wet.length)issues.push('Добавьте котёл с водой.');
 if(vs.length<v.length)issues.push('Соедините котлы боковыми гранями на одной высоте.');
 if(v.length>25)issues.push('Предел одной установки — 25 котлов.');
 if(v.length&&(Math.max(...v.map(q=>q.x))-Math.min(...v.map(q=>q.x))>4||Math.max(...v.map(q=>q.z))-Math.min(...v.map(q=>q.z))>4))issues.push('Новая котельная должна помещаться в квадрат 5 × 5.');
 if(v.length&&!vs.some(b=>heat(mapB.get(next(b,DIR.down))?.t)))issues.push('Поставьте нагреватель прямо под котлом.');
 const casing=t=>/copper_block|cut_copper|chiseled_copper|iron_block|furnace/.test(t);
 const shells=flood(vs.concat(vs.map(b=>mapB.get(next(b,DIR.down))).filter(b=>b&&heat(b.t))),Object.values(DIR),b=>casing(b.t));
 const tails=flood(shells,Object.values(DIR),b=>/grate|chain|rod|bars|wall/.test(b.t));
 if(tails.length-shells.length>64)issues.push('Сократите сеть до 64 секций.');
 let outputs=blocks.filter(b=>(isTrayMaterial(b.t)||['barrel','anvil','smithing_table','lever'].includes(b.t)));
 for(const b of outputs)if(!tails.some(t=>Math.abs(t.x-b.x)+Math.abs(t.y-b.y)+Math.abs(t.z-b.z)===1))issues.push('Нет соединения с корпусом или трубой · '+DB.blocks[b.t]);
 if(outputs.some(b=>b.t==='lever'&&!isFull(mapB.get(next(b,(b.r===4?DIR.down:b.r===5?DIR.up:Object.values(DIR)[(b.r+2)%4])))?.t)&&!Object.values(DIR).some(d=>/rod|copper_bars|chain/.test(mapB.get(next(b,d))?.t||''))))issues.push('Для предохранительного рычага нужна опора. Запорный кран ставится прямо на продуктовую трубу.');
 return issues
}
function dim(n){return [n.x,n.z,n.y].join(' × ')}
function setStats(){
 const {size}=bounds(blocks),n=analyzeRig().vats.filter(b=>b.t==='water_cauldron').length;
 $('#choose span').textContent=presets[kind]+(dirty?' *':'');
 $('#stats').innerHTML='<span>'+icon('box')+countLabel(blocks.length)+'</span><em></em><span>'+icon('scaling')+(blocks.length?dim(size):'0 × 0 × 0')+'</span><em></em><span>'+icon('droplet')+countLabel(n,'порция','порции','порций')+'</span>';
 $('#choose').title='Сменить конструкцию';$('#stats').title='Количество блоков • Ширина × глубина × высота • Вместимость';
 $('#presets').innerHTML=presets.map((label,i)=>'<button data-preset="'+i+'" class="'+(kind===i?'chosen':'')+'">'+icon(kind===i?'check':'box')+label+'</button>').join('');
 $$('[data-preset]').forEach(a=>a.onclick=()=>loadPreset(+a.dataset.preset));
}
function markColors(){
 for(const [k,m] of objects){
  const b=m.userData.block;
  m.material.color.copy(m.userData.base);
  if(highlight||hoverStep){
    if(highlight===b.t||hoverStep===b.s)m.material.color.multiplyScalar(1.34);
    else m.material.color.multiplyScalar(.32)
  }
  if(k===hoverKey)m.material.color.multiplyScalar(1.35);
 }
 $$('.pin,.row').forEach(p=>p.classList.toggle('hi',hoverStep===Number(p.dataset.step)));
 needsDraw=true
}
function highlightStep(n){hoverStep=n;markColors()}
const markerOffsets=[[-1,0],[-1,1],[-1,-1],[-1,-1],[1,-1],[1,1]];
const anchors=['deepslate_bricks','furnace','water_cauldron','chiseled_copper','copper_grate','barrel'];
function markers(){
 const axes=$('#axis svg');
 const lines=['#ff7770','#98dd71','#72acff'].map((col,i)=>{
   let p=V(i===0?1:0,i===1?1:0,i===2?1:0).transformDirection(camera.matrixWorldInverse),x=p.x*30,y=-p.y*30;
   return '<path stroke="'+col+'" stroke-width="2" d="M0 0L'+x+' '+y+'"/><circle fill="'+col+'" cx="'+x+'" cy="'+y+'" r="8"/><text fill="#0c1219" x="'+x+'" y="'+(y+3.6)+'" font-size="10" font-weight="800" text-anchor="middle">'+'XYZ'[i]+'</text>'
 });axes.innerHTML=lines.join('')+'<circle r="3" fill="#adb9cc"/>';
 const marks=$('#marks'),show=labels&&!editing&&!(typeof simMode!=='undefined'&&simMode)&&!step;
 if(!show){marks.replaceChildren();return}
 if(!marks.querySelector('.leader')){
   marks.innerHTML='<svg class="leader"></svg>'+steps.map((s,i)=>'<button class="pin" data-step="'+(i+1)+'" title="'+s[0]+'">'+(i+1)+'</button>').join('');
   $$('.pin').forEach(a=>wireStep(a));
 }
 const w=stage.clientWidth,h=stage.clientHeight,small=w<600;
 const used=[];let svg='';
 $$('.pin').forEach((pin,i)=>{
   let set=Array.from(objects.values()).filter(m=>m.userData.block.s===i+1);
   pin.hidden=!set.length;if(!set.length)return;
   let match=set.filter(m=>m.userData.block.t===anchors[i]);
   if(!match.length)match=set;
   let [sx,sy]=markerOffsets[i];
   const pick=match.map(m=>project(m.position)).sort((a,b)=>i===1?b[0]-a[0]:i===2?b[0]-a[0]:i===4?a[1]-b[1]:i===3?a[0]-b[0]+(b[1]-a[1])*.6:sx*(b[0]-a[0])+sy*(b[1]-a[1]))[0];
   let [x,y]=pick;
   if(i===2){sy=-1.33;sx=-.27;y-=11}
   if(i===3){sy=-1.55;sx=-1}
   if(i===5){sy=-1.58;sx=1.40}
   if(i===1){sx=.45;sy=2.3}
   if(i===0){sx=-1;sy=.8}
   let len=small?29:clamp(w*.064,41,77);
   let px=clamp(x+sx*(len+len*.48),21,w-21),py=clamp(y+sy*len*.8,small?78:95,h-(small?72:120));
   for(let n=0;n<6&&used.some(p=>Math.hypot(p[0]-px,p[1]-py)<(small?34:49));n++){
      py+=py>h*.55?-37:37;px=clamp(px+sx*12,21,w-21)
   }
   pin.hidden=x<0||x>w||y<0||y>h;
   if(pin.hidden)return;
   used.push([px,py]);pin.style.left=px+'px';pin.style.top=py+'px';
   svg+='<path d="M'+x+' '+y+' L'+(px-sx*len*.44)+' '+py+' H'+px+'" stroke="#e4fbd5" opacity=".8" fill="none" stroke-width="1.3"/><circle cx="'+x+'" cy="'+y+'" r="3.3" fill="#b0f46c" stroke="#1b2c14"/>';
 });
 marks.firstChild.innerHTML=svg
}
function wireStep(a){
 let n=+a.dataset.step;
 a.onmouseenter=()=>highlightStep(n);a.onmouseleave=()=>highlightStep(0);
 a.onclick=()=>gotoStep(n)
}
function gotoStep(n){
 cursor=0;
 if(document.body.classList.contains('wide'))$('#screen').click();
 step=n;completed=false;tab='steps';layer=99;spread=false;
 update();if(innerWidth<=860)window.scrollTo(0,0)
}
function progress(){
 let done=completed?6:Math.max(0,step-1);
 return '<div class="between progress"><strong>Прогресс сборки</strong><span class="count">'+done+' из 6</span></div><div class="track">'+steps.map((_,i)=>'<div class="'+(i<done?'passed':i===step-1?'current':'')+'"></div>').join('')+'</div>'
}
function guidePanel(){
 if(tab==='mats'){
   panel.innerHTML='<div class="between"><strong>'+countLabel(blocks.length)+'</strong><span class="muted">'+countLabel(counts(blocks).length,'вид','вида','видов')+'</span></div><hr>'+inventory(blocks)+info('Нажмите на материал, чтобы подсветить его на схеме. Для каждого полного котла понадобится ведро воды.');
   foot.innerHTML=btn('toSteps',icon('arrow-left')+'К этапам сборки','primary');action('toSteps',()=>gotoStep(0))
 }else if(!step){
   panel.innerHTML=progress()+'<div class="steps">'+steps.map(([name,t],i)=>{
     const list=blocks.filter(b=>b.s===i+1);
     return '<button class="row" data-step="'+(i+1)+'">'+thumb(list.some(b=>b.t===t)?t:list[0]?.t||t)+'<span class="num '+(completed?'done':'')+'">'+(completed?icon('check'):i+1)+'</span><div><strong>'+name+'</strong><small>'+countLabel(list.length)+'</small></div>'+icon('chevron-right')+'</button>'
   }).join('')+'</div>'+(completed?info('Сборка завершена. Проверьте нагрев, воду и положение клапана перед запуском.'):'' );
   $$('.row').forEach(a=>wireStep(a));
   foot.innerHTML=btn('start',(completed?'Собрать заново':'Начать сборку')+icon('arrow-right'),'primary');action('start',()=>gotoStep(1))
 }else{
   let [name,t,desc,tip]=steps[step-1],list=blocks.filter(b=>b.s===step);
   if(!dirty&&step===2)desc=kind===1?'Поставьте магму слева от печи. Сама печь даёт дополнительный жар, пока в ней что-то плавится.':'Уложите магму под котлом и разверните печи к переднему краю. Магма даёт много жара, но требует вёдер лавы; истощённая превращается в незерак. Печи добавляют жар во время плавки.';
   if(!dirty&&step===4)desc=kind===1?'На печь поставьте точёную медь. Слева от магмы положите блок резной меди.':'Поставьте медную обвязку, затем стойки. Вставьте стекло над светокамнем. Соедините стойки медной балкой.';
   if(!dirty&&step===5)desc=kind===1?'На передней стороне точёной меди закрепите рычаг. Продлите трубу наверх и сделайте короткий отвод к бочке.':'Проведите от правой стойки трубу к бочке. По центру балки подвесьте цепь над водой. Закрепите рычаг спереди на медном блоке.';
   if(!dirty&&step===6)desc=kind===1?'Поставьте бочку под боковой решёткой и добавьте рядом фонарь. Для сбора жидкости используйте бутылку.':'Слева от бочки поставьте кварцевую плиту. За плитой разместите наковальню. Бочка должна касаться трубы. Добавьте доски и фонари.';
   if(dirty)desc='Новые блоки показаны ярко. Используйте пошаговый режим для проверки координат своего варианта.';

   panel.innerHTML=btn('overview',icon('arrow-left')+'Все этапы','text')+progress()+'<div class="kicker">ШАГ '+step+' ИЗ 6</div><h2>'+name+'</h2><p>'+(list.length?desc:'В этом варианте этап пуст. Можно перейти дальше.')+'</p>'+(notes[step-1]?'<div class="note">'+escaped(notes[step-1])+'</div>':'')+instruction()+'<h3>На этом этапе</h3>'+inventory(list)+info(tip)+btn('addNote',icon('pencil')+(notes[step-1]?'Изменить заметку':'Добавить заметку'),'text');
   action('addNote',()=>openNote(step));
   setupCursor();action('overview',()=>gotoStep(0));
   foot.innerHTML=btn('prev',icon('arrow-left'),'secondary','Назад')+btn('next',step===6?'Завершить '+icon('check'):'Следующий этап '+icon('arrow-right'),'primary');
   action('prev',()=>gotoStep(step-1));action('next',()=>{if(step===6){step=0;cursor=0;completed=true;update();if(innerWidth<=860)window.scrollTo(0,0)}else gotoStep(step+1)})
 }
 $$('.item').forEach(a=>a.onclick=()=>{highlight=highlight===a.dataset.type?'':a.dataset.type;$$('.item').forEach(q=>q.classList.toggle('hi',q.dataset.type===highlight));markColors()});
}
function editorPanel(){
 const issues=diagnostics();
 panel.innerHTML='<div class="between"><strong>Инструменты</strong>'+'<span>'+btn('empty',icon('trash-2'),'bare','Очистить поле')+btn('restore','Сбросить','text')+'</span>'+'</div><div class="tools">'+
 btn('add',icon('plus'),'','Поставить блок')+btn('erase',icon('eraser'),'','Удалить блок')+btn('turn',icon('rotate-cw'),'','Повернуть блок')+btn('undo',icon('undo-2'),'','Отменить • Ctrl+Z')+btn('redo',icon('redo-2'),'','Повторить • Ctrl+Y')+'</div>'+
 '<div class="editName">'+thumb(selected)+'<b>'+DB.blocks[selected]+'</b></div><div class="assign"><select id="assignment" class="options" aria-label="Этап для установки">'+steps.map((s,i)=>'<option value="'+(i+1)+'">'+(i+1)+'. '+s[0]+'</option>').join('')+'</select>'+btn('note',icon('pencil'),'secondary','Заметка к выбранному этапу')+'</div><h3>Палитра блоков</h3><input class="options" id="search" placeholder="Найти блок…" aria-label="Поиск блока"><div class="palette"></div>';
 action('note',()=>openNote(chosenStep));$('#assignment').value=chosenStep;$('#assignment').onchange=e=>chosenStep=+e.target.value;
 const refreshPalette=()=>{
  const q=$('#search').value.toLowerCase().trim();
  $('.palette').innerHTML=typeKeys.filter(t=>(t+' '+DB.blocks[t]).toLowerCase().replaceAll('ё','е').includes(q.replaceAll('ё','е'))).map(t=>'<button data-t="'+t+'" class="'+(t===selected?'sel':'')+'" title="'+DB.blocks[t]+'" aria-label="'+DB.blocks[t]+'">'+thumb(t)+'</button>').join('');
  $$('.palette button').forEach(el=>el.onclick=()=>{
    selected=el.dataset.t;chosenStep=Math.max(1,group(selected));$('#assignment').value=chosenStep;
    $('.editName').innerHTML=thumb(selected)+'<b>'+DB.blocks[selected]+'</b>';tool='add';refreshPalette();showTool()
  });
 };
 refreshPalette();$('#search').oninput=refreshPalette;
 function showTool(){
  for(const name of ['add','erase','turn'])$('#'+name).classList.toggle('on',tool===name);
  $('#editHint').textContent=tool==='erase'?'Нажмите на блок для удаления':tool==='turn'?'Нажмите на блок для поворота':'Поставить • '+DB.blocks[selected]
 }
 for(const name of ['add','erase','turn'])action(name,()=>{tool=name;showTool()});
 showTool();$('#undo').disabled=!past.length;$('#redo').disabled=!future.length;
 action('undo',()=>historyMove(past,future));action('redo',()=>historyMove(future,past));action('restore',()=>loadPreset(kind));action('empty',()=>display('<h2>Очистить поле?</h2><p>Все блоки будут убраны. Изменение можно отменить.</p>'+btn('confirm','Очистить','primary'),()=>{commit([]);frame(true);controls()}));
 foot.innerHTML=btn('diagnostics',icon(issues.length?'triangle-alert':'circle-check')+' Проверка'+(issues.length?' · '+issues.length:''),'secondary')+btn('finish','Готово '+icon('check'),'primary');
 action('finish',()=>mode(false));action('diagnostics',()=>display('<h2>Проверка схемы</h2>'+info(issues.length?issues.join('<br>'):'Базовые связи в порядке.',!!issues.length)+'<p>Проверяются вода, соседство котлов, нагрев, длина труб, опора рычага и связь с приёмниками. Это предварительная проверка схемы. Состояние мира и фактическую работу установки определяет сервер R105.</p>'))
}
function controls(){
 const inSim=typeof simMode!=='undefined'&&simMode;
 const inLearn=typeof learnMode!=='undefined'&&learnMode;
 $('#labels').hidden=editing||inSim||inLearn||!!step;$('#labels').classList.toggle('on',labels);
 if($('#stitchBtn')){$('#stitchBtn').hidden=!!spread;$('#stitchBtn').classList.toggle('on',typeof simStitch!=='undefined'&&simStitch);}
 $('#orbit').classList.toggle('on',spin);$('#pct').textContent=Math.round(zoom*100)+'%';
 $('#explode').classList.toggle('on',spread);$('#explode').disabled=editing||inSim;
 const top=bounds(step?blocks.filter(b=>b.s<=step):blocks).b.y;
 $('#cut').max=top;$('#cut').value=Math.min(top,layer);
 $('#height').textContent=layer>=top?'Все':(layer+1)+' из '+(top+1);
 $('#levels').classList.toggle('on',layer<top||spread);
 $('#levels span').textContent=layer<top?'Слой '+(layer+1):'Слои'
}
function update(keep=false){
 const inSim=typeof simMode!=='undefined'&&simMode;
 const scroll=panel.scrollTop,q=$('#search')?.value;
 highlight='';hoverStep=0;hoverKey='';outline.visible=false;$('#tooltip').hidden=true;
 const inLearn=typeof learnMode!=='undefined'&&learnMode;
 $('#tabs').hidden=editing||inSim||inLearn;$('#editHint').hidden=!editing&&!inSim&&!inLearn;
 $('#guide').classList.toggle('selected',!editing&&!inSim&&!inLearn);$('#edit').classList.toggle('selected',editing&&!inSim&&!inLearn);
 if($('#sim'))$('#sim').classList.toggle('selected',inSim);
 if($('#learn'))$('#learn').classList.toggle('selected',inLearn);
 $('#stepsTab').classList.toggle('selected',tab==='steps');$('#matsTab').classList.toggle('selected',tab==='mats');
 setStats();
 if(inLearn&&typeof learnPanel==='function')learnPanel();
 else if(inSim&&typeof simPanel==='function')simPanel();
 else editing?editorPanel():guidePanel();
 if(keep&&q&&$('#search')){$('#search').value=q;$('#search').oninput()}
 panel.scrollTop=keep?scroll:0;
 if((!editing&&!inSim)||!keep)frame();controls();rebuild()
}
function mode(value){
 cursor=0;if(typeof learnMode!=='undefined'){learnMode=false;clearLearnOverlay();}if(typeof applyTripPreview==='function')applyTripPreview(-1);if(typeof setSimMode==='function')setSimMode(false);editing=value;spin=false;step=0;layer=99;spread=false;tab='steps';update();window.scrollTo(0,0)
}
function historyMove(from,to){
 if(!from.length)return;
 to.push(serial());let q=from.pop();blocks=q.blocks;kind=q.kind;dirty=q.dirty;notes=q.notes||Array(6).fill('');layer=99;completed=false;storeLocal();update(true)
}
function commit(list){
 if(list.length>900)return notify('Лимит редактора — 900 блоков');
 past.push(serial());if(past.length>90)past.shift();future.length=0;blocks=list;completed=false;dirty=true;storeLocal();update(true)
}
function replaceAll(q){
 const wasSim=typeof simMode!=='undefined'&&simMode;
 past.push(serial());future.length=0;blocks=q.blocks;kind=q.kind;dirty=q.dirty;notes=q.notes||Array(6).fill('');completed=false;storeLocal();frame(true);
 if(wasSim){cursor=0;editing=false;spin=false;step=0;layer=99;spread=false;if(typeof simResetOnLoad==='function')simResetOnLoad();update();window.scrollTo(0,0)}
 else mode(editing)
}
function loadPreset(i){
 hideMenus();
 const apply=()=>replaceAll({kind:i,blocks:buildPreset(i),dirty:false});
 if(dirty||notes.some(Boolean))display('<h2>Открыть исходную схему?</h2><p>Текущая правка останется в истории до закрытия страницы. Чтобы оставить отдельную копию, сначала сохраните файл.</p>'+btn('confirm','Открыть схему','primary'),apply);
 else apply()
}
function display(html,accept){
 $('#body').innerHTML=html;$('#modal').showModal();action('confirm',()=>{$('#modal').close();accept?.()})
}
function hideMenus(){$('#presets').hidden=true;$('#levelMenu').hidden=true}
function changeZoom(r){zoom=clamp(r,.35,3.8);needsDraw=true;controls()}
const outline=new T.LineSegments(new T.EdgesGeometry(new T.BoxGeometry(1.012,1.012,1.012)),new T.LineBasicMaterial({color:0xb0f46c,transparent:true,opacity:.9}));
outline.visible=false;scene.add(outline);
function editBlock(hit,del,replace=false){
 if(!hit)return;
 const b=hit.b;let list=blocks.slice(),i=b?list.indexOf(b):-1;
 if(del||tool==='erase'){
   if(!b)return;list.splice(i,1)
 }else if(tool==='turn'){
   if(!b)return;
   if(!['furnace','blast_furnace','lever','anvil','campfire','soul_campfire','barrel','lightning_rod','iron_chain','copper_chain'].includes(b.t))return notify('Этот блок не меняет ориентацию');
   list[i]={...b,r:(b.r+1)%turns(b.t)}
 }else{
   const p=b?vec(b).add(replace?V():hit.d):hit.floor;
   if(replace&&b)list.splice(i,1);
   if(Math.abs(p.x)>20||Math.abs(p.z)>20||p.y<0||p.y>24)return notify('За пределами поля 41 × 41 × 25');
   if(list.some(q=>at(q)===at(p)))return notify('Здесь уже стоит блок. Проверьте скрытые слои.');
   if(selected==='lever'&&(!b||hit.d.y||!isFull(b.t)))return notify('Выберите боковую грань сплошного блока');
   let r=selected==='lever'?sides.findIndex(d=>V(...d).equals(hit.d)):0;
   list.push({t:selected,x:p.x,y:p.y,z:p.z,r,s:chosenStep});
   if(layer<p.y)layer=p.y;
 }
 commit(list)
}
function hover(e){
 let hit=pick(e),b=hit?.b;
 const tip=$('#tooltip');tip.hidden=!b;
 if(b){
   const area=stage.getBoundingClientRect();
   tip.innerHTML=DB.blocks[b.t]+'<small>Шаг '+b.s+' · X '+b.x+' &nbsp; Y '+b.y+' &nbsp; Z '+b.z+'</small>';
   tip.style.left=clamp(e.clientX-area.left+15,6,stage.clientWidth-tip.offsetWidth-8)+'px';
   tip.style.top=clamp(e.clientY-area.top+18,5,stage.clientHeight-tip.offsetHeight-8)+'px';
 }
 outline.visible=editing&&!!hit;
 if(outline.visible){
   outline.position.copy(b?vec(b):hit.floor);
   if(tool==='add'&&b)outline.position.add(hit.d);
   outline.material.color.setHex(tool==='erase'?0xff8278:0xb0f46c)
 }
 hoverKey=b?at(b):'';markColors();
}
function clearHover(){$('#tooltip').hidden=true;hoverKey='';outline.visible=false;markColors()}
let pointers=new Map(),gesture=null;
canvas.oncontextmenu=e=>e.preventDefault();
canvas.onpointerdown=e=>{
 hideMenus();canvas.setPointerCapture(e.pointerId);pointers.set(e.pointerId,[e.clientX,e.clientY]);spin=false;controls();clearHover();
 gesture={x:e.clientX,y:e.clientY,yaw,pitch,panX,panY,btn:e.button,move:e.shiftKey||e.button!==0,drag:false};
 if(pointers.size>=2){
   const [a,b]=[...pointers.values()];gesture.pinch=Math.hypot(a[0]-b[0],a[1]-b[1])||1;gesture.drag=true;gesture.zoom=zoom;
   gesture.center=[(a[0]+b[0])/2,(a[1]+b[1])/2]
 }
};
canvas.onpointermove=e=>{
 if(!pointers.has(e.pointerId)){if(e.pointerType==='mouse')hover(e);return}
 pointers.set(e.pointerId,[e.clientX,e.clientY]);
 const g=gesture;if(!g)return;
 if(g.pinch){
   if(pointers.size!==2)return;const [a,b]=[...pointers.values()];
   changeZoom(g.zoom*Math.hypot(a[0]-b[0],a[1]-b[1])/g.pinch);
   panX=g.panX+(a[0]+b[0])/2-g.center[0];panY=g.panY+(a[1]+b[1])/2-g.center[1];
 }else{
   const x=e.clientX-g.x,y=e.clientY-g.y;
   if(!g.drag&&Math.hypot(x,y)<5)return;
   g.drag=true;
   if(g.move){panX=g.panX+x;panY=g.panY+y}
   else{yaw=g.yaw-x*.009;pitch=clamp(g.pitch+y*.008,.055,1.56)}
 }
 needsDraw=true
};
canvas.onpointerup=e=>{
 const g=gesture;pointers.delete(e.pointerId);
 if(g&&!g.drag){
   const h=pick(e);
   if(typeof simMode!=='undefined'&&simMode){if(h?.b&&g.btn===0&&typeof simClickBlock==='function')simClickBlock(h.b)}
   else if(editing)editBlock(h,g.btn===2,e.shiftKey);
   else if(h?.b&&g.btn===0)gotoStep(h.b.s);
 }
 if(!pointers.size)gesture=null;
};
canvas.onpointercancel=()=>{gesture=null;pointers.clear()};canvas.onpointerleave=clearHover;
canvas.onwheel=e=>{e.preventDefault();clearHover();changeZoom(zoom*Math.exp(-e.deltaY*.0012))};
action('guide',()=>mode(false));action('edit',()=>mode(true));
action('choose',()=>{let open=$('#presets').hidden;hideMenus();$('#presets').hidden=!open});
action('levels',()=>{let open=$('#levelMenu').hidden;hideMenus();$('#levelMenu').hidden=!open});
document.addEventListener('pointerdown',e=>{if(!e.target.closest('.popover,#choose,#levels'))hideMenus()});
action('stepsTab',()=>gotoStep(0));action('matsTab',()=>{tab='mats';cursor=0;step=0;layer=99;update()});
action('labels',()=>{labels=!labels;controls();needsDraw=true});
$('#cut').oninput=e=>{layer=+e.target.value===+e.target.max?99:+e.target.value;controls();rebuild()};
action('explode',()=>{spread=!spread;controls();rebuild()});
action('top',()=>{yaw=0;pitch=1.569;panX=panY=0;spin=false;needsDraw=true;controls();hideMenus()});
action('orbit',()=>{spin=!spin;controls()});
action('in',()=>changeZoom(zoom*1.2));action('out',()=>changeZoom(zoom/1.2));action('pct',()=>changeZoom(1));
action('home',()=>{frame(true);layer=99;spread=false;controls();rebuild()});
action('screen',()=>{let full=document.body.classList.toggle('wide');$('#screen').innerHTML=icon(full?'minimize':'maximize');$('#screen').title=full?'Выйти из просмотра':'На весь экран';resize()});
action('close',()=>$('#modal').close());
action('save',()=>{
 const blob=new Blob([JSON.stringify(serial(),null,2)],{type:'application/json'});
 let a=document.createElement('a');a.href=URL.createObjectURL(blob);a.download='CopiMine-'+['factory','small','large','scrubber'][kind]+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),2000);
 notify('Схема экспортирована в JSON')
});
action('load',()=>$('#file').click());
$('#file').onchange=async e=>{
 const file=e.target.files[0];if(!file)return;
 try{
   if(file.size>500000)throw Error();
   const q=JSON.parse(await file.text()),clean=validate(q);replaceAll({kind:q.kind,blocks:clean,dirty:q.dirty!==false,notes:q.notes});notify('Схема открыта')
 }catch{notify('Нужен корректный файл схемы CopiMine в формате JSON')}
 e.target.value=''
};
action('help',()=>display('<h2>Как пользоваться</h2><p>Выберите размер установки вверху слева. Цифры на модели открывают этапы. На каждом этапе новые блоки ярче предыдущих. Наведите мышь на блок, чтобы увидеть его координаты.</p><h3>Управление</h3><p>Левая кнопка вращает, правая перемещает, колесо приближает. На телефоне вращайте одним пальцем, масштабируйте и двигайте двумя. Раздвиньте слои, чтобы заглянуть внутрь.</p><h3>Редактор</h3><p>Выберите блок и нажмите на грань или свободную клетку пола. Shift + клик заменяет блок. Правый клик удаляет. Инструмент со стрелкой поворачивает. Ctrl+Z и Ctrl+Y отменяют и возвращают правку. Меню у палитры задаёт этап установки блока. Карандаш рядом открывает заметку к этому этапу.</p><p>Изменения запоминаются в этом браузере, если доступно локальное хранилище. Сохраните JSON отдельно для переноса или отправки. Схема не меняет мир на сервере.</p><h3>Варка · R105</h3><p>Подайте топливо и добавьте компоненты. До 50% готовности Shift + ПКМ палкой загрузит ещё одну порцию из инвентаря. Золотые отметки на 25, 50 и 75% — моменты для помешивания (2 из 3 достаточно для максимального качества). При росте давления откройте клапан. Shift + ПКМ пустой рукой покажет состояние. Переключитесь на вкладку «Симуляция», чтобы проверить нагрев, давление, пар, скруббер, улики и все 4 модуля выдачи прямо на своей схеме.</p><p class="muted">Локальный конструктор CopiMine. Блоки из вашего Minecraft Java 26.4. Схема показывает ванильные блоки без дополнительных эффектов мода.</p>'));
document.addEventListener('keydown',e=>{
 if($('#modal').open||/INPUT|SELECT/.test(e.target.tagName))return;
 if(e.key==='Escape'){hideMenus();if(document.body.classList.contains('wide'))$('#screen').click();else if(step)gotoStep(0)}
 if(editing&&(e.ctrlKey||e.metaKey)){
   if(e.code==='KeyZ'){e.preventDefault();$(e.shiftKey?'#redo':'#undo').click()}
   if(e.code==='KeyY'){e.preventDefault();$('#redo').click()}
 }
 if(cursor&&['ArrowRight','ArrowLeft'].includes(e.key)){e.preventDefault();$(e.key==='ArrowRight'?'#blockNext':'#blockPrev').click();return}
 if(!editing&&e.key==='ArrowRight')$(step?'#next':'#start')?.click();
 if(!editing&&e.key==='ArrowLeft'&&step)gotoStep(step-1)
});
async function start(){
 await prepareAssets();
 for(let t of typeKeys)thumbnail(t);
 $('#logo').src=thumbs.grass_block;
 try{const q=JSON.parse(localStorage.getItem(storage));if(q){blocks=validate(q);kind=q.kind;dirty=!!q.dirty;notes=q.notes||notes}}catch{}
 $$('button[title]').forEach(a=>{if(!a.textContent.trim())a.setAttribute('aria-label',a.title)});
 resize();frame(true);update();$('#loading').hidden=true;requestAnimationFrame(draw);
}
start().catch(e=>{$('#loading').textContent='Ошибка загрузки модели • '+e.message;console.error(e)});

// Only static authored handbook text; import files and player content are never injected into markup.
document.getElementById('readBook')?.addEventListener('click',()=>{const dialog=document.getElementById('mechanicsHelp');const body=document.getElementById('bookText');
 if(!body.children.length)for(const row of (DB.plantGuide||'').split('\n')){if(!row.trim()||/^\|[-:| ]+\|$/.test(row))continue;
 const heading=/^#{1,4}\s/.test(row),item=document.createElement(heading?'h3':'p');item.textContent=row.replace(/^#{1,4}\s*/,'').replace(/\*\*|`/g,'').replace(/^\|\s*|\s*\|$/g,'').replace(/\s*\|\s*/g,' · ');body.append(item);}dialog.showModal();});
