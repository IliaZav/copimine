/* CopiMine R89 Live Vanilla-Multiblock Brewing Simulator — 100% Minecraft Voxel Pixel-Art Edition */
let simMode=false,simStitch=true;
const simFx=new T.Group();scene.add(simFx);

const HERB_LINES_ENABLED=false; // old saves keep their indices; a retired form is never offered for a new batch.
const RECIPES=[
 {id:'distill',name:'Дистиллят',out:'Бочка',color:0x4ce07a,mid:0x3f8f72,foam:0xc2ffd4,steam:0x9cf0b8,heatReq:'any',need:'barrel',desc:'Жидкость в бочку · выдержка I → III повышает чистоту.'},
 {id:'powder',name:'Кристалл-порошок',out:'Кварцевый лоток',color:0x5ce1ff,mid:0x4698ba,foam:0xdbf9ff,steam:0x9ceaff,heatReq:'high',need:'smooth_quartz_slab',desc:'Выпаривание на кварцевой плите · рост кристаллов.'},
 {id:'smoke',name:'Курительная смесь',out:'Сушилка',color:0xd8963e,mid:0x8e723d,foam:0xffe4b3,steam:0xebc47f,heatReq:'any',need:'spruce_planks',desc:'Окуривание на сушилке · скрутка без потери запаха.'},
 {id:'tablet',name:'Таблетки (Пресс)',out:'Наковальня',color:0xc96dff,mid:0x7653a8,foam:0xf2d1ff,steam:0xd7a8ff,heatReq:'soul',need:'anvil',desc:'Огонь душ для редких рецептов · 3 удара прессом.'}
];
const ROOMS=[
 {id:'closed',name:'Закрытый подвал',vent:0.12,smokeOut:0,note:'Пар остаётся в комнате, оседает на стенах и мутит сознание.'},
 {id:'hole',name:'Дырка в крыше',vent:0.88,smokeOut:1,note:'Пар уходит в небо: безопасно внутри, но дым виден снаружи.'},
 {id:'scrubber',name:'Водный скруббер',vent:0.96,smokeOut:0,note:'Выхлоп идёт в котёл с водой: нет дыма снаружи и нет угара.'},
 {id:'hangar',name:'Ангар ×20',vent:0.65,smokeOut:0.3,note:'20 установок объединяются в 1 расчёт комнаты (~0.02 мс/тик на сервере, пар рендерится у клиента).'}
];

const sim={
 running:true,commissioned:true,commissionAnim:0,dangerTime:0,forced:false,autoMixer:false,ruined:false,waterLevel:3,
 recipe:0,product:0,handRemaining:0,waitingUnits:0,waitingForm:0,room:0,exploded:false,explodeT:0,
 fuel:65,temp:88,pressure:24,progress:32,portions:1,maxPortions:3,
 stirs:[false,false,false],stirHits:0,stirAnim:0,valveOpen:0,
 roomSteam:0,residue:0,airTick:0,airCells:new Map(),filmByFace:new Map(),batchId:'7A4F',
 barrelFill:0,barrelAge:0,trayCrystals:0,rackHerbs:0,pressStage:0,pressAnim:0,
 produced:0,ruinedCount:0,lastTime:0,uiStamp:0,log:[]
};

/* ---------- Procedural 16x16 Minecraft Pixel-Art Texture Atlas ---------- */
const pxTex={};
function makePxCanvas(drawFn,sz=16){
 const c=document.createElement('canvas');c.width=c.height=sz;
 const x=c.getContext('2d');x.imageSmoothingEnabled=false;
 drawFn(x,sz);
 const t=new T.CanvasTexture(c);
 t.colorSpace=T.SRGBColorSpace;t.magFilter=t.minFilter=T.NearestFilter;
 t.wrapS=t.wrapT=T.RepeatWrapping;t.generateMipmaps=false;t.needsUpdate=true;
 return t;
}
function hashPx(x,y,s){let n=(x*374761393+y*668265263+s*1442695041)|0;n=(n^(n>>13))*1274126177;return ((n^(n>>16))>>>0)/4294967295}
function ensurePxTextures(){
 if(pxTex.ready)return;
 pxTex.ready=true;
 // 1. Riveted Cast Iron (Boiler bands, firebox frame, gantry press)
 pxTex.iron=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const edge=i===0||j===0||i===15||j===15,inner=i===1||j===1||i===14||j===14;
   let v=46+Math.floor(hashPx(i,j,1)*16);
   if(edge)v-=14;else if(inner&&(i===1||j===1))v+=12;
   x.fillStyle=`rgb(${v},${v+3},${v+8})`;x.fillRect(i,j,1,1);
  }
  // Corner brass/steel rivets
  for(const [rx,ry] of [[2,2],[13,2],[2,13],[13,13],[7,2],[8,13]]){
   x.fillStyle='#242830';x.fillRect(rx,ry+1,2,1);
   x.fillStyle='#8c94a3';x.fillRect(rx,ry,1,1);
   x.fillStyle='#5c6370';x.fillRect(rx+1,ry,1,1);
  }
 });
 // 2. Brushed Industrial Copper Plating (Pipes, collars, headers)
 pxTex.copper=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const seam=j===0||j===15||i===0||i===15;
   const hi=j===1||i===1;
   const n=Math.floor(hashPx(i,j,2)*20)-10;
   let r=184+n,g=106+Math.floor(n*.65),b=70+Math.floor(n*.5);
   if(seam){r-=48;g-=32;b-=24}else if(hi){r+=28;g+=20;b+=12}
   if(hashPx(i,j,9)>0.93){r=82;g=148;b=126} // subtle patina fleck
   x.fillStyle=`rgb(${clamp(r,20,255)},${clamp(g,20,255)},${clamp(b,20,255)})`;x.fillRect(i,j,1,1);
  }
  for(const [rx,ry] of [[2,2],[13,2],[2,13],[13,13]]){
   x.fillStyle='#633420';x.fillRect(rx,ry,2,2);
   x.fillStyle='#e5a268';x.fillRect(rx,ry,1,1);
  }
 });
 // 3. Oxidized Verdigris Bronze (Cooling collars, aged accents)
 pxTex.oxidized=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const seam=j===0||j===15||i===0||i===15;
   const n=Math.floor(hashPx(i,j,3)*20)-10;
   let r=72+n,g=148+n,b=128+n;
   if(seam){r-=24;g-=36;b-=30}else if(j===1||i===1){r+=18;g+=22;b+=18}
   if(hashPx(i,j,11)>0.86){r=164;g=98;b=62}
   x.fillStyle=`rgb(${clamp(r,20,255)},${clamp(g,20,255)},${clamp(b,20,255)})`;x.fillRect(i,j,1,1);
  }
 });
 // 4. Hammered Brass (Barometer bezel, gearbox, cogwheel, spigot tap)
 pxTex.brass=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const seam=j===0||j===15||i===0||i===15;
   const n=Math.floor(hashPx(i,j,4)*22)-11;
   let r=212+n,g=158+Math.floor(n*.8),b=74+Math.floor(n*.5);
   if(seam){r-=56;g-=44;b-=28}else if(j===1||i===1){r+=26;g+=22;b+=16}
   x.fillStyle=`rgb(${clamp(r,20,255)},${clamp(g,20,255)},${clamp(b,20,255)})`;x.fillRect(i,j,1,1);
  }
 });
 // 5. Dark Valve Crimson-Iron (Valve handwheel rim)
 pxTex.valve=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const seam=j===0||j===15||i===0||i===15;
   const n=Math.floor(hashPx(i,j,5)*18)-9;
   let r=168+n,g=58+Math.floor(n*.5),b=44+Math.floor(n*.4);
   if(seam){r-=46;g-=22;b-=18}else if(j===1||i===1){r+=28;g+=16;b+=12}
   x.fillStyle=`rgb(${clamp(r,20,255)},${clamp(g,20,255)},${clamp(b,20,255)})`;x.fillRect(i,j,1,1);
  }
 });
 // 6. Oak/Spruce Stirrer Wood with dark iron clamp bands
 pxTex.wood=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const grain=Math.sin(i*1.3+hashPx(i,j,6)*1.2)*10;
   const n=Math.floor(hashPx(i,j,7)*14)-7+Math.floor(grain);
   let r=136+n,g=92+Math.floor(n*.7),b=54+Math.floor(n*.5);
   if(j===0||j===15||i===0||i===15){r-=28;g-=20;b-=14}
   x.fillStyle=`rgb(${clamp(r,20,255)},${clamp(g,20,255)},${clamp(b,20,255)})`;x.fillRect(i,j,1,1);
  }
  x.fillStyle='#3b404a';x.fillRect(0,6,16,3);
  x.fillStyle='#636a78';x.fillRect(2,7,2,1);x.fillRect(12,7,2,1);
 });
 // 7. Crisp 16x16 Minecraft Pixel-Art Barometer Dial Face (matches user's pixel gauge reference!)
 pxTex.dial=makePxCanvas(x=>{
  // Dark riveted outer iron border + stepped brass inner rim + warm aged parchment dial
  x.fillStyle='#2a221b';x.fillRect(0,0,16,16);
  x.fillStyle='#a87432';x.fillRect(1,1,14,14);
  x.fillStyle='#d49b4b';x.fillRect(2,1,12,1);x.fillRect(1,2,1,12);
  x.fillStyle='#63411e';x.fillRect(2,14,12,1);x.fillRect(14,2,1,12);
  // Inner dark shadow frame
  x.fillStyle='#3c2f23';x.fillRect(2,2,12,12);
  // Parchment face (chamfered pixel octagon inside 3..12)
  x.fillStyle='#ece3cc';x.fillRect(3,3,10,10);
  x.fillStyle='#ddd2b5';x.fillRect(3,3,10,1);x.fillRect(3,3,1,10);
  x.fillStyle='#f7f2e3';x.fillRect(4,4,8,8);
  // Chamfer corners dark so face feels classic pixel-round inside a boxy Minecraft block
  for(const [cx,cy] of [[3,3],[12,3],[3,12],[12,12]]){x.fillStyle='#63411e';x.fillRect(cx,cy,1,1)}
  // Crisp green -> amber -> red pixel pressure zone arc along the top half!
  for(const [gx,gy] of [[4,8],[4,7],[4,6],[5,5],[6,4],[7,4]]){x.fillStyle='#2ea860';x.fillRect(gx,gy,1,1)}
  for(const [ax,ay] of [[8,4],[9,4],[10,5]]){x.fillStyle='#e59c24';x.fillRect(ax,ay,1,1)}
  for(const [rx,ry] of [[11,6],[11,7],[11,8]]){x.fillStyle='#d63329';x.fillRect(rx,ry,1,1)}
  // Subtle tick marks + brass bottom plate + pixel glass glint
  x.fillStyle='#5c4a35';x.fillRect(5,10,6,1);
  x.fillStyle='#ffffff';x.fillRect(5,5,1,1);x.fillRect(6,5,1,1);
  // Rivets on brass corners
  for(const [rx,ry] of [[1,1],[14,1],[1,14],[14,14]]){x.fillStyle='#241c15';x.fillRect(rx,ry,1,1)}
 });
 // 8. Animated Pixel Cauldron Liquid Texture (greyscale/white base so material.color tints cleanly 0% -> 100%!)
 pxTex.liquid=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const wave=Math.sin((i+j)*0.75)*14+Math.cos((i-j)*0.9)*10;
   const n=Math.floor(hashPx(i,j,8)*20)-10;
   const v=clamp(Math.floor(218+wave+n),165,255);
   x.fillStyle=`rgb(${v},${v},${v})`;x.fillRect(i,j,1,1);
  }
  // Bright pixel foam highlights
  x.fillStyle='#ffffff';
  for(const [fx,fy] of [[2,3],[3,3],[9,6],[10,6],[5,11],[12,12],[13,12]])x.fillRect(fx,fy,1,1);
 });
 // 9. Faceted Pixel Crystal Texture (white base tinted by recipe)
 pxTex.crystal=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const diag=Math.abs(((i+j)%8)-4);
   const v=clamp(190+diag*14+Math.floor(hashPx(i,j,12)*16),155,255);
   x.fillStyle=`rgb(${v},${v},${v})`;x.fillRect(i,j,1,1);
  }
  x.fillStyle='#ffffff';x.fillRect(2,2,3,2);x.fillRect(10,8,2,3);
 });
 // 10. Pixel Herb Leaf Bundle Texture
 pxTex.herb=makePxCanvas(x=>{
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const n=Math.floor(hashPx(i,j,13)*26)-13;
   const vein=(i+j)%5===0?18:0;
   const v=clamp(198+n+vein,145,255);
   x.fillStyle=`rgb(${v},${v},${v})`;x.fillRect(i,j,1,1);
  }
  x.fillStyle='#c49a58';x.fillRect(0,7,16,2); // hemp tie string
 });
 // 11. Pixelated Wall Condensation / Soot Blotch (transparent edges, blocky pixel drips!)
 pxTex.soot=makePxCanvas(x=>{
  x.clearRect(0,0,16,16);
  for(let j=0;j<16;j++)for(let i=0;i<16;i++){
   const dx=(i-7.5)/7.5,dy=(j-7.5)/7.5,d=Math.hypot(dx,dy);
   const h=hashPx(i,j,14);
   if(d<0.85&&h>d*0.85){
    const a=clamp(0.85-d*0.65,0.2,0.85);
    const v=Math.floor(70+h*55);
    x.fillStyle=`rgba(${v},${v+8},${v+4},${a.toFixed(2)})`;x.fillRect(i,j,1,1);
   }
  }
 });
}

/* ---------- Minecraft-Shaded Voxel Box Helper (1/16th block pixel fidelity!) ---------- */
const DIR_SHADE=[0.74,0.86,1.22,0.48,1.02,0.84]; // +X, -X, +Y, -Y, +Z, -Z matching scene.js!
function voxGeo(w,h,d,tileScale=1){
 const g=new T.BoxGeometry(w,h,d);
 const pos=g.attributes.position,uv=g.attributes.uv,nrm=g.attributes.normal;
 const cols=new Float32Array(pos.count*3);
 // BoxGeometry face order: +X(0..3), -X(4..7), +Y(8..11), -Y(12..15), +Z(16..19), -Z(20..23)
 const faceDims=[[d,h],[d,h],[w,d],[w,d],[w,h],[w,h]];
 for(let f=0;f<6;f++){
  const sh=DIR_SHADE[f],[fw,fh]=faceDims[f];
  for(let k=0;k<4;k++){
   const idx=f*4+k;
   cols[idx*3]=sh;cols[idx*3+1]=sh;cols[idx*3+2]=sh;
   if(tileScale>0){
    const u0=uv.getX(idx),v0=uv.getY(idx);
    uv.setXY(idx,u0*Math.max(.12,fw*tileScale),v0*Math.max(.12,fh*tileScale));
   }
  }
 }
 g.setAttribute('color',new T.BufferAttribute(cols,3));
 return g;
}
function pxMat(texKey,color=0xffffff,opacity=1,add=false){
 ensurePxTextures();
 const tex=texKey?pxTex[texKey]:null;
 return new T.MeshBasicMaterial({
  map:tex,color,vertexColors:true,
  transparent:opacity<1||add||texKey==='soot',
  opacity,depthWrite:opacity>=1&&!add&&texKey!=='soot',
  blending:add?T.AdditiveBlending:T.NormalBlending,
  side:texKey==='soot'?T.DoubleSide:T.FrontSide
 });
}
function addVox(parent,w,h,d,x,y,z,mat,tileScale=1){
 const m=new T.Mesh(voxGeo(w,h,d,tileScale),mat);
 m.position.set(x,y,z);parent.add(m);return m;
}
function lerpColorHex(c1,c2,t){
 t=clamp(t,0,1);
 const r1=(c1>>16)&255,g1=(c1>>8)&255,b1=c1&255;
 const r2=(c2>>16)&255,g2=(c2>>8)&255,b2=c2&255;
 return ((Math.round(r1+(r2-r1)*t)<<16)|(Math.round(g1+(g2-g1)*t)<<8)|Math.round(b1+(b2-b1)*t));
}

function simLog(text){
 const t=new Date().toLocaleTimeString('ru-RU',{hour:'2-digit',minute:'2-digit',second:'2-digit'});
 sim.log.unshift(t+' · '+text);if(sim.log.length>14)sim.log.length=14;
}
function simActive(){return (simMode||performance.now()-assemblyStart<830)&&!document.hidden}
function restoreVanillaColors(){
 for(const mesh of objects.values()){
  if(mesh.userData.valveHidden){mesh.visible=true;mesh.userData.valveHidden=false}
  if(mesh.userData.base&&mesh.material?.color)mesh.material.color.copy(mesh.userData.base);
 }
}
function setSimMode(v){
 simMode=!!v;
 if(!simMode){
  clearSimFx();restoreVanillaColors();worker.body=null;
  const h=$('#hazeOverlay');if(h){h.style.opacity='0';h.classList.remove('danger')}
 }
}
function simResetOnLoad(){
 worker.charge=1;worker.valveNext=0;worker.valveOwned=false;
 sim.exploded=false;sim.explodeT=0;sim.room=kind===3?2:0;sim.dangerTime=0;sim.forced=false;sim.blocked=false;sim.valveOpen=0;
 simLog('Загружена схема: '+presets[kind]+'.');
}

function isTrayMaterial(t){return ['heavy_weighted_pressure_plate','quartz_slab','smooth_quartz_slab','iron_trapdoor'].includes(t);}
// Vanilla geometry is centred on the block; plate, trapdoor and half/full slab heights differ.
function workshopTraySeat(b){const g=geometry(b,new Map());if(!g.boundingBox)g.computeBoundingBox();const r=g.boundingBox;
 return {y:b.y+r.max.y+.001,edge:Math.min(.46,Math.max(r.max.x-r.min.x,r.max.z-r.min.z)*.5-.027)};}
