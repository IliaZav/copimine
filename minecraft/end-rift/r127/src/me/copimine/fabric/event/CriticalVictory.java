package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.EventPhase;
/** R127 hardened: Uses the existing FRACTURED transition, only accepted actor damage,
 * and strictly guards EventPhase.BOSS_ACTIVE to prevent double-trigger on simultaneous same-tick hits. */
public final class CriticalVictory {
 static boolean replay(Guardian g){
  return g!=null&&g.phase()==BossPhase.LAST_SEAL.rank()&&g.getHealth()>0
      &&SealBattleTempo.stage(g.getHealth(),g.getMaxHealth())==SealBattleTempo.Stage.FRACTURED;
 }
 public static float floor(float old,Guardian g){return g==null?old:floor(old,g.phase(),g.getMaxHealth());}
 static float floor(float old,int stage,float max){if(stage!=BossPhase.LAST_SEAL.rank()||!(max>0)||!Float.isFinite(max))return old;float point=max*.10f;if(SealBattleTempo.stage(point,max)!=SealBattleTempo.Stage.FRACTURED)point=Math.nextDown(point);return Math.max(old,point);}
 public static void accepted(RiftService r,Guardian g,ServerPlayer p){
  if(r==null||g==null)return;
  r.guardianHit(g,p);
  if(r.phase()==EventPhase.BOSS_ACTIVE&&g.phase()==BossPhase.LAST_SEAL.rank()&&g.getHealth()>0
      &&SealBattleTempo.stage(g.getHealth(),g.getMaxHealth())==SealBattleTempo.Stage.FRACTURED){
   r.collapse(g,p);
  }
 }
}
