// Standalone pixel art for the four Guardian HUD forms and siege effects.
const fs = require('node:fs'), zlib = require('node:zlib'), path = require('node:path');
const dir=path.resolve(__dirname,'../../tools/minecraft-26.3/client/src/main/resources/assets/copimineclient/textures/gui');
fs.mkdirSync(dir,{recursive:true});
function sheet(file, n, size, draw, height=size) {
  const width=n*size, stride=1+4*width, buf=Buffer.alloc(height*stride);
  const num=v=>{const b=Buffer.alloc(4);b.writeUInt32BE(v>>>0);return b};
  function chunk(name,data){
    const value=Buffer.concat([Buffer.from(name),data]);
    let crc=-1;
    for(const byte of value){crc^=byte;for(let i=8;i--;)crc=crc>>>1^((crc&1)?0xedb88320:0)}
    return Buffer.concat([num(data.length),value,num(~crc)]);
  }
  for(let i=0;i<n;i++)draw(i,(x,y,color)=>{
    if(x>=0&&y>=0&&x<size&&y<height)buf.writeUInt32BE((color*256+255)>>>0,y*stride+1+(i*size+x)*4);
  });
  fs.writeFileSync(path.join(dir,file+'.png'),Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
    chunk('IHDR',Buffer.concat([num(width),num(height),Buffer.from([8,6,0,0,0])])),
    chunk('IDAT',zlib.deflateSync(buf)),chunk('IEND',Buffer.alloc(0))]));
}
sheet('rift_four_crowns',4,32,(i,p)=>{
 const light=[0xe6bbff,0xa6ffff,0xffef91,0xfef5ff][i],mid=[0x9357ec,0x268bb9,0xf85721,0xd644f2][i],
       dark=[0x3c2562,0x16465c,0x792522,0x69158f][i];
 for(let y=0;y<32;y++)for(let x=0;x<32;x++){
   const d=Math.hypot(x-15.5,y-16);
   if(d<15)p(x,y,d>14?mid:d>12?dark:0x100b1f);
 }
 for(let side of [-1,1]){
   const dot=(x,y,c)=>p(side<0?15-x:16+x,y,c);
   for(let y=0;y<17;y++){
     const x=Math.round(6+Math.sin(y*.12)*6+(i===1?Math.sin(y*.4)*2:0));
     for(let k=-2;k<=2;k++)dot(x+k,16-y,k===-2?0x0b0716:y>13?light:k===1?mid:dark);
     if(i===2 && y>3&&y<13)dot(x-3,16-y,light);
     if(i===3 && y>4){dot(5+Math.round(y*.21),18-y,mid);dot(4+Math.round(y*.21),18-y,light)}
   }
   for(let y=10;y<30;y++)for(let x=0;x<10;x++){
     const edge=y<13?6+y-10:y>21?9-Math.floor((y-21)*.65):9;
     if(x<=edge)dot(x,y,x===edge?0x080614:y===10||x===edge-1?dark:(x+y)%11===0?0x302344:0x191329);
   }
   for(let x=1;x<9;x++){
     const y=19-Math.floor(x/3);
     dot(x,y-2,dark);dot(x,y-1,mid);dot(x,y,light);dot(x,y+1,x>2&&x<7?0xffffff:mid);
     if(i===2||i===3)dot(x,23+Math.floor(x/3),x%2?light:mid);
     if(i===1)dot(x,14-Math.floor(x/3),light);
   }
   for(let y=0;y<9;y++){
     dot(Math.round(1.7*Math.sin(y*.39)),10+y,mid);
     dot(0,12+y%4,light);
     if(i===3)dot(8+Math.round(3*Math.sin(y*.67)),22+y,y%3?mid:light);
     if(i===2)dot(3+(y%3),7+y,mid);
   }
 }
});
sheet('rift_trial_sigils',4,16,(i,p)=>{
 const light=[0xffe6be,0x97fffd,0xffc7ff,0xe3abff][i],mid=[0xb87150,0x22bda7,0xde3bc3,0x8946dc][i];
 for(let y=0;y<16;y++)for(let x=0;x<16;x++){
   const a=Math.abs(x-7.5),b=Math.abs(y-7.5);
   const v=[a===b||a<2&&b>4||b<2&&a>4,b<1.5||a%3===.5&&b<8-a,
            a+b===7||a+b===4||a<1&&b<2,a+b<=8&&b<6][i];
   if(v)p(x,y,a+b<6?light:mid);
 }
});

 // Faceted obsidian with two braided, tapering veins for the siege and trial meshes.
