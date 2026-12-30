package me.copimine.fabric.event;
import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;import me.copimine.fabric.RiftMobs.Guardian;
final class CompactLanding{
 static Vec3 ifOccupied(Vec3 anchor,ServerLevel w,Guardian g){if(!SealSceneDirector.occupied(w,g,anchor))return anchor;
 var a=RiftService.get().bossArena();if(a==null||(a.radius()!=34&&!CompactArena41.exact(a)))return anchor;
 for(double r=1;r<=5;r+=.5)for(int j=0;j<24;j++){double th=j*Math.PI/12;Vec3 p=anchor.add(r*Math.cos(th),0,r*Math.sin(th));if(a.distanceSqr(p.x,p.z)>Math.pow(a.radius()-2,2))continue;
 if(SealSceneDirector.floorSupport(w,g,p)&&SealSceneDirector.clearBody(w,g,p)&&!SealSceneDirector.occupied(w,g,p)&&SealSceneDirector.clearPath(w,g,g.position(),p)){if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_CLEAR_LANDING "+anchor+" -> "+p);return p;}}return anchor;}
}