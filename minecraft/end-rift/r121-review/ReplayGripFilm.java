package me.copimine.client;
import com.mojang.blaze3d.vertex.PoseStack;import net.minecraft.client.model.player.PlayerModel;import net.minecraft.client.model.geom.*;import net.minecraft.client.model.geom.builders.*;import net.minecraft.world.phys.Vec3;import org.joml.Vector3f;
import java.awt.*;import java.awt.image.*;import java.nio.file.*;import java.util.*;import java.util.List;import java.io.*;import javax.imageio.ImageIO;
import me.copimine.fabric.finalrift.GuardPose;import me.copimine.fabric.*;
/** Server-playback analytical pass: authoritative ticks/players/target anchors, genuine native meshes, source textures. No game files are modified. */
public class ReplayGripFilm extends SpellRenderFilm{
 record Boss(Vec3 p,float yaw,float hp,int cast,int duration,int warning,int recover){}
 record Player(Vec3 p,float hp,int hurt,Vec3 v,float yaw){}
 record Grip(int slot,int target,Vec3 anchor,int stage,int age){}
 record State(boolean hit,boolean held,boolean thrown){}
 record Glow(Vec3 point,String kind,int count,double spread){}
 static class F{Boss b;Map<Integer,Player>p=new HashMap<>();List<Grip>g=new ArrayList<>();Map<Integer,State>c=new HashMap<>();List<Glow>v=new ArrayList<>();}
 static TreeMap<Integer,F> take=new TreeMap<>();static int target,begin,hit,end;
 static double d(String[]a,int i){return Double.parseDouble(a[i]);}static int n(String[]a,int i){return Integer.parseInt(a[i]);}static Vec3 xyz(String[]a,int i){return new Vec3(d(a,i),d(a,i+1),d(a,i+2));}
 static void read(String path)throws Exception{for(String ln:Files.readAllLines(Path.of(path))){var a=ln.split("\t");if(a[0].equals("META")){target=n(a,1);begin=n(a,2);hit=n(a,3);end=n(a,4);continue;}int t=n(a,1);var f=take.computeIfAbsent(t,k->new F());switch(a[0]){
 case "B"->f.b=new Boss(xyz(a,3),(float)d(a,6),(float)d(a,7),n(a,8),n(a,9),n(a,11),n(a,13));
 case "P"->f.p.put(n(a,2),new Player(xyz(a,3),(float)d(a,6),n(a,7),xyz(a,8),(float)d(a,11)));
 case "G"->f.g.add(new Grip(n(a,2),n(a,4),xyz(a,5),n(a,8),n(a,9)));
 case "C"->f.c.put(n(a,2),new State(Boolean.parseBoolean(a[8]),Boolean.parseBoolean(a[9]),Boolean.parseBoolean(a[10])));
 case "V"->f.v.add(new Glow(xyz(a,3),a[2].replace("minecraft:",""),n(a,6),d(a,7)));
 }}}
 static BufferedImage steve,artist,skin;static ModelPart man;static final Map<String,BufferedImage> palette=new HashMap<>();
 static Vec3 renderEye;static void player(Vec3 pos,float yaw){atlas=steve;PoseStack ps=new PoseStack();ps.translate(pos.x,pos.y+1.501,pos.z);ps.mulPose(new org.joml.Matrix4f().rotation(com.mojang.math.Axis.YP.rotationDegrees(180-yaw)));ps.scale(-1,-1,1);
  man.visit(ps,(part,name,idx,cube)->{for(var p:cube.polygons){var vertices=p.vertices();if(vertices.length!=4)continue;V[] vv=new V[4];for(int j=0;j<4;j++){var q=vertices[j];var v=part.pose().transformPosition(new Vector3f(q.worldX(),q.worldY(),q.worldZ()));vv[j]=project(new Vec3(v.x,v.y,v.z),q.u(),q.v());}quad(vv[0],vv[1],vv[2],vv[3],-1,true);}});}
 static void guardian(Vec3 pos,float yaw,ChameleonGuardianGeometry.GuardianPose pose,float hp){atlas=skin;var geo=ChameleonGuardianGeometry.load();
  for(var f:geo.faces(pose,SealSceneGripRenderer.fractureTier(GuardianMotion.appearance(3,hp/1024)))){V[] vs=new V[4];int i=0;for(var q:f.vertices()){Vec3 v=GuardPose.scaled(pos,SealSceneGripRenderer.toWorld(pos,yaw,q),GuardPose.MASS);vs[i++]=project(v,q.u()/128.,q.v()/128.);}quad(vs[0],vs[1],vs[2],vs[3],-1,true);}}
 static V v(ArtistTentacleRig.Corner p){return project(p.p(),p.u(),p.v());}
 static double ease(double d){d=Math.clamp(d,0.,1.);return d*d*(3-2*d);}
 static java.lang.reflect.Method swingMethod;
 @SuppressWarnings("unchecked") static List<SealTentacleStrikePose.Joint> swing(List<SealTentacleStrikePose.Joint> l,int slot,Vec3 aim,double k,double clock,boolean held,Grip h,Player v,double age){
  if(!"1".equals(System.getenv("COPIMINE_REPLAY_SWING")))return LivingGrip.reach(l,slot,aim,k,clock,held);
  try{if(swingMethod==null){swingMethod=Class.forName("me.copimine.client.CompactGripPath").getDeclaredMethod("directed",List.class,int.class,Vec3.class,double.class,double.class,boolean.class,int.class,double.class,Vec3.class,Vec3.class,Vec3.class);swingMethod.setAccessible(true);}
   return (List<SealTentacleStrikePose.Joint>)swingMethod.invoke(null,l,slot,aim,k,clock,held,h.stage(),age,h.anchor(),v==null?null:v.p(),v==null?null:v.v());
  }catch(ReflectiveOperationException e){throw new IllegalStateException("exact native swing unavailable",e);}
 }
 static void rig(Vec3 bp,float yaw,ChameleonGuardianGeometry.GuardianPose pose,F f,F next,double a,int t,double sub){
  atlas=artist;for(int slot=0;slot<4;slot++){var base=SealAscensionLimbs.points(slot,bp,yaw,pose,t+sub,Double.NaN,null,Double.NaN,1);
    List<SealTentacleStrikePose.Joint> l=GuardPose.scale(base,bp,GuardPose.MASS);l=LivingGrip.rest(l,slot,t+sub);
    for(var h:f.g)if(h.slot==slot){var aim=h.anchor.add(0,.84,0);boolean held=h.stage==1||h.stage==3;double elapsed=h.age+sub;
     if(held&&f.p.containsKey(h.target)){var p=f.p.get(h.target);var pp=next.p.getOrDefault(h.target,p);var foot=p.p.lerp(pp.p,sub);if(foot.distanceToSqr(aim)<36)aim=aim.lerp(foot.add(0,1.8*.48,0),ease((a-f.b.warning)/4));}
     if(h.stage==4){var cc=Vec3.ZERO;if(!f.g.isEmpty()){/* selected arena center is from actual fixture */cc=new Vec3(2048.5,72,2048.5);}var to=cc.subtract(aim).multiply(1,0,1).normalize();if("1".equals(System.getenv("COPIMINE_REPLAY_WALL_THROWS"))){var actor=f.p.get(h.target);if(actor!=null&&actor.v.horizontalDistanceSqr()>.025)to=actor.v.multiply(1,0,1).normalize();else if(actor!=null&&actor.p.subtract(aim).horizontalDistanceSqr()>.18)to=actor.p.subtract(aim).multiply(1,0,1).normalize();else to=aim.subtract(cc).multiply(1,0,1).normalize();}aim=aim.add(to.scale(.85+Math.min("1".equals(System.getenv("COPIMINE_REPLAY_SWING_WIDE"))?4.4:3,elapsed*("1".equals(System.getenv("COPIMINE_REPLAY_SWING_WIDE"))?.72:.52)))).add(0,2.35,0);}
     double k=h.stage==0?elapsed/Math.max(1,f.b.warning):held?1:1-elapsed/Math.max(1,f.b.recover*.5);l=LivingGrip.smooth(slot,swing(l,slot,aim,k,t+sub,held,h,f.p.get(h.target),elapsed),t+sub,held||h.stage==4?100:.58);break;}
    var rig=SealAscensionLimbs.artist(slot,l,Math.toRadians(90-yaw),t+sub,Double.NaN,1,1);LastSealTentacleOverhaul.artistQuads(rig,true,(aa,b,c,d)->quad(v(aa),v(b),v(c),v(d),-1,true));
  }}
 static BufferedImage sprite(String kind){if(palette.containsKey(kind))return palette.get(kind);BufferedImage img=null; if(kind.equals("block")&&"1".equals(System.getenv("COPIMINE_REPLAY_WALL_THROWS"))){try(var tx=ReplayGripFilm.class.getResourceAsStream("/assets/minecraft/textures/block/deepslate_bricks.png")){if(tx!=null)img=ImageIO.read(tx);}catch(Exception ignored){}palette.put(kind,img);return img;}try(var is=ReplayGripFilm.class.getResourceAsStream("/assets/minecraft/particles/"+kind+".json")){if(is!=null){var json=com.google.gson.JsonParser.parseReader(new InputStreamReader(is)).getAsJsonObject();var a=json.getAsJsonArray("textures");if(a!=null&&a.size()>0){String n=a.get(Math.max(0,a.size()/2)).getAsString().replace("minecraft:","");try(var tx=ReplayGripFilm.class.getResourceAsStream("/assets/minecraft/textures/particle/"+n+".png")){if(tx!=null)img=ImageIO.read(tx);}}}}catch(Exception ignored){}palette.put(kind,img);return img;}
 static void points(Graphics2D g,int tick,double sub){for(int j=0;j<=4;j++){var f=take.get(tick-j);if(f==null)continue;int i=0;for(var p:f.v){if(p.point.distanceToSqr(renderEye)>("1".equals(System.getenv("COPIMINE_REPLAY_WALL_THROWS"))?72*72:30*30))continue;var tex=sprite(p.kind);if(tex==null)continue;var ran=new Random((tick-j)*75431L+137*i++);for(int k=0;k<Math.min(90,p.count);k++){var off=new Vec3(ran.nextGaussian(),ran.nextGaussian(),ran.nextGaussian()).scale(p.spread);var q=project(p.point.add(off),0,0);int sz=(int)Math.clamp(scale*.11,3,11);g.drawImage(tex,(int)q.x()-sz/2,(int)q.y()-sz/2,sz,sz,null);}}}}
 static void hud(Graphics2D g,int t,F f,Vec3 pos,int slot){var st=f.c.get(target);String tag=t>=hit?"Бросок":st!=null&&st.held?"Удержание":st!=null&&st.hit?"Контакт":"Предупреждение";
  g.setColor(new Color(21,28,37));g.fillRect(0,0,W,54);g.fillRect(0,H-90,W,90);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",1,22));g.drawString("IV  /  Захват кагуне",21,34);g.setFont(new Font("Segoe UI",0,16));g.drawString("Серверный тик "+(t-begin)+"    "+String.format(Locale.ROOT,"%.2f с",(t-begin)/20.),W-222,32);
  g.setFont(new Font("Segoe UI",1,19));g.drawString(tag+"    ·    игрок и босс из записи тестового боя",20,H-60);g.setFont(new Font("Segoe UI",0,15));var p=f.p.get(target);double distance=p.p.distanceTo(f.b.p);g.drawString(String.format(Locale.ROOT,"До босса %.1f блока    ·    Игрок Y %.2f    ·    Импульс после броска: %s",distance,pos.y,t>=hit?String.format(Locale.ROOT,"%.2f / %.2f / %.2f",take.get(hit).p.get(target).v.x,take.get(hit).p.get(target).v.y,take.get(hit).p.get(target).v.z):"—"),20,H-35);
  g.setColor(new Color(185,205,216));g.drawString("Разбор траектории. Декорации и звуковая дорожка отключены. Малые частицы показаны по серверным пакетам.",20,H-12);}
 public static void main(String[] args)throws Exception{read(args[0]);var code=take.get(hit);if(code==null||!code.c.get(target).thrown)throw new IOException("actual verified throw required");
  steve=ImageIO.read(ReplayGripFilm.class.getResourceAsStream("/assets/minecraft/textures/entity/player/wide/steve.png"));artist=tex("end_rift_tentacle_hd");int appearance=GuardianMotion.appearance(3,code.b.hp/1024);skin=tex("end_rift_user_boss_stage"+appearance);man=LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE,false),64,64).bakeRoot();
  // Fixed camera including full chosen player's captured path plus the boss, never chase a moving keyframe.
  double x0=1e9,x1=-x0,y0=x0,y1=x1;for(var f:take.values())if(f.b!=null&&f.p.containsKey(target)){Vec3 b=f.b.p,p=f.p.get(target).p;var pts=new ArrayList<Vec3>(List.of(b,b.add(0,8.5,0),p,p.add(0,2.15,0)));for(var h:f.g){var q=f.p.get(h.target);if(q!=null){pts.add(q.p);pts.add(q.p.add(0,2.15,0));}pts.add(h.anchor);}for(Vec3 z:pts){x0=Math.min(x0,z.dot(R));x1=Math.max(x1,z.dot(R));y0=Math.min(y0,z.dot(U));y1=Math.max(y1,z.dot(U));}}double u0=(x0+x1)/2,u1=(y0+y1)/2,du=R.dot(U),det=R.lengthSqr()*U.lengthSqr()-du*du;var off=R.scale((u0*U.lengthSqr()-u1*du)/det).add(U.scale((u1*R.lengthSqr()-u0*du)/det));cx=off.x;cy=off.y;cz=off.z;scale=Math.min(740/Math.max(10,x1-x0),319/Math.max(8,y1-y0));baseline=252;
  screen=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();depth=new float[W*H];byte[] bytes=new byte[W*H*3];int nf=(end-begin)*3/2;
  var proc=new ProcessBuilder(args[2],"-n","-loglevel","error","-f","rawvideo","-pix_fmt","bgr24","-s",W+"x"+H,"-r","30","-i","pipe:0","-an","-c:v","libx264","-preset","veryfast","-crf","17","-pix_fmt","yuv420p","-movflags","+faststart",args[1]).redirectError(ProcessBuilder.Redirect.INHERIT).start();
  try(var stream=new BufferedOutputStream(proc.getOutputStream(),1<<20)){for(int i=0;i<nf;i++){double tt=begin+i*2./3.;int t=(int)Math.floor(tt);double sub=tt-t;var f=take.floorEntry(t).getValue();var next=take.getOrDefault(t+1,f);if(f.b==null||next.b==null)throw new IOException("missing B");var a=f.p.get(target);var b=next.p.getOrDefault(target,a);Vec3 bp=f.b.p.lerp(next.b.p,sub),pp=a.p.lerp(b.p,sub);float yaw=f.b.yaw;renderEye=pp;
   Arrays.fill(screen,0x354351);Arrays.fill(depth,Float.NEGATIVE_INFINITY);var g=canvas.createGraphics();g.setColor(new Color(65,81,91));int x=(int)bp.x,z=(int)bp.z;for(int j=-20;j<=20;j++){line(g,new Vec3(x+j,72,z-20),new Vec3(x+j,72,z+20));line(g,new Vec3(x-20,72,z+j),new Vec3(x+20,72,z+j));}g.dispose();
   int age=Math.max(0,t-begin-5);var pose=PhaseFourMotion.sample(f.b.cast,age+(float)sub,Math.max(1,f.b.duration),(float)tt,0);guardian(bp,yaw,pose,f.b.hp);rig(bp,yaw,pose,f,next,age,t,sub);for(var e:f.p.entrySet()){var v=e.getValue();player(v.p.lerp(next.p.getOrDefault(e.getKey(),v).p,sub),v.yaw);}
   g=canvas.createGraphics();points(g,t,sub);hud(g,t,f,pp,0);g.dispose();
   for(int px=0,j=0;px<screen.length;px++){int rgb=screen[px];bytes[j++]=(byte)rgb;bytes[j++]=(byte)(rgb>>>8);bytes[j++]=(byte)(rgb>>>16);}stream.write(bytes);}
  }if(proc.waitFor()!=0)throw new IOException("encoder");System.out.println("SERVER_REPLAY_RENDER actual target "+target+" native source tick "+hit+" "+nf+" frames");}
}

