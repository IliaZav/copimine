package me.copimine.client;

import net.minecraft.world.phys.Vec3;

/** Low-contrast, broken ash crescent. Four corners per face, bounded by the signed air samples. */
public final class RuptureAshMesh {
    private static final int[] TONE={0x8c8396,0x897f98,0x878394,0x938997};
    private RuptureAshMesh(){}
    public static void render(Object sink,Object aperture,Vec3 center,long seed,int style,double burstAge,boolean low){
        emit((WaveTwoRuptureMesh.Sink)sink,((WaveTwoRuptureMesh.Aperture)aperture).air(),center,seed,style,burstAge,low);
    }
    private static double smooth(double x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    private static double scatter(long seed,int i){
        long x=seed+0x9e3779b97f4a7c15L*(i+1L);
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return ((x^(x>>>31))>>>11)*0x1.0p-53;
    }
    private static Vec3 radial(Vec3 base,double radius,double arc,double y){
        return base.add(Math.cos(arc)*radius,y,Math.sin(arc)*radius);
    }
    static void emit(WaveTwoRuptureMesh.Sink sink,double[] air,Vec3 center,long seed,int style,double burstAge,boolean low){
        if(!Double.isFinite(burstAge)||burstAge<5||burstAge>=28||air.length!=28)return;
        double t=(burstAge-5)/23.0;
        double fade=smooth(t/.19)*(1-smooth((t-.36)/.64));
        int type=TONE[Math.floorMod(style,TONE.length)];
        int step=low?2:1;
        double turn=2*Math.PI/28.0;
        for(int i=0;i<28;i+=step){
            double var=scatter(seed,140+i);
            if(var<.19)continue;
            double radius=.56+3.89*(1-(1-t)*(1-t))+.085*var;
            boolean clear=true;
            for(int j=0;j<=step;j++)if(!(air[(i+j)%28]>=radius+.24)){clear=false;break;}
            if(!clear)continue;
            double l=(i+.095+var*.14)*turn,r=(i+step-.11-var*.11)*turn;
            double height=(.12+.16*Math.sin(Math.PI*t))*(.55+.45*var);
            double y=-.12*t+(var-.5)*.084-.22*t*t;
            double α=(low?52:80)*fade*(.49+.51*var);
            if(α<=1)continue;
            var a=radial(center,radius-.16,l,y-height*.4);
            var b=radial(center,radius-.14,r,y-height*.35);
            var c=radial(center,radius,r-.027,y+height*.6);
            var d=radial(center,radius-.02,l+.025,y+height);
            sink.face(a,b,c,d,4,((int)α<<24)|type,true);
            if(!low&&var>.51){
                // Wisps lean back into the wake, leaving an actual gap in every section.
                var e=radial(center,radius-.20,l+.034,y+height*.47);
                var f=radial(center,radius-.21,r-.031,y+height*.40);
                var g=radial(center,radius-.37,r-.065,y+height*.57);
                var h=radial(center,radius-.39,l+.071,y+height*.85);
                sink.face(e,f,g,h,6,((int)(α*.49)<<24)|0x8a818c,true);
            }
        }
    }
}
