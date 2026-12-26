package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** World-space Verlet/XPBD chain solver with Bishop-frame parallel transport, traveling wave impulses,
 * velocity-reflecting terrain contact, and fixed node count N. */
final class ChainDynamics {
    static final int N = 20;
    final Vec3[] p = new Vec3[N + 1], old = new Vec3[N + 1];

    record Hit(Vec3 pos, Vec3 normal) {}
    interface Contact { Vec3 resolve(Vec3 prev, Vec3 next); }
    interface SurfaceContact { Hit resolve(Vec3 prev, Vec3 next); }

    private double length;
    private Vec3 lastTangent = new Vec3(0, 0, 1);
    private Vec3 lastNormal = new Vec3(1, 0, 0);
    private Vec3 lastA, lastB;

    // Traveling transverse wave impulses: shoulder->tip whip snap and tip->shoulder latch recoil.
    private double whipPos = -1, whipAmp = 0;
    private Vec3 whipDir = Vec3.ZERO;
    private double recoilPos = -1, recoilAmp = 0;
    private Vec3 recoilDir = Vec3.ZERO;

    static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    static Vec3 safeNorm(Vec3 v, Vec3 fallback) {
        if (!finite(v)) return fallback;
        double ls = v.lengthSqr();
        if (ls <= 1e-10 || !Double.isFinite(ls)) return fallback;
        return v.scale(1.0 / Math.sqrt(ls));
    }

    private static Vec3 perpUnit(Vec3 t) {
        Vec3 ref = Math.abs(t.y) > 0.9 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        return safeNorm(t.cross(ref), new Vec3(1, 0, 0));
    }

    void reset() {
        p[0] = null;
        length = 0;
        lastA = lastB = null;
        lastTangent = new Vec3(0, 0, 1);
        lastNormal = new Vec3(1, 0, 0);
        whipPos = recoilPos = -1;
        whipAmp = recoilAmp = 0;
        whipDir = recoilDir = Vec3.ZERO;
    }

    /** Trigger a traveling transverse wave pulse from shoulder toward tip (e.g. whip crack snap). */
    void whipImpulse(Vec3 dir, double strength) {
        if (!Double.isFinite(strength) || strength <= 1e-5) return;
        whipPos = 0.04;
        whipAmp = Math.min(0.45, strength);
        whipDir = safeNorm(dir, lastNormal);
    }

    /** Trigger a crisp traveling recoil wave from tip back toward shoulder (e.g. hook latch / wall rip). */
    void recoilImpulse(Vec3 dir, double strength) {
        if (!Double.isFinite(strength) || strength <= 1e-5) return;
        recoilPos = 0.96;
        recoilAmp = Math.min(0.50, strength);
        recoilDir = safeNorm(dir, lastNormal);
    }

    void solve(Vec3 a, Vec3 b, double sag, double wave, double clock, Contact terrain) {
        SurfaceContact wrapped = terrain == null ? null : (prev, next) -> {
            Vec3 r = terrain.resolve(prev, next);
            if (r == next || !finite(r)) return new Hit(finite(r) ? r : next, null);
            Vec3 n = safeNorm(r.subtract(next), new Vec3(0, 1, 0));
            return new Hit(r, n);
        };
        solveSurface(a, b, sag, wave, clock, wrapped);
    }

