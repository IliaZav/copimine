package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.copimine.endevent.domain.SpellCastPacket;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Presentation of a confirmed Wave 2 kill. The signed lane anchors the lift and the rupture. */
final class WaveTwoObserverDeathRenderer {
    static final String SPELL = "wave2_observer_death";
    private static final long LIFT_MS = 3000L;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final RiftEventEndermanModel MODEL = new RiftEventEndermanModel(
            RiftEventEndermanModel.getTexturedModelData(RiftEventEndermanModel.Variant.MATERIALIZED_OBSERVER).bakeRoot(),
            RiftEventEndermanModel.Variant.MATERIALIZED_OBSERVER);
    private static final EndermanRenderState POSE = new EndermanRenderState();
    private static final Facet[] SPHERE = sphere(8, 16);

    private record Facet(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int band, int sector) {}

    private WaveTwoObserverDeathRenderer() {}

    static RenderType bodyLayer() {
        return RenderTypes.entityTranslucent(EndEventTextureCatalog.textureForVisual(
                "END_RIFT_MATERIALIZED_OBSERVER_V1"));
    }

    static void drawBody(PoseStack matrices, VertexConsumer buffer, SpellCastPacket cast, long age) {
        if (age < 0 || cast.stage() != 0) return;
        var lane = cast.lanes().getFirst();
        float time = Math.min(1, age / (float)LIFT_MS);
        float settle = smooth(Math.min(1, time * 1.18F));
        int alpha = (int)(248 * (1 - .65F * smooth(Math.clamp((time - .78F) / .22F, 0, 1))));
        matrices.pushPose();
        matrices.translate(lane.x(), lane.y() + lift(lane, time) + .18D, lane.z());
        matrices.rotateDegrees(Axis.YP, 180F - cast.yaw());
        if (!SpellVisualRenderer.reducedMotion()) {
            matrices.rotateDegrees(Axis.ZP, 67F * settle);
            matrices.rotateDegrees(Axis.XP, 12F * settle);
        }
        matrices.scale(-1, -1, 1);
        POSE.ageInTicks = age / 50F;
        POSE.isCreepy = true;
        MODEL.setupWaveTwoScream(POSE, WaveTwoCinematicTimeline.SCREAM_MILLIS + Math.min(age, 1800L));
        MODEL.renderToBuffer(matrices, buffer, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alpha << 24 | 0xB2EFFF);
        matrices.popPose();
    }

    static int drawEnergy(PoseStack matrices, VertexConsumer buffer, SpellCastPacket cast, long age, int budget) {
        if (age < 0 || age >= cast.durationTicks() * 50L || budget < 64) return 0;
        var lane = cast.lanes().getFirst();
        boolean bursting = cast.stage() == 1;
        float time = bursting ? 1 : Math.clamp(age / (float)LIFT_MS, 0, 1);
        float after = bursting ? Math.clamp(age / 900F, 0, 1) : 0;
        float spread = 1 - (1 - after) * (1 - after);
        boolean reduced = SpellVisualRenderer.reducedMotion();
        float radius = lane.radius() * (bursting ? .85F + spread * 1.65F : .78F + .22F * smooth(time));
        matrices.pushPose();
        matrices.translate(lane.x(), lane.y() + lift(lane, time), lane.z());
        if (!reduced) matrices.rotateDegrees(Axis.YP, (cast.seed() & 127) + age * .065F);
        matrices.scale(radius, radius, radius);
        int count = 0;
        for (Facet facet : SPHERE) {
            if (count + 4 > budget) break;
            int index = facet.band() * 17 + facet.sector();
            if (bursting && index % 3 == 0 && spread > .15F) continue;
            float energy = reduced ? .68F : .58F + .35F * (float)Math.sin(index * .75 + age * .014);
            boolean seam = (facet.band() + facet.sector()) % 5 == 0;
            float alpha = bursting ? (1 - after) * (seam ? .82F : .38F)
                    : (.13F + .24F * time) * energy * (seam ? 1.2F : .72F);
            int core = color(alpha, bursting && after < .2F || seam ? 0xEFC1FF : 0xA44BF3);
            int edge = color(alpha * (bursting ? .27F : .53F), 0x6642E8);
            SpellVisualRenderer.quad(buffer, matrices.last(), facet.a(), facet.b(), facet.c(), facet.d(),
                    facet.normal(), core, edge);
            count += 4;
        }
        matrices.popPose();
        if (bursting && count + 16 <= budget && after < .75F) {
            matrices.pushPose();
            matrices.translate(lane.x(), lane.y() + lane.length(), lane.z());
            float ring = 1.15F + spread * 3.7F;
            matrices.scale(ring, ring * .32F, ring);
            for (Facet facet : SPHERE) {
                if (count + 4 > budget) break;
                if (facet.band() != 4 || facet.sector() % (reduced ? 2 : 1) != 0) continue;
                int edge = color((.72F - after) * .7F, 0xCA87FF);
                SpellVisualRenderer.quad(buffer, matrices.last(), facet.a(), facet.b(), facet.c(), facet.d(),
                        facet.normal(), edge, edge & 0x28FFFFFF);
                count += 4;
            }
            matrices.popPose();
        }
        return count;
    }

    private static float lift(SpellCastPacket.Lane lane, float time) {
        return lane.length() * smooth(time);
    }

    private static float smooth(float value) {
        return value * value * (3F - 2F * value);
    }

    private static int color(float alpha, int rgb) {
        return (int)(Math.clamp(alpha, 0, 1) * 255F) << 24 | rgb;
    }

    private static Facet[] sphere(int bands, int sectors) {
        List<Facet> mesh = new ArrayList<>(bands * sectors);
        for (int band = 0; band < bands; band++) {
            double low = -Math.PI / 2 + band * Math.PI / bands;
            double high = low + Math.PI / bands;
            for (int sector = 0; sector < sectors; sector++) {
                double start = 2 * Math.PI * sector / sectors;
                double end = start + 2 * Math.PI / sectors;
                var a = point(high, start);
                var b = point(high, end);
                var c = point(low, end);
                var d = point(low, start);
                mesh.add(new Facet(a, b, c, d, a.add(c).normalize(), band, sector));
            }
        }
        return mesh.toArray(Facet[]::new);
    }

    private static Vec3 point(double latitude, double longitude) {
        double ring = Math.cos(latitude);
        return new Vec3(ring * Math.cos(longitude), Math.sin(latitude), ring * Math.sin(longitude));
    }
}
