package me.copimine.client;

import java.util.Set;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * R88 Phase-I radical visual overhaul:
 * - Multi-layered focused energy lance beam (blinding plasma filament + violet-amethyst core + dark void mantle
 *   + 3 dynamic crackling lightning arcs + caster intake vortex rings + impact shockwave burst).
 * - Dramatic dual-layer crescent melee slash arcs with obsidian wake and trailing sparks.
 * - Sharp crystalline fan-ray spears and fractured obsidian slam shockwaves.
 */
public final class PhaseOneFx {
    private static final RiftSpellGeometry.Material CURRENT = RiftSpellGeometry.Material.CURRENT;
    private static final RiftSpellGeometry.Material STONE = RiftSpellGeometry.Material.STONE;
    private static final RiftSpellGeometry.Material CRYSTAL = RiftSpellGeometry.Material.CRYSTAL;
    private static final RiftSpellGeometry.Material DUST = RiftSpellGeometry.Material.DUST;
    private static final double TAU = Math.PI * 2.0;

    private static final Set<String> LABELS = Set.of(
        "guardian_hit",
        "guardian_slam_warn",
        "guardian_beam_warn",
        "guardian_beam_live",
        "guardian_fan_ray",
        "impact_guardian_beam",
        "slam"
    );

    private PhaseOneFx() {}