function analyzeRig(parts=blocks){
 const mapB=new Map(parts.map(b=>[at(b),b])), around=b=>Object.values(DIR).map(d=>mapB.get(next(b,d))).filter(Boolean);
 const isScrubber=b=>b.t==='water_cauldron'&&!heat(mapB.get(next(b,DIR.down))?.t)&&/grate|wall|bars/.test(mapB.get(next(b,DIR.up))?.t||'');
 const raw=parts.filter(b=>vat(b.t)&&!isScrubber(b)),source=raw.find(b=>heat(mapB.get(next(b,DIR.down))?.t))||raw[0];
 const vats=source?[source]:[];
 for(let i=0;i<vats.length;i++)for(const n of around(vats[i]))if(vats.length<25&&n.y===source.y&&raw.includes(n)&&!vats.includes(n))vats.push(n);
 const heaters=vats.map(v=>mapB.get(next(v,DIR.down))).filter(b=>b&&heat(b.t));
 const hasSoul=heaters.some(h=>h.t==='soul_campfire'||h.t==='soul_fire');
 const wetCapacity=vats.filter(v=>v.t==='water_cauldron').length;
 const casing=t=>/copper_block|cut_copper|chiseled_copper|iron_block|furnace|glass|blackstone/.test(t);
 const pipeT=t=>/grate|chain|rod|bars|wall/.test(t);
 const queue=vats.concat(heaters),seen=new Set(queue.map(at)),prev=new Map();
 const shells=[],pipes=[],exhausts=[];
 for(let i=0;i<queue.length;i++){
  const b=queue[i];
  for(const n of around(b)){
   if(seen.has(at(n)))continue;
   if(pipeT(n.t)&&pipes.length<64)pipes.push(n);
   else if(casing(n.t)&&shells.length<48)shells.push(n);
   else continue;
   prev.set(n,b);seen.add(at(n));queue.push(n)
  }
 }
 const linked=b=>around(b).some(n=>seen.has(at(n)));
 const levers=parts.filter(b=>b.t==='lever'&&linked(b));
 const barrels=parts.filter(b=>b.t==='barrel'&&linked(b));
 const trays=parts.filter(b=>isTrayMaterial(b.t)&&linked(b));
 const racks=parts.filter(b=>b.t==='spruce_planks'&&!mapB.has(next(b,DIR.up))&&linked(b));
 const hanging=pipes.find(p=>p.y>=3&&!mapB.has(next(p,DIR.down))&&!mapB.has(key(p.x,p.y-2,p.z)))||parts.find(p=>/chain|bars/.test(p.t)&&vats.some(v=>p.x===v.x&&p.z===v.z&&p.y>v.y&&p.y-v.y<=3));
 const presses=parts.filter(b=>/^(anvil|smithing_table)$/.test(b.t)&&linked(b));
 const glasses=shells.filter(b=>b.t.includes('glass')),chains=pipes.filter(b=>b.t.includes('chain'));
 const scrubbers=parts.filter(b=>isScrubber(b)&&linked(b));
 const hasScrubber=scrubbers.length>0;
 for(const p of pipes)if(!mapB.has(next(p,DIR.up))&&(around(p).length<=1||p.y>=5))exhausts.push(p);
 const pathTo=out=>{
  if(!out)return [];
  const paths=around(out).filter(n=>seen.has(at(n))).map(n=>{
   const arr=[];for(let p=n;p;p=prev.get(p))arr.unshift(p);return [...arr,out]
  });
  return paths.sort((a,b)=>a.length-b.length)[0]||[]
 };
 const receiver=[barrels[0],trays[0],racks[0]||hanging,presses[0]][sim.recipe];
 const route=pathTo(receiver);
 const cooling=Math.min(.45,pipes.length*.012),purity=Math.min(.12,pipes.length*.004);
 const collars=new Set(vats.flatMap(around).filter(n=>/copper|iron_block/.test(n.t)));
 const fuelSave=Math.min(.30,Math.min(.45,collars.size*.045+shells.length*.025)*.68);
 const axles=vats.flatMap(v=>[1,2,3].map(h=>mapB.get(key(v.x,v.y+h,v.z)))).filter(b=>b&&/chain|bars|rod/.test(b.t));
 const hasWorldAutoMixer=axles.some(b=>around(b).some(c=>/gold_block|diamond_block|netherite_block|heavy_core/.test(c.t)&&[...around(b),...around(c)].some(d=>/redstone_block|piston|observer|copper_bulb/.test(d.t))));
 const assembled=heaters.length>0&&(vats.length>1||shells.length>=2||pipes.length>0||levers.length>0||barrels.length>0);
 const limit=routeBounds(vats,around,raw,pipes,pipeT);
 return {limit,hanging,receiver,mapB,vats,wetCapacity,scrubbers,heaters,hasSoul,shells,pipes,exhausts,levers,barrels,trays,racks,presses,glasses,chains,hasScrubber,cooling,purity,fuelSave,hasWorldAutoMixer,route,assembled:assembled&&!limit,loose:raw.length-vats.length};
}
// Numeric bounds mirror the game recipe book shipped with this standalone Workshop snapshot.
function finalExit(){return ({liquid:0,powder:1,tablet:3})[recipeProfile().form]??0}
function recipeProfile(index=sim.product){return Object.values(DB.brewRecipes)[index]||Object.values(DB.brewRecipes)[0]}
function routeBounds(vats,around,raw,pipes,pipeT){if(vats.length&&(Math.max(...vats.map(v=>v.x))-Math.min(...vats.map(v=>v.x))>4||Math.max(...vats.map(v=>v.z))-Math.min(...vats.map(v=>v.z))>4))return "Котлы должны помещаться в квадрат 5×5";if(vats.length===25&&vats.some(v=>around(v).some(n=>n.y===v.y&&raw.includes(n)&&!vats.includes(n))))return 'Предел: 25 связанных чанов · отделите лишний чан зазором';
 if(pipes.length===64&&pipes.some(v=>around(v).some(n=>pipeT(n.t)&&!pipes.includes(n)&&n.t!=='lever')))return 'Предел: 64 блока труб · отсоедините лишнюю секцию';
 return ''}
function handOutlet(){return recipeProfile().form==="liquid"&&!rigInfo.barrels.length}
function deliveryBlocked(form){
 if(!closedBranches.size||form===2)return false;
 const {outlets,route}=fieldCircuit(blocks,rigInfo);
 const paths=group=>group.length>0&&!group.some(b=>route[outlets.indexOf(b)]?.length);
 return form===0?paths(rigInfo.barrels):paths(rigInfo.trays)||(form===3&&paths(rigInfo.presses));
}
function flushPaidReceivers(){let still=sim.waitingUnits||0;if(still<=0||deliveryBlocked(sim.waitingForm))return;
 const key=['barrelFill','trayCrystals','rackHerbs','trayCrystals'][sim.waitingForm],cap=[4,2,4,2][sim.waitingForm];
 const n=Math.max(0,Math.min(still,cap-sim[key]));sim[key]+=n;sim.waitingUnits-=n;if(key==='barrelFill'&&n>0&&!sim.barrelAge)sim.barrelAge=1;}
function portionYield(){const cfg=recipeProfile();return (cfg.yield+(burner()[0]==='Магма'&&worker.charge>=.25&&sim.stirHits>=2&&!sim.ruined?1:0))*sim.portions}
const worker={enabled:false,wax:0,rust:0,soot:0,brush:null,assignment:null,clock:0,charge:1,body:null,valveOwned:false,valveNext:0};
const catalog93=[
 [
  "Фета",
  "Обычный жар · 55 с · базовый выход 3 шт.",
  "Белый краситель, Светопыль, Кроличья лапка, Зелье слабости",
  "Гиперразгон · голос гелий · прыжки + неоновый туннель · 18 с"
 ],
 [
  "Кола",
  "Обычный жар · 50 с · базовый выход 3 шт.",
  "Сахар, Какао-бобы, Сладкие ягоды, Соты",
  "Шипучка · голос с пузырьками · икота-подскоки · 18 с"
 ],
 [
  "Гирион",
  "Обычный жар · 60 с · базовый выход 3 шт.",
  "Блок слизи, Плод хоруса, Черепаший щиток, Изумруд",
  "Желейная гравитация · подводный голос · резиновый рост · 20 с"
 ],
 [
  "СБП",
  "Обычный жар · 60 с · базовый выход 3 шт.",
  "Золотой слиток, Золотая морковь, Светящийся чернильный мешок, Изумруд",
  "Эйфория (20 с): регенерация I первые 6 с, спешка I на 20 с. Цвета сочнее, голоса вокруг звучат мягче только для тебя. Не заменяет обычные зелья и маяк."
 ],
 [
  "СОС",
  "Обычный жар · 60 с · базовый выход 3 шт.",
  "Железный блок, Кость, Слеза гаста, Слиток меди",
  "Титановый гигант · глубокий бас · рост ×2 · 20 с"
 ],
 [
  "Друн",
  "Обычный жар · 65 с · базовый выход 3 шт.",
  "Блок аметиста, Кристаллы призмарина, Маринованный паучий глаз, Иглобрюх",
  "Кривое зазеркалье · голос-качели · инверсия клавиш · 18 с"
 ],
 [
  "Чупс",
  "Обычный жар · 55 с · базовый выход 3 шт.",
  "Синее стекло, Зелье скорости, Какао-бобы, Светящиеся ягоды",
  "8-бит калейдоскоп · голос робота · мини-гремлин · 20 с"
 ],
 [
  "Борщевик",
  "Обычный жар · 50 с · базовый выход 3 шт.",
  "Большой папоротник, Блок сушёной ламинарии, Красный гриб, Спороцвет",
  "Лесной морок · эхо собора · двоение зрения · 20 с"
 ],
 [
  "Пепельная вуаль",
  "Огонь душ · 75 с · базовый выход 2 шт.",
  "Древние обломки, Сгусток магмы, Плачущий обсидиан, Огненный стержень, Кварц",
  "Тепловизор Незера · голос пепельного духа · огнестойкость · 22 с"
 ],
 [
  "Огонь душ",
  "Огонь душ · 75 с · базовый выход 2 шт.",
  "Череп визер-скелета, Огненный порошок, Фонарь душ, Золотой блок, Лазуритовый блок",
  "Астральный рентген · хор призраков · парение · 22 с"
 ],
 [
  "Слеза пустоты",
  "Огонь душ · 80 с · базовый выход 2 шт.",
  "Незеритовый лом, Око Эндера, Осколок эха, Слеза гаста, Драконье дыхание, Аметист",
  "Перевёрнутый мир · речь задом наперёд · микро-блинки · 18 с"
 ]
];
// A Workshop assignment is an explicit choice of actual editor blocks. Coordinates alone
// cannot authorize a replacement; editing a block with the same type produces a new id.
function isStore(b){return b&&(b.t==='chest'||b.t==='copper_chest')}
function ident(b){if(!b)return '';if(!b.brewInstance)b.brewInstance=self.crypto?.randomUUID?.()||('local-'+Date.now().toString(36)+'-'+Math.random().toString(36).slice(2));return b.brewInstance}
function fitsStore(a,b){if(!a||!isStore(b)||Math.abs(a.y-b.y)>1)return false;const x=a.x-b.x,z=a.z-b.z;return x*x+z*z+(a.y-b.y)**2<=36&&a!==b}
function assignedParts(){const c=worker.assignment;if(!c)return null;const pick=e=>{const b=blocks.find(b=>at(b)===e.pos);return b&&ident(b)===e.id?b:null},a=pick(c.a),i=pick(c.i),o=pick(c.o);return rigInfo.vats.includes(a)&&fitsStore(a,i)&&fitsStore(a,o)?{a,i,o}:null}
function appoint(a,i,o){if(!rigInfo.vats.includes(a)||!fitsStore(a,i)||!fitsStore(a,o))return false;const mark=b=>({pos:at(b),id:ident(b)});worker.assignment={a:mark(a),i:mark(i),o:mark(o)};worker.enabled=true;worker.brush=null;simRebuild();return true}
function chestChoices(a){return blocks.filter(b=>fitsStore(a,b))}
function chooseExamples(){
 const a=rigInfo.vats[0];if(!a)return;const list=[...blocks],ends=chestChoices(a).length;
 if(ends>=2)return notify('В плане уже есть два подходящих сундука.');
 let added=0;for(let d=1;d<=3;d++)for(const [x,z] of [[0,1],[-1,0],[0,-1],[1,0]]){if(added+ends>=2)continue;
 const q={x:a.x+x*d,y:a.y,z:a.z+z*d,t:'chest',r:0,s:5};if(list.some(n=>at(n)===at(q)))continue;
 const foot={...q,y:q.y-1,t:'stone_bricks'};if(!list.some(n=>at(n)===at(foot)))list.push(foot);list.push(q);added++}
 if(!added)return notify('Нет места. Освободи прямую линию в пределах трёх блоков.');commit(list);simRebuild();simPanel();}
function contractControls(){
 const a=rigInfo.vats[0];if(!a)return '';const pos=at(a);const list=chestChoices(a),c=worker.assignment;
 const options=k=>list.map(b=>'<option value="'+at(b)+'" '+(c?.[k]?.pos===at(b)?'selected':'')+'>'+DB.blocks[b.t]+' · '+at(b)+'</option>').join('');
 const info=worker.enabled?(assignedParts()?'Назначение действует.':'Пауза: назначенный блок заменён или недоступен. Назначь снова.'):'Выбери рабочие сундуки явно. Соседние не используются.';
 return '<p>Котёл: '+pos+'. '+info+'</p><div class="simRow"><label>Подача <select id="opInput">'+options('i')+'</select></label><label>Выход <select id="opOut">'+options('o')+'</select></label></div><div class="simRow"><button id="operatorAssign">Назначить</button><button id="operator">Отвязать</button><button id="opExample">Сундуки в план</button></div><div class="simRow"><button id="opBrush">Очистить топором · удерживать</button><button id="opAxe">Снять окисление</button><button id="service">Воск</button></div>'}
function startBrush(){if(!worker.enabled||worker.soot<=0||worker.brush)return;worker.brush={start:performance.now(),initial:worker.soot,millis:1000+7000*worker.soot};}
function brushClock(t){if(!worker.brush)return;const q=clamp((t-worker.brush.start)/worker.brush.millis,0,1);worker.soot=worker.brush.initial*(1-q);if(q>=1){worker.brush=null;simLog('Сажа счищена топором; цвет окисления меди не менялся.');}}
function burner(){
 const id=['magma_block','lava','blast_furnace','furnace','smoker','fire','soul_fire','soul_campfire','campfire'].find(type=>rigInfo.heaters.some(h=>h.t===type))||'';
 if(id==='magma_block')return ['Магма',1.28,360,'Ведро лавы'];
 if(id==='lava')return ['Лава',1.20,330,'Ведро лавы'];
 if(id==='fire'||id==='soul_fire')return ['Огонь',1.12,160,'Уголь или дрова'];
 if(id.includes('furnace')||id==='smoker')return ['Печь',1.05,270,'Уголь или лава'];
 return [rigInfo.hasSoul?'Костёр душ':'Костёр',.95,240,'Уголь или дрова'];
}
function spawnOperator(){
 const contract=assignedParts();if(!contract){worker.body=null;return}const base=vec(contract.a),unit=new T.Group();
 const copper=pxMat('copper',0xf3a06c),dark=pxMat('iron',0x594036),gold=pxMat('brass'),eyes=pxMat(null,0x88ffe0);
 const limb=(x,y,w,h)=>{
  const pivot=new T.Group();pivot.position.set(x,y,0);unit.add(pivot);
  addVox(pivot,w,h,w,0,-h/2,0,copper);addVox(pivot,w+.02,.05,w+.02,0,-h+.055,0,dark);
  return pivot;
 };
 const arms=[-1,1].map(n=>limb(n*.28,.69,.15,.41)),feet=[-1,1].map(n=>limb(n*.119,.28,.18,.28));
 addVox(unit,.41,.42,.25,0,.49,0,copper);addVox(unit,.44,.07,.29,0,.375,0,dark);
 addVox(unit,.5,.38,.42,0,.903,0,copper);
 for(const n of [-1,1])addVox(unit,.072,.062,.025,n*.114,.915,.216,eyes);
 addVox(unit,.097,.14,.12,0,.837,.24,dark);
 addVox(unit,.05,.17,.05,0,1.16,0,copper);addVox(unit,.11,.08,.11,0,1.26,0,gold);
 const cargo=addVox(unit,.22,.21,.21,0,.55,.31,pxMat('brass'));
 const front=Math.max(...blocks.map(b=>b.z))+.94;
 const y=Math.min(...blocks.map(b=>b.y))+.5;
 const left=V(base.x+.82,y,front),right=V(base.x+2.64,y,front);
 const bin=vec(contract.i),outputBin=vec(contract.o);
 simFx.add(unit);unit.position.copy(left);
 // The browser is a construction guide. The same chosen vat, wheel and receiver are the working points,
 // not just two unrelated positions on a decorative treadmill.
 const paddle=new T.Group();addVox(paddle,.066,.52,.066,0,-.17,.04,pxMat('wood'));addVox(paddle,.13,.14,.07,0,-.46,.04,pxMat('wood'));arms[1].add(paddle);paddle.position.set(0,-.38,0);paddle.visible=false;
 const cup=new T.Group();addVox(cup,.19,.16,.19,0,-.05,.05,dark);addVox(cup,.20,.035,.20,0,.03,.05,pxMat('copper'));arms[1].add(cup);cup.position.set(0,-.38,.05);cup.visible=false;
 const flow=new T.Mesh(new T.BoxGeometry(.046,1,.046),pxMat(null,0xd18d56));simFx.add(flow);flow.visible=false;
 worker.body={unit,copper,arms,feet,left,right,cargo,paddle,cup,flow,bin,outputBin,base,y,
  job:null,carry:false,needFuel:false,age:0,tag:'',idle:0,history:[],lastAt:null};
}
const workTitles={stir:'Помешивает',valve:'Поворачивает вентиль',stoke:'Заправляет топку',collect:'Разливает',press:'Опускает пресс',scrape:'Снимает продукт',fetch:'Берёт запас',deposit:'Укладывает в сундук'};
function guideRoute(body,target){
 const dirs=[[0,1],[1,0],[0,-1],[-1,0]],start=[Math.round(body.unit.position.x),Math.round(body.unit.position.z)];
 const blockAt=(x,z)=>blocks.some(b=>b.x===x&&b.z===z&&b.y>=body.y-.22&&b.y<=body.y+1.12);
 const ends=dirs.map(([x,z])=>[Math.round(target.x+x),Math.round(target.z+z)]).filter(([x,z])=>!blockAt(x,z));
 const known=new Map([[start.join(','),null]]),q=[start],end=new Set(ends.map(a=>a.join(',')));
 const range=24;for(let i=0;i<q.length&&i<2600;i++){const at=q[i],k=at.join(',');if(end.has(k)){let n=k,arr=[];
     while(n!==null){const xy=n.split(',').map(Number);arr.push(V(xy[0],body.y,xy[1]));n=known.get(n);}
     return arr.reverse().slice(1);}
  for(const [x,z] of dirs){const a=[at[0]+x,at[1]+z],next=a.join(',');if(known.has(next)||Math.abs(a[0]-start[0])>range||Math.abs(a[1]-start[1])>range||blockAt(...a))continue;known.set(next,k);q.push(a);}
 }return null;
}
function valveRequest(open){
 if(!sim.commissioned||!rigInfo.levers[0]||!!sim.valveOpen===open)return false;
 if(open&&sim.pressure>=70)return true;
 if(worker.clock<worker.valveNext)return false;
 return open?sim.pressure>=(sim.running&&sim.progress<100?28:18):worker.valveOwned&&sim.pressure<=8;
}
function guideJob(b){
 if(b.carry)return ['deposit',b.outputBin];
 if(valveRequest(true)||valveRequest(false))return ['valve',vec(rigInfo.levers[0])];
 if(!sim.running)return null;
 if(sim.fuel<18||worker.charge<.35)return b.needFuel?['stoke',b.base]:['fetch',b.bin];
 if([25,50,75].some((v,i)=>!sim.stirs[i]&&Math.abs(sim.progress-v)<7))return ['stir',b.base];
 if(!rigInfo.receiver)return null;
 if([sim.barrelFill,sim.trayCrystals,sim.rackHerbs,sim.pressStage||sim.trayCrystals][sim.recipe]>0)return [['collect','scrape','scrape','press'][sim.recipe],vec(rigInfo.receiver)];
 return null;
}
// Educational spatial approximation in the offline editor. Server owns the authoritative loaded world field.
function airCell(x,y,z){return [Math.floor(x/4),Math.floor(y/4),Math.floor(z/4)].join(',')}
function airAt(x,y,z){return sim.airCells.get(airCell(x,y,z))||0}
function curve01(v){v=clamp(v,0,1);return v*v*(3-2*v)}
function airWork(v){return 1-.45*curve01(v/.8)}
function airCrop(v){return 1-.62*curve01((v-.09)/.70)}
function localWorkerAir(){const v=worker.body?.unit?.position||rigInfo.vats[0];return v?airAt(v.x,v.y,v.z):0}
function airUpdate(dt){sim.airTick+=Math.max(0,dt);if(sim.airTick<1)return;sim.airTick%=1;
 const next=new Map(),add=(k,v)=>next.set(k,(next.get(k)||0)+v),rm=ROOMS[sim.room];
 for(const [k,v] of sim.airCells){let a=k.split(',').map(Number),rem=v*(sim.room===0?.935:.84),f=rem*.055;for(const [dx,dy,dz] of [[1,0,0],[-1,0,0],[0,0,1],[0,0,-1],[0,1,0],[0,-1,0]]){const n=f*(dy===1?1.5:dy===-1?.70:1);rem-=n;add([a[0]+dx,a[1]+dy,a[2]+dz].join(','),n)}add(k,rem)}
 const a=rigInfo.vats[0],on=sim.commissioned&&!sim.exploded&&sim.running&&sim.fuel>0;
 if(a&&on){const flue=sim.room===1?.40:1,scrub=sim.room===2||rigInfo.hasScrubber?.31:1;let e=Math.min(.57,.055+.16*clamp(sim.temp/100,0,1.35)+.13*clamp(sim.pressure/65,0,1.7)+.045*Math.sqrt(rigInfo.vats.length))*flue*scrub*(1-.46*rm.vent);
 add(airCell(a.x,a.y+1,a.z),e);add(airCell(a.x,a.y,a.z),e*.17);}
 sim.airCells=new Map([...next].filter(n=>n[1]>=.007).sort((a,b)=>b[1]-a[1]).slice(0,384).map(([k,v])=>[k,Math.min(1,v)]));
 if(a&&on)for(const m of simRefs.stains||[]){const c=m.userData.block,src=airAt(c.x,c.y,c.z);if(src<.09)continue;const k=m.userData.faceKey;sim.filmByFace.set(k,Math.min(100,(sim.filmByFace.get(k)||0)+.7+src*2.7))}
}
function brushFace(){const a=rigInfo.vats[0];if(!a)return;let k=null,max=0;for(const m of simRefs.stains||[]){let q=sim.filmByFace.get(m.userData.faceKey)||0;if(q>max){max=q;k=m.userData.faceKey}}if(!k)return notify('Видимые поверхности чистые.');sim.filmByFace.set(k,Math.max(0,max-25));notify('Кисть: одна грань · '+Math.round(Math.max(0,max-25))+'% налёта.')}

