package me.copimine.waves.echoeyes;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
/** A small, lit model built out of opaque surfaces. Scalloped footprint, meniscus and 2 rising
 * filaments rather than a particle storm. Coordinates are local to the tracked actor's real floor. */
public final class EchoInkGeometry {
 private static final RenderType INK=RenderTypes.entityCutout(Identifier.withDefaultNamespace("textures/block/white_concrete.png"));
 private static final int N=28;
 private static float smooth(float t,float a,float b){return EchoPersonalLook.ease(t,a,b);}
 private static double rad(double a,double t,int index){return 1+.106*Math.sin(3*a+.47)+.063*Math.cos(5*a-.75)+.034*Math.sin(8*a+.22)+.014*Math.cos(4*a+t*.035+index*.17);}
 private static int rgb(int value){return 0xff000000|value;}
 private static void point(VertexConsumer b,PoseStack.Pose m,double x,double y,double z,int color,int light){
   b.addVertex(m,(float)x,(float)y,(float)z).setColor(rgb(color)).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(m,0,1,0);
 }
 public static void draw(PoseStack pose,SubmitNodeCollector out,float t,float floor,int light){
  if(t<0||t>=139)return;
  final double spread=.10+.72*smooth(t,0,25),retire=1-smooth(t,96,140);
  final double radius=spread*(.12+.88*retire);
  final double lift=smooth(t,14,70)*(1-smooth(t,73,109));
  pose.pushPose();pose.translate(0,floor+.012,0);
  out.submitCustomGeometry(pose,INK,(m,b)->{
   double[] r={.001,.51,.90,1},height={.038,.052,.025,0};int[] bands={0x20202b,0x15141d,0x353440};
   for(int ring=0;ring<3;ring++)for(int j=0;j<N;j++){
    int c=bands[ring];if(ring==2&&j%9>4)c=0x24232e;
    for(int k=0;k<4;k++){int ri=ring+(k==1||k==2?1:0),index=(j+(k>=2?1:0))%N;
     double a=index*Math.PI*2/N,rr=radius*r[ri]*rad(a,t,ri);
     point(b,m,rr*Math.cos(a),height[ri]*retire,rr*Math.sin(a)*.78,c,light);}
   }
   if(lift>.001){for(int strand=0;strand<3;strand++){
    final int sides=strand==0?16:8,levels=7;double H=(strand==0?1.48:strand==1?.86:.62)*lift;
    for(int row=0;row<levels;row++)for(int j=0;j<sides;j++){
     int c=strand==0?(j%7==1?0x393844:j%7<3?0x24232e:0x17151f):(j%4==0?0x33303c:0x1c1924);
     for(int k=0;k<4;k++){int lr=row+(k>=2?1:0),idx=(j+(k==1||k==2?1:0))%sides;
      double f=(double)lr/levels,a=idx*Math.PI*2/sides,zBias=strand==0?0:strand==1?.23:-.21;
      double rr=strand==0?(.37*Math.pow(1-f,.58)+.035*Math.sin(f*3.1)):(.087*(1-f)+.011);
      rr*=Math.min(1,lift*3)*(1+.054*Math.sin(a*3+f*2.7+t*.035));
      double dx=strand==0?.09*Math.sin(f*3+t*.014)*f:(strand==1?-.31:.28)*(1-f*f);
      double dz=zBias*(1-f)+.063*Math.sin(f*3.6+strand)*f;
      point(b,m,dx+rr*Math.cos(a),.024+H*f,dz+rr*(strand==0?.77:1)*Math.sin(a),c,light);}
    }
   }}
  });pose.popPose();
 }
 private EchoInkGeometry(){}
}
