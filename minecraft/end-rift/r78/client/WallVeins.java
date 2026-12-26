package me.copimine.ivlight;

import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import me.copimine.fabric.SealSceneFrame;

/** Sparse, locally projected End-infection veins on loaded, actual dark masonry walls.
 * Nothing is placed or teleported. Revalidates supporting masonry and skips openings/obstructions.
 * Incremental projection: three sectors per client tick, 18 total, at most 864 accepted ribbons. */
final class WallVeins{
 record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal,int tint,BlockPos start,BlockPos middle,BlockPos end){}
 private record Contact(Vec3 p,Direction face,BlockPos support){}
 private static final int SECTORS=18, LIMIT=864;
 private static final double CULL_DIST_SQ=180.0*180.0;
 private static volatile List<Face> finished=List.of();private static final ArrayList<Face> working=new ArrayList<>();
 private static int cursor;private static long next;
 static void clear(){finished=List.of();working.clear();cursor=0;next=0;}
 private static boolean masonry(ClientLevel w,BlockPos pos){if(!w.hasChunkAt(pos))return false;var s=w.getBlockState(pos);return (s.is(Blocks.DEEPSLATE_TILES)||s.is(Blocks.DEEPSLATE_BRICKS)||s.is(Blocks.POLISHED_DEEPSLATE)||s.is(Blocks.BLACKSTONE)||s.is(Blocks.POLISHED_BLACKSTONE_BRICKS))&&s.isCollisionShapeFullBlock(w,pos);}
 private static int pulseTint(int base,double now,double phase){
  int a=(base>>>24)&255;
  double pulse=.84+.16*Math.sin(now*.026+phase);
  int pa=Math.clamp((int)Math.round(a*pulse),0,255);
  return (pa<<24)|(base&0x00ffffff);
 }
 static List<Face> visible(ClientLevel w,Vec3 eye){
  double now=w.getGameTime();
  var out=new ArrayList<Face>(finished.size());
  for(var f:finished){
   if(f.a.distanceToSqr(eye)>=CULL_DIST_SQ)continue;
   if(!masonry(w,f.start)||!masonry(w,f.middle)||!masonry(w,f.end))continue;
   double phase=(f.a.x*.09+f.a.z*.09+f.a.y*.13);
   int pulsed=pulseTint(f.tint,now,phase);
   out.add(pulsed==f.tint?f:new Face(f.a,f.b,f.c,f.d,f.normal,pulsed,f.start,f.middle,f.end));
  }
  return out;
 }
 static void tick(ClientLevel w,SealSceneFrame f,long now){
  if(f.radius()<28||f.radius()>96||f.ceilingY()-f.arenaY()<16){clear();return;}
  if(now<next)return;
  for(int n=0;n<3&&cursor<SECTORS;n++,cursor++)project(w,f,cursor);
  if(cursor==SECTORS){finished=List.copyOf(working);working.clear();cursor=0;next=now+36;}
 }
 private static Contact wall(ClientLevel w,SealSceneFrame f,double angle,double side,double y){
  Vec3 normal=new Vec3(Math.cos(angle),0,Math.sin(angle)),tangent=new Vec3(-normal.z,0,normal.x);
  Vec3 c=new Vec3(f.arenaX(),y,f.arenaZ()).add(tangent.scale(side));
  Vec3 inner=c.add(normal.scale(f.radius()-5)),outer=c.add(normal.scale(f.radius()+2));
  if(!w.hasChunkAt(BlockPos.containing(inner))||!w.hasChunkAt(BlockPos.containing(outer)))return null;
  var hit=w.clip(new ClipContext(inner,outer,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
  if(hit.getType()!=HitResult.Type.BLOCK||hit.getDirection().getAxis()==Direction.Axis.Y||!masonry(w,hit.getBlockPos()))return null;
  var d=hit.getDirection();var n=new Vec3(d.getStepX(),d.getStepY(),d.getStepZ());
  if(n.dot(normal)>-.14)return null; // actual inward-facing wall only
  return new Contact(hit.getLocation().add(n.scale(.027)),d,hit.getBlockPos().immutable());
 }
 private static int lerpRgb(int c0,int c1,double t){
  double u=Math.clamp(t,0.0,1.0);
  int r0=(c0>>>16)&255,g0=(c0>>>8)&255,b0=c0&255;
  int r1=(c1>>>16)&255,g1=(c1>>>8)&255,b1=c1&255;
  return (Math.clamp((int)Math.round(r0+(r1-r0)*u),0,255)<<16)
      |(Math.clamp((int)Math.round(g0+(g1-g0)*u),0,255)<<8)
      |Math.clamp((int)Math.round(b0+(b1-b0)*u),0,255);
 }
 /** 3-tier color ramp: deep violet (low) -> lilac (mid) -> bright magenta (near ceilingY). */
 private static int tierRgb(double ratio,boolean core){
  double h=Math.clamp(ratio,0.0,1.0);
  if(core)return h<.5?lerpRgb(0x6c2fc4,0xc48cff,h*2.0):lerpRgb(0xc48cff,0xff6ee2,(h-.5)*2.0);
  return h<.5?lerpRgb(0x2f1168,0x6427a8,h*2.0):lerpRgb(0x6427a8,0x9e34c2,(h-.5)*2.0);
 }
 private static void project(ClientLevel w,SealSceneFrame f,int i){
  if(working.size()>=LIMIT-48)return;
  var r=new Random(f.seed()^((long)i*0x9E3779B97F4A7C15L));double angle=2*Math.PI*i/SECTORS+(r.nextDouble()-.5)*.11;
  double height=f.ceilingY()-f.arenaY(),base=f.arenaY()+Math.max(7,height*(.16+r.nextDouble()*.22));
  double maxY=Math.min(f.ceilingY()-2.5,base+height*(.32+r.nextDouble()*.18));
  double[] xs=new double[9],ys=new double[9];xs[0]=(r.nextDouble()-.5)*1.5;ys[0]=base;
  for(int j=1;j<9;j++){xs[j]=Math.clamp(xs[j-1]+(r.nextDouble()-.5)*1.8,-3.1,3.1);ys[j]=base+(maxY-base)*j/8;}
  for(int j=0;j<8;j++){
   segment(w,f,angle,xs[j],ys[j],xs[j+1],ys[j+1],.11+r.nextDouble()*.13);
   if(j==1||j==3||j==5||j==6){
    double side=xs[j]+(r.nextBoolean()?-1:1)*(1.1+r.nextDouble()*1.45),y=ys[j]+.9+r.nextDouble()*1.9;
    segment(w,f,angle,xs[j],ys[j],side,y,.065+r.nextDouble()*.065);
   }
  }
 }
 private static void segment(ClientLevel w,SealSceneFrame f,double angle,double x0,double y0,double x1,double y1,double width){
  if(working.size()+2>LIMIT)return;
  var a=wall(w,f,angle,x0,y0);var b=wall(w,f,angle,x1,y1);var mid=wall(w,f,angle,(x0+x1)*.5,(y0+y1)*.5);
  if(a==null||b==null||mid==null||a.face!=b.face||a.face!=mid.face)return;
  var n=new Vec3(a.face.getStepX(),0,a.face.getStepZ());var ab=b.p.subtract(a.p);
  if(ab.lengthSqr()<.12||ab.lengthSqr()>25||Math.abs(ab.dot(n))>.04||mid.p.distanceToSqr(a.p.lerp(b.p,.5))>.035)return;
  double ratio=((y0+y1)*.5-f.arenaY())/Math.max(1.0,f.ceilingY()-f.arenaY());
  int haloCol=(Math.clamp((int)Math.round(98+42*Math.clamp(ratio,0,1)),72,150)<<24)|tierRgb(ratio,false);
  int coreCol=(Math.clamp((int)Math.round(212+38*Math.clamp(ratio,0,1)),180,252)<<24)|tierRgb(ratio,true);
  var sideways=ab.normalize().cross(n).scale(width);var end=sideways.scale(.42);
  working.add(new Face(a.p.add(sideways.scale(2)),b.p.add(end.scale(2)),b.p.subtract(end.scale(2)),a.p.subtract(sideways.scale(2)),n,haloCol,a.support,mid.support,b.support));
  var inset=n.scale(.012);var start=a.p.add(inset);var finish=b.p.add(inset);
  working.add(new Face(start.add(sideways.scale(.50)),finish.add(end.scale(.50)),finish.subtract(end.scale(.50)),start.subtract(sideways.scale(.50)),n,coreCol,a.support,mid.support,b.support));
 }
}
