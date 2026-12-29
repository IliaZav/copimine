package me.copimine.client;

import java.util.Set;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * R88 Phase-IV Monumental Spell Visuals Overhaul:
 * Replaces weak pale dots and thin beams with dramatic abyssal-sovereign VFX across the 58-radius outer arena:
 * - Colossal Void-Star Seal Beam (event-horizon core + obsidian sheath + 4 gravitational rings + void lightning + cataclysmic impact)
 * - Erupting Obsidian Spire Crowns for root rises, tentacle openings, and lash warnings
 * - Blazing High-Contrast Abyssal Rune Grids + Corner Pillars for eruption boxes & fissure warnings
 * - Monumental Phase IV Void-Blade Melee Cleaves & 58-radius Abyssal Slams
 */
public final class PhaseFourFx {
    private static final RiftSpellGeometry.Material CURRENT = RiftSpellGeometry.Material.CURRENT;
    private static final RiftSpellGeometry.Material STONE = RiftSpellGeometry.Material.STONE;
    private static final RiftSpellGeometry.Material CRYSTAL = RiftSpellGeometry.Material.CRYSTAL;
    private static final double TAU = Math.PI * 2.0;

    private static final Set<String> LABELS = Set.of(
        "guardian_root_rise",
        "guardian_root_opening",
        "guardian_root_lash_warning",
        "guardian_eruption_box",
        "guardian_eruption",
        "guardian_fissure_warn",
        "guardian_scatter_warn",
        "guardian_scatter_live",
        "guardian_grab_warn",
        "guardian_seal_throw",
        "guardian_cross_warn",
        "guardian_cross_strike",
        "guardian_implosion_warn",
        "guardian_implosion_strike",
        "guardian_hit",
        "slam"
    );

    private PhaseFourFx() {}

