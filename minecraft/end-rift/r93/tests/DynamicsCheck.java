package me.copimine.fabric.event;
import java.util.*;
import net.minecraft.world.phys.*;
public final class DynamicsCheck {
 static void require(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  var arena=new ArenaConfig("minecraft:overworld",.5,72,.5,26,0,72,0);
  var origin=new net.minecraft.core.BlockPos(27,72,-10);
  var candidate=EchoReleaseSite.project(origin,arena);
  require(arena.distanceSqr(candidate.getX()+.5,candidate.getZ()+.5)<23.3*23.3);
  for(int angle=0;angle<360;angle++){
    double a=Math.toRadians(angle);
    var seed=EchoReleaseSite.project(net.minecraft.core.BlockPos.containing(30*Math.cos(a),74,30*Math.sin(a)),arena);
    require(seed.getY()==72&&arena.distanceSqr(seed.getX()+.5,seed.getZ()+.5)<23.3*23.3);
    require(EchoReleaseSite.project(seed,arena).equals(seed));
  }
  System.out.println("VII_RELEASE_SITE PASS exactCorpse=true radial=360");
  Vec3 at=Vec3.ZERO,old=new Vec3(-1.45,0,-.46),player=new Vec3(0,0,4);
  require(EchoTacticalRead.intercept(old,at,player,new Vec3(.22,0,0),.2,true).equals(old));
  for(int dir:new int[]{-1,1}){
   var next=EchoTacticalRead.intercept(old,at,player,new Vec3(.24*dir,0,.09),.9,true);
   require(next.x*dir>1&&next.length()<1.61);
  }
  var interval=me.copimine.fabric.RamRhythm.class.getDeclaredMethod("interval",int.class);
  interval.setAccessible(true);
  for(int i=0;i<5;i++)require((int)interval.invoke(null,i)==360+60*i);
  double ratio=Class.forName("me.copimine.fabric.finalrift.GuardPose",false,DynamicsCheck.class.getClassLoader()).getDeclaredField("MASS").getDouble(null);
  require(ratio>=1.75);
  var chain=new ChainDynamics();
  for(int i=0;i<640;i++){
   Vec3 a=new Vec3(0,4,.4*Math.sin(i*.07)), b=new Vec3(10,3+Math.sin(i*.09),6*Math.cos(i*.11));
   if(i%70==20)chain.whipImpulse(new Vec3(0,1,.3),1.2);
   if(i%70==40)chain.recoilImpulse(new Vec3(-1,.3,0),.9);
   chain.solve(a,b,.8,.25,i,null);
   var p=chain.fixedLinks();
   require(p.size()>3 && p.getFirst().distanceTo(a)<.001 && p.getLast().distanceTo(b)<.001);
   for(var v:p)require(ChainDynamics.finite(v));
  }
  var past=List.of(new Vec3(0,1,0),new Vec3(10,1,0));
  var next=List.of(new Vec3(0,1,7),new Vec3(10,1,7));
  for(int i=0;i<=70;i++)require(ChainDynamics.swept(past,next,new AABB(4,.3,i*.1-.3,4.6,2,i*.1+.3)));
  require(!ChainDynamics.swept(past,next,new AABB(4,.3,8,4.6,2,9)));
  System.out.println("DYNAMICS PASS ratio="+ratio+" ram=18..30s pinned=640 swept=71 negativeControl=true");
 }
}
