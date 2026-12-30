package me.copimine.reviewlab;
import me.copimine.fabric.event.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.fabric.RiftMobs;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=GuardianDirector.class,remap=false) abstract class ReviewMelee{
 @Shadow private GuardianDirector.Cast cast;
 @Inject(method="begin",at=@At("RETURN"),cancellable=true)
 private void selected(long tick,UUID target,double x,double y,double z,double distance,int nearby,CallbackInfoReturnable<GuardianDirector.Cast> ci){
  String key=SpellReview.armed();if(ci.getReturnValue()==null||!SpellReview.basic(key)||!SpellReview.permitBasic(key,distance))return;
  var skill=GuardianDirector.Skill.valueOf(key.toUpperCase(java.util.Locale.ROOT));cast=new GuardianDirector.Cast(skill,target,x,y,z,tick);ci.setReturnValue(cast);SpellReview.done(key);
 }
}
@Mixin(targets="me.copimine.fabric.event.GuardianGeyserController",remap=false) abstract class ReviewGeysers{
 @Shadow private long normalReady,lineReady,superReady,slotReady;
 @Inject(method="takeSlot",at=@At(value="FIELD",target="Lme/copimine/fabric/event/GuardianGeyserController;slotReady:J",ordinal=0))
 private void schedule(RiftService r,ServerLevel l,BooleanSupplier save,CallbackInfoReturnable<Boolean> ci){String k=SpellReview.armed();if(!k.startsWith("geyser-"))return;slotReady=Math.min(slotReady,l.getGameTime());switch(k){case "geyser-normal"->normalReady=l.getGameTime();case "geyser-line"->lineReady=l.getGameTime();case "geyser-super"->superReady=l.getGameTime();}}
 @Inject(method="tryStart",at=@At("HEAD"),cancellable=true)
 private void filter(@Coerce Object kind,RiftService r,ServerLevel l,RiftMobs.Guardian g,java.util.List<ServerPlayer>a,java.util.List<ServerPlayer>b,long t,BooleanSupplier save,CallbackInfoReturnable<Boolean> ci){String k=SpellReview.armed();if(k.startsWith("geyser-")&&!k.equals("geyser-"+kind.toString().toLowerCase(java.util.Locale.ROOT)))ci.setReturnValue(false);}
 @Inject(method="tryStart",at=@At("RETURN"))
 private void verify(@Coerce Object kind,RiftService r,ServerLevel l,RiftMobs.Guardian g,java.util.List<ServerPlayer>a,java.util.List<ServerPlayer>b,long t,BooleanSupplier save,CallbackInfoReturnable<Boolean> ci){if(ci.getReturnValueZ())SpellReview.done("geyser-"+kind.toString().toLowerCase(java.util.Locale.ROOT));}
}
@Mixin(targets="me.copimine.fabric.event.SealBodySweepController",remap=false) abstract class ReviewBody{
 @Shadow private long readyAt;@Shadow private boolean nextSever;
 @Inject(method="tryBegin",at=@At("HEAD"))private void arm(RiftService r,ServerLevel l,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){String k=SpellReview.armed();if(k.equals("body-sweep")||k.equals("body-sever")){readyAt=r.bossTick();nextSever=k.equals("body-sever");}}
 @Inject(method="tryBegin",at=@At("RETURN"))private void finish(RiftService r,ServerLevel l,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){if(ci.getReturnValueZ()){String k=SpellReview.armed();if(k.equals("body-sweep")||k.equals("body-sever")){try{var f=SealBodySweepController.class.getDeclaredField("active");f.setAccessible(true);var lease=f.get(this);var m=lease.getClass().getDeclaredMethod("sever");m.setAccessible(true);boolean sever=(boolean)m.invoke(lease);SpellReview.done(sever?"body-sever":"body-sweep");}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}}}
}
@Mixin(targets="me.copimine.fabric.event.SealTentacleStrikeController",remap=false) abstract class ReviewTentacle{
 @Shadow private long readyAt;
 @Inject(method="tryBegin",at=@At("HEAD"))private void arm(RiftService r,ServerLevel l,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){if(SpellReview.armed().equals("tentacle-strike"))readyAt=r.bossTick();}
 @Inject(method="tryBegin",at=@At("RETURN"))private void finish(RiftService r,ServerLevel l,RiftMobs.Guardian g,CallbackInfoReturnable<Boolean> ci){if(ci.getReturnValueZ())SpellReview.done("tentacle-strike");}
}
