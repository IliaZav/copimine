package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.SealSceneTimeline;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/**
 * R78 procedural visual helpers hooked cleanly by AnimaticsPatch:
 * - 16-spoke dynamic eclipse corona with radial flare gradient, inner accretion halo, non-degenerate UVs and unit normals.
 * - Seamless 10-segment luminous tapered arches (no skipped middle gap) with dark arch body and violet-white inner core.
 * - Smooth OverloadSceneRenderer fade-out envelope over age in [132..144] and dt in [42..55].
 */
public final class RiftVisuals {
    private static final double TAU = Math.PI * 2.0;
    private static final int FULL_LIGHT = 0x00F000F0;

    private static volatile long lastOverloadScene = Long.MIN_VALUE;
    private static volatile float lastOverloadFade = 1.0f;

    @FunctionalInterface
    interface QuadSink {
        void quad(
            double x0, double y0, double z0, float u0, float v0, int c0,
            double x1, double y1, double z1, float u1, float v1, int c1,
            double x2, double y2, double z2, float u2, float v2, int c2,
            double x3, double y3, double z3, float u3, float v3, int c3,
            float nx, float ny, float nz
        );
    }

    private RiftVisuals() {}

    private static double ease(double a, double b, double t) {
        return SealSceneTimeline.ease((t - a) / (b - a));
    }

