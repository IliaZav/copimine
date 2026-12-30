package me.copimine.client;
import java.nio.file.*;import java.util.*;import me.copimine.fabric.finalrift.GuardPose;import net.minecraft.world.phys.Vec3;
/** Trace an actual authored lower-hand face through clip 5, not a guessed hand origin. */
public class BakePalm{
 static Vec3 center(ChameleonGuardianGeometry.Face f){Vec3 p=Vec3.ZERO;for(var q:f.vertices())p=p.add(GuardPose.scaled(Vec3.ZERO,SealSceneGripRenderer.toWorld(Vec3.ZERO,0,q),GuardPose.MASS));return p.scale(.25);}
 public static void main(String[] args)throws Exception{
 var geo=ChameleonGuardianGeometry.load();var idle=GuardianMotion.stance(3,0);
 var sb=new StringBuilder("package me.copimine.fabric.event;\nfinal class BakedPalm{static final double[][] XYZ={\n");
 var faces=geo.faces(idle,3);var id=faces.stream().filter(f->f.boneName().equals("right_hand_low")).min(Comparator.comparingDouble(f->center(f).y)).orElseThrow();
 System.out.println("authored hand "+id.boneName()+"/"+id.cubeIndex()+"/"+id.faceName()+" rest "+center(id));
 if(args.length>1){for(double[] target:new double[][]{{0,1.35,2.7},{0,3.8,2.7}}){double[] angle={0,0,0,0,0,0};double best=1e6;
 for(int step:new int[]{15,10,6,3,1})for(int rep=0;rep<12;rep++){boolean improved=false;for(int j=0;j<6;j++){double o=angle[j],v=o;for(int sign:new int[]{-1,1}){angle[j]=o+sign*step;if(Math.abs(angle[j])>(j<2?58:85))continue;var ps=CompactHandMotion.pose(angle);var f=geo.faces(ps,3).stream().filter(a->a.boneName().equals(id.boneName())&&a.cubeIndex()==id.cubeIndex()&&a.faceName().equals(id.faceName())).findFirst().orElseThrow();double score=center(f).distanceToSqr(new Vec3(target[0],target[1],target[2]));for(double aa:angle)score+=aa*aa*.000015;if(score<best){best=score;improved=true;v=angle[j];}}angle[j]=v;}if(!improved)break;}
 System.out.println("SOLVED "+Arrays.toString(angle)+" error="+best);}return;}
 for(int t=0;t<=100;t++){
  var pose=CompactHandMotion.frame((float)t);var f=geo.faces(pose,3).stream().filter(a->a.boneName().equals(id.boneName())&&a.cubeIndex()==id.cubeIndex()&&a.faceName().equals(id.faceName())).findFirst().orElseThrow();
  Vec3 v=center(f);if(t%10==0)System.out.println(t+" "+v);sb.append(String.format(Locale.ROOT,"{%.6f,%.6f,%.6f},%n",v.x,v.y,v.z));
 }sb.append("}; private BakedPalm(){} }\n");Files.writeString(Path.of(args[0]),sb.toString());}
}
