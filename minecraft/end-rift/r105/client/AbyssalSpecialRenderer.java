package me.copimine.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.AbyssalSpecials;
import me.copimine.fabric.event.ArenaFrame;
import static me.copimine.client.AstralVault.*;
import static me.copimine.client.SealSceneKaguneMesh.*;

/** Renders monumental Phase IV arena-scale specials (7=ABYSSAL_CROSS, 8=VOID_IMPLOSION)
 *  using authentic authored kagune spire geometry and floor telegraph ribbons matched 1:1 to server hitboxes. */
final class AbyssalSpecialRenderer {
    private static final double TWO_PI = Math.PI * 2.0;

    static boolean active(ArenaFrame f) {
        return f.phase() == 3 && f.engaged() > 0
                && (f.family() == AbyssalSpecials.FAMILY_CROSS || f.family() == AbyssalSpecials.FAMILY_IMPLOSION);
    }

    // Each face is derived from the attack clock. No per-frame random numbers or screen flashes.
    static double rise(double age,double first,double strike,double end,double gone){
        double u=ease((age-first)/(strike-first));
        return (.36*u+.64*ease((age-strike+6)/6))*(1-ease((age-end)/(gone-end)));
    }

    static void splitSky(SealSceneMesh.Sink sink,Vec3 center,double radius,double age){
        boolean diagonal=age>=AbyssalSpecials.CROSS_WARN2-20;
        double strike=diagonal?AbyssalSpecials.CROSS_WARN2:AbyssalSpecials.CROSS_WARN1;
        double end=diagonal?AbyssalSpecials.CROSS_STRIKE2:AbyssalSpecials.CROSS_STRIKE1;
        double open=rise(age,diagonal?65:0,strike,end,diagonal?118:65);
        if(open<.002)return;
        // A single zigzag runs along each strike. Its two lips break into oppositely
        // tilted prisms. The high tips pull apart while the ground seam stays fixed.
        for(int arm=0;arm<4;arm++){
            double az=arm*Math.PI*.5+(diagonal?Math.PI*.25:0);
            Vec3 d=spoke(az), tangent=new Vec3(-d.z,0,d.x);
            Vec3 prev=null;
            for(int j=0;j<=18;j++){
                double u=j/18.,dist=2.2+(radius*.96-2.2)*u;
                double n=Math.sin(arm*17+j*43.2);
                Vec3 p=center.add(d.scale(dist)).add(tangent.scale(n*.48)).add(0,.27,0);
                if(prev!=null){
                    double surge=ease((age-strike+13-8*(1-u))/5);
                    double w=(.14+.92*surge)*open;
                    line(sink,prev,p,w,w,rgba(0x190a33,.97*open));
                    for(int side=-1;side<=1;side+=2){
                        Vec3 shift=tangent.scale(side*w);
                        Vec3 left=prev.add(shift),right=p.add(shift);
                        int edge=side>0?0xff75b9:0xb1a2ff;
                        line(sink,left,right,.13,.09,rgba(edge,open));
                        double h=(3+u*19+5*(1+n))*open*(.25+.75*surge);
                        Vec3 tip=left.lerp(right,.58).add(shift.scale(1.3+u*3)).add(d.scale(n*1.6)).add(0,h,0);
                        Vec3 ridge=left.lerp(tip,.64).add(shift.scale(-.7));
                        sink.face(left,right,tip,ridge,0,rgba(0x170d33,open*(.31+.13*n)),true);
                        line(sink,ridge,tip,.11*open,.014,rgba(edge,open*.93));
                        if((j+arm)%3==0){
                            Vec3 chip=tip.add(d.scale(.4+n)).add(0,open*(1.1+Math.sin(age*.16+j)),0);
                            facet(sink,chip,chip.add(shift).add(0,open*3,0),open*.52,.015,0x563483,open*.88);
                        }
                    }
                    line(sink,prev.add(0,.13,0),p.add(0,.13,0),.09,.035,rgba(0xffefd7,surge*open));
                }
                prev=p;
            }
        }
    }

    static Vec3 lensPoint(Vec3 c,double a,double r,double tilt){
        return c.add(Math.cos(a)*r,Math.sin(a)*r*Math.sin(tilt),Math.sin(a)*r*Math.cos(tilt));
    }

