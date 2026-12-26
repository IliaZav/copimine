package me.copimine.client;
import static me.copimine.client.InfernoMeshes.*;import java.util.*;import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.core.particles.ParticleTypes;
/** R59. Native floor spans, animated block/fire atlas, physically readable two distinct casting silhouettes.
 * No contact/damage/world change occurs on the client. A visible crest only grows inside an actual signed cell.
 * RING: one continuous rolling molten front. FORGE: separate eruptive vents under three weight-bearing hammers. */
final class FurnaceWaveSurface{
 static P plus(P a,double x,double y,double z){return new P(a.x()+x,a.y()+y,a.z()+z);}
 static P mix(P a,P b,double t){return new P(a.x()+(b.x()-a.x())*t,a.y()+(b.y()-a.y())*t,a.z()+(b.z()-a.z())*t);}
 static P bil(P a,P b,P c,P d,double u,double v){return mix(mix(a,b,u),mix(d,c,u),v);}
 static double noise(long x){return BedrockFissure.noise(x);}static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
 record Cell(int x,int z,int y16,long seed){}record Mouth(Cell anchor,int size){}record Side(Cell c,int dx,int dz){}
 // R66: each root owns an entire measured, contiguous rectangle of real active floor. Surfaces are
 // triangulated inside this convex box, never bridged over a signed hole or onto another terrace.
 record Bounds(int xa,int xb,int za,int zb){P p(Cell c,P eye,double dx,double h,double dz){return new P(Math.clamp(c.x+.5+dx,xa+.018,xb+.982)-eye.x(),c.y16/16.+h-eye.y(),Math.clamp(c.z+.5+dz,za+.018,zb+.982)-eye.z());}}
 static Bounds bounds(Map<Long,Cell> cells,Cell root){int max=0;double score=-1;Bounds ans=new Bounds(root.x,root.x,root.z,root.z);
  for(int l=0;l<=2;l++)for(int r=0;r<=2;r++)for(int a=0;a<=2;a++)for(int b=0;b<=2;b++){
   int nx=l+r+1,nz=a+b+1,v=nx*nz;if(v<max)continue;boolean ok=true;
   for(int x=root.x-l;x<=root.x+r&&ok;x++)for(int z=root.z-a;z<=root.z+b;z++){Cell n=cells.get(key(x,z));if(n==null||Math.abs(n.y16-root.y16)>8){ok=false;break;}}
   double fit=v+.032*Math.min(nx,nz)-.01*(Math.abs(l-r)+Math.abs(a-b));if(ok&&fit>score){score=fit;max=v;ans=new Bounds(root.x-l,root.x+r,root.z-a,root.z+b);}}
  return ans;}
 static final int[][] D={{1,0},{0,1},{-1,0},{0,-1}};
 static final class Topology{
  final LinkedHashMap<Long,Cell> cells=new LinkedHashMap<>();final List<Side> sides=new ArrayList<>();final List<Mouth> mouths=new ArrayList<>();final Map<Long,Bounds> allowed=new HashMap<>();boolean oversize;
  Topology(Shape s){for(var r:((SignedFloorSpans)(Object)s).copimine$floorSpans()){if(r.cells()>129||cells.size()+r.cells()>17000){oversize=true;return;}for(int j=0;j<r.cells();j++){int x=r.x()+j,z=r.z();long k=key(x,z);cells.put(k,new Cell(x,z,r.y16(),k));}}
   for(var c:cells.values())for(var a:D)if(!cells.containsKey(key(c.x+a[0],c.z+a[1])))sides.add(new Side(c,a[0],a[1]));
   Set<Long> visited=new HashSet<>();ArrayDeque<Cell> queue=new ArrayDeque<>();List<Cell> local=new ArrayList<>();
   for(var first:cells.values()){if(!visited.add(first.seed))continue;queue.add(first);local.clear();double sx=0,sz=0;
    while(!queue.isEmpty()){Cell c=queue.removeFirst();local.add(c);sx+=c.x;sz+=c.z;for(var a:D){Cell b=cells.get(key(c.x+a[0],c.z+a[1]));if(b!=null&&Math.abs(c.y16-b.y16)<=12&&visited.add(b.seed))queue.addLast(b);}}
    double x=sx/local.size(),z=sz/local.size();Cell best=first;double ds=Double.POSITIVE_INFINITY;for(var c:local){double d=(c.x-x)*(c.x-x)+(c.z-z)*(c.z-z);if(d<ds){ds=d;best=c;}}mouths.add(new Mouth(best,local.size()));allowed.put(best.seed,bounds(cells,best));}
  }
 }
 static final Map<Shape,Topology> cache=Collections.synchronizedMap(new WeakHashMap<>());static final int MAX=18000;
 static final class Ink{final int cap;final Sink out;int num;Ink(int n,Sink s){cap=n;out=s;}void q(P a,P b,P c,P d,Material m,int col){if(num<cap){num++;out.quad(a,b,c,d,m,col);}}}
 static P ground(Cell c,P eye,double x,double h,double z){return new P(c.x+Math.clamp(x,.001,.999)-eye.x(),c.y16/16.+h-eye.y(),c.z+Math.clamp(z,.001,.999)-eye.z());}
 static P spt(Side s,P eye,double across,double depth,double h){return ground(s.c,eye,.5+(.495-depth)*s.dx-across*s.dz,h,.5+(.495-depth)*s.dz+across*s.dx);}
 static double smooth(double u){u=Math.clamp(u,0,1);return u*u*(3-2*u);}
 // Coherent wave crests: nearby cells share the same world-space noise, instead of identical evenly spaced spikes.
 static double crest(double x,double z,double t){return .62+.18*Math.sin(x*.48+z*.13-t*.17)+.17*Math.sin(z*.79-x*.16+t*.105)+.08*Math.sin(z*1.55+x*.31-t*.12);}
 static int heat(int col){return 0xff000000|col;}
 static void ring(Side s,P eye,double age,int stage,int duration,double ox,double oz,Ink g){Cell c=s.c;double x=c.x+.5,z=c.z+.5,sign=(x-ox)*s.dx+(z-oz)*s.dz,fade=stage==TAIL?1-smooth(age/Math.max(1,duration)):1;
  double left=crest(x+.49*s.dz,z-.49*s.dx,age),right=crest(x-.49*s.dz,z+.49*s.dx,age);double ht=stage==LIVE?2.16:stage==WARN?.07+.1*smooth(age/duration):.22*fade;
  // A low toe outlines even the back of the real contact, but the pressure crest rolls outward, not as a fence.
  double h0=.032;P a=spt(s,eye,-.495,.03,h0),b=spt(s,eye,.495,.03,h0),i=spt(s,eye,.495,.45,h0+.035),j=spt(s,eye,-.495,.45,h0+.035);
  if(stage!=LIVE||sign<0){g.q(a,b,i,j,stage==LIVE?Material.CRACK:Material.BASALT,heat(stage==WARN?0xb5a2a3:0xffe6c6));return;}
  double atL=Math.max(.16,left),atR=Math.max(.16,right);
  P l0=spt(s,eye,-.495,.01,.04),r0=spt(s,eye,.495,.01,.04),l1=spt(s,eye,-.492,.14,ht*atL*.52),r1=spt(s,eye,.492,.14,ht*atR*.52);
  P l2=spt(s,eye,-.485,.43,ht*atL*.79),r2=spt(s,eye,.485,.43,ht*atR*.79);P l3=spt(s,eye,-.485,.72,.07),r3=spt(s,eye,.485,.72,.07);
  g.q(r0,l0,l1,r1,Material.RING_BODY,heat(0xffedcc));g.q(r1,l1,l2,r2,Material.RING_BODY,heat(0xffe1ae));g.q(r2,l2,l3,r3,Material.CRACK,heat(0xeaa78b));
  if(left+right>.85){double w=.22+.20*noise(c.seed+7),h=Math.min(2.34,ht*(.73+.46*Math.max(left,right)));P y0=spt(s,eye,-w,.18,.18),y1=spt(s,eye,w,.16,.13),y2=spt(s,eye,w*.8,.63,h*.90),y3=spt(s,eye,-w*.86,.64,h);
   g.q(y1,y0,y3,y2,Material.RING_LIP,heat(0xffefd7));
   // Curl upward and break back into the real swept cells rather than putting an orange fence on the front.
   if(left+right>1.17){P k0=spt(s,eye,-w*.86,.64,h),k1=spt(s,eye,w*.8,.63,h*.90),b0=spt(s,eye,-w*.56,.81,h*.84),b1=spt(s,eye,w*.49,.81,h*.77);
    g.q(k1,k0,b0,b1,Material.RING_BODY,heat(0xffffe9));g.q(b1,b0,spt(s,eye,-w*.37,.82,h*.63),spt(s,eye,w*.30,.82,h*.60),Material.FORGE_CORE,heat(0xfff1dc));}}
 }
 static void plate(Ink g,Cell c,P eye,double y,Material mat,int col){g.q(ground(c,eye,0,y,0),ground(c,eye,0,y,1),ground(c,eye,1,y,1),ground(c,eye,1,y,0),mat,heat(col));}
 /** Large angular clast, not a meteor attack: thrown only upward from the center of the signed vent. */
 static void clast(Ink g,P p,double size,double ang,double pitch,int seed){P[] q=new P[8];double cs=Math.cos(ang),ss=Math.sin(ang),cp=Math.cos(pitch),sp=Math.sin(pitch);
  for(int n=0;n<8;n++){double x=((n&1)!=0?size:-size)*(.84+.12*noise(seed+n)),y=((n&2)==0?-size:size)*.8,z=((n&4)==0?-size:size)*.89;
   double yy=y*cp-z*sp,zz=y*sp+z*cp;q[n]=plus(p,x*cs+zz*ss,yy,-x*ss+zz*cs);}
  int[][] f={{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}};for(int n=0;n<6;n++){int[] a=f[n];boolean hot=n==Math.floorMod(seed,6);g.q(q[a[0]],q[a[1]],q[a[2]],q[a[3]],hot?Material.CRACK:(n&1)==0?Material.BASALT:Material.FORGE_SKIN,heat(hot?0xffe4bd:(n&1)==0?0xc2a8a2:0xb39c9a));}
 }
 static void mouth(Ink g,Mouth m,P eye,double pa,double age,boolean low){Cell c=m.anchor;double u=Math.clamp(pa/11.,0,1),arc=4*u*(1-u),phase=2*Math.PI*noise(c.seed+11);if(arc<=0)return;int n=low?3:5;
  for(int i=0;i<n;i++){double a=phase+i*2.39996,t=Math.clamp((pa-1.6*noise(c.seed+i*91))/10,0,1),q4=4*t*(1-t),h=Math.min(2.84,(1.6+1.14*noise(c.seed+i*23))*q4),dx=Math.cos(a),dz=Math.sin(a);
   double width=(.18+.16*noise(c.seed+i*37))*(1-.48*t),side=(.21+.20*Math.sin(a+age*.12))*t;
   P p=ground(c,eye,.5+dx*.08,.05,.5+dz*.08),e=plus(p,-dz*width,0,dx*width),r=plus(p,dz*width,0,-dx*width);
   P top=ground(c,eye,.5+dx*side,h,.5+dz*side),tl=plus(top,-dz*width*.55,0,dx*width*.55),tr=plus(top,dz*width*.55,0,-dx*width*.55);
   g.q(e,r,tr,tl,Material.FLAME,heat(i%3==0?0xffeac9:0xfff7df));if(i<2&&t>.09&&t<.96){double rootX=.5+dx*Math.min(.25,side),rootZ=.5+dz*Math.min(.25,side);clast(g,ground(c,eye,rootX,h*.91,rootZ),.14+.15*Math.sin(t*Math.PI),a+t*4,t*3,i+(int)c.seed);}
  }
 }
 static void magmaCore(Ink g,Topology tp,Mouth m,P eye,double pa,double age,long salt,boolean low){
  if(pa<0||pa>=11)return;Cell c=m.anchor;Bounds box=tp.allowed.get(c.seed);double t=Math.clamp((pa+.38)/11.,0,1),p=Math.max(0,4*t*(1-t)),rise=Math.min(1,t/.21),fall=Math.min(1,(1-t)/.55);
  double h=.20+2.74*smooth(rise)*Math.sqrt(fall),rot=2*Math.PI*noise(c.seed^salt),ax=(box.xb-box.xa+1)*.5-.035,az=(box.zb-box.za+1)*.5-.035;
  double bx=(box.xb+box.xa)*.5-c.x,bz=(box.zb+box.za)*.5-c.z;int lobes=low?2:3;
  for(int l=0;l<lobes;l++){double ph=rot+2.39996*l;double x0=bx+(l==0?0:Math.cos(ph)*ax*.43),z0=bz+(l==0?0:Math.sin(ph)*az*.43);
   double rx=Math.min(2.10,ax)*(l==0?.93:.38),rz=Math.min(2.10,az)*(l==0?.93:.38),top=h*(l==0?1:(.57+.27*noise(salt+31*l)));int nj=low?4:6,nk=low?7:10;P[][] v=new P[nj+1][nk];
   for(int j=0;j<=nj;j++){double q=j/(double)nj;
    double taper=(1-.81*Math.pow(q,.75))*(.82+.18*Math.sqrt(p))*(1+.07*Math.sin(age*.36-q*5+ph));
    double drift=q*q*(l==0?.30:.69),sx=x0+ax*drift*Math.cos(ph+.35*Math.sin(q*2.7+age*.13)),sz=z0+az*drift*Math.sin(ph);
    for(int k=0;k<nk;k++){double angle=2*Math.PI*k/nk+.29*Math.sin(q*2.8+age*.14+ph)+ph;double facet=.83+.17*Math.sin(k*2.33-q*3.1+ph);
     v[j][k]=box.p(c,eye,sx+rx*taper*facet*Math.cos(angle),.056+top*q*(.94+.04*Math.sin(k*2.14+age*.3)),sz+rz*taper*facet*Math.sin(angle));}}
   for(int j=0;j<nj;j++)for(int k=0;k<nk;k++){int b=(k+1)%nk;Material mat=(k+l)%4==0&&j>=2?Material.FORGE_CORE:Material.RING_BODY;
    g.q(v[j][b],v[j][k],v[j+1][k],v[j+1][b],mat,heat(k%5==1?0xffbe86:0xfffff2));}
   P crown=box.p(c,eye,x0+ax*(l==0?.30:.69)*Math.cos(ph),Math.min(3,.067+top),z0+az*(l==0?.30:.69)*Math.sin(ph));
   for(int k=0;k<nk;k++)g.q(v[nj][(k+1)%nk],v[nj][k],crown,crown,Material.FORGE_CORE,heat(0xffffef));}
  if(t>.06&&t<.96){int n=low?4:9;for(int i=0;i<n;i++){double a=rot+i*2.39996,u=Math.clamp((t-.05*noise(salt+i*91))/.97,0,1),arc=4*u*(1-u),move=.18+.69*u;
    P o=box.p(c,eye,bx+ax*move*Math.cos(a),.25+arc*(1.71+1.6*noise(c.seed+i*51)),bz+az*move*Math.sin(a));
    double sz=(.10+.15*noise(salt+i*59))*(.55+.45*arc);
    if(i%3==0)clast(g,o,sz,a+t*5,t*4,i+(int)c.seed);else{
     P hi=plus(o,0,sz*1.72,0),lo=plus(o,0,-sz*1.10,0);P[] rim={plus(o,sz,0,0),plus(o,0,0,sz),plus(o,-sz,0,0),plus(o,0,0,-sz)};
     for(int k=0;k<4;k++){int b=(k+1)%4;g.q(rim[b],rim[k],hi,hi,Material.FORGE_CORE,heat(0xffffec));g.q(rim[k],rim[b],lo,lo,Material.CRACK,heat(0xffd288));}}}}
 }
 static void crater(Ink g,Cell c,P eye,int stage,long salt,double ox,double oz){double a=noise(salt+7)*Math.PI*2,cs=Math.cos(a),sn=Math.sin(a),x=c.x+.5,z=c.z+.5,u=x*cs+z*sn,v=-x*sn+z*cs,biome=.57*Math.sin(u*.75+noise(salt+83)*6.28+.57*Math.sin(v*.62))+.31*Math.cos(v*.82+noise(salt+41)*6.28)+.12*noise(c.seed^salt);
  double y;Material mat;if(biome>.31){mat=stage==LIVE?Material.FORGE_CORE:Material.CRACK;y=.029;}else if(biome>-.13){mat=Material.CRACK;y=.084;}else{mat=Material.BASALT;y=.146+.08*noise(c.seed^salt);}
  plate(g,c,eye,y,mat,mat==Material.BASALT?0xd9cace:stage==LIVE?0xfff2d8:0xe9c9b2);
  if(y>.08){P a0=ground(c,eye,.001,y,.001),b=ground(c,eye,.999,y,.001),d=ground(c,eye,.001,y,.999),e=ground(c,eye,.999,y,.999);double dh=.027-y;
   g.q(a0,b,plus(b,0,dh,0),plus(a0,0,dh,0),mat,heat(0xbdaa9b));g.q(e,d,plus(d,0,dh,0),plus(e,0,dh,0),mat,heat(0xbaaa9e));g.q(d,a0,plus(a0,0,dh,0),plus(d,0,dh,0),mat,heat(0xb6a398));g.q(b,e,plus(e,0,dh,0),plus(b,0,dh,0),mat,heat(0xb6a398));}
 }
 static int emit(Shape sh,int kind,int stage,double age,int duration,int quality,P eye,double ox,double oz,int budget,Sink original){return draw(sh,kind,stage,age,duration,quality,eye,ox,oz,budget,original,false,0L);}
 static int submit(Shape sh,int kind,int stage,double age,int duration,int quality,P eye,double ox,double oz,int budget,Sink original,LevelSubmitContext context,me.copimine.fabric.InfernoFrame frame){
  if(kind!=RING&&kind!=FORGE)return emit(sh,kind,stage,age,duration,quality,eye,ox,oz,budget,original);List<FurnaceAtlasPass.Face> fs=new ArrayList<>();int n=draw(sh,kind,stage,age,duration,quality,eye,ox,oz,budget,(a,b,c,d,m,col)->fs.add(new FurnaceAtlasPass.Face(a,b,c,d,m,col)),true,Long.rotateLeft(frame.generation(),19)^frame.id());FurnaceAtlasPass.add(context.submitNodeCollector(),fs);return n;}
 static int draw(Shape sh,int kind,int stage,double age,int duration,int quality,P eye,double ox,double oz,int budget,Sink original,boolean visual,long castSalt){if(sh==null||eye==null||!Double.isFinite(age)||age<0||duration<=0||age>duration||budget<1)return 0;int limit=Math.min(budget,MAX);
  if(kind!=RING&&kind!=FORGE){
   ClientLevel world=(kind==FLOOR&&stage==LIVE)?readyParticleLevel(FLOOR):null;
   ArrayList<P> boilPts=world!=null?new ArrayList<>(64):null;
   ArrayList<P> edgePts=world!=null?new ArrayList<>(32):null;
   int emitted=sh.emit(kind,stage,age,duration,quality,eye,ox,oz,limit,(a,b,c,d,m,col)->{
    boolean flat=Math.max(Math.abs(a.y()-c.y()),Math.abs(b.y()-d.y()))<.021;
    double span=Math.max(Math.abs(a.x()-c.x())+Math.abs(a.z()-c.z()),Math.abs(b.x()-d.x())+Math.abs(b.z()-d.z()));
    if(boilPts!=null){
     double wx=(a.x()+b.x()+c.x()+d.x())*.25+eye.x();
     double wy=(a.y()+b.y()+c.y()+d.y())*.25+eye.y();
     double wz=(a.z()+b.z()+c.z()+d.z())*.25+eye.z();
     if(Double.isFinite(wx+wy+wz)){
      if(flat&&boilPts.size()<96&&(m==Material.CRACK||m==Material.FORGE_CORE))boilPts.add(new P(wx,wy,wz));
      else if(!flat&&edgePts.size()<48)edgePts.add(new P(wx,wy,wz));
     }
    }
    if(kind==FLOOR&&flat&&(m==Material.BASALT||m==Material.CRACK)&&span>.34){double v=.37+.12*Math.sin((a.x()+eye.x())*1.53+(a.z()+eye.z())*2.71);original.quad(bil(a,b,c,d,0,v),bil(a,b,c,d,1,v+.21),bil(a,b,c,d,1,v+.30),bil(a,b,c,d,0,v+.115),Material.CRACK,col);return;}
    original.quad(a,b,c,d,m,col);
   });
   if(world!=null)floorParticles(world,boilPts,edgePts,quality);
   return emitted;
  }
  var tp=cache.computeIfAbsent(sh,Topology::new);if(tp.oversize||tp.cells.isEmpty())return 0;Ink g=new Ink(limit,original);double pa=InfernoMeshes.pulseAge(age);
  if(kind==RING){for(var s:tp.sides){if(g.num>=g.cap)break;ring(s,eye,age,stage,duration,ox,oz,g);}}
  else {for(var c:tp.cells.values()){if(g.num>=g.cap)break;crater(g,c,eye,stage,castSalt,ox,oz);}
   if(stage==LIVE&&pa>=0)for(var m:tp.mouths){magmaCore(g,tp,m,eye,pa,age,castSalt,quality==0);mouth(g,m,eye,pa,age,quality==0);}}
  if(visual&&stage==LIVE)particles(tp,kind,pa,quality);return g.num;}
 static ClientLevel particleWorld;static long[] last={Long.MIN_VALUE,Long.MIN_VALUE,Long.MIN_VALUE};
 private static ClientLevel readyParticleLevel(int kind){
  var mc=Minecraft.getInstance();if(mc==null)return null;
  var world=mc.level;if(world==null)return null;
  if(world!=particleWorld){particleWorld=world;Arrays.fill(last,Long.MIN_VALUE);}
  return world.getGameTime()==last[kind]?null:world;
 }
 private static void floorParticles(ClientLevel world,List<P> boil,List<P> edge,int quality){
  if(boil.isEmpty()&&edge.isEmpty())return;
  long tick=world.getGameTime();last[FLOOR]=tick;
  int cap=quality==0?12:28;int n=0;long salt=tick*0x9e3779b9L;
  int edgeBudget=Math.min(edge.size(),cap/2);
  for(int i=0;i<edgeBudget&&n<cap;i++){
   int idx=Math.floorMod((int)Math.round(noise(salt+i*31)*edge.size()),edge.size());
   var p=edge.get(idx);
   double jx=(noise(salt+i*13)-.5)*.35,jz=(noise(salt+i*17)-.5)*.35;
   world.addParticle(i%3==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.SMALL_FLAME,p.x()+jx,p.y()+.10,p.z()+jz,0,.045+.04*noise(salt+i*23),0);
   n++;
  }
  for(int i=0;i<boil.size()&&n<cap;i++){
   int idx=Math.floorMod((int)Math.round(noise(salt+211+i*29)*boil.size()),boil.size());
   var p=boil.get(idx);
   double jx=(noise(salt+i*41)-.5)*.55,jz=(noise(salt+i*43)-.5)*.55;
   int mode=Math.floorMod(i+(int)tick,5);
   var type=mode==0?ParticleTypes.LAVA:mode<=2?ParticleTypes.FLAME:mode==3?ParticleTypes.ASH:ParticleTypes.LARGE_SMOKE;
   double vy=mode==0?.11+.08*noise(salt+i*53):mode<=2?.04+.05*noise(salt+i*59):.035;
   world.addParticle(type,p.x()+jx,p.y()+.14,p.z()+jz,(noise(salt+i*61)-.5)*.025,vy,(noise(salt+i*67)-.5)*.025);
   n++;
  }
 }
 static void particles(Topology t,int kind,double pa,int quality){
  var world=readyParticleLevel(kind);if(world==null)return;
  long tick=world.getGameTime();
  if(kind==FORGE&&pa<0)return;
  last[kind]=tick;int n=0,cap=kind==FLOOR?(quality==0?12:28):(quality==0?9:22);long salt=tick*0x85ebca6bL;
  if(kind==FLOOR){
   // Boiling & edge-warning particles directly from Topology if invoked on FLOOR cells.
   for(var s:t.sides){if(n>=cap)break;var c=s.c;if(noise(salt^c.seed)>.18)continue;
    world.addParticle(n%3==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.SMALL_FLAME,c.x+.5+s.dx*.45,c.y16/16.+.16,c.z+.5+s.dz*.45,.025*s.dx,.05+.04*noise(c.seed+salt),.025*s.dz);n++;}
   for(var c:t.cells.values()){if(n>=cap)break;if(noise(salt+17^c.seed)>.14)continue;
    world.addParticle(n%4==0?ParticleTypes.LAVA:n%2==0?ParticleTypes.FLAME:ParticleTypes.ASH,c.x+.5+(noise(c.seed+salt+3)-.5)*.6,c.y16/16.+.12,c.z+.5+(noise(c.seed+salt+5)-.5)*.6,0,.06+.06*noise(c.seed+salt+7),0);n++;}
  }else if(kind==RING){
   for(var s:t.sides){var c=s.c;if(n>=cap)break;double q=noise(salt^c.seed);if(q>.09)continue;double x=c.x+.5+(q-.04),z=c.z+.5;world.addParticle(n%4==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.FLAME,x,c.y16/16.+.22,z,.035*s.dx,.036+.064*noise(c.seed+salt+11),.035*s.dz);n++;}
  }else for(var m:t.mouths){if(n>=cap)break;var c=m.anchor;double a=2*Math.PI*noise(c.seed+salt);world.addParticle(ParticleTypes.LAVA,c.x+.5,c.y16/16.+.43,c.z+.5,.09*Math.cos(a),.18+.12*noise(salt+27),.09*Math.sin(a));if(n%3==0)world.addParticle(ParticleTypes.LARGE_SMOKE,c.x+.5,c.y16/16.+.85,c.z+.5,0,.065,0);n++;}
 }
}
