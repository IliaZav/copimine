package me.copimine.client;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.*;
/** Negative contracts enforce previous, rejected visual layers cannot return from older frames. */
public final class AppendageVisibilityContract {
 static final Vec3 O=new Vec3(0,72,0);static int faces;
 static final SealSceneMesh.Sink S=(a,b,c,d,base,color,em)->faces++;
 static ArenaFrame phase(int p,int id,int tick,int engaged,boolean legacy){return new ArenaFrame(123,900+tick,"minecraft:overworld",10,p,id,tick,240,64,3,engaged,O,58,legacy?List.of(O):List.of(),legacy?0:-1,legacy?5:0);}
 static void reset(){faces=0;}
 static void zero(String source){if(faces!=0)throw new AssertionError(source+" emitted "+faces);}
 public static void main(String[] args){
  int checks=0;for(int p=0;p<4;p++)for(int id:new int[]{0,5,8,12,16,27,28,29,30})for(int tick:new int[]{0,32,64,94,129}){
   var f=phase(p,id,tick,100,true);reset();
   GuardianRegalia.emit(S,f,O,0,4,.5,1);GuardianRegalia.keystones(S,O,58,40,tick,1);
   Meridian.emit(S,O,58,40,tick,1,1,3,.8);AstralVault.horizonCrown(S,O,58,tick,3,1);
   AstralVault.architecture(S,O,58,40,tick,1,3,1,1);AstralVault.surge(S,f,O,.5,1);
   InfernalCourt.cast(S,f,O,0,5,.5,1);InfernalCourt.furnace(S,f,.5,1);InfernalCourt.coronation(S,f,tick,1);InfernalCourt.eclipse(S,O,58,40,tick,1);
   FinaleCoda.emit(S,null,tick,null,1);zero("rejected overlay");reset();AstralVault.body(S,f,O,0,4,.5,tick,1);
   if(p<3||id==16)zero("early mantle/body");else if(faces==0)throw new AssertionError("approved IV mantle missing");checks++;}
  reset();var overlap=phase(2,27,85,100,false);InfernalCourt.shackles(S,overlap,O,0,85,1);if(faces==0)throw new AssertionError("genuine wall-chain contact missing");
  reset();var plain=phase(3,0,0,VaultSector.HIT,false);Sovereign.sectors(S,plain,0,1);int expected=faces;if(expected==0)throw new AssertionError("sector hazard invisible");
  reset();Sovereign.sectors(S,phase(3,0,0,VaultSector.HIT,true),0,1);if(faces!=expected)throw new AssertionError("stale pickup suppressed hazard");
  reset();RiftVisuals.drawRibs(S,77,0,0,112,58,40,me.copimine.fabric.SealSceneTimeline.impact(2)+22,false,0,1,1);if(faces==0)throw new AssertionError("section collapse debris missing");
  reset();RiftVisuals.drawRibs(S,77,0,0,112,58,40,280,true,0,1,1);zero("floating ribs");
  int clockSamples=0;
  for(int fps:new int[]{2,4,10,20,60}){
   var clock=new SealSceneCameraClock();long ns=2_000_000_000L;double nextFrame=0;
   for(int a=0;a<551;a++){long now=ns+a*50_000_000L;
    if((a&3)==0)clock.accept(new me.copimine.fabric.SealSceneFrame(4,8,19000+a,a,13,me.copimine.fabric.SealSceneFrame.ACTIVE,true,2048.5,72,2048.5,34,112,12,2040,72,2050,86.5,2048.5,72,2048.5,false,2),now);
    if(a+.0001>=nextFrame){double val=clock.step(now);if(a>12&&Math.abs(val-a)>7.1)throw new AssertionError("clock drift fps="+fps+" a="+a+" render="+val);nextFrame+=20./fps;clockSamples++;}
   }
   if(clock.step(ns+552*50_000_000L+2_000_000_000L)!=-1.)throw new AssertionError("stale camera");
  }
  System.out.println("R104_CAMERA genuine clock packet/display rates samples="+clockSamples+" maxAllowed=7.1t staleGuard=true");
  System.out.println("R104_MESH phases-and-casts="+checks+" rejected-overlay-faces=0, III-chain-contact=true IV-mantle=true real-collapse=true stale-seal-does-not-cancel-sector=true");
 }
}