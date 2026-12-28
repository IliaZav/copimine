package me.copimine.client.brew;
import java.util.*;
import me.copimine.fabric.brew.BrewAirFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;

/** No global darkness, flashing or persistent effect. Server sends only nearby visible plume/film samples. */
public final class BrewAirView{
 private static BrewAirFrame last;private static long received;private static Object world;
 static void accept(BrewAirFrame v){var m=Minecraft.getInstance();if(m.level==null||!m.level.dimension().identifier().toString().equals(v.dimension()))return;last=v;world=m.level;received=m.level.getGameTime();}
 static BrewAirFrame current(){var l=Minecraft.getInstance().level;if(l==null||l!=world||last==null||l.getGameTime()-received>160){last=null;return null;}return last;}
 private static float smooth;private static long stamp=Long.MIN_VALUE;private static Object prev;
 /** Based on actual local density and visible cells only. A distant plume may haze the room;
  * a wall, different dimension, stale packet or clean world cannot paint a universal dark overlay. */
 public static float haze(net.minecraft.client.multiplayer.ClientLevel l,net.minecraft.world.phys.Vec3 eye){
   var f=current();if(f==null||l!=world){smooth=0;prev=null;return 0;}
   long now=l.getGameTime();if(prev!=l){smooth=0;stamp=Long.MIN_VALUE;prev=l;}if(now==stamp)return smooth;stamp=now;
   double d=f.local()/100.,field=0;for(var puff:f.puffs()){var p=BlockPos.of(puff.pos());double dist=eye.distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(p));
     double near=Math.max(0,1.-dist/14.5),level=Byte.toUnsignedInt(puff.level())/100.;d=Math.max(d,level*near*.95);field+=level*near*near;}
   d=Math.max(d,1-Math.exp(-.82*field));float target=(float)Math.clamp((d-.025)/.77,0,1);smooth+= (target-smooth)*(target>smooth?.16f:.09f);return smooth;
 }
 static void tick(Minecraft m){var f=current();if(f==null||m.player==null||m.level==null)return;long time=m.level.getGameTime();if(time%3!=0||f.puffs().isEmpty())return;
  var rand=m.level.getRandom();int n=Math.min(10,f.puffs().size());for(int i=0;i<n;i++){var puff=f.puffs().get((int)Math.floorMod(time/3+i,f.puffs().size()));float d=Byte.toUnsignedInt(puff.level())/100f;if(rand.nextFloat()>.28+d*.90)continue;
   BlockPos q=BlockPos.of(puff.pos());double x=q.getX()+(rand.nextDouble()-.5)*2.65,y=q.getY()-.6+rand.nextDouble()*2,z=q.getZ()+(rand.nextDouble()-.5)*2.65;BlockPos at=BlockPos.containing(x,y,z);
   if(m.player.distanceToSqr(x,y,z)<1.9||!m.level.getBlockState(at).getCollisionShape(m.level,at).isEmpty())continue;
   m.level.addParticle(d>.26&&i%3==0?ParticleTypes.LARGE_SMOKE:i%3==1?ParticleTypes.WHITE_SMOKE:ParticleTypes.SMOKE,x,y,z,(rand.nextDouble()-.5)*.014,.018+d*.025,(rand.nextDouble()-.5)*.014);}
 }
}
