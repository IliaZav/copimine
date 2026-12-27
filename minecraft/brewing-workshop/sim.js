/* CopiMine R87/R88 Live Vanilla-Multiblock Brewing Simulator */
let simMode=false,simStitch=true;
const simFx=new T.Group();scene.add(simFx);

const RECIPES=[
 {id:'distill',name:'Дистиллят',out:'Бочка',color:0x4ce07a,foam:0xb8ffcb,heatReq:'any',need:'barrel',desc:'Жидкость в бочку · выдержка I → III повышает чистоту.'},
 {id:'powder',name:'Кристалл-порошок',out:'Кварцевый лоток',color:0x5ce1ff,foam:0xd4f7ff,heatReq:'high',need:'smooth_quartz_slab',desc:'Выпаривание на кварцевой плите · рост кристаллов.'},
 {id:'smoke',name:'Курительная смесь',out:'Сушилка',color:0xd8963e,foam:0xffe0a8,heatReq:'any',need:'spruce_planks',desc:'Окуривание на сушилке · скрутка без потери запаха.'},
 {id:'tablet',name:'Таблетки (Пресс)',out:'Наковальня',color:0xc96dff,foam:0xf0c9ff,heatReq:'soul',need:'anvil',desc:'Огонь душ или сильный жар · 3 удара прессом.'}
];
const ROOMS=[
 {id:'closed',name:'Закрытый подвал',vent:0.12,smokeOut:0,note:'Пар остаётся в комнате, оседает на стенах и мутит сознание.'},
 {id:'hole',name:'Дырка в крыше',vent:0.88,smokeOut:1,note:'Пар уходит в небо: безопасно внутри, но дым виден снаружи.'},
 {id:'scrubber',name:'Водный скруббер',vent:0.96,smokeOut:0,note:'Выхлоп идёт в котёл с водой: нет дыма снаружи и нет угара.'},
 {id:'hangar',name:'Ангар ×20',vent:0.65,smokeOut:0.3,note:'20 установок объединяются в 1 расчёт комнаты (~0.02 мс/тик на сервере, пар рендерится у клиента).'}
];

const sim={
 running:true,recipe:0,room:0,exploded:false,explodeT:0,
 fuel:55,temp:68,pressure:18,progress:0,portions:1,maxPortions:3,
 stirs:[false,false,false],stirHits:0,stirAnim:0,valveOpen:0,
 roomSteam:0,residue:0,batchId:'7A4F',
 barrelFill:0,barrelAge:0,trayCrystals:0,rackHerbs:0,pressStage:0,pressAnim:0,
 produced:0,lastTime:0,uiStamp:0,log:[]
};

function simLog(text){
 const t=new Date().toLocaleTimeString('ru-RU',{hour:'2-digit',minute:'2-digit',second:'2-digit'});
 sim.log.unshift(t+' · '+text);if(sim.log.length>14)sim.log.length=14;
}
function simActive(){return simMode&&!document.hidden}
function setSimMode(v){
 simMode=!!v;
 if(!simMode){simFx.clear();const h=$('#hazeOverlay');if(h){h.style.opacity='0';h.classList.remove('danger')}}
}

function simResetOnLoad(){
 sim.exploded=false;sim.explodeT=0;sim.room=kind===3?2:0;
 simLog('Загружена схема: '+presets[kind]+'.');
}
function analyzeRig(){
 const mapB=new Map(blocks.map(b=>[at(b),b]));
 const isScrubber=b=>b.t==='water_cauldron'&&!heat(mapB.get(next(b,DIR.down))?.t)&&/grate|wall|bars/.test(mapB.get(next(b,DIR.up))?.t||'');
 const vats=blocks.filter(b=>b.t==='water_cauldron'&&!isScrubber(b));
 const scrubbers=blocks.filter(isScrubber);
 const heaters=vats.map(v=>mapB.get(next(v,DIR.down))).filter(b=>b&&heat(b.t));
 const hasSoul=heaters.some(h=>h.t==='soul_campfire');
 const casing=t=>/copper_block|cut_copper|chiseled_copper|iron_block|furnace|glass/.test(t);
 const pipeT=t=>/grate|chain|rod|bars|wall/.test(t);
 const queue=vats.concat(heaters),seen=new Set(queue.map(at));
 const shells=[],pipes=[],exhausts=[];
 for(let i=0;i<queue.length;i++){
  const b=queue[i];
  for(const d of Object.values(DIR)){
   const n=mapB.get(next(b,d));if(!n||seen.has(at(n)))continue;
   if(casing(n.t)){seen.add(at(n));queue.push(n);shells.push(n)}
   else if(pipeT(n.t)){seen.add(at(n));queue.push(n);pipes.push(n)}
  }
 }
 for(const p of pipes){
  const deg=Object.values(DIR).filter(d=>mapB.has(next(p,d))).length;
  if(!mapB.has(next(p,DIR.up))&&(deg<=1||p.y>=5))exhausts.push(p);
 }
 const levers=blocks.filter(b=>b.t==='lever');
 const barrels=blocks.filter(b=>b.t==='barrel');
 const trays=blocks.filter(b=>b.t==='smooth_quartz_slab');
 const racks=blocks.filter(b=>b.t==='spruce_planks'||b.t==='iron_chain'||b.t==='copper_chain');
 const presses=blocks.filter(b=>b.t==='anvil'||b.t==='smithing_table');
 const glasses=blocks.filter(b=>b.t.includes('glass'));
 const hasScrubber=scrubbers.length>0;
 const cooling=Math.min(1,pipes.length/18);
 return {vats,heaters,hasSoul,shells,pipes,exhausts,levers,barrels,trays,racks,presses,glasses,hasScrubber,cooling};
}

