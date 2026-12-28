package me.copimine.client;
import java.lang.ref.WeakReference;import java.util.*;import java.util.function.Predicate;
import me.copimine.fabric.OverloadSceneFrame;import me.copimine.fabric.RiftMobs;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.core.BlockPos;import net.minecraft.core.particles.ParticleTypes;import me.copimine.client.InfernoMeshes.*;
/** One existing authoritative scene, stretched on the server without changing the wire or gameplay masks. */
public final class PhaseThreeScenery{
 private record Seat(WeakReference<ClientLevel> world,OverloadSceneFrame frame,long received){} private static volatile Seat seat;
 private record Rib(P a,P b){} private record Roof(WeakReference<ClientLevel> world,long scene,long tick,List<OverloadSceneMeshes.Vent> vents,List<Rib> ribs,Set<OverloadSceneMeshes.Vent> wide){} private static Roof roof;private static long particleTick=Long.MIN_VALUE;
 static void accepted(OverloadSceneFrame frame,ClientLevel world){if(frame.mode()==OverloadSceneFrame.CLEAR){clearSeat();return;}var old=seat;if(old==null||old.world().get()!=world||old.frame().sceneId()!=frame.sceneId()||!old.frame().vents().equals(frame.vents())){roof=null;particleTick=Long.MIN_VALUE;}seat=new Seat(new WeakReference<>(world),frame,world.getGameTime());}
 static void clearSeat(){seat=null;roof=null;particleTick=Long.MIN_VALUE;}
 private static RiftMobs.Guardian guardian(OverloadSceneFrame frame){var m=Minecraft.getInstance();if(m==null||m.level==null)return null;var mob=m.level.getEntity(frame.bossId());return mob instanceof RiftMobs.Guardian g&&g.phase()==2?g:null;}
 static boolean extended(){var s=seat;var m=Minecraft.getInstance();if(m==null||s==null||s.world().get()!=m.level||s.frame().mode()!=OverloadSceneFrame.INTRO)return false;var g=guardian(s.frame());return g!=null&&g.cast()==27&&g.castTicks()>144;}
 static double clock(double raw,OverloadSceneFrame f,boolean ambient){if(ambient)return raw;var g=guardian(f);if(g!=null&&g.castTicks()<=144)return raw;return f.age()+Math.max(0,Math.min(25,raw-f.age()))*.2;}
 static float realIntroAge(float fallback,int duration){if(duration<=144)return fallback;var s=seat;var m=Minecraft.getInstance();if(m==null||s==null||s.world().get()!=m.level||s.frame().mode()!=OverloadSceneFrame.INTRO)return Math.clamp(fallback,0,720);double elapsed=Math.clamp(m.level.getGameTime()-s.received()+Math.max(0,fallback-Math.floor(fallback)),0,25);return (float)Math.clamp((s.frame().age()+elapsed*.2)*5,0,720);}
 public static int tint(Material material,int original){int a=original&0xff000000;if(material==Material.BASALT)return a|0xf4eee8;return a|0xfff3e8;}
 private static double ease(double x){x=Math.clamp(x,0,1);return x*x*(3-2*x);}
 private static int rgba(int rgb,double a){return ((int)Math.round(Math.clamp(a,0,1)*255)<<24)|(rgb&0xffffff);}
 private static P p(double x,double y,double z){return new P(x,y,z);} private static P add(P p,double x,double y,double z){return new P(p.x()+x,p.y()+y,p.z()+z);}
 private static void quad(OverloadSceneMeshes.Sink s,P a,P b,P c,P d,Material m,int col){s.quad(0,a,b,c,d,m,col);}
 private static P top(OverloadSceneMeshes.Vent v){return p(v.x()+.5,(v.y16()+v.clear16())/16.-.23,v.z()+.5);}
 private static boolean loadedClear(ClientLevel world,P pos,double half,double vertical){int minX=(int)Math.floor(pos.x()-half),maxX=(int)Math.floor(pos.x()+half),minZ=(int)Math.floor(pos.z()-half),maxZ=(int)Math.floor(pos.z()+half),minY=(int)Math.floor(pos.y()-vertical),maxY=(int)Math.floor(pos.y()+vertical);for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)for(int y=minY;y<=maxY;y++){var block=new BlockPos(x,y,z);if(!world.hasChunkAt(block))return false;var bs=world.getBlockState(block);if(!bs.getFluidState().isEmpty()||!bs.getCollisionShape(world,block).isEmpty())return false;}return true;}
 private static boolean wideFlue(ClientLevel world,OverloadSceneMeshes.Vent v){P t=top(v);double lo=Math.max(v.y16()/16.+2.6,t.y()-(v.clear16()/16.)*.72);for(double y=t.y()-.35;y>=lo-.3;y-=.6)if(!loadedClear(world,p(t.x(),y,t.z()),1.12,.32))return false;return true;}
 static List<Rib> planRibs(List<OverloadSceneMeshes.Vent> vents,Predicate<P> safe){var tops=new ArrayList<P>();for(var v:vents)if(v.valid()&&v.clear16()>=128)tops.add(top(v));if(tops.size()<3)return List.of();double mx=tops.stream().mapToDouble(P::x).average().orElse(0),mz=tops.stream().mapToDouble(P::z).average().orElse(0);tops.sort(Comparator.comparingDouble(a->Math.atan2(a.z()-mz,a.x()-mx)));var ribs=new ArrayList<Rib>();for(int i=0;i<tops.size();i++){P a=tops.get(i),b=tops.get((i+1)%tops.size());double y=Math.min(a.y(),b.y())-.38;P start=p(a.x(),y,a.z()),end=p(b.x(),y,b.z());double dx=end.x()-start.x(),dz=end.z()-start.z(),len=Math.hypot(dx,dz);if(len<2||len>26)continue;int n=Math.max(2,(int)Math.ceil(len/.65));boolean valid=true;for(int k=0;k<=n;k++){double t=k/(double)n;if(!safe.test(p(start.x()+dx*t,y,start.z()+dz*t))){valid=false;break;}}if(valid)ribs.add(new Rib(start,end));}return List.copyOf(ribs);}
 private static Roof currentRoof(List<OverloadSceneMeshes.Vent> vents){var m=Minecraft.getInstance();var s=seat;if(m==null||s==null||s.world().get()!=m.level||m.level==null)return null;var w=m.level;long now=w.getGameTime();if(roof==null||roof.world().get()!=w||roof.scene()!=s.frame().sceneId()||now-roof.tick()>20||!roof.vents().equals(vents)){var wide=new HashSet<OverloadSceneMeshes.Vent>();for(var v:vents)if(v.valid()&&v.clear16()>=64&&wideFlue(w,v))wide.add(v);roof=new Roof(new WeakReference<>(w),s.frame().sceneId(),now,List.copyOf(vents),planRibs(vents,p->loadedClear(w,p,1.08,.44)),Set.copyOf(wide));}return roof;}
 /** Broad dark forge arches with a glowing molten channel, clipped to verified loaded air. */
 private static void rib(Rib r,double power,double time,OverloadSceneMeshes.Sink sink){P a=r.a(),b=r.b();double dx=b.x()-a.x(),dz=b.z()-a.z(),len=Math.hypot(dx,dz);if(len<.01)return;double nx=-dz/len,nz=dx/len;int n=Math.max(2,(int)Math.ceil(len/2.5));for(int i=0;i<n;i++){double f=i/(double)n,g=(i+1)/(double)n;P x=add(a,dx*f,0,dz*f),z=add(a,dx*g,0,dz*g);double h=.32,w=.94;
  quad(sink,add(x,-nx*w,-h,-nz*w),add(x,nx*w,-h,nz*w),add(z,nx*w,-h,nz*w),add(z,-nx*w,-h,-nz*w),Material.BASALT,rgba(0xb9a6a0,.98*power));quad(sink,add(x,-nx*w,-h,-nz*w),add(z,-nx*w,-h,-nz*w),add(z,-nx*w,h,-nz*w),add(x,-nx*w,h,-nz*w),Material.BASALT,rgba(0x9b8583,.95*power));quad(sink,add(x,nx*w,-h,nz*w),add(x,nx*w,h,nz*w),add(z,nx*w,h,nz*w),add(z,nx*w,-h,nz*w),Material.BASALT,rgba(0xa58d88,.95*power));double gl=.53+.10*Math.sin(i*1.7+time*.10);quad(sink,add(x,-nx*gl,-h-.012,-nz*gl),add(x,nx*gl,-h-.012,nz*gl),add(z,nx*gl,-h-.012,nz*gl),add(z,-nx*gl,-h-.012,-nz*gl),Material.FLAME,rgba(0xffdf82,.98*power));}}
 private static void flue(OverloadSceneMeshes.Vent v,boolean wide,double age,boolean ambient,OverloadSceneMeshes.Sink sink){if(!v.valid()||v.clear16()<64)return;double q=ambient?1:ease((age-37-v.style()*3)/66),pulse=.82+.17*Math.sin(age*.16+v.style()*1.7);if(q<.02)return;double x=v.x()+.5,z=v.z()+.5,floor=v.y16()/16.,hi=(v.y16()+v.clear16())/16.-.43;double lo=Math.max(floor+2.6,hi-(hi-floor)*.72*q);if(hi-lo<.15)return;double w=wide?.98:.43;int skin=rgba(0xc5aaa0,q*.97),core=rgba(0xffd18a,q*pulse);
  for(double y:new double[]{hi,lo})quad(sink,p(x-w,y,z-w),p(x+w,y,z-w),p(x+w,y,z+w),p(x-w,y,z+w),Material.BASALT,skin);
  for(int side=0;side<4;side++){double a=side*Math.PI/2,dx=Math.cos(a),dz=Math.sin(a),nx=-dz,nz=dx;double cy=lo;for(int j=0;j<4;j++){double top=lo+(hi-lo)*(j+1)/4.;double n=w*.91;P b=p(x+dx*n,cy,z+dz*n),t=p(x+dx*n,top,z+dz*n);quad(sink,add(b,nx*w,0,nz*w),add(b,-nx*w,0,-nz*w),add(t,-nx*w,0,-nz*w),add(t,nx*w,0,nz*w),Material.BASALT,skin);double low=cy+.12,high=top-.12;if(high>low){P m0=p(x+dx*(n+.008),low,z+dz*(n+.008)),m1=p(x+dx*(n+.008),high,z+dz*(n+.008));double m=w*.66;quad(sink,add(m0,nx*m,0,nz*m),add(m0,-nx*m,0,-nz*m),add(m1,-nx*m,0,-nz*m),add(m1,nx*m,0,nz*m),Material.FLAME,core);}cy=top;}}
 }
 private static void particles(List<OverloadSceneMeshes.Vent> vents,double age,boolean ambient){
  var m=Minecraft.getInstance();if(m==null||m.level==null)return;
  if(!ambient&&age<45)return;
  long time=m.level.getGameTime();
  if(time==particleTick)return;
  // Emit every 2t during INTRO (t >= 45), every 4t during ambient.
  if(time%(!ambient?2:4)!=0)return;
  particleTick=time;
  double realAge=(!ambient&&extended())?age*5.0:age;
  boolean releaseBurst=!ambient&&realAge>=334.0&&realAge<=358.0;
  int count=0;
  for(var v:vents){
   if(count++>=8)break;
   if(v.clear16()<64)continue;
   P t=top(v);
   double ph=time*.21+v.style()*1.7;
   double rx=Math.cos(ph),rz=Math.sin(ph);
   // Swirling FLAME vortex rising/curling near the vent rim.
   m.level.addParticle(ParticleTypes.FLAME,t.x()+.32*rx,t.y()-.28,t.z()+.32*rz,-rz*.045,-.055,rx*.045);
   // LARGE_SMOKE + ASH plume.
   if((time+v.style())%4==0||releaseBurst){
    m.level.addParticle(ParticleTypes.LARGE_SMOKE,t.x()+.18*rz,t.y()-.12,t.z()+.18*rx,.012*rx,.045,.012*rz);
    m.level.addParticle(ParticleTypes.ASH,t.x()+.42*rx,t.y()-.24,t.z()+.42*rz,0,.02,0);
   }
   if((time+v.style())%3==0)m.level.addParticle(ParticleTypes.DRIPPING_LAVA,t.x(),t.y()-.14,t.z(),0,0,0);
   // Tick-340 release climax burst: FLAME vortex ring + LAVA shower + billowing plume.
   if(releaseBurst){
    for(int k=0;k<3;k++){
     double a=ph+k*(Math.PI*2/3);
     double dx=Math.cos(a),dz=Math.sin(a);
     m.level.addParticle(ParticleTypes.FLAME,t.x()+.55*dx,t.y()-.40,t.z()+.55*dz,-dz*.14,.09,dx*.14);
    }
    m.level.addParticle(ParticleTypes.LAVA,t.x()+.2*rx,t.y()-.22,t.z()+.2*rz,rx*.14,.16,rz*.14);
    m.level.addParticle(ParticleTypes.LARGE_SMOKE,t.x(),t.y()-.08,t.z(),0,.11,0);
   }
  }
 }
 /** Updates at extraction before the real HUD; only the recipient of the current native scene with its live guardian is eligible. */
 public static final net.minecraft.resources.Identifier HEAT_PASS=net.minecraft.resources.Identifier.fromNamespaceAndPath("copimine","forge_heat");
 public static float shaderGain,shaderTime;private static boolean wasHeat;private static ClientLevel rampWorld;private static int rampBoss=-1;private static double lastHeatTime;private static float smoothGain;
 public static void updateHeat(net.minecraft.client.renderer.GameRenderer renderer,float delta,boolean draw){
 var list=renderer.gameRenderState().requestedPostEffects;var m=Minecraft.getInstance();var s=seat;float wanted=0;boolean owns=false;double now=0;
 if(draw&&s!=null&&m!=null&&m.level!=null&&s.world().get()==m.level&&m.player!=null&&m.getCameraEntity()==m.player&&m.player.isAlive()&&!m.player.isSpectator()){
 var f=s.frame();now=m.level.getGameTime()+Math.clamp(delta,0f,1f);long dt=m.level.getGameTime()-s.received();double d=m.player.distanceToSqr(f.originX(),m.player.getY(),f.originZ());
 if(guardian(f)!=null&&dt>=0&&dt<125&&d<Math.pow(f.arenaRadius()+2,2)){
 owns=true;if(rampWorld!=m.level||rampBoss!=f.bossId()){smoothGain=0;rampWorld=m.level;rampBoss=f.bossId();lastHeatTime=now-1;}
 double level=f.mode()==OverloadSceneFrame.AMBIENT?1:ease((f.age()+Math.min(25,dt)*.2-15)/85);
 wanted=(float)(level*m.options.screenEffectScale().get()*Math.clamp((125.-dt)/30.,0,1));}}
 if(owns){double elapsed=Math.clamp(now-lastHeatTime,0.,6.);smoothGain+=(wanted-smoothGain)*(float)(1.-Math.exp(-elapsed*.24));lastHeatTime=now;shaderGain=Math.clamp(smoothGain,0f,1f);shaderTime=(float)((now%48000.)*.044);}
 else{rampWorld=null;rampBoss=-1;smoothGain=shaderGain=shaderTime=0;}
 if(shaderGain>.001f){if(!list.contains(HEAT_PASS))list.add(HEAT_PASS);}else list.remove(HEAT_PASS);
 boolean current=shaderGain>.001f;if(wasHeat!=current&&Boolean.getBoolean("copimine.qa.furnaceHeat"))System.out.println("FURNACE_HEAT_NATIVE requested="+current+" active="+list.contains(HEAT_PASS));wasHeat=current;
 }
 static void emit(OverloadSceneMeshes.Origin origin,List<OverloadSceneMeshes.Vent> vents,long seed,double age,boolean ambient,int quality,P camera,OverloadSceneMeshes.Sink sink){if(origin==null||!origin.valid()||vents==null||vents.size()>8||camera==null||!Double.isFinite(age)||age<0)return;if(!ambient)OverloadSceneMeshes.emit(origin,List.of(),seed,age,false,quality,camera,(i,a,b,c,d,m,col)->{if(m!=Material.BASALT||Math.abs(a.y()-c.y())>.045)sink.quad(i,a,b,c,d,m,col);});/* The approved architecture is real signed blocks. Do not draw old hanging braziers or ghost ribs over it. */particles(vents,age,ambient);}
}
