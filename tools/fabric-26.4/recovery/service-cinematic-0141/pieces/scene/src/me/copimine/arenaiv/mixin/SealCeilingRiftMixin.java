package me.copimine.arenaiv.mixin;

import me.copimine.client.SealCeilingRift;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** One exact client-side invocation. The original controller and render submit stay authoritative. */
@Mixin(targets="me.copimine.client.SealSceneRenderer",remap=false)
abstract class SealCeilingRiftMixin {
    @Redirect(method="bake(Lnet/minecraft/client/multiplayer/ClientLevel;Lme/copimine/client/SealSceneRenderer$Entry;DZDILnet/minecraft/world/phys/Vec3;JJID)Lme/copimine/client/SealSceneRenderer$Mesh;",
            at=@At(value="INVOKE",target="Lme/copimine/client/SealSceneMesh;rupture(Lme/copimine/client/SealSceneMesh$Sink;JDDDDDDZIDI)V",remap=false),
            require=1,allow=1,remap=false)
    private static void copimine$ceilingRift(@Coerce Object sink,long seed,double x,double z,double roof,double radius,
                                           double height,double age,boolean held,int integrity,double reactionAge,int detail){
        SealCeilingRift.redirect(sink,seed,x,z,roof,radius,height,age,held,integrity,reactionAge,detail);
    }
}