let rigInfo=analyzeRig();
const simRefs={liquids:[],bubbles:[],stirrer:null,needle:null,steamJets:[],roomClouds:[],stains:[],sight:[],outputs:{barrel:null,tray:[],rack:[],hammer:null},debris:[],ring:null};

function makeMat(color,opacity=1,add=false){
 return new T.MeshBasicMaterial({color,transparent:opacity<1||add,opacity,depthWrite:opacity>=1&&!add,blending:add?T.AdditiveBlending:T.NormalBlending,side:T.DoubleSide});
}
function clearSimFx(){
 simFx.traverse(o=>{if(o.geometry&&o.geometry!==square)o.geometry.dispose();if(o.material)o.material.dispose()});
 simFx.clear();
 simRefs.liquids=[];simRefs.bubbles=[];simRefs.stirrer=null;simRefs.needle=null;simRefs.steamJets=[];
 simRefs.roomClouds=[];simRefs.stains=[];simRefs.sight=[];simRefs.debris=[];simRefs.ring=null;
 simRefs.outputs={barrel:null,tray:[],rack:[],hammer:null};
}

function simRebuild(){
 clearSimFx();
 rigInfo=analyzeRig();
 sim.maxPortions=Math.max(1,Math.min(9,rigInfo.vats.length||1));
 if(sim.portions>sim.maxPortions)sim.portions=sim.maxPortions;
 if(!simMode||spread)return;
 const rec=RECIPES[sim.recipe];

 // 1. Diegetic R87/R88 vanilla stitching overlay (hearth perimeter frame, elevated vat manifold, external pipe straps)
 if(simStitch&&!sim.exploded){
  if(rigInfo.heaters.length){
   let minX=99,maxX=-99,minZ=99,maxZ=-99,y=rigInfo.heaters[0].y;
   for(const h of rigInfo.heaters){minX=Math.min(minX,h.x);maxX=Math.max(maxX,h.x);minZ=Math.min(minZ,h.z);maxZ=Math.max(maxZ,h.z)}
   const w=maxX-minX+1.18,d=maxZ-minZ+1.18,cx=(minX+maxX)/2,cz=(minZ+maxZ)/2,frameY=y-.465;
   const ironMat=makeMat(0x2a2f38,0.95);
   for(const [sx,sz,px,pz] of [[w,.08,cx,cz-d/2],[w,.08,cx,cz+d/2],[.08,d,cx-w/2,cz],[.08,d,cx+w/2,cz]]){
    const bar=new T.Mesh(new T.BoxGeometry(sx,.07,sz),ironMat.clone());bar.position.set(px,frameY,pz);simFx.add(bar);
   }
  }
  if(rigInfo.vats.length>1){
   let minX=99,maxX=-99,minZ=99,maxZ=-99,y=rigInfo.vats[0].y;
   for(const v of rigInfo.vats){minX=Math.min(minX,v.x);maxX=Math.max(maxX,v.x);minZ=Math.min(minZ,v.z);maxZ=Math.max(maxZ,v.z)}
   const cx=(minX+maxX)/2,cz=(minZ+maxZ)/2,hdrY=y+1.26;
   const pipeM=makeMat(0xb8663f,0.95),bandM=makeMat(0x528f7e,0.95);
   const spanX=Math.max(.4,maxX-minX+1.04),spanZ=Math.max(.4,maxZ-minZ+1.04);
   const rail=new T.Mesh(new T.BoxGeometry(spanX,.11,.11),pipeM.clone());rail.position.set(cx,hdrY,minZ-.44);simFx.add(rail);
   for(const v of rigInfo.vats){
    const drop=new T.Mesh(new T.BoxGeometry(.09,.62,.09),bandM.clone());drop.position.set(v.x,hdrY-.34,v.z-.42);simFx.add(drop);
   }
   // Copper corner rivets on casing
   const collar=new T.Mesh(new T.BoxGeometry(spanX+.14,.08,spanZ+.14),makeMat(0x9d5332,.55));collar.position.set(cx,y-.44,cz);simFx.add(collar);
  }
  // External square-bevel copper straps on pipes
  for(const p of rigInfo.pipes){
   if(!p.t.includes('grate')&&!p.t.includes('wall'))continue;
   const strap=new T.Mesh(new T.BoxGeometry(1.06,.11,1.06),makeMat(0xc46d40,0.92));
   strap.position.set(p.x,p.y,p.z);simFx.add(strap);
  }
  // Glowing sight-glass fluid column
  for(const g of rigInfo.glasses){
   const col=new T.Mesh(new T.BoxGeometry(.52,.78,.52),makeMat(rec.color,0.68));
   col.position.set(g.x,g.y,g.z);simFx.add(col);simRefs.sight.push(col);
  }
 }

 // 2. Volumetric swirling liquid + bubbles + golden stir ring + stirrer inside connected cauldrons
 if(!sim.exploded&&rigInfo.vats.length){
  let cx=0,cz=0,vy=rigInfo.vats[0].y;
  for(const v of rigInfo.vats){
   cx+=v.x;cz+=v.z;
   const surf=new T.Mesh(new T.BoxGeometry(.76,.14,.76),makeMat(rec.color,0.88));
   surf.position.set(v.x,v.y+.24,v.z);simFx.add(surf);simRefs.liquids.push(surf);
   const foam=new T.Mesh(new T.RingGeometry(.22,.35,16),makeMat(rec.foam,0.72));
   foam.rotation.x=-Math.PI/2;foam.position.set(v.x,v.y+.33,v.z);simFx.add(foam);simRefs.liquids.push(foam);
   for(let i=0;i<3;i++){
    const b=new T.Mesh(new T.BoxGeometry(.09,.09,.09),makeMat(rec.foam,0.85));
    b.userData={base:V(v.x,v.y+.32,v.z),ph:i*2.1+v.x*.7};simFx.add(b);simRefs.bubbles.push(b);
   }
  }
  cx/=rigInfo.vats.length;cz/=rigInfo.vats.length;
  // Animated ladle / stirrer
  const st=new T.Group();st.position.set(cx,vy+.42,cz);
  const shaft=new T.Mesh(new T.BoxGeometry(.09,1.25,.09),makeMat(0xd48d57,1));shaft.position.y=.48;st.add(shaft);
  const blade=new T.Mesh(new T.BoxGeometry(.44,.12,.14),makeMat(0x8a5130,1));blade.position.y=-.12;st.add(blade);
  simFx.add(st);simRefs.stirrer=st;
  // Golden timing ring above cauldrons (lights up at 25/50/75%)
  const ring=new T.Mesh(new T.RingGeometry(.55,.68,28),makeMat(0xffd86b,0.0,true));
  ring.rotation.x=-Math.PI/2;ring.position.set(cx,vy+.42,cz);simFx.add(ring);simRefs.ring=ring;
 }

 // 3. 3D Brass Pressure Gauge next to lever (or first copper block)
 if(!sim.exploded&&(rigInfo.levers.length||rigInfo.shells.length)){
  const anchor=rigInfo.levers[0]||rigInfo.shells[0];
  const g=new T.Group();
  g.position.set(anchor.x,anchor.y+.72,anchor.z+.42);
  const dial=new T.Mesh(new T.CylinderGeometry(.32,.32,.08,16),makeMat(0xc88a3a,1));dial.rotation.x=Math.PI/2;g.add(dial);
  const face=new T.Mesh(new T.CircleGeometry(.26,16),makeMat(0x161b22,1));face.position.z=.045;g.add(face);
  const needle=new T.Mesh(new T.BoxGeometry(.04,.22,.03),makeMat(0xff5245,1));needle.position.set(0,.05,.06);
  const pivot=new T.Group();pivot.add(needle);g.add(pivot);
  simFx.add(g);simRefs.needle=pivot;
 }

 // 4. Pipe steam exhaust jets + room ceiling clouds + wall residue evidence stains
 const exhaustPts=rigInfo.exhausts.length?rigInfo.exhausts:rigInfo.vats;
 if(!sim.exploded){
  for(const e of exhaustPts.slice(0,3)){
   for(let i=0;i<5;i++){
    const s=new T.Sprite(new T.SpriteMaterial({map:smokes[i%smokes.length]||soft,transparent:true,depthWrite:false,color:0xdbe7ef,opacity:.0}));
    s.userData={base:V(e.x,e.y+.52,e.z),i};simFx.add(s);simRefs.steamJets.push(s);
   }
  }
  const bnd=bounds(blocks);
  for(let i=0;i<10;i++){
   const c=new T.Sprite(new T.SpriteMaterial({map:soft,transparent:true,depthWrite:false,color:0x9fc4a9,opacity:0}));
   const ang=i*.628;
   c.userData={base:V(bnd.mid.x+Math.cos(ang)*2.6,bnd.b.y+.6+(i%3)*.35,bnd.mid.z+Math.sin(ang)*2.2),i};
   c.scale.setScalar(2.6+(i%3)*.7);simFx.add(c);simRefs.roomClouds.push(c);
  }
  // Wall soot/condensation stains on casing blocks (evidence!)
  for(const c of rigInfo.shells.slice(0,6)){
   const st=new T.Mesh(new T.BoxGeometry(1.03,.32,1.03),makeMat(0x3b4d3f,0.0));
   st.position.set(c.x,c.y+.25,c.z);simFx.add(st);simRefs.stains.push(st);
  }
 }

 // 5. All 4 Output Module 3D visuals (Barrel, Quartz Powder Tray, Herb Rack, Tablet Press)
 if(!sim.exploded){
  if(rigInfo.barrels.length){
   const b=rigInfo.barrels[0];
   const glow=new T.Mesh(new T.RingGeometry(.22,.46,16),makeMat(0x52eb84,0.0,true));
   glow.rotation.x=-Math.PI/2;glow.position.set(b.x,b.y+.54,b.z);simFx.add(glow);simRefs.outputs.barrel=glow;
  }
  if(rigInfo.trays.length){
   const tr=rigInfo.trays[0];
   for(let i=0;i<5;i++){
    const cr=new T.Mesh(new T.OctahedronGeometry(.11,0),makeMat(0x7beeff,0.92));
    cr.position.set(tr.x+((i%3)-1)*.22,tr.y+.12,tr.z+(Math.floor(i/3)-.5)*.24);
    cr.scale.setScalar(0.01);simFx.add(cr);simRefs.outputs.tray.push(cr);
   }
  }
  if(rigInfo.racks.length){
   const rk=rigInfo.racks[0];
   for(let i=0;i<3;i++){
    const hb=new T.Mesh(new T.BoxGeometry(.14,.32,.14),makeMat(0xc58a36,0.95));
    hb.position.set(rk.x+(i-1)*.24,rk.y+.66,rk.z);hb.scale.setScalar(0.01);simFx.add(hb);simRefs.outputs.rack.push(hb);
   }
  }
  if(rigInfo.presses.length){
   const pr=rigInfo.presses[0];
   const hm=new T.Group();hm.position.set(pr.x,pr.y+1.15,pr.z);
   const head=new T.Mesh(new T.BoxGeometry(.48,.22,.28),makeMat(0x6c7585,1));
   const handle=new T.Mesh(new T.BoxGeometry(.1,.55,.1),makeMat(0x9a6439,1));handle.position.y=.35;
   const pill=new T.Mesh(new T.CylinderGeometry(.12,.12,.06,12),makeMat(0xd580ff,1));pill.position.y=-.62;
   hm.add(head,handle,pill);simFx.add(hm);simRefs.outputs.hammer=hm;
  }
 }

 // 6. Explosion shockwave + scattered debris when overstoked
 if(sim.exploded){
  const bnd=bounds(blocks);
  for(let i=0;i<24;i++){
   const d=new T.Mesh(new T.BoxGeometry(.38,.38,.38),makeMat(i%3===0?0xff6d2e:i%3===1?0x9e5936:0x363b45,0.95));
   const ang=i*.52,spd=1.2+(i%5)*.45;
   d.userData={origin:bnd.mid.clone(),dir:V(Math.cos(ang)*spd,1.1+(i%4)*.45,Math.sin(ang)*spd)};
   simFx.add(d);simRefs.debris.push(d);
  }
 }
}