function operate(dt){
 brushClock(performance.now());
 if(!worker.enabled||!worker.body||!assignedParts()||!sim.commissioned||sim.exploded)return;
 if(worker.brush||worker.soot>=1||worker.rust>=1){worker.body.tag=worker.brush?'Очищают топором':worker.soot>=1?'Остановлен: сажа':'Остановлен: окисление';return;}
 const b=worker.body;const rate=airWork(localWorkerAir());worker.clock+=dt;b.idle=Math.max(0,b.idle-dt);
 const arms=b.arms,feet=b.feet;
 function neutral(){b.paddle.visible=b.cup.visible=b.flow.visible=false;for(let i=0;i<2;i++){arms[i].rotation.set(b.carry||b.needFuel?-.92:-.09,0,0);feet[i].rotation.x=0;}}
 neutral();b.cargo.visible=!!(b.carry||b.needFuel);
 const localSmog=localWorkerAir();if(localSmog>.18)worker.soot=clamp(worker.soot+dt*.002*curve01((localSmog-.18)/.82)*(worker.wax>0?.27:1.55),0,1);
 if(sim.roomSteam>45){const wear=dt*(sim.roomSteam-45)/1800;worker.soot=clamp(worker.soot+wear*(worker.wax>0?.27:1.55),0,1);if(worker.wax>0)worker.wax=Math.max(0,worker.wax-wear*.22);else worker.rust=clamp(worker.rust+wear,0,1);}
 b.copper.color.set(0xf3a06c).lerp(new T.Color(0x4ca38e),worker.rust).lerp(new T.Color(0x302a25),worker.soot*.66);
 if(worker.rust>=1){b.tag='Остановлен: окисление';simLog('Голем остановился. Соскоблите налёт топором.');simPanel();return}
 if(!b.job&&!b.idle){let next=guideJob(b);if(!next){b.tag='Ждёт следующей операции';b.idle=.25;return}
  let path=guideRoute(b,next[1]);if(!path){b.tag='Подход к модулю закрыт';b.idle=.6;return}
  b.job={type:next[0],target:next[1],path,at:0,fired:false,open:!sim.valveOpen};b.age=0;}
 const j=b.job;if(!j)return;
 if(j.type==='valve'&&!j.fired&&!valveRequest(j.open)){b.job=null;b.idle=.4;return;}
 if(j.at<j.path.length){let d=j.path[j.at].clone().sub(b.unit.position);d.y=0;let l=d.length(),n=Math.min(dt*rate*1.95,l);
  if(l<.04){j.at++;return}b.unit.rotation.y=Math.atan2(d.x,d.z);d.multiplyScalar(n/l);b.unit.position.add(d);
  const a=Math.sin(worker.clock*10);feet.forEach((f,i)=>f.rotation.x=(i?1:-1)*.52*a);arms.forEach((f,i)=>f.rotation.x+=(i?-1:1)*.34*a);
  b.tag='Идёт: '+workTitles[j.type].toLowerCase();return;
 }
 b.unit.rotation.y=Math.atan2(j.target.x-b.unit.position.x,j.target.z-b.unit.position.z);b.age+=dt*rate;
 const length=({stir:1.55,valve:1.9,press:.8,collect:1.12,stoke:1.26})[j.type]||.84;
 const u=Math.min(1,b.age/length),e=Math.sin(Math.PI*u),a=u*Math.PI*2;b.tag=workTitles[j.type];
 if(j.type==='stir'){b.paddle.visible=true;arms[1].rotation.set(-.86-e*.32+.22*Math.cos(a*1.5),.40*Math.sin(a*1.5),.14*Math.cos(a*1.5));arms[0].rotation.x=-.48-e*.25;}
 else if(j.type==='valve'){let q=clamp((u-.12)/.77,0,1);q=Math.PI*q*q*(3-2*q);if(!j.open)q=Math.PI-q;
  j.angle=q;for(let i=0;i<2;i++){let n=i?1:-1;arms[i].rotation.set(-1.35+n*.46*Math.sin(q),n*(.18+.45*Math.cos(q)),n*.21+.38*Math.sin(q));}}
 else if(j.type==='press'){let strike=e*e;arms[1].rotation.x=-.76-e*.77+.5*Math.sin(Math.PI*u*2);arms[0].rotation.x=-.58-.22*strike;}
 else if(j.type==='collect'||j.type==='stoke'){b.cup.visible=true;arms[1].rotation.x=-.77-e*.65;b.cup.rotation.z=e*(j.type==='stoke'?-1.28:-.36);
  if(u>.3&&u<.79){const hand=b.cup.getWorldPosition(new T.Vector3()),anchor=j.target.clone().add(V(0,.27,0)),d=anchor.clone().sub(hand);b.flow.visible=true;b.flow.position.copy(hand).addScaledVector(d,.5);b.flow.scale.y=d.length();b.flow.quaternion.setFromUnitVectors(V(0,1,0),d.normalize());}}
 else{arms[0].rotation.x=-.48-e*.68;arms[1].rotation.x=-.58-e*.88;}
 if(u>=(j.type==='valve'?.96:.55)&&!j.fired){j.fired=true;b.lastAt=j.target.clone();const before=sim.produced;
  if(j.type==='fetch')b.needFuel=true;else if(j.type==='deposit')b.carry=false;else if(j.type==='stoke'){if(b.needFuel)simAction('stoke');b.needFuel=false;}
  else if(j.type==='stir'){if([25,50,75].some((v,i)=>!sim.stirs[i]&&Math.abs(sim.progress-v)<=11))simAction('stir');}
  else if(j.type==='valve'){if(valveRequest(j.open))simAction('valve',true);}else{simAction('collect');b.carry=sim.produced>before;}
  b.history.push(j.type);if(b.history.length>40)b.history.shift();}
 if(u>=1){b.job=null;b.idle=.21;}
}
function mountInstruments(){
 const {levers,vats,shells,mapB}=rigInfo;
 const lv=levers[0],mountSide=(lv?.r||0)%6,front=mountSide<4?mountSide:0;
 const mount=(b,dir,depth)=>{
  const g=new T.Group();g.rotation.y=-dir*Math.PI/2;
  g.position.copy(vec(b)).addScaledVector(V(...sides[dir]),depth);simFx.add(g);return g
 };
 if(lv){
  const handle=objects.get(at(lv));
  if(handle&&simMode&&sim.commissioned){handle.visible=false;handle.userData.valveHidden=true}
  const normal=V(...(mountSide===4?DIR.up:mountSide===5?DIR.down:sides[front]));
  const group=new T.Group();group.position.copy(vec(lv)).addScaledVector(normal,-.20);
  group.quaternion.setFromUnitVectors(V(0,0,1),normal);simFx.add(group);
  buildVoxelValveWheel(group,0,0,0);
  addVox(simRefs.valveWheel,1.8/16,1.8/16,3/16,0,4/16,.08,pxMat('brass'));
  addVox(simRefs.valveWheel,.128,.10,.045,0,4/16,.174,pxMat('brass',0xffe6a1));
  simRefs.valveWheel.rotation.z=sim.valveOpen*Math.PI;
 }
 let best=Infinity,seat;
 const target=lv?vec(lv).sub(V(...sides[front])).add(V(0,1,0)):vec(vats[0]).add(V(0,1,0));
 for(const b of [...shells,...vats])for(let n=0;n<4;n++){
  const dir=(front+n)%4;
  if(mapB.has(next(b,sides[dir]))||b.t.includes('glass'))continue;
  const cost=vec(b).distanceToSquared(target)+(n?40:0)+(vats.includes(b)?6:0);
  if(cost<best){best=cost;seat={b,dir}}
 }
 if(seat){
  const {b,dir}=seat,group=mount(b,dir,.51);
  buildVoxelBarometer(group,0,0,.19);
  simRefs.needle.rotation.z=1.18;
  simRefs.gaugeGroup.userData.on=at(b);
  simRefs.gaugeGroup.scale.setScalar(.38);
 }
}
let assemblyStart=0;
function previewShell(){
 const iron=pxMat('iron'),gold=pxMat('brass'),inside=new Set(rigInfo.vats.map(at));
 for(const v of rigInfo.vats)for(const d of sides){
  if(inside.has(next(v,d)))continue;
  const [x,,z]=d,cx=v.x+x*.519,cz=v.z+z*.519;
  for(const yy of [-.32,.37])addVox(simFx,x?.089:1.04,.137,z?.089:1.04,cx,v.y+yy,cz,iron);
  for(const k of [-.41,.41]){
   addVox(simFx,.095,.792,.095,cx+z*k,v.y+.025,cz+x*k,iron);
   for(const yy of [-.31,.37])addVox(simFx,.116,.11,.116,cx+z*k,v.y+yy,cz+x*k,gold);
  }
 }
}
let rigInfo=analyzeRig();
const simRefs={
 liquidMat:null,liquidMeshes:[],foamCubes:[],bubbles:[],morsels:[],
 agitator:null,cogwheel:null,manualLadle:null,commissionSparks:[],stirRing:[],
 gaugeGroup:null,needle:null,gaugeWarn:[],valveWheel:null,
 sightCols:[],hearthEmbers:[],scrubBubbles:[],
 steamJets:[],roomClouds:[],stains:[],
 outputs:{barrelDrips:[],barrelGlow:[],tray:[],rack:[],ram:null,pressLamps:[],pressPills:[]},
 debris:[]
};

function clearSimFx(){
 const mats=new Set();
 simFx.traverse(o=>{
  if(o.geometry&&o.geometry!==square)o.geometry.dispose();
  if(o.material){
   if(Array.isArray(o.material))o.material.forEach(m=>mats.add(m));
   else mats.add(o.material);
  }
 });
 mats.forEach(m=>{if(m&&typeof m.dispose==='function')m.dispose()});
 simFx.clear();
 simRefs.liquidMat=null;simRefs.liquidMeshes=[];simRefs.foamCubes=[];simRefs.bubbles=[];simRefs.morsels=[];
 simRefs.agitator=null;simRefs.cogwheel=null;simRefs.manualLadle=null;simRefs.commissionSparks=[];simRefs.stirRing=[];
 simRefs.gaugeGroup=null;simRefs.needle=null;simRefs.gaugeWarn=[];simRefs.valveWheel=null;
 simRefs.sightCols=[];simRefs.hearthEmbers=[];simRefs.scrubBubbles=[];
 simRefs.steamJets=[];simRefs.roomClouds=[];simRefs.stains=[];simRefs.debris=[];
 simRefs.outputs={barrelDrips:[],barrelGlow:[],tray:[],rack:[],ram:null,pressLamps:[],pressPills:[]};
}

/* ---------- Helper: Build 100% Voxel Minecraft Barometer & Handwheel ---------- */
function setWorkshopDial(texture,pressure){
 const f=Math.round(63*clamp(pressure/100,0,1)); if(texture.userData.pressureFrame===f)return;
 texture.userData.pressureFrame=f;texture.repeat.set(31/256,31/256);texture.offset.set((32*(f%8)+.5)/256,(32*(7-Math.floor(f/8))+.5)/256);
}
function buildVoxelBarometer(parent,x,y,z){
 const grp=new T.Group();grp.position.set(x,y,z);
 const ironM=pxMat('iron',0xffffff,1),brassM=pxMat('brass',0xffffff,1),copM=pxMat('copper',0xffffff,1);
 // Copper pipe elbow connecting boiler wall to barometer backplate
 addVox(grp,3/16,3/16,4/16,0,0,-3/16,copM);
 addVox(grp,4/16,4/16,1.5/16,0,0,-4.5/16,ironM); // wall flange collar
 // Heavy riveted dark-iron mounting backplate (10x10x1.5 px)
 addVox(grp,10/16,10/16,1.5/16,0,0,-1/16,ironM);
 // Chamfered Minecraft voxel brass housing (stepped pixel bevel, ZERO smooth cylinder!)
 addVox(grp,10/16,8/16,2.5/16,0,0,0.6/16,brassM);
 addVox(grp,8/16,10/16,2.5/16,0,0,0.6/16,brassM);
 // The exact same 64 enamel+pointer sprites as the native mod. No independent overlay that
 // can disappear inside the brass housing. The mesh remains physically mounted and opaque.
 if(!pxTex.pressureAtlas){const t=new T.TextureLoader().load(DB.pressureScale);t.colorSpace=T.SRGBColorSpace;t.minFilter=t.magFilter=T.NearestFilter;t.wrapS=t.wrapT=T.ClampToEdgeWrapping;t.generateMipmaps=false;pxTex.pressureAtlas=t;}
 const scale=pxTex.pressureAtlas, dialMat=new T.MeshBasicMaterial({map:scale,color:0xffffff,side:T.FrontSide,transparent:false,depthWrite:true});
 const dialMesh=new T.Mesh(new T.PlaneGeometry(8.7/16,8.7/16),dialMat);dialMesh.position.set(0,0,2.1/16);grp.add(dialMesh);
 setWorkshopDial(scale,sim.pressure);
 // 2 subtle corner overheat warning pixels (glow red only at high pressure)
 for(const sx of [-3.8/16,3.8/16]){
  const w=addVox(grp,1.2/16,1.2/16,1/16,sx,3.8/16,1.7/16,pxMat(null,0xff3b26,0.0,true),0);
  simRefs.gaugeWarn.push(w);
 }
 parent.add(grp);
 simRefs.gaugeGroup=grp;simRefs.needle=dialMesh;
}

function buildVoxelValveWheel(parent,x,y,z){
 const grp=new T.Group();grp.position.set(x,y,z);
 const ironM=pxMat('iron',0xffffff,1),brassM=pxMat('brass',0xffffff,1),valM=pxMat('valve',0xffffff,1);
 // Valve bonnet & brass gland stem bolted to copper block
 addVox(grp,4/16,4/16,2/16,0,0,-2.5/16,ironM);
 addVox(grp,2.2/16,2.2/16,3.5/16,0,0,-0.6/16,brassM);
 // Spinning 100% voxel octagonal valve handwheel
 const wheel=new T.Group();wheel.position.set(0,0,1.4/16);
 // 4 main rim bars + 4 corner bevel pixel blocks (authentic Minecraft wheel!)
 addVox(wheel,6/16,1.6/16,1.6/16,0,4/16,0,valM);
 addVox(wheel,6/16,1.6/16,1.6/16,0,-4/16,0,valM);
 addVox(wheel,1.6/16,6/16,1.6/16,4/16,0,0,valM);
 addVox(wheel,1.6/16,6/16,1.6/16,-4/16,0,0,valM);
 for(const [cx,cy] of [[2.8,2.8],[-2.8,2.8],[2.8,-2.8],[-2.8,-2.8]]){
  addVox(wheel,1.8/16,1.8/16,1.6/16,cx/16,cy/16,0,valM);
 }
 // Cross spokes + center brass nut
 addVox(wheel,7.2/16,1.2/16,1.1/16,0,0,0,ironM);
 addVox(wheel,1.2/16,7.2/16,1.1/16,0,0,0,ironM);
 addVox(wheel,2.4/16,2.4/16,2/16,0,0,0.2/16,brassM);
 grp.add(wheel);parent.add(grp);
 simRefs.valveWheel=wheel;
}

