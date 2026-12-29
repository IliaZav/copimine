const $=s=>document.querySelector(s), $$=s=>Array.from(document.querySelectorAll(s));
const T=THREE,V=(x=0,y=0,z=0)=>new T.Vector3(x,y,z),rad=Math.PI/180,clamp=(n,a,b)=>Math.max(a,Math.min(b,n));
const key=(x,y,z)=>[x,y,z].join(','), at=b=>key(b.x,b.y,b.z), vec=b=>V(b.x,b.y,b.z);
const DIR={south:[0,0,1],west:[-1,0,0],north:[0,0,-1],east:[1,0,0],up:[0,1,0],down:[0,-1,0]};
const next=(b,d)=>key(b.x+d[0],b.y+d[1],b.z+d[2]),sides=Object.values(DIR).slice(0,4);
const isSmall=t=>/bars|chain|wall|rod|lantern|lever|anvil|campfire|slab|cauldron|glass|grate/.test(t);
const isFull=t=>t&&!isSmall(t);
const tileByName={},images={},geometryCache=new Map(),thumbs={};
const stage=$('#stage'),canvas=$('#world'),renderer=new T.WebGLRenderer({canvas,alpha:true,antialias:true,preserveDrawingBuffer:true});
renderer.setClearColor(0,0);
const scene=new T.Scene(),camera=new T.OrthographicCamera(-1,1,1,-1,.1,220),ray=new T.Raycaster();
const grid=new T.Mesh(new T.PlaneGeometry(160,160),new T.ShaderMaterial({
  transparent:true,depthWrite:false,uniforms:{focus:{value:V()},span:{value:9}},
  vertexShader:'varying vec3 w; void main(){w=(modelMatrix*vec4(position,1.)).xyz;gl_Position=projectionMatrix*viewMatrix*vec4(w,1.);}',
  fragmentShader:'varying vec3 w;uniform vec3 focus;uniform float span; void main(){vec2 f=abs(fract(w.xz)-.5)/max(fwidth(w.xz),vec2(.0001));float line=1.-min(min(f.x,f.y),1.);float fade=1.-smoothstep(span*.22,span*1.52,length(w.xz-focus.xz));gl_FragColor=vec4(.50,.62,.78,.26*line*fade);}'
}));
grid.rotation.x=-Math.PI/2;grid.position.y=-.525;scene.add(grid);
const tileSize=20,cols=10,atlas=document.createElement('canvas');atlas.width=atlas.height=tileSize*cols;
const pen=atlas.getContext('2d');pen.imageSmoothingEnabled=false;
const map=new T.CanvasTexture(atlas);map.colorSpace=T.SRGBColorSpace;map.magFilter=map.minFilter=T.NearestFilter;map.generateMipmaps=false;
const baseMat=new T.MeshBasicMaterial({map,vertexColors:true,alphaTest:.15,side:T.DoubleSide});
const glassMat=baseMat.clone();glassMat.transparent=true;glassMat.opacity=.68;glassMat.depthWrite=false;
const imageURL={};
async function prepareAssets(){
  const files=Object.keys(DB.textures);
  await Promise.all(files.map(async (n,i)=>{
    const im=new Image();im.src=DB.textures[n];await im.decode();images[n]=im;
    const tx=(i%cols)*tileSize+2,ty=Math.floor(i/cols)*tileSize+2;
    tileByName[n]=[tx,ty];pen.drawImage(im,0,0,im.width,im.width,tx,ty,16,16);
  }));
  map.needsUpdate=true;
}
function variants(b,world){
  const state=DB.states[b.t],v=state.variants,t=b.t;
  let facing=['south','west','north','east'][b.r||0];
  const props={axis:'y',face:'wall',powered:b.power>0?'true':'false',power:String(b.power||0),type:b.half||'bottom',half:b.half||'bottom',lit:'true',open:b.open?'true':'false',snowy:'false',level:'3',hanging:'false',facing,up:'true'};
  if(t==='lever'&&b.r>=4){props.face=b.r===4?'floor':'ceiling';props.facing='south'}
  if(t==='barrel')props.facing=['up','west','north','east','south','down'][b.r||0];
  if(t==='lightning_rod')props.facing=['up','west','north','east','south','down'][b.r||0];
  if(t.endsWith('chain'))props.axis=['y','x','z'][b.r||0];
  for(let n of Object.keys(DIR).slice(0,4)){
    let nb=world.get(next(b,DIR[n]))?.t;
    let linked=nb&&(isFull(nb)||nb===b.t||nb.includes('grate')||nb.includes('wall'));
    props[n]=t.endsWith('wall')?(linked?'low':'none'):(linked?'true':'false');
  }
  if(v){
    let k=Object.keys(v).find(k=>!k||k.split(',').every(test=>{let [a,q]=test.split('=');return props[a]===q}));
    return [v[k]||Object.values(v)[0]].flat().slice(0,1);
  }
  const match=q=>Object.entries(q).every(([k,s])=>k==='OR'?s.some(match):s.split('|').includes(props[k]));
  return state.multipart.filter(a=>!a.when||match(a.when)).map(a=>Array.isArray(a.apply)?a.apply[0]:a.apply);
}
// Minecraft face order: top left, bottom left, bottom right, top right, viewed from the exterior.
const faces={south:[2,0,1,3],north:[7,5,4,6],west:[6,4,0,2],east:[3,1,5,7],up:[6,2,3,7],down:[0,4,5,1]};
function geometry(b,world){
  const parts=variants(b,world);
  const cache=JSON.stringify(parts);
  if(geometryCache.has(cache))return geometryCache.get(cache);
  let xyz=[],uvs=[],colors=[],norms=[];
  for(const part of parts){
    const elems=DB.models[part.model.replace('minecraft:','')];
    for(const el of elems){
      let [x,y,z]=el.from,[X,Y,Z]=el.to;
      const coords=[[x,y,Z],[X,y,Z],[x,Y,Z],[X,Y,Z],[x,y,z],[X,y,z],[x,Y,z],[X,Y,z]];
      const vertices=coords.map(c=>{
        let p=V(...c),a=el.rotation;
        if(a){
          const axis=a.axis==='y'?V(0,1,0):a.axis==='x'?V(1):V(0,0,1),origin=V(...a.origin);
          p.sub(origin).applyAxisAngle(axis,(a.angle||0)*rad);
          if(a.rescale)for(const d of ['x','y','z'])if(d!==a.axis)p[d]/=Math.cos(a.angle*rad);
          p.add(origin);
        }
        return p.addScalar(-8).multiplyScalar(1/16).applyAxisAngle(V(1),-rad*(part.x||0)).applyAxisAngle(V(0,1),-rad*(part.y||0));
      });
      const def={up:[x,z,X,Z],down:[x,16-Z,X,16-z],south:[x,16-Y,X,16-y],north:[16-X,16-Y,16-x,16-y],west:[z,16-Y,Z,16-y],east:[16-Z,16-Y,16-z,16-y]};
      for(const [d,f] of Object.entries(el.faces)){
        let vs=faces[d].map(i=>vertices[i]);
        let normal=vs[1].clone().sub(vs[0]).cross(vs[2].clone().sub(vs[0])).normalize();
        const [u,v,U,W]=f.uv||def[d],tex=f.texture,[tx,ty]=tileByName[tex];
        const shade=normal.y>.6?1.27:normal.y<-.6?.47:normal.z>.6?1.02:normal.x>.6?.7:.83;
        const tint=tex.endsWith('water_still')?new T.Color(0x418cff):f.tintindex!=null?new T.Color(0x84cd44):new T.Color(0xffffff);
        let lit=/lantern|_on$|magma|_fire|_lit|glowstone/.test(tex);
        for(let i of [0,1,2,0,2,3]){
          const p=vs[i],k=(i+4-(f.rotation||0)/90)%4;
          xyz.push(...p.toArray());norms.push(...normal.toArray());
          uvs.push((tx+clamp(k>=2?U:u,.016,15.984))/atlas.width,1-(ty+clamp(k===1||k===2?W:v,.016,15.984))/atlas.height);
          colors.push(...tint.clone().multiplyScalar(lit?1.54:shade).toArray());
        }
      }
    }
  }
  const g=new T.BufferGeometry();
  for(const [name,data,size] of [['position',xyz,3],['uv',uvs,2],['color',colors,3],['normal',norms,3]])g.setAttribute(name,new T.Float32BufferAttribute(data,size));
  geometryCache.set(cache,g);return g;
}
function thumbnail(t){
  if(thumbs[t])return thumbs[t];
  const b={x:0,y:0,z:0,t,r:0},g=geometry(b,new Map()),p=g.attributes.position,uv=g.attributes.uv,col=g.attributes.color;
  const c=document.createElement('canvas');c.width=c.height=120;const ctx=c.getContext('2d');ctx.imageSmoothingEnabled=false;
  // Use the same geometry and atlas in a second orthographic pass for inventory icons.
  const ico=new T.Scene(), mesh=new T.Mesh(g,baseMat),cam=new T.OrthographicCamera(-.89,.89,.89,-.89,.1,25);
  ico.add(mesh);g.computeBoundingBox();const mid=g.boundingBox.getCenter(V());
  mesh.position.copy(mid).negate();cam.position.set(3.8,3.55,5);cam.lookAt(0,0,0);
  if(/lantern|chain|lever|rod|bars/.test(t))cam.zoom=1.38;
  cam.updateProjectionMatrix();renderer.setSize(120,120,false);renderer.render(ico,cam);ctx.drawImage(canvas,0,0,120,120);
  return thumbs[t]=c.toDataURL();
}
const objects=new Map(),fx=new T.Group();scene.add(fx);
let modelHeight=9;
let world=new Map(),yaw=.57,pitch=.52,zoom=1,panX=0,panY=0,focus=V(),framing=1,needsDraw=true,spin=false,spread=false;
function resize(){
  let w=stage.clientWidth,h=stage.clientHeight;if(!w||!h)return;
  renderer.setPixelRatio(Math.min(2,window.devicePixelRatio||1));renderer.setSize(w,h,false);needsDraw=true;
}
new ResizeObserver(resize).observe(stage);
function bounds(list){
  let a=V(99,99,99),b=V(-99,-99,-99);
  for(const item of list){a.min(vec(item));b.max(vec(item))}
  if(!list.length){a=V(-2,0,-2);b=V(2,2,2)}
  return {mid:a.clone().lerp(b,.5),size:b.clone().sub(a).addScalar(1),a,b}
}
function frame(reset=false){
  const list=step?blocks.filter(b=>b.s<=step):blocks;
  const {mid,size}=bounds(list);
  focus=mid;
  const dx=Math.cos(.57),dz=Math.sin(.57),c=Math.cos(.52),s=Math.sin(.52);
  let min=Infinity,max=-Infinity;
  for(let b of list){
    let y=b.y*c-(b.x*dz+b.z*dx)*s;
    max=Math.max(max,y);min=Math.min(min,y)
  }
  if(list.length)focus.y=((min+max)*.5+(mid.x*dz+mid.z*dx)*s)/c;
  modelHeight=Math.max(4,list.length?max-min+c+(dx+dz)*s:6);
  framing=Math.max(6,size.x*dx+size.z*dz);
  grid.material.uniforms.focus.value.copy(mid);grid.material.uniforms.span.value=Math.max(6,framing*.85);
  if(reset){zoom=1;yaw=.57;pitch=.52;panX=panY=0;spin=false;}
  needsDraw=true;
}
function orient(){
  let w=stage.clientWidth,h=stage.clientHeight,side=w/h;
  const mobile=w<600,low=h<520, safeW=mobile?.84:.80;
  const room=low?151:h<740?223:250;
  let scale=Math.min(w*safeW/framing,(h-room)/modelHeight)*zoom;
  if(spread)scale*=.77;
  let dx=-panX/scale,dy=(panY+(low?6:-14))/scale;
  camera.left=-w/scale/2+dx;camera.right=w/scale/2+dx;
  camera.top=h/scale/2+dy;camera.bottom=-h/scale/2+dy;
  camera.position.copy(focus).add(V(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch)).multiplyScalar(80));
  camera.lookAt(focus);camera.updateProjectionMatrix();camera.updateMatrixWorld();
}
const square=new T.PlaneGeometry(1,1);
function softTexture(){
  let c=document.createElement('canvas');c.width=c.height=128;
  let x=c.getContext('2d'),g=x.createRadialGradient(64,64,0,64,64,64);
  g.addColorStop(0,'white');g.addColorStop(.4,'rgba(255,255,255,.55)');g.addColorStop(1,'rgba(255,255,255,0)');
  x.fillStyle=g;x.fillRect(0,0,128,128);return new T.CanvasTexture(c)
}
const soft=softTexture(),smokes=[];
function effects(){
  for(const f of fx.children)f.material.dispose();
  fx.clear();
  if(spread)return;
  if(!smokes.length)for(const i of [3,6,9,11]){
    let tex=new T.Texture(images['particle/big_smoke_'+i]);tex.magFilter=tex.minFilter=T.NearestFilter;tex.needsUpdate=true;smokes.push(tex)
  }
  for(const mesh of objects.values()){
    const b=mesh.userData.block;
    if(b.y===0){
      const shadow=new T.Mesh(square,new T.MeshBasicMaterial({color:0x000106,map:soft,transparent:true,opacity:.73,depthWrite:false}));
      shadow.rotation.x=-Math.PI/2;shadow.position.copy(mesh.position).add(V(.17,-.508,.1));shadow.scale.setScalar(3.2);fx.add(shadow)
    }
    const glow=/lantern|furnace|campfire|magma|glowstone/.test(b.t);
    if(glow){
      const light=new T.Sprite(new T.SpriteMaterial({map:soft,color:b.t.startsWith('soul')?0x3dffff:0xff7a19,transparent:true,opacity:.38,depthWrite:false,blending:T.AdditiveBlending}));
      light.position.copy(mesh.position);light.position.y-=.13;
      if(b.t.includes('furnace'))light.position.addScaledVector(V(...DIR[['south','west','north','east'][b.r]]),.55);
      light.scale.setScalar(b.t.includes('lantern')?1.83:1.55);light.userData.glow=true;fx.add(light);
    }
    if((b.t.includes('grate')||b.t.endsWith('wall'))&&b.y>=4&&!world.has(next(b,DIR.up))&&Object.values(DIR).filter(d=>world.has(next(b,d))).length===1||b.t.includes('campfire')&&!world.has(next(b,DIR.up))){
      for(let i=0;i<6;i++){
        const s=new T.Sprite(new T.SpriteMaterial({map:smokes[i%4],transparent:true,depthWrite:false,color:0xbbc5d0,opacity:.26}));
        s.userData={smoke:mesh.position.clone(),i};fx.add(s)
      }
    }
  }
}
function bake(b,g){
  let geom=g.clone(),{position,normal,color}=geom.attributes;
  const near=Object.values(DIR).map(d=>world.get(next(b,d)));
  for(let i=0;i<position.count;i++){
    let p=V().fromBufferAttribute(position,i),n=V().fromBufferAttribute(normal,i),ao=1;
    for(let k=0;k<6;k++){
      let nb=near[k];if(!nb||!isFull(nb.t))continue;
      let d=V(...Object.values(DIR)[k]);if(Math.abs(n.dot(d))>.25)continue;
      ao*=1-.18*clamp((d.dot(p)+.1)/.6,0,1)
    }
    if(n.y>.5&&isFull(near[4]?.t))ao*=.7;
    color.setXYZ(i,color.getX(i)*ao,color.getY(i)*ao,color.getZ(i)*ao)
  }
  return geom;
}
function rebuild(){
  for(const mesh of objects.values()){scene.remove(mesh);mesh.geometry.dispose();mesh.material.dispose()}
  objects.clear();
  const order=cursor?sequence():[], subset=new Set(order.slice(0,cursor));
  world=new Map(blocks.filter(b=>(editing||!step||b.s<step||b.s===step&&(!cursor||subset.has(b)))&&b.y<=layer).map(b=>[at(b),b]));
  tracer.visible=!!(cursor&&order[cursor-1]&&world.has(at(order[cursor-1])));
  if(tracer.visible){
    let b=order[cursor-1];tracer.position.copy(vec(b));if(spread)tracer.position.y+=(b.y-focus.y)*.65
  }
  for(const b of world.values()){
    let m=(b.t.includes('glass')?glassMat:baseMat).clone();
    if(!editing&&step&&(b.s!==step||cursor&&b!==order[cursor-1]))m.color.setRGB(.48,.52,.57);
    const mesh=new T.Mesh(bake(b,geometry(b,world)),m);
    mesh.position.copy(vec(b));if(spread)mesh.position.y+=(b.y-focus.y)*.65;
    mesh.userData={block:b,base:m.color.clone()};scene.add(mesh);objects.set(at(b),mesh);
  }
  effects();if(typeof simRebuild==='function')simRebuild();needsDraw=true;
}
function project(v){
  let q=v.clone().project(camera);
  return [(1+q.x)*stage.clientWidth/2,(1-q.y)*stage.clientHeight/2];
}
function pick(e){
  const r=canvas.getBoundingClientRect();
  ray.setFromCamera({x:(e.clientX-r.left)/r.width*2-1,y:1-(e.clientY-r.top)/r.height*2},camera);
  const hit=ray.intersectObjects(Array.from(objects.values()),false)[0];
  if(hit){
    let n=hit.face.normal.clone();let axis=['x','y','z'].sort((a,b)=>Math.abs(n[b])-Math.abs(n[a]))[0];
    const d=V();d[axis]=Math.sign(n[axis])||1;
    return {b:hit.object.userData.block,d}
  }
  let p=ray.ray.intersectPlane(new T.Plane(V(0,1,0),.5),V());
  if(p)return {floor:V(Math.round(p.x),0,Math.round(p.z))};
}
function draw(time){
  requestAnimationFrame(draw);
  if(document.hidden)return;
  fieldAnimate(time);if(spin){yaw+=.003;needsDraw=true}
  if(!needsDraw&&!(typeof simActive==='function'&&simActive())&&(!fx.children.length||time-lastFrame<44))return;
  lastFrame=time;
  if(needsDraw){orient();markers();needsDraw=false}
  for(let obj of fx.children){
    let {glow,smoke,i}=obj.userData;
    if(glow)obj.material.opacity=.39+.045*Math.sin(time*.006+obj.position.x);
    if(smoke){
      const u=(time/3750+i/6)%1;
      obj.position.copy(smoke).add(V( .17*Math.sin(u*6+i)+u*.92,.48+u*1.6,u*.15));
      obj.scale.setScalar(.54+.83*u);obj.material.opacity=(stage.clientWidth<600?.19:.33)*Math.sin(u*Math.PI)**.85
    }
  }
  if(typeof simTick==='function')simTick(time);
  renderer.render(scene,camera);
}
let lastFrame=0;
