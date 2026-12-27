/* CopiMine R89 Live Vanilla-Multiblock Brewing Simulator — 100% Minecraft Voxel Pixel-Art Edition */
let simMode=false,simStitch=true;
const simFx=new T.Group();scene.add(simFx);

const RECIPES=[
 {id:'distill',name:'Дистиллят',out:'Бочка',color:0x4ce07a,mid:0x3f8f72,foam:0xc2ffd4,steam:0x9cf0b8,heatReq:'any',need:'barrel',desc:'Жидкость в бочку · выдержка I → III повышает чистоту.'},
 {id:'powder',name:'Кристалл-порошок',out:'Кварцевый лоток',color:0x5ce1ff,mid:0x4698ba,foam:0xdbf9ff,steam:0x9ceaff,heatReq:'high',need:'smooth_quartz_slab',desc:'Выпаривание на кварцевой плите · рост кристаллов.'},
 {id:'smoke',name:'Курительная смесь',out:'Сушилка',color:0xd8963e,mid:0x8e723d,foam:0xffe4b3,steam:0xebc47f,heatReq:'any',need:'spruce_planks',desc:'Окуривание на сушилке · скрутка без потери запаха.'},
 {id:'tablet',name:'Таблетки (Пресс)',out:'Наковальня',color:0xc96dff,mid:0x7653a8,foam:0xf2d1ff,steam:0xd7a8ff,heatReq:'soul',need:'anvil',desc:'Огонь душ или сильный жар · 3 удара прессом.'}
];
const ROOMS=[
 {id:'closed',name:'Закрытый подвал',vent:0.12,smokeOut:0,note:'Пар остаётся в комнате, оседает на стенах и мутит сознание.'},
 {id:'hole',name:'Дырка в крыше',vent:0.88,smokeOut:1,note:'Пар уходит в небо: безопасно внутри, но дым виден снаружи.'},
 {id:'scrubber',name:'Водный скруббер',vent:0.96,smokeOut:0,note:'Выхлоп идёт в котёл с водой: нет дыма снаружи и нет угара.'},
 {id:'hangar',name:'Ангар ×20',vent:0.65,smokeOut:0.3,note:'20 установок объединяются в 1 расчёт комнаты (~0.02 мс/тик на сервере, пар рендерится у клиента).'}
];