/* ---------- Helper: Build Monolithic Boiler Tank + Voxel Mechanical Agitator ---------- */
function buildMonolithicBoiler(rec){
 const vats=rigInfo.vats;if(!vats.length)return;
 let minX=99,maxX=-99,minZ=99,maxZ=-99,vy=vats[0].y;
 for(const v of vats){minX=Math.min(minX,v.x);maxX=Math.max(maxX,v.x);minZ=Math.min(minZ,v.z);maxZ=Math.max(maxZ,v.z)}
 const cx=(minX+maxX)/2,cz=(minZ+maxZ)/2;
 const spanX=maxX-minX+1,spanZ=maxZ-minZ+1;
 const ironM=pxMat('iron',0xffffff,1),copM=pxMat('copper',0xffffff,1),brassM=pxMat('brass',0xffffff,1),woodM=pxMat('wood',0xffffff,1);

 if(simStitch){
  // 1. Unified Cast-Iron Boiler Jacket around the entire cauldron cluster (reads as ONE heavy industrial tank!)
  const rimH=3/16,thick=1.6/16;
  const outX=spanX+2.4/16,outZ=spanZ+2.4/16;
  for(const by of [vy+0.39,vy-0.28]){
   // Front & back continuous cast-iron boiler bands
   addVox(simFx,outX,rimH,thick,cx,by,minZ-0.5-0.4/16,ironM);
   addVox(simFx,outX,rimH,thick,cx,by,maxZ+0.5+0.4/16,ironM);
   // Left & right continuous cast-iron boiler bands
   addVox(simFx,thick,rimH,outZ,minX-0.5-0.4/16,by,cz,ironM);
   addVox(simFx,thick,rimH,outZ,maxX+0.5+0.4/16,by,cz,ironM);
  }
  // Heavy cast-iron corner buttress legs tying the vat directly down into the firebox!
  for(const sx of [minX-0.5,maxX+0.5])for(const sz of [minZ-0.5,maxZ+0.5]){
   addVox(simFx,3/16,1.12,3/16,sx,vy-0.02,sz,ironM);
   addVox(simFx,3.6/16,2/16,3.6/16,sx,vy+0.46,sz,brassM); // corner brass cap bolts
  }
  // Welded cast-iron tie-lugs on the exterior front seam between merged cauldrons (leaving interior basin completely open & unified!)
  if(vats.length>1){
   const vatSet=new Set(vats.map(at));
   for(const v of vats){
    if(vatSet.has(key(v.x+1,v.y,v.z))){
     addVox(simFx,2.4/16,12/16,1.8/16,v.x+0.5,vy+0.04,maxZ+0.5+0.45/16,ironM);
     addVox(simFx,2.8/16,2/16,2.2/16,v.x+0.5,vy+0.40,maxZ+0.5+0.55/16,brassM);
    }
    if(vatSet.has(key(v.x,v.y,v.z+1))){
     addVox(simFx,1.8/16,12/16,2.4/16,minX-0.5-0.45/16,vy+0.04,v.z+0.5,ironM);
    }
   }
  }
  // 2. Heavy Industrial Firebox Frame around heaters (leaves fire completely visible & glowing!)
  if(rigInfo.heaters.length){
   const hy=rigInfo.heaters[0].y;
   // Bottom ash-pan rim + front lintel tie-bar connecting all heaters into one furnace bank
   addVox(simFx,outX+2/16,2.2/16,2.4/16,cx,hy-0.43,maxZ+0.5+0.6/16,ironM);
   addVox(simFx,outX+2/16,2.2/16,2.4/16,cx,hy-0.43,minZ-0.5-0.6/16,ironM);
   addVox(simFx,2.4/16,2.2/16,outZ+2/16,minX-0.5-0.6/16,hy-0.43,cz,ironM);
   addVox(simFx,2.4/16,2.2/16,outZ+2/16,maxX+0.5+0.6/16,hy-0.43,cz,ironM);
   // Vertical firebox corner posts connecting ground deck -> boiler belly
   for(const sx of [minX-0.52,maxX+0.52])for(const sz of [minZ-0.52,maxZ+0.52]){
    addVox(simFx,2.8/16,1.02,2.8/16,sx,hy,sz,ironM);
   }
   // Animated pixel embers inside hearth
   for(const h of rigInfo.heaters){
    for(let k=0;k<3;k++){
     const em=addVox(simFx,1.4/16,1.4/16,1.4/16,h.x,hy+0.3,h.z+0.56,pxMat(null,rigInfo.hasSoul?0x4cf4ff:0xff9c2e,0.9,true),0);
     em.userData={base:V(h.x,hy-0.1,h.z+0.54),ph:k*2.1+h.x};
     simRefs.hearthEmbers.push(em);
    }
   }
  }
 }

 // 3. Unified Pixel-Textured Boiling Liquid Surface (sits cleanly at vy+0.448 ABOVE vanilla water 15/16=0.4375, bridging all merged vats!)
 const liqMat=pxMat('liquid',0x3f76e4,0.97);
 simRefs.liquidMat=liqMat;
 const liqW=spanX-0.19,liqD=spanZ-0.19;
 const surf=new T.Mesh(voxGeo(liqW,1.8/16,liqD,1),liqMat);
 surf.position.set(cx,vy+0.448,cz);simFx.add(surf);simRefs.liquidMeshes.push(surf);

 // Chunky pixel foam squares around the vat rim + boiling voxel bubbles + dissolving ingredient cubes
 const foamMat=pxMat('liquid',rec.foam,0.88);
 for(const v of vats){
  for(let i=0;i<4;i++){
   const fx=v.x+((i%2)*2-1)*0.24,fz=v.z+(Math.floor(i/2)*2-1)*0.24;
   const fm=addVox(simFx,2.4/16,0.7/16,2.4/16,fx,vy+0.512,fz,foamMat,0);
   fm.userData={base:V(fx,vy+0.512,fz),ph:i*1.7+v.x*.9+v.z*.5};
   simRefs.foamCubes.push(fm);
  }
  for(let i=0;i<3;i++){
   const bub=addVox(simFx,1.6/16,1.6/16,1.6/16,v.x,vy+0.50,v.z,pxMat(null,rec.foam,0.92),0);
   bub.userData={base:V(v.x,vy+0.48,v.z),ph:i*2.1+v.x*.7+v.z*.4};
   simRefs.bubbles.push(bub);
  }
  // Floating voxel ingredient chunks orbiting in the brew
  for(let i=0;i<2;i++){
   const ing=addVox(simFx,2.1/16,1.4/16,2.1/16,v.x,vy+0.51,v.z,pxMat('herb',i===0?0x72c248:0xd98a38,0.98),0);
   ing.userData={center:V(v.x,vy+0.51,v.z),ang:i*Math.PI+v.x,rad:0.20+i*0.08};
   simRefs.morsels.push(ing);
  }
 }

 // 4. Expensive Auto-Stirrer (gold+redstone gearbox) OR Manual Wooden Stirring Ladle!
 const useAuto=sim.autoMixer||rigInfo.hasWorldAutoMixer;
 const hasOverhead=rigInfo.chains.some(c=>Math.abs(c.x-cx)<=0.6&&Math.abs(c.z-cz)<=0.6&&c.y>=vy+1);
 if(useAuto){
  const gearY=hasOverhead?vy+1.55:vy+1.06;
  if(hasOverhead){
   addVox(simFx,9/16,6/16,9/16,cx,gearY,cz,ironM);
   addVox(simFx,10/16,2/16,10/16,cx,gearY+2.5/16,cz,brassM);
   addVox(simFx,10/16,2/16,10/16,cx,gearY-2.5/16,cz,copM);
   addVox(simFx,2.2/16,2.2/16,1/16,cx,gearY,cz+4.8/16,pxMat(null,0xff5238,0.96,true),0);
   if(rigInfo.mapB.has(key(Math.round(cx),vy+3,Math.round(cz)-1))||rigInfo.mapB.has(key(Math.round(cx),vy+2,Math.round(cz)-1))){
    addVox(simFx,3/16,3/16,10/16,cx,gearY,cz-0.52,ironM);
   }
  }else{
   addVox(simFx,spanX+2/16,2.8/16,3.2/16,cx,gearY,cz,ironM);
   addVox(simFx,2.8/16,10/16,3.2/16,minX-0.46,vy+0.78,cz,ironM);
   addVox(simFx,2.8/16,10/16,3.2/16,maxX+0.46,vy+0.78,cz,ironM);
   addVox(simFx,7/16,5/16,7/16,cx,gearY,cz,brassM);
  }
  const cog=new T.Group();cog.position.set(cx,gearY+4.2/16,cz);
  addVox(cog,7/16,2/16,7/16,0,0,0,brassM);
  addVox(cog,11/16,1.6/16,2.2/16,0,0,0,ironM);
  addVox(cog,2.2/16,1.6/16,11/16,0,0,0,ironM);
  addVox(cog,3/16,3/16,3/16,0,0.4/16,0,copM);
  simFx.add(cog);simRefs.cogwheel=cog;

  const ag=new T.Group();ag.position.set(cx,vy+0.42,cz);
  const shaftLen=gearY-(vy+0.42);
  addVox(ag,2.2/16,shaftLen+0.25,2.2/16,0,shaftLen/2-0.05,0,ironM);
  addVox(ag,3.6/16,2/16,3.6/16,0,0.22,0,brassM);
  addVox(ag,11/16,2.6/16,2/16,0,-0.08,0,woodM);
  addVox(ag,2/16,2.6/16,11/16,0,-0.08,0,woodM);
  for(const [bx,bz] of [[4.8,0],[-4.8,0],[0,4.8],[0,-4.8]]){
   addVox(ag,2/16,4.2/16,2/16,bx/16,-0.10,bz/16,woodM);
  }
  addVox(ag,3.5/16,3/16,3.5/16,0,-0.08,0,ironM);
  simFx.add(ag);simRefs.agitator=ag;
 }else{
  // Manual Minecraft-voxel wooden ladle resting cleanly until stirred with stick!
  const ladle=new T.Group();ladle.position.set(cx,vy+0.44,cz);
  const arm=new T.Group();arm.rotation.z=-0.28;
  addVox(arm,1.8/16,14/16,1.8/16,0,6/16,0,woodM);
  addVox(arm,4.4/16,2.6/16,1.6/16,0,-0.5/16,0,woodM);
  ladle.add(arm);ladle.visible=false;
  simFx.add(ladle);simRefs.manualLadle=ladle;
 }
 // Commissioning golden weld corner sparks
 for(const sx of [minX-0.52,maxX+0.52])for(const sz of [minZ-0.52,maxZ+0.52]){
  const sp=addVox(simFx,3.8/16,2.4/16,3.8/16,sx,vy+0.48,sz,pxMat(null,0xffcf58,0.0,true),0);
  simRefs.commissionSparks.push(sp);
 }

 // 5. Square-Beveled Pixel Golden Stir-Timing Rim Indicator (lights up cleanly along cauldron lip at 25/50/75%)
 const goldM=pxMat(null,0xffd858,0.0,true);
 for(const [w,d,px,pz] of [
  [spanX+.04,1.4/16,cx,minZ-0.46],[spanX+.04,1.4/16,cx,maxZ+0.46],
  [1.4/16,spanZ+.04,minX-0.46,cz],[1.4/16,spanZ+.04,maxX+0.46,cz]
 ]){
  const seg=addVox(simFx,w,1.2/16,d,px,vy+0.515,pz,goldM.clone(),0);
  simRefs.stirRing.push(seg);
 }
}

/* ---------- Helper: Monolithic Factory Piping, Welded Casings & Sight-Glass ---------- */
function buildMonolithicPipingAndCasings(rec){
 if(!simStitch)return;
 const ironM=pxMat('iron',0xffffff,1),copM=pxMat('copper',0xffffff,1),oxM=pxMat('oxidized',0xffffff,1),brassM=pxMat('brass',0xffffff,1);
 const mapB=rigInfo.mapB;
 const pipeSet=new Set(rigInfo.pipes.map(at));
 const shellSet=new Set(rigInfo.shells.map(at));

 // Solid copper conduit. Match the game: there is no moving light on the outside.
 for(const p of rigInfo.pipes){
  if(/grate/.test(p.t))continue;
  const skin=p.t.includes('oxidized')||p.t.includes('weathered')?oxM:copM;
  const links=Object.values(DIR).filter(d=>{const b=mapB.get(next(p,d));return b&&(pipeSet.has(at(b))||shellSet.has(at(b))||rigInfo.vats.includes(b)||rigInfo.outs?.includes(b))});
  const straight=links.length===2&&links[0].every((v,k)=>v===-links[1][k]);const core=straight?6/16:7/16;
  addVox(simFx,core,core,core,p.x,p.y,p.z,skin);
  for(const d of links){const arm=(1-core)/2,offset=core/2+arm/2;
   addVox(simFx,d[0]?arm:6/16,d[1]?arm:6/16,d[2]?arm:6/16,p.x+d[0]*offset,p.y+d[1]*offset,p.z+d[2]*offset,skin);}
 }

 // 2. Monolithic Outer Riveted Corner Trim on Copper/Stone Factory Shell (binds separate blocks into ONE boiler!)
 for(const s of rigInfo.shells){
  if(s.t.includes('glass')||s.t.includes('furnace')||s.t.includes('glowstone'))continue;
  // Add compact bolted brass/iron corner brackets ONLY on outer top/front edges of the tower
  const hasUp=shellSet.has(next(s,DIR.up))||pipeSet.has(next(s,DIR.up));
  const hasFront=shellSet.has(next(s,DIR.south));
  const hasL=shellSet.has(next(s,DIR.west)),hasR=shellSet.has(next(s,DIR.east));
  if(!hasUp&&!hasFront){
   // Clean riveted cornice cap along top front edge of boiler tower
   addVox(simFx,1.02,1.6/16,1.8/16,s.x,s.y+0.46,s.z+0.47,ironM);
  }
  if(!hasFront&&(!hasL||!hasR)){
   // Vertical corner reinforcement angle-iron on true exterior side edges
   const sx=!hasL?-0.475:0.475;
   addVox(simFx,1.5/16,1.01,1.5/16,s.x+sx,s.y,s.z+0.475,ironM);
  }
 }

 // 3. Framed Sight-Glass Boiler Window (pixel-textured copper struts + animated rising color-shifting brew column!)
 for(const g of rigInfo.glasses){
  for(const ox of [-0.45,0.45])for(const oz of [-0.45,0.45]){
   addVox(simFx,1.6/16,1.02,1.6/16,g.x+ox,g.y,g.z+oz,ironM);
  }
  addVox(simFx,14/16,2/16,14/16,g.x,g.y+0.45,g.z,brassM);
  addVox(simFx,14/16,2/16,14/16,g.x,g.y-0.45,g.z,brassM);
  const col=addVox(simFx,9/16,12/16,9/16,g.x,g.y,g.z,pxMat('liquid',rec.color,0.82),1);
  col.userData={baseY:g.y-0.37};
  simRefs.sightCols.push(col);
 }

 // 4. Scrubber Cauldron Bubbling Aqua Surface
 for(const sc of rigInfo.scrubbers){
  for(let i=0;i<4;i++){
   const sb=addVox(simFx,1.4/16,1.4/16,1.4/16,sc.x,sc.y+0.36,sc.z,pxMat(null,0xc8f7ff,0.85),0);
   sb.userData={base:V(sc.x,sc.y+0.34,sc.z),ph:i*1.6};
   simRefs.scrubBubbles.push(sb);
  }
 }
}

/* ---------- Helper: Minecraft-Style Voxel Output Modules ---------- */
function buildVoxelOutputs(rec){
 const ironM=pxMat('iron',0xffffff,1),copM=pxMat('copper',0xffffff,1),brassM=pxMat('brass',0xffffff,1),woodM=pxMat('wood',0xffffff,1);
 // 1. Distillate Barrel: riveted iron hoops + brass voxel spigot tap + falling tinted droplets + aging pixels
 if(rigInfo.barrels.length){
  const b=rigInfo.barrels[0];
  if(simStitch){
   addVox(simFx,1.03,1.8/16,1.03,b.x,b.y+0.28,b.z,ironM);
   addVox(simFx,1.03,1.8/16,1.03,b.x,b.y-0.28,b.z,ironM);
   // Chunky Minecraft voxel brass spigot tap on front face (+Z)
   addVox(simFx,3/16,3/16,3/16,b.x,b.y-0.08,b.z+0.55,brassM);
   addVox(simFx,2/16,2.8/16,2/16,b.x,b.y-0.20,b.z+0.64,brassM);
   addVox(simFx,4/16,1.2/16,1.2/16,b.x,b.y+0.04,b.z+0.60,ironM); // tap handle
  }
  for(let i=0;i<3;i++){
   const dr=addVox(simFx,1.3/16,2.2/16,1.3/16,b.x,b.y-0.30,b.z+0.64,pxMat(null,rec.color,0.9,true),0);
   dr.userData={base:V(b.x,b.y-0.26,b.z+0.64),i};
   simRefs.outputs.barrelDrips.push(dr);
  }
  // 3 aging tier voxel pips on barrel front rim (I -> II -> III)
  for(let i=0;i<3;i++){
   const pip=addVox(simFx,1.8/16,1.8/16,1/16,b.x+(i-1)*0.22,b.y+0.32,b.z+0.53,pxMat(null,0xffd35c,0.0,true),0);
   simRefs.outputs.barrelGlow.push(pip);
  }
 }

 // 2. Quartz Crystal Tray: voxel copper tray border + stepped Minecraft crystal clusters (NO smooth octahedrons!)
 if(rigInfo.trays.length){
  const tr=rigInfo.trays[0],seat=workshopTraySeat(tr),y=seat.y+.15/16,e=seat.edge,w=2*e+.065;
  if(simStitch){
   addVox(simFx,w,.3/16,w,tr.x,y,tr.z,ironM);
   for(const sign of [-1,1]){addVox(simFx,w,1.56/16,1.4/16,tr.x,seat.y+.78/16,tr.z+sign*e,copM);
    addVox(simFx,1.4/16,1.56/16,w,tr.x+sign*e,seat.y+.78/16,tr.z,copM);}
  }
  const offsets=[[-0.24,-0.18],[0.22,-0.20],[0.0,0.02],[-0.20,0.22],[0.24,0.18]];
  for(let i=0;i<5;i++){
   const [ox,oz]=offsets[i];
   const cl=new T.Group();cl.position.set(tr.x+ox,seat.y+.30/16,tr.z+oz);
   const cm=pxMat('crystal',0x6ae8ff,0.95);
   // Stepped Minecraft crystal cluster (tall main voxel prism + 2 side crystal shards)
   addVox(cl,2.4/16,5.2/16,2.4/16,0,2.6/16,0,cm);
   addVox(cl,1.5/16,2.4/16,1.5/16,0,6/16,0,pxMat('crystal',0xd8fbff,0.95));
   addVox(cl,1.8/16,3.2/16,1.8/16,1.6/16,1.5/16,0.8/16,cm);
   addVox(cl,1.6/16,2.6/16,1.6/16,-1.4/16,1.2/16,-0.9/16,cm);
   cl.scale.setScalar(0.001);simFx.add(cl);simRefs.outputs.tray.push(cl);
  }
 }

 // 3. Herb Drying Rack: mount on clear spruce block OR hang cleanly under overhead copper pipe arch (ZERO lantern clipping!)
 const rackAnchor=rigInfo.racks[0];
 const pipeHang=!rackAnchor&&rigInfo.hanging;
 if(HERB_LINES_ENABLED&&(rackAnchor||pipeHang)){
  const rx=rackAnchor?rackAnchor.x:pipeHang.x;
  const ry=rackAnchor?rackAnchor.y+1.20:pipeHang.y-0.52;
  const rz=rackAnchor?rackAnchor.z:pipeHang.z;
  if(rackAnchor&&simStitch){
   addVox(simFx,2/16,12/16,2/16,rx-0.42,rackAnchor.y+0.88,rz,woodM);
   addVox(simFx,2/16,12/16,2/16,rx+0.42,rackAnchor.y+0.88,rz,woodM);
   addVox(simFx,15/16,2/16,2.2/16,rx,ry+0.06,rz,ironM);
  }else if(pipeHang&&simStitch){
   addVox(simFx,14/16,1.8/16,2/16,rx,ry+0.04,rz,ironM);
  }
  for(let i=0;i<3;i++){
   const hb=new T.Group();hb.position.set(rx+(i-1)*0.26,ry,rz);
   const hm=pxMat('herb',0x72b844,0.98);
   addVox(hb,0.9/16,2.4/16,0.9/16,0,-1.2/16,0,brassM);
   addVox(hb,3/16,4.6/16,2.6/16,0,-4.4/16,0,hm);
   addVox(hb,2.2/16,2.2/16,2.2/16,0,-7/16,0,hm);
   hb.scale.setScalar(0.001);simFx.add(hb);simRefs.outputs.rack.push(hb);
  }
 }

 // 4. Monolithic Voxel Gantry Tablet Press on Anvil (NO floating hammer, NO smooth purple circle!)
 if(rigInfo.presses.length){
  const pr=rigInfo.presses[0];
  const baseY=pr.y+0.50;
  // Bolted cast-iron U-gantry frame anchored right onto the anvil top/sides
  addVox(simFx,2.2/16,14/16,2.6/16,pr.x-0.38,baseY+7/16,pr.z,ironM);
  addVox(simFx,2.2/16,14/16,2.6/16,pr.x+0.38,baseY+7/16,pr.z,ironM);
  addVox(simFx,3.4/16,2.4/16,4/16,pr.x-0.38,baseY+1/16,pr.z,brassM); // clamped left shoe
  addVox(simFx,3.4/16,2.4/16,4/16,pr.x+0.38,baseY+1/16,pr.z,brassM); // clamped right shoe
  // Heavy copper hydraulic crosshead on top of gantry
  addVox(simFx,15/16,3.8/16,5/16,pr.x,baseY+14/16,pr.z,copM);
  addVox(simFx,15.6/16,1.4/16,5.6/16,pr.x,baseY+16.2/16,pr.z,ironM);
  // 3 pixel status indicator lamps on crosshead front (+Z) showing 1/3, 2/3, 3/3 press strikes!
  for(let i=-1;i<=1;i++){
   const lp=addVox(simFx,1.8/16,1.8/16,1/16,pr.x+i*0.20,baseY+14/16,pr.z+2.8/16,pxMat(null,0x6e5442,0.95,true),0);
   simRefs.outputs.pressLamps.push(lp);
  }
  // Moving Voxel Screw Shaft + Heavy Cast-Iron Stamping Ram Head
  const ram=new T.Group();ram.position.set(pr.x,baseY+8.5/16,pr.z);
  addVox(ram,2.8/16,8/16,2.8/16,0,4/16,0,brassM); // vertical screw shaft
  addVox(ram,9/16,3.4/16,7/16,0,-0.4/16,0,ironM); // heavy steel piston ram
  addVox(ram,9.4/16,1.2/16,7.4/16,0,-2.2/16,0,brassM); // bronze stamping plate
  simFx.add(ram);simRefs.outputs.ram=ram;
  // Dark iron die mold on anvil bed + 4 crisp Minecraft voxel tablet cubes (NO smooth cylinder!)
  addVox(simFx,8.6/16,1.2/16,6.4/16,pr.x,baseY+0.6/16,pr.z,ironM);
  for(const [tx,tz] of [[-2.1,-1.2],[2.1,-1.2],[-2.1,1.2],[2.1,1.2]]){
   const pill=addVox(simFx,2.1/16,1.3/16,2.1/16,pr.x+tx/16,baseY+1.6/16,pr.z+tz/16,pxMat('crystal',rec.color,0.98),0);
   simRefs.outputs.pressPills.push(pill);
  }
 }
}

