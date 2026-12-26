package me.copimine.client.brew;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import me.copimine.fabric.brew.BrewGraph;
import me.copimine.fabric.brew.BrewWire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * Rich diegetic 3D world rendering & shared-budget client particles for the vanilla brewing lab.
 * Zero texture replacements, zero blockstate edits, zero TPS impact.
 */
public final class BrewLabClient implements ClientModInitializer {
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("copimine", "textures/effect/white.png");
    private static final int BUDGET_LOW = 60;
    private static final int BUDGET_HIGH = 180;
    private final Random rng = new Random();
    private long lastParticleTick = -1L;

    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int tint, boolean emissive) {}

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.RoomFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptRoom(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.StillFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptStill(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.EventFrame.ID, (p, ctx) -> ctx.client().execute(() -> {
            BrewSteamState.acceptEvent(p);
            spawnBurstParticles(p);
        }));
        ClientPlayConnectionEvents.JOIN.register((h, s, m) -> BrewSteamState.clear());
        ClientPlayConnectionEvents.DISCONNECT.register((h, m) -> BrewSteamState.clear());
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            var q = ctx.levelState();
            draw(ctx.submitNodeCollector(), q.cameraRenderState.pos, q.gameTime + q.worldPartialTicks);
        });
    }

    private void onClientTick(Minecraft m) {
        if (m == null || m.level == null) return;
        BrewSteamState.ensureWorld(m.level);
        long now = m.level.getGameTime();

        // Smoothly interpolate client animation channels & prune stale entries.
        BrewSteamState.ROOMS.entrySet().removeIf(e -> now - e.getValue().receivedTick > 180);
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            rv.smoothDensity += (rv.frame.density() - rv.smoothDensity) * 0.10f;
        }
        BrewSteamState.STILLS.entrySet().removeIf(e -> now - e.getValue().receivedTick > 160);
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            sv.smoothPressure += (sv.frame.pressure() - sv.smoothPressure) * 0.16f;
            sv.smoothTemp += (sv.frame.temp() - sv.smoothTemp) * 0.12f;
            sv.smoothFill += (sv.frame.outputFill() - sv.smoothFill) * 0.14f;
            float targetAngle = sv.frame.valveOpen() ? (float) Math.PI : 0f;
            sv.valveAngle += (targetAngle - sv.valveAngle) * 0.22f;
            sv.stirPulse = Math.max(0f, sv.stirPulse - 0.025f);
            sv.pressSlam = Math.max(0f, sv.pressSlam - 0.075f);
            sv.blastPulse = Math.max(0f, sv.blastPulse - 0.04f);
            sv.dropPulse = Math.max(0f, sv.dropPulse - 0.05f);
        }
        BrewSteamState.BURSTS.removeIf(b -> now - b.bornTick() > 40);

        if (now == lastParticleTick) return;
        lastParticleTick = now;

        int budget = m.options.particles().get().toString().equals("ALL") ? BUDGET_HIGH : BUDGET_LOW;
        int spent = 0;

        // Shared particle budget across ALL rooms and ALL stills (20 boilers stay smooth!).
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            var rf = rv.frame;
            if (rf.density() < 0.06f && rf.exhausts().isEmpty()) continue;
            // Exterior exhaust plumes (rooftop chimney / submerged bubbler)
            for (int i = 0; i < rf.exhausts().size() && spent < budget; i++) {
                BlockPos ex = rf.exhausts().get(i);
                byte kind = i < rf.exhaustTypes().size() ? rf.exhaustTypes().get(i) : 0;
                double cx = ex.getX() + 0.5, cy = ex.getY() + 0.5, cz = ex.getZ() + 0.5;
                if (kind == BrewGraph.EXHAUST_OUTDOOR && now % 3 == 0) {
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, cx, cy + 0.1, cz,
                        (Math.sin(now * 0.07 + i) * 0.012), 0.065 + rf.density() * 0.03, (Math.cos(now * 0.06 + i) * 0.012));
                    spent++;
                } else if (kind == BrewGraph.EXHAUST_WATER && now % 2 == 0) {
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, cx + (rng.nextDouble() - 0.5) * 0.5,
                        cy + 0.2, cz + (rng.nextDouble() - 0.5) * 0.5, 0, 0.06, 0);
                    m.level.addParticle(ParticleTypes.SULFUR_BUBBLES, cx, cy + 0.1, cz, 0, 0.04, 0);
                    spent += 2;
                }
            }
            // Ambient ceiling vapor wisps proportional to room density
            int puffs = Math.min(4, Math.max(0, Math.round(rv.smoothDensity * 3.5f)));
            if (now % 3 == 0 && puffs > 0) {
                for (int k = 0; k < puffs && spent < budget; k++) {
                    double x = rf.minX() + rng.nextDouble() * Math.max(1, rf.maxX() - rf.minX() + 1);
                    double z = rf.minZ() + rng.nextDouble() * Math.max(1, rf.maxZ() - rf.minZ() + 1);
                    double y = rf.ceilingY() - 0.25 - rng.nextDouble() * (0.4 + rv.smoothDensity * 2.2);
                    if (rv.smoothDensity > 0.65f && k == 0) {
                        m.level.addParticle(ParticleTypes.NOXIOUS_GAS_CLOUD, x, y, z, 0.008, -0.006, 0.006);
                    } else {
                        m.level.addParticle(ParticleTypes.WHITE_SMOKE, x, y, z,
                            (rng.nextDouble() - 0.5) * 0.01, -0.005, (rng.nextDouble() - 0.5) * 0.01);
                    }
                    spent++;
                }
            }
        }

        // Still bubbles, valve leaks, oxidation wisps, overheat sparks & aging sparkles!
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            if (spent >= budget) break;
            var f = sv.frame;
            if (!f.active() && sv.smoothTemp < 0.25f && f.agingTier() == 0) continue;

            // Vat bubbling & steam
            if (f.waterLevel() > 0 && now % 3 == 0 && spent < budget) {
                BlockPos v = f.vats().get((int) (now % Math.max(1, f.vats().size())));
                double topY = v.getY() + liquidHeight(f.waterLevel());
                double ox = (rng.nextDouble() - 0.5) * 0.55;
                double oz = (rng.nextDouble() - 0.5) * 0.55;
                m.level.addParticle(f.soulMode() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.BUBBLE_POP,
                    v.getX() + 0.5 + ox, topY + 0.03, v.getZ() + 0.5 + oz, 0, 0.04, 0);
                spent++;
                if (sv.smoothTemp > 0.45f && spent < budget) {
                    m.level.addParticle(ParticleTypes.WHITE_SMOKE,
                        v.getX() + 0.5 + ox * 0.7, topY + 0.14, v.getZ() + 0.5 + oz * 0.7, 0, 0.03 + sv.smoothTemp * 0.025, 0);
                    spent++;
                }
            }
            // Oxidized pipes leak gentle green-tinted steam wisps from joints!
            if (f.oxidation() > 0.25f && !f.joints().isEmpty() && now % 6 == 0 && spent < budget) {
                BlockPos j = f.joints().get((int) ((now / 6) % f.joints().size()));
                m.level.addParticle(ParticleTypes.WHITE_SMOKE, j.getX() + 0.5, j.getY() + 0.85, j.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.02, 0.03, (rng.nextDouble() - 0.5) * 0.02);
                spent++;
            }
            // High-pressure (>75%) whistling black smoke & flying warning sparks!
            if (sv.smoothPressure >= 0.75f && f.valvePos() != null && now % 2 == 0 && spent < budget) {
                BlockPos vp = f.valvePos();
                m.level.addParticle(ParticleTypes.ELECTRIC_SPARK, vp.getX() + 0.5, vp.getY() + 0.75, vp.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.12, 0.09, (rng.nextDouble() - 0.5) * 0.12);
                if (sv.smoothPressure >= 0.86f) {
                    m.level.addParticle(ParticleTypes.LARGE_SMOKE, vp.getX() + 0.5, vp.getY() + 0.9, vp.getZ() + 0.5, 0, 0.08, 0);
                }
                spent += 2;
            }
            // Barrel aging sparkle
            if (f.agingTier() > 0 && f.outputPos() != null && f.outputKind() == BrewGraph.OUT_BARREL && now % 14 == 0 && spent < budget) {
                BlockPos op = f.outputPos();
                m.level.addParticle(ParticleTypes.ENCHANT, op.getX() + 0.5, op.getY() + 1.15, op.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.25, 0.08, (rng.nextDouble() - 0.5) * 0.25);
                spent++;
            }
        }
    }

    private void spawnBurstParticles(BrewWire.EventFrame e) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null) return;
        double x = e.pos().getX() + 0.5, y = e.pos().getY() + 0.5, z = e.pos().getZ() + 0.5;
        switch (e.kind()) {
            case BrewWire.EV_VALVE_BLAST -> {
                for (int i = 0; i < 16; i++) {
                    double a = i * (Math.PI * 2 / 16);
                    m.level.addParticle(ParticleTypes.CLOUD, x, y + 0.35, z,
                        Math.cos(a) * 0.11 * e.power(), 0.08 + rng.nextDouble() * 0.06, Math.sin(a) * 0.11 * e.power());
                }
            }
            case BrewWire.EV_DROP_IN, BrewWire.EV_SPLASH -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ParticleTypes.SPLASH, x + (rng.nextDouble() - 0.5) * 0.4,
                        y + 0.55, z + (rng.nextDouble() - 0.5) * 0.4,
                        (rng.nextDouble() - 0.5) * 0.08, 0.12, (rng.nextDouble() - 0.5) * 0.08);
                }
            }
            case BrewWire.EV_STIR -> {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI * 0.25;
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, x + Math.cos(a) * 0.28, y + 0.45, z + Math.sin(a) * 0.28, 0, 0.04, 0);
                }
            }
            case BrewWire.EV_PRESS -> {
                for (int i = 0; i < 12; i++) {
                    double a = i * (Math.PI * 2 / 12);
                    m.level.addParticle(ParticleTypes.CRIT, x, y + 0.55, z,
                        Math.cos(a) * 0.12 * e.power(), 0.08, Math.sin(a) * 0.12 * e.power());
                }
            }
            case BrewWire.EV_SCRAPE, BrewWire.EV_ROLL -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ParticleTypes.WHITE_ASH, x + (rng.nextDouble() - 0.5) * 0.5,
                        y + 0.5, z + (rng.nextDouble() - 0.5) * 0.5, 0, 0.05, 0);
                }
            }
            case BrewWire.EV_BOTTLE -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, e.tint() | 0xFF000000),
                        x + (rng.nextDouble() - 0.5) * 0.4, y + 0.65, z + (rng.nextDouble() - 0.5) * 0.4, 0, 0.07, 0);
                }
            }
            case BrewWire.EV_FUEL -> {
                for (int i = 0; i < 12; i++) {
                    m.level.addParticle(ParticleTypes.FLAME, x + (rng.nextDouble() - 0.5) * 0.5,
                        y + 0.1, z + (rng.nextDouble() - 0.5) * 0.5,
                        (rng.nextDouble() - 0.5) * 0.05, 0.09, (rng.nextDouble() - 0.5) * 0.05);
                }
            }
            case BrewWire.EV_PLUME_FAR -> {
                for (int i = 0; i < 3; i++) {
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y + 0.3 + i * 0.4, z, 0, 0.09, 0);
                }
            }
            case BrewWire.EV_DETONATE, BrewWire.EV_RUPTURE -> {
                for (int i = 0; i < 22; i++) {
                    double a = i * (Math.PI * 2 / 22);
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y + 0.5, z,
                        Math.cos(a) * 0.16 * e.power(), 0.14 + rng.nextDouble() * 0.1, Math.sin(a) * 0.16 * e.power());
                }
            }
        }
    }

    private static double liquidHeight(int waterLevel) {
        return switch (waterLevel) {
            case 1 -> 0.5625;
            case 2 -> 0.75;
            case 3 -> 0.9375;
            default -> 0.30;
        };
    }

    private static int rgba(int rgb, double alpha) {
        int a = Math.clamp((int) Math.round(alpha * 255.0), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static void quad(List<Face> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int col, boolean em) {
        out.add(new Face(a, b, c, d, col, em));
    }

    private static Vec3 plane(Vec3 c, Vec3 right, Vec3 up, double ang, double rad) {
        return c.add(right.scale(Math.cos(ang) * rad)).add(up.scale(Math.sin(ang) * rad));
    }

    private static void disc(List<Face> out, Vec3 c, Vec3 right, Vec3 up, double r0, double r1, int segs, double spin, int col, boolean em) {
        for (int i = 0; i < segs; i++) {
            double a0 = spin + i * (Math.PI * 2 / segs);
            double a1 = spin + (i + 1) * (Math.PI * 2 / segs);
            quad(out, plane(c, right, up, a0, r0), plane(c, right, up, a1, r0),
                plane(c, right, up, a1, r1), plane(c, right, up, a0, r1), col, em);
        }
    }

    private static void tube(List<Face> out, Vec3 a, Vec3 b, double w0, double w1, int sides, int col, boolean em) {
        Vec3 diff = b.subtract(a);
        double len = diff.length();
        if (len < 0.005) return;
        Vec3 axis = diff.scale(1.0 / len);
        Vec3 ref = Math.abs(axis.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = axis.cross(ref).normalize();
        Vec3 up = axis.cross(right).normalize();
        for (int k = 0; k < sides; k++) {
            double t0 = k * (Math.PI * 2 / sides);
            double t1 = (k + 1) * (Math.PI * 2 / sides);
            quad(out, plane(a, right, up, t0, w0), plane(a, right, up, t1, w0),
                plane(b, right, up, t1, w1), plane(b, right, up, t0, w1), col, em);
        }
    }

    private void draw(SubmitNodeCollector out, Vec3 eye, double now) {
        if (BrewSteamState.STILLS.isEmpty() && BrewSteamState.ROOMS.isEmpty() && BrewSteamState.BURSTS.isEmpty()) return;
        var emFaces = new ArrayList<Face>(900);
        var trFaces = new ArrayList<Face>(600);
        Vec3 xAxis = new Vec3(1, 0, 0), zAxis = new Vec3(0, 0, 1), yAxis = new Vec3(0, 1, 0);

        // 1. Render every active still (animated liquid, swirl, ladle, pipes, valve wheel, gauge, output modules!)
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            var f = sv.frame;
            if (eye.distanceToSqr(f.anchor().getX() + 0.5, f.anchor().getY() + 0.5, f.anchor().getZ() + 0.5) > 42 * 42) continue;

            double shake = sv.smoothPressure > 0.65f
                ? (sv.smoothPressure - 0.65f) * 0.045 * Math.sin(now * 2.1 + f.anchor().hashCode())
                : 0.0;
            int brewRgb = f.mixTint();
            int foamRgb = 0xEBF4EF;
            int warnRgb = sv.smoothPressure > 0.85f ? 0xFF3A1A : 0xFFA524;

            // (a) Cauldron animated liquid surface + swirling vortex + foam bubbles + stirring ladle + drop orb!
            double swirlSpeed = 0.08 + sv.smoothTemp * 0.14 + sv.stirPulse * 0.45;
            double liqH = liquidHeight(f.waterLevel());
            for (BlockPos v : f.vats()) {
                Vec3 center = new Vec3(v.getX() + 0.5 + shake * 0.5, v.getY() + liqH + 0.015, v.getZ() + 0.5);
                if (f.waterLevel() > 0) {
                    // Base tinted liquid disc (flat inside vanilla cauldron rim 0.375)
                    double boilWobble = Math.sin(now * (0.28 + sv.smoothTemp * 0.3) + v.getX() * 2 + v.getZ()) * (0.008 + sv.smoothTemp * 0.016);
                    disc(trFaces, center.add(0, boilWobble, 0), xAxis, zAxis, 0.0, 0.37, 10, now * swirlSpeed, rgba(brewRgb, 0.82), false);
                    // Inner glowing swirl ribbon
                    disc(emFaces, center.add(0, boilWobble + 0.008, 0), xAxis, zAxis, 0.10, 0.24, 8, -now * swirlSpeed * 1.4, rgba(brewRgb, 0.42 + sv.stirPulse * 0.38), true);
                    // Outer boiling foam collar
                    double foamAlpha = 0.22 + sv.smoothTemp * 0.28 + sv.stirPulse * 0.35;
                    disc(trFaces, center.add(0, boilWobble + 0.012, 0), xAxis, zAxis, 0.28, 0.375, 10, now * swirlSpeed * 0.8, rgba(foamRgb, Math.min(0.85, foamAlpha)), false);
                    // Animated 3D bubbles popping up & down on liquid
                    int bubCount = 2 + Math.round(sv.smoothTemp * 3);
                    for (int b = 0; b < bubCount; b++) {
                        double phase = (now * (0.14 + b * 0.03) + b * 2.1 + v.getX()) % 1.0;
                        double ba = b * (Math.PI * 2 / bubCount) + now * 0.05;
                        double br = 0.10 + (b % 2) * 0.14;
                        double by = Math.sin(phase * Math.PI) * (0.05 + sv.smoothTemp * 0.07);
                        double rad = (0.028 + 0.028 * Math.sin(phase * Math.PI));
                        Vec3 bp = center.add(Math.cos(ba) * br, by, Math.sin(ba) * br);
                        tube(emFaces, bp.add(0, -rad * 0.4, 0), bp.add(0, rad * 0.7, 0), rad, rad * 0.55, 5, rgba(0xFFFFFF, 0.58 * Math.sin(phase * Math.PI)), true);
                    }
                    // Orbiting ingredient morsels floating in the swirl (diegetic count 1..6!)
                    int ingCount = Math.min(6, f.ingredients());
                    for (int k = 0; k < ingCount; k++) {
                        double ia = now * swirlSpeed * 0.75 + k * (Math.PI * 2 / Math.max(1, ingCount)) + v.getZ();
                        double ir = 0.17 + (k % 2) * 0.08;
                        double bob = Math.sin(now * 0.22 + k * 1.6) * 0.022;
                        Vec3 ip = center.add(Math.cos(ia) * ir, 0.025 + bob, Math.sin(ia) * ir);
                        int dotCol = lerpRgb(brewRgb, 0xFFE9B5, (k % 3) * 0.28f);
                        tube(trFaces, ip.add(0, -0.022, 0), ip.add(0, 0.028, 0), 0.032, 0.026, 4, rgba(dotCol, 0.92), false);
                    }
                }
                // Warm under-glow heat aura beneath heated vat (amber or icy cyan for soul fire!)
                if (sv.smoothTemp > 0.22f) {
                    int heatRgb = f.soulMode() ? 0x3AD7FF : (sv.smoothPressure > 0.85f ? 0xFF3E1C : 0xFF942E);
                    double glowA = Math.min(0.45, (sv.smoothTemp - 0.18f) * 0.42) * (0.78 + 0.22 * Math.sin(now * 0.24 + v.getX()));
                    disc(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 0.02, v.getZ() + 0.5), xAxis, zAxis, 0.18, 0.56, 10, now * 0.02, rgba(heatRgb, glowA), true);
                }
                // High-pressure danger halo around cauldron rim
                if (sv.smoothPressure >= 0.72f) {
                    double hp = (sv.smoothPressure - 0.72f) / 0.28f;
                    double pulse = 0.55 + 0.45 * Math.sin(now * 0.48);
                    disc(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 1.02, v.getZ() + 0.5), xAxis, zAxis,
                        0.40, 0.54, 12, now * 0.06, rgba(warnRgb, hp * 0.52 * pulse), true);
                }
            }

            // (b) Stirring wooden ladle sweeping inside anchor vat for ~2.2s after stir!
            if (sv.stirPulse > 0.02f) {
                BlockPos a = f.anchor();
                double ang = (1.0 - sv.stirPulse) * Math.PI * 6.0;
                double reach = 0.22 * Math.min(1f, sv.stirPulse * 2.5f);
                Vec3 tip = new Vec3(a.getX() + 0.5 + Math.cos(ang) * reach, a.getY() + liqH - 0.05, a.getZ() + 0.5 + Math.sin(ang) * reach);
                Vec3 handleTop = new Vec3(a.getX() + 0.5 - Math.cos(ang) * 0.28, a.getY() + liqH + 0.85, a.getZ() + 0.5 - Math.sin(ang) * 0.28);
                tube(trFaces, tip, handleTop, 0.026, 0.020, 5, rgba(0x8C5D32, Math.min(1.0, sv.stirPulse * 2.0)), false);
                tube(trFaces, tip.add(0, -0.02, 0), tip.add(0, 0.05, 0), 0.075, 0.045, 6, rgba(0x6E4521, Math.min(1.0, sv.stirPulse * 2.0)), false);
            }

            // (c) Ingredient drop tumbling arc into cauldron!
            if (sv.dropPulse > 0.02f) {
                BlockPos a = f.anchor();
                double t = 1.0 - sv.dropPulse;
                double yArc = Math.sin(Math.min(1.0, t * 1.4) * Math.PI) * 0.95;
                Vec3 p = new Vec3(a.getX() + 0.5 + Math.cos(t * 9) * 0.14 * sv.dropPulse,
                    a.getY() + liqH + 0.06 + yArc, a.getZ() + 0.5 + Math.sin(t * 9) * 0.14 * sv.dropPulse);
                double s = 0.08 * (0.6 + 0.4 * sv.dropPulse);
                tube(emFaces, p.add(0, -s, 0), p.add(0, s, 0), s, s * 0.7, 5, rgba(sv.dropTint, sv.dropPulse), true);
            }

            // (d) Pipe network brass flange rings & travelling glowing distillate pulse!
            int pCount = f.pipes().size();
            for (int i = 0; i < f.joints().size(); i++) {
                BlockPos jp = f.joints().get(i);
                Vec3 jc = new Vec3(jp.getX() + 0.5 + shake, jp.getY() + 0.5, jp.getZ() + 0.5);
                int collarRgb = f.oxidation() > 0.5f ? 0x5B8C74 : 0xC99848;
                disc(trFaces, jc.add(0, -0.02, 0), xAxis, zAxis, 0.17, 0.27, 8, 0, rgba(collarRgb, 0.9), false);
            }
            if (f.active() && pCount > 0) {
                double travel = (now * (0.045 + sv.smoothTemp * 0.04)) % 1.0;
                for (int pulse = 0; pulse < 2; pulse++) {
                    double u = (travel + pulse * 0.5) % 1.0;
                    int idx = Math.min(pCount - 1, (int) Math.floor(u * pCount));
                    BlockPos pp = f.pipes().get(idx);
                    Vec3 pc = new Vec3(pp.getX() + 0.5, pp.getY() + 0.5, pp.getZ() + 0.5);
                    disc(emFaces, pc, xAxis, zAxis, 0.12, 0.29, 8, now * 0.1, rgba(brewRgb, 0.65), true);
                }
            }

            // (e) Diegetic Brass Pressure Gauge & Animated Red Needle (facing camera for effortless readability!)
            BlockPos vp = f.valvePos() != null ? f.valvePos() : f.anchor();
            Vec3 gaugePos = new Vec3(vp.getX() + 0.5 + shake * 1.3, vp.getY() + 1.18, vp.getZ() + 0.5);
            Vec3 toCam = eye.subtract(gaugePos);
            Vec3 forward = new Vec3(toCam.x, 0, toCam.z);
            if (forward.lengthSqr() > 0.01) {
                forward = forward.normalize();
                Vec3 gRight = new Vec3(-forward.z, 0, forward.x);
                // Dark brass bezel + ivory dial face
                disc(trFaces, gaugePos, gRight, yAxis, 0.0, 0.21, 12, 0, rgba(0x5B3F22, 0.96), false);
                disc(emFaces, gaugePos.add(forward.scale(0.012)), gRight, yAxis, 0.0, 0.165, 12, 0, rgba(0xF3EEDC, 0.96), true);
                // Painted green / amber / red pressure arcs
                for (int s = 0; s < 9; s++) {
                    double a0 = Math.PI * (1.15 - s * (1.30 / 9.0));
                    double a1 = Math.PI * (1.15 - (s + 1) * (1.30 / 9.0));
                    int arcCol = s < 5 ? 0x35B85A : (s < 7 ? 0xF5A623 : 0xEB3B2E);
                    quad(emFaces,
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a0, 0.11),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a1, 0.11),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a1, 0.145),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a0, 0.145),
                        rgba(arcCol, 0.95), true);
                }
                // Quivering needle!
                double jitter = sv.smoothPressure > 0.55f ? Math.sin(now * 2.8) * (sv.smoothPressure - 0.55f) * 0.35 : 0.0;
                double needleAngle = Math.PI * (1.15 - Math.clamp(sv.smoothPressure, 0f, 1.08f) * 1.30) + jitter;
                Vec3 nTip = plane(gaugePos.add(forward.scale(0.025)), gRight, yAxis, needleAngle, 0.145);
                Vec3 nBase = gaugePos.add(forward.scale(0.025));
                Vec3 perp = gRight.scale(-Math.sin(needleAngle) * 0.014).add(yAxis.scale(Math.cos(needleAngle) * 0.014));
                quad(emFaces, nBase.subtract(perp), nBase.add(perp), nTip.add(perp.scale(0.25)), nTip.subtract(perp.scale(0.25)), rgba(0xC92020, 1.0), true);
                disc(trFaces, nBase.add(forward.scale(0.006)), gRight, yAxis, 0.0, 0.026, 6, 0, rgba(0x2D2016, 1.0), false);
            }

            // (f) Interactive Spinning Spoked Valve Wheel (on virtual joint valve, or subtle highlight ring on lever)
            if (f.valvePos() != null) {
                Vec3 wc = new Vec3(f.valvePos().getX() + 0.5 + shake, f.valvePos().getY() + 0.58, f.valvePos().getZ() + 0.5);
                if (!f.hasPhysicalValve()) {
                    double spin = sv.valveAngle;
                    int wheelRgb = f.valveOpen() ? 0x3BD67A : 0xCC3B2E;
                    Vec3 wRight = xAxis, wUp = zAxis;
                    disc(trFaces, wc.add(0, 0.24, 0), wRight, wUp, 0.21, 0.28, 12, spin, rgba(wheelRgb, 0.96), false);
                    for (int k = 0; k < 4; k++) {
                        double ka = spin + k * (Math.PI * 0.5);
                        tube(trFaces, wc.add(0, 0.24, 0), plane(wc.add(0, 0.24, 0), wRight, wUp, ka, 0.24), 0.022, 0.018, 4, rgba(0x8B6334, 0.96), false);
                    }
                    tube(trFaces, wc.add(0, 0.02, 0), wc.add(0, 0.28, 0), 0.032, 0.032, 6, rgba(0xA67D3F, 0.96), false);
                }
                // Steam blast cone erupting when valve opens!
                if (sv.blastPulse > 0.05f) {
                    double coneH = 1.65 * (1.0 - sv.blastPulse * 0.35);
                    tube(trFaces, wc.add(0, 0.3, 0), wc.add(0, 0.3 + coneH, 0), 0.08, 0.44, 8, rgba(0xF0F4F2, sv.blastPulse * 0.58), false);
                }
            }

            // (g) Swappable Output Module 3D Animations!
            if (f.outputPos() != null) {
                BlockPos op = f.outputPos();
                switch (f.outputKind()) {
                    case BrewGraph.OUT_BARREL -> {
                        // Drip stream from pipe + rising meniscus halo + aging tiers I..III gold rings!
                        Vec3 bTop = new Vec3(op.getX() + 0.5, op.getY() + 1.03, op.getZ() + 0.5);
                        if (f.active() && !f.pipes().isEmpty()) {
                            BlockPos lastP = f.pipes().getLast();
                            Vec3 pEnd = new Vec3(lastP.getX() + 0.5, lastP.getY() + 0.5, lastP.getZ() + 0.5);
                            if (pEnd.distanceToSqr(bTop) <= 6.25) {
                                tube(emFaces, pEnd, bTop, 0.024, 0.018, 4, rgba(brewRgb, 0.72), true);
                            }
                        }
                        if (sv.smoothFill > 0.02f) {
                            disc(emFaces, bTop, xAxis, zAxis, 0.14, 0.14 + sv.smoothFill * 0.28, 10, now * 0.04, rgba(brewRgb, 0.68), true);
                        }
                        for (int tier = 0; tier < f.agingTier(); tier++) {
                            double ry = op.getY() + 0.25 + tier * 0.28 + Math.sin(now * 0.09 + tier) * 0.03;
                            disc(emFaces, new Vec3(op.getX() + 0.5, ry, op.getZ() + 0.5), xAxis, zAxis, 0.56, 0.61, 12, now * (0.05 + tier * 0.02), rgba(0xFFD559, 0.60), true);
                        }
                    }
                    case BrewGraph.OUT_POWDER -> {
                        if (sv.smoothFill > 0.03f) {
                            double h = 0.02 + sv.smoothFill * 0.14;
                            Vec3 pc = new Vec3(op.getX() + 0.5, op.getY() + 0.18 + h * 0.5, op.getZ() + 0.5);
                            double r = 0.18 + sv.smoothFill * 0.22;
                            quad(emFaces, pc.add(-r, h * 0.5, -r), pc.add(r, h * 0.5, -r), pc.add(r, h * 0.5, r), pc.add(-r, h * 0.5, r),
                                rgba(brewRgb, 0.78), true);
                        }
                    }
                    case BrewGraph.OUT_RACK -> {
                        for (int k = 0; k < f.rackCount(); k++) {
                            double ox = (k - (f.rackCount() - 1) * 0.5) * 0.22;
                            double sway = Math.sin(now * 0.09 + k * 1.4) * 0.055;
                            Vec3 top = new Vec3(op.getX() + 0.5 + ox, op.getY() + 0.12, op.getZ() + 0.5);
                            Vec3 bot = top.add(sway, -0.46, sway * 0.4);
                            int herbCol = lerpRgb(0x46A844, brewRgb, sv.smoothFill * 0.85f);
                            tube(trFaces, top, bot, 0.055, 0.075, 5, rgba(herbCol, 0.94), false);
                        }
                    }
                    case BrewGraph.OUT_PRESS -> {
                        double ramY = op.getY() + 1.55 - sv.pressSlam * 0.48 - f.pressHits() * 0.06;
                        Vec3 ramTop = new Vec3(op.getX() + 0.5, ramY + 0.35, op.getZ() + 0.5);
                        Vec3 ramBot = new Vec3(op.getX() + 0.5, ramY, op.getZ() + 0.5);
                        tube(trFaces, ramBot, ramTop, 0.22, 0.19, 8, rgba(0x4D5057, 0.94), false);
                        if (sv.smoothFill > 0.05f) {
                            disc(emFaces, new Vec3(op.getX() + 0.5, op.getY() + 1.02, op.getZ() + 0.5), xAxis, zAxis, 0.0, 0.16, 8, 0, rgba(brewRgb, 0.90), true);
                        }
                        if (sv.pressSlam > 0.25f) {
                            disc(emFaces, new Vec3(op.getX() + 0.5, op.getY() + 1.03, op.getZ() + 0.5), xAxis, zAxis, 0.15, 0.55 * (1.2 - sv.pressSlam), 12, now * 0.2, rgba(0xFFD66B, sv.pressSlam * 0.72), true);
                        }
                    }
                }
            }
        }

        // 2. Volumetric Room Steam Sheets (descending from ceilingY!) + Soot/Condensation Wall Decals!
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            var rf = rv.frame;
            double dens = rv.smoothDensity;
            if (dens > 0.05f) {
                int layers = dens > 0.65f ? 5 : (dens > 0.35f ? 4 : 2);
                double spanH = Math.max(1.2, rf.ceilingY() - rf.minY());
                double dropH = spanH * (0.28 + dens * 0.65);
                int steamCol = lerpRgb(0xE4E8E0, rf.mixTint(), 0.30f);
                for (int i = 0; i < layers; i++) {
                    double frac = (i + 0.35) / layers;
                    double y = rf.ceilingY() - 0.18 - dropH * frac + Math.sin(now * 0.035 + i * 1.7 + rf.roomId()) * 0.12;
                    double driftX = Math.sin(now * 0.02 + i) * 0.3;
                    double driftZ = Math.cos(now * 0.018 + i) * 0.3;
                    double alpha = Math.min(0.24, dens * 0.19 * (1.15 - frac * 0.4));
                    Vec3 p0 = new Vec3(rf.minX() + driftX, y, rf.minZ() + driftZ);
                    Vec3 p1 = new Vec3(rf.maxX() + 1 + driftX, y, rf.minZ() + driftZ);
                    Vec3 p2 = new Vec3(rf.maxX() + 1 + driftX, y, rf.maxZ() + 1 + driftZ);
                    Vec3 p3 = new Vec3(rf.minX() + driftX, y, rf.maxZ() + 1 + driftZ);
                    quad(trFaces, p0, p1, p2, p3, rgba(steamCol, alpha), false);
                }
            }
            // Condensation / soot stains flush against solid walls & ceilings!
            for (int i = 0; i < rf.residues().size(); i++) {
                BlockPos rp = rf.residues().get(i);
                Direction face = Direction.from3DDataValue(i < rf.residueFaces().size() ? rf.residueFaces().get(i) : 0);
                Vec3 center = new Vec3(rp.getX() + 0.5, rp.getY() + 0.5, rp.getZ() + 0.5)
                    .add(face.getStepX() * 0.512, face.getStepY() * 0.512, face.getStepZ() * 0.512);
                Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
                Vec3 ref = Math.abs(n.y) > 0.9 ? xAxis : yAxis;
                Vec3 u = n.cross(ref).normalize().scale(0.32 + (i % 3) * 0.06);
                Vec3 v = n.cross(u).normalize().scale(0.32 + ((i + 1) % 3) * 0.05);
                int sootRgb = lerpRgb(0x6E5B3A, rf.mixTint(), 0.22f);
                quad(trFaces, center.subtract(u).subtract(v), center.add(u).subtract(v),
                    center.add(u).add(v), center.subtract(u).add(v), rgba(sootRgb, 0.42), false);
            }
        }

        // 3. Shockwave expansion rings on boiler rupture / 5-TNT moonshine detonation!
        for (BrewSteamState.Burst b : BrewSteamState.BURSTS) {
            if (b.kind() != BrewWire.EV_DETONATE && b.kind() != BrewWire.EV_RUPTURE) continue;
            double age = (now - b.bornTick()) / (b.kind() == BrewWire.EV_DETONATE ? 26.0 : 16.0);
            if (age < 0 || age > 1.0) continue;
            double maxR = b.kind() == BrewWire.EV_DETONATE ? 10.5 : 5.2;
            double r = 0.6 + age * maxR;
            double a = (1.0 - age) * 0.85;
            Vec3 c = new Vec3(b.pos().getX() + 0.5, b.pos().getY() + 0.55, b.pos().getZ() + 0.5);
            disc(emFaces, c, xAxis, zAxis, Math.max(0, r - 0.55), r, 18, age * 0.8, rgba(b.kind() == BrewWire.EV_DETONATE ? 0xFF7B29 : 0xFFE3A8, a), true);
        }

        if (!trFaces.isEmpty()) {
            out.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucent(WHITE), (pose, buf) -> {
                for (Face x : trFaces) emitFace(pose, buf, eye, x, 0x00F000D0);
            });
        }
        if (!emFaces.isEmpty()) {
            out.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(WHITE), (pose, buf) -> {
                for (Face x : emFaces) emitFace(pose, buf, eye, x, 0x00F000F0);
            });
        }
    }

    private static void emitFace(PoseStack.Pose m, VertexConsumer b, Vec3 eye, Face x, int light) {
        Vec3 n = x.b.subtract(x.a).cross(x.c.subtract(x.a)).normalize();
        if (n.lengthSqr() < 0.01) n = new Vec3(0, 1, 0);
        vert(m, b, eye, x.a, n, x.tint, 0, 1, light);
        vert(m, b, eye, x.b, n, x.tint, 1, 1, light);
        vert(m, b, eye, x.c, n, x.tint, 1, 0, light);
        vert(m, b, eye, x.d, n, x.tint, 0, 0, light);
    }

    private static void vert(PoseStack.Pose m, VertexConsumer b, Vec3 eye, Vec3 p, Vec3 n, int c, float u, float v, int light) {
        b.addVertex(m, (float) (p.x - eye.x), (float) (p.y - eye.y), (float) (p.z - eye.z))
            .setColor(c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(m, (float) n.x, (float) n.y, (float) n.z);
    }

    private static int lerpRgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return (Math.round(ar + (br - ar) * t) << 16)
            | (Math.round(ag + (bg - ag) * t) << 8)
            | Math.round(ab + (bb - ab) * t);
    }
}
