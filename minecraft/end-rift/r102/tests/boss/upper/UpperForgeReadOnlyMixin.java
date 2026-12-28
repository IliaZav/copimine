package qa.copimine.r104.upper;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.server.level.ServerLevel;import me.copimine.fabric.event.NativeUpperForgeObserver;
@Mixin(targets="me.copimine.fabric.event.FurnaceLease",remap=false) abstract class UpperForgeReadOnlyMixin{
 @org.spongepowered.asm.mixin.Shadow static boolean leased;@org.spongepowered.asm.mixin.Unique private static boolean copimine$watchOriginal;
 @Inject(method="restore",at=@At("HEAD"))private static void copimine$start(ServerLevel w,boolean cold,CallbackInfo ci){copimine$watchOriginal=leased;}
 @Inject(method="restore",at=@At("RETURN"))private static void copimine$end(ServerLevel w,boolean cold,CallbackInfo ci){NativeUpperForgeObserver.afterRestore(w,copimine$watchOriginal,cold);}
}
