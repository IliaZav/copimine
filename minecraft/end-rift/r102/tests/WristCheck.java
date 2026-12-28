package me.copimine.client;
import me.copimine.fabric.KilnMotion;
public final class WristCheck {
 public static void main(String[] args){
  var model=ChameleonGuardianGeometry.load();
  var state=new NativeRenderers.FormState();state.phase=2;
  for(int cast:new int[]{28,29,30}){
   double max=0;
   for(int t=0;t<=170;t++){
    var pose=PhaseThreeMotion.sampleScoped(cast,t,171,t,0,state);
    for(int side:new int[]{-1,1}){
     var h=KilnMotion.handAnchor(0,0,0,0,1,cast,t,t,side);
     var v=model.sealAttachment(pose,side<0?"left_hand_low":"right_hand_low",-side*8f,-21.25f,.5f);
     double dx=h.x()-v.x()/16.,dy=h.y()+v.y()/16.+1.4827062-1.501,dz=h.z()+v.z()/16.;
     max=Math.max(max,Math.sqrt(dx*dx+dy*dy+dz*dz));
    }
   }
   if(!(max<.04))throw new AssertionError(max);
   System.out.println("FK cast="+cast+" samples=342 maxBlocks="+max);
  }
 }
}
