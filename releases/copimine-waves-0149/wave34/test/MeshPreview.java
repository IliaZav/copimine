package me.copimine.client;

import me.copimine.fabric.WaveFourFrame;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public final class MeshPreview {
    static void vertex(Vec3 p,double u,double v) {
        System.out.printf(java.util.Locale.ROOT," %.7f,%.7f,%.7f,%.7f,%.7f",p.x,p.y,p.z,u,v);
    }
    static void p3(WaveThreePortalMesh.V v){vertex(v.p(),v.u(),v.v());}
    static void portal(String title,int index,int mode,int ticks,int hold,int flags) {
        var faces=WaveThreePortalMesh.sample(mode,index,1234567L,ticks,hold,flags,4,false,(x,z)->0d,Vec3.ZERO,0);
        if(faces.isEmpty()||faces.size()>820)throw new AssertionError("bad portal primitive count "+faces.size());
        System.out.println("@"+title+" p");
        for(var f:faces){
            System.out.printf("%d %08x %d",f.layer(),f.tint(),f.emissive()?1:0);
            p3(f.a());p3(f.b());p3(f.c());p3(f.d());System.out.println();
        }
    }
    static void obelisk(String title,int phase,int age,boolean shot,boolean reflected,boolean low) {
        var tower = new WaveFourFrame.Tower(0,3,(byte)phase,age,age,0,0,0,14f,1234567L);
        List<WaveFourFrame.Orb> orbs=shot?List.of(new WaveFourFrame.Orb(34,0,reflected,5,1.18,2.38,1.5,.44f,.13f,.19f)):List.of();
        var out=WaveFourObeliskMesh.sample(new WaveFourFrame(1,1,1,(byte)1,List.of(tower),orbs,List.of()),
            .45,low,new Vec3(8,4,12),new WaveFourObeliskMesh.Space(){
                public boolean visible(Vec3 p,double range){return true;} public boolean clear(Vec3 a,Vec3 b){return true;}
            },orb->new Vec3(orb.x(),orb.y(),orb.z()));
        if(out.faces().isEmpty()||out.orbs()!=(shot?1:0)||out.faces().size()>(low?1060:1800))throw new AssertionError("bad obelisk faces "+out);
        System.out.println("@"+title+" o");
        for(var f:out.faces()){
            float u=WaveFourObeliskMesh.u(f.tile(),false),v=WaveFourObeliskMesh.v(f.tile(),false);
            float U=WaveFourObeliskMesh.u(f.tile(),true),V=WaveFourObeliskMesh.v(f.tile(),true);
            System.out.printf("%d %08x %d",f.layer(),f.rgba(),f.layer()!=0?1:0);
            vertex(f.a(),u,v);vertex(f.b(),U,v);vertex(f.c(),U,V);vertex(f.d(),u,V);System.out.println();
        }
    }
    public static void main(String[] args) {
        portal("Opening",0,1,16,0,0);
        portal("Active",1,2,70,43,1);
        portal("Closing",2,4,21,100,0);
        obelisk("Idle",0,8,false,false,false);
        obelisk("Charge",1,15,true,false,false);
        obelisk("Reflected",2,2,true,true,true);
    }
}
