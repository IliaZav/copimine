package me.copimine.client;

import java.util.List;

/** Mesh used by the genuine normal/line/great erupting footprints, not a second visual hazard.
 * ABI: second argument = remaining-list GLOBAL FACE BUDGET, sixth = jet heading IN RADIANS.
 * VentBlockFaces uses real vanilla lava_still/flow sprites for material 11/12 respectively. */
public final class VolcanicGeyserOverhaul {
    private VolcanicGeyserOverhaul() {}
    private static final double TAU = Math.PI * 2;
    private static GuardianGeyserMesh.P p(double x,double y,double z){return new GuardianGeyserMesh.P(x,y,z);}
    private static void quad(List<GuardianGeyserMesh.Face> out,GuardianGeyserMesh.P a,GuardianGeyserMesh.P b,GuardianGeyserMesh.P c,GuardianGeyserMesh.P d,int material,int tint,int rot) {
        out.add(new GuardianGeyserMesh.Face(a,b,c,d,material,0xff000000|tint,15,false,rot&3));
    }
    public static void emitColumn(List<GuardianGeyserMesh.Face> out,int budget,VolcanicGeyserMesh.Vent vent,
                                  GuardianGeyserMesh.P base,double height,double heading,boolean primary,boolean low) {
        if(out==null||base==null||vent==null||!Double.isFinite(height)||!Double.isFinite(heading)||height<.075)return;
        // Reserve a complete shell and cap before touching the list. Never render an open slice at the mesh limit.
        final int left=budget-out.size();
        int sides=primary?(low?6:8):(low?4:5), levels=primary?(low?3:5):2;
        if(left<(levels+2)*sides){sides=4;levels=2;if(left<16)return;}
        final double phase=vent.local()*.14, seed=TAU*((vent.seed()*0.6180339887498949)%1);
        final var rings=new GuardianGeyserMesh.P[levels+1][sides];
        final double radius=(primary?.51:.30)*Math.min(1,.33+height*1.1);
        for(int j=0;j<=levels;j++){
            final double u=j/(double)levels;
            final double jet=1.02+.32*Math.exp(-u*9)-.55*u+.10*Math.sin(phase-u*7+seed);
            // The arc leans to one side without moving the base away from the authoritative cells.
            final double sx=.19*u*u*Math.cos(heading)+.055*u*Math.sin(phase-u*5+seed);
            final double sz=.19*u*u*Math.sin(heading)+.055*u*Math.cos(phase-u*5+seed);
            for(int i=0;i<sides;i++){
                double a=heading+i*TAU/sides+.20*u;
                double r=radius*jet*(.96+.12*Math.sin(seed+2.6*i+.48*j)+.045*Math.sin(i+phase*.6));
                // Bound cap slope by the local radius, even for tall narrow jets.
                double h=height*u+u*u*u*Math.min(radius,height)*(.052*Math.cos(a-seed)+.038*Math.sin(a*2+phase));
                rings[j][i]=p(base.x()+sx+Math.cos(a)*r,base.y()+h,base.z()+sz+Math.sin(a)*r);
            }
        }
        for(int j=0;j<levels;j++)for(int i=0;i<sides;i++){
            int next=(i+1)%sides;
            // P0→P1 rises first: geometric normal faces out, so the shaft is visible from every side.
            int tint=(i+j+vent.seed())%4==0?0xffefe0:((i+j)%3==0?0xf9d1ad:0xfff5e3);
            quad(out,rings[j][i],rings[j+1][i],rings[j+1][next],rings[j][next],12,tint,i/2);
        }
        GuardianGeyserMesh.P tip=p(base.x()+.19*Math.cos(heading)+.055*Math.sin(phase-5+seed),
            base.y()+height+.21*Math.min(radius,height),base.z()+.19*Math.sin(heading)+.055*Math.cos(phase-5+seed));
        GuardianGeyserMesh.P foot=p(base.x(),base.y()-.015,base.z());
        for(int i=0;i<sides;i++){
            int n=(i+1)%sides;
            quad(out,rings[levels][n],rings[levels][i],tip,tip,11,0xfff5e4,i);
            quad(out,rings[0][i],rings[0][n],foot,foot,11,0xfbc9aa,i);
        }
        // Real basalt/magma fragments, not a translucent second cylinder. Additional drops are drawn by the caller.
        int fins=primary?(low?2:4):1;
        if(height<.4||budget-out.size()<fins*4)return;
        for(int k=0;k<fins;k++){
            double a=heading+k*TAU/fins+seed,w=primary?.15:.10,ca=Math.cos(a),sa=Math.sin(a);
            double rf=radius*1.08;double h=Math.min(height*(.22+.1*Math.abs(Math.sin(k*2+seed))),1.45);
            var l=p(base.x()+ca*rf-sa*w,base.y(),base.z()+sa*rf+ca*w);
            var r=p(base.x()+ca*rf+sa*w,base.y(),base.z()+sa*rf-ca*w);
            var o=p(base.x()+ca*(rf+.19),base.y()+h*.18,base.z()+sa*(rf+.19));
            var t=p(base.x()+ca*(rf-.045),base.y()+h,base.z()+sa*(rf-.045));
            quad(out,l,t,o,o,10,0xf2e5df,k);quad(out,o,t,r,r,8,0xf3dfcc,k);
            quad(out,r,t,l,l,10,0xffead5,k);quad(out,l,o,r,r,8,0xf3dfcc,k);
        }
    }
}