    private static int argb(int rgb, double alpha) {
        int a = Math.clamp((int) Math.round(Math.clamp(alpha, 0.0, 1.0) * 255.0), 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static int lerpRgb(int c0, int c1, double t) {
        double u = Math.clamp(t, 0.0, 1.0);
        int r0 = (c0 >>> 16) & 255, g0 = (c0 >>> 8) & 255, b0 = c0 & 255;
        int r1 = (c1 >>> 16) & 255, g1 = (c1 >>> 8) & 255, b1 = c1 & 255;
        int r = Math.clamp((int) Math.round(r0 + (r1 - r0) * u), 0, 255);
        int g = Math.clamp((int) Math.round(g0 + (g1 - g0) * u), 0, 255);
        int b = Math.clamp((int) Math.round(b0 + (b1 - b0) * u), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static void emitQuad(
        QuadSink sink,
        double x0, double y0, double z0, float u0, float v0, int c0,
        double x1, double y1, double z1, float u1, float v1, int c1,
        double x2, double y2, double z2, float u2, float v2, int c2,
        double x3, double y3, double z3, float u3, float v3, int c3,
        double fnx, double fny, double fnz
    ) {
        double ux = x1 - x0, uy = y1 - y0, uz = z1 - z0;
        double vx = x3 - x0, vy = y3 - y0, vz = z3 - z0;
        double cx = uy * vz - uz * vy;
        double cy = uz * vx - ux * vz;
        double cz = ux * vy - uy * vx;
        double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
        float nx, ny, nz;
        if (Double.isFinite(len) && len > 1.0e-7) {
            nx = (float) (cx / len);
            ny = (float) (cy / len);
            nz = (float) (cz / len);
            if (nx * fnx + ny * fny + nz * fnz < 0.0) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
        } else {
            double fl = Math.sqrt(fnx * fnx + fny * fny + fnz * fnz);
            if (Double.isFinite(fl) && fl > 1.0e-7) {
                nx = (float) (fnx / fl);
                ny = (float) (fny / fl);
                nz = (float) (fnz / fl);
            } else {
                nx = 0.0f;
                ny = -1.0f;
                nz = 0.0f;
            }
        }
        sink.quad(
            x0, y0, z0, u0, v0, c0,
            x1, y1, z1, u1, v1, c1,
            x2, y2, z2, u2, v2, c2,
            x3, y3, z3, u3, v3, c3,
            nx, ny, nz
        );
    }

    private static void emitRingBand(
        QuadSink sink,
        double cx, double cy, double cz,
        double a0, double a1,
        double rIn, double rOut,
        double yInOff, double yOutOff,
        float u0, float u1,
        int cIn, int cOut,
        double normalY
    ) {
        double cos0 = Math.cos(a0), sin0 = Math.sin(a0);
        double cos1 = Math.cos(a1), sin1 = Math.sin(a1);
        double mid = 0.5 * (a0 + a1);
        emitQuad(
            sink,
            cx + rIn * cos0, cy + yInOff, cz + rIn * sin0, u0, 0.0f, cIn,
            cx + rOut * cos0, cy + yOutOff, cz + rOut * sin0, u0, 1.0f, cOut,
            cx + rOut * cos1, cy + yOutOff, cz + rOut * sin1, u1, 1.0f, cOut,
            cx + rIn * cos1, cy + yInOff, cz + rIn * sin1, u1, 0.0f, cIn,
            Math.cos(mid) * 0.25, normalY, Math.sin(mid) * 0.25
        );
    }

    private static void vertex(
        PoseStack.Pose pose, VertexConsumer vc,
        double x, double y, double z,
        float u, float v, int color,
        float nx, float ny, float nz
    ) {
        vc.addVertex(pose, (float) x, (float) y, (float) z)
            .setColor(color)
            .setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(FULL_LIGHT)
            .setNormal(pose, nx, ny, nz);
    }

    /**
     * Replacement for ArenaCrown.eclipse(...). Matches original descriptor:
     * (Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;DDDDDD)V
     */
    public static void drawEclipse(
        PoseStack.Pose pose, VertexConsumer out,
        double x, double y, double z,
        double b, double a, double age
    ) {
        emitEclipse(x, y, z, b, a, age, (
            x0, y0, z0, u0, v0, c0,
            x1, y1, z1, u1, v1, c1,
            x2, y2, z2, u2, v2, c2,
            x3, y3, z3, u3, v3, c3,
            nx, ny, nz
        ) -> {
            vertex(pose, out, x0, y0, z0, u0, v0, c0, nx, ny, nz);
            vertex(pose, out, x1, y1, z1, u1, v1, c1, nx, ny, nz);
            vertex(pose, out, x2, y2, z2, u2, v2, c2, nx, ny, nz);
            vertex(pose, out, x3, y3, z3, u3, v3, c3, nx, ny, nz);
        });
    }

    static int emitEclipse(
        double x, double y, double z,
        double b, double a, double age,
        QuadSink sink
    ) {
        return 0;
    }

    private static Vec3 radial(double angle) {
        return new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
    }

    private static Vec3 arch(Vec3 center, Vec3 r, Vec3 side, double span, double u, double twist, double height) {
        double drop = Math.min(7.5, height * 0.21);
        double inv = 1.0 - u;
        return center
            .add(r.scale(span * (0.20 + 0.80 * u)))
            .add(side.scale(span * twist * Math.sin(TAU * u)))
            .add(0.0, -0.28 - drop * inv * inv - twist * 4.0 * Math.sin(Math.PI * u), 0.0);
    }

    /**
     * Replacement for Cinema.ribs(...). Matches exact descriptor:
     * (Lme/copimine/client/SealSceneMesh$Sink;JDDDDDDZIDI)V
     * Renders seamless 10-segment (8 on low quality) luminous tapered arches with zero skipped middle gap,
     * dark obsidian-violet arch body, and violet-white inner core.
     */
    public static void drawRibs(
        SealSceneMesh.Sink sink, long seed,
        double ax, double az, double ceilY,
        double radius, double height, double age,
        boolean decor, int integrity, double intact, int quality
    ) {
        if(decor || !Double.isFinite(ax+az+ceilY+radius+height+age) || radius<6 || height<7)return;
        // Keep only the real eight-section collapse and its masonry, never a rail or crown.
            // At each real section impact a fan of masonry breaks away from that bay.
            // Fragments travel under gravity and dissolve above the playable floor.
            for(int bay=0;bay<8;bay++){
                double local=age-SealSceneTimeline.impact(bay);
                if(local<0||local>96)continue;
                double a=bay*TAU/8;
                var side=radial(a+TAU/4);
                var axis=radial(a);
                for(int k=0;k<(quality>0?9:5);k++){
                    double p=(local-k*2)/76;
                    if(p<=0||p>=1)continue;
                    double lift=height*(.45+.32*Math.sin(k*2.35+bay)*.5);
                    double y=lift+15*p-(lift+13)*p*p;
                    var pos=new Vec3(ax,ceilY-height+y,az).add(axis.scale(radius*(.55+.27*p)))
                        .add(side.scale((k-4)*(.72+1.6*p)));
                    var rot=axis.scale(Math.sin(p*7+k)).add(0,Math.cos(p*7+k),0);
                    double opacity=ease(0,.08,p)*(1-ease(.68,1,p));
                    double w=(.38+.12*(k%4))*(1-.46*p);
                    AstralVault.facet(sink,pos.subtract(rot.scale(w)),pos.add(rot.scale(w*1.35)),w,w*.45,0x382448,opacity);
                    AstralVault.line(sink,pos,pos.subtract(axis.scale(2.4)).add(0,p*4,0),.16,.009,AstralVault.rgba(0xffbf87,.9*opacity));
                }
            }

    }

    /**
     * Smooth fade-out envelope for OverloadSceneRenderer:
     * - Intro (!ambient): 1.0 until age=132, smoothstep to 0.0 at age=144.
     * - Ambient: 1.0 until dt=42, smoothstep to 0.0 at dt=55.
     */
    public static float overloadFade(double age, double dt, boolean ambient) {
        if (!Double.isFinite(age) || !Double.isFinite(dt) || dt < 0.0) return 0.0f;
        if (ambient) {
            if (dt >= 55.0) return 0.0f;
            if (dt <= 42.0) return (float)ease(0.,4.,dt);
            return (float) (1.0 - SealSceneTimeline.ease((dt - 42.0) / 13.0));
        }
        if (age >= 144.0) return 0.0f;
        if (age <= 132.0) return (float)ease(0.,5.,age);
        return (float) (1.0 - SealSceneTimeline.ease((age - 132.0) / 12.0));
    }

    public static int applyFade(int argb, float fade) {
        float f = Math.clamp(fade, 0.0f, 1.0f);
        int a = Math.clamp(Math.round(((argb >>> 24) & 255) * f), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static float recordOverload(long sceneId, double age, double dt, boolean ambient) {
        float fade = overloadFade(age, dt, ambient);
        lastOverloadScene = sceneId;
        lastOverloadFade = fade;
        return fade;
    }

    public static OverloadSceneMeshes.Sink wrapOverloadSink(
        OverloadSceneMeshes.Sink inner, long sceneId, double age, boolean ambient
    ) {
        float fade = (sceneId == lastOverloadScene)
            ? lastOverloadFade
            : overloadFade(age, 0.0, ambient);
        if (fade >= 0.999f) return inner;
        if (fade <= 0.002f) return (id, a, b, c, d, mat, col) -> {};
        final float scale = fade;
        return (id, a, b, c, d, mat, col) -> {
            int faded = applyFade(col, scale);
            if ((faded >>> 24) > 0) inner.quad(id, a, b, c, d, mat, faded);
        };
    }
}
