package me.copimine.client;
import java.awt.*;import java.awt.image.*;import java.io.*;import java.nio.file.*;import java.util.*;import java.util.List;import javax.imageio.ImageIO;
import me.copimine.fabric.*;import net.minecraft.client.model.geom.builders.*;import net.minecraft.client.model.player.PlayerModel;import net.minecraft.world.phys.Vec3;
/** Playback of actual V2 packet, native actor coordinates and shipped artist mesh/physics. */
public class GiantNativeReplay extends ReplayGripFilm{
 static BufferedImage ground,giantTex;static SealTentacleStrikeFrame frame;static Vec3 center;static int start;static double radius;
 static Vec3 p(double x,double y,double z){return new Vec3(x,y,z);}
 static void floor(){
  atlas=ground;
  int minX=(int)Math.floor(center.x-radius),minZ=(int)Math.floor(center.z-radius);
  for(int x=minX;x<=center.x+radius;x++)for(int z=minZ;z<=center.z+radius;z++){
   Vec3 a=p(x,frame.y(),z);var q=project(a,0,0);if(q.x()<-40||q.x()>W+40||q.y()<-40||q.y()>H+40)continue;
   quad(project(a,0,0),project(a.add(1,0,0),1,0),project(a.add(1,0,1),1,1),project(a.add(0,0,1),0,1),-1,true);
  }
 }
 static void camera(double age){
    Vec3 d=p(Math.cos(frame.yaw()),0,Math.sin(frame.yaw())),side=p(-d.z,0,d.x);
    R=d.scale(.93).add(side.scale(.36)).normalize();double elev=.40;
    U=p(0,Math.cos(elev),0).add(p(R.z,0,-R.x).scale(Math.sin(elev)));D=R.cross(U);double r=GiantTentacleMotion.smooth((age-11)/30),land=GiantTentacleMotion.smooth((age-64)/30);
    Vec3 root=p(frame.x(),frame.y(),frame.z()),look=root.add(d.scale(5+10*r)).add(0,3.8+10*r-4.3*land,0);cx=look.x;cy=look.y;cz=look.z;
    scale=28-15*r+2.2*land;baseline=268;
 }
 static void footprint(double age){int c=SealTentacleStrikeClient.strikeTint(age);if(c==0)return;Vec3[] pts=GiantTentacleMotion.footprint(frame);double y=frame.y()+.019;
    for(int j=0;j+1<pts.length;j++){Vec3 a=p(pts[j].x,y,pts[j].z),b=p(pts[j+1].x,y,pts[j+1].z),n=b.subtract(a).normalize().cross(p(0,1,0));if(n.lengthSqr()<.5)continue;double wa=GiantTentacleMotion.width(j),wb=GiantTentacleMotion.width(j+1);flat(a.add(n.scale(wa)),b.add(n.scale(wb)),b.add(n.scale(-wb)),a.add(n.scale(-wa)),0,c,false);}
    for(int j:new int[]{0,pts.length-1}){Vec3 a=p(pts[j].x,y+.001,pts[j].z);double r=GiantTentacleMotion.width(j);for(int k=0;k<20;k++){double t=k*Math.PI/10,n=(k+1)*Math.PI/10;tri(project(a,0,0),project(a.add(r*Math.cos(t),0,r*Math.sin(t)),0,0),project(a.add(r*Math.cos(n),0,r*Math.sin(n)),0,0),c,false);}}
 }
 static ArtistTentacleRig.Corner mix(ArtistTentacleRig.Corner a,ArtistTentacleRig.Corner b,double u){return new ArtistTentacleRig.Corner(a.p().lerp(b.p(),u),(float)(a.u()+(b.u()-a.u())*u),(float)(a.v()+(b.v()-a.v())*u));}
 static void face(ArtistTentacleRig.Corner a,ArtistTentacleRig.Corner b,ArtistTentacleRig.Corner c,ArtistTentacleRig.Corner d){
  Vec3 n=b.p().subtract(a.p()).cross(c.p().subtract(a.p())).normalize();double light=.64+.36*Math.abs(n.dot(p(-.34,.86,.37).normalize()));int col=(int)(light*255),color=0xff000000|col<<16|col<<8|col;
  var poly=new ArrayList<ArtistTentacleRig.Corner>();ArtistTentacleRig.Corner last=d;double floor=frame.y()+.015;
  for(var q:List.of(a,b,c,d)){boolean above=q.p().y>=floor,prior=last.p().y>=floor;if(above!=prior)poly.add(mix(last,q,(floor-last.p().y)/(q.p().y-last.p().y)));if(above)poly.add(q);last=q;}
  for(int i=1;i+1<poly.size();i++)tri(v(poly.getFirst()),v(poly.get(i)),v(poly.get(i+1)),color,true);
 }
 static void debris(double age){
    double t0=age*.05-.73;if(t0<0||age>=49)return;int ix=(int)Math.floor(frame.x()),iz=(int)Math.floor(frame.z());atlas=ground;
    for(int x=ix-3;x<=ix+3;x++)for(int z=iz-3;z<=iz+3;z++){
     double dx=x+.5-frame.x(),dz=z+.5-frame.z(),d=Math.hypot(dx,dz),a=Math.atan2(dz,dx),limit=2.8+.38*Math.sin(4*a);if(d>limit)continue;
     var rng=new Random((x-ix)*17373811L+(z-iz)*83492791L);double speed=2.8+rng.nextDouble()*2.9,vy=5+4.5*rng.nextDouble()+2.1*(1-d/limit),flight=2*vy/24,t=Math.min(t0,flight),h=Math.max(0,vy*t-12*t*t);
     if(t0>flight+.5)continue;Vec3 center=p(x+.5+Math.cos(a)*speed*t,frame.y()-.5+h,z+.5+Math.sin(a)*speed*t);double roll=t*rng.nextDouble()*3,pitch=t*rng.nextDouble()*2.7;
     Vec3[] q=new Vec3[8];for(int i=0;i<8;i++){double xx=((i&1)!=0?1:-1)*.49,yy=((i&2)!=0?1:-1)*.49,zz=((i&4)!=0?1:-1)*.49;double nx=xx*Math.cos(roll)-yy*Math.sin(roll),ny=xx*Math.sin(roll)+yy*Math.cos(roll);q[i]=center.add(nx,ny*Math.cos(pitch)-zz*Math.sin(pitch),ny*Math.sin(pitch)+zz*Math.cos(pitch));}
     int alpha=(int)(255*(1-GiantTentacleMotion.smooth((t0-flight)/.5)));int color=alpha<<24|0xffffff;
     for(int[] f:new int[][]{{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}})quad(project(q[f[0]],0,0),project(q[f[1]],1,0),project(q[f[2]],1,1),project(q[f[3]],0,1),color,true);
    }
 }
 public static void main(String[] args)throws Exception{
    var lines=Files.readAllLines(Path.of(args[0]));for(var l:lines){var a=l.split("\\t");if(a[0].equals("ZONE")){center=xyz(a,1);radius=d(a,4);}if(a[0].equals("J")&&a[6].equals("0")&&frame==null){frame=new SealTentacleStrikeFrame(Long.parseLong(a[2]),Long.parseLong(a[3]),Long.parseLong(a[4]),n(a,5),(byte)0,a[7],d(a,8),d(a,9),d(a,10),d(a,11),d(a,12));start=n(a,1)-n(a,13);}}
    if(frame==null||radius!=41)throw new IOException("actual V2 packet or arena absent");var temp=Files.createTempFile("giant-replay",".tsv");try{Files.write(temp,lines.stream().filter(l->!l.startsWith("ZONE")).toList());read(temp.toString());}finally{Files.deleteIfExists(temp);}
    if(begin>start||end<start+GiantTentacleMotion.END)throw new IOException("incomplete physical cast");
    steve=ImageIO.read(GiantNativeReplay.class.getResourceAsStream("/assets/minecraft/textures/entity/player/wide/steve.png"));artist=tex("end_rift_tentacle_hd");giantTex=tex("end_rift_giant_tentacle_hd");ground=ImageIO.read(GiantNativeReplay.class.getResourceAsStream("/assets/minecraft/textures/block/deepslate_tiles.png"));skin=tex("end_rift_user_boss_stage3");man=LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE,false),64,64).bakeRoot();
    renderEye=center;screen=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();depth=new float[W*H];byte[] bytes=new byte[W*H*3];int nf=(end-begin)*3/2;
    var encoder=new ProcessBuilder(args[2],"-n","-loglevel","error","-f","rawvideo","-pix_fmt","bgr24","-s",W+"x"+H,"-r","30","-i","pipe:0","-an","-c:v","libx264","-preset","veryfast","-crf","23","-pix_fmt","yuv420p","-movflags","+faststart",args[1]).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    try(var stream=new BufferedOutputStream(encoder.getOutputStream(),1<<20)){for(int i=0;i<nf;i++){
       double tt=begin+i*2./3.,age=tt-start;int t=(int)Math.floor(tt);double sub=tt-t;var f=take.floorEntry(t).getValue();var next=take.getOrDefault(t+1,f);if(f.b==null||next.b==null)throw new IOException("missing actual actor");
       camera(age);Arrays.fill(screen,0x26323b);Arrays.fill(depth,Float.NEGATIVE_INFINITY);floor();footprint(age);
       if(age>=0&&age<GiantTentacleMotion.END){debris(age);atlas=giantTex;ArtistTentacleRig.emit(SealTentacleStrikeClient.rig(frame,age),true,GiantNativeReplay::face);}
       Vec3 bp=f.b.p().lerp(next.b.p(),sub);var pose=PhaseFourMotion.sample(f.b.cast(),(float)Math.max(0,age),Math.max(1,f.b.duration()),(float)tt,0);guardian(bp,f.b.yaw(),pose,f.b.hp());rig(bp,f.b.yaw(),pose,f,next,age,t,sub);
       for(var e:f.p.entrySet()){var v=e.getValue();player(v.p().lerp(next.p.getOrDefault(e.getKey(),v).p(),sub),v.yaw());}
       var g=canvas.createGraphics();points(g,t,sub);g.dispose();
       for(int px=0,j=0;px<screen.length;px++){int rgb=screen[px];bytes[j++]=(byte)rgb;bytes[j++]=(byte)(rgb>>>8);bytes[j++]=(byte)(rgb>>>16);}stream.write(bytes);
    }}if(encoder.waitFor()!=0)throw new IOException("encoder");System.out.println("GIANT_NATIVE_REPLAY actual V2 frame "+frame.castId()+" frames="+nf+" size="+frame.length());
 }
}
