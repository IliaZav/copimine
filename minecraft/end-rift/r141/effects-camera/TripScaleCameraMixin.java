package me.copimine.client.input;

import me.copimine.client.SceneFraming;
import me.copimine.client.TripCameraRig;
import me.copimine.client.TripCameraCollision;
import me.copimine.client.TripVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Adjust only the two native eye lerps in Camera.alignWithEntity, before vanilla third-person collision. */
@Mixin(Camera.class)
abstract class TripScaleCameraMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private Entity entity;
    @Shadow private Level level;
    @Unique private TripCameraRig.State cm$tripRig;
    @Unique private float cm$zoom=1;

    @Redirect(method="alignWithEntity(F)V",at=@At(value="INVOKE",target="Lnet/minecraft/util/Mth;lerp(FFF)F"),require=2,allow=2)
    private float copimine$apparentEye(float partial,float old,float now){
        float nativeEye=Mth.lerp(partial,old,now);
        cm$zoom=1;
        var p=minecraft.player;
        if(cm$tripRig==null)cm$tripRig=new TripCameraRig.State();
        if(p==null||entity!=p||level==null||!p.isAlive()||p.isSpectator()||p.isPassenger()||p.isSleeping()||
            ((Camera)(Object)this).isPanoramicMode()||SceneFraming.film()){
            cm$tripRig.reset();return nativeEye;
        }
        // Same UUID check as the local world shader. Never import another actor's trip after ID reuse.
        float apparent=TripVisuals.localEffect(p.getId(),p.getUUID())==null?1:TripVisuals.scale(p.getId());
        double access=minecraft.options.screenEffectScale().get();
        double x=Mth.lerp((double)partial,p.xo,p.getX()),y=Mth.lerp((double)partial,p.yo,p.getY())+nativeEye,z=Mth.lerp((double)partial,p.zo,p.getZ());
        var pose=cm$tripRig.step(level,p,System.nanoTime(),nativeEye,apparent,access,d->TripCameraCollision.clear(level,entity,x,y+d,z));
        cm$zoom=pose.zoomScale();return pose.eye();
    }

    @ModifyArg(method="alignWithEntity(F)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"),index=0,require=1,allow=1)
    private float copimine$apparentThirdPerson(float distance){
        // Use the actually accepted height ratio, not the unconstrained model scale. Native raycast still owns clipping.
        return distance*cm$zoom;
    }
}
