package me.copimine.client.brew.mixin;
import me.copimine.client.brew.BrewAirView;import net.minecraft.client.*;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.client.renderer.fog.FogData;import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.joml.*;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Only ordinary atmosphere. Preserve underwater, lava, darkness and blindness render paths. */
@Mixin(AtmosphericFogEnvironment.class) abstract class WorkshopAirFogMixin{
 @Inject(method="setupFog",at=@At("TAIL"))private void cm$workplaceDepth(FogData f,Camera c,ClientLevel w,float distance,DeltaTracker partial,CallbackInfo ci){
   float sm=BrewAirView.haze(w,c.position());if(sm<.035f)return;float range=5.8f+7.5f/(.040f+sm*sm);
   f.environmentalStart=java.lang.Math.min(f.environmentalStart,range*.15f);f.environmentalEnd=java.lang.Math.min(f.environmentalEnd,range);
 }
 @Inject(method="getBaseColor",at=@At("RETURN"),cancellable=true)private void cm$workplaceSoot(ClientLevel w,Camera c,int chunks,float horizon,CallbackInfoReturnable<Vector3fc> cb){
   float sm=BrewAirView.haze(w,c.position());if(sm<.035f)return;var color=cb.getReturnValue();float weight=java.lang.Math.min(.84f,sm*.98f);
   float lum=.2126f*color.x()+.7152f*color.y()+.0722f*color.z();float neutral=.30f+.18f*lum;
   cb.setReturnValue(new Vector3f(color).lerp(new Vector3f(neutral*1.04f,neutral,neutral*.94f),weight));
 }
}
