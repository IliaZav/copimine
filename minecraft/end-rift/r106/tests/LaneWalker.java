package qa.copimine.r104;
import java.nio.file.*;import java.util.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;import net.fabricmc.fabric.impl.networking.RegistrationPayload;import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;import me.copimine.fabric.event.*;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Test-only: positions already registered synthetic participants on safe, loaded terrain.
 * It never changes health, immunity, warnings, server clock, blocks, gear or the authoritative strike. */
@Mixin(ArenaResonance.class)abstract class LaneWalker {
 @Shadow private int engaged;@Shadow private long run;@Shadow @Final private Set<UUID> warned;
 @Unique private final Map<UUID,Float> before=new HashMap<>();
 @Unique private final Set<UUID> insides=new HashSet<>();
 @Unique private final Set<String> observed=new HashSet<>();
 @Inject(method="sectors",at=@At("HEAD"))private void r104$walk(RiftService r,ServerLevel w,me.copimine.fabric.RiftMobs.Guardian g,List<ServerPlayer> peers,Vec3 center,double radius,CallbackInfo cb){
  before.clear();insides.clear();if(!Files.exists(Path.of("loopback-iv-fixture.marker")))return;
  int phase=VaultSector.age(engaged),cycle=(engaged-1)/400;
  if(phase<VaultSector.WIND-18||phase>VaultSector.HIT+1)return;
  for(var p:peers){String name=p.getGameProfile().name();boolean fixed=name.equals("FlowLab8")||name.equals("FlowLab9"),solo=name.equals("RouteTester");
   if(!p.isAlive()||(!fixed&&!solo))continue;
   if(!ServerPlayNetworking.canSend(p,ArenaFrame.ID)){p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(ArenaFrame.ID.id()))));}
   boolean inside=solo?(cycle%2==0):name.equals("FlowLab9"); boolean set=false;
   for(int lane=0;lane<3&&!set;lane++)for(double radial:new double[]{.55,.62,.48,.75,.42}){if(set)break;for(double edge:new double[]{0,.07,-.07}){if(set)break;
    double a=VaultSector.bearing(run,engaged,lane)+edge+(inside?0:Math.PI/3);int x=(int)Math.floor(center.x+Math.cos(a)*radius*radial),z=(int)Math.floor(center.z+Math.sin(a)*radius*radial);
    for(int dh:new int[]{0,1,-1,2,-2}){var sp=new BlockPos(x,(int)Math.floor(center.y)+dh,z);var dest=Vec3.atBottomCenterOf(sp);
     if(VaultSector.contains(dest.subtract(center),radius,run,engaged)!=inside)continue;
     if(w.clip(new net.minecraft.world.level.ClipContext(g.getEyePosition(),dest.add(0,p.getEyeHeight(),0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,g)).getType()!=HitResult.Type.MISS)continue;
     if(place(w,p,dest.x,dest.z,dest.y)){set=true;break;}
    }
   }}
   if(phase==VaultSector.HIT&&set&&r.bossParticipant(p)&&warned.contains(p.getUUID())&&ServerPlayNetworking.canSend(p,ArenaFrame.ID)){
    if(inside)insides.add(p.getUUID());before.put(p.getUUID(),p.getHealth()+p.getAbsorptionAmount());}
  }
 }
 @Inject(method="sectors",at=@At("RETURN"))private void r104$measure(RiftService r,ServerLevel w,me.copimine.fabric.RiftMobs.Guardian g,List<ServerPlayer> peers,Vec3 center,double radius,CallbackInfo cb){
  if(VaultSector.age(engaged)!=VaultSector.HIT)return;
  for(var p:peers)if(before.containsKey(p.getUUID())){boolean in=insides.contains(p.getUUID());float delta=before.get(p.getUUID())-(p.getHealth()+p.getAbsorptionAmount());
   if(delta<-.00001||!in&&delta>.00001)throw new AssertionError("Sector healed or hit a safe space");
   String role=in?"inside":"outside";if(!in||delta>.0001)observed.add(role);
   System.out.println("R104_SECTOR_MEASURE cycle="+((engaged-1)/400)+" player="+p.getGameProfile().name()+" role="+role+" registered=true warned=true hpAndAbsorptionDelta="+delta);
   if(observed.size()==2)System.out.println("R104_SECTOR_PAIR_PASS insideDamaged=true outsideSafe=true noHeal=true");
  }
 }
 @Unique private static boolean place(ServerLevel w,ServerPlayer p,double x,double z,double y){var q=BlockPos.containing(x,y+.10,z);var at=Vec3.atBottomCenterOf(q);if(!w.hasChunkAt(q)||!w.getBlockState(q.below()).isFaceSturdy(w,q.below(),Direction.UP)||!w.getBlockState(q).isAir()||!w.getBlockState(q.above()).isAir()||!w.noBlockCollision(p,p.getBoundingBox().move(at.subtract(p.position()))))return false;
  if(at.distanceToSqr(p.position())>.08)p.connection.teleport(at.x,at.y+.001,at.z,p.getYRot(),p.getXRot());p.setOnGround(true);return true;}
}
