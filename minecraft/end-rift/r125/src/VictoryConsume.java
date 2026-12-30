package me.copimine.client;
import java.util.*;import me.copimine.fabric.*;import me.copimine.fabric.finalrift.GuardPose;import net.minecraft.world.phys.Vec3;
/** The four same artist meshes survive through the entire take. No cut to a proxy sphere during gathering or ascent. */
final class VictoryConsume {
 static boolean hidden(SealVictoryRenderer.Body b){return b!=null&&Devour.age(b)>=Devour.COMPLETE;}
 static double mantle(double t){return -1-t;}static double e(double a,double b,double t){return Devour.e(a,b,t);}
 static int color(int rgb,double a){return (int)(255*Math.clamp(a,0.,1.))<<24|rgb;}
 static double rnd(long k){k=(k^(k>>>30))*0xbf58476d1ce4e5b9L;k=(k^(k>>>27))*0x94d049bb133111ebL;return ((k^(k>>>31))>>>11)*0x1.0p-53;}
 static Vec3 anchor(SealVictoryFrame f){return new Vec3(f.bodyX(),f.bodyY()+3.50,f.bodyZ());}
 static Vec3 center(SealVictoryFrame f,double t){Vec3 src=anchor(f),dst=new Vec3(f.fractureX(),f.ceilingY()-3.75,f.fractureZ());double hang=e(193,211,t)*(1-e(216,246,t)),flight=e(214,282,t);return src.lerp(dst,flight).add(0,.92*hang+1.6*Math.sin(flight*Math.PI),0);}
 static Vec3 focus(SealVictoryFrame f,double t){return center(f,t).add(0, .45*(1-e(136,170,t)),0);}
 static Vec3 bez(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u){double v=1-u;return a.scale(v*v*v).add(b.scale(3*v*v*u)).add(c.scale(3*v*u*u)).add(d.scale(u*u*u));}
 record Motion(Vec3 root,Vec3 elbow,Vec3 hook,Vec3 point,Vec3 tip,Vec3 f,Vec3 s,Vec3 c,double e,double size,int slot,double t){}
 static Motion motion(SealVictoryFrame f,double t,int i,SealVictoryRenderer.Body b,Devour.Sample geo){double it=Math.min(t,Devour.COMPLETE),sign=(i%2==0?-1:1);var p=SealAscensionLimbs.points(i,b.feet(),b.yaw(),b.pose(),it,Double.NaN,null,Double.NaN,1);var j=GuardPose.scale(p,b.feet(),GuardPose.MASS).getFirst();Vec3 root=new Vec3(j.x(),j.y(),j.z());
 Vec3 fore=SealVictoryTimeline.forward(f),side=new Vec3(-fore.z,0,fore.x).scale(sign);double high=i<2?1:0;Vec3 rest=root.add(side.scale(4.5+.7*high)).add(fore.scale(-1.4+high)).add(0,1.25+1.1*high,0);
 Vec3 hook=root.add(side.scale(2.15)).add(fore.scale(-2.2)).add(0,3.55*high+.8,0),tip=rest,elbow=root.add(side.scale(3.2)).add(fore.scale(-2.1)).add(0,1.3+1.7*high,0),turn=rest.add(side.scale(.25)).add(0,.9,0);
 for(int k=0;k<6;k++){if(i!=Devour.slot(k))continue;double dt=t-Devour.TIMES[k],prep=e(-20,-8,dt)*(1-e(-5,1,dt)),hit=e(-6,1,dt)*(1-e(26,39,dt)),clamp=e(1,8,dt)*(1-e(28,38,dt));double u=e(7,29,dt);
 Vec3 pulled=Devour.world(b,geo.feed(k,u));
 tip=tip.add(side.scale(2.8*prep)).add(0,2.1*prep,0).lerp(pulled.add(fore.scale(-.14)),hit);
 turn=turn.add(side.scale(2.1*prep)).add(0,2.55*prep,0).lerp(pulled.add(fore.scale(1.28)).add(side.scale(.90)).add(0,.25,0),hit);elbow=elbow.add(side.scale(1.6*prep+1.9*hit)).add(0,1.3*prep,0);
 hook=hook.lerp(pulled.add(side.scale(1.65)).add(0,(k<2?.7:-.75)*clamp,0).add(fore.scale(1.55)),hit);}
 double wrap=e((i==0?174:i==1?148:115+i*4.5),202+i*2.,t),radius=2.22-.21*e(190,209,t)-1.96*e(276,287,t);return new Motion(root,elbow,hook,turn,tip,fore,side,center(f,t),wrap,radius,i,t);}
 static Vec3 rail(Motion m,double u){Vec3 live;if(u<=.46)live=bez(m.root,m.root.lerp(m.elbow,.60),m.elbow,m.elbow.lerp(m.hook,.25),u/.46);else if(u<=.83)live=bez(m.elbow.lerp(m.hook,.25),m.hook,m.hook.lerp(m.point,.45),m.point,(u-.46)/.37);else live=bez(m.point,m.point.add(m.point.subtract(m.hook).scale(.15)),m.tip.add(m.point.subtract(m.tip).scale(.53)),m.tip,(u-.83)/.17);
 // Four unequal helices wind from shoulder/hip levels and are still individually recognizable on the flying ball.
 double phase=m.slot*1.5708+(m.slot%2==0?.33:-.11),turn=phase+u*(8.1+.71*m.slot)+e(171,283,m.t)*2.8;
 double lat=-1.24+u*2.52+.22*Math.sin(phase+u*6.28),r=m.size*(1+.07*Math.sin(3*turn+lat));
 Vec3 shell=m.c.add(m.f.scale(r*Math.cos(lat)*Math.cos(turn))).add(m.s.scale((m.slot%2==0?-1:1)*r*Math.cos(lat)*Math.sin(turn))).add(0,r*Math.sin(lat),0);
 double wrap=e(0,1,Math.clamp(m.e*1.30-(1-u)*.3,0.,1.));return live.lerp(shell,wrap);}
 static Vec3 warp(Motion m,Vec3 point,double width){Vec3 base=SealSceneKaguneMesh.base(),tip=SealSceneKaguneMesh.tip();double u=Math.clamp((point.y-base.y)/(tip.y-base.y),0.,1.),du=.0006;Vec3 center=rail(m,u),tangent=rail(m,Math.min(1,u+du)).subtract(rail(m,Math.max(0,u-du))).normalize();
 var reference=new SealSceneKaguneMesh.Rail(Vec3.ZERO,new Vec3(0,1./3,0),new Vec3(0,2./3,0),new Vec3(0,1,0),width,0).warp(point);Vec3 up=m.f.add(m.s.scale(.28)).normalize();Vec3 normal=up.subtract(tangent.scale(up.dot(tangent))).normalize();if(normal.lengthSqr()<.4)normal=new Vec3(0,1,0).cross(tangent).normalize();Vec3 other=normal.cross(tangent).normalize();return center.add(normal.scale(reference.x)).add(other.scale(reference.z));}
 static void artist(SealSceneMesh.Sink s,Motion m){double w=(m.slot<2?.49:.43)*(1+.70*m.e)*(1-e(276,287,m.t));if(w<.01)return;Map<Vec3,Vec3> cache=new HashMap<>();for(var face:SealSceneKaguneMesh.faces()){if(face.vertices().size()!=4)continue;Vec3[] v=face.vertices().stream().map(a->cache.computeIfAbsent(a.source(),q->warp(m,q,w))).toArray(Vec3[]::new);Vec3 norm=v[1].subtract(v[0]).cross(v[2].subtract(v[0])).normalize();double shine=Math.max(0,norm.dot(new Vec3(.48,.827,.29))),rim=Math.pow(Math.abs(norm.z*.52+norm.y*.21),2.6),ridge=.35+.65*shine;int rgb=(int)(87+111*ridge+21*rim)<<16|(int)(43+43*ridge+41*rim)<<8|(int)(128+85*ridge+28*rim);s.face(v[0],v[1],v[2],v[3],4,color(rgb,1),true);}}
 static Vec3 seedPoint(Vec3 c,double a,double b,double r,double t){double cr=1+.09*Math.sin(5*a+2.7*b+t*.018)+.06*Math.sin(9*b-a*.85);return c.add(r*cr*Math.sin(b)*Math.cos(a),r*cr*Math.cos(b)*.97,r*cr*Math.sin(b)*Math.sin(a));}
 static void core(SealSceneMesh.Sink s,Vec3 c,double t,int detail){double r=1.6*e(115,183,t)*(1-e(276,287,t));if(r<.012)return;int n=detail>1?28:18,m=n/2;for(int j=0;j<m;j++)for(int i=0;i<n;i++){double a=i*6.283/n,b=(i+1)*6.283/n,lo=j*Math.PI/m,hi=(j+1)*Math.PI/m;double l=Math.max(0,Math.sin(lo)*.6*Math.sin(a+.7)+Math.cos(lo)*.64),scar=Math.pow(.5+.5*Math.sin(5*a+2.7*lo+t*.018),13);int rgb=(int)(54+74*l+80*scar)<<16|(int)(32+21*l+31*scar)<<8|(int)(65+62*l+97*scar);s.face(seedPoint(c,a,lo,r,t),seedPoint(c,b,lo,r,t),seedPoint(c,b,hi,r,t),seedPoint(c,a,hi,r,t),4,color(rgb,1),true);}}
 static void emit(SealSceneMesh.Sink s,SealVictoryFrame f,double t,int detail){if(t<0||t>=287)return;core(s,center(f,t),t,detail);double it=Math.min(t,Devour.COMPLETE);
 var b=Devour.body(f,it,f.bodyY());
 var geo=new Devour.Sample(b.pose(),SealSceneGripRenderer.fractureTier(3),it);
 for(int i=0;i<4;i++)artist(s,motion(f,t,i,b,geo));}
}
