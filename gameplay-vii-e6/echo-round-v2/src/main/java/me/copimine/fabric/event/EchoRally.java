package me.copimine.fabric.event;
import java.util.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.tags.BlockTags;import net.minecraft.world.entity.*;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;import me.copimine.fabric.auth.AuthModule;import me.copimine.waves.cycle.EchoRound;
/** Rejoin a living group after the dead player themselves respawns. No auto-resurrection, loot
 * transfer, game-mode changes, forced chunk loads, labelled waypoints or hardcoded world coordinates. */
final class EchoRally{
 static boolean safe(ServerLevel w,ServerPlayer p,Vec3 at){
  var feet=BlockPos.containing(at);var floor=feet.below();if(!w.hasChunkAt(feet)||!w.hasChunkAt(floor)||!w.getBlockState(floor).isFaceSturdy(w,floor,Direction.UP))return false;
  for(var b:List.of(floor,feet,feet.above())){var s=w.getBlockState(b);if(!w.getFluidState(b).isEmpty()||s.is(BlockTags.FIRE)||s.is(Blocks.MAGMA_BLOCK)||s.is(Blocks.CAMPFIRE)||s.is(Blocks.SOUL_CAMPFIRE)||s.is(Blocks.CACTUS)||s.is(Blocks.POWDER_SNOW)||s.is(Blocks.WITHER_ROSE)||s.is(Blocks.SWEET_BERRY_BUSH)||s.is(Blocks.POINTED_DRIPSTONE))return false;}
  AABB box=p.getBoundingBox().move(at.subtract(p.position()));return w.getWorldBorder().isWithinBounds(box)&&w.noCollision(p,box)&&w.getEntitiesOfClass(LivingEntity.class,box.inflate(.06),e->e!=p&&e.isAlive()).isEmpty();
 }
 static boolean place(RiftService h,EchoRound q,ServerPlayer p){if(p==null||p.hasDisconnected()||p.isSpectator()||!p.isAlive()||!AuthModule.isAuthenticated(p)||h.bossPlayer(p.getUUID())!=p||q.generation()!=h.bossGeneration())return false;
  var own=q.view(p.getUUID());if(own==null||!(own.state()==EchoRound.State.LOST||own.state()==EchoRound.State.RESCUED)||q.phase()==EchoRound.Phase.LOST)return false;
  ServerLevel w=h.bossWorld();var arena=h.arena();if(w==null||arena==null)return false;
  for(UUID id:q.owners()){if(id.equals(p.getUUID()))continue;ServerPlayer ally=h.bossPlayer(id);if(ally==null||!h.waveSevenReady(ally)||ally.level()!=w)continue;
   BlockPos base=ally.blockPosition();for(int radius:new int[]{2,3,1})for(int n=0;n<8;n++){double a=(n+Math.floorMod(p.getUUID().hashCode(),8))*Math.PI/4;BlockPos b=base.offset((int)Math.round(radius*Math.cos(a)),0,(int)Math.round(radius*Math.sin(a)));
    for(int y:new int[]{0,-1,1}){Vec3 pos=Vec3.atBottomCenterOf(b.offset(0,y,0));
     double dx=pos.x-arena.x(),dz=pos.z-arena.z();if(dx*dx+dz*dz>=(arena.radius()-1.)*(arena.radius()-1.)||!safe(w,p,pos))continue;
     // A short line of sight from the real teammate, not on the other side of a wall.
     if(w.clip(new net.minecraft.world.level.ClipContext(ally.getEyePosition(),pos.add(0,1.3,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,ally)).getType()!=HitResult.Type.MISS)continue;
     if(p.teleportTo(w,pos.x,pos.y,pos.z,Set.of(),p.getYRot(),p.getXRot(),true)){p.resetFallDistance();return true;}
    }
   }
  }return false;
 }
}
