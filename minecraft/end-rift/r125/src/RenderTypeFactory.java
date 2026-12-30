package me.copimine.r6rig.mixin;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(value=RenderType.class,remap=false)
public interface RenderTypeFactory {
 @Invoker("create") static RenderType r7$make(String name,RenderSetup s){throw new AssertionError();}
}
