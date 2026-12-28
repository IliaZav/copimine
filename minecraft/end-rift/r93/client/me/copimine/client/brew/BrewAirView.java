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
 static void tick(Minecraft m){var f=current();if(f==null||m.player==null||m.level==null)return;long time=m.level.getGameTime();if(time%5!=0||f.puffs().isEmpty())return;
  var rand=m.level.getRandom();int n=Math.min(5,f.puffs().size());for(int i=0;i<n;i++){var puff=f.puffs().get((int)Math.floorMod(time/5*3+i*7,f.puffs().size()));float d=Byte.toUnsignedInt(puff.level())/100f;if(rand.nextFloat()>.18+d*.75)continue;
   BlockPos q=BlockPos.of(puff.pos());double x=q.getX()+(rand.nextDouble()-.5)*2.65,y=q.getY()-.6+rand.nextDouble()*2,z=q.getZ()+(rand.nextDouble()-.5)*2.65;BlockPos at=BlockPos.containing(x,y,z);
   if(m.player.distanceToSqr(x,y,z)<1.9||!m.level.getBlockState(at).getCollisionShape(m.level,at).isEmpty())continue;
   m.level.addParticle(d>.48&&i%3==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.SMOKE,x,y,z,(rand.nextDouble()-.5)*.014,.018+d*.025,(rand.nextDouble()-.5)*.014);}
 }
}
