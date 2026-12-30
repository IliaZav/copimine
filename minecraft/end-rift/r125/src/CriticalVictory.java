package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.endevent.domain.BossPhase;
/** Uses the existing FRACTURED transition, and only accepted actor damage. Floor is scoped by Guardian.hurtServer's existing try/finally. */
public final class CriticalVictory {
 static boolean replay(Guardian g){
  return g!=null&&g.phase()==BossPhase.LAST_SEAL.rank()&&g.getHealth()>0
      &&SealBattleTempo.stage(g.getHealth(),g.getMaxHealth())==SealBattleTempo.Stage.FRACTURED;
 }
 public static float floor(float old,Guardian g){return floor(old,g.phase(),g.getMaxHealth());}
 static float floor(float old,int stage,float max){if(stage!=BossPhase.LAST_SEAL.rank()||!(max>0)||!Float.isFinite(max))return old;float point=max*.10f;if(SealBattleTempo.stage(point,max)!=SealBattleTempo.Stage.FRACTURED)point=Math.nextDown(point);return Math.max(old,point);}
 public static void accepted(RiftService r,Guardian g,ServerPlayer p){r.guardianHit(g,p);if(g.phase()==BossPhase.LAST_SEAL.rank()&&g.getHealth()>0&&SealBattleTempo.stage(g.getHealth(),g.getMaxHealth())==SealBattleTempo.Stage.FRACTURED)r.collapse(g,p);}
}