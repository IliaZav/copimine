package me.copimine.client.waves12mixin;

import net.minecraft.world.phys.Vec3;
import me.copimine.client.RuptureAshMesh;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="me.copimine.client.WaveTwoRuptureMesh",remap=false)
abstract class WatcherAshMeshMixin {
    @Inject(method="sleeve",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private static void cm$brokenAsh(@Coerce Object sink,@Coerce Object aperture,Vec3 at,
            long seed,int style,double burstAge,boolean low,CallbackInfo cb){
        cb.cancel();
        RuptureAshMesh.render(sink,aperture,at,seed,style,burstAge,low);
    }
}
