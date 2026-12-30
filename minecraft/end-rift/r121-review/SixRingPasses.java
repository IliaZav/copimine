package me.copimine.fabric.event;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
/** Six approved complete wave fronts; preserve actual terrain checks on every new lane. */
final class SixRingPasses {
 static boolean open(LastSealController lc,ServerLevel w,Vec3 center,double existing){
  var c=lc.cast;if(c==null||c.wave>=6)return false;
  double axis=existing;
  if(c.wave>0){
    // Change the next gap pair while protecting the two physically traversable lanes.
    // Nearest safe changing angle wins. Retain the last safe passage only when the world offers no alternative.
    boolean found=false;
    for(int i:new int[]{2,-2,3,-3,1,-1,4,-4,5,-5,6,-6,7,-7,8}){
       double a=Math.IEEEremainder(existing+i*Math.PI/16,Math.PI*2);
       if(lc.openPair(w,center,a)){axis=a;found=true;break;}
    }
    if(!found&&!lc.openPair(w,center,existing))return false;
  } else if(!lc.openPair(w,center,axis))return false;
  c.ringAxis=axis;c.hit.clear();
  if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_SIX_RING_PASS index="+(c.wave+1)+" axis="+axis+" prior="+existing+" hitReset="+c.hit.isEmpty());
  return true;
 }
}
