package me.copimine.client;

import java.util.*;
import me.copimine.fabric.waves12.FocusMaterial;
import me.copimine.fabric.waves12.WatcherDeathVisibility;
import net.minecraft.world.phys.Vec3;

public final class EarlyWaveMeshContract {
    private static void must(boolean v,String m){if(!v)throw new AssertionError(m);}
    private static double distanceToAxis(Vec3 p,Vec3 start,Vec3 axis){return p.subtract(start).cross(axis).length();}
    private static int thread(Vec3 a,Vec3 b,int stage,int detail){
        var normal=b.subtract(a).normalize();int[] n={0};
        CarrierThreadMesh.emit(a,b,FocusMaterial.rgb(stage),3.0,10,detail,(p,q,r,s,mat,tint)->{
            must(q.subtract(p).cross(r.subtract(p)).lengthSqr()>1e-10,"degenerate line body");
            for(var k:List.of(p,q,r,s)){
                must(Double.isFinite(k.x)&&Double.isFinite(k.y)&&Double.isFinite(k.z),"nonfinite vertex");
                must(distanceToAxis(k,a,normal)<.09,"escaped the carrier thread");
            }
            must((tint>>>24)>0&&(tint>>>24)<150,"flashing beam");
            n[0]++;
        });
        return n[0];
    }
    private static int ash(double[] air,double age,boolean low){
        int[] n={0};Vec3 at=new Vec3(204800.1,81.0,-204800.1);
        RuptureAshMesh.emit((p,q,r,s,mat,tint,soft)->{
            must(q.subtract(p).cross(r.subtract(p)).lengthSqr()>1e-12,"degenerate ash face");
            must((tint>>>24)<=81,"burst opacity exceeds authored quiet ceiling");
            for(var k:List.of(p,q,r,s)){
                must(Math.hypot(k.x-at.x,k.z-at.z)<=4.6&&!Double.isNaN(k.y),"unbounded ash");
                must(Math.abs(k.y-at.y)<.38,"vertical ash spike");
            }
            n[0]++;
        },air,at,1234567L,2,age,low);
        return n[0];
    }
    public static void main(String[] args){
        Vec3 a=new Vec3(0,2,.8), b=new Vec3(34,2,8);
        must(thread(a,b,0,2)>0,"no dormant beam");
        must(thread(a,b,4,2)>thread(a,b,0,2),"missing confirmed knots");
        must(thread(a,b,4,2)<=105 && thread(a,b,4,0)<thread(a,b,4,2),"far LOD budget ignored");
        must(thread(Vec3.ZERO,new Vec3(0,6,0),3,2)>0,"vertical ribbon undefined");
        must(thread(a,a,0,2)==0,"self thread must be omitted");
        double[] open=new double[28]; Arrays.fill(open,7d);
        must(ash(open,13,false)>ash(open,13,true)&&ash(open,13,true)>0,"no ash LOD");
        must(ash(open,4,false)==0&&ash(open,28,false)==0,"uncoupled effect outside rupture phase");
        must(ash(new double[28],13,false)==0,"visual crosses a blocked aperture");
        must(!WatcherDeathVisibility.mayHide(2,2,true)&&!WatcherDeathVisibility.mayHide(2,3,false)&&WatcherDeathVisibility.mayHide(2,3,true),"native corpse concealed without compatible scene");
        long old=67108933; float partial=.625f;
        must((double)((float)old+partial)!=(double)old+partial,"fixture must exhibit shipped float error");
        must(FocusMaterial.visualClock(old,partial)==(double)old+partial,"long-world render clock loses sub-tick precision");
        for(int stage=0;stage<=4;stage++)must(FocusMaterial.decode(FocusMaterial.rgb(stage))==stage,"palette/authority drift");
        System.out.println("WAVES12_MESH_PASS finite=true bounds=true noFlashes=true clipped=true privateStages=true matureWorldClock=true");
    }
}
