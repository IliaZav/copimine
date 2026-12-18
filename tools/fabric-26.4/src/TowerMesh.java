package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;

/** Local-space presentation only. The server AABBs and muzzle points stay unchanged. */
public final class TowerMesh {
    public static final int OBSIDIAN=0, ASHLAR=1, BRONZE=2, CINDER=3, TIMBER=4, BRASS=5, GRATE=6, SCALE=7,
        SCORIA=8, BORE=9, CORD=10, CHISEL=11, VOID=12, STREAK=13, RIB=14, SOOT=15;
    public static final int FIXED=0,MORTAR=1,SOUTH=2,EAST=3,NORTH=4,WEST=5;
    public record Box(float x,float y,float z,float w,float h,float d,int tile,int joint){}
    public static final int TILE_GRID=4, TILE_EDGE=32;

    static final double MORTAR_MUZZLE_RADIUS=1,MORTAR_MUZZLE_HEIGHT=11.1;
    public static final double CANNON_MUZZLE_RADIUS=4.65,CANNON_MUZZLE_HEIGHT=10.07;
    private static final List<List<Box>> MODELS=java.util.stream.IntStream.range(0,8).mapToObj(TowerMesh::build).toList();
    public static List<Box> model(int stage){return MODELS.get(Math.clamp(stage,0,7));}

    private static List<Box> build(int stage){
        var b=new ArrayList<Box>();
        if(stage==7){
            box(b,0,0,0,3,.44,3,ASHLAR);
            box(b,0,.44,0,2.7,1.52,2.7,OBSIDIAN);
            box(b,0,1.9,0,3,.38,3,SCORIA);
            for(int side=0;side<4;side++){
                face(b,side,0,.65,1.37,2,.73,.11,CHISEL,FIXED);
                face(b,side,0,1.6,1.37,2.53,.18,.18,STREAK,FIXED);
                for(double off:new double[]{-.96,.96})
                    face(b,side,off,2.22,1.03,.86,.78,.86,RIB,FIXED);
            }
            return List.copyOf(b);
        }

        // Every structure has a broad floor-level plinth that truthfully
        // announces the full collision footprint. Superstructures may taper.
        box(b,0,0,0,5,.44,5,ASHLAR);
        box(b,0,.44,0,4.82,.4,4.82,RIB);
        switch(stage){
            case 0->barracks(b);
            case 1->brood(b);
            case 2->watch(b);
            case 3->mortar(b);
            case 4->battery(b);
            case 5->spire(b);
            case 6->reserve(b);
            default->throw new IllegalArgumentException("tower role");
        }
        return List.copyOf(b);
    }

    private static void shaft(List<Box> b,int layers,float w,int skin,int belt){
        for(int i=1;i<=layers;i++){
            boolean seam=i==1||i%3==0;
            double size=w-(seam?0:.18);
            box(b,0,i-.16,0,size,1,size,seam?belt:skin);
        }
    }

    private static void barracks(List<Box> b){
        shaft(b,9,4.55f,ASHLAR,RIB);
        box(b,0,6.60,0,4.94,.34,4.94,TIMBER);
        box(b,0,9.74,0,4.96,.29,4.96,BRONZE);
        for(int side=0;side<4;side++){
            face(b,side,0,1.28,2.27,2.12,2.94,.23,TIMBER,FIXED);
            face(b,side,0,3.98,2.36,2.44,.27,.25,BRONZE,FIXED);
            for(double off:new double[]{-.91,.91})
                face(b,side,off,1.34,2.37,.22,2.58,.22,RIB,FIXED);
            face(b,side,0,4.7,2.22,2.72,1.1,.22,GRATE,FIXED);
            face(b,side,0,7.56,2.40,2.1,1.28,.13,SCALE,FIXED);
            for(double off:new double[]{-1.68,0,1.68})
                face(b,side,off,10,2.11,.88,1,.61,CHISEL,FIXED);
        }
    }

    private static void brood(List<Box> b){
        shaft(b,9,3.9f,OBSIDIAN,SCORIA);
        for(int side=0;side<4;side++){
            face(b,side,0,1.4,2.18,3.2,.72,.46,SCALE,FIXED);
            face(b,side,0,4.75,2.0,2.45,.82,.39,SCALE,FIXED);
            face(b,side,0,6.7,2.06,2.21,1.2,.38,SOOT,FIXED);
            for(int i=-2;i<=2;i++){
                double off=i*.54;
                face(b,side,off,2.03+Math.abs(i)*.27,2.21,.17,2.20,.12,CORD,FIXED);
                face(b,side,off,7.52+Math.abs(i)*.35,2.10,.15,1.42,.13,CORD,FIXED);
            }
        }
        box(b,0,9.40,0,4.68,.37,4.68,SCORIA);
        box(b,0,9.77,0,4.08,.40,4.08,SCALE);
        box(b,0,10.17,0,2.9,.45,2.9,SOOT);
        box(b,0,10.62,0,1.94,.38,1.94,SCORIA);
    }

    private static void watch(List<Box> b){
        shaft(b,8,3.48f,ASHLAR,CHISEL);
        box(b,0,8.51,0,4.18,.32,4.18,RIB);
        box(b,0,10.29,0,4.55,.31,4.55,RIB);
        box(b,0,10.60,0,3.36,.40,3.36,BRONZE);
        for(int side=0;side<4;side++){
            face(b,side,0,2.08,1.76,1.65,2.37,.15,GRATE,FIXED);
            face(b,side,0,5.08,1.76,1.22,2.71,.15,VOID,FIXED);
            face(b,side,0,9.10,1.83,2.75,.58,.22,GRATE,FIXED);
            for(double off:new double[]{-1.55,1.55}){
                face(b,side,off,.90,1.58,.25,7.47,.35,BRONZE,FIXED);
                face(b,side,off,8.71,1.75,.29,1.82,.35,RIB,FIXED);
            }
        }
    }

