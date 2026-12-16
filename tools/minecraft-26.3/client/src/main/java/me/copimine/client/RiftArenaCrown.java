package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import me.copimine.endevent.domain.SpellCastPacket;
import net.minecraft.world.phys.Vec3;

/** Continuous geometry in the existing spell batch. Cosmetic only, never touches world blocks. */
final class RiftArenaCrown {
    private static final double[][] SECTION = {{1,0},{.5,.866},{-.5,.866},{-1,0},{-.5,-.866},{.5,-.866}};

    static net.minecraft.client.renderer.rendertype.RenderType layer() {
        return net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("copimineclient","textures/gui/rift_veins.png"));
    }

    static boolean etched(String id) {
        return id.startsWith("trial_") || id.startsWith("ram_");
    }

    static int draw(PoseStack.Pose pose, VertexConsumer out, SpellCastPacket cast, long now, long age) {
        boolean seal = cast.spellId().equals("seal_dais");
        boolean quiet = SpellVisualRenderer.reducedMotion();
        double flow = quiet ? 0 : now * .00024;
        double reveal = cast.stage()==255 ? Math.max(0,1-age/2000.) :
                quiet || !seal || (cast.stage() & 16)!=0 ? 1 : Math.clamp(age/3200.,0.,1.);
        if (reveal <= 0) return 0;
        var center = new Vec3(cast.x(), cast.y(), cast.z());
        var zenith = center.add(0, seal ? 24 : 9, 0);
        int edge = seal ? 0xffe6c6ff : 0xffffe996;
        int heart = seal ? 0xc37935ef : 0xe7fc450b;
        int count = 0;
        for (int i=0;i<8;i++) {
            double axis = i*Math.PI/4;
            for (int orbit=0;orbit<2;orbit++) {
                Vec3[] arc = new Vec3[6];
                var widths = new ArrayList<Float>(6);
                int[] colors = new int[6];
                for(int k=0;k<6;k++){
                    double a = axis + k*.14 + (orbit==0 ? flow : -flow);
                    double r = (orbit==0 ? 14 : 8) * (.55+.45*reveal);
                    arc[k] = zenith.add(Math.cos(a)*r, Math.sin(3*a+flow)*1.6-orbit*3, Math.sin(a)*r);
                    widths.add((float)((k==0 || k==5 ? .09 : .45)*reveal));
                    colors[k] = k==1 || k==5 ? edge : heart;
                }
                count += SpellVisualRenderer.tube(out,pose,arc,widths,colors,SECTION);
            }
            if (!seal) continue;
            double rise = Math.clamp(reveal*1.65-(i*5%8)*.09,0.,1.);
            if (rise < .01) continue;
            rise = rise*rise*(3-2*rise);
            // The fissure races out to the root, then cools to a seam.
            Vec3[] fissure = new Vec3[7];
            var cuts = new ArrayList<Float>(7);
            int[] glow = new int[7];
            for (int k=0;k<7;k++) {
                double r = 27 - (6-k)*2.65*rise;
                double a = axis + (k%2==0 ? 0 : .065)*rise;
                fissure[k]=center.add(r*Math.cos(a),.08,r*Math.sin(a));
                cuts.add((float)((.045+.021*k)*rise));
                glow[k]=k==6 ? edge : rise<.92 ? 0xfff0aaff : 0xaa7548c8;
            }
            count += SpellVisualRenderer.tube(out,pose,fissure,cuts,glow,SECTION);
            Vec3[] limb = new Vec3[11];
            var widths = new ArrayList<Float>(11);
            int[] colors = new int[11];
            for(int k=0;k<11;k++) {
                double u=k*.1, a=axis+u*u*(.25+.14*Math.sin(flow*4+axis));
                double r=27+4*Math.sin(u*3.8)-4*u*u;
                limb[k]=center.add(r*Math.cos(a),-1+rise*(18+3*(i%2))*Math.sin(u*1.94),r*Math.sin(a));
                widths.add((float)(rise*(1.85*(1-u)+.06)));
                colors[k]=k==10 ? edge : k%3==2 ? 0xff914acf : 0xff341951;
            }
            count += SpellVisualRenderer.tube(out,pose,limb,widths,colors,SECTION);
        }
        return count; // 8 * (2 * 7 + 12 + 8) * 24 = 6528 vertices at full reveal.
    }

    static void mantle(PoseStack.Pose pose, VertexConsumer out, double clock, double strike) {
        for(int i=0;i<6;i++) {
            int side=i%2==0 ? 1 : -1;
            double fan=i/2;
            Vec3[] limb=new Vec3[8];
            int[] colors=new int[8];
            var widths=new ArrayList<Float>(8);
            for(int k=0;k<8;k++) {
                double t=k/7., curl=Math.sin(clock+fan*2+t*4);
                limb[k]=new Vec3(side*(.17+t*(.85+fan*.26)+curl*t*.18),
                        .5 - Math.sin(t*2.6)*(.92-fan*.46) + .17*t*curl,
                        .22+Math.sin(t*3)*.65-t*t*(.24+strike*1.45));
                widths.add((float)(.102-.094*t));
                colors[k]=k==7 ? 0xfffcd3ff : k==5 ? 0xffb361ff : 0xff51257d;
            }
            SpellVisualRenderer.tube(out,pose,limb,widths,colors,SECTION);
        }
    }
}
