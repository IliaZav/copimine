package me.copimine.client;

import me.copimine.fabric.GuardianGeyserFrame;
import me.copimine.fabric.event.GeyserGalleryServerFixture;
import me.copimine.fabric.event.GeyserGalleryServerFixture.Geometry;

import java.util.List;
import java.util.Locale;

public final class GeyserMeshGallery {
    private static void frame(int id,int kind,int state,int age,Geometry geometry){
        var cells=geometry.cells();
        var frame=new GuardianGeyserFrame(1,kind+1,(byte)kind,(byte)state,
                age,geometry.warning(),geometry.life(),"minecraft:overworld",cells);
        var plan=GuardianGeyserMesh.plan(cells,kind);
        for(var f:GuardianGeyserMesh.sample(plan,frame,age+.33,false,new GuardianGeyserMesh.P(0,4,0),c->true)){
            System.out.printf(Locale.ROOT,"%d,%d,%08x,%d,%d",id,f.tile(),f.color(),f.translucent()?1:0,f.rotation());
            for(var p:List.of(f.a(),f.b(),f.c(),f.d()))System.out.printf(Locale.ROOT,",%.6f,%.6f,%.6f",p.x(),p.y(),p.z());
            System.out.println();
        }
    }
    public static void main(String[] args){
        for(int kind=0;kind<3;kind++){
            var geometry=GeyserGalleryServerFixture.make(kind);
            frame(kind*2,kind,0,geometry.warning()-2,geometry);
            frame(kind*2+1,kind,1,geometry.warning()+new int[]{7,15,12}[kind],geometry);
        }
    }
}
