package me.copimine.fabric.meteor;
import me.copimine.fabric.event.CalderaLakes;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.item.ItemStack;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.piston.PistonBaseBlock;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.material.*;import net.minecraft.util.RandomSource;import java.util.function.BiConsumer;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(FluidState.class) abstract class PoolFluid {
 @Inject(method="tick",at=@At("HEAD"),cancellable=true) private void pool$flow(ServerLevel w,BlockPos p,BlockState s,CallbackInfo c){if(CalderaLakes.lava(w,p))c.cancel();}
 @Inject(method="randomTick",at=@At("HEAD"),cancellable=true) private void pool$fire(ServerLevel w,BlockPos p,RandomSource r,CallbackInfo c){if(CalderaLakes.lava(w,p))c.cancel();}
}
@Mixin(LiquidBlock.class) abstract class PoolBucket {
 @Inject(method="pickupBlock",at=@At("HEAD"),cancellable=true) private void pool$pickup(LivingEntity who,LevelAccessor w,BlockPos p,BlockState s,CallbackInfoReturnable<ItemStack> c){if(CalderaLakes.claimed(w,p))c.setReturnValue(ItemStack.EMPTY);}
 @Inject(method="shouldSpreadLiquid",at=@At("HEAD"),cancellable=true) private void pool$contact(Level w,BlockPos p,BlockState s,CallbackInfoReturnable<Boolean> c){if(CalderaLakes.lava(w,p))c.setReturnValue(false);}
}
@Mixin(PistonBaseBlock.class) abstract class PoolPiston {
 @Inject(method="isPushable",at=@At("HEAD"),cancellable=true) private static void pool$push(BlockState s,Level w,BlockPos p,Direction d,boolean destroy,Direction from,CallbackInfoReturnable<Boolean> c){if(CalderaLakes.claimed(w,p))c.setReturnValue(false);}
}
@Mixin(ServerPlayerGameMode.class) abstract class PoolMine {
 @Shadow protected ServerLevel level;
 @Inject(method="destroyBlock",at=@At("HEAD"),cancellable=true) private void pool$break(BlockPos p,CallbackInfoReturnable<Boolean> c){if(CalderaLakes.claimed(level,p))c.setReturnValue(false);}
}
@Mixin(BlockBehaviour.class) abstract class PoolBlast {
 @Inject(method="onExplosionHit",at=@At("HEAD"),cancellable=true) private void pool$blast(BlockState s,ServerLevel w,BlockPos p,Explosion x,BiConsumer<ItemStack,BlockPos> drops,CallbackInfo c){if(CalderaLakes.claimed(w,p))c.cancel();}
}
