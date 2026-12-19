package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBatteryWarning;
import me.copimine.fabric.SiegeSentinelFlight;
import me.copimine.fabric.SiegeVisualFrame;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class SiegeTellMeshContract {
    record Vertex(Vec3 pos,int color){}
    static List<Vertex> capture(Direction face,int color,int lod,boolean refreshed,Vec3 impact,Vec3 camera){
        int travel=color==SiegeBatteryWarning.CANNON_COLOR?32:48;
        int span=travel+(refreshed?0:SiegeBatteryWarning.WINDUP);
        double age=refreshed?8:SiegeBatteryWarning.WINDUP+8;
        var vertices=new ArrayList<Vertex>();
        var packet=new Protocol.Fx(Protocol.Fx.RING,impact.x,impact.y,impact.z,3,face.ordinal(),travel,color,span,"siege_warning:42:91");
        RiftSpellGeometry.emit(packet,age,camera,lod,(a,b,c,d,material,paint)->{
            require(b.subtract(a).cross(c.subtract(a)).lengthSqr()>1e-10,"degenerate face");
            for(var p:List.of(a,b,c,d))vertices.add(new Vertex(p,paint));
        });
        return List.copyOf(vertices);
    }
    static void require(boolean passed,String why){ if(!passed)throw new AssertionError(why); }
    public static void verify(){
        for(var face:Direction.values())for(int lod=0;lod<3;lod++){
            var axis=new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());
            for(int color:new int[]{SiegeBatteryWarning.CANNON_COLOR,SiegeBatteryWarning.MORTAR_COLOR}){
                var old=capture(face,color,lod,false,Vec3.ZERO,Vec3.ZERO);
                var renewed=capture(face,color,lod,true,Vec3.ZERO,Vec3.ZERO);
                require(old.equals(renewed),"reissuing the same contact causes a visual pop");
                require(old.size()>150&&old.size()<440,"unexpected warning geometry budget "+old.size());
                double maxRadius=0;
                for(var v:old){ double h=v.pos.dot(axis);double radius=v.pos.subtract(axis.scale(h)).length();
                    require(h>=0&&h<.40,"tell goes through its actual floor/wall/ceiling side");
                    require(radius<=3+1e-7,"tell protrudes beyond native impact radius");maxRadius=Math.max(maxRadius,radius);
                }
                require(maxRadius>2.998,"native impact boundary not drawn");
                var offset=new Vec3(1_000_000.5,-63.25,-1_000_000.2);
                var shifted=capture(face,color,lod,false,offset,offset);
                require(shifted.size()==old.size(),"far arena geometry changed");
                for(int i=0;i<old.size();i++)require(old.get(i).pos.distanceToSqr(shifted.get(i).pos)<1e-12,"camera-origin geometry drift");
            }
            var mortar=capture(face,SiegeBatteryWarning.MORTAR_COLOR,lod,false,Vec3.ZERO,Vec3.ZERO);
            var cannon=capture(face,SiegeBatteryWarning.CANNON_COLOR,lod,false,Vec3.ZERO,Vec3.ZERO);
            double highMortar=mortar.stream().mapToDouble(v->v.pos.dot(axis)).max().orElseThrow();
            double highCannon=cannon.stream().mapToDouble(v->v.pos.dot(axis)).max().orElseThrow();
            require(!mortar.stream().map(Vertex::pos).toList().equals(cannon.stream().map(Vertex::pos).toList())
                    && highCannon-highMortar>.025,"mortar and cannon use the same silhouette");
        }
        for(boolean fan:new boolean[]{false,true}){
            var launch=SiegeSentinelFlight.lock(new Vec3(0,4,0),new Vec3(14,1,1),fan);
            var warning=SiegeVisualFrame.sentinelWarning(42,0,launch,64,3);
            var vertices=new ArrayList<Vec3>();
            RiftSpellGeometry.emit(warning,1,Vec3.ZERO,2,(a,b,c,d,material,paint)->vertices.addAll(List.of(a,b,c,d)));
            require(!vertices.isEmpty(),"current tower archer trajectory tell was not preserved");
        }
    }
    public static void main(String[] args){verify();System.out.println("SIEGE_W6_TELL_MESH_PASS distinctWeapons=true oneSided=6 noOverdrawBeyondRadius=true rerenderContinuous=true worldOriginStable=true lod=3");}
}
