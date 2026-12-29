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
  var q=poses.get(s);if(q==null)return;double u=q.t,blend=eased(u/.18)*eased((1-u)/.12),a=Math.PI*2*eased((u-.08)/.82),rx=-1.24,lx=-.97,rz=.10,lz=-.09,ry=.03,ly=-.04,lean=.10,twist=0,headPitch=.10+.16*Math.sin(Math.PI*u),headYaw=0;
  switch(q.work.action()){
   case BrewWork.STIR->{
    a*=1.65;
    rx=-1.26+.34*Math.cos(a);ry=.24+.48*Math.sin(a);rz=.22+.20*Math.cos(a);
    lx=-.84+.10*Math.sin(a);ly=-.12-.14*Math.cos(a);lz=-.24;
    lean=.17+.04*Math.cos(a);twist=.14*Math.sin(a);headPitch=.22+.08*Math.cos(a);headYaw=.10*Math.sin(a);
   }
   case BrewWork.VALVE_OPEN,BrewWork.VALVE_CLOSE->{
    double z=Math.PI*eased((u-.12)/.77);if(q.work.action()==BrewWork.VALVE_CLOSE)z=Math.PI-z;
    double effort=Math.sin(z);double strain=.035*Math.sin(u*Math.PI*8)*effort;
    rx=-1.36+.48*effort+strain;lx=-1.36-.48*effort-strain;
    ry=.18+.46*Math.cos(z);ly=-.18-.46*Math.cos(z);
    rz=.22+.40*effort;lz=-.22-.40*effort;
    lean=.15+.08*effort;twist=.16*Math.cos(z);headPitch=.08+.12*effort;
   }
   case BrewWork.PRESS->{
    double lift=eased(u/.48),strike=eased((u-.50)/.14),rebound=eased((u-.66)/.22)*Math.sin(Math.PI*Math.clamp((u-.66)/.24,0,1));
    rx=-.84-1.55*lift+2.05*strike-.32*rebound;lx=rx+.14;
    ry=.08*lift-.12*strike;ly=-.08*lift+.12*strike;
    rz=.22-.08*strike;lz=-.22+.08*strike;
    lean=-.06*lift+.28*strike-.05*rebound;headPitch=-.14*lift+.34*strike;
   }
   case BrewWork.POUR->{
    double tip=eased((u-.08)/.38)*(1-.25*eased((u-.82)/.18));
    rx=-1.14-.52*tip;ry=.22*tip;rz=.18+.96*tip;
    lx=-1.26-.14*tip;ly=-.34;lz=-.18;
    lean=.20*tip+.06;twist=-.10*tip;headPitch=.24*tip+.08;
   }
   case BrewWork.BOTTLE->{
    double dip=Math.sin(Math.PI*u);
    rx=-.94-.36*dip;ry=.14*dip;rz=.20+.12*dip;
    lx=-1.26+.08*dip;ly=-.22;lz=-.33;
    lean=.15+.05*dip;headPitch=.22*dip+.08;
   }
   case BrewWork.SCRAPE->{
    double saw=Math.sin(2.5*a),pass=Math.cos(2.5*a);
    rx=-.96+.32*saw;ry=.24+.28*pass;rz=.18+.14*saw;
    lx=-.92-.10*saw;ly=-.18;lz=-.20;
    lean=.20+.04*Math.abs(saw);twist=.16*pass;headPitch=.30+.06*saw;headYaw=.12*pass;
   }
   default->{
    double toss=Math.sin(Math.PI*u);
    rx=-.90-.74*toss;lx=-1.00-.34*toss;rz=.18+.38*toss;lz=-.16-.18*toss;
    lean=.12+.06*toss;headPitch=-.06*toss+.12;
   }
  }
  right.xRot=mix(right.xRot,rx,blend);left.xRot=mix(left.xRot,lx,blend);
  right.yRot=mix(right.yRot,ry,blend);left.yRot=mix(left.yRot,ly,blend);
  right.zRot=mix(right.zRot,rz,blend);left.zRot=mix(left.zRot,lz,blend);
  body.xRot=mix(body.xRot,lean,blend);body.yRot=mix(body.yRot,twist,blend);
  head.xRot=mix(head.xRot,headPitch,blend*.55);head.yRot=mix(head.yRot,headYaw,blend*.45);
 }
 static float mix(float from,double to,double f){return(float)(from+(to-from)*f);}
}
