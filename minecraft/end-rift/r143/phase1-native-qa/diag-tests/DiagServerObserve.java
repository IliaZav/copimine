package me.copimine.r140qa.server;
import java.util.UUID;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.impl.movement.NoSlow;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.data.VelocityData;
import me.copimine.r140qa.util.Observe;
@Mixin(targets="me.copimine.fabric.event.GroupGripSwing")
abstract class Group {
 @Inject(method="held",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",shift=At.Shift.AFTER))
 private static void qa$force(LastSealController c,ServerLevel w,RiftMobs.Guardian g,@Coerce Object cast,long tick,CallbackInfo ci){Observe.force("group",RiftService.get().bossPlayer((UUID)Observe.field(cast,"heldPlayer")),cast);}
}
@Mixin(targets="me.copimine.fabric.event.CompactHands")
abstract class Compact {
 @Inject(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",shift=At.Shift.AFTER))
 private static void qa$force(LastSealController c,ServerLevel w,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){try{Class<?> k=Class.forName("me.copimine.fabric.event.CompactHands");Observe.force("compact",RiftService.get().bossPlayer((UUID)Observe.field(k,"target")),Observe.field(k,"grip"));}catch(ClassNotFoundException e){throw new IllegalStateException(e);}}
}
@Mixin(LastSealController.class)
abstract class Throw {
 @Inject(method="throwHeld",at=@At("RETURN"))
 private void qa$throw(@Coerce Object cast,ServerPlayer p,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){if(ci.getReturnValue())Observe.force("throw",p,cast);}
}
@Mixin(ServerEntity.class)
abstract class NativeSync {
 @Shadow @Final private Entity entity;
 @Inject(method="sendChanges",at=@At("HEAD"))
 private void qa$send(CallbackInfo ci){if(Observe.lab()&&entity instanceof ServerPlayer p&&p.syncVelocity)System.out.println("QA_SYNC epoch="+System.currentTimeMillis()+" tick="+RiftService.get().bossTick()+" vec="+p.getDeltaMovement()+" pos="+p.position()+" nativeUse="+p.isUsingItem());}
}
@Mixin(value=NoSlow.class,remap=false)
abstract class Prediction extends Check {
 protected Prediction(GrimPlayer p){super(p);}
 @Shadow private double bestOffset;
 @Unique private double qa$prev;
 @Unique private double qa$best;
 @Inject(method="onPredictionComplete",at=@At("HEAD"),remap=false)
 private void qa$before(PredictionComplete c,CallbackInfo ci){qa$prev=getViolations();qa$best=bestOffset;}
 @Inject(method="onPredictionComplete",at=@At("RETURN"),remap=false)
 private void qa$after(PredictionComplete c,CallbackInfo ci){if(!Observe.lab()||!player.packetStateData.isSlowedByUsingItem()||!c.isChecked())return;var lease=me.copimine.fabric.anticheat.GuardianHardHull.lease(player);System.out.println("QA_HULL_MIRROR epoch="+System.currentTimeMillis()+" active="+me.copimine.fabric.anticheat.GuardianHardHull.lease(player).activeId(player.worldName,me.copimine.fabric.anticheat.GuardianHardHull.eligible(player))+" generation="+Observe.field(lease,"generation")+" leaseTick="+Observe.field(lease,"sentTick")+" clock="+Observe.field(lease,"clock")+" expires="+Observe.field(lease,"expires")+" wallLeftNs="+((long)Observe.field(lease,"wallExpiry")-System.nanoTime())+" hull="+me.copimine.fabric.anticheat.GuardianHardHull.collider(player)+" guardians="+player.compensatedEntities.entityMap.values().stream().filter(me.copimine.fabric.anticheat.GuardianPacketState::isGuardian).map(e->me.copimine.fabric.anticheat.GuardianPacketState.read(e)+"/"+e.getPossibleLocationBoxes()).toList());var v=player.predictedVelocity;System.out.println("QA_PRED epoch="+System.currentTimeMillis()+" sent="+player.getLastTransactionSent()+" recv="+player.getLastTransactionReceived()+" vl="+getViolations()+" change="+(getViolations()-qa$prev)+" best="+qa$best+" actual="+player.actualMovement+" predicted="+(v==null?"none":v.vector)+" clientVelocity="+player.clientVelocity+" predKb="+(v!=null&&v.isKnockback())+" firstKb="+Observe.kb(player.firstBreadKB)+" likelyKb="+Observe.kb(player.likelyKB)+" pos="+player.x+","+player.y+","+player.z+" checked="+c.isChecked());}
}
