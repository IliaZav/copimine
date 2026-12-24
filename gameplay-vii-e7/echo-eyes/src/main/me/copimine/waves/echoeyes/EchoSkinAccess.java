package me.copimine.waves.echoeyes.mixin;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets="me.copimine.client.NativeRenderers$EchoState",remap=false)
public interface EchoSkinAccess {
 @Accessor("skin") void vii$skin(Identifier texture);
 @Accessor("slim") void vii$slim(boolean slim);
}
