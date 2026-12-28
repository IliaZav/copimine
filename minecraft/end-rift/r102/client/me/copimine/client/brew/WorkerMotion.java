package me.copimine.client.brew;
import java.util.*;import net.minecraft.client.Minecraft;import net.minecraft.client.model.geom.ModelPart;import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;import net.minecraft.core.BlockPos;import net.minecraft.world.entity.animal.golem.CopperGolem;import me.copimine.fabric.brew.BrewWork;
/** Only alters authenticated server-cued worker gestures; ordinary vanilla golems retain their vanilla animation. */
public final class WorkerMotion{
 private WorkerMotion(){}
 static final Map<Integer,BrewWork> cues=new HashMap<>();
 private record Sample(BrewWork work,double t){}
 private static final Map<CopperGolemRenderState,Sample> poses=new WeakHashMap<>();
 public static void accept(BrewWork w){if(w.action()==BrewWork.CANCEL)cues.remove(w.entity());else if(w.action()>=1&&w.action()<=BrewWork.SCRAPE&&(cues.size()<512||cues.containsKey(w.entity())))cues.put(w.entity(),w);}
 public static void clear(){cues.clear();poses.clear();}
 static void tick(long now){cues.values().removeIf(w->now>w.start()+w.length()+2||now+5<w.start());}
 static double unit(BrewWork c,double now){return Math.clamp((now-c.start())/c.length(),0,1);}
 static double eased(double f){f=Math.clamp(f,0,1);return f*f*(3-2*f);}
 public static void extract(CopperGolem g,CopperGolemRenderState s,float partial){var w=cues.get(g.getId());if(w==null){poses.remove(s);return;}var t=unit(w,g.level().getGameTime()+partial);poses.put(s,new Sample(w,t));}
 static double wheel(BlockPos station,double now,double nativeAngle){for(var c:cues.values())if(c.station().equals(station)&&(c.action()==BrewWork.VALVE_OPEN||c.action()==BrewWork.VALVE_CLOSE)){double a=Math.PI*eased((unit(c,now)-.12)/.77);return c.action()==BrewWork.VALVE_OPEN?a:Math.PI-a;}return nativeAngle;}
 public static void pose(CopperGolemRenderState s,ModelPart left,ModelPart right,ModelPart head,ModelPart body){
  var q=poses.get(s);if(q==null)return;double u=q.t,blend=eased(u/.18)*eased((1-u)/.12),a=Math.PI*2*eased((u-.08)/.82),rx=-1.24,lx=-.97,rz=.10,lz=-.09,ry=.03,ly=-.04,lean=.10;
  switch(q.work.action()){
   case BrewWork.STIR->{a*=1.6;rx=-1.24+.32*Math.cos(a);ry=.22+.45*Math.sin(a);rz=.20+.18*Math.cos(a);lx=-.82+.08*Math.sin(a);lz=-.22;lean=.16;}
   case BrewWork.VALVE_OPEN,BrewWork.VALVE_CLOSE->{double z=Math.PI*eased((u-.12)/.77);if(q.work.action()==BrewWork.VALVE_CLOSE)z=Math.PI-z;rx=-1.35+.46*Math.sin(z);lx=-1.35-.46*Math.sin(z);ry=.18+.45*Math.cos(z);ly=-.18-.45*Math.cos(z);rz=.21+.38*Math.sin(z);lz=-.21+.38*Math.sin(z);lean=.14+.06*Math.sin(z);}
   case BrewWork.PRESS->{double lift=eased(u/.51),strike=eased((u-.55)/.27);rx=-.82-1.42*lift+1.86*strike;lx=rx+.12;rz=.20;lz=-.20;lean=.04+.20*strike;}
   case BrewWork.POUR->{double tip=eased((u-.08)/.40);rx=-1.16-.46*tip;rz=.18+.91*tip;lx=-1.26;ly=-.32;lean=.18;}
   case BrewWork.BOTTLE->{rx=-.94-.32*Math.sin(Math.PI*u);rz=.20;lx=-1.25;lz=-.33;lean=.14;}
   case BrewWork.SCRAPE->{rx=-.94+.28*Math.sin(2*a);ry=.22+.23*Math.cos(2*a);lx=-.94;lean=.17;}
   default->{rx=-.92-.68*Math.sin(Math.PI*u);lx=-1.02-.29*Math.sin(Math.PI*u);rz=.18+.36*Math.sin(Math.PI*u);lean=.12;}
  }
  right.xRot=mix(right.xRot,rx,blend);left.xRot=mix(left.xRot,lx,blend);right.yRot=mix(right.yRot,ry,blend);left.yRot=mix(left.yRot,ly,blend);right.zRot=mix(right.zRot,rz,blend);left.zRot=mix(left.zRot,lz,blend);body.xRot=mix(body.xRot,lean,blend);head.xRot=mix(head.xRot,.10+.16*Math.sin(Math.PI*u),blend*.45);
 }
 static float mix(float from,double to,double f){return(float)(from+(to-from)*f);}
}
