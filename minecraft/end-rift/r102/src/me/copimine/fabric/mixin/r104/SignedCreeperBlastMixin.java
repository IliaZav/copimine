package me.copimine.fabric.mixin.r104;
import java.util.List;import net.minecraft.core.BlockPos;import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.At;import org.spongepowered.asm.mixin.injection.ModifyVariable;
import me.copimine.fabric.event.SignedCreeperImpact;
/** The entity damage/knockback pass is independent of vanilla's block pass and is intentionally untouched. */
@Mixin(ServerExplosion.class)
abstract class SignedCreeperBlastMixin {
    @ModifyVariable(method="interactWithBlocks",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private List<BlockPos> copimine$keepSignedMasonry(List<BlockPos> blocks){
        return SignedCreeperImpact.blocks((ServerExplosion)(Object)this,blocks);
    }
}
