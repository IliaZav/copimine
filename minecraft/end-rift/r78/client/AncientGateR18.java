package me.copimine.client;
import java.util.*;import net.minecraft.world.phys.Vec3;import me.copimine.client.WaveThreePortalMesh.*;
/** Physical-looking gate masonry in portal-local space. The native membrane and collision geometry are not rescaled. */
final class AncientGateR18 {
 static final double PI=Math.PI;static double ramp(double t,double a,double b){return WaveThreeRitualMesh.r(t,a,b);}
 static final Vec3 HEART=WaveThreeRitualMesh.HEART;
 static Vec3 point(double a,double rad,double dep){return new Vec3(Math.cos(a)*2.09*rad,2.52+Math.sin(a)*2.26*rad,dep);}
 static V uv(Vec3 q,int tile,int i){return new V(q,(float)((tile%4*64+(i==1||i==2?61:3))/256.),(float)((tile/4*64+(i>=2?61:3))/128.));}
 static void rock(List<Face> out,Vec3[] v,int n,int tint){
  final int[][] sides={{0,1,2,3},{7,6,5,4},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}};
  for(int k=0;k<sides.length;k++){int[] a=sides[k];int tile=k==0?(n%6==0?7:n%4==0?6:n%3==0?4:3):Math.floorMod(n,4);out.add(new Face(uv(v[a[0]],tile,0),uv(v[a[1]],tile,1),uv(v[a[2]],tile,2),uv(v[a[3]],tile,3),WaveThreePortalMesh.STONE,tint,k==0&&(tile==6||tile==7)));}
 }
 static void wedge(List<Face> out,double a,double b,double r0,double r1,double front,double rear,int tile,int color,double dx,double dy,double dz,double roll){
  Vec3[] v={point(a,r0,front),point(b,r0,front),point(b,r1,front),point(a,r1,front),point(a,r0,rear),point(b,r0,rear),point(b,r1,rear),point(a,r1,rear)};double x=0,y=0;
  for(var p:v){x+=p.x/8;y+=p.y/8;}double c=Math.cos(roll),s=Math.sin(roll);
  for(int j=0;j<v.length;j++){var p=v[j];double xx=p.x-x,yy=p.y-y;v[j]=new Vec3(x+dx+xx*c-yy*s,y+dy+xx*s+yy*c,p.z+dz);}
  rock(out,v,tile,color);
 }
 static void strip(List<Face> o,Vec3 a,Vec3 b,double w,int color){var d=b.subtract(a);double l=Math.max(.001,Math.hypot(d.x,d.y));var s=new Vec3(-d.y*w/l,d.x*w/l,0);o.add(WaveThreeRitualMesh.face(a.subtract(s),b.subtract(s),b.add(s),a.add(s),color));}
 static int c(int rgb,double opacity){return WaveThreeRitualMesh.color(rgb,Math.clamp(opacity,0,1));}
 static Vec3 pull(Vec3 p,double amt,double spin){var d=p.subtract(HEART);double s=Math.sin(spin),c=Math.cos(spin);return HEART.add((d.x*c-d.y*s)*amt,(d.x*s+d.y*c)*amt,d.z*amt);}
 static Vec3 turn(Vec3 p,double spin){double s=Math.sin(spin),c=Math.cos(spin);return new Vec3(p.x*c-p.y*s,p.x*s+p.y*c,p.z);}
 static List<Face> sculpt(List<Face> old,int stage,int ix,long seed,double age,int pct,boolean far){
  if(stage<1||stage>4||stage==1&&age<3||stage==4&&age>=100)return old;
  var extra=new ArrayList<Face>(192);boolean begin=stage==1,close=stage==4;
  double closeAmt=close?ramp(age,5,74):0;
  // Thirteen voussoirs emerge shoulder-first with weight settling across neighbouring joints.
  int seg=12;double keystoneDx=0,keystoneDy=0,keystoneDz=0,keystoneLive=0;
  for(int j=0;j<=seg;j++){
   double a=(-.20+j*(PI+.40)/13),b=a+(PI+.40)/13-.021,mid=(a+b)*.5;boolean keystone=j==6;double rel=Math.abs(j-6)/6.;
   double start=27+(1-rel)*77+.6*((j*7+ix)%7);double progress=begin?ramp(age,start,start+(keystone?57:47)):1;
   if(progress<.006||close&&age>76)continue;double fall=1-progress;double wig=Math.sin(progress*PI)*fall;
   double dir=Math.cos(mid)>=0?1:-1;double dx=dir*(.48*fall+.23*wig),dy=-(.55+(1-rel)*.9)*fall,dz=fall*(.28+(j%3)*.10);
   double roll=dir*fall*(.21+((j*3)%4)*.06);double rim=1.16+(keystone?.10:0);
   wedge(extra,a,b,.945,rim,.35,.08,j%8,keystone?0xffe6d9cd:0xffc7b9b6,dx,dy,dz,roll);
   if(!far&&j%3!=1)wedge(extra,a+.028,b-.028,1.015,1.104,.383,.351,(j+5)%10,0xffad99ad,dx,dy,dz,roll);
   if(j%3!=2&&progress>.88){var u0=point(a+.023,1.008,.404).add(dx,dy,dz);var u1=point(b-.022,1.008,.404).add(dx,dy,dz);strip(extra,u0,u1,keystone?.028:.020,c(j%3==0?0xc1a2d0:0xa79bad,.76*ramp(progress,.88,1)));}
   double live=begin?ramp(age,121+(1-rel)*30,160+(1-rel)*33):1;
   if(live>.01&&(keystone||j%3==0)){
    Vec3 p=point(mid,1.045,.395).add(dx,dy,dz),q=point(mid-.034,1.085,.397).add(dx,dy,dz),u=point(mid+.022,1.106,.398).add(dx,dy,dz);
    int col=c(keystone?0xd4b1fa:0x9c78b4,live*.9);
    strip(extra,p,q,keystone?.027:.016,col);strip(extra,q,u,.014,col);
   }
   if(keystone){keystoneDx=dx;keystoneDy=dy;keystoneDz=dz;keystoneLive=live;}
  }
  // Pulsing keystone sigil (diamond + vertical/horizontal rune cross) once keystone locks in.
  if(keystoneLive>.02&&!(close&&age>76)){
   double pulse=.68+.32*Math.sin(age*.085+ix*.7);
   double sigilMid=PI*.5;
   Vec3 ctr=point(sigilMid,1.102,.410).add(keystoneDx,keystoneDy,keystoneDz);
   double sx=.15*pulse,sy=.20*pulse;
   Vec3 top=ctr.add(0,sy,0),bot=ctr.add(0,-sy,0),lft=ctr.add(-sx,0,0),rgt=ctr.add(sx,0,0);
   int outer=c(pulse>.84?0x94ecff:0xd8b4ff,keystoneLive*(.65+.28*pulse));
   strip(extra,top,rgt,.022,outer);strip(extra,rgt,bot,.022,outer);
   strip(extra,bot,lft,.022,outer);strip(extra,lft,top,.022,outer);
   int core=c(0xf4ecff,keystoneLive*.92*pulse);
   strip(extra,ctr.add(0,-sy*.62,.004),ctr.add(0,sy*.62,.004),.017,core);
   strip(extra,ctr.add(-sx*.62,0,.004),ctr.add(sx*.62,0,.004),.014,core);
  }
  // Leaning flanking masonry slabs at eye level.
  for(int sign:new int[]{-1,1})for(int course=0;course<3;course++){
   double top=begin?ramp(age,10+course*13+(sign==1?7:0),49+course*16):1;if(top<.013||close&&age>76)continue;
   double cx=sign*(2.18-course*.085),bottom=(.035+course*.63),width=.77-course*.11;double sink=(1-top)*.56;double len=(sign==1&&course==2)?.47:.67;double z=.17+(course%2)*.075;
   Vec3[] v=new Vec3[8];for(int j=0;j<8;j++){boolean hi=(j%4>=2);double xx=((j%4==1||j%4==2)?1:-1)*width*.5;v[j]=new Vec3(cx+xx+(hi?-.13*sign:0),Math.max(.017,bottom-sink+(hi?len:0)),j<4?z+.35:z-.35);}
   rock(extra,v,course+(sign+1)*2,0xffb7acac);
  }
  var out=new ArrayList<Face>(old.size()+extra.size()+160);out.addAll(old);
  if(close){double s=1-.98*closeAmt;double spin=1.75*closeAmt;for(var f:extra)out.add(WaveThreeRitualMesh.drawn(f,s,spin));}else out.addAll(extra);

  double lens=begin?ramp(age,96,192):close?1-ramp(age,45,75):1;
  // Inner chamfered rune halo rings nestled inside the stone voussoir rim.
  if(lens>.01&&!(close&&age>76)){
   int haloSegs=far?12:20;double hAlpha=lens*(.52+.16*Math.sin(age*.045+ix));
   for(int j=0;j<haloSegs;j++){
    double a0=-.06+j*(PI+.12)/haloSegs,a1=-.06+(j+1)*(PI+.12)/haloSegs;
    double step=j%2==0?.892:.916;
    Vec3 p0=point(a0,step,.31),p1=point(a1,step,.31);
    strip(out,p0,p1,.015,c(j%4==0?0x7ee6ff:0xc39bff,hAlpha));
    if(!far&&j%3==0){
     Vec3 t0=point((a0+a1)*.5,.868,.312),t1=point((a0+a1)*.5,.938,.312);
     strip(out,t0,t1,.012,c(0xe4ccff,hAlpha*.85));
    }
   }
  }
  // 3-depth receding parallax lens seams: smooth continuous woven violet/cyan/indigo arcs (no sparse dashed gaps).
  if(lens>.003){
   int tracks=far?2:3;int segs=far?20:32;
   int[] colors={0xaa7ce0,0x6cd8f5,0x5c5ec4};
   double[] radii={0.81,0.64,0.46};
   double[] speeds={0.011,-0.017,0.025};
   double[] alphas={0.62,0.50,0.40};
   double[] widths={0.020,0.015,0.012};
   for(int tr=0;tr<tracks;tr++){
    double spin=age*speeds[tr]+ix*.9+tr*1.1;
    double baseRad=radii[tr]*lens;
    for(int j=0;j<segs;j++){
     double a=j*2*PI/segs+spin,b=(j+1)*2*PI/segs+spin;
     double wA=.022*Math.sin(age*.037+ix*1.6+(a-spin)*(3+tr))+0.010*Math.cos(a*(5-tr)-age*.024);
     double wB=.022*Math.sin(age*.037+ix*1.6+(b-spin)*(3+tr))+0.010*Math.cos(b*(5-tr)-age*.024);
     double zOff=-.16-tr*.18;
     var p=new Vec3(Math.cos(a)*1.78*(baseRad+wA),2.37+Math.sin(a)*2.07*(baseRad+wA),zOff);
     var q=new Vec3(Math.cos(b)*1.78*(baseRad+wB),2.37+Math.sin(b)*2.07*(baseRad+wB),zOff);
     double wave=.78+.22*Math.sin(a*2.0+age*.06+tr*1.7);
     strip(out,p,q,widths[tr],c(colors[tr],lens*alphas[tr]*wave));
    }
   }
  }
  if(close&&age>20&&age<78){
   double shrink=1-ramp(age,23,76);
   int count=far?10:18;
   for(int j=0;j<count;j++){
    double a=j*2*PI/count+ix*.4,rot=(1-shrink)*2.8;
    var p=HEART.add(turn(new Vec3(Math.cos(a)*shrink*2.7,Math.sin(a)*shrink*2+.05,.11+Math.sin(a*2)*.30*shrink),rot));
    Vec3 q=p.lerp(HEART,.30);
    strip(out,p,q,.012+.020*shrink,c(j%3==0?0x84e8ff:0xc3a3db,Math.sin(age*PI/90)*.82));
   }
  }
  // Close detonation beat (age in [77..100)): inward-spiraling accretion streaks + brightening core halo.
  if(close&&age>=77&&age<100){
   double k=Math.clamp((age-77)/23.,0,1);
   double radius=.36-.25*k,alpha=.72+.26*k;
   int coreRgb=k>.65?0xf3fbff:k>.32?0xddbcff:0x8ee4ff;
   int n=far?12:22;
   for(int j=0;j<n;j++){
    double a=2*PI*j/n+k*1.6,b=2*PI*(j+1)/n+k*1.6;
    Vec3 p=HEART.add(Math.cos(a)*radius,Math.sin(a)*radius*.64,Math.sin(a)*radius*.32);
    Vec3 q=HEART.add(Math.cos(b)*radius,Math.sin(b)*radius*.64,Math.sin(b)*radius*.32);
    strip(out,p,q,.020+.026*k,c(coreRgb,alpha));
    // Secondary crisp outer glow ring.
    double r2=radius*1.42;
    Vec3 p2=HEART.add(Math.cos(-a)*r2,Math.sin(-a)*r2*.64,0.06);
    Vec3 q2=HEART.add(Math.cos(-b)*r2,Math.sin(-b)*r2*.64,0.06);
    strip(out,p2,q2,.012+.014*k,c(0x9a6eff,alpha*.65));
   }
   int streaks=far?8:14;
   for(int s=0;s<streaks;s++){
    double ang=2*PI*s/streaks+k*3.2;
    double rStart=radius+.95*(1-k)+.25*(1-k*k);
    double rEnd=Math.max(.04,radius*.55);
    Vec3 p=HEART.add(Math.cos(ang)*rStart,Math.sin(ang)*rStart*.82,.08);
    Vec3 q=HEART.add(Math.cos(ang+.45)*rEnd,Math.sin(ang+.45)*rEnd*.82,.02);
    strip(out,p,q,.016+.018*(1-k),c(s%2==0?0x84e8ff:0xe5c8ff,alpha*.88));
   }
  }
  return out;
 }
}