function simRebuild(){
 clearSimFx();restoreVanillaColors();worker.body=null;
 rigInfo=analyzeRig(simMode?blocks:[...world.values()]);
 sim.maxPortions=Math.max(0,Math.min(25,rigInfo.wetCapacity||0));
 if(sim.maxPortions>0&&sim.portions>sim.maxPortions)sim.portions=sim.maxPortions;
 if(spread||!simStitch||!rigInfo.assembled||learnMode&&fieldPage>=0)return;
 assemblyStart=performance.now();
 ensurePxTextures();
 const rec=RECIPES[sim.recipe];

 if(simMode&&!sim.commissioned)return;
 if(!simMode){
  previewShell();buildMonolithicPipingAndCasings(rec);mountInstruments();
  return;
 }
 if(!sim.exploded){
  if(worker.enabled)spawnOperator();
  buildMonolithicBoiler(rec);
  buildMonolithicPipingAndCasings(rec);

  mountInstruments();
  // Steam exhaust jets + room ceiling clouds + pixel-textured wall soot stains
  const exhaustPts=rigInfo.exhausts.length?rigInfo.exhausts:rigInfo.vats;
  for(const e of exhaustPts.slice(0,3)){
   for(let i=0;i<6;i++){
    const s=new T.Sprite(new T.SpriteMaterial({map:smokes[i%smokes.length]||soft,transparent:true,depthWrite:false,color:0xdbe7ef,opacity:0}));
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
  // Single close-fitting stamps on exposed, real full block faces. No artificial replacement cubes.
  const source=rigInfo.vats[0],v=V(0,0,1),solid=b=>b&&!/glass|pane|slab|stairs|chain|barrel|chest|lantern|rod|plate|water|lava|cauldron|trapdoor|fire|grate/.test(b.t);
  for(const c of blocks.filter(solid).filter(c=>source&&Math.hypot(c.x-source.x,c.y-source.y,c.z-source.z)<=6).slice(0,72)){
   for(const [dx,dy,dz] of [[0,0,1],[1,0,0],[-1,0,0],[0,1,0],[0,0,-1]]){if(simRefs.stains.length>=112||rigInfo.mapB.has(key(c.x+dx,c.y+dy,c.z+dz)))continue;let norm=V(dx,dy,dz);const geo=new T.PlaneGeometry(.96,.96);
    const mat=new T.MeshBasicMaterial({map:pxTex.soot,color:0x735d4e,transparent:true,opacity:0,depthWrite:false,alphaTest:.015,side:T.FrontSide});
    const st=new T.Mesh(geo,mat);st.position.set(c.x+dx*.505,c.y+dy*.505,c.z+dz*.505);st.quaternion.setFromUnitVectors(v,norm);st.userData.block=c;st.userData.faceKey=c.t+':'+at(c)+':'+[dx,dy,dz].join(',');simFx.add(st);simRefs.stains.push(st);}
  }

  buildVoxelOutputs(rec);
 }else{
  // Explosion voxel debris cubes (copper/iron/ember pixels!)
  const bnd=bounds(blocks);
  const mats=[pxMat('copper',0xff8844,0.96),pxMat('iron',0xffffff,0.96),pxMat('brass',0xffb040,0.96)];
  for(let i=0;i<24;i++){
   const d=new T.Mesh(voxGeo(.34,.34,.34,1),mats[i%3].clone());
   const ang=i*.52,spd=1.2+(i%5)*.45;
   d.userData={origin:bnd.mid.clone(),dir:V(Math.cos(ang)*spd,1.1+(i%4)*.45,Math.sin(ang)*spd)};
   simFx.add(d);simRefs.debris.push(d);
  }
 }
}

function triggerExplosion(heavy=false){
 if(sim.valveOpen||!sim.waterLevel||sim.fuel<=0||!sim.commissioned||sim.exploded)return;
 sim.heavy=heavy;
 sim.exploded=true;sim.explodeT=0;sim.pressure=100;sim.temp=180;sim.roomSteam=100;sim.residue=100;
 simLog(heavy?'Повторная подача топлива при закрытом клапане. Взрыв мощностью 5 ТНТ.':'После 18 секунд перегрева лопнул котёл.');
 notify(heavy?'Взрыв установки · 5 ТНТ':'Разрыв котла · 1 ТНТ');
 simRebuild();simPanel();
}
function repairRig(){
 sim.exploded=false;sim.explodeT=0;sim.commissioned=true;sim.ruined=false;sim.waterLevel=3;
 sim.valveOpen=0;sim.dangerTime=0;sim.forced=false;sim.fuel=60;sim.temp=82;sim.pressure=18;sim.progress=15;
 sim.stirs=[false,false,false];sim.stirHits=0;sim.roomSteam=8;
 simLog('Цех восстановлен. Котлы заполнены водой.');
 simRebuild();simPanel();
}

function simAction(kindAct,byWorker=false){
 if(sim.exploded&&kindAct!=='repair')return notify('Установка разрушена. Нажмите «Восстановить цех».');
 const rec=RECIPES[sim.recipe];
 if(!rigInfo.assembled)return notify('Соедините чан с нагревателем и трубой.');
 if(kindAct==='commission'){
  // Mirror the production recipe gate: do not create free water or discard a press/output on teardown.
  if(!sim.commissioned&&(!rigInfo.wetCapacity||!sim.waterLevel))return notify('Сначала налейте воду в котёл и проверьте нагрев.');
  if(sim.commissioned&&(sim.pressure>25||sim.handRemaining>0||sim.waitingUnits>0||sim.barrelFill>0||sim.trayCrystals>0||sim.rackHerbs>0||sim.pressStage>0||sim.progress>0&&sim.progress<100))return notify(sim.pressure>25?'Откройте вентиль и дождитесь давления 25% или ниже.':'Заберите продукцию и завершите или слейте партию перед разборкой.');
  if(sim.commissioned)worker.enabled=false;
  sim.commissioned=!sim.commissioned;sim.dangerTime=0;sim.forced=false;
  if(sim.commissioned){
   sim.commissionAnim=1;
   simLog('⚙ Завод запущен. Приборы показывают давление и жар.');
   notify('Завод введён в строй!');
  }else{
   simLog('Разобрано. Блоки можно переставить, рычаг снова виден.');
   notify('Завод остановлен');
  }
  simRebuild();simPanel();return;
 }
 if(!sim.commissioned&&kindAct!=='repair')return notify('Сначала запустите завод (Shift + ПКМ железным слитком по котлу).');
 if(kindAct==='toggleAuto'){
  sim.autoMixer=!sim.autoMixer;
  simLog(sim.autoMixer?'Установлена дорогая автомешалка (золото + редстоун): сама ловит 25/50/75%, расход топлива +20%.':'Ручная мешалка (палка): без расхода топлива, жмите «Помешать» в золотых окнах.');
  simRebuild();simPanel();return;
 }
 if(kindAct==='drain'){
  if(sim.waterLevel>0){
   sim.waterLevel=0;sim.ruined=false;sim.progress=0;sim.stirs=[false,false,false];sim.stirHits=0;
   sim.pressure=Math.max(4,sim.pressure*0.45);
   simLog('Shift + ПКМ пустым ведром: котёл слит и промыт, брак удалён, давление сброшено.');
   notify('Котёл слит и промыт!');
  }else{
   sim.waterLevel=3;sim.pressure=Math.max(4,sim.pressure-22);
   simLog('Ведро воды: котлы заполнены (3/3), давление охлаждено.');
   notify('Вода залита в котлы (3/3)!');
  }
  simRebuild();simPanel();return;
 }
 if(kindAct==='ruin'){
  sim.ruined=!sim.ruined;
  if(sim.ruined){
   simLog('⚠ Неверный рецепт / жар: смесь мутнеет и сворачивается в «Жужево»! Слейте ведром.');
   notify('Смесь свернулась в Жужево!');
  }else{
   simLog('Смесь исправлена: чистый рецепт восстановлен.');
  }
  simPanel();return;
 }
 if(kindAct==='stoke'){
  if(worker.charge<=0)sim.running=true;
  worker.charge=Math.min(1,worker.charge+(['Магма','Лава'].includes(burner()[0])?1:.45));
  sim.fuel=Math.min(100,sim.fuel+28);sim.temp=Math.min(185,sim.temp+24);sim.pressure=Math.min(105,sim.pressure+19);
  simLog('Подкинуто топливо · жар '+Math.round(sim.temp)+'°C, давление '+Math.round(sim.pressure)+'%.');
  if(sim.pressure>=90&&!sim.valveOpen&&sim.dangerTime>=15)sim.forced=true;
  sim.pressure=Math.min(sim.pressure,sim.valveOpen?74:94);
 }else if(kindAct==='portion'){
  if(sim.progress>=50)return notify('Догрузить порции можно только до 50% варки.');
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
  sim.valveOpen=sim.valveOpen?0:1;worker.valveOwned=!!(byWorker&&sim.valveOpen);worker.valveNext=worker.clock+(byWorker?(sim.valveOpen?4:3):8);
  if(sim.valveOpen){
   sim.dangerTime=0;sim.forced=false;
   const drop=Math.min(sim.pressure,24+Math.min(18,sim.pressure*.22));
   sim.pressure-=drop;
   sim.roomSteam=Math.min(100,sim.roomSteam+drop*([.53,.03,.01,.19][sim.room]));
   simLog('Клапан открыт · сброшено '+Math.round(drop)+'% давления.');
   notify('Клапан открыт');
  }else{simLog('Клапан закрыт.');notify('Клапан закрыт')}
 }else if(kindAct==='overstoke'){
  sim.valveOpen=0;sim.forced=false;sim.dangerTime=0;sim.fuel=100;sim.temp=176;sim.pressure=94;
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
  rigInfo=analyzeRig();if(handOutlet()&&sim.handRemaining>0){sim.handRemaining--;sim.produced++;simLog('Пустая бутылка → одна порция; в чане осталось: '+sim.handRemaining);simPanel();return;}
  if(!rigInfo.route.length)return notify('Этот приёмник не подключён к установке.');
  if(sim.recipe===0){
   if(sim.barrelFill<1)return notify('Бочка пуста — дождитесь завершения варки.');
   sim.barrelFill--;sim.produced++;simLog('Одна бутылка наполнена; в бочке осталось: '+sim.barrelFill+'. Выдержка не обязательна для розлива.');if(!sim.barrelFill)sim.barrelAge=0;notify('Бутылка наполнена!');
  }else if(sim.recipe===1){
   if(sim.trayCrystals<1)return notify('На кварцевой плите ещё нет кристаллов.');
   sim.produced++;sim.trayCrystals--;simLog('Кристаллический порошок собран с кварцевого лотка.');notify('Порошок собран!');
  }else if(sim.recipe===2){
   if(sim.rackHerbs<1)return notify('Сушилка пуста — дождитесь пропитки.');
   sim.produced++;sim.rackHerbs--;simLog('Курительная смесь высушена и скручена.');notify('Смесь готова!');
  }else{
   if(sim.pressStage<=0&&sim.trayCrystals<1)return notify('Загрузите порошок — дождитесь цикла варки.');
   sim.pressAnim=1;
   if(sim.pressStage===0){sim.trayCrystals=Math.max(0,sim.trayCrystals-1);sim.pressStage=1;simLog('Пресс: удар 1 из 3.')}
   else if(sim.pressStage<3){sim.pressStage++;simLog('Пресс: удар '+sim.pressStage+' из 3.')}
   if(sim.pressStage>=3){sim.produced++;sim.pressStage=0;simLog('Партия таблеток отштампована (3/3 удара)!');notify('Таблетки отпрессованы!')}
  }
 }else if(kindAct==='repair'){repairRig();return}
 simPanel();
}

function simClickBlock(b){
 if(sim.exploded)return repairRig();
 if(HERB_LINES_ENABLED&&simMode&&rigInfo.hanging&&at(b)===at(rigInfo.hanging)){sim.recipe=2;simRebuild();return simAction('collect')}
 if(!sim.commissioned)return simAction('commission');
 if(simRefs.gaugeGroup?.userData.on===at(b))return notify('Давление '+Math.round(sim.pressure)+'% · жар '+Math.round(sim.temp)+'% · клапан '+(sim.valveOpen?'открыт':'закрыт'));
 if(b.t==='water_cauldron'||b.t==='cauldron'){
  const nearWin=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
  simAction(nearWin?'stir':'portion');
 }else if(b.t==='lever'){
  const k=at(b);
  if(!fieldCircuit(blocks,rigInfo).valves.some(e=>at(e.v)===k))return simAction('valve');
  const opening=closedBranches.delete(k);
  if(!opening)closedBranches.add(k);
  flushPaidReceivers();simPanel();needsDraw=true;
  notify(opening?'Ветка открыта. Подача возобновлена.':'Ветка перекрыта. Готовая партия подождёт в котле.');
 }
 else if(heat(b.t)){simAction('stoke')}
 else if(b.t==='barrel'){if(finalExit()!==0)return notify('Для этого продукта нужен другой аппарат');sim.recipe=0;simAction('collect')}
 else if(isTrayMaterial(b.t)){if(finalExit()!==1&&finalExit()!==3)return notify('Для этого продукта нужен другой аппарат');sim.recipe=1;simAction('collect')}
 else if(b.t==='anvil'||b.t==='smithing_table'){if(finalExit()!==3)return notify('Не таблеточный рецепт');sim.recipe=3;simAction('collect')}
 else if(HERB_LINES_ENABLED&&b.t==='spruce_planks'){sim.recipe=2;simAction('collect')}
 else if(/copper/.test(b.t)){simAction(sim.residue>=15?'sample':'wash')}
}

/* ---------- Live Color & Vanilla-Block Animation Loop ---------- */
function liveBrewHex(rec,prog,press){
 if(sim.ruined)return lerpColorHex(0x5e4c20,0x8c6b28,clamp(prog/100,0.3,0.9));
 const u=clamp(prog/100,0,1);
 // 0% raw blue water -> 40% steep mid-tone -> 85% vibrant recipe -> 100% luminous ready -> danger overheat shift!
 let col=u<0.42?lerpColorHex(0x3a73d9,rec.mid,u/0.42):lerpColorHex(rec.mid,rec.color,(u-0.42)/0.58);
 if(u>0.84)col=lerpColorHex(col,rec.foam,(u-0.84)/0.16*0.35);
 if(press>78)col=lerpColorHex(col,0xff4e24,clamp((press-78)/24,0,0.65));
 return col;
}
function liveSteamHex(rec,prog,press){
 if(sim.ruined)return 0x7a683e;
 const u=clamp(prog/100,0,1);
 // White-blue vapor while cold -> tinted alchemical vapor as brew matures -> dark scorched warning smoke near explosion!
 let col=u<0.30?0xdcebf5:lerpColorHex(0xdcebf5,rec.steam,clamp((u-0.30)/0.55,0,0.88));
 if(press>76)col=lerpColorHex(col,0x6e3a2c,clamp((press-76)/24,0,0.82));
 return col;
}

function simTick(time){
 const panel=document.querySelector('#opGauge');
 const taskLabel=document.getElementById('guideWorkTask');if(taskLabel)taskLabel.textContent=worker.body?.tag||'В ожидании';
 if(panel)panel.textContent='Жар '+Math.ceil(worker.charge*100)+'% · Воск '+Math.ceil(worker.wax*100)+'% · Окисление '+Math.floor(worker.rust*100)+'% · Сажа '+Math.round(worker.soot*100)+'% · Темп '+Math.round(100*airWork(localWorkerAir()))+'%';
 const gauge=simRefs.gaugeGroup;
 if(gauge){
  const u=clamp((time-assemblyStart)/710,0,1),k=u*u*(3-2*u);
  gauge.scale.setScalar(.38+.62*k);
  gauge.position.z=.036+.154*k;
 }
 if(!simMode||!rigInfo.assembled)return;
 const dt=sim.lastTime?Math.min(.08,(time-sim.lastTime)/1000):.016;
 sim.lastTime=time;airUpdate(dt);
 if(!sim.commissioned)return;
 const rec=RECIPES[sim.recipe],rm=ROOMS[sim.room];
 if(sim.progress>0&&recipeProfile().soul!==rigInfo.hasSoul&&!sim.ruined){sim.ruined=true;simLog("Состав не подходит для этого жара: замес свернулся.")}
 const useAuto=sim.autoMixer||rigInfo.hasWorldAutoMixer;

 operate(dt);
 if(!sim.running&&sim.valveOpen)sim.pressure=Math.max(0,sim.pressure-dt*9.5);
 flushPaidReceivers();
 if(sim.running&&!sim.exploded&&sim.handRemaining===0&&sim.waitingUnits===0&&sim.waterLevel>0&&rigInfo.assembled){
  worker.charge=Math.max(0,worker.charge-dt/burner()[2]);
  if(worker.charge<=0){sim.fuel=0;sim.running=false;simLog('Источник погас. Восстановите жар и заправьте установку.');simPanel();return}
  const heatBase=rigInfo.heaters.length?38+rigInfo.heaters.length*9:20;
  const fuelBurn=1.5*(1-rigInfo.fuelSave)*(useAuto?1.20:1.0);
  sim.fuel=Math.max(0,sim.fuel-dt*fuelBurn);
  const targetTemp=sim.fuel>2?heatBase+sim.fuel*.95:24;
  sim.temp+=(targetTemp-sim.temp)*dt*.7;
  const coolFactor=0.22+rigInfo.cooling*0.65;
  if(sim.temp>70){
   sim.pressure+=dt*(0.16*(sim.temp-68)-coolFactor*5.2);
   const speed=100/Math.max(18,recipeProfile().seconds)*(.65+.7*clamp((sim.temp-24)/100,0,1))*burner()[1]*(useAuto?1.14:1.0);
   if(sim.fuel>0)sim.progress+=dt*speed/(1+.22*(sim.portions-1));
   // Auto-stirrer catches golden windows automatically!
   if(useAuto&&!sim.ruined){
    const targets=[25,50,75];
    const idx=targets.findIndex((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=6);
    if(idx>=0){
     sim.stirs[idx]=true;sim.stirHits++;sim.stirAnim=1;
     sim.pressure=Math.max(4,sim.pressure-8);
     simLog('⚙ Автомешалка поймала окно '+targets[idx]+'% ('+sim.stirHits+'/3).');
    }
   }
   const leak=Math.max(0.05,1-rm.vent)*(sim.pressure/50);
   sim.roomSteam=clamp(sim.roomSteam+dt*(leak*14-(rm.vent*8.5)),0,100);
   if(sim.roomSteam>18)sim.residue=clamp(sim.residue+dt*(sim.roomSteam/28),0,100);
  }else{
   sim.pressure=Math.max(0,sim.pressure-dt*5.5);
   sim.roomSteam=Math.max(0,sim.roomSteam-dt*(4+rm.vent*9));
  }
  sim.pressure=clamp(sim.pressure,0,104);
  if(sim.valveOpen)sim.pressure=Math.max(0,sim.pressure-dt*22);
  if(!sim.valveOpen&&sim.pressure>=80&&sim.fuel>0){
   sim.dangerTime+=dt;
   sim.pressure=Math.min(sim.pressure,94+sim.dangerTime/18);
   if(sim.forced&&sim.dangerTime>=17){triggerExplosion(true);return}
   if(sim.dangerTime>=18&&sim.pressure>=95){triggerExplosion(false);return}
  }else{sim.dangerTime=0;sim.forced=false}
  if(sim.progress>=100&&(!rigInfo.route.length&&!handOutlet()&&!sim.ruined)){
   sim.progress=100;
   if(!sim.blocked){simLog('Нет соединения с модулем «'+rec.out+'». Подведите трубу или перестройте выход.');sim.blocked=true}
  }else if(sim.progress>=100){
   sim.blocked=false;
   sim.progress=0;
   if(sim.ruined){
    sim.ruinedCount++;
    sim.batchId=Math.floor(0x1000+Math.random()*0xEFFF).toString(16).toUpperCase();
    sim.stirs=[false,false,false];sim.stirHits=0;
    simLog('Партия #'+sim.batchId+' свернулась → получено «Жужево» (брак ×1).');
   }else{
    const yieldCount=portionYield();
    if(handOutlet()){sim.handRemaining=yieldCount;}
    else {sim.waitingUnits+=yieldCount;sim.waitingForm=sim.recipe;flushPaidReceivers();}
    sim.batchId=Math.floor(0x1000+Math.random()*0xEFFF).toString(16).toUpperCase();
    sim.stirs=[false,false,false];sim.stirHits=0;
    simLog('Партия #'+sim.batchId+' готова → '+rec.out+' (+'+yieldCount+' ед., чистота +'+Math.round(rigInfo.purity*100)+'%).');
   }
  }
 }
 if(sim.stirAnim>0)sim.stirAnim=Math.max(0,sim.stirAnim-dt*1.9);
 if(sim.commissionAnim>0)sim.commissionAnim=Math.max(0,sim.commissionAnim-dt*1.4);

 if(sim.pressAnim>0)sim.pressAnim=Math.max(0,sim.pressAnim-dt*3.0);

 const boil=sim.waterLevel>0?clamp((sim.temp-55)/70,0,1.5):0;
 const brewHex=liveBrewHex(rec,sim.progress,sim.pressure);
 const steamHex=liveSteamHex(rec,sim.progress,sim.pressure);

 // 1. Dynamic Liquid Color & Pixel UV Scroll + Boiling Foam/Bubbles + Dissolving Ingredient Chunks
 if(simRefs.liquidMat){
  simRefs.liquidMat.color.setHex(brewHex);
  if(pxTex.liquid){
   pxTex.liquid.offset.x=(time*0.00018*(0.6+boil))%1;
   pxTex.liquid.offset.y=(time*0.00011*(0.6+boil))%1;
  }
 }
 for(const m of simRefs.liquidMeshes){
  m.visible=sim.waterLevel>0;
  const baseY=(rigInfo.vats[0]?.y||2)+0.448;
  m.position.y=baseY+Math.sin(time*0.005*(1+boil))*0.012;
 }
 for(const fm of simRefs.foamCubes){
  fm.visible=sim.waterLevel>0;
  const ph=fm.userData.ph;
  fm.position.y=fm.userData.base.y+Math.sin(time*0.006*(1+boil)+ph)*0.014;
  fm.scale.setScalar(0.65+0.35*Math.sin(time*0.005+ph));
 }
 for(const b of simRefs.bubbles){
  b.visible=sim.waterLevel>0;
  const u=((time*.00085*(.55+boil))+b.userData.ph)%1;
  b.position.copy(b.userData.base).add(V(Math.sin(u*6+b.userData.ph)*.18,u*.34,Math.cos(u*5+b.userData.ph)*.18));
  b.scale.setScalar(Math.max(.01,(1-u*.7)*(.35+boil*.65)));
  b.material.color.setHex(lerpColorHex(brewHex,0xffffff,0.62));
 }
 const dissolve=clamp(1-sim.progress/108,0.18,1);
 for(const ing of simRefs.morsels){
  ing.visible=sim.waterLevel>0;
  const a=ing.userData.ang+time*0.0018*(0.8+boil+sim.stirAnim*3);
  const r=ing.userData.rad*dissolve;
  ing.position.set(ing.userData.center.x+Math.cos(a)*r,ing.userData.center.y+Math.sin(time*0.007+a)*0.012,ing.userData.center.z+Math.sin(a)*r);
  ing.rotation.y=-a;ing.scale.setScalar(dissolve);
 }

 // 2. Mechanical Auto-Stirrer OR Manual Wooden Ladle Sweep + Commissioning Weld Flash
 if(simRefs.agitator){
  const spd=0.0018*(0.6+boil)+sim.stirAnim*0.012;
  simRefs.agitator.rotation.y=(simRefs.agitator.rotation.y+spd*16)%(Math.PI*2);
  simRefs.agitator.position.y=(rigInfo.vats[0]?.y||2)+0.42-Math.sin(sim.stirAnim*Math.PI)*0.09;
 }
 if(simRefs.cogwheel){
  if(sim.running&&sim.fuel>0&&sim.temp>=30&&sim.waterLevel>0)simRefs.cogwheel.rotation.y-=dt*(.6+boil+sim.stirAnim*4.5);
 }
 if(simRefs.manualLadle){
  simRefs.manualLadle.visible=sim.waterLevel>0&&sim.stirAnim>0.03;
  if(simRefs.manualLadle.visible){
   simRefs.manualLadle.rotation.y=(1-sim.stirAnim)*Math.PI*4;
  }
 }
 for(const sp of simRefs.commissionSparks){
  sp.material.opacity=sim.commissionAnim*0.95;
 }

 // 3. Golden Beveled Stir-Timing Rim Indicator
 const inWin=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
 const ringAlpha=inWin?0.55+0.38*Math.sin(time*0.014):0;
 for(const seg of simRefs.stirRing){
  seg.material.opacity=ringAlpha;
  seg.material.color.setHex(sim.stirHits>=2?0x66ffcb:0xffd858);
 }

 // 4. Voxel Barometer Needle + High-Pressure Tremor + Valve Handwheel Spin
 if(simRefs.needle){
  setWorkshopDial(simRefs.needle.material.map,sim.pressure);
 }
 const dangerP=sim.pressure>80?0.5+0.5*Math.sin(time*0.02):0;
 for(const w of simRefs.gaugeWarn)w.material.opacity=dangerP;
 if(simRefs.valveWheel){
  const j=worker.body?.job; if(j?.type==='valve'&&Number.isFinite(j.angle))simRefs.valveWheel.rotation.z=j.angle;else simRefs.valveWheel.rotation.z+=(sim.valveOpen*Math.PI-simRefs.valveWheel.rotation.z)*(1-Math.exp(-dt*9));
 }

 // The colour and fill are visible only through the inspection glass.
 for(const col of simRefs.sightCols){
  const fill=clamp(sim.waterLevel/3,0,1);col.visible=fill>0;
  col.scale.y=fill;col.position.y=col.userData.baseY+fill*0.37;
  col.material.color.setHex(brewHex);
 }

 // 6. Live Vanilla Block Thermal Animation (heaters & hot copper warm-tint + hearth embers + scrubber bubbles!)
 const heatPulse=clamp((sim.temp-35)/130,0,1);
 const flicker=0.88+0.12*Math.sin(time*0.011);
 for(const h of rigInfo.heaters){
  const m=objects.get(at(h));
  if(m&&m.userData.base){
   const boost=(0.72+heatPulse*0.52*flicker)*(.45+.55*worker.charge);
   const tint=h.t.includes('soul')?new T.Color(0x98f2ff):new T.Color(0xffcaa0);
   m.material.color.copy(m.userData.base).lerp(tint,heatPulse*0.28).multiplyScalar(boost);
  }
 }
 for(const em of simRefs.hearthEmbers){
  const u=((time*0.0012*(0.6+heatPulse))+em.userData.ph)%1;
  em.position.set(em.userData.base.x+Math.sin(u*8+em.userData.ph)*0.22,em.userData.base.y+u*0.55,em.userData.base.z);
  em.scale.setScalar(heatPulse>0.12?(1-u*0.75):0.001);
 }
 for(const sb of simRefs.scrubBubbles){
  const u=((time*0.0014)+sb.userData.ph)%1;
  sb.position.set(sb.userData.base.x+Math.sin(u*6+sb.userData.ph)*0.22,sb.userData.base.y+u*0.30,sb.userData.base.z+Math.cos(u*5+sb.userData.ph)*0.22);
  sb.scale.setScalar(boil>0.15?(1-u*0.6):0.001);
 }

 // 7. Dynamic Color-Shifting Steam Jets, Vanilla Chimney Smoke & Ceiling Vapor Clouds
 for(const obj of fx.children){
  if(obj.userData?.smoke&&obj.material?.color)obj.material.color.setHex(steamHex);
  if(obj.userData?.glow&&obj.material)obj.material.opacity=0.22+heatPulse*0.36*flicker;
 }
 const jetStr=clamp(sim.valveOpen*Math.min(1.35,sim.pressure/30+boil*.36)+rm.smokeOut*(sim.temp>65?.82:0)+sim.pressure/135,0,1.45);
 for(const s of simRefs.steamJets){
  const u=((time/(1750-jetStr*520))+s.userData.i/6)%1;
  s.position.copy(s.userData.base).add(V(Math.sin(u*5+s.userData.i)*.22,u*(1.25+jetStr*1.85),u*.18));
  s.scale.setScalar(.42+u*(.78+jetStr*.58));
  s.material.color.setHex(steamHex);
  s.material.opacity=clamp(jetStr*.46*Math.sin(u*Math.PI),0,.74);
 }
 const emitter=rigInfo.vats[0];const localAir=emitter?airAt(emitter.x,emitter.y,emitter.z):0;const cloudAlpha=Math.max(localAir*.78,clamp(sim.roomSteam/100,0,1)*.52);
 for(const c of simRefs.roomClouds){
  c.position.copy(c.userData.base).add(V(Math.sin(time*.0008+c.userData.i)*.45,Math.sin(time*.0011+c.userData.i)*.15,0));
  c.material.color.setHex(steamHex);
  c.material.opacity=cloudAlpha*.36;
 }
 for(const st of simRefs.stains){
  const layer=(sim.filmByFace.get(st.userData.faceKey)||0)/100;st.material.opacity=clamp(layer,0,1)*.88;
 }

 // 8. Voxel Output Module Animations
 simRefs.outputs.barrelDrips.forEach((dr,i)=>{
  const active=sim.barrelFill>0||boil>0.25;
  const u=((time*0.0014)+i/3)%1;
  dr.position.set(dr.userData.base.x,dr.userData.base.y-u*0.42,dr.userData.base.z);
  dr.material.color.setHex(brewHex);
  dr.scale.setScalar(active?(1-u*0.45):0.001);
 });
 simRefs.outputs.barrelGlow.forEach((pip,i)=>{
  pip.material.opacity=sim.barrelFill>0&&i<sim.barrelAge?0.85+0.15*Math.sin(time*0.008+i):0;
 });
 simRefs.outputs.tray.forEach((cr,i)=>{
  const active=sim.trayCrystals>i;
  const target=active?(0.78+0.16*Math.sin(time*0.004+i)):0.001;
  cr.scale.setScalar(target);
 });
 const cureT=clamp(sim.progress/100,0,1);
 simRefs.outputs.rack.forEach((hb,i)=>{
  hb.scale.setScalar(sim.rackHerbs>i?1:0.001);
  hb.rotation.z=Math.sin(time*0.0028+i*1.3)*0.11;
  hb.children.forEach((ch,ci)=>{if(ci>0&&ch.material?.color)ch.material.color.setHex(lerpColorHex(0x69b842,0xc88a34,cureT))});
 });
 if(simRefs.outputs.ram){
  const baseY=(rigInfo.presses[0]?.y||1)+0.50;
  const drop=Math.sin(sim.pressAnim*Math.PI)*0.34;
  simRefs.outputs.ram.position.y=baseY+8.5/16-drop;
 }
 simRefs.outputs.pressLamps.forEach((lp,i)=>{
  const lit=i<sim.pressStage;
  lp.material.color.setHex(lit?0x58ffbe:(sim.trayCrystals>0?0xffb84d:0x5a4434));
 });
 simRefs.outputs.pressPills.forEach((pl,i)=>{
  pl.material.color.setHex(brewHex);
  pl.scale.y=sim.pressStage>0?Math.max(0.45,1-sim.pressStage*0.18):1;
  pl.visible=(sim.trayCrystals>0||sim.pressStage>0||sim.recipe===3);
 });

 // 9. Explosion Debris & Haze Vignette
 if(sim.exploded){
  sim.explodeT+=dt;
  for(const d of simRefs.debris){
   const t=Math.min(1.6,sim.explodeT);
   d.position.copy(d.userData.origin).addScaledVector(d.userData.dir,t*2.4);
   d.position.y-=2.4*t*t;d.rotation.x=t*4;d.rotation.y=t*3;
  }
 }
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
 const rec=RECIPES[sim.recipe];
 const brewHex=liveBrewHex(rec,sim.progress,sim.pressure);
 $('#mTemp').textContent=Math.round(sim.temp)+'°C';
 $('#bTemp').style.width=clamp(sim.temp/1.8,0,100)+'%';
 $('#bTemp').style.background=sim.temp>135?'#ff624a':sim.temp>85?'#f7a53b':'#5ec9ff';
 $('#mPres').textContent=Math.round(sim.pressure)+'%';
 const control=$('#quickValve');
 if(control){
  control.classList.toggle('venting',!!sim.valveOpen);
  control.classList.toggle('alarm',sim.dangerTime>0);
  control.textContent=(sim.valveOpen?'Закрыть':'Открыть')+' клапан · '+Math.round(sim.pressure)+'%'+(sim.dangerTime>0?' · '+Math.max(0,Math.ceil(18-sim.dangerTime))+' с':'');
 }
 $('#bPres').style.width=clamp(sim.pressure,0,100)+'%';
 $('#bPres').style.background=sim.pressure>82?'#ff5247':sim.pressure>60?'#ffb84d':'#b0f46c';
 $('#mProg').textContent=Math.round(sim.progress)+'%';
 $('#bProg').style.width=clamp(sim.progress,0,100)+'%';
 $('#bProg').style.background='#'+brewHex.toString(16).padStart(6,'0');
 $('#mSteam').textContent=Math.round(sim.roomSteam)+'% · налёт '+Math.round(sim.residue)+'%';

 $('#bSteam').style.width=clamp(sim.roomSteam,0,100)+'%';
 if(rigInfo.vats[0]){const v=rigInfo.vats[0],n=airAt(v.x,v.y,v.z);$('#mSteam').textContent+=' · воздух '+Math.round(n*100)+'% · рост '+Math.round(airCrop(n)*100)+'%';}
 $('#bSteam').style.background='#'+liveSteamHex(rec,sim.progress,sim.pressure).toString(16).padStart(6,'0');
 const inWin=[25,50,75].some((p,i)=>!sim.stirs[i]&&Math.abs(sim.progress-p)<=11);
 const stirBtn=$('#actStir');
 if(stirBtn){stirBtn.classList.toggle('go',inWin);stirBtn.textContent=inWin?'Помешать сейчас! ('+sim.stirHits+'/3)':'Помешать ('+sim.stirHits+'/3)'}
 $$('.bar .mark').forEach((m,i)=>m.classList.toggle('done',!!sim.stirs[i]));
}

function simPanel(){
 rigInfo=analyzeRig();
 const rec=RECIPES[sim.recipe],rm=ROOMS[sim.room];
 const useAuto=sim.autoMixer||rigInfo.hasWorldAutoMixer;
 $('#editHint').textContent=sim.exploded?'Установка взорвана · нажмите на модель или «Восстановить цех»':(!sim.commissioned?'Разобрано · Shift + ПКМ железным слитком по котлу':'Нажмите на котёл, топку или приёмник. Вентиль сбрасывает давление.');
 const statusTag=!rigInfo.assembled?'<span class="simTag warn">НЕТ СВЯЗИ</span>':sim.exploded?'<span class="simTag bad">ВЗРЫВ · '+(sim.heavy?5:1)+' ТНТ</span>':!sim.commissioned?'<span class="simTag">ОСТАНОВЛЕН</span>':sim.ruined?'<span class="simTag warn">БРАК</span>':sim.pressure>=82?'<span class="simTag bad">ПЕРЕГРЕВ!</span>':sim.roomSteam>=60?'<span class="simTag warn">УГАР В КОМНАТЕ</span>':'<span class="simTag ok">ЗАВОД · #'+sim.batchId+'</span>';
 const collectLbl=sim.recipe===0?(sim.barrelAge<3?'Выдержать бочку ('+'I'.repeat(Math.max(1,sim.barrelAge))+')':'Разлить дистиллят III'):sim.recipe===1?'Собрать кристаллы ('+sim.trayCrystals+')':sim.recipe===2?'Скрутить смесь ('+sim.rackHerbs+')':'Ударить прессом ('+sim.pressStage+'/3)';

 panel.innerHTML=
 '<div class="simCard"><h3><span>Конфигурация завода</span>'+statusTag+'</h3>'+
 '<div class="simSpec">'+
 '<span>Котлы с водой<b>'+rigInfo.wetCapacity+' / '+rigInfo.vats.length+'</b></span>'+
 '<span>Трубы<b>'+rigInfo.pipes.length+' / 64</b></span>'+
 '<span>Охлажд. / Чистота<b>+'+Math.round(rigInfo.cooling*100)+'% / +'+Math.round(rigInfo.purity*100)+'%</b></span>'+
 '<span>Топливо / Мешалка<b>-'+Math.round(rigInfo.fuelSave*100)+'% · '+(useAuto?'Авто':'Ручная')+'</b></span>'+
 '</div>'+
 (sim.commissioned&&rigInfo.assembled&&!sim.exploded?'<button id="quickValve">Клапан</button>':'')+
  '<div class="routeInfo">'+(rigInfo.limit?escaped(rigInfo.limit)+' · ':'')+(rigInfo.loose?'Отключено котлов — '+rigInfo.loose+' · ':'')+(handOutlet()?'Ручной розлив в пустую бутылку'+(sim.handRemaining?' · в чане осталось '+sim.handRemaining:''):rigInfo.route.length?'До модуля «'+rec.out+'» — '+(rigInfo.route.length-1)+' бл.':'Подключите модуль «'+rec.out+'»')+'</div>'+
 '<div class="simRow"><button id="actCommission" class="'+(sim.commissioned?'':'go')+'">'+(sim.commissioned?'Разобрать':'Собрать')+'</button><button id="actAuto">'+(useAuto?'Автомешалка':'Ручная мешалка')+'</button></div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Медный голем</span><span class="simTag">'+(worker.rust>=1?'Ремонт':worker.enabled?'У станка':'Свободен')+'</span></h3>'+
 '<p class="muted">Shift + ПКМ железным слитком по котлу собирает и разбирает завод. Сначала заберите готовый продукт. Железом: голем → котёл → сундук подачи → сундук выхода → голем. Ножницами отвяжите.</p>'+
 '<p id="guideWorkTask" class="muted">В ожидании</p>'+contractControls()+
 '<p class="muted">Сундук в 1–3 блоках по прямой от котла. Положите топливо, ингредиенты и тару. Вытяжка замедляет коррозию.</p>'+
 '<p id="opGauge"></p><p class="muted">'+burner()[0]+' · ×'+burner()[1]+' · '+burner()[3]+'. Открытый огонь быстрее костра, но сильнее повышает давление. Остывшая магма превращается в незерак.</p></div>'+
 '<div class="simCard"><details><summary style="cursor:pointer">Справочник рецептов · 11</summary>'+
 catalog93.map(r=>'<details style="margin-top:10px"><summary style="cursor:pointer;color:#fbc981">'+escaped(r[0])+'</summary><p class="muted">'+escaped(r[1])+'</p><p>'+escaped(r[2])+'</p><p class="muted">'+escaped(r[3])+'</p></details>').join('')+
 '<p class="muted">Жужево получается при ошибке в составе или нагреве. Цвет и голос меняются 3–5 раз за 12–20 с. Слиток меди добавляйте после остальных ингредиентов.</p></details></div>'+
 '<div class="simCard"><h3><span>Продукт и модуль выдачи</span><span class="simTag">Готово: '+sim.produced+(sim.ruinedCount?' · Жужево: '+sim.ruinedCount:'')+'</span></h3>'+
  '<label style="display:grid;gap:4px;margin:6px 0 10px">Игровой рецепт<select id="simProduct" aria-label="Игровой рецепт">'+catalog93.map((r,i)=>'<option value="'+i+'"'+(i===sim.product?' selected':'')+'>'+escaped(r[0])+'</option>').join('')+'</select></label>'+
 '<p class="muted" id="recipeQuote">'+(recipeProfile().soul?'Огонь душ':'Обычный жар')+' · базовая длительность '+recipeProfile().seconds+' с · выход '+recipeProfile().yield+' шт. за оплаченную порцию. '+(rigInfo.hasSoul!==recipeProfile().soul?'Этот источник жара не подходит.':'Жар подходит.')+(sim.waitingUnits?' В чане ждёт выдачи: '+sim.waitingUnits+'.':'')+'</p>'+
 '<div class="simGrid">'+RECIPES.map((r,i)=>i===2&&!HERB_LINES_ENABLED?'':'<button data-rec="'+i+'" class="'+(i===sim.recipe?'sel':'')+'">'+r.name+'</button>').join('')+'</div>'+
 '<p class="muted" style="margin-top:8px">'+rec.desc+'</p></div>'+

 '<div class="simCard"><h3><span>Параметры варки</span><span class="simTag">Вода: '+sim.waterLevel+'/3 · ×'+sim.portions+'/'+sim.maxPortions+'</span></h3>'+
 '<div class="simMeters">'+
 '<div class="meterRow"><div class="between"><span>Температура и топливо</span><b id="mTemp">'+Math.round(sim.temp)+'°C</b></div><div class="bar"><i id="bTemp"></i></div></div>'+
 '<div class="meterRow"><div class="between"><span>Давление в котле</span><b id="mPres">'+Math.round(sim.pressure)+'%</b></div><div class="bar"><i id="bPres"></i></div></div>'+
 '<div class="meterRow"><div class="between"><span>Готовность (цвет воды и пара)</span><b id="mProg">'+Math.round(sim.progress)+'%</b></div><div class="bar"><i id="bProg"></i><span class="mark" style="left:25%"></span><span class="mark" style="left:50%"></span><span class="mark" style="left:75%"></span></div></div>'+
 '<div class="meterRow"><div class="between"><span>Пар в помещении и улики</span><b id="mSteam">'+Math.round(sim.roomSteam)+'%</b></div><div class="bar"><i id="bSteam"></i></div></div>'+
 '</div>'+
 '<div class="simRow"><button id="actStoke" class="warnBtn">'+icon('flame')+'Топливо</button><button id="actValve">'+icon('wind')+'Клапан</button></div>'+
 '<div class="simRow"><button id="actDrain">'+(sim.waterLevel>0?'Слить воду (ведро)':'Залить воду (3/3)')+'</button><button id="actRuin">'+(sim.ruined?'Исправить брак':'Тест: Жужево')+'</button></div>'+
 '<div class="simRow"><button id="actPortion">'+icon('plus')+'Порция</button><button id="actStir">Помешать ('+sim.stirHits+'/3)</button></div>'+
 '<div class="simRow"><button id="actCollect" class="go">'+collectLbl+'</button></div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Вентиляция, рейды и оптимизация</span></h3>'+
 '<div class="simGrid">'+ROOMS.map((r,i)=>'<button data-rm="'+i+'" class="'+(i===sim.room?'sel':'')+'">'+r.name+'</button>').join('')+'</div>'+
 '<p class="muted" style="margin-top:8px">'+rm.note+' В игровом мире: поле по 4 блока, темп голема не ниже 55%, замедляются только случайные тики роста. Кисть очищает грань; топор очищает голема.'+'</p>'+
 '<div class="simRow"><button id="actSample">'+icon('shield-alert')+'Проба (улика)</button><button id="actWash">Смыть следы губкой</button><button id="actSurface">Кисть: очистить грань</button></div>'+
 '<div class="simRow">'+(sim.exploded?'<button id="actRepair" class="go">Восстановить цех</button>':'<button id="actOverstoke" class="boomBtn">'+icon('zap')+'Тест перегрева (5 TNT)</button>')+'</div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Журнал цеха</span></h3><div class="simLog">'+(sim.log.length?sim.log.map(l=>'<div>'+escaped(l)+'</div>').join(''):'<div>Подкиньте топливо, следите за давлением и помешивайте в золотых окнах.</div>')+'</div></div>';

 $('#simProduct').onchange=e=>{if(sim.progress>0||sim.handRemaining>0||sim.waitingUnits>0||sim.barrelFill>0||sim.trayCrystals>0||sim.rackHerbs>0||sim.pressStage>0){e.target.value=String(sim.product);return notify('Сначала завершите и заберите текущий замес.')}sim.product=+e.target.value;sim.recipe=finalExit();simPanel()};
 $$('[data-rec]').forEach(b=>b.onclick=()=>{if(Number(b.dataset.rec)!==finalExit())return notify('У этого продукта свой способ приготовления: '+['розлив во флакон','выпариватель','','выпариватель → пресс'][finalExit()]);if(sim.waitingUnits>0||sim.handRemaining>0||sim.barrelFill>0||sim.trayCrystals>0||sim.rackHerbs>0||sim.pressStage>0)return notify('Сначала заберите готовые предметы из текущего модуля.');sim.recipe=+b.dataset.rec;simRebuild();simPanel()});
 $$('[data-rm]').forEach(b=>b.onclick=()=>{sim.room=+b.dataset.rm;simPanel()});
 action('operatorAssign',()=>{const a=rigInfo.vats[0],find=id=>blocks.find(b=>at(b)===document.querySelector(id)?.value);if(!appoint(a,find('#opInput'),find('#opOut')))return notify('Выбери два допустимых сундука.');simPanel();});action('operator',()=>{worker.enabled=false;worker.assignment=null;worker.body=null;worker.brush=null;simRebuild();simPanel()});action('opExample',chooseExamples);
 const brush=document.querySelector('#opBrush');if(brush){brush.onpointerdown=e=>{brush.setPointerCapture?.(e.pointerId);startBrush()};brush.onpointerup=brush.onpointercancel=()=>{brushClock(performance.now());worker.brush=null};brush.onkeydown=e=>{if(e.key===' '||e.key==='Enter'){e.preventDefault();startBrush()}};brush.onkeyup=()=>{brushClock(performance.now());worker.brush=null};}action('opAxe',()=>{if(worker.soot>0)return notify('Сначала полностью очисти голема от копоти.');worker.rust=Math.max(0,worker.rust-.34);simPanel()});
 action('actSurface',brushFace);action('service',()=>{worker.wax=1;simRebuild();simPanel()});
 action('actCommission' ,()=>simAction('commission'));
 action('actAuto',()=>simAction('toggleAuto'));
 action('actDrain',()=>simAction('drain'));
 action('actRuin',()=>simAction('ruin'));
 action('actStoke',()=>simAction('stoke'));
 action('quickValve',()=>simAction('valve'));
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
 cursor=0;learnMode=false;clearLearnOverlay();applyTripPreview(-1);editing=false;setSimMode(true);spin=false;step=0;layer=99;spread=false;
 if(!sim.log.length&&analyzeRig().assembled)simLog('Установка запущена · '+presets[kind]+' (котлов: '+analyzeRig().vats.length+').');
 update();window.scrollTo(0,0);
});
action('stitchBtn',()=>{simStitch=!simStitch;$('#stitchBtn').classList.toggle('on',simStitch);simRebuild();needsDraw=true});

/* ===== R105 Interactive Academy («Обучение»): Casings, Modularity, Golem & 12 Trip Previews ===== */
let learnMode=false,learnChapter=0,learnLayerFilter='all',tripIdx=-1;
const learnGroup=new T.Group();scene.add(learnGroup);

const TRIP_PROFILES=[
 {name:'Фета',filter:'saturate(1.9) contrast(1.22) hue-rotate(18deg)',voice:'Гелий (+высокий тон)',fx:'Неоновый туннель + гиперразгон и прыжки (18 с)'},
 {name:'Кола',filter:'sepia(0.28) saturate(1.45) brightness(1.08)',voice:'Пузырьки (амплитудная модуляция)',fx:'Шипучка + икота-подскоки (18 с)'},
 {name:'Гирион',filter:'hue-rotate(165deg) saturate(1.4) contrast(1.08)',voice:'Подводный фильтр (low-pass)',fx:'Желейная гравитация + резиновый рост (20 с)'},
 {name:'СБП',filter:'saturate(1.55) brightness(1.12) contrast(1.06)',voice:'Мягкий тёплый фильтр',fx:'Эйфория: регенерация I (6 с) + спешка I (20 с)'},
 {name:'СОС',filter:'contrast(1.3) brightness(0.95) saturate(1.1)',voice:'Глубокий бас (pitch -7)',fx:'Титановый гигант: рост ×2 (20 с)'},
 {name:'Друн',filter:'hue-rotate(-35deg) saturate(1.65) contrast(1.15)',voice:'Двойное эхо (реверберация)',fx:'Калейдоскоп пространства (20 с)'},
 {name:'Монолит',filter:'grayscale(0.68) contrast(1.38) brightness(0.96)',voice:'Каменный гул (band-pass)',fx:'Тяжёлая поступь + ударная вибрация (18 с)'},
 {name:'Нектар',filter:'sepia(0.35) saturate(1.75) brightness(1.10)',voice:'Бархатный хорус',fx:'Золотая дымка + мягкое покачивание (18 с)'},
 {name:'Туман',filter:'blur(1.1px) brightness(0.92) contrast(0.9)',voice:'Далёкий шёпот (delay)',fx:'Пелена с мягким размытием (16 с)'},
 {name:'Ртуть',filter:'hue-rotate(210deg) contrast(1.42) brightness(1.05)',voice:'Металлический фленджер',fx:'Хроматический сдвиг + звон (18 с)'},
 {name:'Пепел',filter:'sepia(0.55) grayscale(0.45) contrast(1.22)',voice:'Сухой треск (bitcrush)',fx:'Угольный фильтр + дрожь камеры (16 с)'},
 {name:'Жужево',filter:'hue-rotate(85deg) saturate(2.1) contrast(1.35)',voice:'Плавающий сбой (3–5 смен/15 с)',fx:'Брак рецепта/нагрева: случайный цвет и голос'}
];

function applyTripPreview(i){
 tripIdx=i;
 const c=$('#world'),badge=$('#canvasFxBadge');
 if(i<0||i>=TRIP_PROFILES.length){
  c.style.filter='';if(badge)badge.hidden=true;return;
 }
 const tp=TRIP_PROFILES[i];
 c.style.filter=tp.filter;
 if(badge){badge.hidden=false;badge.textContent='Превью эффекта: '+tp.name+' · '+tp.voice;}
}

function clearLearnOverlay(){
 while(learnGroup.children.length){const ch=learnGroup.children.pop();ch.geometry?.dispose?.();ch.material?.dispose?.();}
}

function highlightLearnBlocks(hl){fieldPage=-1;rebuild();
 clearLearnOverlay();
 learnLayerFilter=hl;
 if(hl==='all'||hl==='none')return;
 const addBox=(b,hex,op=0.45,scale=1.08)=>{
  const m=new T.Mesh(new T.BoxGeometry(scale,scale,scale),new T.MeshBasicMaterial({color:hex,transparent:true,opacity:op,depthWrite:false}));
  m.position.set(b.x,b.y,b.z);learnGroup.add(m);
 };
 const ri=analyzeRig(blocks);
 if(hl==='casings'){
  for(const b of blocks){
   if(b.t==='chiseled_copper')addBox(b,0xffcf58,0.52,1.12);
   else if(b.t.includes('glass'))addBox(b,0x5ce1ff,0.48,1.10);
   else if(/cut_copper|copper_block/.test(b.t))addBox(b,0x4ce07a,0.28,1.06);
  }
 }else if(hl==='pipes'){
  for(const b of blocks){
   if(b.t.includes('grate')||b.t.endsWith('wall'))addBox(b,0xe09f3e,0.34,1.05);
   else if(b.t==='lever')addBox(b,0xff5252,0.58,1.22);
   else if(/barrel|anvil|quartz_slab/.test(b.t))addBox(b,0x5ce1ff,0.42,1.10);
  }
 }else if(hl==='golem'){
  const v=ri.vats[0];
  const chests=blocks.filter(b=>b.t==='chest'||b.t==='copper_chest');
  const hatches=blocks.filter(b=>b.t==='chiseled_copper');
  if(v)addBox(v,0xffcf58,0.48,1.14);
  for(const c of chests)addBox(c,c.t==='copper_chest'?0x5ce1ff:0x4ce07a,0.52,1.16);
  for(const h of hatches)addBox(h,0xd980ff,0.40,1.10);
  if(v&&chests.length){
   const pts=[V(v.x,v.y+.7,v.z)];
   for(const c of chests){pts.push(V(c.x,c.y+.8,c.z));pts.push(V(v.x,v.y+.7,v.z));}
   const line=new T.Line(new T.BufferGeometry().setFromPoints(pts),new T.LineBasicMaterial({color:0x7bffb5}));
   learnGroup.add(line);
  }
 }else if(hl==='air'){
  for(const b of blocks){
   if(b.t==='water_cauldron'&&b.y<=1)addBox(b,0x3bc9ff,0.55,1.14);
   else if(/campfire|magma/.test(b.t))addBox(b,0xff7a28,0.44,1.10);
   else if(b.t.includes('lantern'))addBox(b,0xfff2a6,0.38,1.14);
  }
 }
 needsDraw=true;
}

function getAcademyChapters(){
 return [
  {t:'1. Сборка и нагрев',body:
   '<p><span class="badge">Shift + ПКМ</span> железным слитком по котлу <b>собирает</b> и <b>разбирает</b> завод (после забора готового продукта). Все детали возвращаются в обычные блоки.</p>'+
   '<ul><li><b>Котлы:</b> 1–25 связанных котлов в пределах 5×5 на одном уровне образуют единый чан и увеличивают число порций.</li>'+
   '<li><b>Костёр / незерак:</b> спокойный жар, медленный нагрев, низкое давление.</li>'+
   '<li><b>Огонь душ:</b> нужен для редких рецептов (пресс-таблетки).</li>'+
   '<li><b>Магма:</b> максимальный выход (+1 бонус при перемешивании), но требует заправки <b>ведрами лавы</b> и постепенно тухнет в незерак!</li></ul>'+
   '<div class="acadBtns"><button data-act="preset4">Показать «Модульный цех»</button><button data-act="hl-air">Подсветить нагрев и скруббер</button><button data-act="go-sim">Открыть в симуляции</button></div>'},
  {t:'2. Кожухи и приборы',body:
   '<p><b>Кожух</b> — не декор, а реальная проверенная оболочка, которая защищает узел и задаёт точку обслуживания (<code>ModuleCasings</code>):</p>'+
   '<ul><li><b>Компактный кожух:</b> блок металла/меди касается приёмника минимум с <b>3 граней</b>.</li>'+
   '<li><b>Полый кожух из шести стенок</b> полностью окружает станок (отступ 1–2 блока), содержит <b>резной медный люк</b> (<code>chiseled_copper</code>) и <b>смотровое стекло</b> — и не захватывает второй станок!</li>'+
   '<li><b>Манометр и компаратор:</b> рамка с часами на обшивке + <code>Shift + железо</code> закрепляет прибор; <code>Shift + компас</code> переключает режим: <b>давление / заполнение / готовность</b> (сигнал компаратора <code>0..15</code>).</li></ul>'+
   '<div class="acadBtns"><button data-act="hl-casings">Подсветить кожухи, люки и окна</button><button data-act="toggle-stitch">Сравнить: '+(simStitch?'только ваниль':'с кожухом')+'</button></div>'},
  {t:'3. Модульность, трубы и ветки',body:
   '<p>Завод собирается свободно, как конструктор. Трубы из медных решёток/блоков/стенок (до <b>64 секций</b> по граням) разводят продукт по независимым веткам:</p>'+
   '<ul><li><b>Аварийный клапан:</b> рычаг на корпусе котла — при сборке становится <b>вращающимся вентилем</b>, сбрасывает давление. При разборке возвращается рычаг.</li>'+
   '<li><b>Запорные краны веток:</b> рычаг прямо на трубе или повторитель перекрывает <b>только свою ветку</b>!</li>'+
   '<li><b>Выходные модули:</b> бочка (выдержка I→III), кварцевый лоток (кристаллы), наковальня-пресс (3 удара).</li>'+
   '<li><b>Мешалки:</b> ручная (палка в золотых окнах <b>25 / 50 / 75%</b>) или автомешалка.</li></ul>'+
   '<div class="acadBtns"><button data-act="hl-pipes">Подсветить трубы, краны и модули</button><button data-act="hl-all">Сбросить подсветку</button></div>'},
  {t:'4. Медный голем (полный цикл)',body:
   '<p>Голем работает как настоящий оператор цеха — от загрузки угля/лавы до выгрузки готового продукта через люк кожуха:</p>'+
   '<ul><li><b>Привязка железом:</b> <code>голем → котёл → сундук подачи → сундук выхода → голем</code> (сундуки в <b>радиусе 6 блоков</b> с перепадом высоты до одного блока). Отвязка — <b>ножницами</b>.</li>'+
   '<li><b>Рабочий цикл:</b> дозаправка лавой/топливом → загрузка ингредиентов → помешивание → 3 удара прессом / розлив → укладка в сундук выхода.</li>'+
   '<li><b>Износ и уход:</b> сильный выхлоп даёт <b>копоть</b> и <b>ржавчину</b>. Вощение <b>сотами</b> замедляет износ; <b>кисть</b> чистит копоть с граней и голема; <b>топор</b> снимает окисление (при отсутствии копоти).</li></ul>'+
   '<div class="acadBtns"><button data-act="run-golem" class="hi">Запустить живого голема в 3D</button><button data-act="hl-golem">Показать маршрут и сундуки</button></div>'},
  {t:'5. Воздух, вытяжка, улики и взрывы',body:
   '<p>Пар и выхлоп напрямую влияют на безопасность и износ оборудования:</p>'+
   '<ul><li><b>Закрытый подвал:</b> пар копится на стенах, мутит экран и ускоряет коррозию голема.</li>'+
   '<li><b>Дымоход в небо:</b> воздух чистый внутри, но дым виден снаружи.</li>'+
   '<li><b>Водный скруббер:</b> труба уходит в котёл с водой — нет дыма снаружи и нет угара внутри!</li>'+
   '<li><b>Ангар ×20:</b> до 20 установок в комнате объединяются в один расчёт (~<b>0.02 мс/тик</b> на сервере).</li>'+
   '<li><b>Перегрев:</b> разрыв при перегреве даёт взрыв <b>4.0 / 7.8 TNT</b> с каскадом <b>8t</b>; губка и кисть убирают улики.</li></ul>'+
   '<div class="acadBtns"><button data-act="hl-air">Подсветить вытяжку и скруббер</button><button data-act="go-sim">Протестировать в симуляции</button></div>'},
  {t:'6. 11 рецептов и 12 эффектов трипа',body:
   '<p>Каждое изделие имеет свой <b>шейдерный визуал</b> и <b>фильтр VoiceChat</b>. Ошибка в нагреве или составе даёт <b>Жужево</b> (3–5 смен эффекта за 12–20 с). Нажми на любой профиль для безопасного превью на 3D-окне:</p>'+
   '<div class="tripGrid">'+TRIP_PROFILES.map((tp,i)=>'<button data-trip="'+i+'" class="'+(tripIdx===i?'sel':'')+'"><b>'+tp.name+'</b><br><span style="opacity:.78;font-size:11px">'+tp.voice+'</span></button>').join('')+'</div>'+
   (tripIdx>=0?'<div class="tripMeta"><b>'+TRIP_PROFILES[tripIdx].name+'</b><br>'+TRIP_PROFILES[tripIdx].fx+'<br><span class="muted">Звук: '+TRIP_PROFILES[tripIdx].voice+'</span></div>':'')+
   '<div class="acadBtns"><button data-act="trip-off">Сбросить превью эффекта</button><button data-act="open-book">Открыть полный справочник</button></div>'}
 ];
}

// Guided cutaway for the local Workshop. All coordinates come from the selected build.
const fieldLessons=[
 ['Котёл и топка','Заполни котлы водой. Объедини их гранями на одной высоте в пределах 5×5. Под котлом нужен рабочий нагреватель. Для магмы держи ведро лавы.'],
 ['Кожух и люк','Спрячь станок за медью. В компактной версии закрой минимум три грани, одну металлом. У полого корпуса закрой все шесть сторон, оставь стекло и люк из резной меди. Размер выбирай под узел, зазор от 1 до 2 блоков.'],
 ['Разводка и краны','Ветки соединяются по граням. Выбери приёмник и закрой кран. Если остался обходной путь, поток пойдёт по нему. Клапан на корпусе отдельно сбрасывает давление.'],
 ['Бочка, лоток и пресс','В бочке жидкость выдерживается до III ступени. С лотка соскреби кристаллы. Для таблеток нужны заготовка и три удара пресса. Выход зависит от рецепта.'],
 ['Вытяжка','Подними трубу над крышей или опусти её в котёл с водой. В закрытом цехе дым остаётся под потолком. Не путай дымоход со сбросом давления.'],
 ['Медный голем','Железным слитком выбери голема, котёл, сундук подачи и сундук выдачи. Заверши привязку на големе. Дай проход к люкам. Кисть снимает сажу, топор убирает окисление.']
];
let fieldPage=-1,fieldOutlet=0;
const closedBranches=new Set();
function fieldCircuit(parts,rig=analyzeRig(parts)){
 const outlets=[...rig.barrels,...rig.trays,...rig.presses];
 const valves=rig.levers.map(v=>({v,pipe:rig.pipes.find(p=>p.x===v.x&&p.z===v.z&&p.y===v.y-1)})).filter(e=>e.pipe);
 const shut=new Set(valves.filter(e=>closedBranches.has(at(e.v))).map(e=>at(e.pipe)));
 const skins=new Set(rig.shells.filter(s=>outlets.some(o=>o.t==='barrel'&&Math.max(Math.abs(o.x-s.x),Math.abs(o.y-s.y),Math.abs(o.z-s.z))<=1)));
 const link=new Map([...rig.vats,...rig.pipes,...rig.shells,...outlets].map(b=>[at(b),b]));
 const queue=[...rig.vats],via=new Map(queue.map(b=>[b,null]));
 for(let i=0;i<queue.length;i++){
  const b=queue[i];if(outlets.includes(b))continue;
  for(const d of Object.values(DIR)){
   const n=link.get(next(b,d));
   if(!n||shut.has(at(n))||via.has(n)||(skins.has(b)&&!skins.has(n)&&!outlets.includes(n)))continue;
   via.set(n,b);queue.push(n);
  }
 }
 const route=outlets.map(b=>{const out=[];if(via.has(b))for(let v=b;v;v=via.get(v))out.unshift(v);return out});
 return {rig,outlets,valves,route};
}
function fieldPaint(){
 clearLearnOverlay();
 for(const mesh of objects.values()){mesh.material.opacity=1;mesh.material.depthWrite=true;mesh.material.transparent=mesh.userData.block.t.includes('glass')}
 if(fieldPage<0||!learnMode){needsDraw=true;return}
 const {rig:r,outlets,valves,route}=fieldCircuit(blocks),path=route[fieldOutlet]||[];
 const points=[...r.vats,...r.heaters],stores=blocks.filter(isStore);
 const focusSet=new Set([points,[...r.shells,...outlets],[...r.pipes,...r.levers,...path],outlets,[...r.exhausts,...r.scrubbers,...r.pipes],stores.concat(r.vats,outlets)][fieldPage]);
 for(const mesh of objects.values()){
  const b=mesh.userData.block;
  if((b.y>0&&!focusSet.has(b))||(fieldPage===1&&b.z>=1&&r.shells.includes(b)&&b.t!=='chiseled_copper')){
   mesh.material.transparent=true;mesh.material.depthWrite=false;mesh.material.opacity=.13;
  }
 }
 function dot(loc,color,size){
  const m=new T.Mesh(new T.BoxGeometry(size,size,size),new T.MeshBasicMaterial({color,depthTest:false,transparent:true,opacity:.94}));
  m.position.copy(vec(loc));m.renderOrder=12;learnGroup.add(m);return m
 }
 if(fieldPage===2)for(const e of valves)dot(e.v,closedBranches.has(at(e.v))?0xff624d:0x8fffa9,.31);
 const trace=fieldPage===2?path:fieldPage===5&&stores.length>1&&r.vats.length?[stores[0],r.vats[0],outlets[0]||r.vats[0],stores[1]]:[];
 if(trace.length>1){
  const ps=trace.map(b=>vec(b).add(V(0,.15,0)));
  const line=new T.Line(new T.BufferGeometry().setFromPoints(ps),new T.LineBasicMaterial({color:0xfddb8d,transparent:true,opacity:.72,depthTest:false}));
  line.renderOrder=11;learnGroup.add(line);
  for(let i=0;i<3;i++)dot(trace[0],0xffefa4,.16).userData.flow={ps,i};
 }
 if(fieldPage===4)for(const b of r.exhausts.concat(r.scrubbers))dot(b,0xbce9ef,.3);
 if(fieldPage===1)for(const b of r.shells.filter(b=>b.t==='chiseled_copper'))dot(b,0xf9ac56,.23);
 needsDraw=true
}
function fieldAnimate(time){
 if(!learnMode||fieldPage<0||time-lastFrame<33)return;
 for(const mesh of learnGroup.children){
  const flow=mesh.userData.flow;if(!flow)continue;
  const n=flow.ps.length-1,progress=((time/3100+flow.i/3)%1)*n,j=Math.floor(progress);
  mesh.position.lerpVectors(flow.ps[j],flow.ps[j+1],progress-j);needsDraw=true
 }
}
function fieldCard(){
 const {rig:r,outlets,valves,route}=fieldCircuit(blocks),i=fieldPage;
 const names=b=>b.t==='barrel'?'Бочка':isTrayMaterial(b.t)?'Лоток':'Пресс';
 const count=[r.wetCapacity+' / 25 с водой',r.glasses.length+' окон',r.pipes.length+' / 64 труб',outlets.length+' приёмника',r.exhausts.length+' выходов',blocks.filter(isStore).length+' сундука'];
 return '<div class="simCard field105"><h3>Сборка в разрезе <span class="simTag">'+(i+1)+' / 6</span></h3>'+
 '<div class="fieldParts">'+fieldLessons.map(([name],j)=>'<button data-field="'+j+'" aria-pressed="'+(j===i)+'">'+(j+1)+' · '+name+'</button>').join('')+'</div>'+
 (i<0?'':('<h3>'+fieldLessons[i][0]+' <span class="simTag ok">'+count[i]+'</span></h3><p>'+fieldLessons[i][1]+'</p>'))+
 (i===2?'<div class="acadBtns">'+outlets.map((b,j)=>'<button data-out="'+j+'" class="'+(fieldOutlet===j?'hi':'')+'">'+names(b)+'</button>').join('')+'</div><div class="fieldParts">'+valves.map(({v},j)=>'<button data-gate="'+j+'">Кран '+(j+1)+' · '+(closedBranches.has(at(v))?'закрыт':'открыт')+'</button>').join('')+'</div><p role="status">'+(route[fieldOutlet]?.length?'Поток идёт · длина пути '+route[fieldOutlet].length+' бл.':'Путь перекрыт или отсутствует')+'</p>':'')+
 '<div class="acadBtns"><button data-field="'+((i+1)%6)+'" class="hi">Следующий узел →</button><button data-field="-1">Целиком</button>'+(i===5?'<button data-act="run-golem">Запустить голема</button>':'')+'</div></div>';
}
function fieldBind(){
 function refresh(){learnPanel();fieldPaint();panel.scrollTop=0}
 panel.querySelectorAll('[data-field]').forEach(b=>b.onclick=()=>{fieldPage=+b.dataset.field;spin=false;spread=false;layer=99;frame(true);yaw=[.56,.74,-.45,.38,-.55,.24][fieldPage]??.57;pitch=fieldPage===2?1.12:.52;rebuild();refresh()});
 panel.querySelectorAll('[data-out]').forEach(b=>b.onclick=()=>{fieldOutlet=+b.dataset.out;refresh()});
 panel.querySelectorAll('[data-gate]').forEach(b=>b.onclick=()=>{const v=fieldCircuit(blocks).valves[+b.dataset.gate].v,k=at(v);if(closedBranches.has(k))closedBranches.delete(k);else closedBranches.add(k);refresh()});
}

function learnPanel(){
 $('#editHint').textContent='Интерактивная академия R105 · нажмите на главу и подсветите узлы прямо на 3D-модели';
 panel.innerHTML=
  fieldCard()+'<div class="simCard"><h3><span>Обучение · Завод R105</span><span class="simTag ok">6 глав</span></h3>'+
  '<p class="muted">Полный разбор кожухов, модульных веток, клапанов, медного голема и 12 эффектов трипа с живой подсветкой на 3D-схеме.</p>'+
  '<div class="acadBtns"><button data-act="preset4" class="hi">Модульный цех</button><button data-act="hl-casings">Кожухи</button><button data-act="hl-pipes">Трубы/краны</button><button data-act="hl-golem">Голем</button><button data-act="hl-all">Сброс</button></div></div>'+
  '<section class="acadAcc" aria-label="Главы обучения">'+
  getAcademyChapters().map((ch,i)=>'<details'+(i===learnChapter?' open':'')+' data-chap="'+i+'"><summary>'+ch.t+'</summary><div class="acadBody">'+ch.body+'</div></details>').join('')+
  '</section>';
 foot.innerHTML=btn('learnToSim',icon('flask-conical')+'Запустить симуляцию','primary')+btn('learnToEdit',icon('pencil-ruler')+'В редактор','secondary');
 fieldBind();action('learnToSim',()=>{$('#sim').click()});
 action('learnToEdit',()=>mode(true));
 panel.querySelectorAll('details[data-chap]').forEach(d=>d.addEventListener('toggle',()=>{if(d.open)learnChapter=+d.dataset.chap}));
 panel.querySelectorAll('[data-trip]').forEach(b=>b.onclick=()=>{applyTripPreview(+b.dataset.trip);learnPanel()});
 panel.querySelectorAll('[data-act]').forEach(b=>b.onclick=()=>{
  const a=b.dataset.act;
  if(a==='preset4'){if(dirty||notes.some(Boolean))return loadPreset(4);blocks=buildPreset(4);kind=4;dirty=false;frame(true);rebuild();highlightLearnBlocks('casings');notify('Загружен «Модульный цех (кожухи + голем)»');}
  else if(a==='hl-casings')highlightLearnBlocks('casings');
  else if(a==='hl-pipes')highlightLearnBlocks('pipes');
  else if(a==='hl-golem')highlightLearnBlocks('golem');
  else if(a==='hl-air')highlightLearnBlocks('air');
  else if(a==='hl-all')highlightLearnBlocks('all');
  else if(a==='toggle-stitch'){simStitch=!simStitch;simRebuild();needsDraw=true;learnPanel();}
  else if(a==='trip-off'){applyTripPreview(-1);learnPanel();}
  else if(a==='open-book'){$('#readBook').click();}
  else if(a==='go-sim'){$('#sim').click();}
  else if(a==='run-golem'){
   clearLearnOverlay();learnMode=false;applyTripPreview(-1);editing=false;
   rigInfo=analyzeRig();
   const pair=rigInfo.vats.map(a=>[a,...chestChoices(a)]).find(list=>list.length>=3);
   if(!pair||!rigInfo.assembled){learnMode=true;update();return notify('Подключите котёл и два доступных сундука либо откройте модульный цех.')}
   setSimMode(true);appoint(...pair.slice(0,3));spin=false;step=0;layer=99;spread=false;
   sim.commissioned=true;sim.running=true;frame(true);update();
   notify('Медный голем запущен на «Модульном цехе»!');
  }
 });
}

action('learn',()=>{
 cursor=0;editing=false;setSimMode(false);learnMode=true;spin=false;step=0;layer=99;spread=false;
 if(kind!==4&&!dirty&&!notes.some(Boolean)){blocks=buildPreset(4);kind=4;dirty=false;frame(true);}
 fieldPage=0;closedBranches.clear();fieldOutlet=0;update();fieldPaint();window.scrollTo(0,0);
});

const _origSetSim=setSimMode;
setSimMode=function(v){if(v)clearLearnOverlay();return _origSetSim(v);};

if(!('closedBy' in HTMLDialogElement.prototype)){
 const outside=(e,dlg)=>{const r=dlg.getBoundingClientRect();return e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom};
 for(const dlg of document.querySelectorAll('dialog[closedby="any"]')){
  let pressed=false;
  dlg.addEventListener('pointerdown',e=>{pressed=outside(e,dlg)});
  dlg.addEventListener('pointerup',e=>{if(pressed&&outside(e,dlg))dlg.close()});
 }
}