sheet('rift_veins',1,64,(_,pixel)=>{
  for(let y=0;y<64;y++)for(let x=0;x<64;x++){
    const wave=16*Math.sin(x*Math.PI/16), d=Math.abs(Math.abs(y-31.5)-Math.abs(wave));
    const grain=(x*13+y*7+(x^y)*11)%23;
    const value=d<1.6||y<2||y>61?255:d<4?215:134+grain+((x>>3^y>>3)&1)*26;
    pixel(x,y,value*0x010101);
  }
});

 // Sparse separate armour inlays. All coordinates are on the baked model atlases.
function rune(p,x,y,r,body,hot){
  for(let i=-r;i<=r;i++){
    let j=r-Math.abs(i);
    p(x+i,y+j,body);p(x+i,y-j,body);
  }
  for(let i=1-r;i<r;i++)p(x,y+i,hot);
}
sheet('rift_warden_inlay',1,128,(_,p)=>{
  for(let i=0;i<3;i++)rune(p,79+6*i,6,3,0x1fa3ac,0xb7fff9);
  rune(p,82,19,5,0x18b7b4,0xe3ffed);
  for(let y=1;y<11;y++)p(101+Math.round(Math.sin(y)*2),y,0x4bfff8);
});
sheet('rift_archmage_inlay',1,64,(_,p)=>{
  rune(p,51,24,3,0xef79ed,0xffedb5);
  rune(p,53,47,4,0x9752eb,0xeacaff);
  for(let x=14;x<27;x++)p(x,55,x%4?0xbb77ff:0xffeaaa);
  for(let x=57;x<62;x++)p(x,2,0xf5c4ff);
});
sheet('rift_marksman_inlay',1,64,(_,p)=>{
  for(let x=41;x<58;x++)p(x,17,x%5?0xf66b26:0xffef99);
  for(let y=22;y<29;y++)p(44+y%3,y,0xffae51);
  rune(p,12,12,2,0xf56028,0xffec94);
},32);
sheet('rift_ram_inlay',1,128,(_,p)=>{
  for(let x=63;x<87;x++){
    p(x,107+Math.abs(x%6-3),0xffbd63);
    p(x,119+Math.abs(x%6-3),0xbb56df);
  }
  rune(p,77,118,4,0xe79027,0xffef9c);
  rune(p,95,52,3,0xbe56ff,0xffffda);
  for(let y=50;y<58;y++)p(114,y,0xffc258);
});

 // Build new 256px armour plates from the project's per-face UV rectangles.
 // The artist's six original atlases stay untouched.
fs.mkdirSync(path.join(dir,"../entity"),{recursive:true});
const guardian=JSON.parse(fs.readFileSync(path.resolve(__dirname,
  '../../CopiMineClient/src/main/resources/assets/copimineclient/models/entity/end_rift_guardian/geometry.json'),
  'utf8'))['minecraft:geometry'][0];