function triggerExplosion(){
 sim.exploded=true;sim.explodeT=0;sim.pressure=100;sim.temp=180;sim.roomSteam=100;sim.residue=100;
 simLog('КРИТИЧЕСКИЙ ПЕРЕГРЕВ! Взрыв установки (эквивалент 5 TNT).');
 notify('Взрыв установки! Давление превысило предел (5 TNT).');
 simRebuild();simPanel();
}
function repairRig(){
 sim.exploded=false;sim.explodeT=0;sim.fuel=50;sim.temp=65;sim.pressure=15;sim.progress=0;
 sim.stirs=[false,false,false];sim.stirHits=0;sim.roomSteam=10;
 simLog('Цех восстановлен. Котлы заполнены водой.');
 simRebuild();simPanel();
}

function simAction(kindAct){
 if(sim.exploded&&kindAct!=='repair')return notify('Установка разрушена. Нажмите «Восстановить цех».');
 const rec=RECIPES[sim.recipe];
 if(kindAct==='stoke'){
  sim.fuel=Math.min(100,sim.fuel+28);sim.temp=Math.min(185,sim.temp+24);sim.pressure=Math.min(105,sim.pressure+19);
  simLog('Подкинуто топливо · жар '+Math.round(sim.temp)+'°C, давление '+Math.round(sim.pressure)+'%.');
  if(sim.pressure>=100)return triggerExplosion();
 }else if(kindAct==='portion'){
  if(sim.progress>50)return notify('Догрузить порции можно только до 50% варки.');
  if(sim.portions>=sim.maxPortions)return notify('Все котлы заняты ('+sim.maxPortions+'/'+sim.maxPortions+').');
  sim.portions++;sim.pressure=Math.min(99,sim.pressure+6);
  simLog('Shift + ПКМ палкой: добавлена порция ('+sim.portions+'/'+sim.maxPortions+').');
 }else if(kindAct==='stir'){
  sim.stirAnim=1;
  const targets=[25,50,75];
  let idx=targets.findIndex((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
  if(idx>=0){
   sim.stirs[idx]=true;sim.stirHits++;
   simLog('Точное помешивание на '+targets[idx]+'% ('+sim.stirHits+'/3 · 2 из 3 достаточно для макс. качества).');
   notify('Точное помешивание! ('+sim.stirHits+'/3)');
  }else{
   simLog('Помешивание вне золотого окна (ловите 25%, 50% или 75%).');
  }
 }else if(kindAct==='valve'){
  sim.valveOpen=1;
  const drop=Math.min(sim.pressure,36+rigInfo.cooling*18);
  sim.pressure=Math.max(4,sim.pressure-drop);
  const rm=ROOMS[sim.room];
  if(rm.id==='closed')sim.roomSteam=Math.min(100,sim.roomSteam+22);
  else if(rm.id==='hangar')sim.roomSteam=Math.min(100,sim.roomSteam+8);
  simLog('Клапан открыт · сброшено '+Math.round(drop)+'% давления по медной трубе.');
  notify('Сброс пара через клапан!');
 }else if(kindAct==='overstoke'){
  sim.fuel=100;sim.temp=176;sim.pressure=94;
  simLog('ОПАСНЫЙ ПЕРЕТОП! Давление 94% — откройте клапан или произойдёт взрыв.');
  notify('Критическое давление 94%! Сбросьте клапан или ждите взрыва.');
 }else if(kindAct==='sample'){
  if(sim.residue<8)return notify('На стенах почти нет налёта — улик не обнаружено.');
  const qual=sim.stirHits>=2?'Высокое (★ ★ ★)':'Среднее (★ ★)';
  simLog('Рейд-проба #'+sim.batchId+': '+rec.name+', налёт '+Math.round(sim.residue)+'%, чистота: '+qual+'.');
  notify('Проба #'+sim.batchId+' снята · '+rec.name);
 }else if(kindAct==='wash'){
  sim.residue=0;sim.roomSteam=Math.max(0,sim.roomSteam-25);
  simLog('Мокрая губка: конденсат и копоть со стен полностью смыты.');
  notify('Стены отмыты мокрой губкой.');
 }else if(kindAct==='collect'){
  if(sim.recipe===0){
   if(sim.barrelFill<1)return notify('Бочка пуста — дождитесь завершения варки.');
   if(sim.barrelAge<3){sim.barrelAge++;simLog('Выдержка в бочке повышена до ступени '+'I'.repeat(sim.barrelAge)+'.');notify('Выдержка '+ 'I'.repeat(sim.barrelAge))}
   else{sim.produced+=sim.barrelFill;sim.barrelFill=0;sim.barrelAge=0;simLog('Разлито по бутылкам (выдержка III). Партия #'+sim.batchId+'.');notify('Дистиллят III разлит в бутылки!')}
  }else if(sim.recipe===1){
   if(sim.trayCrystals<1)return notify('На кварцевой плите ещё нет кристаллов.');
   sim.produced+=sim.trayCrystals;sim.trayCrystals=0;simLog('Кристаллический порошок собран с кварцевого лотка.');notify('Порошок собран!');
  }else if(sim.recipe===2){
   if(sim.rackHerbs<1)return notify('Сушилка пуста — дождитесь пропитки.');
   sim.produced+=sim.rackHerbs;sim.rackHerbs=0;simLog('Курительная смесь высушена и скручена.');notify('Смесь готова!');
  }else{
   if(sim.pressStage<=0&&sim.trayCrystals<1)return notify('Загрузите порошок — дождитесь цикла варки.');
   sim.pressAnim=1;
   if(sim.pressStage===0){sim.trayCrystals=Math.max(0,sim.trayCrystals-1);sim.pressStage=1;simLog('Пресс: удар 1 из 3.')}
   else if(sim.pressStage<3){sim.pressStage++;simLog('Пресс: удар '+sim.pressStage+' из 3.')}
   if(sim.pressStage>=3){sim.produced+=sim.portions;sim.pressStage=0;simLog('Партия таблеток отштампована (3/3 удара)!');notify('Таблетки отпрессованы!')}
  }
 }else if(kindAct==='repair'){repairRig();return}
 simPanel();
}

function simClickBlock(b){
 if(sim.exploded)return repairRig();
 if(b.t==='water_cauldron'||b.t==='cauldron'){
  const nearWin=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
  simAction(nearWin?'stir':'portion');
 }else if(b.t==='lever'){simAction('valve')}
 else if(heat(b.t)){simAction('stoke')}
 else if(b.t==='barrel'){sim.recipe=0;simAction('collect')}
 else if(b.t==='smooth_quartz_slab'){sim.recipe=1;simAction('collect')}
 else if(b.t==='anvil'||b.t==='smithing_table'){sim.recipe=3;simAction('collect')}
 else if(b.t==='spruce_planks'){sim.recipe=2;simAction('collect')}
 else if(/copper/.test(b.t)){simAction(sim.residue>=15?'sample':'wash')}
}

function simTick(time){
 if(!simMode)return;
 const dt=sim.lastTime?Math.min(.08,(time-sim.lastTime)/1000):.016;
 sim.lastTime=time;
 const rec=RECIPES[sim.recipe],rm=ROOMS[sim.room];

 if(sim.running&&!sim.exploded){
  // Thermal + pressure + progress simulation
  const heatBase=rigInfo.heaters.length?38+rigInfo.heaters.length*9:20;
  sim.fuel=Math.max(0,sim.fuel-dt*1.9);
  const targetTemp=sim.fuel>2?heatBase+sim.fuel*.95:24;
  sim.temp+=(targetTemp-sim.temp)*dt*.7;
  const coolFactor=0.22+rigInfo.cooling*0.42;
  if(sim.temp>70){
   sim.pressure+=dt*(0.16*(sim.temp-68)-coolFactor*5.2);
   const speed=(3.8+(sim.temp-70)*.09)*(1+rigInfo.cooling*.25);
   sim.progress+=dt*speed;
   // Steam + wall residue accumulation based on ventilation
   const leak=Math.max(0.05,1-rm.vent)*(sim.pressure/50);
   sim.roomSteam=clamp(sim.roomSteam+dt*(leak*14-(rm.vent*8.5)),0,100);
   if(sim.roomSteam>18)sim.residue=clamp(sim.residue+dt*(sim.roomSteam/28),0,100);
  }else{
   sim.pressure=Math.max(0,sim.pressure-dt*5.5);
   sim.roomSteam=Math.max(0,sim.roomSteam-dt*(4+rm.vent*9));
  }
  sim.pressure=clamp(sim.pressure,0,104);
  if(sim.pressure>=100){triggerExplosion();return}
  if(sim.progress>=100){
   sim.progress=0;
   const yieldCount=sim.portions*(sim.stirHits>=2?2:1);
   if(sim.recipe===0){sim.barrelFill=Math.min(18,sim.barrelFill+yieldCount);if(sim.barrelAge===0)sim.barrelAge=1}
   else if(sim.recipe===1){sim.trayCrystals=Math.min(18,sim.trayCrystals+yieldCount)}
   else if(sim.recipe===2){sim.rackHerbs=Math.min(18,sim.rackHerbs+yieldCount)}
   else{sim.trayCrystals=Math.min(18,sim.trayCrystals+yieldCount)}
   sim.batchId=Math.floor(0x1000+Math.random()*0xEFFF).toString(16).toUpperCase();
   sim.stirs=[false,false,false];sim.stirHits=0;
   simLog('Партия #'+sim.batchId+' готова → '+rec.out+' (+'+yieldCount+' ед.).');
  }
 }
 if(sim.stirAnim>0)sim.stirAnim=Math.max(0,sim.stirAnim-dt*1.9);
 if(sim.valveOpen>0)sim.valveOpen=Math.max(0,sim.valveOpen-dt*1.3);
 if(sim.pressAnim>0)sim.pressAnim=Math.max(0,sim.pressAnim-dt*3.2);

 // Animate 3D cauldron liquid, bubbles, stirrer, golden timing ring
 const boil=clamp((sim.temp-55)/70,0,1.4);
 for(let i=0;i<simRefs.liquids.length;i++){
  const m=simRefs.liquids[i];
  if(i%2===1){m.rotation.z=time*.002*(1+boil);m.material.opacity=.42+.28*Math.sin(time*.006+i)}
  else{m.position.y=rigInfo.vats[Math.floor(i/2)].y+.22+.03*Math.sin(time*.005+i)}
 }
 for(const b of simRefs.bubbles){
  const u=((time*.0009*(.6+boil))+b.userData.ph)%1;
  b.position.copy(b.userData.base).add(V(Math.sin(u*6+b.userData.ph)*.18,u*.42,Math.cos(u*5+b.userData.ph)*.18));
  b.scale.setScalar((1-u*.6)*(.4+boil*.65));
 }
 if(simRefs.stirrer){
  const ang=time*.0022+sim.stirAnim*Math.PI*2.5;
  simRefs.stirrer.rotation.y=ang;
  simRefs.stirrer.rotation.z=Math.sin(ang)*.14*(1+sim.stirAnim*2);
 }
 if(simRefs.ring){
  const inWindow=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
  simRefs.ring.material.opacity=inWindow?.58+.32*Math.sin(time*.014):0;
  simRefs.ring.scale.setScalar(inWindow?1+.12*Math.sin(time*.014):1);
 }
 if(simRefs.needle){
  simRefs.needle.rotation.z=clamp(1.2-(sim.pressure/100)*2.4,-1.25,1.25);
 }
 for(const col of simRefs.sight){
  const fill=.18+.82*(sim.progress/100);
  col.scale.y=fill;col.material.opacity=.42+.35*Math.sin(time*.005);
 }
 // Steam jets (stronger when valve opens or roof hole open)
 const jetStr=clamp(sim.valveOpen*1.3+ROOMS[sim.room].smokeOut*(sim.temp>65?.75:0)+sim.pressure/140,0,1.4);
 for(const s of simRefs.steamJets){
  const u=((time/(1800-jetStr*550))+s.userData.i/5)%1;
  s.position.copy(s.userData.base).add(V(Math.sin(u*5+s.userData.i)*.22,u*(1.2+jetStr*1.8),u*.2));
  s.scale.setScalar(.45+u*(.8+jetStr*.6));
  s.material.opacity=clamp(jetStr*.42*Math.sin(u*Math.PI),0,.68);
 }
 // Ceiling steam clouds inside closed room
 const cloudAlpha=clamp(sim.roomSteam/100,0,1);
 for(const c of simRefs.roomClouds){
  c.position.copy(c.userData.base).add(V(Math.sin(time*.0008+c.userData.i)*.45,Math.sin(time*.0011+c.userData.i)*.15,0));
  c.material.opacity=cloudAlpha*.34;
 }
 // Wall soot/condensation stains
 for(const st of simRefs.stains)st.material.opacity=clamp(sim.residue/100,0,1)*.52;

 // Output modules animation
 if(simRefs.outputs.barrel){
  simRefs.outputs.barrel.material.opacity=sim.barrelFill>0?.35+.25*Math.sin(time*.006):0;
  simRefs.outputs.barrel.scale.setScalar(1+sim.barrelAge*.12);
 }
 simRefs.outputs.tray.forEach((cr,i)=>{
  const active=sim.trayCrystals>i;
  cr.scale.setScalar(active?(.75+.2*Math.sin(time*.004+i)):0.001);
  cr.rotation.y=time*.0015+i;
 });
 simRefs.outputs.rack.forEach((hb,i)=>{
  hb.scale.setScalar(sim.rackHerbs>i?1:0.001);
  hb.rotation.z=Math.sin(time*.003+i)*.12;
 });
 if(simRefs.outputs.hammer){
  const drop=Math.sin(sim.pressAnim*Math.PI)*.55;
  simRefs.outputs.hammer.position.y=(rigInfo.presses[0]?.y||1)+1.15-drop;
 }
 // Explosion debris flight
 if(sim.exploded){
  sim.explodeT+=dt;
  for(const d of simRefs.debris){
   const t=Math.min(1.6,sim.explodeT);
   d.position.copy(d.userData.origin).addScaledVector(d.userData.dir,t*2.4);
   d.position.y-=2.4*t*t;d.rotation.x=t*4;d.rotation.y=t*3;
  }
 }
 // Progressive room steam / danger screen haze vignette
 const haze=$('#hazeOverlay');
 if(haze){
  const danger=sim.pressure>=82||sim.exploded;
  haze.classList.toggle('danger',danger);
  haze.style.opacity=String(danger?Math.min(.88,.35+(sim.pressure-80)/32):Math.min(.78,sim.roomSteam/118));
 }
 if(time-sim.uiStamp>180){sim.uiStamp=time;updateSimMeters()}
}

function updateSimMeters(){
 if(!simMode||!$('#mTemp'))return;
 $('#mTemp').textContent=Math.round(sim.temp)+'°C';
 $('#bTemp').style.width=clamp(sim.temp/1.8,0,100)+'%';
 $('#bTemp').style.background=sim.temp>135?'#ff624a':sim.temp>85?'#f7a53b':'#5ec9ff';
 $('#mPres').textContent=Math.round(sim.pressure)+'%';
 $('#bPres').style.width=clamp(sim.pressure,0,100)+'%';
 $('#bPres').style.background=sim.pressure>82?'#ff5247':sim.pressure>60?'#ffb84d':'#b0f46c';
 $('#mProg').textContent=Math.round(sim.progress)+'%';
 $('#bProg').style.width=clamp(sim.progress,0,100)+'%';
 $('#bProg').style.background='#'+RECIPES[sim.recipe].color.toString(16).padStart(6,'0');
 $('#mSteam').textContent=Math.round(sim.roomSteam)+'% · налёт '+Math.round(sim.residue)+'%';
 $('#bSteam').style.width=clamp(sim.roomSteam,0,100)+'%';
 $('#bSteam').style.background=sim.roomSteam>65?'#78d69a':'#7aa698';
 const inWin=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
 const stirBtn=$('#actStir');
 if(stirBtn){stirBtn.classList.toggle('go',inWin);stirBtn.textContent=inWin?'Помешать сейчас! ('+sim.stirHits+'/3)':'Помешать ('+sim.stirHits+'/3)'}
 $$('.bar .mark').forEach((m,i)=>m.classList.toggle('done',!!sim.stirs[i]));
}

function simPanel(){
 rigInfo=analyzeRig();
 const rec=RECIPES[sim.recipe],rm=ROOMS[sim.room];
 $('#editHint').textContent=sim.exploded?'Установка взорвана · нажмите на модель или «Восстановить цех»':'Кликайте по 3D-блокам: котёл, печь, рычаг, бочка, лоток, пресс';
 const statusTag=sim.exploded?'<span class="simTag bad">ВЗРЫВ · 5 TNT</span>':sim.pressure>=82?'<span class="simTag bad">ПЕРЕГРЕВ!</span>':sim.roomSteam>=60?'<span class="simTag warn">УГАР В КОМНАТЕ</span>':'<span class="simTag ok">ВАРКА · #'+sim.batchId+'</span>';
 const collectLbl=sim.recipe===0?(sim.barrelAge<3?'Выдержать бочку ('+'I'.repeat(Math.max(1,sim.barrelAge))+')':'Разлить дистиллят III'):sim.recipe===1?'Собрать кристаллы ('+sim.trayCrystals+')':sim.recipe===2?'Скрутить смесь ('+sim.rackHerbs+')':'Ударить прессом ('+sim.pressStage+'/3)';

 panel.innerHTML=
 '<div class="simCard"><h3><span>Конфигурация постройки</span>'+statusTag+'</h3>'+
 '<div class="simSpec">'+
 '<span>Котлы<b>'+rigInfo.vats.length+' / 9</b></span>'+
 '<span>Трубы<b>'+rigInfo.pipes.length+' / 64</b></span>'+
 '<span>Охлаждение<b>'+Math.round(rigInfo.cooling*100)+'%</b></span>'+
 '<span>Жар<b>'+(rigInfo.hasSoul?'Огонь душ':'Обычный')+'</b></span>'+
 '</div></div>'+

 '<div class="simCard"><h3><span>Продукт и модуль выдачи</span><span class="simTag">Готово: '+sim.produced+'</span></h3>'+
 '<div class="simGrid">'+RECIPES.map((r,i)=>'<button data-rec="'+i+'" class="'+(i===sim.recipe?'sel':'')+'">'+r.name+'</button>').join('')+'</div>'+
 '<p class="muted" style="margin-top:8px">'+rec.desc+'</p></div>'+

 '<div class="simCard"><h3><span>Параметры варки</span><span class="simTag">Порций: '+sim.portions+'/'+sim.maxPortions+'</span></h3>'+
 '<div class="simMeters">'+
 '<div class="meterRow"><div class="between"><span>Температура и топливо</span><b id="mTemp">'+Math.round(sim.temp)+'°C</b></div><div class="bar"><i id="bTemp"></i></div></div>'+
 '<div class="meterRow"><div class="between"><span>Давление (взрыв на 100%)</span><b id="mPres">'+Math.round(sim.pressure)+'%</b></div><div class="bar"><i id="bPres"></i></div></div>'+
 '<div class="meterRow"><div class="between"><span>Готовность (золотые метки 25/50/75%)</span><b id="mProg">'+Math.round(sim.progress)+'%</b></div><div class="bar"><i id="bProg"></i><span class="mark" style="left:25%"></span><span class="mark" style="left:50%"></span><span class="mark" style="left:75%"></span></div></div>'+
 '<div class="meterRow"><div class="between"><span>Пар в помещении и улики</span><b id="mSteam">'+Math.round(sim.roomSteam)+'%</b></div><div class="bar"><i id="bSteam"></i></div></div>'+
 '</div>'+
 '<div class="simRow"><button id="actStoke" class="warnBtn">'+icon('flame')+'Топливо</button><button id="actValve">'+icon('wind')+'Клапан</button></div>'+
 '<div class="simRow"><button id="actPortion">'+icon('plus')+'Порция</button><button id="actStir">Помешать ('+sim.stirHits+'/3)</button></div>'+
 '<div class="simRow"><button id="actCollect" class="go">'+collectLbl+'</button></div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Вентиляция, рейды и оптимизация</span></h3>'+
 '<div class="simGrid">'+ROOMS.map((r,i)=>'<button data-rm="'+i+'" class="'+(i===sim.room?'sel':'')+'">'+r.name+'</button>').join('')+'</div>'+
 '<p class="muted" style="margin-top:8px">'+rm.note+'</p>'+
 '<div class="simRow"><button id="actSample">'+icon('shield-alert')+'Проба (улика)</button><button id="actWash">Смыть губкой</button></div>'+
 '<div class="simRow">'+(sim.exploded?'<button id="actRepair" class="go">Восстановить цех</button>':'<button id="actOverstoke" class="boomBtn">'+icon('zap')+'Тест перегрева (5 TNT)</button>')+'</div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Журнал цеха</span></h3><div class="simLog">'+(sim.log.length?sim.log.map(l=>'<div>'+escaped(l)+'</div>').join(''):'<div>Подкиньте топливо, следите за давлением и помешивайте в золотых окнах.</div>')+'</div></div>';

 $$('[data-rec]').forEach(b=>b.onclick=()=>{sim.recipe=+b.dataset.rec;simRebuild();simPanel()});
 $$('[data-rm]').forEach(b=>b.onclick=()=>{sim.room=+b.dataset.rm;simPanel()});
 action('actStoke',()=>simAction('stoke'));
 action('actValve',()=>simAction('valve'));
 action('actPortion',()=>simAction('portion'));
 action('actStir',()=>simAction('stir'));
 action('actCollect',()=>simAction('collect'));
 action('actSample',()=>simAction('sample'));
 action('actWash',()=>simAction('wash'));
 action('actOverstoke',()=>simAction('overstoke'));
 action('actRepair',()=>simAction('repair'));

 foot.innerHTML=btn('simPause',icon(sim.running?'pause':'play')+(sim.running?'Пауза':'Продолжить'),'secondary')+btn('simToEdit',icon('pencil-ruler')+'Перестроить','primary');
 action('simPause',()=>{sim.running=!sim.running;simPanel()});
 action('simToEdit',()=>mode(true));
 updateSimMeters();
}

action('sim',()=>{
 cursor=0;editing=false;setSimMode(true);spin=false;step=0;layer=99;spread=false;
 if(!sim.log.length)simLog('Установка запущена · '+presets[kind]+' (котлов: '+analyzeRig().vats.length+').');
 update();window.scrollTo(0,0);
});
action('stitchBtn',()=>{simStitch=!simStitch;$('#stitchBtn').classList.toggle('on',simStitch);simRebuild();needsDraw=true});
