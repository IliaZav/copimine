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
            // The embedded roots carry a travelling bend along the inner wall.
            Vec3[] limb = new Vec3[19];
            var widths = new ArrayList<Float>(19);
            int[] colors = new int[19];
            for(int k=0;k<19;k++) {
                double u=k/18., reach=u*rise;
                double pulse=Math.sin(flow*3 - u*5 + axis);
                double a=axis+1.23*reach*reach+.037*reach*pulse;
                double r=27+2.6*Math.sin(reach*3.4)-3.4*reach*reach+reach*pulse;
                double y=-1+(16+3*(i%2))*Math.sin(reach*2.18)+reach*(1.4*pulse+2.5*Math.sin(reach*9));
                limb[k]=center.add(r*Math.cos(a),y,r*Math.sin(a));
                widths.add((float)(rise*(2.12*Math.pow(1-u,.82)+.045)));
                colors[k]=k==18 ? edge : k%4==2 ? 0xff914acf : k%2==1 ? 0xff341951 : 0xff51236a;
            }
            count += SpellVisualRenderer.tube(out,pose,limb,widths,colors,SECTION);
        }
        return count; // 8 * (2 * 7 + 20 + 8) * 24 = 8064 vertices at full reveal.
    }

    static void mantle(PoseStack.Pose pose, VertexConsumer out, Vec3 root, double clock, double strike) {
        for(int i=0;i<6;i++) {
            int side=i%2==0 ? 1 : -1;
            double fan=i/2;
            Vec3[] limb=new Vec3[8];
            int[] colors=new int[8];
            var widths=new ArrayList<Float>(8);
            for(int k=0;k<8;k++) {
                double t=k/7., curl=Math.sin(clock+fan*2+t*4);
                limb[k]=root.add(side*(.17+t*(1.25+fan*.31)+curl*t*.28),
                        -.15 - Math.sin(t*2.6)*(1.57-fan*.92) + .25*t*curl,
                        .08+Math.sin(t*3)*.95-t*t*(.24+strike*2.2));
                widths.add((float)(.155-.147*t));
                colors[k]=k==7 ? 0xfffcd3ff : k==5 ? 0xffb361ff : 0xff51257d;
            }
            SpellVisualRenderer.tube(out,pose,limb,widths,colors,SECTION);
        }
    }
}