const alloys=[
 [0x100f22,0x231e40,0x423958,0x8a7794,0xba945d,0x7f60ea,0xf7deff],
 [0x071829,0x102e41,0x1e4555,0x497282,0x8eb9ac,0x0ae7d1,0xddffff],
 [0x1f0b18,0x391723,0x652535,0xad4933,0xe68c47,0xff6821,0xfff89e],
 [0x0b081b,0x211337,0x421a59,0x6a3186,0xc0a1ee,0xeb3fe7,0xfde5ff]
];
for(let phase=0;phase<4;phase++)sheet('../entity/rift_sovereign_'+phase,1,256,(_,pixel)=>{
 const ink=alloys[phase];
 for(const bone of guardian.bones) (bone.cubes||[]).forEach(({uv},idx)=>{
  for(const [face,{uv:[u,v],uv_size:[w,h]}] of Object.entries(uv)){
   const x0=Math.round(16*Math.min(u,u+w)),y0=Math.round(16*Math.min(v,v+h));
   const width=Math.round(16*Math.abs(w)),height=Math.round(16*Math.abs(h));
   for(let y=0;y<height;y++)for(let x=0;x<width;x++){
    const a=Math.abs(2*x+1-width)/width,b=(y+.5)/height;
    const seam=Math.min(x,y,width-1-x,height-1-y);
    const grain=(x*13+y*23+idx*17)%19;
    let k=seam===0?0:seam===1?3:(grain<3?1:b<.35?3:2);
    if(width<=3||height<=3)k=grain<4?3:1;
    if(face==='up')k=Math.min(k+1,4);
    if(face==='down')k=Math.max(0,k-1);
    if(bone.name==='head'){
     if(idx>=16)k=(y===0||x===0)?4:((y+idx)%5===0?5:2);
     if(idx===15 && face==='north'){
      k=b<.17?4:b<.32?3:a>.8?2:0;
      const brow=[.58-.18*a,.58-.23*a,.43+.23*a,.47-.12*a][phase];
      if(Math.abs(b-brow)<.078 && a>.13 && a<.82)k=a<.55?6:5;
      if(a<.14 && b<.36)k=5;
      if(phase===3 && Math.abs(b-.22)<.055 && a>.25 && a<.68) k=6;
      if(b>.68 && a<.65 && x%3===0)k=4;
     }
    } else if(bone.name==='body'){
     if(idx===3 || idx===0)k=y===1?4:(x%6===1?5:2);
     if(idx===2||idx===5||idx===4){
      const dy=Math.abs(b-.38), ring=a+dy*3.1;
      if(y%8===Math.floor(a*4))k=4;
      if(phase===0 && Math.abs(ring-.66)<.095)k=5;
      if(phase===1 && Math.abs(a-(.19+Math.abs((b*5)%2-1)*.52))<.12)k=5;
      if(phase===2 && Math.abs(a-.47-.28*Math.sin(b*16))<.12)k=5;
      if(phase===3 && Math.abs(dy-.17*(1-a*a))<.043)k=5;
      if(ring<.4)k=ring<.2?6:5;
      if(phase===3 && a<.18 && dy<.113)k=0;
     }
    } else {
     const plated=bone.name.includes('hand')||bone.name.startsWith('group');
     if(plated && height>6){
      const band=(y+Math.floor(a*3))%9;
      if(band===0)k=0;
      if(band===1)k=4;
      if(phase===1&&x===2 || phase===2&&grain===2 || phase===3&&band===4&&a<.45)k=5;
     }
    }
    pixel(x0+x,y0+y,ink[k]);
   }
  }
 });
});

// Fractured basalt tile. U goes up the slope, V along the hoof wave.
sheet('../entity/ram_fault',1,32,(_,pixel)=>{
  for(let u=0;u<32;u++)for(let v=0;v<32;v++){
    const grain=(u*19+v*13+(u^v)*7)%21;
    const seam=7+Math.round(2*Math.sin(u*.39)+u*.28);
    const fork=seam+Math.floor((u-10)*.75);
    const dist=Math.min(Math.abs(v-seam),u>10?Math.abs(v-fork):32,
      Math.abs(u-26+Math.round(1.7*Math.sin(v*.68))));
    const value=dist===0?255:dist===1?204:dist===2?158:55+grain+Math.floor(u/6)*10;
    pixel(u,v,value*0x010101);
  }
});