    void solveSurface(Vec3 a, Vec3 b, double sag, double wave, double clock, SurfaceContact terrain) {
        if (!finite(a) || !finite(b)) return;
        sag = Double.isFinite(sag) ? Math.max(0.0, sag) : 0.0;
        wave = Double.isFinite(wave) ? Math.max(0.0, wave) : 0.0;
        clock = Double.isFinite(clock) ? clock : 0.0;

        Vec3 ab = b.subtract(a);
        double chord = ab.length();
        double slack = Math.min(0.55 * chord, 2.8 * (sag * sag + wave * wave) / Math.max(0.15, chord));

        // Bishop frame / parallel transport so vertical swings never flip 90°.
        Vec3 tangent = chord > 1e-6 ? ab.scale(1.0 / chord) : lastTangent;
        Vec3 proj = lastNormal.subtract(tangent.scale(lastNormal.dot(tangent)));
        Vec3 ortho = proj.lengthSqr() > 1e-6 ? proj.normalize() : perpUnit(tangent);
        lastTangent = tangent;
        lastNormal = ortho;

        boolean badState = p[0] == null || !finite(p[0]) || !finite(p[N])
            || p[0].distanceToSqr(a) > 64.0 || p[N].distanceToSqr(b) > 144.0;
        if (!badState) {
            for (int j = 1; j < N; j++) {
                if (!finite(p[j]) || !finite(old[j])) {
                    badState = true;
                    break;
                }
            }
        }
        if (badState) {
            for (int j = 0; j <= N; j++) {
                double u = (double) j / N;
                Vec3 init = a.lerp(b, u).add(0, -Math.min(sag, chord * 0.32) * 4.0 * u * (1.0 - u), 0);
                p[j] = old[j] = init;
            }
            length = Math.max(1e-4, chord + slack);
            lastA = a;
            lastB = b;
        } else if (lastA != null && lastB != null) {
            // Subtle inertial kick along Bishop normal when the shoulder accelerates quickly.
            Vec3 da = a.subtract(lastA);
            double accel = da.dot(ortho);
            if (Math.abs(accel) > 0.28 && whipAmp < 0.08) {
                whipImpulse(ortho.scale(-Math.signum(accel)), Math.min(0.22, Math.abs(accel) * 0.22));
            }
            lastA = a;
            lastB = b;
        }

        Vec3 start = p[0], end = p[N];
        final int substeps = 3;
        for (int step = 1; step <= substeps; step++) {
            double alpha = step / (double) substeps;
            Vec3 left = start.lerp(a, alpha);
            Vec3 right = end.lerp(b, alpha);
            double distance = left.distanceTo(right);
            length = Math.clamp(length + (distance + slack - length) * 0.58, Math.max(1e-4, distance), Math.max(1e-4, distance + slack + 0.30));
            double rest = length / N;
            p[0] = left;
            p[N] = right;

            for (int j = 1; j < N; j++) {
                double u = (double) j / N;
                Vec3 velocity = p[j].subtract(old[j]).scale(0.968);
                double vs = velocity.lengthSqr();
                if (vs > 2.56) velocity = velocity.scale(1.6 / Math.sqrt(vs));
                old[j] = p[j];

                Vec3 force = ortho.scale(0.036 * wave * Math.sin(j * 0.38 - clock)).add(0, -0.078 / 9.0, 0);
                if (whipAmp > 0.002 && whipPos >= 0.0) {
                    double d = (u - whipPos) / 0.14;
                    force = force.add(whipDir.scale(whipAmp * Math.exp(-d * d)));
                }
                if (recoilAmp > 0.002 && recoilPos >= 0.0) {
                    double d = (u - recoilPos) / 0.13;
                    force = force.add(recoilDir.scale(recoilAmp * Math.exp(-d * d)));
                }
                p[j] = p[j].add(velocity).add(force);
            }

            // Advance traveling wave packets.
            if (whipAmp > 0.002) {
                whipPos += 0.105;
                whipAmp *= 0.945;
                if (whipPos > 1.25) {
                    whipPos = -1;
                    whipAmp = 0;
                }
            }
            if (recoilAmp > 0.002) {
                recoilPos -= 0.115;
                recoilAmp *= 0.935;
                if (recoilPos < -0.25) {
                    recoilPos = -1;
                    recoilAmp = 0;
                }
            }

            // Alternating Gauss-Seidel inextensibility constraints.
            for (int pass = 0; pass < 14; pass++) {
                for (int k = 0; k < N; k++) {
                    int j = (pass % 2 == 0) ? k : (N - 1 - k);
                    Vec3 d = p[j + 1].subtract(p[j]);
                    double len = d.length();
                    if (len < 1e-8 || !Double.isFinite(len)) continue;
                    double w = (j == 0 || j == N - 1) ? 1.0 : 0.5;
                    Vec3 diff = d.scale(((len - rest) / len) * w);
                    if (j > 0) p[j] = p[j].add(diff);
                    if (j + 1 < N) p[j + 1] = p[j + 1].subtract(diff);
                }
            }

            // Generous safety envelope only (never crushes active whips) + velocity-reflecting terrain contact.
            double safety = distance * 1.35 + Math.max(slack, 0.35);
            double safetySq = safety * safety;
            for (int j = 1; j < N; j++) {
                Vec3 ref = left.lerp(right, j / (double) N);
                if (!finite(p[j])) p[j] = old[j] = ref;
                Vec3 off = p[j].subtract(ref);
                double os = off.lengthSqr();
                if (os > safetySq && os > 1e-8) {
                    p[j] = ref.add(off.scale(safety / Math.sqrt(os)));
                }
                if (terrain != null) {
                    Hit hit = terrain.resolve(old[j], p[j]);
                    if (hit != null && finite(hit.pos()) && hit.normal() != null && finite(hit.normal())) {
                        Vec3 n = safeNorm(hit.normal(), new Vec3(0, 1, 0));
                        Vec3 vel = p[j].subtract(old[j]);
                        double vn = vel.dot(n);
                        if (vn < 0.0) {
                            Vec3 vNorm = n.scale(vn);
                            Vec3 vTang = vel.subtract(vNorm);
                            // Restitution 0.28 + tangential friction 0.62: iron chain thuds and slides cleanly.
                            Vec3 reflected = vTang.scale(0.62).subtract(vNorm.scale(0.28));
                            old[j] = hit.pos().subtract(reflected);
                        } else {
                            old[j] = hit.pos().subtract(vel.scale(0.78));
                        }
                        p[j] = hit.pos();
                    } else if (hit != null && finite(hit.pos())) {
                        p[j] = hit.pos();
                    }
                }
            }
        }
        p[0] = a;
        p[N] = b;
    }

