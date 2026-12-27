package me.copimine.ivlight;
import java.util.*;import com.mojang.blaze3d.vertex.PoseStack;import com.mojang.blaze3d.vertex.VertexConsumer;import me.copimine.ivabyss.VaultFrame;
import net.fabricmc.api.ClientModInitializer;import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.client.renderer.rendertype.RenderTypes;import net.minecraft.client.renderer.texture.OverlayTexture;import net.minecraft.client.renderer.SubmitNodeCollector;import net.minecraft.core.BlockPos;import net.minecraft.resources.Identifier;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.phys.Vec3;
/** A native moving starfield on authentic opaque signed ceiling backing, with computed purple seams.
 * Decorative only. No transport, world mutations, real colored-light claims or new camera control. */
public final class VaultClient implements ClientModInitializer{
 private static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
 private static final double LAMP_CULL_SQ=180.0*180.0;
 private record Lease(ClientLevel world,VaultFrame f,long received){}
 private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 n,int ca,int cb,int cc,int cd){}
 private static Lease lease;private static List<VaultFrame.Row> source=List.of(),rows=List.of();private static final ArrayList<BlockPos> work=new ArrayList<>(),candidates=new ArrayList<>();private static Set<Long> cells=Set.of();private static int cursor;private static long nextScan;private static me.copimine.fabric.SealVictoryFrame finalFrame;private static long finalAt;private static Set<Long> drawCells=Set.of();public static volatile int nativeSkyCells,nativeCrackFaces,nativeBeamFaces,nativeLanterns;
 private static synchronized void clear(){lease=null;finalFrame=null;finalAt=0;source=rows=List.of();cells=drawCells=Set.of();work.clear();candidates.clear();cursor=0;nextScan=0;nativeSkyCells=nativeCrackFaces=nativeBeamFaces=nativeLanterns=0;}
 private static synchronized void accept(VaultFrame f){var m=Minecraft.getInstance();if(m.level==null){clear();return;}if(lease!=null&&lease.world==m.level&&(f.generation()<lease.f.generation()||f.generation()==lease.f.generation()&&f.tick()<lease.f.tick()))return;if(!f.active()||!m.level.dimension().identifier().toString().equals(f.dimension())){clear();return;}if(lease==null||lease.world!=m.level||lease.f.generation()!=f.generation())clear();lease=new Lease(m.level,f,m.level.getGameTime());}
 /** Called only after original SealVictoryRenderer validates the native generation/scene receipt. */
 public static synchronized void victory(me.copimine.fabric.SealVictoryFrame frame){var m=Minecraft.getInstance();var l=lease;if(l==null||m.level!=l.world||frame.generation()!=l.f.generation())return;if(frame.mode()==me.copimine.fabric.SealVictoryFrame.CLEAR){finalFrame=null;finalAt=0;return;}finalFrame=frame;finalAt=m.level.getGameTime();}
 private static double closure(double now){var f=finalFrame;return f==null?1:1-me.copimine.fabric.SealSceneTimeline.ease((f.age()+Math.max(0,now-finalAt)-240)/90.);}
 private static Lease live(){var l=lease;var m=Minecraft.getInstance();return l!=null&&m.level==l.world&&m.player!=null&&m.player.isAlive()&&!m.player.isSpectator()&&m.level.getGameTime()>=l.received&&m.level.getGameTime()-l.received<=70&&(MoatPortalClient.decorGeneration(l.f.generation())||finalFrame!=null&&finalFrame.generation()==l.f.generation()&&m.level.getGameTime()-finalAt<70)?l:null;}
 public static boolean active(){return live()!=null&&!rows.isEmpty();}
 private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 private static synchronized void tick(Minecraft m){var l=live();if(l==null){rows=List.of();cells=Set.of();nativeSkyCells=0;return;}var w=l.world;var f=l.f;long now=w.getGameTime();if(!source.equals(f.sky())){source=f.sky();candidates.clear();for(var r:source)for(int x=r.fromX();x<=r.toX();x++)candidates.add(new BlockPos(x,f.roofY(),r.z()));work.clear();cursor=0;nextScan=0;}
  if(now<nextScan||candidates.isEmpty())return;int end=Math.min(candidates.size(),cursor+440);for(;cursor<end;cursor++){var q=candidates.get(cursor);if(w.hasChunkAt(q)&&w.getBlockState(q).is(Blocks.CONCRETE.black())&&(w.getBlockState(q.below()).isAir()||w.getBlockState(q.below()).is(Blocks.LIGHT)))work.add(q);}
  if(cursor==candidates.size()){work.sort(Comparator.comparingInt((BlockPos p)->p.getZ()).thenComparingInt(p->p.getX()));var out=new ArrayList<VaultFrame.Row>();var cs=new HashSet<Long>();int z=Integer.MIN_VALUE,a=0,b=0;for(var q:work){cs.add(key(q.getX(),q.getZ()));if(q.getZ()==z&&q.getX()==b+1){b=q.getX();continue;}if(z!=Integer.MIN_VALUE)out.add(new VaultFrame.Row(z,a,b));z=q.getZ();a=b=q.getX();}if(z!=Integer.MIN_VALUE)out.add(new VaultFrame.Row(z,a,b));rows=List.copyOf(out);cells=Set.copyOf(cs);work.clear();cursor=0;nextScan=now+22;}
 }
 private static boolean inside(Vec3 p){return drawCells.contains(key((int)Math.floor(p.x),(int)Math.floor(p.z)));}
 static double vaultSpan(VaultFrame f,List<VaultFrame.Row> liveRows){
  double maxExtent=Math.max(40.0,Math.clamp(f.radius(),0,128));
  for(var row:liveRows){
   double dx0=Math.abs(row.fromX()-f.x()),dx1=Math.abs(row.toX()+1-f.x()),dz=Math.abs(row.z()+.5-f.z());
   maxExtent=Math.max(maxExtent,Math.max(Math.max(dx0,dx1),dz)+1.0);
  }
  return Math.clamp(maxExtent,40.0,128.0);
 }
 static double crackZOffset(double x,double s){return 7.6*Math.sin(x*.113+s)+1.2*Math.sin(x*1.17+s)+.46*Math.sin(x*2.9-s);}
 private static int mixRgb(int c0,int c1,double t){
  double u=Math.clamp(t,0.0,1.0);
  int r0=(c0>>>16)&255,g0=(c0>>>8)&255,b0=c0&255;
  int r1=(c1>>>16)&255,g1=(c1>>>8)&255,b1=c1&255;
  int r=Math.clamp((int)Math.round(r0+(r1-r0)*u),0,255);
  int g=Math.clamp((int)Math.round(g0+(g1-g0)*u),0,255);
  int b=Math.clamp((int)Math.round(b0+(b1-b0)*u),0,255);
  return (r<<16)|(g<<8)|b;
 }
 /** 3-wave domain-warped animated nebula: deep indigo (#1b0b3d) -> rich magenta (#7b24b8) -> cyan rim glint (#58d8ff). */
 static int nebula(double x,double z,double time,double cx,double cz,double seed){
  double rx=x-cx,rz=z-cz;
  double warpX=rx+3.6*Math.sin(rz*.061+time*.011+seed*2.1)+1.9*Math.cos(rx*.043-rz*.052-time*.008);
  double warpZ=rz+3.2*Math.cos(rx*.057-time*.009-seed*1.7)+1.7*Math.sin(rz*.074+rx*.038+time*.013);
  double w1=.5+.5*Math.sin(warpX*.089+warpZ*.053+time*.014);
  double w2=.5+.5*Math.cos(warpX*.041-warpZ*.112-time*.010+1.3);
  double w3=.5+.5*Math.sin((warpX+warpZ)*.131+time*.019-seed*3.2);
  double field=Math.clamp(.46*w1+.34*w2+.20*w3,0.0,1.0);
  int base=mixRgb(0x1b0b3d,0x7b24b8,Math.pow(field,1.15));
  double crackDist=Math.abs(rz-crackZOffset(rx,seed));
  double rim=Math.exp(-(crackDist*crackDist)/58.0)*(.42+.58*w3);
  int tinted=mixRgb(base,0x58d8ff,rim*.58);
  int a=Math.clamp((int)Math.round(118+field*92+rim*34),112,232);
  return (a<<24)|tinted;
 }
 private static double edgeHash(int x,int z,int dir){
  long h=(long)x*0x9E3779B97F4A7C15L^(long)z*0xBF58476D1CE4E5B9L^(long)(dir+1)*0x94D049BB133111EBL;
  h^=h>>>30;h*=0xBF58476D1CE4E5B9L;h^=h>>>27;
  return ((h>>>11)&0xFFFF)/65535.0;
 }
 private static void draw(SubmitNodeCollector out,Vec3 eye,double now){
  var l=live();if(l==null||rows.isEmpty()){nativeSkyCells=nativeCrackFaces=nativeBeamFaces=nativeLanterns=0;return;}
  var f=l.f;var w=l.world;double roof=f.roofY()-.035;double reveal=closure(now);
  if(reveal<=.001){nativeSkyCells=nativeCrackFaces=nativeBeamFaces=nativeLanterns=0;return;}
  double spanR=vaultSpan(f,rows);
  double ellipseX=spanR,ellipseZ=Math.max(34.0,spanR*.85);
  var sky=rows;drawCells=cells;
  if(reveal<.999){
   var cut=new ArrayList<VaultFrame.Row>();var cs=new HashSet<Long>();
   for(var row:rows){int first=Integer.MIN_VALUE,last=0;for(int x=row.fromX();x<=row.toX();x++){double dx=(x+.5-f.x())/ellipseX,dz=(row.z()+.5-f.z())/ellipseZ;if(dx*dx+dz*dz>reveal*1.16)continue;cs.add(key(x,row.z()));if(first==Integer.MIN_VALUE)first=x;last=x;}if(first!=Integer.MIN_VALUE)cut.add(new VaultFrame.Row(row.z(),first,last));}
   sky=List.copyOf(cut);drawCells=Set.copyOf(cs);
  }
  nativeSkyCells=drawCells.size();final var drawingSky=sky;
  out.submitCustomGeometry(new PoseStack(),RenderTypes.endPortal(),(m,b)->{for(var r:drawingSky){double x=r.fromX(),z=r.z(),a=r.toX()+1;pos(m,b,eye,new Vec3(x,roof,z));pos(m,b,eye,new Vec3(a,roof,z));pos(m,b,eye,new Vec3(a,roof,z+1));pos(m,b,eye,new Vec3(x,roof,z+1));}});

  var accents=new ArrayList<Face>(sky.size()*2+1200);var down=new Vec3(0,-1,0);double s=(f.generation()%997)*.013;
  // Subdivided nebula strip runs keep domain warp smooth even across long ceiling rows.
  for(var r:sky){
   double z=r.z(),y=roof-.013;
   for(int x0=r.fromX();x0<=r.toX();x0+=8){
    double x=x0,a=Math.min(r.toX()+1,x0+8);
    accents.add(new Face(new Vec3(x,y,z),new Vec3(a,y,z),new Vec3(a,y,z+1),new Vec3(x,y,z+1),down,
        nebula(x,z,now,f.x(),f.z(),s),nebula(a,z,now,f.x(),f.z(),s),nebula(a,z+1,now,f.x(),f.z(),s),nebula(x,z+1,now,f.x(),f.z(),s)));
   }
  }

  // Dynamic main crack & 5 primary branches spanning the full live vault radius.
  double crackHalf=spanR+1.0;
  int mainSteps=Math.clamp((int)Math.ceil(crackHalf*2.5),100,220);
  var main=new ArrayList<Vec3>(mainSteps+1);
  for(int i=0;i<=mainSteps;i++){
   double x=-crackHalf+(crackHalf*2.0)*i/mainSteps;
   main.add(new Vec3(f.x()+x,roof-.045,f.z()+crackZOffset(x,s)));
  }
  int before=accents.size();
  crack(accents,main,now,1.0,s,true);
  double branchLen=Math.max(32.0,spanR*.82),branchSpread=Math.max(13.0,spanR*.32);
  for(int branch=0;branch<5;branch++){
   int idx=Math.min(main.size()-1,Math.max(0,(int)Math.round(main.size()*(.16+branch*.17))));
   var root=main.get(idx);var pts=new ArrayList<Vec3>();double sign=branch%2==0?1:-1;
   for(int j=0;j<=38;j++){double q=j/38.;double dx=q*(branch%2==0?branchSpread:-branchSpread)+Math.sin(q*15+s+branch)*q*1.8,dz=sign*q*(branchLen+3*Math.sin(branch))+Math.sin(q*29+branch)*q*.8;pts.add(root.add(dx,0,dz));}
   crack(accents,pts,now,.58,s+branch*1.7,false);
  }
  nativeCrackFaces=accents.size()-before;

  // Inner edge glow lip + carved 3D obsidian rim skirt clamped strictly inside the verified below-roof air gap (<= 0.85m).
  double maxSafeSkirt=Math.clamp(f.roofY()-f.deckY()-3.0,.28,.85);
  for(var r:sky)for(int x=r.fromX();x<=r.toX();x++){int z=r.z();for(int dir=0;dir<4;dir++){
   int dx=dir==0?1:dir==1?-1:0,dz=dir==2?1:dir==3?-1:0;
   if(drawCells.contains(key(x+dx,z+dz)))continue;
   double y=roof-.024;
   var a=new Vec3(x+.5+dx*.5-dz*.5,y,z+.5+dz*.5+dx*.5);
   var b=new Vec3(x+.5+dx*.5+dz*.5,y,z+.5+dz*.5-dx*.5);
   var offset=new Vec3(-dx*.72,0,-dz*.72);
   int hot=0xaad88bff,fade=0x0b4c1f99;
   accents.add(new Face(a,b,b.add(offset),a.add(offset),down,hot,hot,fade,fade));
   // Skirt depth 0.28..0.85m; roofY - 0.035 - 0.024 - 0.85 = roofY - 0.909 > roofY - 1.0 (always inside verified AIR/LIGHT block!).
   double drop=Math.clamp(.28+.57*edgeHash(x,z,dir),.28,maxSafeSkirt);
   var aLow=a.add(0,-drop,0);var bLow=b.add(0,-drop,0);
   var nIn=new Vec3(-dx,0,-dz);
   int skirtTop=0xea240e44,skirtBot=0xf4110620;
   accents.add(new Face(a,b,bLow,aLow,nIn,skirtTop,skirtTop,skirtBot,skirtBot));
   var bevel=new Vec3(-dx*.18,0,-dz*.18);
   accents.add(new Face(aLow,bLow,bLow.add(bevel),aLow.add(bevel),down,skirtBot,skirtBot,0x802d1258,0x802d1258));
  }}

  // ~550 drifting multi-tier colored stars (icy blue, pale violet, rare gold pinpricks) spanning the live vault rectangle.
  double starW=ellipseX*2.0-1.0,starH=ellipseZ*2.0-1.0;
  var random=new SplittableRandom(f.generation()^0x51acL);
  for(int i=0;i<550;i++){
   int tier=i%11==0?2:i%3==0?1:0; // 0: icy blue far, 1: pale violet mid, 2: rare gold pinprick
   double driftSpeed=tier==0?.022:tier==1?.041:.016;
   double bx=(random.nextDouble())*starW,bz=(random.nextDouble())*starH;
   double ang=tier==0?.38:tier==1?-.62:.12;
   double ox=((bx+now*driftSpeed*Math.cos(ang))%starW+starW)%starW-starW*.5;
   double oz=((bz+now*driftSpeed*Math.sin(ang))%starH+starH)%starH-starH*.5;
   var q=new Vec3(f.x()+ox,roof-.048-.003*tier,f.z()+oz);
   if(!inside(q))continue;
   double twinkle=Math.max(0,Math.sin(now*(tier==2?.075:.042)+i*2.71));
   double sz=(tier==0?.032:tier==1?.046:.061)+random.nextDouble()*(tier==2?.048:.038)+twinkle*.014;
   int rgb=tier==0?0x9ad8ff:tier==1?0xdcc0ff:0xffe2a0;
   int alpha=Math.clamp((int)Math.round((tier==2?175:132)+96*twinkle),80,255);
   int color=(alpha<<24)|rgb;
   accents.add(new Face(q.add(-sz,0,0),q.add(0,0,sz),q.add(sz,0,0),q.add(0,0,-sz),down,color,color,color,color));
  }

  // Slowly pulsing/rotating light shafts on f.beams() with vertical alpha gradient.
  int beamAt=accents.size();
  for(var p:f.beams()){
   if(!w.hasChunkAt(p)||!w.getBlockState(p).is(Blocks.LIGHT)||reveal<.98&&!drawCells.contains(key(p.getX(),p.getZ())))continue;
   var top=new Vec3(p.getX()+.5,p.getY()+.1,p.getZ()+.5);
   var bottom=new Vec3(top.x+(f.x()-top.x)*.085,f.deckY()+1.035,top.z+(f.z()-top.z)*.085);
   double phase=(p.getX()*31+p.getZ()*17)*.09;
   double spin=now*.008+phase;
   double pulse=.76+.24*Math.sin(now*.032+phase);
   int hiAlpha=Math.clamp((int)Math.round(78*pulse),24,110);
   int loAlpha=Math.clamp((int)Math.round(14*pulse),4,28);
   int high=(hiAlpha<<24)|0xb97dff;
   int low=(loAlpha<<24)|0x65d4ff;
   for(int i=0;i<4;i++){
    double a=spin+Math.PI*i/4,dx=Math.cos(a),dz=Math.sin(a);
    var side=new Vec3(dx,0,dz);var n=new Vec3(-dz,0,dx);
    accents.add(new Face(top.add(side.scale(-.62)),top.add(side.scale(.62)),bottom.add(side.scale(3.25)),bottom.add(side.scale(-3.25)),n,high,high,low,low));
   }
   int coreHi=(Math.clamp((int)Math.round(92*pulse),28,128)<<24)|0xf1e6ff;
   int coreLo=(Math.clamp((int)Math.round(8*pulse),2,20)<<24)|0x88dfff;
   for(int i=0;i<2;i++){
    double a=-spin*1.3+Math.PI*i/2,dx=Math.cos(a),dz=Math.sin(a);
    var side=new Vec3(dx,0,dz);var n=new Vec3(-dz,0,dx);
    accents.add(new Face(top.add(side.scale(-.24)),top.add(side.scale(.24)),bottom.add(side.scale(.95)),bottom.add(side.scale(-.95)),n,coreHi,coreHi,coreLo,coreLo));
   }
   pool(accents,w,bottom,5.8,f.deckY(),(Math.clamp((int)Math.round(138*pulse),64,175)<<24)|0xbe8bf8);
  }
  nativeBeamFaces=accents.size()-beamAt;

  // Raised lamp cull: 74^2 -> 180^2.
  int lamps=0;
  for(var p:f.lamps()){
   if(Vec3.atCenterOf(p).distanceToSqr(eye)>LAMP_CULL_SQ||!w.hasChunkAt(p)||!w.getBlockState(p).is(Blocks.AMETHYST_BLOCK))continue;
   lamps++;var top=Vec3.atCenterOf(p).add(0,.35,0);double size=.54;int c=0x4ab987ff;
   double phase=now*.023+Math.atan2(top.z-f.z(),top.x-f.x())*4;
   double brightness=.55+.45*Math.sin(phase);
   // Three nested points of a faceted lantern with a hammered metal lip.
   for(int k=0;k<6;k++){
    double a=k*Math.PI/3,b=a+Math.PI/3;
    Vec3 d0=new Vec3(Math.cos(a),0,Math.sin(a)),d1=new Vec3(Math.cos(b),0,Math.sin(b));
    Vec3 base=top.add(0,.19,0),tip=base.add(0,.67+brightness*.58,0);
    int gold=0xc6f4b77a,glass=((int)(105+120*brightness)<<24)|(k%2==0?0xc1abff:0x93d9ef);
    accents.add(new Face(base.add(d0.scale(.44)),base.add(d1.scale(.44)),
       tip.add(d1.scale(.055)),tip.add(d0.scale(.055)),d0,glass,glass,0xa7fff2d6,0xa7fff2d6));
    accents.add(new Face(base.add(d0.scale(.47)),base.add(d1.scale(.47)),
       base.add(d1.scale(.47)).add(0,.086,0),base.add(d0.scale(.47)).add(0,.086,0),d0,gold,gold,gold,gold));
   }
   for(int i=0;i<2;i++){var dir=i==0?new Vec3(1,0,0):new Vec3(0,0,1);var n=i==0?new Vec3(0,0,1):new Vec3(1,0,0);accents.add(new Face(top.add(dir.scale(-size)).add(0,-size,0),top.add(dir.scale(size)).add(0,-size,0),top.add(dir.scale(size)).add(0,size,0),top.add(dir.scale(-size)).add(0,size,0),n,c,c,c,c));}
   pool(accents,w,new Vec3(top.x,f.deckY()+1.025,top.z),4.0,f.deckY(),0x65ba8eff);
  }
  nativeLanterns=lamps;
  if(!accents.isEmpty())out.submitCustomGeometry(new PoseStack(),RenderTypes.entityTranslucentEmissive(WHITE),(m,b)->{for(var q:accents){lit(m,b,eye,q.a,q.n,q.ca,0,1);lit(m,b,eye,q.b,q.n,q.cb,1,1);lit(m,b,eye,q.c,q.n,q.cc,1,0);lit(m,b,eye,q.d,q.n,q.cd,0,0);}});
 }

 /** 4-layer counter-drifting parallax crack glow + animated crackling secondary hairline forks. */
 private static void crack(List<Face> out,List<Vec3> pts,double time,double scale,double seed,boolean forks){
  var down=new Vec3(0,-1,0);
  for(int i=1;i<pts.size();i++){
   var a=pts.get(i-1);var b=pts.get(i);if(!inside(a)||!inside(b)||!inside(a.lerp(b,.5)))continue;
   var d=b.subtract(a);double norm=Math.hypot(d.x,d.z);if(norm<.001)continue;
   var side=new Vec3(-d.z/norm,0,d.x/norm);
   double pulse=.86+.14*Math.sin(time*.026+i*.31);
   double counter=.88+.12*Math.sin(-time*.034+i*.47+seed);
   double w=(.22+.105*Math.sin(i*.87+seed))*scale;
   for(int layer=0;layer<4;layer++){
    double width=(layer==0?5.4:layer==1?2.65:layer==2?1.22:.48)*w;
    double drift=layer==0?Math.sin(time*.017+i*.19)*.22:layer==1?Math.sin(-time*.029+i*.37)*.11:layer==2?Math.sin(time*.052-i*.51)*.05:0.0;
    int alpha=switch(layer){
     case 0->Math.clamp((int)Math.round(78*pulse),20,115);
     case 1->Math.clamp((int)Math.round(168*counter),60,210);
     case 2->Math.clamp((int)Math.round(218*pulse),90,240);
     default->Math.clamp((int)Math.round(252*counter),160,255);
    };
    int rgb=switch(layer){
     case 0->0x4e1fb0;
     case 1->0xa938eb;
     case 2->0x6ae4ff;
     default->0xfff0ff;
    };
    int color=(alpha<<24)|rgb;
    var e=side.scale(width);var shift=side.scale(drift*scale);
    var o=new Vec3(0,-.005*layer,0);
    out.add(new Face(a.subtract(e).add(o).add(shift),b.subtract(e).add(o).add(shift),b.add(e).add(o).add(shift),a.add(e).add(o).add(shift),down,color,color,color,color));
   }
   // Crackling secondary hairline forks synced to now.
   if(forks&&i%14==5){
    double flash=Math.sin(time*.16+i*1.91+seed*4.0);
    if(flash>.32){
     double sign=(i/14)%2==0?1:-1;
     double amp=(flash-.32)/.68;
     var cur=a.lerp(b,.5);
     for(int seg=0;seg<4;seg++){
      double step=1.35+seg*.75;
      double jag=Math.sin(seed*7.1+i+seg*2.7+Math.floor(time*.25)*1.3)*1.15;
      var nxt=cur.add(side.scale(sign*step)).add(d.scale(jag/norm));
      if(!inside(nxt))break;
      var fd=nxt.subtract(cur);double fn=Math.hypot(fd.x,fd.z);if(fn<.001)break;
      var fs=new Vec3(-fd.z/fn,0,fd.x/fn).scale((.095-.016*seg)*amp+.018);
      int fc=(Math.clamp((int)Math.round(235*amp),40,255)<<24)|(seg==0?0xfff2ff:0x78e8ff);
      out.add(new Face(cur.subtract(fs).add(0,-.019,0),nxt.subtract(fs).add(0,-.019,0),nxt.add(fs).add(0,-.019,0),cur.add(fs).add(0,-.019,0),down,fc,fc,fc,fc));
      cur=nxt;
     }
    }
   }
  }
 }
 private static void pool(List<Face> out,ClientLevel w,Vec3 q,double radius,int deck,int color){int x=(int)Math.floor(q.x),z=(int)Math.floor(q.z);int extent=(int)Math.ceil(radius)+1;for(int a=x-extent;a<=x+extent;a++)for(int b=z-extent;b<=z+extent;b++){var pos=new BlockPos(a,deck,b);if(!w.hasChunkAt(pos)||!w.getBlockState(pos).isCollisionShapeFullBlock(w,pos)||!w.getBlockState(pos.above()).getCollisionShape(w,pos.above()).isEmpty())continue;int c0=poolColor(q,a,b,radius,color),c1=poolColor(q,a,b+1,radius,color),c2=poolColor(q,a+1,b+1,radius,color),c3=poolColor(q,a+1,b,radius,color);if((c0>>>24)+(c1>>>24)+(c2>>>24)+(c3>>>24)==0)continue;double y=deck+1.018;out.add(new Face(new Vec3(a,y,b),new Vec3(a,y,b+1),new Vec3(a+1,y,b+1),new Vec3(a+1,y,b),new Vec3(0,1,0),c0,c1,c2,c3));}}
 private static int poolColor(Vec3 q,double x,double z,double r,int color){double u=Math.max(0,1-Math.hypot(x-q.x,z-q.z)/r);return ((int)((color>>>24)*u*u)<<24)|(color&0xffffff);}
 private static void pos(PoseStack.Pose m,VertexConsumer b,Vec3 e,Vec3 p){b.addVertex(m,(float)(p.x-e.x),(float)(p.y-e.y),(float)(p.z-e.z));}
 private static void lit(PoseStack.Pose m,VertexConsumer b,Vec3 e,Vec3 p,Vec3 n,int c,float u,float v){b.addVertex(m,(float)(p.x-e.x),(float)(p.y-e.y),(float)(p.z-e.z)).setColor(c).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(m,(float)n.x,(float)n.y,(float)n.z);}
 public void onInitializeClient(){ClientPlayNetworking.registerGlobalReceiver(VaultFrame.ID,(f,ctx)->ctx.client().execute(()->accept(f)));ClientPlayConnectionEvents.JOIN.register((h,s,m)->clear());ClientPlayConnectionEvents.DISCONNECT.register((h,m)->clear());ClientTickEvents.END_CLIENT_TICK.register(VaultClient::tick);LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{var q=ctx.levelState();draw(ctx.submitNodeCollector(),q.cameraRenderState.pos,q.gameTime+q.worldPartialTicks);});}
}