    static void gravityWell(SealSceneMesh.Sink sink,Vec3 center,double radius,double t){
        if(t<=0||t>=AbyssalSpecials.IMP_END)return;
        double pull=ease((t-65)/45), release=ease((t-120)/20);
        double outer=rise(t,0,55,65,84), inner=rise(t,65,110,120,140);
        double opacity=ease(t/24)*(1-release);
        Vec3 hub=center.add(0,15+8*outer-4*pull+13*release,0);
        double size=(3+outer*4+inner*6)*(1-release);
        // Two inclined orbital planes frame an occluding, faceted core high above the fight.
        for(int band=-1;band<=1;band+=2){
            double tilt=band*(.43+.64*pull)+.15*Math.sin(t*.032);
            for(int i=0;i<48;i++){
                double a=(i/48.+band*t*.004)*TWO_PI,b=a+TWO_PI/48;
                double r=size*(1.3+.085*Math.cos(a*3+band*t*.17));
                Vec3 p=lensPoint(hub,a,r,tilt),q=lensPoint(hub,b,r,tilt);
                line(sink,p,q,.11,.13,rgba(band>0?0xffafbf:0xbc9dff,opacity*(.72+.28*Math.sin(a*4))));
                if((i%6)<4)line(sink,lensPoint(hub,a,r*1.14,tilt),lensPoint(hub,b,r*1.14,tilt),
                        .055,.028,rgba(0xffecdf,opacity*.84));
                if(band==1){
                    Vec3 v=hub.add(spoke(a).scale(size)),w=hub.add(spoke(b).scale(size));
                    for(int sign=-1;sign<=1;sign+=2){
                        Vec3 mid=hub.add(0,sign*size*.96,0);
                        sink.face(v,w,mid.add(spoke(b).scale(.015)),mid.add(spoke(a).scale(.015)),0,rgba(0x10081e,opacity*.97),true);
                    }
                }
            }
        }
        // Curves fold the outer horizon into the core. Their moving tips trail real, shaded shards.
        for(int i=0;i<24;i++){
            double a=i*TWO_PI/24, phase=Math.sin(31*i);
            double f=ease((t-51-7*phase)/54);
            double power=opacity*(.24+.76*ease((t-35)/20))*(1-ease((t-110)/17));
            Vec3 prev=null;
            for(int j=0;j<=9;j++){
                double u=sat(f*.88+j*.047-.29), dist=radius*(.94-u*.90);
                double cur=a+u*u*1.81+t*.006;
                Vec3 p=center.add(spoke(cur).scale(dist)).add(0,4+(hub.y-center.y-4)*u+
                    (10+6*phase)*Math.sin(Math.PI*u)+outer*(1+phase)*4,0);
                if(prev!=null && p.distanceToSqr(prev)>.001){
                    line(sink,prev,p,.022+j*.012,.025+j*.012,rgba(i%3==0?0xffb49e:0xb284ff,power*j*.1));
                    if(j==9){
                        facet(sink,prev,p,.56*power,.04,0x57387f,power);
                        line(sink,prev,p,.13,.018,rgba(0xffefcf,power));
                    }
                }
                prev=p;
            }
        }
        // Outgoing debris stays overhead. No false third damage wave on the floor.
        if(t>110){
            double burst=ease((t-110)/30);
            for(int i=0;i<32;i++){
                Vec3 axis=spoke(i*TWO_PI/32).add(0,.18+.31*Math.sin(i*9),0);
                Vec3 tip=hub.add(axis.scale(5+radius*.85*burst));
                line(sink,tip.subtract(axis.scale(2+burst*7)),tip,.17,.025,rgba(0xffd5ec,opacity*ease((t-110)/5)));
            }
        }
    }

