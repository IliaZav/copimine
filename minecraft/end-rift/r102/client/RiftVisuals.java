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
        if (!Double.isFinite(x + y + z + b + a + age) || a <= 0.001) return 0;
        double u = Math.clamp((age - 38.0) / 110.0, 0.0, 1.0);
        if (u <= 0.0) return 0;
        double smooth = u * u * (3.0 - 2.0 * u);
        double rad = a * smooth;
        double cy = y + b - 2.8 + 0.38 * Math.sin(age * 0.029);
        double pulse = 0.88 + 0.12 * Math.sin(age * 0.075);
        int faces = 0;

        // 1. Smooth radial flare gradient (4 concentric bands from deep abyss core edge -> hot violet-white rim -> outer haze).
        int segs = 48;
        double spin = age * 0.004;
        for (int i = 0; i < segs; i++) {
            double a0 = TAU * i / segs + spin;
            double a1 = TAU * (i + 1) / segs + spin;
            float u0 = (float) i / segs;
            float u1 = (float) (i + 1) / segs;
            double wave = 0.012 * Math.sin(a0 * 6.0 - age * 0.045);

            double streamer = Math.pow(.5+.5*Math.cos(a0*12+age*.068+wave*26),4);
            emitRingBand(sink,x,cy+.21,z,a0,a1,rad*(.268+wave),
                rad*(.34+wave+.18*streamer),.02,-.88*streamer,u0,u1,
                argb(0x9DEAFF,smooth*(.28+.47*streamer)),argb(0x5E4DB8,0),-1.);
            faces++;
            // Outer abyssal indigo haze ring
            emitRingBand(sink, x, cy + 0.34, z, a0, a1,
                rad * (0.28 + wave), rad * (0.58 + wave * 1.4),
                0.0, -0.45, u0, u1,
                argb(0x7c2bc9, 0.56 * smooth), argb(0x1b0b3d, 0.0), -1.0);
            faces++;

            // Mid magenta-violet radiant band
            emitRingBand(sink, x, cy + 0.16, z, a0, a1,
                rad * (0.14 + wave * 0.4), rad * (0.31 + wave),
                -0.02, 0.18, u0, u1,
                argb(0xd088ff, 0.86 * smooth * pulse), argb(0x6924b5, 0.30 * smooth), -1.0);
            faces++;

            // Dark eclipse rim shadow bevel
            emitRingBand(sink, x, cy, z, a0, a1,
                rad * 0.088, rad * 0.168,
                0.0, 0.34, u0, u1,
                argb(0x120624, 0.94 * smooth), argb(0x3a146b, 0.72 * smooth), -1.0);
            faces++;

            // Hot white-gold/lavender inner flare lip
            int lipColor = lerpRgb(0xf7e4ff, 0x8be4ff, 0.5 + 0.5 * Math.sin(a0 * 3.0 + age * 0.06));
            emitRingBand(sink, x, cy - 0.035, z, a0, a1,
                rad * 0.078, rad * 0.118,
                -0.04, 0.07, u0, u1,
                argb(0xfff4ff, 0.96 * smooth * pulse), argb(lipColor, 0.34 * smooth), -1.0);
            faces++;
        }

        // 2. Inner accretion halo (counter-rotating warped twin arcs).
        int haloSegs = 40;
        double hSpin = -age * 0.011;
        for (int i = 0; i < haloSegs; i++) {
            double a0 = TAU * i / haloSegs + hSpin;
            double a1 = TAU * (i + 1) / haloSegs + hSpin;
            double w0 = 0.018 * Math.sin(a0 * 5.0 + age * 0.08);
            double w1 = 0.018 * Math.sin(a1 * 5.0 + age * 0.08);
            double r0 = rad * (0.205 + w0);
            double r1 = rad * (0.205 + w1);
            double r0b = rad * (0.242 + w0 * 1.2);
            double r1b = rad * (0.242 + w1 * 1.2);
            double shimmer = 0.5 + 0.5 * Math.sin(a0 * 4.0 - age * 0.09);
            int innerCol = argb(lerpRgb(0xb37eff, 0x62deff, shimmer), (0.48 + 0.32 * shimmer) * smooth);
            int outerCol = argb(0x7034d4, 0.08 * smooth);
            emitQuad(
                sink,
                x + r0 * Math.cos(a0), cy + 0.28 + 0.09 * Math.sin(a0 * 3.0), z + r0 * Math.sin(a0), 0.0f, 0.0f, innerCol,
                x + r0b * Math.cos(a0), cy + 0.14, z + r0b * Math.sin(a0), 0.0f, 1.0f, outerCol,
                x + r1b * Math.cos(a1), cy + 0.14, z + r1b * Math.sin(a1), 1.0f, 1.0f, outerCol,
                x + r1 * Math.cos(a1), cy + 0.28 + 0.09 * Math.sin(a1 * 3.0), z + r1 * Math.sin(a1), 1.0f, 0.0f, innerCol,
                0.0, -1.0, 0.0
            );
            faces++;
        }

        // 3. 16-spoke dynamic corona (alternating primary long flares + secondary cyan-violet spikes).
        int spokes = 16;
        double cSpin = age * 0.006;
        for (int s = 0; s < spokes; s++) {
            boolean primary = (s & 1) == 0;
            double ang = TAU * s / spokes + cSpin * (primary ? 1.0 : -0.7);
            double sway = 0.032 * Math.sin(age * 0.045 + s * 1.7);
            double th = ang + sway;
            double flare = 0.80 + 0.26 * Math.sin(age * 0.068 + s * 2.13);
            double rBase = rad * (primary ? 0.105 : 0.125);
            double rMid = rad * (primary ? 0.34 : 0.25) * flare;
            double rTip = rad * (primary ? 0.64 : 0.44) * flare;
            double halfBase = primary ? 0.056 : 0.038;
            double halfMid = primary ? 0.092 : 0.055;
            double halfTip = 0.007;
            double yBase = cy + 0.10;
            double yMid = cy + (primary ? 0.24 : 0.18);
            double yTip = cy - (primary ? 0.56 : 0.30);

            int baseCol = argb(primary ? 0xffeaff : 0xc1f0ff, (primary ? 0.90 : 0.72) * smooth);
            int midCol = argb(primary ? 0xb768ff : 0x6cd8ff, (primary ? 0.56 : 0.42) * smooth);
            int tipCol = argb(primary ? 0x4b1a99 : 0x2648b8, 0.0);

            emitQuad(
                sink,
                x + rBase * Math.cos(th - halfBase), yBase, z + rBase * Math.sin(th - halfBase), 0.0f, 0.0f, baseCol,
                x + rMid * Math.cos(th - halfMid), yMid, z + rMid * Math.sin(th - halfMid), 0.0f, 0.55f, midCol,
                x + rMid * Math.cos(th + halfMid), yMid, z + rMid * Math.sin(th + halfMid), 1.0f, 0.55f, midCol,
                x + rBase * Math.cos(th + halfBase), yBase, z + rBase * Math.sin(th + halfBase), 1.0f, 0.0f, baseCol,
                Math.cos(th) * 0.2, -1.0, Math.sin(th) * 0.2
            );
            emitQuad(
                sink,
                x + rMid * Math.cos(th - halfMid), yMid, z + rMid * Math.sin(th - halfMid), 0.0f, 0.55f, midCol,
                x + rTip * Math.cos(th - halfTip), yTip, z + rTip * Math.sin(th - halfTip), 0.0f, 1.0f, tipCol,
                x + rTip * Math.cos(th + halfTip), yTip, z + rTip * Math.sin(th + halfTip), 1.0f, 1.0f, tipCol,
                x + rMid * Math.cos(th + halfMid), yMid, z + rMid * Math.sin(th + halfMid), 1.0f, 0.55f, midCol,
                Math.cos(th) * 0.25, -1.0, Math.sin(th) * 0.25
            );
            faces += 2;
        }
        return faces;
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
        if (!Double.isFinite(ax + az + ceilY + radius + height + age)
            || radius < 6.0 || height < 7.0
            || (age < 112.0 && !decor)) {
            return;
        }
        double show = decor ? 1.0 : ease(112.0, 222.0, age);
        double baseAlpha = decor
            ? (0.34 - 0.06 * Math.clamp(integrity, 0, 2))
            : (0.64 * show);
        Vec3 center = new Vec3(ax, ceilY - 0.52, az);
        double span = Math.min(114, radius * .89);
        if(!decor){
            InfernalCourt.eclipse(sink,center,radius,height,age,1);
            double reveal=ease(156,390,age);
            AstralVault.architecture(sink,new Vec3(ax,ceilY-height,az),radius,height,
                age-572,reveal,0,quality,1);
            Meridian.emit(sink,new Vec3(ax,ceilY-height,az),radius,height,age-572,
                ease(247,525,age),1,0,0);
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
            // Bolt the crown into the perimeter in three waves before the landing.
            for(int i=0;i<12;i++){
                double p=(age-234-14*(i%3)-3*i)/91.;
                if(p<=0||p>=1)continue;
                double a=TAU*i/12;
                Vec3 end=new Vec3(ax,ceilY-height,az).add(radial(a).scale(radius*.88)).add(0,height*.34,0);
                Vec3 prev=center;
                for(int j=0;j<=12;j++){
                    double q=Math.clamp(p-(12-j)*.033,0,1);
                    Vec3 pt=center.lerp(end,ease(0,1,q)).add(radial(a+1.57).scale(3.2*Math.sin(Math.PI*q)));
                    if(j>0)AstralVault.line(sink,prev,pt,.018*j,.019*j,argb(0xffe6b9,Math.sin(Math.PI*p)*.95));
                    prev=pt;
                }
            }
        }
        int segs = quality > 0 ? 22 : 12;
        double wave = decor ? 0.0 : ease(524.0, 538.0, age) * (1.0 - ease(538.0, 566.0, age));
        double phaseOffset = (seed & 255L) * 0.011;

        for (int i = 0; i < 8; i++) {
            int order = Integer.reverse(i) >>> 28;
            double angle = order * Math.PI / 8.0;
            double since = age - SealSceneTimeline.impact(i);
            double open = decor ? 1.0 : ease(-2.0, 24.0, since);
            double pulse = decor
                ? (0.14 + 0.14 * Math.max(0.0, Math.sin(age * 0.04 + i * 0.9 + phaseOffset)))
                : ease(-15.0, 0.0, since) * (1.0 - ease(0.0, 20.0, since));
            double twist = open * 0.16 + wave * 0.035;
            Vec3 r = radial(angle);
            Vec3 side = radial(angle + Math.PI * 0.5);
            double reach = span * (0.17 + 0.83 * show);
            double alphaCore = Math.min(1.0, baseAlpha + pulse * 0.36 + wave * 0.30);
            int coreRgb = (pulse > 0.35 || wave > 0.35)
                ? 0xF4E8FF
                : lerpRgb(0x9C6EFF, 0xE6D2FF, Math.min(1.0, 0.35 + 0.65 * Math.clamp(intact, 0.0, 1.0)));

            for (int k = 0; k < segs; k++) {
                double u0 = (double) k / segs;
                double u1 = (double) (k + 1) / segs;
                // Seamless arch: NO skipped middle gap!
                Vec3 p0 = arch(center, r, side, reach, u0, twist, height);
                Vec3 p1 = arch(center, r, side, reach, u1, twist, height);

                double taper0 = 0.42 + 0.58 * Math.sin(Math.PI * u0);
                double taper1 = 0.42 + 0.58 * Math.sin(Math.PI * u1);
                double flight = Math.abs(u0+u1-1.) - since/19.;
                double flare = decor ? 0 : Math.exp(-flight*flight*48.)*open;
                double wBase = (.092*flare + 0.088 + 0.092 * pulse + 0.042 * wave) * show;
                Vec3 w0 = side.scale(wBase * taper0);
                Vec3 w1 = side.scale(wBase * taper1);

                // Dark obsidian-violet structural arch body (always drawn for solid silhouette).
                double bodyDepth0 = (0.16 + 0.28 * Math.sin(Math.PI * u0)) * show;
                double bodyDepth1 = (0.16 + 0.28 * Math.sin(Math.PI * u1)) * show;
                int bodyCol = argb(lerpRgb(0x28134A, 0x5C3498, 0.5 * (taper0 + taper1)), Math.min(0.92, 0.78 * show));
                Vec3 bw0 = w0.scale(1.65);
                Vec3 bw1 = w1.scale(1.65);
                sink.face(
                    p0.add(bw0), p1.add(bw1),
                    p1.add(0.0, -bodyDepth1, 0.0), p0.add(0.0, -bodyDepth0, 0.0),
                    0, bodyCol, false
                );
                sink.face(
                    p0.subtract(bw0), p0.add(0.0, -bodyDepth0, 0.0),
                    p1.add(0.0, -bodyDepth1, 0.0), p1.subtract(bw1),
                    0, bodyCol, false
                );

                // Luminous violet-white inner core ribbon hugging the underside apex.
                Vec3 coreDrop = new Vec3(0.0, 0.025, 0.0);
                sink.face(
                    p0.subtract(w0).add(coreDrop), p1.subtract(w1).add(coreDrop),
                    p1.add(w1).add(coreDrop), p0.add(w0).add(coreDrop),
                    3, argb(coreRgb, alphaCore), true
                );

                // Crisp incandescent hairline thread right down the spine of the arch.
                if (quality > 0) {
                    Vec3 hw0 = w0.scale(0.36);
                    Vec3 hw1 = w1.scale(0.36);
                    Vec3 spine = new Vec3(0.0, 0.042, 0.0);
                    sink.face(
                        p0.subtract(hw0).add(spine), p1.subtract(hw1).add(spine),
                        p1.add(hw1).add(spine), p0.add(hw0).add(spine),
                        3, argb(0xFFF6FF, Math.min(1.0, alphaCore * 1.1)), true
                    );
                }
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
