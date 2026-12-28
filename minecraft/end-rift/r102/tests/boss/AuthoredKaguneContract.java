package me.copimine.client;
import java.util.*;
import java.util.zip.CRC32;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.nio.file.*;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.*;
import me.copimine.fabric.finalrift.GuardPose;
/** Uses the captured edition's actual loader, UVs, actual torso sockets, actual motion rails and clip sampler.
 * Mesh output is a diagnostic asset preview, NOT a recording of a player in Minecraft. */
public final class AuthoredKaguneContract{
 static final Vec3 O=Vec3.ZERO;static int frames,faces;static long[] trans=new long[4];
 static void ensure(boolean b,String m){if(!b)throw new AssertionError(m);}
 static List<ArtistTentacleRig.Corner> collect(ArtistTentacleRig.Rig rig,boolean detailed) {
  var corners=new ArrayList<ArtistTentacleRig.Corner>();
  LastSealTentacleOverhaul.artistQuads(rig,detailed,(a,b,c,d)->Collections.addAll(corners,a,b,c,d));return corners;
 }
 static long checksum(List<ArtistTentacleRig.Corner>x){CRC32 c=new CRC32();for(var p:x){ensure(Double.isFinite(p.p().lengthSqr())&&p.u()>=-.00001&&p.v()>=-.00001&&p.u()<=1.00001&&p.v()<=1.00001,"finite/UV");String s=p.p()+"/"+p.u()+"/"+p.v()+";";c.update(s.getBytes(StandardCharsets.UTF_8));}return c.getValue();}
 static void write(Path file,List<ArtistTentacleRig.Corner>x)throws Exception{try(var buf=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))){buf.writeInt(x.size());for(var p:x){buf.writeFloat((float)p.p().x);buf.writeFloat((float)p.p().y);buf.writeFloat((float)p.p().z);buf.writeFloat(p.u());buf.writeFloat(p.v());}}}
 static Vec3 vec(SealTentacleStrikePose.Joint j){return new Vec3(j.x(),j.y(),j.z());}
 public static void main(String[] args)throws Exception{
  var out=Path.of(args[0]);Files.createDirectories(out);
  var model=SealSceneKaguneMesh.faces();ensure(model.size()==36,"36 authored faces, got "+model.size());
  var src=new ArrayList<ArtistTentacleRig.Corner>();for(var face:model)for(var v:face.vertices())src.add(new ArtistTentacleRig.Corner(v.source(),v.u(),v.v()));write(out.resolve("source-rest.mesh"),src);
  ensure(KaguneArtistClips.count()==12,"12 clips");ensure(SealAscensionLimbs.LIMBS==245 && SealAscensionLimbs.growth(Double.NaN,3)==1 && SealAscensionLimbs.growth(Double.NaN,4)==0,"four functioning slots, old emergence age");
  for(String name:new String[]{"idle","emerge","telegraph_grab","grab_success","hold","trow","grab_miss","hurt","death","retract","spawn_under_player","shield_channel"}) ensure(KaguneArtistClips.duration(name)>0,name);
  var pose=ChameleonGuardianGeometry.GuardianPose.identity();
  double maxSocket=0;var distinct=new HashSet<String>();
  for(int slot=0;slot<4;slot++){
   Vec3 socket=SealAscensionLimbs.root(slot,O,0,pose); distinct.add(socket.toString());
   var side=SealAscensionLimbs.side(slot);var attack=new SealBodySweepFrame(11,17,100,15,SealBodySweepFrame.START,"minecraft:overworld",0,0,0,.7,side);
   for(int t=0;t<=100;t++){
    double age=t*.5;boolean signed=SealAscensionLimbs.signed(slot,attack);double animAge=(signed?age:Double.NaN);
    var motion=SealAscensionLimbs.points(slot,O,0,pose,80+age,Double.NaN,attack,age,1);
    var rest=SealAscensionLimbs.points(slot,O,0,pose,80+age,Double.NaN,null,Double.NaN,1);
    ensure(!rest.isEmpty()&&!motion.isEmpty(),"missing rails");
    maxSocket=Math.max(maxSocket,vec(motion.getFirst()).distanceTo(socket));maxSocket=Math.max(maxSocket,vec(rest.getFirst()).distanceTo(socket));
    var scaled=GuardPose.scale(motion,O,GuardPose.MASS);
    var rig=SealAscensionLimbs.artist(slot,scaled,Math.toRadians(90),80+age,animAge,1,1);
    var idle=SealAscensionLimbs.artist(slot,GuardPose.scale(rest,O,GuardPose.MASS),Math.toRadians(90),80+age,Double.NaN,1,1);
    var c=collect(rig,true);var ci=collect(idle,true);ensure(!c.isEmpty()&&!ci.isEmpty(),"active visible rail slots");
    var nativeModel=new ArrayList<ArtistTentacleRig.Corner>();ArtistTentacleRig.emit(rig,true,(a,b,cc,d)->Collections.addAll(nativeModel,a,b,cc,d));ensure(c.equals(nativeModel),"unexpected visible geometry over authored mesh");
    long sum=checksum(c);if(t==0)trans[slot]=sum;else if(t==100)ensure(sum!=trans[slot],"frozen motion "+slot);
    if(slot==0&&(t==0||t==26||t==50))write(out.resolve(t==0?"idle.mesh":t==26?"wind.mesh":"strike.mesh"),t==0?ci:c);
    frames++;faces+=c.size()/4;
   }
   for(double age:new double[]{0,64,100,200,244})ensure(SealAscensionLimbs.growth(age,slot)==0,"growth early "+age);
  }
  ensure(distinct.size()==4&&maxSocket<.00001,"shoulders disconnected "+maxSocket);
  var grab=new LastSealLimbMesh.Input(21,1,.6,1,0,5,new Vec3(3.2,1.3,1.8),80,20);var clip=new HashSet<String>();for(int s=0;s<6;s++)for(double stageAge:new double[]{2,8,16}){
    var state=ArtistTentacleRig.bodyClip(21,s,34,stageAge,1,1);clip.add(state.name());
    var gr=ArtistTentacleRig.ordinary(grab,s,34,stageAge);var c=collect(gr,true);ensure(!c.isEmpty(),"missing "+state);if(s==2 && stageAge==8)write(out.resolve("hold.mesh"),c);if(s==3 && stageAge==2) write(out.resolve("throw.mesh"),c);
  }ensure(clip.containsAll(List.of("telegraph_grab","grab_success","hold","trow","grab_miss")),"clips "+clip);
  System.out.printf(Locale.ROOT,"R104H_ARTIST frames=%d sourceFaces=%d nUV=%d clippedFaces=%d distinctSockets=%d firstRailToTorsoMax=%.8f availableClips=%d grabStates=%s%n",frames,model.size(),src.size(),faces,distinct.size(),maxSocket,KaguneArtistClips.count(),clip);
 }
}