    /** Fixed N+1 evenly arc-length-resampled nodes (no spawn/despawn popping). */
    List<Vec3> fixedLinks() {
        if (p[0] == null || !finite(p[0]) || !finite(p[N])) return List.of();
        double[] arc = new double[N + 1];
        for (int j = 1; j <= N; j++) {
            double seg = (finite(p[j]) && finite(p[j - 1])) ? p[j].distanceTo(p[j - 1]) : 0.0;
            arc[j] = arc[j - 1] + (Double.isFinite(seg) ? seg : 0.0);
        }
        if (arc[N] < 1e-6) return List.copyOf(Arrays.asList(p));
        Vec3[] out = new Vec3[N + 1];
        out[0] = p[0];
        for (int i = 1, j = 1; i < N; i++) {
            double d = arc[N] * i / N;
            while (j < N && arc[j] < d) j++;
            double span = Math.max(1e-8, arc[j] - arc[j - 1]);
            out[i] = p[j - 1].lerp(p[j], Math.clamp((d - arc[j - 1]) / span, 0.0, 1.0));
        }
        out[N] = p[N];
        return List.of(out);
    }

    List<Vec3> links(double spacing) {
        if (p[0] == null || !finite(p[0]) || !finite(p[N])) return List.of();
        double sp = Double.isFinite(spacing) && spacing > 0.05 ? spacing : 0.45;
        double[] arc = new double[N + 1];
        for (int j = 1; j <= N; j++) {
            double seg = (finite(p[j]) && finite(p[j - 1])) ? p[j].distanceTo(p[j - 1]) : 0.0;
            arc[j] = arc[j - 1] + (Double.isFinite(seg) ? seg : 0.0);
        }
        int count = Math.clamp((int) Math.ceil(arc[N] / sp), 2, 36);
        var out = new ArrayList<Vec3>(count + 1);
        out.add(p[0]);
        for (int i = 1, j = 1; i < count; i++) {
            double d = arc[N] * i / count;
            while (j < N && arc[j] < d) j++;
            double span = Math.max(1e-8, arc[j] - arc[j - 1]);
            out.add(p[j - 1].lerp(p[j], Math.clamp((d - arc[j - 1]) / span, 0.0, 1.0)));
        }
        out.add(p[N]);
        return List.copyOf(out);
    }

    static Vec3 at(List<Vec3> path, double u) {
        if (path == null || path.isEmpty()) return Vec3.ZERO;
        if (path.size() == 1) return path.getFirst();
        double uc = Double.isFinite(u) ? Math.clamp(u, 0.0, 1.0) : 0.0;
        double index = uc * (path.size() - 1);
        int i = Math.min(path.size() - 2, (int) index);
        return path.get(i).lerp(path.get(i + 1), index - i);
    }

    static boolean swept(List<Vec3> prev, List<Vec3> now, AABB box) {
        if (now == null || now.size() < 2 || box == null) return false;
        if (prev == null || prev.size() < 2) prev = now;
        int count = Math.max(prev.size(), now.size()) - 1;
        var a = prev.getFirst();
        var b = now.getFirst();
        if (!finite(a) || !finite(b)) return false;
        for (int i = 1; i <= count; i++) {
            double u = (double) i / count;
            var c = at(prev, u);
            var d = at(now, u);
            if (!finite(c) || !finite(d)) {
                a = c;
                b = d;
                continue;
            }
            double travel = Math.max(a.distanceTo(b), c.distanceTo(d));
            int steps = Math.clamp((int) Math.ceil(travel / 0.22), 1, 32);
            for (int s = 0; s <= steps; s++) {
                double t = (double) s / steps;
                var x = a.lerp(b, t);
                var y = c.lerp(d, t);
                if (box.contains(x) || box.contains(y) || box.clip(x, y).isPresent()) return true;
            }
            a = c;
            b = d;
        }
        return false;
    }
}