    private static boolean phaseFourActive() {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null || m.player == null) return false;
        for (var e : m.level.entitiesForRendering()) {
            if (e instanceof RiftMobs.Guardian g && g.phase() == 3 && g.isAlive()) {
                return true;
            }
        }
        return false;
    }

    private static Vec3 radial(Vec3 c, double angle, double radius, double height) {
        return c.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    private static void basis(Vec3 unit, Vec3[] out) {
        Vec3 ref = Math.abs(unit.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = unit.cross(ref).normalize();
        Vec3 up = right.cross(unit).normalize();
        out[0] = right;
        out[1] = up;
    }

    public static boolean emit(Protocol.Fx fx, double age, Vec3 camera, int quality, RiftSpellGeometry.Sink sink) {
        String label = fx.label();
        if (label == null || !LABELS.contains(label) || fx.ticks() <= 0 || !Double.isFinite(age) || age < 0 || age > fx.ticks()) {
            return false;
        }
        if (!phaseFourActive()) return false;
        double t = Math.clamp(age / fx.ticks(), 0.0, 1.0);
        Vec3 c = new Vec3(fx.x(), fx.y(), fx.z()).subtract(camera);
        if (!Double.isFinite(c.x) || !Double.isFinite(c.y) || !Double.isFinite(c.z)) return false;

        return switch (label) {
            case "guardian_root_rise", "guardian_root_opening" -> {
                rootEmergence(fx, c, age, t, label.equals("guardian_root_opening"), sink);
                yield true;
            }
            case "guardian_root_lash_warning", "guardian_grab_warn" -> {
                if (fx.kind() == Protocol.Fx.BEAM) lashWarning(fx, c, camera, age, t, sink);
                else eruptionZone(fx, c, age, t * 0.72, false, sink);
                yield true;
            }
            case "guardian_eruption_box", "guardian_fissure_warn" -> {
                eruptionZone(fx, c, age, t, label.equals("guardian_eruption_box"), sink);
                yield true;
            }
            case "guardian_eruption", "guardian_scatter_live", "guardian_seal_throw",
                 "guardian_cross_strike", "guardian_implosion_strike", "slam" -> {
                abyssalShockwave(fx, c, age, t, sink);
                yield true;
            }
            case "guardian_scatter_warn", "guardian_cross_warn", "guardian_implosion_warn" -> {
                eruptionZone(fx, c, age, t * 0.68, false, sink);
                yield true;
            }
            case "guardian_hit" -> {
                voidSlash(fx, c, t, sink);
                yield true;
            }
            default -> false;
        };
    }

    /** Colossal Phase IV Void-Star Beam: blinding event-horizon lance + dark obsidian vortex rings + 4 void lightning arcs. */
    private static void sealBeamLive(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, int quality, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.BEAM) return;
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 140.0) return;
        Vec3 unit = line.scale(1.0 / length);
        Vec3[] uv = new Vec3[2];
        basis(unit, uv);
        Vec3 right = uv[0], up = uv[1];

        double env = Math.sin(Math.min(1.0, t * 7.0) * Math.PI * 0.5)
            * Math.sin(Math.min(1.0, (1.0 - t) * 4.5) * Math.PI * 0.5);
        double pulse = 0.90 + 0.16 * Math.sin(age * 0.72);
        double scale = Math.max(0.22, env) * pulse;

        int segs = Math.clamp((int) Math.ceil(length / 2.2), 6, quality > 0 ? 32 : 16);
        Vec3 prev = start;
        for (int i = 1; i <= segs; i++) {
            double u0 = (double) (i - 1) / segs;
            double u1 = (double) i / segs;
            Vec3 cur = start.add(line.scale(u1));
            double fl0 = 1.0 + 0.18 * Math.sin(u0 * 12.0 - age * 0.6);
            double fl1 = 1.0 + 0.18 * Math.sin(u1 * 12.0 - age * 0.6);
            // Blinding white-gold center filament
            RiftSpellGeometry.tube(s, prev, cur, 0.28 * scale * fl0, 0.28 * scale * fl1, 6, CRYSTAL,
                RiftSpellGeometry.tint(0xfff4e8, 0.98 * env), false);
            // Intense magenta-amethyst plasma shaft
            RiftSpellGeometry.tube(s, prev, cur, 0.62 * scale * fl0, 0.62 * scale * fl1, 8, CURRENT,
                RiftSpellGeometry.tint(0xe058ff, 0.78 * env), false);
            // Dark event-horizon void sheath
            RiftSpellGeometry.tube(s, prev, cur, 1.02 * scale * fl0, 1.02 * scale * fl1, 8, STONE,
                RiftSpellGeometry.tint(0x1a0830, 0.34 * env), false);
            prev = cur;
        }

        // 6 jagged abyssal lightning strands coiling down the entire beam
        int bolts = quality > 0 ? 6 : 3;
        int bSegs = Math.clamp((int) Math.ceil(length / 1.8), 8, 26);
        for (int b = 0; b < bolts; b++) {
            double ang0 = TAU * b / bolts + age * (b % 2 == 0 ? 0.24 : -0.20);
            int rgb = switch (b % 4) {
                case 0 -> 0xffffff;
                case 1 -> 0xffcf78;
                case 2 -> 0x7ef0ff;
                default -> 0xf078ff;
            };
            Vec3 p0 = start;
            for (int k = 1; k <= bSegs; k++) {
                double u = (double) k / bSegs;
                double tw = ang0 + u * 7.2 + Math.sin(k * 2.9 + age * 0.8 + b * 3.7) * 0.65;
                double rad = (1.05 + 0.78 * Math.sin(u * Math.PI)) * scale;
                Vec3 p1 = start.add(line.scale(u)).add(right.scale(Math.cos(tw) * rad)).add(up.scale(Math.sin(tw) * rad));
                RiftSpellGeometry.tube(s, p0, p1, 0.085 * env, 0.06 * env, 3, CRYSTAL,
                    RiftSpellGeometry.tint(rgb, 0.92 * env), false);
                p0 = p1;
            }
        }

        // 7 giant gravitational compression rings surging from caster to target
        for (int r = 0; r < 7; r++) {
            double u = ((age * 0.050) + r / 7.0) % 1.0;
            Vec3 rc = start.add(line.scale(u));
            double rr = (1.30 + 1.15 * Math.sin(u * Math.PI)) * scale;
            double ra = Math.sin(u * Math.PI) * 0.86 * env;
            if (ra < 0.06) continue;
            for (int i = 0; i < 16; i++) {
                double a0 = TAU * i / 16.0 + age * 0.14;
                double a1 = TAU * (i + 1) / 16.0 + age * 0.14;
                Vec3 q0 = rc.add(right.scale(Math.cos(a0) * rr)).add(up.scale(Math.sin(a0) * rr));
                Vec3 q1 = rc.add(right.scale(Math.cos(a1) * rr)).add(up.scale(Math.sin(a1) * rr));
                RiftSpellGeometry.tube(s, q0, q1, 0.085, 0.085, 3, CRYSTAL,
                    RiftSpellGeometry.tint(r % 2 == 0 ? 0xffdd94 : 0xd67aff, ra), false);
            }
        }

        // Massive impact crater burst at beam endpoint
        abyssalShockwave(new Protocol.Fx(Protocol.Fx.RING, f.a(), f.b(), f.c(), 7.5, 0, 0, f.ticks(), f.color(), "slam"), end, age, t, s);
    }

    /** High-drama warning sightline + collapsing event-horizon iris before Phase IV beam fires. */
    private static void sealBeamWarn(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.BEAM) return;
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 140.0) return;
        Vec3 unit = line.scale(1.0 / length);
        Vec3[] uv = new Vec3[2];
        basis(unit, uv);
        double power = t * t * (3.0 - 2.0 * t);

        RiftSpellGeometry.tube(s, start, end, 0.04 + 0.09 * power, 0.03 + 0.06 * power, 5, CRYSTAL,
            RiftSpellGeometry.tint(0xffe09c, 0.35 + 0.60 * power), false);
        RiftSpellGeometry.tube(s, start, end, 0.14 + 0.18 * power, 0.10 + 0.12 * power, 5, CURRENT,
            RiftSpellGeometry.tint(0xc448ff, 0.22 + 0.38 * power), false);

        // Collapsing void iris rings at caster origin
        for (int ring = 0; ring < 3; ring++) {
            double rad = (2.6 - 1.55 * power) * (1.0 - ring * 0.22);
            Vec3 ctr = start.add(unit.scale(0.4 + ring * 0.75));
            double sp = age * (ring % 2 == 0 ? 0.14 : -0.19);
            for (int i = 0; i < 16; i++) {
                double a0 = TAU * i / 16.0 + sp, a1 = TAU * (i + 1) / 16.0 + sp;
                Vec3 p0 = ctr.add(uv[0].scale(Math.cos(a0) * rad)).add(uv[1].scale(Math.sin(a0) * rad));
                Vec3 p1 = ctr.add(uv[0].scale(Math.cos(a1) * rad)).add(uv[1].scale(Math.sin(a1) * rad));
                RiftSpellGeometry.tube(s, p0, p1, 0.065, 0.065, 3, CRYSTAL,
                    RiftSpellGeometry.tint(ring == 1 ? 0xffd27a : 0xd67aff, 0.50 + 0.45 * power), false);
            }
        }
    }

    /** Erupting obsidian spire crown + swirling abyssal energy funnel (replaces weak violet dots!). */
    private static void rootEmergence(Protocol.Fx f, Vec3 c, double age, double t, boolean opening, RiftSpellGeometry.Sink s) {
        double rBase = Math.clamp(Double.isFinite(f.a()) && f.a() > 0.4 ? f.a() : 2.2, 1.4, 9.0);
        double rise = opening ? Math.sin(t * Math.PI) : Math.pow(t, 0.65);
        double fade = opening ? Math.sin(t * Math.PI) : Math.min(1.0, (1.0 - t) * 2.5 + 0.25);

        // Rotating fractured rune ring on the arena floor
        int ringSegs = 20;
        for (int i = 0; i < ringSegs; i++) {
            double a0 = TAU * i / ringSegs + age * 0.09;
            double a1 = TAU * (i + 1) / ringSegs + age * 0.09;
            RiftSpellGeometry.tube(s, radial(c, a0, rBase, 0.10), radial(c, a1, rBase, 0.10),
                0.08 * fade, 0.08 * fade, 4, CRYSTAL,
                RiftSpellGeometry.tint(i % 2 == 0 ? 0xf2a6ff : 0xffd682, 0.85 * fade), false);
        }

        // 8 sharp jagged obsidian spikes erupting outward & upward around the emergence crater
        int spikes = 8;
        for (int i = 0; i < spikes; i++) {
            double ang = TAU * i / spikes + 0.25;
            double h = (2.6 + 2.4 * rise) * (0.75 + 0.25 * Math.sin(i * 2.7));
            Vec3 b0 = radial(c, ang - 0.16, rBase * 0.72, 0.04);
            Vec3 b1 = radial(c, ang + 0.16, rBase * 0.72, 0.04);
            Vec3 tip = radial(c, ang, rBase * 1.18, h);
            s.face(b0, b1, tip, tip, STONE, RiftSpellGeometry.tint(0x1f0c33, 0.95 * fade));
            RiftSpellGeometry.tube(s, radial(c, ang, rBase * 0.65, 0.06), tip, 0.09 * fade, 0.015, 3,
                CRYSTAL, RiftSpellGeometry.tint(i % 2 == 0 ? 0xe074ff : 0xffd282, 0.88 * fade), false);
        }

        // Swirling central void pillar vortex
        for (int k = 0; k < 3; k++) {
            Vec3 pPrev = radial(c, age * 0.22 + k * (TAU / 3.0), rBase * 0.45, 0.1);
            for (int j = 1; j <= 6; j++) {
                double u = j / 6.0;
                double ang = age * 0.22 + k * (TAU / 3.0) + u * 3.8;
                Vec3 pCur = radial(c, ang, rBase * (0.45 - 0.25 * u), u * (4.2 + 3.0 * rise));
                RiftSpellGeometry.tube(s, pPrev, pCur, 0.08 * (1.0 - u * 0.5) * fade, 0.05 * (1.0 - u * 0.5) * fade,
                    3, CRYSTAL, RiftSpellGeometry.tint(k == 0 ? 0xffffff : 0xc96eff, 0.82 * fade), false);
                pPrev = pCur;
            }
        }
    }

    /** Unmistakable high-contrast abyssal lash telegraph corridor across the arena. */
    private static void lashWarning(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.BEAM) return;
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.2 || length > 90.0) return;
        Vec3 side = new Vec3(-line.z, 0.0, line.x);
        double sl = side.length();
        if (sl < 1e-4) side = new Vec3(1, 0, 0);
        else side = side.scale(1.0 / sl);

        double power = t * t * (3.0 - 2.0 * t);
        double halfW = 1.35;
        int col = RiftSpellGeometry.tint(0xff62b8, 0.35 + 0.55 * power);
        int edgeCol = RiftSpellGeometry.tint(0xffe094, 0.55 + 0.42 * power);

        // Twin blazing corridor rails + chevrons surging toward target
        for (int sign : new int[]{-1, 1}) {
            Vec3 off = side.scale(sign * halfW);
            RiftSpellGeometry.tube(s, start.add(off).add(0, 0.12, 0), end.add(off).add(0, 0.12, 0),
                0.085, 0.085, 4, CRYSTAL, edgeCol, false);
        }
        int chevrons = Math.clamp((int) (length / 3.0), 3, 14);
        for (int i = 0; i < chevrons; i++) {
            double u = ((i / (double) chevrons) + (age * 0.035)) % 1.0;
            Vec3 mid = start.add(line.scale(u)).add(0, 0.15, 0);
            Vec3 back = start.add(line.scale(Math.max(0.0, u - 0.06))).add(0, 0.12, 0);
            RiftSpellGeometry.tube(s, back.add(side.scale(halfW * 0.85)), mid, 0.065, 0.04, 3, CRYSTAL, col, false);
            RiftSpellGeometry.tube(s, back.subtract(side.scale(halfW * 0.85)), mid, 0.065, 0.04, 3, CRYSTAL, col, false);
        }
    }

    /** Monumental blazing rune box / fissure telegraph + rising obsidian corner spires before eruption. */
    private static void eruptionZone(Protocol.Fx f, Vec3 c, double age, double t, boolean box, RiftSpellGeometry.Sink s) {
        double halfX = Math.clamp(Double.isFinite(f.a()) && f.a() > 0.4 ? f.a() : 2.6, 1.2, 16.0);
        double halfZ = Math.clamp(Double.isFinite(f.c()) && f.c() > 0.4 ? f.c() : halfX, 1.2, 16.0);
        double power = t * t * (3.0 - 2.0 * t);
        double wallH = 0.65 + 2.8 * power;
        int col = RiftSpellGeometry.tint(box ? 0xe058ff : 0xff78a8, 0.45 + 0.50 * power);
        int gold = RiftSpellGeometry.tint(0xffe094, 0.55 + 0.42 * power);

        Vec3[] corners = {
            c.add(-halfX, 0.12, -halfZ),
            c.add(halfX, 0.12, -halfZ),
            c.add(halfX, 0.12, halfZ),
            c.add(-halfX, 0.12, halfZ)
        };
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = corners[i], p1 = corners[(i + 1) % 4];
            RiftSpellGeometry.tube(s, p0, p1, 0.10, 0.10, 4, CRYSTAL, gold, false);
            // Translucent rising danger curtain
            s.face(p0, p1, p1.add(0, wallH * 0.65, 0), p0.add(0, wallH * 0.65, 0), CURRENT,
                RiftSpellGeometry.tint(0x9a2cff, 0.22 + 0.34 * power));
            // Corner obsidian-and-light obelisk pillar
            RiftSpellGeometry.tube(s, p0, p0.add(0, wallH * 1.45, 0), 0.16, 0.025, 4, STONE,
                RiftSpellGeometry.tint(0x220c38, 0.92), false);
            RiftSpellGeometry.tube(s, p0, p0.add(0, wallH * 1.65, 0), 0.07, 0.015, 3, CRYSTAL, col, false);
        }
        // Crosshair diagonals closing in at center
        RiftSpellGeometry.tube(s, corners[0], corners[2], 0.065, 0.065, 3, CRYSTAL, col, false);
        RiftSpellGeometry.tube(s, corners[1], corners[3], 0.065, 0.065, 3, CRYSTAL, col, false);
        // Cataclysmic skyward void-fire detonation column during peak eruption window (t >= 0.72)!
        if (t >= 0.72) {
            double erupt = Math.sin(Math.clamp((t - 0.72) / 0.28, 0.0, 1.0) * Math.PI);
            double pillarH = 11.5 * erupt + 2.5;
            double pr = Math.min(halfX, halfZ) * 0.62 * (0.45 + 0.55 * erupt);
            RiftSpellGeometry.tube(s, c.add(0, 0.1, 0), c.add(0, pillarH, 0), pr * 0.35, pr * 0.12, 6, CRYSTAL,
                RiftSpellGeometry.tint(0xfff0cc, 0.94 * erupt), false);
            RiftSpellGeometry.tube(s, c.add(0, 0.1, 0), c.add(0, pillarH * 0.88, 0), pr * 0.95, pr * 0.35, 8, CURRENT,
                RiftSpellGeometry.tint(box ? 0xd94cff : 0xff62a8, 0.64 * erupt), false);
        }
    }

    /** Colossal Phase IV void-blade melee cleave arc. */
    private static void voidSlash(Protocol.Fx f, Vec3 c, double t, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.ARC) return;
        double r = Math.clamp(f.a(), 1.2, 14.0) * 1.25;
        double angle = f.b();
        double half = Math.clamp(f.c(), 0.2, 2.4);
        if (!Double.isFinite(angle)) return;
        double sweep = Math.min(1.0, t * 1.8);
        double head = angle - half + 2.0 * half * Math.min(1.0, 0.25 + t * 1.25);
        double start = Math.max(angle - half, head - 2.0 * half);
        double finish = Math.min(angle + half, head);
        double fade = Math.pow(1.0 - t, 1.2);
        for (int i = 0; i < 18; i++) {
            double u0 = i / 18.0, u1 = (i + 1) / 18.0;
            double a0 = start + (finish - start) * u0;
            double a1 = start + (finish - start) * u1;
            double prof = Math.sin(Math.PI * 0.5 * (u0 + u1));
            double rad = r * (0.45 + 0.55 * sweep);
            double h = 2.4 + 0.95 * prof;
            double w = 0.45 + 0.95 * prof;
            s.face(radial(c, a0, Math.max(0.4, rad - w), h - 0.18), radial(c, a0, rad + 0.25, h + 0.22),
                radial(c, a1, rad + 0.25, h + 0.22), radial(c, a1, Math.max(0.4, rad - w), h - 0.18),
                STONE, RiftSpellGeometry.tint(0x210a38, fade * 0.78));
            RiftSpellGeometry.tube(s, radial(c, a0, rad + 0.24, h + 0.22), radial(c, a1, rad + 0.24, h + 0.22),
                0.11 * prof, 0.09 * prof, 4, CRYSTAL, RiftSpellGeometry.tint(0xffe4a8, fade * 0.96), false);
        }
    }

    /** Monumental abyssal impact shockwave + erupting obsidian shard crown. */
    private static void abyssalShockwave(Protocol.Fx f, Vec3 c, double age, double t, RiftSpellGeometry.Sink s) {
        double maxR = Math.clamp(Double.isFinite(f.a()) && f.a() > 0.5 ? f.a() : 8.5, 2.0, 48.0);
        double rad = maxR * (0.16 + 0.84 * Math.sqrt(t));
        double fade = Math.max(0.10, 1.0 - t * 0.80);
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = TAU * i / segs + age * 0.03;
            double a1 = TAU * (i + 1) / segs + age * 0.03;
            RiftSpellGeometry.tube(s, radial(c, a0, rad, 0.16), radial(c, a1, rad, 0.16),
                0.14 * fade, 0.14 * fade, 4, CRYSTAL, RiftSpellGeometry.tint(0xe88cff, 0.88 * fade), false);
            if (i % 3 == 0) {
                double lift = (0.85 + 2.2 * Math.sin(Math.PI * t)) * (0.65 + 0.35 * Math.sin(i * 3.1));
                Vec3 p = radial(c, a0, rad + 0.25, 0.08);
                Vec3 q = radial(c, a1, rad - 0.20, 0.08);
                Vec3 top = radial(c, 0.5 * (a0 + a1), rad + 0.15, lift);
                s.face(p, q, top, top, STONE, RiftSpellGeometry.tint(0x1f0a34, 0.94 * fade));
                RiftSpellGeometry.tube(s, radial(c, 0.5 * (a0 + a1), rad, 0.10), top, 0.07 * fade, 0.015, 3,
                    CRYSTAL, RiftSpellGeometry.tint(0xffdc8a, 0.82 * fade), false);
            }
        }
    }
}
