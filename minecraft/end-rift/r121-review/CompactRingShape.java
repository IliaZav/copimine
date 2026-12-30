package me.copimine.client;
import java.util.*;import net.minecraft.world.phys.Vec3;import me.copimine.fabric.*;
/** Same native damaging band, opposite open gaps, author mesh and math clocks for both directions. */
final class CompactRingShape{
 static List<SealSceneKaguneMesh.Rail> rails(Vec3 center,double limit,double axis,double age){
 if(age<0||age>=384||limit<4||limit>128)return List.of();int pass=(int)age/64+1;double t=PhaseFourRingMath.visualAge(age%64,pass);var band=SealSpellShape.ringBand(limit,t);double r=(band.inner()+band.outer())*.5;if(r<.2)return List.of();
 // Fewer, thicker tendrils. Their shoulders and tips rise in succession around both occupied arcs, not as a fence of parallel needles.
 int count=Math.max(1,(int)Math.ceil((Math.PI-.60)*r/1.82));ArrayList<SealSceneKaguneMesh.Rail> out=new ArrayList<>(count*2);
 double near=Math.clamp(r*.28,0,1.0),dir=pass%2==0?-1:1;
 for(int k=0;k<2;k++)for(int j=0;j<count;j++){double span=(Math.PI-.60)/count,theta=axis+k*Math.PI+ .30+(j+.5)*span,wx=Math.cos(theta),wz=Math.sin(theta);
 double ph=theta*4.-age*.12,crest=(1+Math.sin(ph))*.5,h=near*(10.0+6.0*crest);double sweep=near*(1.55+1.6*crest)*dir,side=Math.sin(ph+.55)*.76*near;
 // Clamp the lateral silhouette on both safe lanes: no hitbox or lane-angle change.
 double room=r*Math.min((j+.5)*span,(count-j-.5)*span),width=Math.min(Math.min(.96,r*.30),room*.70);side=Math.clamp(side,-Math.max(0,room-width)*.65,Math.max(0,room-width)*.65);
 Vec3 radial=new Vec3(wx,0,wz),tangent=new Vec3(-wz,0,wx),foot=center.add(radial.scale(r));
 out.add(new SealSceneKaguneMesh.Rail(foot,foot.add(radial.scale(-sweep*.35)).add(tangent.scale(side*.2)).add(0,h*.36,0),foot.add(radial.scale(sweep*.25)).add(tangent.scale(-side*.65)).add(0,h*.92,0),foot.add(radial.scale(sweep)).add(tangent.scale(side)).add(0,h,0),width,theta));}return out;}
}