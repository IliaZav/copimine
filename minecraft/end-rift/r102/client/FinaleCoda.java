package me.copimine.client;
import me.copimine.fabric.SealVictoryFrame;import net.minecraft.world.phys.Vec3;
/** Asynchronous, ground-connected dying echoes and a final return of corruption to the actual rupture. Additional world geometry only. */
final class FinaleCoda{
 static long last=-1,scene=Long.MIN_VALUE;static int mask;
 static double u(double n){return Math.clamp(n,0,1);}
 static double ease(double n){n=u(n);return n*n*(3-2*n);}
 static double rnd(long seed,int i){long x=seed+0x9E3779B97F4A7C15L*(i+19L);x=(x^(x>>>30))*0xBF58476D1CE4E5B9L;x=(x^(x>>>27))*0x94D049BB133111EBL;return ((x^(x>>>31))>>>11)*0x1.0p-53;}
 static int argb(int c,double amp){return (((int)Math.round(u(amp)*255))<<24)|(c&0xffffff);}
 static int mixRgb(int c0,int c1,double t){double q=u(t);int r0=(c0>>>16)&255,g0=(c0>>>8)&255,b0=c0&255,r1=(c1>>>16)&255,g1=(c1>>>8)&255,b1=c1&255;return (Math.clamp((int)Math.round(r0+(r1-r0)*q),0,255)<<16)|(Math.clamp((int)Math.round(g0+(g1-g0)*q),0,255)<<8)|Math.clamp((int)Math.round(b0+(b1-b0)*q),0,255);}
 static void ribbon(SealSceneMesh.Sink s,Vec3 a,Vec3 b,double w0,double w1,int color,int material){var t=b.subtract(a);if(t.lengthSqr()<1e-8||w0+w1<.001)return;t=t.normalize();var side=t.cross(Math.abs(t.y)<.82?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();var vert=t.cross(side).normalize();s.face(a.add(side.scale(w0)),b.add(side.scale(w1)),b.subtract(side.scale(w1)),a.subtract(side.scale(w0)),material,color,true);s.face(a.add(vert.scale(w0*.62)),b.add(vert.scale(w1*.62)),b.subtract(vert.scale(w1*.62)),a.subtract(vert.scale(w0*.62)),material,color,true);}
 static Vec3 floorPoint(SealVictoryMesh.Floor floor,SealVictoryFrame f,double angle,double radius,double height){double x=f.bodyX()+Math.cos(angle)*radius,z=f.bodyZ()+Math.sin(angle)*radius,y=floor.at(x,z);if(!Double.isFinite(y)||Math.abs(y-f.bodyY())>6)return null;return new Vec3(x,y+height,z);}
 static void emit(SealSceneMesh.Sink s,SealVictoryFrame f,double t,SealVictoryMesh.Floor floor,int quality){
  if(!Double.isFinite(t)||t<0||t>399)return;
  double ext=Math.clamp(f.radius()*.765,8,96);long seed=f.seed();int pass=0,faces=0;
  double high=f.ceilingY()-f.bodyY();
  // The perimeter returns the twelve keystones to the actual rupture, in reverse order.
  double dismantle=ease((t-112)/178.);
  Vec3 court=new Vec3(f.fractureX(),f.bodyY(),f.fractureZ());
  // Reverse the iris as the last keystones reach the rupture.
  InfernalCourt.eclipse(s,court.add(0,high-.52,0),f.radius(),high,120+(t-100)*1.6,ease((t-95)/55));
  Meridian.emit(s,court,f.radius(),high,t,1-dismantle,1-dismantle,0,0);
  AstralVault.architecture(s,court,f.radius(),high,t,1-dismantle,0,quality,1-dismantle);
  for(int i=0;i<12;i++){
   double start=83+(11-i)*9.5,p=(t-start)/134.;
   if(p<=0||p>=1)continue;
   Vec3 previous=null;
   for(int j=0;j<=12;j++){
    double q=u(p-j*.017),a=i*Math.PI/6+q*q*2.35;
    double r=f.radius()*.883*(1-ease(q));
    var at=court.add(AstralVault.spoke(a).scale(r)).add(0,high*(.34+.63*Math.sin(q*Math.PI*.5)),0);
    if(j==0)AstralVault.jewel(s,at,.42,.92,0xffd69a,Math.sin(Math.PI*p));
    if(previous!=null){
     double thickness=(13-j)*.019;
     AstralVault.line(s,previous,at,thickness,thickness*.86,argb(j<4?0xffdda2:0xbca3ff,(1.-j/13.)*Math.sin(Math.PI*p)));
    }
    previous=at;
   }
  }
  // Act 0 (10..55t): Bridge dead 0-40t tail with converging chest-to-floor ember wisps.
  if(t>=10&&t<=55){
   pass|=16;int n=quality>0?14:8;
   for(int i=0;i<n;i++){
    double p=(t-10-rnd(seed,400+i)*14)/31.;if(p<=0||p>=1)continue;
    double a0=i*Math.PI*2/n+rnd(seed,430+i)*.35;
    double radStart=2.1+rnd(seed,460+i)*3.6;
    Vec3 prev=null;
    for(int j=0;j<=5;j++){
     double v=j/5.,pv=Math.max(0,p-(1-v)*.24);
     double r=radStart*(1-ease(pv))+.28;
     double ang=a0+pv*2.4;
     double wy=f.bodyY()+2.6*(1-ease(pv))+.16*Math.sin(pv*Math.PI)+.14;
     var q=new Vec3(f.bodyX()+Math.cos(ang)*r,wy,f.bodyZ()+Math.sin(ang)*r);
     if(prev!=null){
      double w=(.018+.068*v)*Math.sin(Math.PI*p);
      int col=mixRgb(0x6e4bc4,0xffdfb0,v);
      ribbon(s,prev,q,w*.55,w,argb(col,.78*Math.sin(Math.PI*p)),3);faces+=2;
     }
     prev=q;
    }
   }
  }
  // Act 1 (40..153t): 20/12 floor-connected veins with white-lavender tips tapering into violet roots.
  if(t>=40&&t<153){
   pass|=1;int n=quality>0?20:12;
   for(int i=0;i<n;i++){
    double a=i*Math.PI*2/n+.14*(rnd(seed,i)-.5),p=(t-42-rnd(seed,i+18)*24)/81.;if(p<0||p>1)continue;
    double head=ext*(1-ease(p)),tail=Math.min(ext,head+3.6+6.8*Math.sin(p*Math.PI));Vec3 prev=null;
    for(int j=0;j<=8;j++){
     double v=j/8.,rad=head+(tail-head)*v,ang=a+(.11*Math.sin(rad*.45+i)+.07*Math.sin(rad*1.1-i))*u(rad/4);
     var q=floorPoint(floor,f,ang,rad,.11+.18*Math.sin(v*Math.PI));
     if(q!=null&&prev!=null){
      double w=.024+.145*(1-v);
      int rgb=j<=2?mixRgb(0xf6ebff,0xc68eff,j/2.0):mixRgb(0xc68eff,0x5a30a8,(v-.25)/.75);
      ribbon(s,prev,q,w,w*.78,argb(rgb,.90-.40*v),3);faces+=2;
     }
     prev=q;
    }
   }
  }
  // Act 2: Double counter-rotating shockfront (116..222t inner hot + 132..240t outer cool mist arc).
  if(t>116&&t<222){
   pass|=2;double p=u((t-116)/106),rad=.7+ext*1.12*(1-Math.pow(1-p,2)),fade=Math.sin(Math.PI*p)*.84;
   double spin=p*1.15;int n=quality>0?64:36;
   for(int j=0;j<n;j++){
    double a=j*Math.PI*2/n+spin,b=(j+.76)*Math.PI*2/n+spin,cut=rnd(seed,90+j);if(cut<.24)continue;
    double rr=rad+(cut-.5)*.7;var q=floorPoint(floor,f,a,rr,.24);var v=floorPoint(floor,f,b,rr+.05,.22);if(q==null||v==null)continue;
    double width=(.09+.24*(1-p))*(.52+cut);ribbon(s,q,v,width,width*.40,argb(cut>.74?0xfff0ff:0xc382ff,fade),3);faces+=2;
   }
  }
  if(t>132&&t<240){
   pass|=2;double p=u((t-132)/108),rad=1.4+ext*1.28*(1-Math.pow(1-p,1.8)),fade=Math.sin(Math.PI*p)*.58;
   double spin=-p*.92;int n=quality>0?56:32;
   for(int j=0;j<n;j++){
    double a=j*Math.PI*2/n+spin,b=(j+.72)*Math.PI*2/n+spin,cut=rnd(seed,510+j);if(cut<.30)continue;
    double rr=rad+(cut-.5)*1.15;var q=floorPoint(floor,f,a,rr,.38);var v=floorPoint(floor,f,b,rr+.08,.34);if(q==null||v==null)continue;
    double width=(.11+.28*(1-p))*(.55+cut*.8);ribbon(s,q,v,width,width*.48,argb(cut>.72?0xd4f2ff:0x7c9cf0,fade),3);faces+=2;
   }
  }
  // Act 3 (152..340t): 48/24 curved spiraling vitreous shards with 2-segment trailing ribbons.
  if(t>152&&t<340&&high>3&&high<196){
   pass|=4;int n=quality>0?48:24;
   for(int i=0;i<n;i++){
    double p=(t-152-rnd(seed,130+i)*75)/(82+28*rnd(seed,199+i));if(p<=0||p>=1)continue;
    double side=rnd(seed,i+230)>.5?1:-1;
    Vec3 q0=petal(f,i,p,side),q1=petal(f,i,Math.max(0,p-.022),side),q2=petal(f,i,Math.max(0,p-.052),side);
    double size=.17+.34*rnd(seed,260+i),fade=Math.sin(Math.PI*p);
    int headCol=i%5==0?0xe8f9ff:i%3==0?0xe6c8ff:0xa876ea;
    int tailCol=i%5==0?0x72c8f5:0x6d4cb8;
    ribbon(s,q0,q1.add(0,-size*.35,0),size*.56*fade,size*.24*fade,argb(headCol,fade*.92),3);
    ribbon(s,q1.add(0,-size*.35,0),q2.add(0,-size*.95,0),size*.24*fade,.012,argb(tailCol,fade*.46),3);
    faces+=4;
   }
  }
  // Act 4 (280..335t): Closing rift implosion flare synced with VaultClient.closure().
  if(t>=280&&t<=335&&high>3&&high<196){
   pass|=8;double p=u((t-280)/55.);
   Vec3 apex=new Vec3(f.fractureX(),f.ceilingY()-.55,f.fractureZ());
   double pinch=Math.pow(1-p,1.6);
   double rad=.35+Math.min(12.0,ext*.38)*pinch;
   double flash=Math.sin(Math.PI*p)*(.72+.28*Math.exp(-Math.pow((p-.82)/.11,2)));
   int ringCol=mixRgb(0x74dcff,0xfff2ff,ease(p));
   int segs=quality>0?24:14;double spin=p*3.8;
   for(int k=0;k<segs;k++){
    double a0=k*Math.PI*2/segs+spin,a1=(k+1)*Math.PI*2/segs+spin;
    Vec3 v0=apex.add(Math.cos(a0)*rad,0,Math.sin(a0)*rad);
    Vec3 v1=apex.add(Math.cos(a1)*rad,0,Math.sin(a1)*rad);
    double w=.12+.22*pinch;
    ribbon(s,v0,v1,w,w,argb(ringCol,flash*.90),3);faces+=2;
   }
   int rays=quality>0?8:6;
   for(int k=0;k<rays;k++){
    double a=k*Math.PI*2/rays-spin*.8;
    Vec3 outer=apex.add(Math.cos(a)*(rad*2.1+.6),.28*Math.sin(a*2),Math.sin(a)*(rad*2.1+.6));
    ribbon(s,outer,apex,.018,.14*flash+.02,argb(k%2==0?0xe8d0ff:0x8ae8ff,flash*.84),3);faces+=2;
   }
  }
  // Act 5 (320..398t): Bridge dead 345-400t tail with tranquil fading indigo-gold aurora shimmer.
  if(t>=320&&t<=398&&high>3&&high<196){
   pass|=32;double p=u((t-320)/78.);
   double env=ease(Math.min(1,p/.22))*(1-ease(Math.max(0,(p-.32)/.68)));
   if(env>.005){
    int arcs=quality>0?6:4;double ry=f.ceilingY()-1.1;
    for(int i=0;i<arcs;i++){
     double baseAng=i*Math.PI*2/arcs+t*.004;
     double arcRad=Math.min(18.0,ext*.52)*(0.72+0.24*rnd(seed,620+i));
     Vec3 prev=null;
     for(int j=0;j<=6;j++){
      double q=j/6.,ang=baseAng+(q-.5)*1.25;
      double drop=Math.sin(q*Math.PI)*(1.6+1.1*Math.sin(t*.028+i*1.9));
      Vec3 cur=new Vec3(f.fractureX()+Math.cos(ang)*arcRad,ry-drop,f.fractureZ()+Math.sin(ang)*arcRad);
      if(prev!=null){
       int col=mixRgb(0x4f64e0,0xf4d28b,.5+.5*Math.sin(q*Math.PI+i*.7));
       double w=(.14+.22*Math.sin(q*Math.PI))*env;
       ribbon(s,prev,cur,w,w*.88,argb(col,.52*env*Math.sin(Math.max(.08,q)*Math.PI)),3);faces+=2;
      }
      prev=cur;
     }
    }
   }
  }
  // Threads unwind from the broken vault into the portal, converging from opposite sides.
  if(t>280&&t<398){
   double collapse=ease((t-280)/118.),opacity=Math.sin(Math.PI*collapse);
   for(int sign:new int[]{-1,1}){
    Vec3 prev=null;
    for(int k=0;k<=24;k++){
     double u=k/24.,v=collapse*.81+u*.19;
     double angle=v*11.+sign*t*.024+sign*Math.PI*.5;
     double radius=(1.-v)*(3.6+7.5*Math.sin(Math.PI*v));
     Vec3 cur=new Vec3(f.fractureX()+radius*Math.cos(angle),
       f.ceilingY()-.7+(f.bodyY()+1.1-f.ceilingY())*v,f.fractureZ()+radius*Math.sin(angle));
     double width=.17*opacity*Math.sin(u*Math.PI);
     if(prev!=null){ribbon(s,prev,cur,width,width*.94,argb(sign<0?0xc889ff:0x98efff,.81*opacity),3);faces+=2;}
     prev=cur;
    }
   }
  }
  if(Boolean.getBoolean("copimine.qa.finalBeam")&&faces>0){if(scene!=f.sceneId()){scene=f.sceneId();mask=0;last=-1;}if((pass&~mask)!=0||(long)t-last>=30){last=(long)t;mask|=pass;System.out.println("IV_VICTORY_CODA_NATIVE age="+(int)t+" acts="+pass+" worldMeshFaces="+faces+" radius="+ext+" ceiling="+f.ceilingY());}}
 }
 static Vec3 petal(SealVictoryFrame f,int i,double p,double side){double e=ease(p),r=(1-e)*(2.1+4*rnd(f.seed(),321+i))+.46*Math.sin(p*Math.PI),a=i*2.39996+side*(p*4.8+.35*Math.sin(5*p+i));return new Vec3(f.bodyX()+(f.fractureX()-f.bodyX())*e+Math.cos(a)*r,f.bodyY()+1.3+(f.ceilingY()-f.bodyY()-1.6)*Math.pow(p,.84),f.bodyZ()+(f.fractureZ()-f.bodyZ())*e+Math.sin(a)*r);}
}