    static List<Rail> crossRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.CROSS_END || radius < 8 || radius > 128) return List.of();
        boolean wave2 = age >= AbyssalSpecials.CROSS_STRIKE1 + 10;
        double angleOffset = wave2 ? Math.PI * 0.25 : 0.0;
        double warnAt = wave2 ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double strikeEnd = wave2 ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        double emerge = rise(age,wave2?65:0,warnAt,strikeEnd,wave2?118:65);
        if (emerge < 0.08) return List.of();
        var rails = new ArrayList<Rail>(56);
        double maxR = radius * 0.94;
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = AbyssalSpecials.CROSS_MIN_R + 3.0; d <= maxR; d += 5.0) {
                double sway = 0.28 * Math.sin(age * 0.18 + d * 0.4 + arm);
                double h = (26.0 * emerge) * (0.86 + 0.14 * Math.sin(d * 0.20));
                Vec3 foot = center.add(dx * d, 0, dz * d);
                rails.add(new Rail(
                        foot,
                        foot.add(-dz * sway, h * 0.34, dx * sway),
                        foot.add(dz * sway, h * 0.72, -dx * sway),
                        foot.add(dx * 0.85, h, dz * 0.85),
                        0.80 * Math.sqrt(emerge),
                        ang));
            }
        }
        return rails;
    }

    static List<Rail> implosionRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.IMP_END || radius < 8 || radius > 128) return List.of();
        boolean inner = age >= AbyssalSpecials.IMP_OUTER_END+1;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        double emerge = rise(age,inner?65:0,warnAt,endAt,inner?140:66);
        if (emerge < 0.08) return List.of();
        double ringR = inner ? AbyssalSpecials.IMP_INNER_MAX * (0.95 - .33*emerge)
                : radius*.94 - (radius*.94-AbyssalSpecials.IMP_OUTER_MIN-4)*emerge;
        int count = inner ? 28 : 44;
        var rails = new ArrayList<Rail>(count);
        for (int i = 0; i < count; i++) {
            double ang = i * (TWO_PI / count) + (inner ? age * 0.032 : -age * 0.016);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            double lean = -(inner ? 6.5 : 10.0) * emerge;
            double h = (28.0 * emerge) * (0.85 + 0.15 * Math.sin(ang * 4.0 + age * 0.2));
            Vec3 foot = center.add(dx * ringR, 0, dz * ringR);
            rails.add(new Rail(
                    foot,
                    foot.add(dx * lean * 0.28, h * 0.35, dz * lean * 0.28),
                    foot.add(dx * lean * 0.68, h * 0.72, dz * lean * 0.68),
                    foot.add(dx * lean, h, dz * lean),
                    0.82 * Math.sqrt(emerge),
                    ang + Math.PI));
        }
        return rails;
    }

    static void draw(SubmitNodeCollector out, SealSceneMesh.Sink sink, Vec3 eye, ArenaFrame f, double dt) {
        if (!active(f)) return;
        double age = f.clock().age() + Math.min(4.0, dt);
        Vec3 worldCenter = f.center();
        Vec3 relCenter = worldCenter.subtract(eye);
        double r = f.radius();
        List<Rail> rails;
        if (f.family() == AbyssalSpecials.FAMILY_CROSS) {
            drawCrossRibbons(sink, worldCenter, r, age);
            splitSky(sink,worldCenter,r,age);
            rails = crossRails(relCenter, r, age);
        } else {
            drawImplosionRibbons(sink, worldCenter, r, age);
            gravityWell(sink,worldCenter,r,age);
            rails = implosionRails(relCenter, r, age);
        }
        if (rails.isEmpty()) return;
        var faces = faces();
        out.submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(LastSealLimbRender.ATLAS), (pose, buf) -> {
            var cache = new HashMap<Vec3, Vec3>(64);
            for (var rail : rails) {
                cache.clear();
                for (var face : faces) {
                    var verts = face.vertices();
                    for (var v : verts) if (!cache.containsKey(v.source())) cache.put(v.source(), rail.warp(v.source()));
                    var a = cache.get(verts.getFirst().source());
                    var n = cache.get(verts.get(1).source()).subtract(a).cross(cache.get(verts.get(2).source()).subtract(a)).normalize();
                    for (var v : verts) {
                        Vec3 p = cache.get(v.source());
                        buf.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                                .setColor(-1).setUv(v.u(), v.v())
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
                    }
                }
            }
        });
    }

    private static void drawCrossRibbons(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean wave2 = age >= AbyssalSpecials.CROSS_STRIKE1 + 10;
        double angOff = wave2 ? Math.PI * 0.25 : 0.0;
        double warnAt = wave2 ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double strikeEnd = wave2 ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        boolean striking = age >= warnAt && age <= strikeEnd;
        double alpha = (.48+.48*ease((age-(wave2?65:0))/(warnAt-(wave2?65:0))))*(1-ease((age-strikeEnd)/((wave2?118:65)-strikeEnd)));
        int fillRgb = striking ? 0xff70d8 : 0x9b46d4;
        int rimRgb = striking ? 0xffe6a3 : 0xd8a8ff;
        double maxR = Math.sqrt(Math.pow(radius*.96,2)-Math.pow(AbyssalSpecials.CROSS_HALF_WIDTH,2));
        double hw = AbyssalSpecials.CROSS_HALF_WIDTH;
        Vec3 floor = center.add(0, 0.14, 0);
        // 45-degree twist floor flash ring when switching between Wave 1 and Wave 2
        if (age >= AbyssalSpecials.CROSS_STRIKE1 && age <= AbyssalSpecials.CROSS_WARN2) {
            double flash = Math.sin(Math.PI*(age-AbyssalSpecials.CROSS_STRIKE1)/(AbyssalSpecials.CROSS_WARN2-AbyssalSpecials.CROSS_STRIKE1));
            if (flash > 0.05) {
                double fr = radius * 0.42 + 8.0 * flash;
                for (int i = 0; i < 24; i++) {
                    double a0 = i * (TWO_PI / 24.0) + angOff, a1 = (i + 1) * (TWO_PI / 24.0) + angOff;
                    line(sink, floor.add(spoke(a0).scale(fr)), floor.add(spoke(a1).scale(fr)), 0.14, 0.14, rgba(0xffe096, flash * 0.85));
                }
            }
        }
        for (int arm = 0; arm < 4; arm++) {
            double ang = angOff + arm * (Math.PI * 0.5);
            Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 s = new Vec3(-d.z, 0, d.x).scale(hw);
            Vec3 p0 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).add(s);
            Vec3 p1 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).subtract(s);
            Vec3 p2 = floor.add(d.scale(maxR)).subtract(s);
            Vec3 p3 = floor.add(d.scale(maxR)).add(s);
            sink.face(p0, p1, p2, p3, 0, rgba(fillRgb, alpha * (striking ? 0.58 : 0.28)), true);
            line(sink, p0, p3, 0.15, 0.15, rgba(rimRgb, alpha));
            line(sink, p1, p2, 0.15, 0.15, rgba(rimRgb, alpha));
            line(sink, p0.add(0, 0.04, 0), p3.add(0, 0.04, 0), 0.06, 0.06, rgba(0xffffff, alpha * 0.85));
            line(sink, p1.add(0, 0.04, 0), p2.add(0, 0.04, 0), 0.06, 0.06, rgba(0xffffff, alpha * 0.85));
            line(sink, p0, p1, 0.14, 0.14, rgba(rimRgb, alpha));
            line(sink, p2, p3, 0.16, 0.16, rgba(rimRgb, alpha));
            // Inward-moving energy chevrons surging along each corridor
            for (int c = 0; c < 5; c++) {
                double u = 1.0 - (((age * 0.045) + c * 0.2) % 1.0);
                double cd = AbyssalSpecials.CROSS_MIN_R + (maxR - AbyssalSpecials.CROSS_MIN_R) * u;
                double back = Math.min(maxR, cd + 2.8);
                Vec3 tip = floor.add(d.scale(cd)).add(0, 0.08, 0);
                line(sink, floor.add(d.scale(back)).add(s.scale(0.85)), tip, 0.09, 0.05, rgba(0xfff0cc, alpha * 0.9));
                line(sink, floor.add(d.scale(back)).subtract(s.scale(0.85)), tip, 0.09, 0.05, rgba(0xfff0cc, alpha * 0.9));
            }
        }
    }

    private static void drawImplosionRibbons(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean inner = age >= AbyssalSpecials.IMP_OUTER_END+1;
        double rMin = inner ? 0.01 : AbyssalSpecials.IMP_OUTER_MIN;
        double rMax = inner ? AbyssalSpecials.IMP_INNER_MAX : radius * 0.97;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        boolean striking = age >= warnAt && age <= endAt;
        double alpha = (.46+.48*ease((age-(inner?65:0))/(warnAt-(inner?65:0))))*(1-ease((age-endAt)/20));
        int fillRgb = striking ? 0xe05cff : 0x7b2cbf;
        int rimRgb = striking ? 0xffe296 : 0xcfa0ff;
        Vec3 floor = center.add(0, 0.15, 0);
        int segs = 80;
        for (int i = 0; i < segs; i++) {
            double a0 = i * (TWO_PI / segs), a1 = (i + 1) * (TWO_PI / segs);
            Vec3 d0 = spoke(a0), d1 = spoke(a1);
            Vec3 in0 = floor.add(d0.scale(rMin)), in1 = floor.add(d1.scale(rMin));
            Vec3 out0 = floor.add(d0.scale(rMax)), out1 = floor.add(d1.scale(rMax));
            sink.face(in0, in1, out1, out0, 0, rgba(fillRgb, alpha * (striking ? 0.54 : 0.25)), true);
            line(sink, in0, in1, 0.13, 0.13, rgba(rimRgb, alpha));
            line(sink, out0, out1, 0.16, 0.16, rgba(rimRgb, alpha));
        }
        // Inward gravity pull arcs sweeping from R=54 to R=24 between outer hit and inner detonation
        if (inner && age < AbyssalSpecials.IMP_INNER_WARN) {
            double p = (age - AbyssalSpecials.IMP_OUTER_END) / Math.max(1.0, AbyssalSpecials.IMP_INNER_WARN - AbyssalSpecials.IMP_OUTER_END);
            for (int k = 0; k < 16; k++) {
                double ang = k * (TWO_PI / 16.0) + age * 0.04;
                double rOuter = Math.max(AbyssalSpecials.IMP_INNER_MAX + 2.0, (radius * 0.93) * (1.0 - 0.55 * p));
                double rInner = Math.max(3.0, rOuter - 9.0);
                Vec3 pOut = floor.add(spoke(ang).scale(rOuter)).add(0, 1.8 * Math.sin(p * Math.PI), 0);
                Vec3 pIn = floor.add(spoke(ang + 0.12).scale(rInner)).add(0, 0.25, 0);
                line(sink, pOut, pIn, 0.11, 0.04, rgba(0xffdf99, 0.78 * Math.sin(p * Math.PI + 0.2)));
            }
        }
    }
}
