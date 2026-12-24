package me.copimine.waves.echo;
import static me.copimine.waves.echo.EchoCurtain.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;import me.copimine.fabric.auth.AuthModule;import me.copimine.endevent.domain.EventPhase;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.InteractionHand;import net.minecraft.world.entity.*;import net.minecraft.world.item.Items;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;import net.minecraft.sounds.*;
import java.util.*;
/** Server-only, owner-bound duel inputs. No arbitrary building, no production coords, no global AI/terrain edit. */
public final class EchoCoverPlay{
 private EchoCoverPlay(){}
 private static final Map<RiftMobs.Echo,Turn> turns=Collections.synchronizedMap(new WeakHashMap<>());
 private static final class Turn{long next;BlockPos at;Claim ticket;int breaks;}
 private static boolean inside(RiftService r,ServerLevel w,BlockPos p){var a=r.arena();var f=EchoLayout.read(r);return f!=null&&a!=null&&w==r.bossWorld()&&f.inside(false,p.getX()+.5-a.x(),p.getY()-a.y(),p.getZ()+.5-a.z())&&f.inside(false,p.getX()+.5-a.x(),p.getY()+2.1-a.y(),p.getZ()+.5-a.z());}
 public static boolean duel(RiftService r,ServerLevel w,RiftMobs.Echo e,ServerPlayer p){var s=r.state();return s!=null&&(s.official||EchoNative.mine(r)&&EchoNative.victim(r,e,p))&&r.phase()==EventPhase.WAVE_7&&s.generation>0&&s.generation==r.bossGeneration()&&e.isAlive()&&!e.isRemoved()&&e.entityTags().contains("copimine.gen."+s.generation)&&e.duel!=null&&e.duel.owner().equals(p.getUUID())&&!p.hasDisconnected()&&p.level().getServer().getPlayerList().getPlayer(p.getUUID())==p&&AuthModule.isAuthenticated(p)&&p.isAlive()&&!p.isSpectator()&&r.participant(p)&&inside(r,w,p.blockPosition())&&e.level()==w&&p.level()==w&&inside(r,w,e.blockPosition());}
 private static boolean side(ServerLevel w,RiftService r,BlockPos p){return inside(r,w,p)&&w.hasChunkAt(p)&&w.getBlockState(p).isAir()&&w.getBlockState(p.above()).isAir()&&w.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP);}
 public static void tick(RiftMobs.Echo e,ServerPlayer owner){
   if(owner==null)return;
   boolean threat=owner.isUsingItem()&&(owner.getUseItem().is(Items.BOW)||owner.getUseItem().is(Items.CROSSBOW))||owner.getMainHandItem().is(Items.CROSSBOW)||owner.isBlocking();tickControlled(e,owner,threat);
 }
 public static void tickControlled(RiftMobs.Echo e,ServerPlayer owner,boolean delayedThreat){
   if(!(e.level() instanceof ServerLevel w)||owner==null)return;
   var r=RiftService.get();if(!duel(r,w,e,owner))return;
   var x=turns.computeIfAbsent(e,k->new Turn());long now=w.getGameTime();
   if(x.at!=null){
    if(!(w.getBlockEntity(x.at) instanceof Mark be)||!x.ticket.sameBlock(w.dimension().identifier().toString(),x.at.asLong(),be.claim())){w.destroyBlockProgress(e.getId(),x.at,-1);x.at=null;x.ticket=null;return;}
    boolean reached=e.distanceToSqr(Vec3.atCenterOf(x.at))<10.0&&x.ticket.safeBreakingAge(now);
    if(reached&&(x.breaks>0||e.distanceToSqr(owner)<28||now-x.ticket.planted()>33)){
     if(x.breaks==0)e.swing(InteractionHand.MAIN_HAND,e.getMainHandItem().getAttackAnimation(),true);w.destroyBlockProgress(e.getId(),x.at,Math.min(9,x.breaks));x.breaks++;
     if(x.breaks>=10){w.destroyBlockProgress(e.getId(),x.at,-1);be.retire(w,x.ticket,true);x.at=null;x.ticket=null;x.breaks=0;}
    }return;
   }
   if(now<x.next)return;
   if(x.next==0){x.next=now+12+Math.floorMod(e.getUUID().hashCode(),24);return;}
   double dd=e.distanceToSqr(owner);
   
   if(dd<25||dd>196||e.isUsingItem()||e.isPassenger()||!delayedThreat||!e.onGround()||!e.hasLineOfSight(owner)){x.next=now+10;return;}
   x.next=now+14;double dx=owner.getX()-e.getX(),dz=owner.getZ()-e.getZ();
   Direction ahead=Math.abs(dx)>Math.abs(dz)?(dx>0?Direction.EAST:Direction.WEST):(dz>0?Direction.SOUTH:Direction.NORTH);
   BlockPos base=e.blockPosition().relative(ahead);
   for(BlockPos b:List.of(base,base.relative((e.getId()&1)==0?ahead.getClockWise():ahead.getCounterClockWise()))){
    if(!side(w,r,b)||!side(w,r,b.relative(ahead.getClockWise()))||!side(w,r,b.relative(ahead.getCounterClockWise())))continue;
    if(!w.getEntitiesOfClass(LivingEntity.class,new AABB(b).inflate(.12),LivingEntity::isAlive).isEmpty())continue;
    boolean near=false;for(var a:turns.values())if(a.at!=null&&a.ticket!=null&&a.ticket.generation()==r.bossGeneration()&&a.ticket.dimension().equals(w.dimension().identifier().toString())&&a.at.distSqr(b)<20){near=true;break;}if(near)continue;
    var c=new Claim(r.bossGeneration(),w.dimension().identifier().toString(),b.asLong(),e.getUUID(),owner.getUUID(),UUID.randomUUID(),now,now+68);
    if(!w.setBlock(b,BRICK.defaultBlockState(),Block.UPDATE_ALL))continue;
    if(w.getBlockEntity(b) instanceof Mark mark&&mark.claim()==null){mark.claim(c);e.swing(InteractionHand.MAIN_HAND,e.getMainHandItem().getAttackAnimation(),true);w.playSound(null,b,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.HOSTILE,.25f,.62f);x.at=b.immutable();x.ticket=c;x.breaks=0;x.next=now+118+Math.floorMod(e.getUUID().hashCode(),39);return;}
   }
 }
}
