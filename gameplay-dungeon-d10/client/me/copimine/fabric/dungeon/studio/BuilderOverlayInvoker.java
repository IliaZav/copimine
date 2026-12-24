package me.copimine.fabric.dungeon.studio;
import com.mojang.blaze3d.vertex.*;import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.dungeon.*;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(value=BuilderOverlay.class,remap=false)
public interface BuilderOverlayInvoker {
 @Invoker("boxInts") static void studioBox(PoseStack.Pose p,VertexConsumer v,Vec3 cam,EditorFrame.Box b,double pad){throw new AssertionError();}
}
