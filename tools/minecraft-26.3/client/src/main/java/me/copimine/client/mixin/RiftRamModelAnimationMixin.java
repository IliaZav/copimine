package me.copimine.client.mixin;

import me.copimine.client.CopiMineClient;
import me.copimine.client.EndEventTextureCatalog;
import me.copimine.client.EndRiftRenderStateAccess;
import me.copimine.client.RiftRamArmorGeometry;
import me.copimine.client.RiftRamVisualPolicy;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.ravager.RavagerModel;
import net.minecraft.client.renderer.entity.state.RavagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/** Poses the server-bound Ram on the same joints that carry its forged plates. */
@Mixin(RavagerModel.class)
public abstract class RiftRamModelAnimationMixin {
    /**
     * Last authority stage and the entity age it was first seen at, per Ram.
     * Bounded and cleared on overflow; a reconnect starts without replaying a
     * historic chain break.
     */
    @Unique
    private static final Map<String, float[]> copimine$armorStages = new HashMap<>();
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/RavagerRenderState;)V",
            at = @At("TAIL"))
    private void copimine$ramPose(RavagerRenderState state, CallbackInfo ci) {
        ModelPart root = ((RavagerModel) (Object) this).root();
        if (!(state instanceof EndRiftRenderStateAccess bound)) {
            RiftRamArmorGeometry.applyStage(root, -1);
            return;
        }
        int stage = RiftRamVisualPolicy.stageForVisual(bound.copimine$visual());
        if (stage < 0 || !EndEventTextureCatalog.isAvailable(
                EndEventTextureCatalog.textureForVisual(bound.copimine$visual()))) {
            RiftRamArmorGeometry.applyStage(root, -1);
            return;
        }

        // The plate chain reacts for a few ticks after the authority raises the
        // stage. A first sight of a Ram (or a reconnect) carries no history, so
        // it resumes at the current pose instead of replaying an old break.
        float sinceBreak = copimine$observeStage(bound.copimine$uuid(), stage, state.ageInTicks);
        RiftRamArmorGeometry.applyStage(root, stage);
        ModelPart neck = root.getChild("neck");
        ModelPart head = neck.getChild("head");
        ModelPart jaw = head.getChild("mouth");
        ModelPart body = root.getChild("body");
        ModelPart frontRight = root.getChild("right_front_leg");
        ModelPart frontLeft = root.getChild("left_front_leg");
        ModelPart hindRight = root.getChild("right_hind_leg");
        ModelPart hindLeft = root.getChild("left_hind_leg");

        float p = Math.clamp(bound.copimine$poseProgress(), 0F, 1F);
        float ease = p * p * (3 - 2 * p);
        float age = state.ageInTicks;
        String pose = bound.copimine$wavePose();
        // Keep the head aimed forward while the server owns the committed
        // direction. The native head look returns during ordinary pursuit.
        if ("WAVE_CHARGE".equals(pose) || "WAVE_WINDUP".equals(pose)) {
            head.yRot *= .15F;
        }

        switch (pose) {
            case "WAVE_WINDUP" -> {
                copimine$plant(frontRight, frontLeft, hindRight, hindLeft);
                neck.xRot += .36F * ease;
                neck.y += 1.65F * ease;
                neck.z += 1.25F * ease;
                head.xRot -= .32F * ease;
                body.xRot += .12F * ease;
                body.y += .72F * ease;
                hindRight.xRot += .19F * ease;
                hindLeft.xRot += .14F * ease;
                frontRight.xRot += .29F * ease * (float) Math.sin(age * .66F);
                frontLeft.xRot -= .13F * ease;
                float paw = (float) Math.sin(Math.PI * Math.min(1F, p * 1.48F));
                frontRight.y -= 2.15F * paw;
                frontRight.z += 1.7F * paw;
                body.zRot -= .058F * paw;
                neck.yRot += .055F * paw;
                jaw.xRot += .32F * paw;
                head.zRot += .035F * ease * (float) Math.sin(age * .85F);
            }
            case "WAVE_FROZEN" -> {
                copimine$plant(frontRight, frontLeft, hindRight, hindLeft);
                neck.xRot -= .40F * ease;
                neck.y -= 2.0F * ease;
                body.y += .4F * ease;
                frontRight.xRot -= .27F * ease;
                frontLeft.xRot -= .19F * ease;
                head.zRot += .045F * ease * (float) Math.sin(age * .86F);
            }
            case "WAVE_RELEASE" -> {
                // Leave the native walk clock running through the entire
                // moving stomp. Cue weight at successive front-leg plants.
                // Server footfalls are sixteen ticks apart. Keep the impact readable
                // even during a pathfinding pause where native walk speed falls to zero.
                float beat = (age % 16F) / 16F;
                float raise = (float)Math.pow(Math.max(0, Math.sin(Math.PI*beat/.68)),2);
                float strike = (float)Math.exp(-180*(beat-.75F)*(beat-.75F));
                frontRight.y -= 3.2F*raise;
                frontLeft.y -= 2.4F*raise;
                body.y += 1.65F*strike - 1.25F*raise;
                neck.y += 2.5F*strike - 1.7F*raise;
                jaw.xRot += .52F*raise;
                float stride = state.walkAnimationPos * .6662F;
                float cross = (float) Math.cos(stride);
                float load = cross * cross;
                float energy = Math.clamp(state.walkAnimationSpeed * 2.5F, 0F, 1F);
                frontRight.xRot += cross * .20F * energy;
                frontLeft.xRot -= cross * .20F * energy;
                hindRight.xRot -= cross * .09F * energy;
                hindLeft.xRot += cross * .09F * energy;
                neck.xRot += .32F * load * energy;
                neck.y += 1.65F * load * energy;
                head.xRot -= .22F * load * energy;
                jaw.xRot += .41F * load * energy;
                body.y += 1.35F * load * energy;
                body.zRot += cross * .055F * energy;
            }
            case "WAVE_CHARGE" -> {
                float stride = state.walkAnimationPos * .78F;
                float drive = Math.clamp(state.walkAnimationSpeed * 2.6F, .08F, 1F);
                float fore = (float) Math.cos(stride);
                float hind = (float) Math.cos(stride + 1.85F);
                frontRight.xRot = drive * (.48F * fore - .16F);
                frontLeft.xRot = drive * (.48F * (float) Math.cos(stride + .86F) - .16F);
                hindRight.xRot = drive * (.39F * hind + .08F);
                hindLeft.xRot = drive * (.39F * (float) Math.cos(stride + 2.72F) + .08F);
                neck.xRot += .28F + .13F * fore * drive;
                neck.y += .9F + .55F * drive;
                neck.z -= 1.35F + .4F * drive;
                head.xRot -= .32F;
                body.y -= drive * (1.25F - .75F * fore);
                body.xRot += .10F + .08F * hind * drive;
                jaw.xRot += .22F * drive;
                float compression = drive * (float) Math.sin(stride);
                float rebound = drive * (float) Math.sin(stride + 1.85F);
                frontRight.y -= Math.max(0, compression) * 1.55F;
                frontLeft.y -= Math.max(0, drive * (float)Math.sin(stride + .86F)) * 1.55F;
                hindRight.y -= Math.max(0, rebound) * 1.32F;
                hindLeft.y -= Math.max(0, drive * (float)Math.sin(stride + 2.72F)) * 1.32F;
                neck.z += .62F * compression;
                neck.y += .78F * rebound;
                body.zRot += .052F * compression;
                head.zRot -= .045F * compression;
            }
            case "WAVE_MISS" -> {
                float brake = (float) Math.sin(Math.PI * Math.min(1F, p / .65F));
                float slide = 1 - ease;
                frontRight.xRot = -(.29F * slide + .25F * brake);
                frontLeft.xRot = -(.18F * slide + .21F * brake);
                hindRight.xRot = .25F * brake;
                hindLeft.xRot = .19F * brake;
                neck.xRot += .35F * slide;
                neck.y += 1.3F * brake;
                body.xRot += .26F * brake;
                body.y += .75F * brake;
                head.xRot -= .23F * slide;
            }
            case "WAVE_HIT" -> {
                copimine$plant(frontRight, frontLeft, hindRight, hindLeft);
                float recoil = (1 - ease) * (float) Math.cos(p * Math.PI * 3);
                float stagger = (1 - ease) * (float) Math.sin(p * Math.PI * 5);
                neck.xRot -= .43F * recoil;
                neck.z += 2.0F * recoil;
                neck.zRot += .22F * stagger;
                head.zRot += .18F * stagger;
                head.xRot += .22F * recoil;
                body.xRot -= .17F * recoil;
                body.zRot += .10F * stagger;
                frontRight.xRot -= .32F * recoil;
                frontLeft.xRot -= .22F * recoil;
                jaw.xRot += .45F * (1 - ease);
            }
            case "WAVE_RECOVER" -> {
                copimine$plant(frontRight, frontLeft, hindRight, hindLeft);
                neck.xRot += .24F * (1 - ease);
                head.xRot += (.12F + .06F * (float) Math.sin(age * .7F)) * (1 - ease);
                body.y += .38F * (1 - ease);
                jaw.xRot += (.14F + .11F * (float) Math.sin(age * .39F)) * (1 - ease);
            }
            case "WAVE_DEATH" -> {
                copimine$plant(frontRight, frontLeft, hindRight, hindLeft);
                float fall = Math.min(1F, p / .85F);
                float slump = fall * fall;
                body.xRot += .57F * slump;
                body.y += 4.7F * slump;
                neck.xRot += .67F * slump;
                neck.y += 5.2F * slump;
                head.xRot -= .33F * slump;
                jaw.xRot += .55F * slump;
                frontRight.xRot = -.78F * slump;
                frontLeft.xRot = -.65F * slump;
                hindRight.xRot = .40F * slump;
                hindLeft.xRot = .32F * slump;
            }
            case "WAVE_ROAR" -> {
                float roar = (float) Math.sin(Math.PI * p) * (1 - .5F * p);
                neck.xRot -= .55F * roar;
                neck.y -= 1.7F * roar;
                head.xRot -= .35F * roar;
                jaw.xRot += 1.15F * roar;
                body.xRot -= .14F * roar;
                body.y -= .55F * roar;
                frontRight.xRot -= .30F * roar;
                frontLeft.xRot -= .24F * roar;
            }
            default -> {
                float pace = Math.clamp(state.walkAnimationSpeed * 2.3F, 0F, 1F);
                float stride = state.walkAnimationPos * .6662F;
                float weight = (float) Math.cos(stride);
                float lift = Math.abs(weight);
                neck.xRot += pace * (.07F + .12F * weight);
                neck.y += pace * (.6F * lift - .25F);
                body.y += pace * (.88F * lift - .32F);
                body.xRot += .05F * weight * pace;
                body.zRot += .057F * weight * pace;
                frontRight.xRot += .10F * weight * pace;
                frontLeft.xRot -= .10F * weight * pace;
                hindRight.xRot -= .09F * weight * pace;
                hindLeft.xRot += .09F * weight * pace;
            }
        }
        // Absolute plate poses: the chain shock and the loosening rattle are
        // applied after the body pose, so they ride the real joints.
        RiftRamArmorGeometry.animate(root, stage, sinceBreak,
                state.walkAnimationPos, state.walkAnimationSpeed);
    }

    /**
     * Records the highest authority stage seen for one Ram and returns the ticks
     * since that stage changed.
     *
     * <p>Only a rise is treated as a chain break; a fall means a fresh encounter
     * and is adopted silently. {@link Float#POSITIVE_INFINITY} means "no break to
     * react to", which keeps a join or a reconnect still.</p>
     */
    @Unique
    private static float copimine$observeStage(String uuid, int stage, float age) {
        if (uuid == null || uuid.isBlank() || !Float.isFinite(age)) {
            return Float.POSITIVE_INFINITY;
        }
        if (copimine$armorStages.size() > 64) copimine$armorStages.clear();
        float[] record = copimine$armorStages.get(uuid);
        if (record == null) {
            copimine$armorStages.put(uuid, new float[]{stage, Float.NaN, age});
            return Float.POSITIVE_INFINITY;
        }
        if (stage > record[0]) {
            record[0] = stage;
            record[1] = age;
        } else if (stage < record[0]) {
            record[0] = stage;
            record[1] = Float.NaN;
        }
        record[2] = age;
        if (Float.isNaN(record[1])) return Float.POSITIVE_INFINITY;
        float since = age - record[1];
        return since < 0F ? Float.POSITIVE_INFINITY : since;
    }

    @Unique
    private static void copimine$plant(ModelPart frontRight, ModelPart frontLeft,
                                       ModelPart hindRight, ModelPart hindLeft) {
        frontRight.xRot = frontLeft.xRot = hindRight.xRot = hindLeft.xRot = 0F;
    }
}
