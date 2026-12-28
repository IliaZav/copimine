package me.copimine.client;

import java.util.Set;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** R88 Phase-II spell visuals: incandescent magma blades, blistering chest releases, and solar-amber lance beams. */
public final class PhaseTwoFx {
    private static final RiftSpellGeometry.Material CURRENT = RiftSpellGeometry.Material.CURRENT;
    private static final RiftSpellGeometry.Material CRYSTAL = RiftSpellGeometry.Material.CRYSTAL;
    private static final RiftSpellGeometry.Material DUST = RiftSpellGeometry.Material.DUST;
    private static final Set<String> LABELS = Set.of(
        "guardian_hit", "guardian_beam_warn", "guardian_beam_live",
        "guardian_fan_ray", "guardian_shot_warn", "guardian_fan_release", "guardian_chest_release"
    );

    private static RiftMobs.Guardian guardian(Protocol.Fx fx) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null || m.player == null) return null;
        Vec3 at = new Vec3(fx.x(), fx.y(), fx.z());
        RiftMobs.Guardian selected = null;
        double best = 36.0 * 36.0;
        for (var e : m.level.entitiesForRendering()) {
            if (e instanceof RiftMobs.Guardian g && g.phase() == 1 && g.isAlive()) {
                double d = g.position().distanceToSqr(at);
                if (d < best) {
                    best = d;
                    selected = g;
                }
            }
        }
        return selected;
    }

    private static Vec3 radial(Vec3 c, double a, double r, double h) {
        return c.add(Math.cos(a) * r, h, Math.sin(a) * r);
    }

    public static boolean emit(Protocol.Fx fx, double age, Vec3 camera, int quality, RiftSpellGeometry.Sink sink) {
        String label = fx.label();
        if (label == null || !LABELS.contains(label) || fx.ticks() <= 0 || !Double.isFinite(age) || age < 0 || age > fx.ticks()) {
            return false;
        }
        RiftMobs.Guardian g = guardian(fx);
        if (g == null) return false;
        double t = Math.clamp(age / fx.ticks(), 0.0, 1.0);
        Vec3 c = new Vec3(fx.x(), fx.y(), fx.z()).subtract(camera);
        if (!Double.isFinite(c.x) || !Double.isFinite(c.y) || !Double.isFinite(c.z)) return false;

        if (label.equals("guardian_hit")) {
            if (fx.kind() != Protocol.Fx.ARC) return false;
            double r = Math.clamp(fVal(fx.a()), 0.5, 8.0);
            double angle = fx.b();
            double half = Math.clamp(fVal(fx.c()), 0.15, 2.1);
            if (!Double.isFinite(angle)) return false;
            double sweep = Math.min(1.0, t * 1.75);
            double span = half * (0.50 + 0.55 * sweep);
            double head = angle - half + 2.0 * half * Math.min(1.0, 0.25 + t * 1.2);
            double start = Math.max(angle - half, head - 2.0 * span);
            double finish = Math.min(angle + half, head);
            double fade = Math.pow(1.0 - t, 1.35);
            for (int i = 0; i < 16; i++) {
                double u0 = i / 16.0, u1 = (i + 1) / 16.0;
                double a = start + (finish - start) * u0;
                double b = start + (finish - start) * u1;
                double prof = Math.sin(Math.PI * 0.5 * (u0 + u1));
                double w = 0.12 + 0.28 * prof;
                double radius = r * (0.46 + 0.42 * sweep);
                double h = 1.48 + 0.40 * prof;
                sink.face(radial(c, a, radius - w, h), radial(c, a, radius + w, h + 0.09),
                    radial(c, b, radius + w, h + 0.09), radial(c, b, radius - w, h),
                    CURRENT, RiftSpellGeometry.tint(0xff6b26, fade * 0.62));
                RiftSpellGeometry.tube(sink, radial(c, a, radius + w * 0.9, h + 0.08),
                    radial(c, b, radius + w * 0.9, h + 0.08), 0.048 * prof, 0.04 * prof, 3,
                    CRYSTAL, RiftSpellGeometry.tint(0xfff1b0, fade * 0.92), false);
            }
            return true;
        }
        if (label.endsWith("_release")) {
            double yaw = Math.toRadians(g.getYRot() + 90.0);
            double fade = (1.0 - t) * (1.0 - t);
            int n = label.contains("chest") ? 14 : 10;
            for (int i = 0; i < n; i++) {
                double a = yaw + (i / (double) (n - 1) - 0.5) * (label.contains("chest") ? 1.15 : 1.65);
                double r = 0.22 + 2.2 * t * (0.65 + 0.35 * Math.sin(i * 3.1 + 1.0));
                Vec3 from = c.add(Math.cos(a) * 0.08, 0.04, Math.sin(a) * 0.08);
                Vec3 to = c.add(Math.cos(a) * r, (0.20 + 0.36 * Math.sin(i * 2.7)) * t, Math.sin(a) * r);
                RiftSpellGeometry.tube(sink, from, to, 0.055 + 0.075 * fade, 0.018, 4, CRYSTAL,
                    RiftSpellGeometry.tint(i % 3 == 0 ? 0xffe49c : 0xff5a1c, fade * 0.85), false);
            }
            return true;
        }
        if (fx.kind() != Protocol.Fx.BEAM) return false;
        Vec3 end = new Vec3(fx.a(), fx.b(), fx.c()).subtract(camera);
        Vec3 line = end.subtract(c);
        double length = line.length();
        if (!Double.isFinite(length) || length < 0.1 || length > 75.0) return false;
        Vec3 norm = line.scale(1.0 / length);
        boolean active = label.endsWith("_live");
        if (active) {
            double fade = 0.58 + 0.40 * Math.sin(Math.PI * t);
            RiftSpellGeometry.tube(sink, c, end, 0.13, 0.10, 6, CRYSTAL, RiftSpellGeometry.tint(0xfff7c8, fade), false);
            RiftSpellGeometry.tube(sink, c, end, 0.28, 0.22, 6, CURRENT, RiftSpellGeometry.tint(0xff5a1f, fade * 0.72), false);
            int n = Math.min(24, Math.max(6, (int) (length * 0.9)));
            for (int i = 0; i < n; i++) {
                double q = (i + t * 0.7) / n;
                if (q >= 1.0) continue;
                Vec3 p = c.add(norm.scale(length * q));
                Vec3 off = new Vec3(Math.sin(i * 2.2 + age * 0.4) * 0.24, 0.16 + Math.cos(i * 3.4) * 0.16, Math.cos(i * 2.2 + age * 0.4) * 0.24);
                RiftSpellGeometry.tube(sink, p, p.add(off), 0.032, 0.012, 4, DUST, RiftSpellGeometry.tint(0xffbe59, fade * 0.82), false);
            }
        } else {
            double power = t * t * (3.0 - 2.0 * t);
            RiftSpellGeometry.tube(sink, c, end, 0.035 + 0.03 * power, 0.02 + 0.02 * power, 4, CRYSTAL,
                RiftSpellGeometry.tint(0xffb45c, 0.26 + 0.48 * power), false);
        }
        return true;
    }

    private static double fVal(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }
}