    private static void mortar(List<Box> b){
        shaft(b,9,4.51f,OBSIDIAN,RIB);
        box(b,0,9.78,0,4.72,.22,4.72,BRONZE);
        box(b,0,10,0,3.28,.22,3.28,BORE);
        for(int side=0;side<4;side++){
            face(b,side,0,2.42,2.29,2.7,1.7,.32,CHISEL,FIXED);
            face(b,side,0,7.98,2.24,2.12,1.47,.52,GRATE,FIXED);
            // Recoiling guide bowl is outside the actual radius-1 firing
            // bore; the shell originates 0.1 blocks above tower height.
            face(b,side,0,10.22,MORTAR_MUZZLE_RADIUS+.38,2.43,.55,.42,BORE,MORTAR);
            face(b,side,0,10.76,MORTAR_MUZZLE_RADIUS+.38,2.53,.19,.54,BRONZE,MORTAR);
            face(b,side,0,10.62,MORTAR_MUZZLE_RADIUS+.51,.55,.21,.22,BRASS,MORTAR);
            for(double off:new double[]{-1.94,1.94})
                face(b,side,off,10,1.99,.50,1,.49,RIB,FIXED);
        }
    }

    private static void battery(List<Box> b){
        shaft(b,9,4.87f,OBSIDIAN,SCORIA);
        box(b,0,10.50,0,3.12,.50,3.12,RIB);
        for(int side=0;side<4;side++){
            face(b,side,0,2.15,2.42,3.8,1.37,.16,CHISEL,FIXED);
            face(b,side,0,5.15,2.42,2.9,1.48,.16,GRATE,FIXED);
            face(b,side,0,9.02,2.25,2.62,1.54,.48,RIB,FIXED);
            int joint=SOUTH+side;
            // Rectangular open bore, not a painted bright rectangle. Centre
            // (out=4.65, y=10.07) remains the physical server muzzle.
            face(b,side,0,9.43,3.35,1.26,.21,2.27,BORE,joint);
            face(b,side,0,10.50,3.35,1.26,.21,2.27,BORE,joint);
            for(double offset:new double[]{-.53,.53})
                face(b,side,offset,9.64,3.35,.2,.86,2.27,BORE,joint);
            for(double out:new double[]{2.91,3.72,4.53}){
                face(b,side,0,9.37,out,1.37,.21,.18,BRONZE,joint);
                face(b,side,0,10.56,out,1.37,.21,.18,BRONZE,joint);
                for(double off:new double[]{-.62,.62})
                    face(b,side,off,9.57,out,.18,.99,.18,BRONZE,joint);
            }
        }
    }

    private static void spire(List<Box> b){
        shaft(b,9,3.35f,CHISEL,ASHLAR);
        box(b,0,9.70,0,4.82,.37,4.82,RIB);
        box(b,0,10.07,0,3.53,.93,3.53,TIMBER);
        for(int side=0;side<4;side++){
            face(b,side,0,1.53,1.69,1.45,5.27,.15,GRATE,FIXED);
            face(b,side,0,7.4,1.70,1.72,1.48,.18,SCALE,FIXED);
            face(b,side,0,10.16,2.25,2.7,.33,.31,BRONZE,FIXED);
            for(double off:new double[]{-1.71,1.71}){
                face(b,side,off,3.62,1.62,.35,5.68,.34,STREAK,FIXED);
                face(b,side,off,10.02,2.14,.36,.83,.44,RIB,FIXED);
            }
        }
    }

    private static void reserve(List<Box> b){
        shaft(b,9,4.56f,SOOT,SCORIA);
        box(b,0,9.84,0,4.76,.31,4.76,ASHLAR);
        box(b,0,10.15,0,3.81,.42,3.81,BRONZE);
        box(b,0,10.57,0,2.7,.43,2.7,BRASS);
        for(int side=0;side<4;side++){
            face(b,side,0,1.05,2.35,3.62,2.27,.29,RIB,FIXED);
            face(b,side,0,3.57,2.27,2.27,4.8,.33,SCALE,FIXED);
            face(b,side,0,4.67,2.44,.74,2.45,.11,BRONZE,FIXED);
            face(b,side,0,5.43,2.44,2.09,.92,.11,BRONZE,FIXED);
            for(double off:new double[]{-1.53,1.53})
                face(b,side,off,8.04,2.30,.54,1.48,.34,BRASS,FIXED);
        }
    }

    private static void box(List<Box> b,double x,double y,double z,double w,double h,double d,int tile){
        b.add(new Box((float)x,(float)y,(float)z,(float)w,(float)h,(float)d,tile,FIXED));
    }
    private static void face(List<Box> b,int side,double off,double y,double out,double w,double h,double d,int tile,int joint){
        float sign=side<2?1:-1;
        b.add(side%2==0?new Box((float)off,(float)y,(float)(sign*out),(float)w,(float)h,(float)d,tile,joint):
                new Box((float)(sign*out),(float)y,(float)off,(float)d,(float)h,(float)w,tile,joint));
    }
}
