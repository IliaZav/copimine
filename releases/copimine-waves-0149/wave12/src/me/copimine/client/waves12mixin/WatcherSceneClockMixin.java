package me.copimine.client.waves12mixin;

import me.copimine.fabric.waves12.FocusMaterial;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets="me.copimine.client.WaveTwoSceneRenderer",remap=false)
abstract class WatcherSceneClockMixin {
    @Shadow private static void scene(SubmitNodeCollector out,Vec3 view,double clock,boolean low,Minecraft client){throw new AssertionError();}
    @Redirect(method="lambda$register$0",at=@At(value="INVOKE",target=
            "Lme/copimine/client/WaveTwoSceneRenderer;scene(Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/phys/Vec3;DZLnet/minecraft/client/Minecraft;)V"),
            require=1,allow=1)
    private static void cm$exactSceneClock(SubmitNodeCollector out,Vec3 camera,double rounded,boolean low,Minecraft client,LevelSubmitContext c){
        var view=c.levelState();
        scene(out,camera,FocusMaterial.visualClock(view.gameTime,view.worldPartialTicks),low,client);
    }
}
