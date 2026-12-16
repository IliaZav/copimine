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
    /** Owner-approved: the body floats up for exactly three seconds, then bursts. */
    static final long LIFT_MS = 3000L;
    /** Hang time at the apex before the rupture, so the lift reads as a beat. */
    static final long HOLD_MS = 180L;
    /**
     * The owner's sketch ends in a large rupture, not a puff: the shell keeps
     * expanding for 1.4 s while its inner facets vanish, a wide shock ring
     * escapes, and straight-flying shards carry the break-up outward.
     */
    static final long BURST_MS = 1400L;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final RiftEventEndermanModel MODEL = new RiftEventEndermanModel(
            RiftEventEndermanModel.getTexturedModelData(RiftEventEndermanModel.Variant.MATERIALIZED_OBSERVER).bakeRoot(),
            RiftEventEndermanModel.Variant.MATERIALIZED_OBSERVER);
    private static final EndermanRenderState POSE = new EndermanRenderState();
    /** Shards released by the rupture; deterministic per cast seed. */
    private static final int DEBRIS_SHARDS = 26;
    private static final double SHARD_SPREAD = 3.6D;
    private static final Facet[] SPHERE = sphere(8, 16);
    private static final Facet[] SHARD = shard();

    private record Facet(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int band, int sector) {}

    private WaveTwoObserverDeathRenderer() {}

    private static final RenderType BODY_LAYER = RenderTypes.entityTranslucent(
            EndEventTextureCatalog.textureForVisual("END_RIFT_MATERIALIZED_OBSERVER_V1"));

    static RenderType bodyLayer() {
        return BODY_LAYER;
    }

    static void drawBody(PoseStack matrices, VertexConsumer buffer, SpellCastPacket cast, long age) {
        if (age < 0 || cast.stage() != 0) return;
        var lane = cast.lanes().getFirst();
        long total = cast.durationTicks() * 50L;
        if (age > total) return;
        float time = Math.clamp(age / (float)LIFT_MS, 0F, 1F);
        float settle = smooth(Math.min(1, time * 1.18F));
        // The body holds, then thins out as the rupture approaches.
        float fade = smooth(Math.clamp((age - LIFT_MS) / (float)HOLD_MS, 0F, 1F));
        int alpha = (int)(248 * (1 - .92F * fade));
        matrices.pushPose();
        matrices.translate(lane.x(), lane.y() + lift(lane, age) + .18D, lane.z());
        matrices.rotateDegrees(Axis.YP, 180F - cast.yaw() - (settle * 22F));
        if (!SpellVisualRenderer.reducedMotion()) {
            matrices.rotateDegrees(Axis.ZP, 67F * settle);
            matrices.rotateDegrees(Axis.XP, 12F * settle);
        }
        matrices.scale(-1, -1, 1);
        POSE.ageInTicks = age / 50F;
        POSE.isCreepy = true;
        // The scream pose is authored against the cinematic clock, so it is
        // driven from a fixed offset: during the lift the arms stay raised.
        MODEL.setupWaveTwoScream(POSE, WaveTwoCinematicTimeline.SCREAM_MILLIS + Math.min(age, 1800L));
        MODEL.renderToBuffer(matrices, buffer, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alpha << 24 | 0xB2EFFF);
        matrices.popPose();
    }

    static int drawEnergy(PoseStack matrices, VertexConsumer buffer, SpellCastPacket cast, long age, int budget) {
        if (age < 0 || age >= cast.durationTicks() * 50L || budget < 64) return 0;
        var lane = cast.lanes().getFirst();
        boolean bursting = cast.stage() == 1;
        float time = bursting ? 1 : Math.clamp(age / (float)LIFT_MS, 0, 1);
        float after = bursting ? Math.clamp(age / (float)BURST_MS, 0, 1) : 0;
        float spread = 1 - (1 - after) * (1 - after);
        boolean reduced = SpellVisualRenderer.reducedMotion();
        float radius = lane.radius() * (bursting ? .85F + spread * 3.15F : .78F + .42F * smooth(time));
        matrices.pushPose();
        matrices.translate(lane.x(), lane.y() + lift(lane, age), lane.z());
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
                    : (.13F + .42F * time) * energy * (seam ? 1.2F : .72F);
            int core = color(alpha, bursting && after < .2F || seam ? 0xEFC1FF : 0xA44BF3);
            int edge = color(alpha * (bursting ? .27F : .53F), 0x6642E8);
            SpellVisualRenderer.quad(buffer, matrices.last(), facet.a(), facet.b(), facet.c(), facet.d(),
                    facet.normal(), core, edge);
            count += 4;
        }
        matrices.popPose();
        // A second, delayed wave shears across the equator. Wedges bend
        // away from the core while the leading rim cools from white to indigo.
        if (bursting && !reduced) {
            for (int band = 0; band < 2; band++) {
                float t = Math.clamp((after - band * .15F) / .81F, 0F, 1F);
                if (t <= 0 || t >= 1) continue;
                matrices.pushPose();
                matrices.translate(lane.x(), lane.y() + lane.length(), lane.z());
                matrices.rotateDegrees(Axis.XP, band == 0 ? 32F : -43F);
                matrices.rotateDegrees(Axis.YP, (band == 0 ? 1 : -1) * (38F + t * 88F));
                double outer = (.25D + (1 - Math.pow(1-t, 3)) * (band == 0 ? 6.3 : 4.8));
                for (int i = 0; i < 28 && count+4 <= budget; i++) {
                    double a = i * Math.PI / 14, b = a + .2D;
                    double inner = outer * (.65 + t * .3 + .04 * Math.sin(i*3.1));
                    double y = Math.sin(i*2.7 + t*8) * .43 * (1-t);
                    int hot = color((1-t)*.87F, band==0 ? 0xFFE5AD : 0x87FBFF);
                    int cold = color((1-t)*.31F, 0x8935EF);
                    SpellVisualRenderer.quad(buffer, matrices.last(),
                            new Vec3(inner*Math.cos(a),y,inner*Math.sin(a)),
                            new Vec3(inner*Math.cos(b),y,inner*Math.sin(b)),
                            new Vec3(outer*Math.cos(b),0,outer*Math.sin(b)),
                            new Vec3(outer*Math.cos(a),0,outer*Math.sin(a)),
                            new Vec3(0,1,0),hot,cold);
                    count+=4;
                }
                matrices.popPose();
            }
        }
        if (bursting && count + 16 <= budget && after < .75F) {
            matrices.pushPose();
            matrices.translate(lane.x(), lane.y() + lane.length(), lane.z());
            float ring = 1.15F + spread * 6.6F;
            matrices.scale(ring, ring * .30F, ring);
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
        // Rising aurora column: the reborn copy visibly peels away from the
        // ordinary purple observers while it climbs, before it bursts.
        if (!bursting) {
            float rise = smooth(time) * lane.length();
            int bands = reduced ? 3 : 6;
            for (int band = 0; band < bands; band++) {
                if (count + 4 > budget) break;
                float t = (band + 1F) / (bands + 1F);
                float fade = .62F * (1F - t) * (.35F + .65F * time);
                int amber = color(fade, 0xFFC46A);
                matrices.pushPose();
                matrices.translate(lane.x(), lane.y() + rise * t * .92F, lane.z());
                if (!reduced) matrices.rotateDegrees(Axis.YP, age * .12F + band * 47F);
                float width = radius * (.48F - .22F * t);
                matrices.scale(width, width * .22F, width);
                for (Facet facet : SPHERE) {
                    if (count + 4 > budget) break;
                    if (facet.band() != 2 || facet.sector() % 2 != 0) continue;
                    SpellVisualRenderer.quad(buffer, matrices.last(), facet.a(), facet.b(), facet.c(),
                            facet.d(), facet.normal(), amber, amber & 0x1CFFFFFF);
                    count += 4;
                }
                matrices.popPose();
            }
        }
        if (bursting && !reduced && after < .92F) {
            for (int shard = 0; shard < DEBRIS_SHARDS && count + SHARD.length*4 <= budget; shard++) {
                double yaw = ((cast.seed() >>> (shard % 32)) & 0xFF) * (Math.PI * 2 / 256) + shard * .41D;
                double pitch = -.55D + ((shard * 37) % 100) * .021D;
                double speed = 1.2D + (shard % 7) * .32D;
                double travel = speed * spread * SHARD_SPREAD;
                double x = Math.cos(yaw) * travel;
                double z = Math.sin(yaw) * travel;
                double y = Math.max(-2.2D, Math.sin(pitch) * travel) + .35D + after * .8D - after * after * 3.8D;
                matrices.pushPose();
                matrices.translate(lane.x() + x, lane.y() + lane.length() + y, lane.z() + z);
                matrices.rotateDegrees(Axis.YP, (float)(yaw * 57.2957795D));
                matrices.rotateDegrees(Axis.XP, (float)(pitch * 57.2957795D));
                matrices.rotateDegrees(Axis.ZP, after * (shard % 2 == 0 ? 480 : -360));
                float size = (.09F + .026F * (shard%4)) * (1-after*after);
                matrices.scale(size, size*2.3F, size);
                int tint = color((1 - after) * .8F, shard % 3 == 0 ? 0xE7B9FF : 0x9E7BFF);
                for (Facet facet : SHARD) {
                    SpellVisualRenderer.quad(buffer, matrices.last(), facet.a(), facet.b(), facet.c(),
                            facet.d(), facet.normal(), tint, tint & 0x22FFFFFF);
                }
                matrices.popPose();
                count += SHARD.length * 4;
            }
        }
        return count;
    }

    private static float lift(SpellCastPacket.Lane lane, long age) {
        // Lift follows the authored clip: mostly linear with a short settle, and
        // it stays at the apex through the hold so the rupture lands at one point.
        if (age >= LIFT_MS) {
            return lane.length();
        }
        float time = Math.clamp(age / (float)LIFT_MS, 0, 1);
        // Accelerate out of the ground, decelerate into the apex.
        float eased = time * time * (3F - 2F * time) * .42F + time * .58F;
        return lane.length() * eased;
    }

    private static float smooth(float value) {
        return value * value * (3F - 2F * value);
    }

    private static int color(float alpha, int rgb) {
        return (int)(Math.clamp(alpha, 0, 1) * 255F) << 24 | rgb;
    }

    /**
     * A small irregular tetrahedron used for the rupture debris. Four facets is
     * cheap enough to draw 26 shards inside the shared vertex budget.
     */
    private static Facet[] shard() {
        Vec3 top = new Vec3(0, .62, 0);
        Vec3 a = new Vec3(-.34, -.28, .21);
        Vec3 b = new Vec3(.31, -.31, .17);
        Vec3 c = new Vec3(.02, -.22, -.36);
        return new Facet[] {
                new Facet(a, b, top, top, a.add(b).add(top).normalize(), 0, 0),
                new Facet(b, c, top, top, b.add(c).add(top).normalize(), 0, 1),
                new Facet(c, a, top, top, c.add(a).add(top).normalize(), 0, 2),
                new Facet(a, c, b, b, a.add(c).add(b).normalize(), 0, 3)
        };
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
