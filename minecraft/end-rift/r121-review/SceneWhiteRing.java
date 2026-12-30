package me.copimine.fabric.event;
import net.minecraft.core.particles.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
/** Final generic per-hand orbit is the unwanted white circle. Remove solely its END_ROD points in IV. */
final class SceneWhiteRing{
 static boolean phaseFour(ServerLevel w){var r=RiftService.get();if(r==null||r.bossWorld()!=w)return false;var g=r.bossMob();return g!=null&&g.phase()==3;}
 static void point(ServerLevel w,ParticleOptions fx,Vec3 v){if(fx==ParticleTypes.END_ROD&&phaseFour(w))return;VoidSpeed.whiteFiltered(w,fx,v);}
}
