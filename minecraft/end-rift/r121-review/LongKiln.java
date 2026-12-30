package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;import me.copimine.fabric.KilnMotion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Arrays;
/** Two real, leased wall openings outlive the authored tug gesture. No game clock changes or staged extra hits. */
final class LongKiln {
 static final int STREAM=1200;
 static final long[] from={-1,-1};static final long[] last={-1,-1};static final boolean[] pool={false,false}; static long swingTick=-1;static boolean sawSwing; 
 static boolean live(int i){return from[i]>=0;}
 static boolean active(){return live(0)||live(1);}
 static void drawn(int i){if(ForgeChains.world!=null)last[i]=ForgeChains.world.getGameTime();}
 static void reset(){KilnFlood.clear();Arrays.fill(from,-1);Arrays.fill(last,-1);Arrays.fill(pool,false);sawSwing=false;swingTick=-1;}
 static void opened(int side){if(ForgeChains.ventOpen(side)){from[side]=ForgeChains.world.getGameTime()+1;CalderaDuel.LOG.info("LONG_KILN_OPEN serial={} side={} first={} until={}",ForgeChains.serial,side,from[side],from[side]+STREAM);}}
 static void gestureEnd(ServerLevel w){if(!active())ForgeChains.finishKiln(w);}
 static void clearGesturePlume(int i){if(!live(i))ForgeChains.clearPlume(i);}
 static void afterTick(RiftService r,Guardian g){
  if(!active()||ForgeChains.actor!=g)return;
  var w=ForgeChains.world;long now=w.getGameTime();
  for(int i=0;i<2;i++)if(live(i)){
   int age=(int)(now-from[i]);if(age<0)continue;
   if(age>=STREAM||!ForgeChains.ventOpen(i)){CalderaDuel.LOG.info("LONG_KILN_CLOSE serial={} side={} elapsed={} continuingAttack={}",ForgeChains.serial,i,age,sawSwing);from[i]=-1;ForgeChains.clearPlume(i);continue;}
   // During the first 58 ticks the original kiln gesture already draws and damages exactly once.
   if(last[i]!=now)ForgeChains.plume(r,g,i,age);
  }
  if(active() && g.cast()!=30 && KilnMotion.impact(g.cast())>0 && swingTick!=now){if(!sawSwing)CalderaDuel.LOG.info("LONG_KILN_BOSS_ATTACK serial={} clip={} tick={}",ForgeChains.serial,g.cast(),now);sawSwing=true;swingTick=now;}
  KilnFlood.advance();if(!active())ForgeChains.finishKiln(w);
 }
 static void landed(int side, int age,Vec3 impact){if(!live(side)||pool[side]||age<17||CalderaDuel.plan==null)return;pool[side]=true;int n=CalderaLakes.add(ForgeChains.world,CalderaDuel.plan,impact,ForgeChains.serial*313L+side*97L+37,from[side]+STREAM);KilnFlood.deposit(side,impact);CalderaDuel.LOG.info("LONG_KILN_FLOOR serial={} side={} cells={} contact={}",ForgeChains.serial,side,n,impact);}
 static int plateFloor(ServerLevel w,InfernoGeometry.Plan p,Vec3 at,long seed,long end){int side=(int)((seed-ForgeChains.serial*313L)/97L);long until=side<0||side>1||!live(side)?end:Math.max(end,from[side]+STREAM);int n=CalderaLakes.add(w,p,at,seed,until);if(n>0)KilnFlood.deposit(side,at);return n;}
}