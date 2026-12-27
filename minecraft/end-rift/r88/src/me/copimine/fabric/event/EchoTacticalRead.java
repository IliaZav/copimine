package me.copimine.fabric.event;
import java.util.*;import me.copimine.fabric.RiftMobs;import net.minecraft.server.level.ServerPlayer;import net.minecraft.sounds.SoundEvents;import net.minecraft.tags.ItemTags;import net.minecraft.world.item.Items;import net.minecraft.world.phys.Vec3;
/** Sight-limited, fallible memory for one duel. No ghost, inventory mutation, reading inputs, or foreign target lookup. */
public final class EchoTacticalRead{
 private static final Map<EchoDuel,Read> reads=new WeakHashMap<>();
 private static final ThreadLocal<Boolean> nextGuardEligible=new ThreadLocal<>();
 private static final class Read{long last=Long.MIN_VALUE,readyAt=Long.MAX_VALUE,until;Vec3 pos,motion=Vec3.ZERO;double vy,confidence;Vec3 acceleration=Vec3.ZERO;int stable,threat,serial,alertedSerial=-1;long coolUntil;boolean willing;}
 public static double stronger(double old){return Double.isFinite(old)?Math.min(1024,old+10):old;}
 public static void setGuardEligible(boolean ok){nextGuardEligible.set(ok);}
 private static Vec3 flat(Vec3 v){return new Vec3(v.x,0,v.z);}private static double clamp(double x,double m){return Math.max(-m,Math.min(x,m));}
 public static void sense(EchoDuel duel,RiftMobs.Echo echo,ServerPlayer p,long now){
  Boolean pending=nextGuardEligible.get();
  if(pending!=null)nextGuardEligible.remove();
  double d=flat(echo.position().subtract(p.position())).length();
  boolean ok=pending!=null?pending:(d>=2.4&&d<=4.2);
  sense(duel,echo,p,now,ok);
 }
 public static void sense(EchoDuel duel,RiftMobs.Echo echo,ServerPlayer p,long now,boolean guardOk){
  nextGuardEligible.remove();
  Read r=reads.computeIfAbsent(duel,k->new Read());if(r.last==now)return;
  boolean visible=echo.level()==p.level()&&p.isAlive()&&!p.isSpectator()&&echo.hasLineOfSight(p);Vec3 pos=p.position();
  long dt=r.last!=Long.MIN_VALUE?now-r.last:Long.MAX_VALUE;
  boolean contiguous=dt>=1&&dt<=2&&r.pos!=null&&pos.distanceToSqr(r.pos)<2.25*dt*dt;
  Vec3 delta=contiguous&&visible?flat(pos.subtract(r.pos)).scale(1.0/dt):Vec3.ZERO;
  double dy=contiguous&&visible?(pos.y-r.pos.y)/dt:0;
  if(!contiguous||!visible||delta.lengthSqr()<.001){r.stable=0;r.motion=Vec3.ZERO;r.vy=0;r.confidence=0;r.acceleration=Vec3.ZERO;}else{
    double match=r.motion.lengthSqr()>.0004?r.motion.normalize().dot(delta.normalize()):0;
    r.acceleration=match>.77?delta.subtract(r.motion).scale(.32).add(r.acceleration.scale(.46)):Vec3.ZERO;
    r.confidence=match>.85?Math.min(1,r.confidence+.125):Math.max(0,r.confidence-.48);
    r.stable=match>.77?Math.min(15,r.stable+1):0;r.motion=match<.05?delta:r.motion.scale(.66).add(delta.scale(.34));
    if(!p.onGround()&&Math.abs(dy)<.9)r.vy=r.vy*.55+dy*.45;else r.vy=0;
  }
  r.last=now;r.pos=visible?pos:null;if(!visible){r.threat=0;r.willing=false;r.readyAt=Long.MAX_VALUE;return;}
  Vec3 toward=flat(echo.position().subtract(pos));double d=toward.length();var n=d>.01?toward.scale(1/d):Vec3.ZERO;
  var facing=flat(p.getViewVector(1)).normalize();boolean facingEcho=facing.dot(n)>.46;
  boolean axe=p.getMainHandItem().is(ItemTags.AXES);boolean drawing=p.isUsingItem()&&(p.getUseItem().is(Items.BOW)||p.getUseItem().is(Items.CROSSBOW));
  int k=!facingEcho||d>12?0:drawing?3:axe?0:(!p.onGround()&&p.getDeltaMovement().y<-.045&&d<4.6)?2:(d<5.4&&p.isSprinting()&&delta.dot(n)>.065)?1:0;
  // Do not perpetually block a held bow. A second read costs a real recovery window.
  if(k==3&&r.threat==3&&now>r.until+23)r.threat=0;
  if(k!=r.threat){r.threat=k;r.serial++;int noise=Math.floorMod(echo.getUUID().hashCode()^p.getUUID().hashCode()^(r.serial*1009),31);
    r.readyAt=now+2+noise%4;r.until=r.readyAt+(k==3?17:9);r.willing=k!=0&&noise%6!=0&&now>=r.coolUntil;
    if(r.willing)r.coolUntil=r.readyAt+14;
  }
  if(guardOk&&r.willing&&r.threat!=0&&now>=r.readyAt-3&&now<=r.readyAt-1&&echo.broadcastToPlayer(p)){
   var v=echo.position().add(0,1.35,0).subtract(n.scale(.37));
   p.level().sendParticles(p,net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL,false,false,v.x,v.y,v.z,6,.22,.21,.22,.04);
   if(r.alertedSerial!=r.serial){
    r.alertedSerial=r.serial;
    RiftService.get().waveSevenSound(echo,p,SoundEvents.SHIELD_BLOCK.value(),.35,1.45);
   }
  }
  if(r.stable>=3&&now%6==0&&echo.broadcastToPlayer(p)&&echo.getDeltaMovement().horizontalDistanceSqr()>.018){
   var v=echo.position().add(0,.27,0);
   p.level().sendParticles(p,net.minecraft.core.particles.ParticleTypes.SCULK_SOUL,false,false,v.x,v.y,v.z,2,.19,.12,.19,.007);
  }
 }
 public static boolean canGuard(boolean has,EchoDuel duel,ServerPlayer p,long now){
  if(!has||p.getMainHandItem().is(ItemTags.AXES))return false;Read r=reads.get(duel);
  if(r==null||r.last!=now)return false;if(r.threat!=0)return r.willing&&now>=r.readyAt&&now<=r.until;return false;}
 public static boolean alsoReadsThreat(boolean old,EchoDuel duel){Read r=reads.get(duel);return old||(r!=null&&r.threat!=0&&r.willing);}
 public static Vec3 plan(Vec3 origin,Vec3 body,double speed,EchoDuel duel,RiftMobs.Echo echo,ServerPlayer p,long tick){
  Read r=reads.get(duel);if(r!=null&&r.last==tick&&r.stable>=3&&echo.hasLineOfSight(p)){
    double flight=origin.distanceTo(body)/Math.max(.3,speed);
    double confidence=.35+.51*r.confidence;
    double h=Math.min(6.2,flight*confidence);Vec3 v=r.motion.scale(h).add(r.acceleration.scale(.27*h*h));
    if(v.lengthSqr()>1.32*1.32)v=v.normalize().scale(1.32);
    double vert=clamp(r.vy*h*.5,.45);
    body=body.add(v.x,vert,v.z);
  }return EchoDuel.trajectory(origin,body,speed);
 }
 // The original duel still validates the entire swept step and enforces the cooldown.
 static Vec3 intercept(Vec3 original,Vec3 at,Vec3 target,Vec3 velocity,double trust,boolean blocking){
  var line=flat(target.subtract(at)).normalize();
  var right=new Vec3(line.z,0,-line.x);
  double drift=velocity.dot(right);
  if(line.lengthSqr()<.9||trust<.4||Math.abs(drift)<.065)return original;
  double sign=Math.signum(drift);
  // Cut across a sustained circle. Against a shield take the exposed side.
  double width=blocking?1.49:1.28;
  double advance=clamp(velocity.dot(line)*2.5,.35);
  return at.add(right.scale(sign*width)).add(line.scale(advance-(blocking?.16:.32)));
 }
 public static Vec3 flank(Vec3 original,EchoDuel duel,RiftMobs.Echo echo,ServerPlayer p){
  var r=reads.get(duel);
  if(r==null||r.pos==null||!p.getUUID().equals(duel.owner())||!echo.hasLineOfSight(p))return original;
  var at=echo.position();
  var pick=intercept(original,at,r.pos,r.motion,r.confidence,p.isBlocking());
  var mirror=at.scale(2).subtract(pick);
  if(echo.level().noBlockCollision(echo,echo.getBoundingBox().move(pick.subtract(at))))return pick;
  var alt=mirror.add(flat(r.pos.subtract(at)).normalize().scale(-.55));
  if(alt.distanceToSqr(at)<=2.6&&echo.level().noBlockCollision(echo,echo.getBoundingBox().move(alt.subtract(at))))return alt;
  return original;
 }
 public static boolean agrees(boolean in,RiftMobs.Echo echo,ServerPlayer p){
  if(!in||!echo.hasLineOfSight(p))return false;Vec3 v=flat(p.position().subtract(echo.position()));if(v.lengthSqr()<.03)return true;
  double a=Math.toRadians(echo.yBodyRot);return v.normalize().dot(new Vec3(-Math.sin(a),0,Math.cos(a)))>=.27;
 }
}
