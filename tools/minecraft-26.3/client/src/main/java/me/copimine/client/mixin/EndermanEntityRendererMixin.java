package me.copimine.client.mixin;

import me.copimine.client.EndEventTextureCatalog;
import me.copimine.client.EndRiftRenderStateAccess;
import me.copimine.client.EndermanRendererSelection;
import me.copimine.client.RiftGuardianModelRenderer;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.renderer.entity.EndermanRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.monster.Enderman;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


/** Event textures are applied only to entities with a server-owned render-state binding. */
@Mixin(EndermanRenderer.class)
public abstract class EndermanEntityRendererMixin extends MobRenderer<Enderman, EndermanRenderState,
        EndermanModel<EndermanRenderState>> {
    @Unique private final RiftGuardianModelRenderer copimine$guardianRenderer = new RiftGuardianModelRenderer();

    protected EndermanEntityRendererMixin(EntityRendererProvider.Context context,
                                          EndermanModel<EndermanRenderState> model, float shadowRadius) {
        super(context, model, shadowRadius);
    }

    @Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/EndermanRenderState;)Lnet/minecraft/resources/Identifier;",
            at = @At("HEAD"), cancellable = true)
    private void copimine$eventTexture(EndermanRenderState state,
                                      CallbackInfoReturnable<Identifier> cir) {
        if (!(state instanceof EndRiftRenderStateAccess bound)) return;
        String uuid = bound.copimine$uuid();
        if (uuid == null || uuid.isBlank()) return;
        String visual = bound.copimine$visual();
        Identifier texture;
        // The Guardian can be bound by flag OR by visual id; the visual-bound
        // route is what the local boss harness uses. Checking only the flag
        // sent that case to the ordinary event texture lookup, which has no
        // Guardian entry, so the mixin declined and vanilla drew the Enderman.
        // Contract 15.2/15.3: Phase 5 echoes and decoys wear the authored
        // Guardian body on purpose. They are Endermen carrying their own visual
        // ids, so without this they took the ordinary event-texture route, found
        // no entry, and vanilla drew a plain Enderman - which both hides the
        // authored model and gives the deception away instantly.
        String normalizedVisual = visual == null ? ""
                : visual.trim().toUpperCase(java.util.Locale.ROOT);
        boolean echoFamily = "END_RIFT_ECHO_REPLICA_V1".equals(normalizedVisual)
                || "END_RIFT_ECHO_DECOY_V1".equals(normalizedVisual);
        boolean guardian = bound.copimine$endBoss() || echoFamily
                || "END_RIFT_GUARDIAN_V1".equals(normalizedVisual);
        if (guardian) {
            texture = copimine$guardianRenderer.textureForEntity(
                    uuid, bound.copimine$bossPhase(), bound.copimine$bossAnimation());
        } else {
            texture = EndEventTextureCatalog.textureForVisual(visual);
        }
        EndEventTextureCatalog.logLookup("mob:" + visual, texture);
        boolean available = texture != null && EndEventTextureCatalog.isAvailable(texture);
        if (available) cir.setReturnValue(texture);
    }
}
