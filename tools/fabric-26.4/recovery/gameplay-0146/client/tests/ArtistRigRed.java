package me.copimine.client;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
public final class ArtistRigRed {
 public static void main(String[] args) {
    var uv=new ArrayList<List<Double>>();
    LastSealLimbMesh.emit(new LastSealLimbMesh.Input(21,1,.92,3,1,6,new Vec3(3,2,1),20,900),
         (a,b,c,d,u0,v0,u1,v1,t)->uv.add(List.of(u0,v0,u1,v1)));
    if(uv.size()!=SealSceneKaguneMesh.faces().size())
      throw new AssertionError("current Last Seal world limb ignores 36 authored cube faces and uses tube UV");
 }
}