const sim={
 running:true,commissioned:true,commissionAnim:0,autoMixer:true,ruined:false,waterLevel:3,
 recipe:0,room:0,exploded:false,explodeT:0,
 fuel:65,temp:88,pressure:24,progress:32,portions:1,maxPortions:3,
 stirs:[false,false,false],stirHits:0,stirAnim:0,valveOpen:0,
 roomSteam:0,residue:0,batchId:'7A4F',
 barrelFill:1,barrelAge:1,trayCrystals:2,rackHerbs:2,pressStage:1,pressAnim:0,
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
function simActive(){return simMode&&!document.hidden}
function restoreVanillaColors(){
 for(const mesh of objects.values()){
  if(mesh.userData.base&&mesh.material?.color)mesh.material.color.copy(mesh.userData.base);
 }
}
function setSimMode(v){
 simMode=!!v;
 if(!simMode){
  clearSimFx();restoreVanillaColors();
  const h=$('#hazeOverlay');if(h){h.style.opacity='0';h.classList.remove('danger')}
 }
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
 const heaters=vats.map(v=>mapB.get(next(v,DIR.down))).filter(Boolean).filter(b=>heat(b.t));
 const hasSoul=heaters.some(h=>h.t==='soul_campfire');
 const casing=t=>/copper_block|cut_copper|chiseled_copper|iron_block|furnace|glass|blackstone/.test(t);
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
 const racks=blocks.filter(b=>b.t==='spruce_planks'&&!mapB.has(next(b,DIR.up)));
 const presses=blocks.filter(b=>b.t==='anvil'||b.t==='smithing_table');
 const glasses=blocks.filter(b=>b.t.includes('glass'));
 const chains=blocks.filter(b=>b.t.includes('chain'));
 const hasScrubber=scrubbers.length>0;
 const cooling=Math.min(0.45,pipes.length*0.012);
 const purity=Math.min(0.12,pipes.length*0.004);
 const fuelSave=Math.min(0.30,shells.length*0.017);
 const hasWorldAutoMixer=blocks.some(b=>/gold_block|diamond_block|netherite_block|heavy_core/.test(b.t))&&blocks.some(b=>/redstone_block|piston|observer|copper_bulb/.test(b.t));
 return {mapB,vats,scrubbers,heaters,hasSoul,shells,pipes,exhausts,levers,barrels,trays,racks,presses,glasses,chains,hasScrubber,cooling,purity,fuelSave,hasWorldAutoMixer};
}

let rigInfo=analyzeRig();
const simRefs={
 liquidMat:null,liquidMeshes:[],foamCubes:[],bubbles:[],morsels:[],
 agitator:null,cogwheel:null,manualLadle:null,commissionSparks:[],stirRing:[],
 gaugeGroup:null,needle:null,gaugeWarn:[],valveWheel:null,
 pipePulses:[],sightCols:[],hearthEmbers:[],scrubBubbles:[],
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
 simRefs.pipePulses=[];simRefs.sightCols=[];simRefs.hearthEmbers=[];simRefs.scrubBubbles=[];
 simRefs.steamJets=[];simRefs.roomClouds=[];simRefs.stains=[];simRefs.debris=[];
 simRefs.outputs={barrelDrips:[],barrelGlow:[],tray:[],rack:[],ram:null,pressLamps:[],pressPills:[]};
}

/* ---------- Helper: Build 100% Voxel Minecraft Barometer & Handwheel ---------- */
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
 // Crisp 16x16 pixel-art dial face on front (+Z)
 const dialMat=pxMat('dial',0xffffff,1);
 const dialMesh=new T.Mesh(voxGeo(8.5/16,8.5/16,0.4/16,0),dialMat);
 dialMesh.position.set(0,0,1.95/16);grp.add(dialMesh);
 // Chunky voxel pressure needle (pivots from lower-center hub)
 const pivot=new T.Group();pivot.position.set(0,-0.8/16,2.35/16);
 const needleMat=pxMat('valve',0xff4a3d,1);
 addVox(pivot,1.1/16,3.4/16,0.7/16,0,1.4/16,0,needleMat,0);
 addVox(pivot,0.9/16,1.1/16,0.7/16,0,-0.4/16,0,ironM,0);
 grp.add(pivot);
 // Center brass boss bolt
 addVox(grp,1.8/16,1.8/16,1.1/16,0,-0.8/16,2.35/16,ironM,0);
 // 2 subtle corner overheat warning pixels (glow red only at high pressure)
 for(const sx of [-3.8/16,3.8/16]){
  const w=addVox(grp,1.2/16,1.2/16,1/16,sx,3.8/16,1.7/16,pxMat(null,0xff3b26,0.0,true),0);
  simRefs.gaugeWarn.push(w);
 }
 parent.add(grp);
 simRefs.gaugeGroup=grp;simRefs.needle=pivot;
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

 // 1. Geometry-aware Industrial Pipe Sleeves & Snug Bolted Flanges (ZERO giant floating plates!)
 for(const p of rigInfo.pipes){
  const isOx=p.t.includes('oxidized');
  const mPipe=isOx?oxM:copM;
  const isWall=p.t.includes('wall');
  const isThin=/chain|rod|bars/.test(p.t);
  const isGrate=p.t.includes('grate');

  if(isWall){
   // Turn narrow deepslate_brick_wall into a snug 9x16x9 px riveted copper steam conduit with bolted end flanges!
   addVox(simFx,8.6/16,1.02,8.6/16,p.x,p.y,p.z,mPipe);
   addVox(simFx,10.6/16,2.2/16,10.6/16,p.x,p.y+0.39,p.z,ironM);
   addVox(simFx,10.6/16,2.2/16,10.6/16,p.x,p.y-0.39,p.z,ironM);
   // Cooling radiator fin collar in the middle
   addVox(simFx,11/16,1.4/16,11/16,p.x,p.y,p.z,brassM);
  }else if(isGrate){
   // Snug dark-iron bolted joint frames ONLY where pipe connects to adjacent pipe/shell/vat (barely 0.5px proud!)
   const upN=mapB.get(next(p,DIR.up)),dnN=mapB.get(next(p,DIR.down));
   const eN=mapB.get(next(p,DIR.east)),wN=mapB.get(next(p,DIR.west));
   const nN=mapB.get(next(p,DIR.north)),sN=mapB.get(next(p,DIR.south));
   const hasVert=upN||dnN,hasX=eN||wN,hasZ=nN||sN;
   // Compact riveted collar band oriented along flow direction (1.035 = super snug, NOT sticking out!)
   if(hasVert&&!hasX&&!hasZ){
    addVox(simFx,1.035,2.2/16,1.035,p.x,p.y+0.36,p.z,ironM);
    addVox(simFx,1.035,2.2/16,1.035,p.x,p.y-0.36,p.z,ironM);
   }else{
    // Riveted corner flange ring framing the grate duct
    addVox(simFx,1.035,2/16,1.035,p.x,p.y,p.z,isOx?oxM:ironM);
   }
  }else if(isThin){
   // Only add compact brass coupling collars at top/bottom of hanging chain/rod
   addVox(simFx,4/16,2/16,4/16,p.x,p.y+0.42,p.z,brassM);
  }
  // Animated glowing pressure/vapor bead pulsing inside the pipe duct
  if(isGrate||isWall){
   const pulse=addVox(simFx,4.5/16,4.5/16,4.5/16,p.x,p.y,p.z,pxMat(null,rec.color,0.0,true),0);
   pulse.userData={idx:simRefs.pipePulses.length,pos:V(p.x,p.y,p.z)};
   simRefs.pipePulses.push(pulse);
  }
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
  const tr=rigInfo.trays[0];
  if(simStitch){
   addVox(simFx,1.02,1.6/16,1.5/16,tr.x,tr.y+0.04,tr.z-0.46,copM);
   addVox(simFx,1.02,1.6/16,1.5/16,tr.x,tr.y+0.04,tr.z+0.46,copM);
   addVox(simFx,1.5/16,1.6/16,1.02,tr.x-0.46,tr.y+0.04,tr.z,copM);
   addVox(simFx,1.5/16,1.6/16,1.02,tr.x+0.46,tr.y+0.04,tr.z,copM);
  }
  const offsets=[[-0.24,-0.18],[0.22,-0.20],[0.0,0.02],[-0.20,0.22],[0.24,0.18]];
  for(let i=0;i<5;i++){
   const [ox,oz]=offsets[i];
   const cl=new T.Group();cl.position.set(tr.x+ox,tr.y+0.02,tr.z+oz);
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
 const pipeHang=!rackAnchor&&rigInfo.pipes.find(p=>p.y>=3&&!rigInfo.mapB.has(next(p,DIR.down))&&!rigInfo.mapB.has(key(p.x,p.y-2,p.z)));
 if(rackAnchor||pipeHang){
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
 clearSimFx();restoreVanillaColors();
 rigInfo=analyzeRig();
 sim.maxPortions=Math.max(1,Math.min(9,rigInfo.vats.length||1));
 if(sim.portions>sim.maxPortions)sim.portions=sim.maxPortions;
 if(!simMode||spread)return;
 if(!sim.commissioned)return; // Dormant vanilla decor mode: zero mod overlays until commissioned!
 ensurePxTextures();
 const rec=RECIPES[sim.recipe];

 if(!sim.exploded){
  buildMonolithicBoiler(rec);
  buildMonolithicPipingAndCasings(rec);

  // Mount Minecraft-style Voxel Barometer cleanly onto copper boiler block ABOVE the lever (never floating on lever stick!)
  if(rigInfo.levers.length||rigInfo.shells.length){
   const lv=rigInfo.levers[0];
   if(lv){
    // Valve wheel right over the lever block face
    buildVoxelValveWheel(simFx,lv.x,lv.y,lv.z-0.28);
    // Barometer bolted cleanly onto the copper block directly above the lever's backing block (lv.z - 1)
    const backAbove=rigInfo.mapB.get(key(lv.x,lv.y+1,lv.z-1));
    if(backAbove&&!rigInfo.mapB.has(key(lv.x,lv.y+1,lv.z))){
     buildVoxelBarometer(simFx,lv.x,lv.y+1,lv.z-0.46);
     // Short vertical copper manifold tube linking valve bonnet up to the barometer!
     addVox(simFx,2.4/16,12/16,2.4/16,lv.x,lv.y+0.52,lv.z-0.44,pxMat('copper',0xffffff,1));
    }else{
     buildVoxelBarometer(simFx,lv.x,lv.y+0.78,lv.z-0.26);
    }
   }else{
    const sh=rigInfo.shells[0];
    buildVoxelBarometer(simFx,sh.x,sh.y,sh.z+0.55);
   }
  }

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
  for(const c of rigInfo.shells.slice(0,8)){
   if(c.t.includes('glass')||c.t.includes('glowstone'))continue;
   const st=new T.Mesh(voxGeo(1.025,1.025,1.025,1),pxMat('soot',0xffffff,0.0));
   st.position.set(c.x,c.y,c.z);simFx.add(st);simRefs.stains.push(st);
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

function triggerExplosion(){
 sim.exploded=true;sim.explodeT=0;sim.pressure=100;sim.temp=180;sim.roomSteam=100;sim.residue=100;
 simLog('КРИТИЧЕСКИЙ ПЕРЕГРЕВ! Взрыв установки (эквивалент 5 TNT).');
 notify('Взрыв установки! Давление превысило предел (5 TNT).');
 simRebuild();simPanel();
}
function repairRig(){
 sim.exploded=false;sim.explodeT=0;sim.commissioned=true;sim.ruined=false;sim.waterLevel=3;
 sim.fuel=60;sim.temp=82;sim.pressure=18;sim.progress=15;
 sim.stirs=[false,false,false];sim.stirHits=0;sim.roomSteam=8;
 simLog('Цех восстановлен. Котлы заполнены водой.');
 simRebuild();simPanel();
}

function simAction(kindAct){
 if(sim.exploded&&kindAct!=='repair')return notify('Установка разрушена. Нажмите «Восстановить цех».');
 const rec=RECIPES[sim.recipe];
 if(kindAct==='commission'){
  sim.commissioned=!sim.commissioned;
  if(sim.commissioned){
   sim.commissionAnim=1;
   if(sim.waterLevel<=0)sim.waterLevel=3;
   simLog('⚙ Завод запущен (ПКМ медным слитком / Shift+ПКМ): сшивка и приборы активны!');
   notify('Завод введён в строй!');
  }else{
   simLog('Завод переведён в режим декора (0 нагрузки на сервер, только ванильные блоки).');
   notify('Режим обычного декора');
  }
  simRebuild();simPanel();return;
 }
 if(!sim.commissioned&&kindAct!=='repair')return notify('Сначала запустите завод (ПКМ медным слитком).');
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
   if(sim.barrelAge<3){sim.barrelAge++;simLog('Выдержка в бочке повышена до ступени '+'I'.repeat(sim.barrelAge)+'.');notify('Выдержка '+'I'.repeat(sim.barrelAge))}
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
 if(!simMode)return;
 const dt=sim.lastTime?Math.min(.08,(time-sim.lastTime)/1000):.016;
 sim.lastTime=time;
 if(!sim.commissioned)return;
 const rec=RECIPES[sim.recipe],rm=ROOMS[sim.room];
 const useAuto=sim.autoMixer||rigInfo.hasWorldAutoMixer;

 if(sim.running&&!sim.exploded&&sim.waterLevel>0){
  const heatBase=rigInfo.heaters.length?38+rigInfo.heaters.length*9:20;
  const fuelBurn=1.5*(1-rigInfo.fuelSave)*(useAuto?1.20:1.0);
  sim.fuel=Math.max(0,sim.fuel-dt*fuelBurn);
  const targetTemp=sim.fuel>2?heatBase+sim.fuel*.95:24;
  sim.temp+=(targetTemp-sim.temp)*dt*.7;
  const coolFactor=0.22+rigInfo.cooling*0.65;
  if(sim.temp>70){
   sim.pressure+=dt*(0.16*(sim.temp-68)-coolFactor*5.2);
   const speed=(3.8+(sim.temp-70)*.09)*(1+rigInfo.cooling*.30)*(useAuto?1.14:1.0);
   sim.progress+=dt*speed;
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
  if(sim.pressure>=100){triggerExplosion();return}
  if(sim.progress>=100){
   sim.progress=0;
   if(sim.ruined){
    sim.ruinedCount++;
    sim.batchId=Math.floor(0x1000+Math.random()*0xEFFF).toString(16).toUpperCase();
    sim.stirs=[false,false,false];sim.stirHits=0;
    simLog('Партия #'+sim.batchId+' свернулась → получено «Жужево» (брак ×1).');
   }else{
    const yieldCount=sim.portions*(sim.stirHits>=2?2:1);
    if(sim.recipe===0){sim.barrelFill=Math.min(18,sim.barrelFill+yieldCount);if(sim.barrelAge===0)sim.barrelAge=1}
    else if(sim.recipe===1){sim.trayCrystals=Math.min(18,sim.trayCrystals+yieldCount)}
    else if(sim.recipe===2){sim.rackHerbs=Math.min(18,sim.rackHerbs+yieldCount)}
    else{sim.trayCrystals=Math.min(18,sim.trayCrystals+yieldCount)}
    sim.batchId=Math.floor(0x1000+Math.random()*0xEFFF).toString(16).toUpperCase();
    sim.stirs=[false,false,false];sim.stirHits=0;
    simLog('Партия #'+sim.batchId+' готова → '+rec.out+' (+'+yieldCount+' ед., чистота +'+Math.round(rigInfo.purity*100)+'%).');
   }
  }
 }
 if(sim.stirAnim>0)sim.stirAnim=Math.max(0,sim.stirAnim-dt*1.9);
 if(sim.commissionAnim>0)sim.commissionAnim=Math.max(0,sim.commissionAnim-dt*1.4);
 if(sim.valveOpen>0)sim.valveOpen=Math.max(0,sim.valveOpen-dt*1.3);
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
  simRefs.cogwheel.rotation.y-=0.025*(0.6+boil+sim.stirAnim*4.5);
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
  const jitter=sim.pressure>65?Math.sin(time*0.05)*(sim.pressure-65)/260:0;
  simRefs.needle.rotation.z=clamp(1.18-(sim.pressure/100)*2.36+jitter,-1.24,1.24);
 }
 const dangerP=sim.pressure>80?0.5+0.5*Math.sin(time*0.02):0;
 for(const w of simRefs.gaugeWarn)w.material.opacity=dangerP;
 if(simRefs.valveWheel){
  simRefs.valveWheel.rotation.z=sim.valveOpen*Math.PI*2;
 }

 // 5. Animated Pipe Pressure/Vapor Pulses + Sight-Glass Color & Level
 const nPipes=Math.max(1,simRefs.pipePulses.length);
 const flowIdx=(time*0.0045*(0.7+boil))%nPipes;
 for(const pp of simRefs.pipePulses){
  const dist=Math.min(Math.abs(pp.userData.idx-flowIdx),nPipes-Math.abs(pp.userData.idx-flowIdx));
  const glow=dist<1.3?(1-dist/1.3)*clamp(boil*0.75,0.12,0.85):0;
  pp.material.opacity=glow;
  pp.material.color.setHex(sim.pressure>80?0xff5b2e:brewHex);
 }
 for(const col of simRefs.sightCols){
  const fill=0.16+0.84*(sim.progress/100);
  col.scale.y=fill;col.position.y=col.userData.baseY+fill*0.37;
  col.material.color.setHex(brewHex);
 }

 // 6. Live Vanilla Block Thermal Animation (heaters & hot copper warm-tint + hearth embers + scrubber bubbles!)
 const heatPulse=clamp((sim.temp-35)/130,0,1);
 const flicker=0.88+0.12*Math.sin(time*0.011);
 for(const h of rigInfo.heaters){
  const m=objects.get(at(h));
  if(m&&m.userData.base){
   const boost=0.72+heatPulse*0.52*flicker;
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
 const jetStr=clamp(sim.valveOpen*1.35+rm.smokeOut*(sim.temp>65?.82:0)+sim.pressure/135,0,1.45);
 for(const s of simRefs.steamJets){
  const u=((time/(1750-jetStr*520))+s.userData.i/6)%1;
  s.position.copy(s.userData.base).add(V(Math.sin(u*5+s.userData.i)*.22,u*(1.25+jetStr*1.85),u*.18));
  s.scale.setScalar(.42+u*(.78+jetStr*.58));
  s.material.color.setHex(steamHex);
  s.material.opacity=clamp(jetStr*.46*Math.sin(u*Math.PI),0,.74);
 }
 const cloudAlpha=clamp(sim.roomSteam/100,0,1);
 for(const c of simRefs.roomClouds){
  c.position.copy(c.userData.base).add(V(Math.sin(time*.0008+c.userData.i)*.45,Math.sin(time*.0011+c.userData.i)*.15,0));
  c.material.color.setHex(steamHex);
  c.material.opacity=cloudAlpha*.36;
 }
 for(const st of simRefs.stains){
  st.material.color.setHex(lerpColorHex(0x4b5848,rec.color,0.28));
  st.material.opacity=clamp(sim.residue/100,0,1)*0.68;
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
 $('#bPres').style.width=clamp(sim.pressure,0,100)+'%';
 $('#bPres').style.background=sim.pressure>82?'#ff5247':sim.pressure>60?'#ffb84d':'#b0f46c';
 $('#mProg').textContent=Math.round(sim.progress)+'%';
 $('#bProg').style.width=clamp(sim.progress,0,100)+'%';
 $('#bProg').style.background='#'+brewHex.toString(16).padStart(6,'0');
 $('#mSteam').textContent=Math.round(sim.roomSteam)+'% · налёт '+Math.round(sim.residue)+'%';
 $('#bSteam').style.width=clamp(sim.roomSteam,0,100)+'%';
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
 $('#editHint').textContent=sim.exploded?'Установка взорвана · нажмите на модель или «Восстановить цех»':(!sim.commissioned?'Режим декора (0 нагрузки) · нажмите «Запустить завод (слиток)»':'Кликайте по 3D-блокам: котёл, печь, рычаг, бочка, лоток, пресс');
 const statusTag=sim.exploded?'<span class="simTag bad">ВЗРЫВ · 5 TNT</span>':!sim.commissioned?'<span class="simTag">ДЕКОР (ВЫКЛ)</span>':sim.ruined?'<span class="simTag warn">ЖУЖЕВО (БРАК)</span>':sim.pressure>=82?'<span class="simTag bad">ПЕРЕГРЕВ!</span>':sim.roomSteam>=60?'<span class="simTag warn">УГАР В КОМНАТЕ</span>':'<span class="simTag ok">ЗАВОД · #'+sim.batchId+'</span>';
 const collectLbl=sim.recipe===0?(sim.barrelAge<3?'Выдержать бочку ('+'I'.repeat(Math.max(1,sim.barrelAge))+')':'Разлить дистиллят III'):sim.recipe===1?'Собрать кристаллы ('+sim.trayCrystals+')':sim.recipe===2?'Скрутить смесь ('+sim.rackHerbs+')':'Ударить прессом ('+sim.pressStage+'/3)';

 panel.innerHTML=
 '<div class="simCard"><h3><span>Конфигурация завода</span>'+statusTag+'</h3>'+
 '<div class="simSpec">'+
 '<span>Котлы<b>'+rigInfo.vats.length+' / 9</b></span>'+
 '<span>Трубы<b>'+rigInfo.pipes.length+' / 64</b></span>'+
 '<span>Охлажд. / Чистота<b>+'+Math.round(rigInfo.cooling*100)+'% / +'+Math.round(rigInfo.purity*100)+'%</b></span>'+
 '<span>Топливо / Мешалка<b>-'+Math.round(rigInfo.fuelSave*100)+'% · '+(useAuto?'Авто':'Ручная')+'</b></span>'+
 '</div>'+
 '<div class="simRow"><button id="actCommission" class="'+(sim.commissioned?'':'go')+'">'+(sim.commissioned?'Режим декора (выкл)':'Запустить завод (слиток)')+'</button><button id="actAuto">'+(useAuto?'Автомешалка: ВКЛ':'Мешалка: Палка')+'</button></div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Продукт и модуль выдачи</span><span class="simTag">Готово: '+sim.produced+(sim.ruinedCount?' · Жужево: '+sim.ruinedCount:'')+'</span></h3>'+
 '<div class="simGrid">'+RECIPES.map((r,i)=>'<button data-rec="'+i+'" class="'+(i===sim.recipe?'sel':'')+'">'+r.name+'</button>').join('')+'</div>'+
 '<p class="muted" style="margin-top:8px">'+rec.desc+'</p></div>'+

 '<div class="simCard"><h3><span>Параметры варки</span><span class="simTag">Вода: '+sim.waterLevel+'/3 · ×'+sim.portions+'/'+sim.maxPortions+'</span></h3>'+
 '<div class="simMeters">'+
 '<div class="meterRow"><div class="between"><span>Температура и топливо</span><b id="mTemp">'+Math.round(sim.temp)+'°C</b></div><div class="bar"><i id="bTemp"></i></div></div>'+
 '<div class="meterRow"><div class="between"><span>Давление (взрыв на 100%)</span><b id="mPres">'+Math.round(sim.pressure)+'%</b></div><div class="bar"><i id="bPres"></i></div></div>'+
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
 '<p class="muted" style="margin-top:8px">'+rm.note+'</p>'+
 '<div class="simRow"><button id="actSample">'+icon('shield-alert')+'Проба (улика)</button><button id="actWash">Смыть губкой</button></div>'+
 '<div class="simRow">'+(sim.exploded?'<button id="actRepair" class="go">Восстановить цех</button>':'<button id="actOverstoke" class="boomBtn">'+icon('zap')+'Тест перегрева (5 TNT)</button>')+'</div>'+
 '</div>'+

 '<div class="simCard"><h3><span>Журнал цеха</span></h3><div class="simLog">'+(sim.log.length?sim.log.map(l=>'<div>'+escaped(l)+'</div>').join(''):'<div>Подкиньте топливо, следите за давлением и помешивайте в золотых окнах.</div>')+'</div></div>';

 $$('[data-rec]').forEach(b=>b.onclick=()=>{sim.recipe=+b.dataset.rec;simRebuild();simPanel()});
 $$('[data-rm]').forEach(b=>b.onclick=()=>{sim.room=+b.dataset.rm;simPanel()});
 action('actCommission',()=>simAction('commission'));
 action('actAuto',()=>simAction('toggleAuto'));
 action('actDrain',()=>simAction('drain'));
 action('actRuin',()=>simAction('ruin'));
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
