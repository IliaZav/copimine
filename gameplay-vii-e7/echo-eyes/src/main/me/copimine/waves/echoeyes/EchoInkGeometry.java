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
  if(t<20||t>=199)return;
  final double spread=.035+.79*smooth(t,23,50),retire=1-smooth(t,157,200);
  final double radius=spread*(.12+.88*retire);
  final double lift=smooth(t,30,84)*(1-smooth(t,110,152));
  pose.pushPose();pose.translate(0,floor+.012,0);
  out.submitCustomGeometry(pose,INK,(m,b)->{
   double[] r={.001,.51,.90,1},height={.038,.052,.025,0};int[] bands={0x20202b,0x15141d,0x353440};
   for(int ring=0;ring<3;ring++)for(int j=0;j<N;j++){
    int c=bands[ring];if(ring==2&&j%9>4)c=0x24232e;else if((j+ring*3)%11==0)c=0x47205d;
    for(int k=0;k<4;k++){int ri=ring+(k==1||k==2?1:0),index=(j+(k>=2?1:0))%N;
     double a=index*Math.PI*2/N,rr=radius*r[ri]*rad(a,t,ri);
     point(b,m,rr*Math.cos(a),height[ri]*retire,rr*Math.sin(a)*.78,c,light);}
   }
   if(lift>.001){for(int strand=0;strand<8;strand++){
    final int sides=9,levels=16;double H=(strand%3==0?1.67:strand%3==1?1.27:.85)*lift;
    double initial=strand*Math.PI/4;
    for(int row=0;row<levels;row++)for(int j=0;j<sides;j++){
     int c=(j+row*3+strand*2)%17==0?0x592c6b:j%7==1?0x393242:j%7<3?0x242032:0x14111e;
     for(int k=0;k<4;k++){int lr=row+(k>=2?1:0),idx=(j+(k==1||k==2?1:0))%sides;
      double f=(double)lr/levels,a=idx*Math.PI*2/sides;
      double rr=(.085*(1-f)+.012)*Math.min(1,lift*3)*(1+.12*Math.sin(a*3+f*2.7+t*.035));
      double orbit=(.50-.30*Math.sin(f*Math.PI*.72))*(1-.18*smooth(t,55,90));
      double angle=initial+f*(strand%2==0?2.45:-2.14)+t*.017;
      double dx=orbit*Math.cos(angle),dz=orbit*.73*Math.sin(angle);
      point(b,m,dx+rr*Math.cos(a),.024+H*f,dz+rr*Math.sin(a),c,light);}
    }
   }}
  });pose.popPose();
 }
 /** The dark seed is in the vanilla item hand transform, not a second floating weapon.
  * The real item emerges from it as the seed lengthens and thins. */
 public static void grip(PoseStack pose,SubmitNodeCollector out,float g,int light){
  if(g>=1)return;double shrink=1-smooth(g,.25f,.99f),length=.09+.51*g,radius=(.10+.035*Math.sin(g*Math.PI))*shrink;
  out.submitCustomGeometry(pose,INK,(m,b)->{
   for(int row=0;row<8;row++)for(int j=0;j<10;j++)for(int k=0;k<4;k++){
    double f=(row+(k>=2?1:0))/8d,a=(j+(k==1||k==2?1:0))*Math.PI/5;
    double r=radius*(.16+.84*Math.sin(Math.PI*f))*(1+.11*Math.cos(3*a+5*f));
    point(b,m,r*Math.cos(a),length*(f-.35),r*Math.sin(a),j%4==1?0x542760:0x191623,light);
   }
  });
 }
 private EchoInkGeometry(){}
}
