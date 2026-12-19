package me.copimine.client.mixin;

import me.copimine.client.LastSealLimbRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets="me.copimine.client.SealSceneGripRenderer",remap=false)
abstract class LastSealGripRailMixin {
    @ModifyArg(method="rails(Lme/copimine/fabric/SealSceneFrame;DLnet/minecraft/world/phys/Vec3;FLme/copimine/client/ChameleonGuardianGeometry$GuardianPose;)Ljava/util/List;",
            at=@At(value="INVOKE",target="Lme/copimine/client/SealSceneKaguneMesh$Rail;<init>(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DD)V",
                   remap=false),index=4,require=1,allow=1,remap=false)
    private static double copimineSealGripWidth(double width){return LastSealLimbRender.cinematicWidth(width);}
}
