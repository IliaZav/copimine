package me.copimine.client;
import java.awt.image.*;import java.io.*;import javax.imageio.ImageIO;import java.util.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.client.model.player.PlayerModel;import me.copimine.fabric.SealTentacleStrikeFrame;import net.minecraft.client.model.geom.builders.*;
/** OFFLINE CONCEPT ONLY. Reuses the real author surface, UVs and shipped skin.
 * The illustrative measurements/timing are NOT a spell specification and this class never enters the game jar. */
public class GiantTentacleConcept extends SpellRenderFilm {
 static double smooth(double t){t=Math.clamp(t,0.,1.);return t*t*(3-2*t);}
 static Vec3 p(double x,double y,double z){return new Vec3(x,y,z);}
 static final SealTentacleStrikeFrame OLD_ART_FRAME=new SealTentacleStrikeFrame(1,1,1,1,(byte)0,"minecraft:overworld",0,0,0,0,17);
 static final int JOINTS=25;static final double LINK=1.42,DT=1./120.,RELEASE=3.20,END=6.20;
 static final Vec3 ROOT=p(-15,0,-8),ATTACK=p(.96,0,.28).normalize();static Vec3[] current,previous;
 static double radius(int j){double u=(double)j/(JOINTS-1);return .43+3.00*Math.pow(1-u,.82)+.30*Math.sin(Math.PI*u);}
 static double invMass(int j){return j==0?0:1./Math.max(.16,radius(j)*radius(j));}
 static Vec3[] windup(double t){
   double rise=smooth((t-.56)/1.82),wind=smooth((t-2.38)/.70);Vec3[] pts=new Vec3[JOINTS];
   pts[0]=ROOT.add(0,-35*(1-rise),0);
   for(int j=1;j<JOINTS;j++){
     double u=(j-.5)/(JOINTS-1);double above=smooth((pts[j-1].y+.45)/6.0);double pitch=(.16+.42*Math.sin(u*2.7+1.1*(1-rise))*(1-rise)-(.23+.44*Math.sin(u*Math.PI))*wind+.52*u*u)*above;
     double side=((1-rise)*.18*Math.sin(5.5*u+t*4)+.09*Math.sin(u*7.0+wind*2))*above;
     Vec3 direction=ATTACK.scale(Math.sin(pitch)).add(0,Math.cos(pitch),0).add(p(-ATTACK.z,0,ATTACK.x).scale(side)).normalize();
     pts[j]=pts[j-1].add(direction.scale(LINK));
   }
   return pts;
 }
 static void kick(){current=windup(RELEASE);previous=current.clone();
   for(int j=1;j<JOINTS;j++){double u=(double)j/(JOINTS-1);Vec3 v=ATTACK.scale(35+40*u).scale(u).add(0,-4*u,0);previous[j]=current[j].subtract(v.scale(DT));}
   current[0]=previous[0]=ROOT;
 }
 static void constraint(int a,int b,double length,double strength){
   Vec3 diff=current[b].subtract(current[a]);double len=diff.length();if(len<1e-5)return;
   double wa=invMass(a),wb=invMass(b);Vec3 correction=diff.scale((len-length)*strength/len/(wa+wb));
   if(a!=0)current[a]=current[a].add(correction.scale(wa));current[b]=current[b].subtract(correction.scale(wb));
 }
 static void step(){
   for(int j=1;j<JOINTS;j++){Vec3 old=current[j];Vec3 v=current[j].subtract(previous[j]).scale(.995);
      // Actual gravity, no artificial constant-angle rotation.
      current[j]=current[j].add(v).add(0,-48*DT*DT,0);previous[j]=old;}
   double elapsed=stepped*DT,soft=smooth((elapsed-.55)/.76),friction=.34+.59*smooth((elapsed-1.10)/.60);
   for(int it=0;it<12;it++){
     current[0]=ROOT;
     for(int j=0;j<JOINTS-1;j++)constraint(j,j+1,LINK,1);
     for(int j=0;j<JOINTS-2;j++)constraint(j,j+2,LINK*1.985,.63-.29*soft); // heavy bend inertia, no rigid board
     for(int j=0;j<JOINTS-3;j++)constraint(j,j+3,LINK*2.976,.43-.27*soft);
     for(int j=0;j<JOINTS-4;j++)constraint(j,j+4,LINK*3.94,.20-.16*soft);
     for(int j=JOINTS-2;j>=0;j--)constraint(j,j+1,LINK,1);
     for(int j=1;j<JOINTS;j++){double floor=radius(j)*.81;var q=current[j];if(q.y<floor){
        current[j]=p(q.x,floor,q.z);
        previous[j]=p(q.x*friction+previous[j].x*(1-friction),floor,q.z*friction+previous[j].z*(1-friction)); // no springy rebound, friction
     }}
   }
 }
 static int stepped;
 static ArtistTentacleRig.Rig pose(double t) {
    double age=t<RELEASE?Math.clamp(t/RELEASE*28,0,28):t<END?28+Math.clamp((t-RELEASE)/(END-RELEASE),0,1)*8:36+Math.clamp((t-END)/1.50,0,1)*18;
    var art=ArtistTentacleRig.giant(OLD_ART_FRAME,age);
    Vec3[] pts;
    if(t<RELEASE)pts=windup(t);else{
      if(current==null){kick();stepped=0;}
      int n=(int)Math.floor((Math.min(t,END)-RELEASE)/DT);
      while(stepped<n){step();stepped++;}
      double sink=smooth((t-END)/1.55);pts=current.clone();
      for(int j=0;j<JOINTS;j++)pts[j]=pts[j].add(0,-35*sink,0);
    }
    var bones=new java.util.ArrayList<ArtistTentacleRig.Bone>();Vec3 normal=p(-ATTACK.z,0,ATTACK.x);
    for(int j=0;j<pts.length;j++){
      Vec3 f=pts[Math.min(j+1,pts.length-1)].subtract(pts[Math.max(j-1,0)]).normalize();
      normal=normal.subtract(f.scale(normal.dot(f))).normalize();if(normal.lengthSqr()<.5)normal=f.cross(p(0,1,0)).normalize();
      double a=(double)j/(pts.length-1)*(art.bones().size()-1);int b=Math.min(art.bones().size()-2,(int)a);double d=a-b;
      double twist=art.bones().get(b).twist()*(1-d)+art.bones().get(b+1).twist()*d;
      bones.add(new ArtistTentacleRig.Bone(pts[j],normal,normal.cross(f).normalize(),radius(j),twist));
    }
    return new ArtistTentacleRig.Rig(java.util.List.copyOf(bones),pts[pts.length-1],art.width()*3.05,0,Double.POSITIVE_INFINITY,true);
 }
 static void camera(double t){
   double reveal=smooth((t-1.10)/1.20),fall=smooth((t-3.20)/1.20),land=smooth((t-4.72)/.90);
   double ang=.58-.33*reveal+.10*fall,el=.23+.09*reveal+.10*fall;
   R=p(Math.cos(ang),0,-Math.sin(ang));U=p(-Math.sin(el)*Math.sin(ang),Math.cos(el),-Math.sin(el)*Math.cos(ang));D=R.cross(U);
   cx=-14+14*reveal+2.6*land;cy=3.6+10.9*reveal-6.7*fall-1.8*land;cz=-7+4.0*reveal;scale=35-23*reveal+2.7*land;
   baseline=268+4*Math.sin((t-.70)*27)*Math.exp(-Math.max(0,t-.70)*9)*(t>=.70?1:0)+6*Math.sin((t-4.40)*24)*Math.exp(-Math.max(0,t-4.40)*7)*(t>=4.40?1:0);
 }
 static void cube(Vec3 base,double size,double roll,double pitch){
   Vec3[] q=new Vec3[8];for(int i=0;i<8;i++){double x=((i&1)!=0?1:-1)*size*.5,y=((i&2)!=0?1:-1)*size*.5,z=((i&4)!=0?1:-1)*size*.5;double xx=x*Math.cos(roll)-y*Math.sin(roll),yy=x*Math.sin(roll)+y*Math.cos(roll),zz=z;double y2=yy*Math.cos(pitch)-zz*Math.sin(pitch),z2=yy*Math.sin(pitch)+zz*Math.cos(pitch);q[i]=base.add(xx,y2,z2);}
   for(int[] f:new int[][]{{0,1,3,2},{4,5,7,6},{0,1,5,4},{2,3,7,6},{0,2,6,4},{1,3,7,5}})quad(project(q[f[0]],0,0),project(q[f[1]],1,0),project(q[f[2]],1,1),project(q[f[3]],0,1),-1,true);
 }
 static void texturedFloor(BufferedImage tile,double time){
   atlas=tile;double emerge=time-.73;
   for(int x=-41;x<=41;x++)for(int z=-41;z<=41;z++){
     double dx=x+.5-ROOT.x,dz=z+.5-ROOT.z,d=Math.hypot(dx,dz),limit=2.8+.38*Math.sin(4*Math.atan2(dz,dx));
     if(emerge>=0&&d<=limit){
       flat(p(x,-.95,z),p(x+1,-.95,z),p(x+1,-.95,z+1),p(x,-.95,z+1),0,0xff19181b,false);
       // Original actual-sized blocks tear upward and fall outside the brutal entry. They are not magical particles.
       long seed= x*17373811L+z*83492791L;var rng=new Random(seed);double a=Math.atan2(dz,dx),v=2.8+rng.nextDouble()*2.9,vy=5.0+4.5*rng.nextDouble()+2.1*(1-d/limit);
       double flight=2*vy/24.,t=Math.min(emerge,flight);double h=Math.max(0,vy*t-12*t*t);
       Vec3 pos=p(x+.5+Math.cos(a)*v*t,-.5+h,z+.5+Math.sin(a)*v*t);
       cube(pos,.98,Math.min(t,flight)*rng.nextDouble()*3,Math.min(t,flight)*rng.nextDouble()*2.7);continue;
     }
     double bulge=emerge<0&&time>.25?Math.max(0,1-d/3.5)*.24*smooth((time-.25)/.48):0;
     quad(project(p(x,bulge,z),0,0),project(p(x+1,bulge,z),1,0),project(p(x+1,bulge,z+1),1,1),project(p(x,bulge,z+1),0,1),-1,true);
   }
 }
 static Vec3[] predicted;
 static void footprint(Vec3[] path,double alpha){
   int color=((int)(255*alpha)<<24)|0x160f20;
   for(int j=0;j+1<path.length;j++){
    Vec3 a=p(path[j].x,.014,path[j].z),b=p(path[j+1].x,.014,path[j+1].z);
    Vec3 normal=b.subtract(a).normalize().cross(p(0,1,0));double wa=radius(j)*.83,wb=radius(j+1)*.83;
    flat(a.add(normal.scale(wa)),b.add(normal.scale(wb)),b.add(normal.scale(-wb)),a.add(normal.scale(-wa)),0,color,false);
   }
   for(int k:new int[]{0,path.length-1}){Vec3 c=p(path[k].x,.015,path[k].z);double rr=radius(k)*.82;for(int j=0;j<20;j++){double a=j*Math.PI/10,b=(j+1)*Math.PI/10;
    tri(project(c,0,0),project(c.add(rr*Math.cos(a),0,rr*Math.sin(a)),0,0),project(c.add(rr*Math.cos(b),0,rr*Math.sin(b)),0,0),color,false);
   }}
 }
 static void shadow(ArtistTentacleRig.Rig rig,double time){
   if(time<RELEASE+.75){double show=smooth((time-1.0)/.9)*(1-smooth((time-RELEASE)/.75));footprint(predicted,.37*show);}
   for(int i=0;i+1<rig.bones().size();i++){var a=rig.bones().get(i);var b=rig.bones().get(i+1);if(a.p().y<-.5||b.p().y<-.5)continue;Vec3 a0=p(a.p().x,.008,a.p().z),b0=p(b.p().x,.008,b.p().z),per=b0.subtract(a0).normalize().cross(p(0,1,0));double w=Math.max(.2,a.radius()*.82);
     flat(a0.add(per.scale(w)),b0.add(per.scale(w)),b0.add(per.scale(-w)),a0.add(per.scale(-w)),0,0x31000000,false);
   }
 }
 static BufferedImage hd(BufferedImage src){int m=4;BufferedImage dst=new BufferedImage(src.getWidth()*m,src.getHeight()*m,BufferedImage.TYPE_INT_ARGB);
   for(int y=0;y<dst.getHeight();y++)for(int x=0;x<dst.getWidth();x++){int rgb=src.getRGB(x/m,y/m);int al=rgb>>>24;double k=.96+.09*(.5+.5*Math.sin(x*1.71+y*2.37))+.018*Math.sin((x+y*3)*.65);int r=Math.clamp((int)((rgb>>16&255)*k),0,255),g=Math.clamp((int)((rgb>>8&255)*k),0,255),b=Math.clamp((int)((rgb&255)*k),0,255);dst.setRGB(x,y,al<<24|r<<16|g<<8|b);}
   return dst;
 }
 static V v(ArtistTentacleRig.Corner c){return project(c.p(),c.u(),c.v());}
 static ArtistTentacleRig.Corner mix(ArtistTentacleRig.Corner a,ArtistTentacleRig.Corner b,double u){return new ArtistTentacleRig.Corner(a.p().lerp(b.p(),u),(float)(a.u()+(b.u()-a.u())*u),(float)(a.v()+(b.v()-a.v())*u));}
 static void artistFace(ArtistTentacleRig.Corner a,ArtistTentacleRig.Corner b,ArtistTentacleRig.Corner c,ArtistTentacleRig.Corner d){
    Vec3 n=b.p().subtract(a.p()).cross(c.p().subtract(a.p())).normalize();double l=.64+.36*Math.abs(n.dot(p(-.34,.86,.37).normalize()));int col=(int)(l*255),color=0xff000000|col<<16|col<<8|col;
    var clipped=new java.util.ArrayList<ArtistTentacleRig.Corner>();ArtistTentacleRig.Corner last=d;for(var q:java.util.List.of(a,b,c,d)){boolean above=q.p().y>=.015,prevAbove=last.p().y>=.015;
      if(above!=prevAbove)clipped.add(mix(last,q,(.015-last.p().y)/(q.p().y-last.p().y)));
      if(above)clipped.add(q);last=q;
    }
    for(int i=1;i+1<clipped.size();i++)tri(v(clipped.getFirst()),v(clipped.get(i)),v(clipped.get(i+1)),color,true);
 }
 public static void main(String[] args)throws Exception{
    ReplayGripFilm.steve=ImageIO.read(GiantTentacleConcept.class.getResourceAsStream("/assets/minecraft/textures/entity/player/wide/steve.png"));
    ReplayGripFilm.man=LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE,false),64,64).bakeRoot();
    BufferedImage artist=hd(tex("end_rift_tentacle_hd"));
    BufferedImage ground=ImageIO.read(GiantTentacleConcept.class.getResourceAsStream("/assets/minecraft/textures/block/deepslate_tiles.png"));
    if(ground==null)throw new IOException("native floor texture");
    screen=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();depth=new float[W*H];byte[] bytes=new byte[W*H*3];
    var enc=new ProcessBuilder(args[1],"-n","-loglevel","error","-f","rawvideo","-pix_fmt","bgr24","-s",W+"x"+H,"-r","30","-i","pipe:0","-an","-c:v","libx264","-preset","veryfast","-crf","23","-pix_fmt","yuv420p","-movflags","+faststart",args[0]).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    kick();stepped=0;while(stepped<(int)((END-RELEASE)/DT)){step();stepped++;}predicted=current.clone();current=null;previous=null;stepped=0;
    int frames=255;
    try(var out=new BufferedOutputStream(enc.getOutputStream(),1<<20)){
      for(int i=0;i<frames;i++){double t=i/30.;camera(t);Arrays.fill(screen,0x26323b);Arrays.fill(depth,Float.NEGATIVE_INFINITY);
        // Real depth-occluding diagnostic floor, so buried geometry never shows.
        var rig=pose(t);texturedFloor(ground,t);shadow(rig,t);
        // Players only give Minecraft scale; their positions are illustrative (not damage/hit logic).
        var p1=predicted[8];var p2=predicted[15];var p3=predicted[21];ReplayGripFilm.player(p(p1.x,0,p1.z+.3),80);ReplayGripFilm.player(p(p2.x,0,p2.z-.3),125);ReplayGripFilm.player(p(p3.x,0,p3.z+4.5),100);ReplayGripFilm.player(p(ROOT.x+5.0,0,ROOT.z+3.5),125);
        atlas=artist;ArtistTentacleRig.emit(rig,true,GiantTentacleConcept::artistFace);
        for(int px=0,j=0;px<screen.length;px++){int rgb=screen[px];bytes[j++]=(byte)rgb;bytes[j++]=(byte)(rgb>>>8);bytes[j++]=(byte)(rgb>>>16);}out.write(bytes);
      }
    }
    if(enc.waitFor()!=0)throw new IOException("encoder");System.out.println("OFFLINE GIANT CONCEPT "+frames+" frames, resampled author rig, 25 physical joints, 256px derived texture; authored faces="+SealSceneKaguneMesh.faces().size());
 }
}