    private static boolean phaseOne(Protocol.Fx fx) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null || m.player == null) return false;
        Vec3 at = new Vec3(fx.x(), fx.y(), fx.z());
        for (var e : m.level.entitiesForRendering()) {
            if (e instanceof RiftMobs.Guardian g && g.phase() == 0 && g.isAlive()
                && g.position().distanceToSqr(at) < 42.0 * 42.0) {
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
        if (PhaseFourFx.emit(fx, age, camera, quality, sink)) {
            return true;
        }
        String label = fx.label();
        if (label == null || !LABELS.contains(label) || fx.ticks() <= 0 || !Double.isFinite(age) || age < 0 || age > fx.ticks()) {
            return false;
        }
        if (!phaseOne(fx)) {
            return false;
        }
        double t = Math.clamp(age / fx.ticks(), 0.0, 1.0);
        Vec3 c = new Vec3(fx.x(), fx.y(), fx.z()).subtract(camera);
        if (!Double.isFinite(c.x) || !Double.isFinite(c.y) || !Double.isFinite(c.z)) return false;

        return switch (label) {
            case "guardian_hit" -> {
                swing(fx, c, t, sink);
                yield true;
            }
            case "guardian_slam_warn" -> {
                charge(c, t, sink);
                yield true;
            }
            case "guardian_beam_warn" -> {
                beamCue(fx, c, camera, age, t, sink);
                yield true;
            }
            case "guardian_beam_live" -> {
                beamLive(fx, c, camera, age, t, quality, sink);
                yield true;
            }
            case "guardian_fan_ray" -> {
                fanRay(fx, c, camera, age, t, sink);
                yield true;
            }
            case "impact_guardian_beam" -> {
                beamImpact(c, age, t, sink);
                yield true;
            }
            case "slam" -> {
                slam(fx, c, t, sink);
                yield true;
            }
            default -> false;
        };
    }

    /** Crisp dual-layered crescent melee slash with dark obsidian wake, razor amethyst-white edge, and trailing sparks. */
    private static void swing(Protocol.Fx f, Vec3 c, double t, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.ARC) return;
        double r = Math.clamp(f.a(), 0.6, 8.0);
        double angle = f.b();
        double half = Math.clamp(f.c(), 0.15, 2.1);
        if (!Double.isFinite(angle) || !Double.isFinite(r) || !Double.isFinite(half)) return;

        double sweep = Math.min(1.0, t * 1.85);
        double ease = sweep * sweep * (3.0 - 2.0 * sweep);
        double span = half * (0.55 + 0.55 * ease);
        double head = angle - half + 2.0 * half * Math.min(1.0, 0.24 + t * 1.25);
        double start = Math.max(angle - half, head - 1.9 * span);
        double finish = Math.min(angle + half, head);
        double fade = Math.pow(1.0 - t, 1.25);
        int segs = 18;

        for (int i = 0; i < segs; i++) {
            double u0 = (double) i / segs;
            double u1 = (double) (i + 1) / segs;
            double a0 = start + (finish - start) * u0;
            double a1 = start + (finish - start) * u1;
            double mid = 0.5 * (u0 + u1);
            double profile = Math.sin(Math.PI * mid);
            double rad = r * (0.48 + 0.44 * ease);
            double h0 = 1.48 + 0.52 * Math.sin(Math.PI * u0) - 0.18 * t;
            double h1 = 1.48 + 0.52 * Math.sin(Math.PI * u1) - 0.18 * t;

            // Broad obsidian-violet wake ribbon
            double wakeW = 0.22 + 0.46 * profile;
            int wakeCol = RiftSpellGeometry.tint(0x3a1863, fade * (0.28 + 0.44 * mid));
            s.face(
                radial(c, a0, Math.max(0.2, rad - wakeW), h0 - 0.08),
                radial(c, a0, rad + 0.06, h0 + 0.06),
                radial(c, a1, rad + 0.06, h1 + 0.06),
                radial(c, a1, Math.max(0.2, rad - wakeW), h1 - 0.08),
                CURRENT, wakeCol
            );

            // Brilliant razor leading blade (amethyst -> white-gold at tip)
            double edgeW = 0.07 + 0.16 * profile;
            int edgeRgb = mid > 0.65 ? 0xfbf0ff : 0xc97eff;
            int edgeCol = RiftSpellGeometry.tint(edgeRgb, fade * (0.58 + 0.40 * mid));
            s.face(
                radial(c, a0, rad - edgeW * 0.4, h0 + 0.02),
                radial(c, a0, rad + edgeW, h0 + 0.12),
                radial(c, a1, rad + edgeW, h1 + 0.12),
                radial(c, a1, rad - edgeW * 0.4, h1 + 0.02),
                CRYSTAL, edgeCol
            );

            // Outer sharp plasma filament rim
            if (i >= 4) {
                Vec3 p0 = radial(c, a0, rad + edgeW * 1.05, h0 + 0.11);
                Vec3 p1 = radial(c, a1, rad + edgeW * 1.05, h1 + 0.11);
                RiftSpellGeometry.tube(s, p0, p1, 0.042 * profile, 0.036 * profile, 4, CRYSTAL,
                    RiftSpellGeometry.tint(0xfff5ff, fade * 0.92), false);
            }
        }
        // Trailing spark shards whipped outward from the slash tip
        for (int k = 0; k < 5; k++) {
            double ka = finish - k * 0.18;
            double kr = r * (0.82 + 0.28 * t) + k * 0.14;
            Vec3 p = radial(c, ka, kr, 1.55 + 0.25 * Math.sin(k * 2.1) - 0.2 * t);
            Vec3 q = radial(c, ka - 0.12, kr - 0.35, 1.48 + 0.18 * Math.cos(k * 1.7));
            RiftSpellGeometry.tube(s, p, q, 0.038 * fade, 0.008, 3, CRYSTAL,
                RiftSpellGeometry.tint(k % 2 == 0 ? 0xffebff : 0x9b72ff, fade * 0.85), false);
        }
    }

    /** Fractured ground energy convergence before slam. */
    private static void charge(Vec3 c, double t, RiftSpellGeometry.Sink s) {
        double power = t * t * (3.0 - 2.0 * t);
        int veinCol = RiftSpellGeometry.tint(0xb97dff, 0.18 + 0.62 * power);
        int rimCol = RiftSpellGeometry.tint(0xf7e0ff, 0.24 + 0.68 * power);
        // Contracting prism ring around boss feet
        double rRing = 4.4 * (1.0 - 0.65 * power) + 0.5;
        int ringSegs = 24;
        for (int i = 0; i < ringSegs; i++) {
            double a0 = TAU * i / ringSegs + t * 1.4;
            double a1 = TAU * (i + 1) / ringSegs + t * 1.4;
            RiftSpellGeometry.tube(s, radial(c, a0, rRing, 0.08), radial(c, a1, rRing, 0.08),
                0.04 + 0.04 * power, 0.04 + 0.04 * power, 3, CRYSTAL, rimCol, false);
        }
        // 12 jagged radial fracture lines
        for (int branch = 0; branch < 12; branch++) {
            double a = branch * TAU / 12.0 + Math.sin(branch * 7.9) * 0.16;
            double length = (2.4 + 2.2 * power) * (1.0 + 0.16 * Math.sin(branch * 3.2));
            Vec3 from = radial(c, a, 0.55, 0.045);
            for (int k = 1; k <= 5; k++) {
                double frac = k / 5.0;
                if (frac > power + 0.22) break;
                double b = a + Math.sin(branch * 4.73 + k * 5.2) * 0.13;
                Vec3 to = radial(c, b, 0.55 + length * frac, 0.045 + 0.012 * k);
                RiftSpellGeometry.tube(s, from, to, 0.042 * (1.15 - frac * 0.7), 0.024 * (1.15 - frac * 0.7),
                    3, CURRENT, veinCol, false);
                from = to;
            }
        }
    }

    /** Focusing prism charge & laser sightline before Phase I beam fires. */
    private static void beamCue(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, RiftSpellGeometry.Sink s) {
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 80.0) return;
        Vec3 unit = line.scale(1.0 / length);
        Vec3[] uv = new Vec3[2];
        basis(unit, uv);
        Vec3 right = uv[0], up = uv[1];
        double power = t * t * (3.0 - 2.0 * t);

        // Sleek converging laser sightline (inner crisp filament + pulsing outer guide)
        RiftSpellGeometry.tube(s, start, end, 0.026 + 0.045 * power, 0.016 + 0.025 * power, 4, CRYSTAL,
            RiftSpellGeometry.tint(0xfff0ff, 0.35 + 0.58 * power), false);
        RiftSpellGeometry.tube(s, start, end, 0.075 + 0.08 * power, 0.045 + 0.05 * power, 5, CURRENT,
            RiftSpellGeometry.tint(0xa864ff, 0.16 + 0.34 * power), false);

        // Two counter-rotating intake focus rings closing in on the caster muzzle
        for (int ring = 0; ring < 2; ring++) {
            double dist = (0.35 + ring * 0.65) * (1.25 - 0.55 * power);
            double rad = (1.15 - 0.62 * power) * (ring == 0 ? 1.0 : 0.72);
            Vec3 center = start.add(unit.scale(Math.min(dist, length * 0.35)));
            double spin = age * (ring == 0 ? 0.16 : -0.22);
            int segs = 16;
            for (int i = 0; i < segs; i++) {
                double a0 = TAU * i / segs + spin;
                double a1 = TAU * (i + 1) / segs + spin;
                Vec3 p0 = center.add(right.scale(Math.cos(a0) * rad)).add(up.scale(Math.sin(a0) * rad));
                Vec3 p1 = center.add(right.scale(Math.cos(a1) * rad)).add(up.scale(Math.sin(a1) * rad));
                RiftSpellGeometry.tube(s, p0, p1, 0.042 + 0.03 * power, 0.042 + 0.03 * power, 3, CRYSTAL,
                    RiftSpellGeometry.tint(ring == 0 ? 0xe5b8ff : 0x7ce8ff, 0.45 + 0.50 * power), false);
            }
        }

        // 6 converging intake energy needles pulling into the chest socket
        for (int k = 0; k < 6; k++) {
            double ang = TAU * k / 6.0 + age * 0.08;
            double rOuter = 1.85 * (1.0 - 0.55 * power) + 0.25;
            Vec3 outer = start.add(right.scale(Math.cos(ang) * rOuter)).add(up.scale(Math.sin(ang) * rOuter))
                .add(unit.scale(0.35));
            RiftSpellGeometry.tube(s, outer, start, 0.015, 0.055 * power + 0.02, 3, CRYSTAL,
                RiftSpellGeometry.tint(k % 2 == 0 ? 0xffffff : 0xc678ff, 0.35 + 0.55 * power), false);
        }
    }

    /**
     * RADICAL OVERHAUL OF PHASE I BEAM (replaces flat purple polygon tube + blocky spiral coil):
     * - Incandescent white-gold central lance + pulsing amethyst plasma body + translucent indigo void mantle
     * - 3 jagged crackling arc-lightning ribbons spiralling organically down the beam
     * - Spinning double prism muzzle aperture + energy shock-rings travelling down the beam
     * - Blazing impact burst at endpoint!
     */
    private static void beamLive(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, int quality, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.BEAM) return;
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 85.0) return;
        Vec3 unit = line.scale(1.0 / length);
        Vec3[] uv = new Vec3[2];
        basis(unit, uv);
        Vec3 right = uv[0], up = uv[1];

        double env = Math.sin(Math.min(1.0, t * 7.5) * Math.PI * 0.5)
            * Math.sin(Math.min(1.0, (1.0 - t) * 5.0) * Math.PI * 0.5);
        double pulse = 0.88 + 0.16 * Math.sin(age * 0.85) + 0.07 * Math.cos(age * 1.9);
        double scale = Math.max(0.18, env) * pulse;

        // Dark gaps between moving accelerator vanes preserve the target silhouette.
        for(int k=0;k<3;k++){
            double u=(age*.059+k/3.)%1;
            double r=(.49+.42*Math.sin(Math.PI*u))*scale;
            var hub=start.add(line.scale(u));
            for(int j=0;j<6;j++){
                double a=j*Math.PI/3+age*.104+k;
                var p=hub.add(right.scale(Math.cos(a)*r)).add(up.scale(Math.sin(a)*r));
                var q=hub.add(right.scale(Math.cos(a+.52)*r)).add(up.scale(Math.sin(a+.52)*r));
                RiftSpellGeometry.tube(s,p,q,.059,.022,4,CURRENT,RiftSpellGeometry.tint(0x9feaff,env*Math.sin(Math.PI*u)),false);
            }
        }
        // 1. Segmented multi-layer plasma lance (smooth undulating width, never a rigid straight cylinder)
        int segs = Math.clamp((int) Math.ceil(length / 1.8), 6, quality > 0 ? 28 : 16);
        Vec3 prevPt = start;
        for (int i = 1; i <= segs; i++) {
            double u0 = (double) (i - 1) / segs;
            double u1 = (double) i / segs;
            Vec3 curPt = start.add(line.scale(u1));
            double flare0 = 1.0 + 0.16 * Math.sin(u0 * 14.0 - age * 0.65) + (u0 < 0.12 ? (0.12 - u0) * 3.5 : 0.0);
            double flare1 = 1.0 + 0.16 * Math.sin(u1 * 14.0 - age * 0.65) + (u1 < 0.12 ? (0.12 - u1) * 3.5 : 0.0);

            // Inner blinding incandescent white-gold plasma filament
            RiftSpellGeometry.tube(s, prevPt, curPt,
                0.108 * scale * flare0, 0.108 * scale * flare1, 6, CRYSTAL,
                RiftSpellGeometry.tint(0xfff8f2, Math.min(1.0, 0.96 * env + 0.04)), false);
            // Mid electric violet-magenta plasma core
            RiftSpellGeometry.tube(s, prevPt, curPt,
                0.34 * scale * flare0, 0.34 * scale * flare1, 7, CURRENT,
                RiftSpellGeometry.tint(0xa878ff, 0.59 * env), false);
            // Outer dark-amethyst / indigo energy mantle
            RiftSpellGeometry.tube(s, prevPt, curPt,
                0.56 * scale * flare0, 0.56 * scale * flare1, 7, CURRENT,
                RiftSpellGeometry.tint(0x4f1c8f, 0.28 * env), false);
            prevPt = curPt;
        }

        // 2. Three jagged crackling lightning arcs dancing dynamically around the lance
        int bolts = quality > 0 ? 3 : 2;
        int boltSegs = Math.clamp((int) Math.ceil(length / 1.4), 8, 24);
        for (int b = 0; b < bolts; b++) {
            double baseAng = TAU * b / bolts + age * (b == 1 ? -0.24 : 0.19);
            int boltRgb = b == 0 ? 0xffffff : b == 1 ? 0x8ef0ff : 0xf0a6ff;
            Vec3 pPrev = start;
            for (int k = 1; k <= boltSegs; k++) {
                double u = (double) k / boltSegs;
                double twist = baseAng + u * 5.2 + Math.sin(k * 2.7 + age * 0.9 + b * 4.1) * 0.55;
                double rad = (0.48 + 0.36 * Math.sin(u * Math.PI)) * scale
                    * (0.78 + 0.42 * Math.abs(Math.sin(k * 3.9 - age * 1.1 + b)));
                Vec3 pCur = start.add(line.scale(u))
                    .add(right.scale(Math.cos(twist) * rad))
                    .add(up.scale(Math.sin(twist) * rad));
                RiftSpellGeometry.tube(s, pPrev, pCur,
                    0.048 * env, 0.036 * env, 3, CRYSTAL,
                    RiftSpellGeometry.tint(boltRgb, 0.86 * env), false);
                pPrev = pCur;
            }
        }

        // 3. Expanding shock-collar rings travelling rapidly from caster muzzle down the lance
        int rings = 4;
        for (int rIdx = 0; rIdx < rings; rIdx++) {
            double u = ((age * 0.055) + rIdx / (double) rings) % 1.0;
            Vec3 rc = start.add(line.scale(u));
            double rr = (0.58 + 0.45 * Math.sin(u * Math.PI)) * scale;
            double rAlpha = Math.sin(u * Math.PI) * 0.72 * env;
            if (rAlpha < 0.05) continue;
            int rSegs = 12;
            for (int i = 0; i < rSegs; i++) {
                double a0 = TAU * i / rSegs + age * 0.14;
                double a1 = TAU * (i + 1) / rSegs + age * 0.14;
                Vec3 q0 = rc.add(right.scale(Math.cos(a0) * rr)).add(up.scale(Math.sin(a0) * rr));
                Vec3 q1 = rc.add(right.scale(Math.cos(a1) * rr)).add(up.scale(Math.sin(a1) * rr));
                RiftSpellGeometry.tube(s, q0, q1, 0.045, 0.045, 3, CRYSTAL,
                    RiftSpellGeometry.tint(rIdx % 2 == 0 ? 0xf6dbff : 0x8be9ff, rAlpha), false);
            }
        }

        // 4. Caster muzzle prism aperture + fiery starburst at the boss's chest/hands
        Vec3 muzzle = start.add(unit.scale(0.32));
        for (int i = 0; i < 8; i++) {
            double ang = TAU * i / 8.0 + age * 0.21;
            Vec3 pOut = muzzle.add(right.scale(Math.cos(ang) * 1.15 * scale)).add(up.scale(Math.sin(ang) * 1.15 * scale))
                .add(unit.scale(0.28));
            RiftSpellGeometry.tube(s, muzzle, pOut, 0.08 * scale, 0.012, 3, CRYSTAL,
                RiftSpellGeometry.tint(i % 2 == 0 ? 0xfff4ff : 0xbc73ff, 0.85 * env), false);
        }

        // 5. Endpoint scorch burst & radiating impact flares
        beamImpact(end, age, t, s);
    }

    /** Impact burst where the Phase I beam strikes solid geometry or target. */
    private static void beamImpact(Vec3 at, double age, double t, RiftSpellGeometry.Sink s) {
        double env = Math.sin(Math.min(1.0, (1.0 - t) * 4.0) * Math.PI * 0.5);
        if (env < 0.05) return;
        double rad = 0.72 + 0.55 * (0.5 + 0.5 * Math.sin(age * 0.6));
        int segs = 14;
        for (int i = 0; i < segs; i++) {
            double a0 = TAU * i / segs + age * 0.12;
            double a1 = TAU * (i + 1) / segs + age * 0.12;
            RiftSpellGeometry.tube(s, radial(at, a0, rad, 0.08), radial(at, a1, rad, 0.08),
                0.065 * env, 0.065 * env, 3, CRYSTAL,
                RiftSpellGeometry.tint(0xf7dcff, 0.82 * env), false);
        }
        for (int k = 0; k < 6; k++) {
            double ang = TAU * k / 6.0 - age * 0.18;
            double len = 0.95 + 0.45 * Math.sin(age * 0.7 + k * 1.9);
            Vec3 tip = radial(at, ang, len, 0.35 + 0.45 * Math.abs(Math.cos(age * 0.4 + k)));
            RiftSpellGeometry.tube(s, at, tip, 0.065 * env, 0.012, 3, CRYSTAL,
                RiftSpellGeometry.tint(k % 2 == 0 ? 0xffffff : 0x9cecff, 0.85 * env), false);
        }
    }

    /** Razor crystalline fan-ray lances (replaces flat pink diamond fans). */
    private static void fanRay(Protocol.Fx f, Vec3 start, Vec3 camera, double age, double t, RiftSpellGeometry.Sink s) {
        if (f.kind() != Protocol.Fx.BEAM) return;
        Vec3 end = new Vec3(f.a(), f.b(), f.c()).subtract(camera);
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 70.0) return;
        double fade = Math.pow(1.0 - t, 0.85);
        RiftSpellGeometry.tube(s, start, end, 0.065 * fade, 0.025 * fade, 5, CRYSTAL,
            RiftSpellGeometry.tint(0xfff0ff, 0.92 * fade), false);
        RiftSpellGeometry.tube(s, start, end, 0.15 * fade, 0.06 * fade, 5, CURRENT,
            RiftSpellGeometry.tint(0xb66cff, 0.56 * fade), false);
        // Crystalline spear tip
        Vec3 tipStart = start.add(line.scale(Math.max(0.0, 1.0 - 1.4 / Math.max(1.5, length))));
        RiftSpellGeometry.tube(s, tipStart, end, 0.13 * fade, 0.008, 4, CRYSTAL,
            RiftSpellGeometry.tint(0x9ceeff, 0.88 * fade), false);
    }

    /** Monumental fractured obsidian & plasma slam shockwave. */
    private static void slam(Protocol.Fx f, Vec3 c, double t, RiftSpellGeometry.Sink s) {
        double radius = Math.clamp(f.a(), 0.2, 18.0) * (0.18 + 0.82 * Math.sqrt(t));
        if (radius < 0.1) return;
        int n = 48;
        double fade = Math.max(0.12, 1.0 - t * 0.78);
        double width = 0.18 + 0.24 * (1.0 - t);
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n;
            double b = (i + 1) * TAU / n;
            double h = 0.06 + 0.12 * (0.5 + 0.5 * Math.sin(i * 3.17));
            // Outer plasma ring
            s.face(
                radial(c, a, Math.max(0.0, radius - width), h),
                radial(c, a, radius + width, h + 0.06),
                radial(c, b, radius + width, h + 0.06),
                radial(c, b, Math.max(0.0, radius - width), h),
                CRYSTAL, RiftSpellGeometry.tint(0xd8a8ff, fade * 0.74)
            );
            // Jagged obsidian ground teeth erupting along the wave crest
            if (i % 2 == 0) {
                double lift = (0.35 + 0.68 * Math.sin(Math.PI * t)) * (0.65 + 0.35 * Math.sin(i * 4.1));
                Vec3 p = radial(c, a, radius + 0.14, 0.05);
                Vec3 q = radial(c, b, radius - 0.12, 0.05);
                Vec3 top = radial(c, 0.5 * (a + b), radius + 0.08, lift);
                s.face(p, q, top, top, STONE, RiftSpellGeometry.tint(0x2d1c3d, fade * 0.90));
                RiftSpellGeometry.tube(s, radial(c, 0.5 * (a + b), radius, 0.08), top, 0.045 * fade, 0.01, 3,
                    CRYSTAL, RiftSpellGeometry.tint(0xf2d0ff, fade * 0.72), false);
            }
        }
    }
}
