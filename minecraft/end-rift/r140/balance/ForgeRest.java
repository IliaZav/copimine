package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.world.entity.*;
import net.minecraft.util.Brightness;
import net.minecraft.world.phys.Vec3;
/** Visually connect wrist->idle links even outside the attack window. These resting links do not hit. */
public final class ForgeRest {
 private static final Display.ItemDisplay[][] links=new Display.ItemDisplay[2][9];
 private static final boolean[] visible={false,false};
 static void clear(){for(int i=0;i<2;i++){for(int j=0;j<9;j++){ForgeMesh.remove(links[i][j]);links[i][j]=null;}visible[i]=false;}}
 static void hide(int i){if(!visible[i])return;for(var e:links[i])if(e!=null&&e.isAlive())ForgeMesh.pose(e,e.position(),new Vec3(0,1,0),0,0,0,0);visible[i]=false;}
 static void update(Guardian g){
  if(g.phase()!=2||ForgeChains.actor!=g)return;
  int cast=g.cast(); double t=Math.max(0,g.castAge(0));
  for(int i=0;i<2;i++){
   if(cast==27||cast==30||!ForgeChains.cords[i].nodes.isEmpty()){hide(i);continue;}
   int side=i*2-1;
   var anchor=ForgeChains.hand(g,side,cast,t);
   var f=ForgeChains.forward(g.getYRot());var right=new Vec3(f.z,0,-f.x);
   Vec3 previous=anchor; double sway=Math.sin(g.tickCount*.113+side*1.1);
   for(int j=0;j<9;j++){
    double u=(j+1)/9.;double drop=Math.min(2.12,Math.max(.24,anchor.y-g.getY()-.14));
    var p=anchor.add(right.scale(side*(.21*u+.14*Math.sin(Math.PI*u)))).add(f.scale((-.39+.32*sway)*u*u)).add(0,-drop*u,0);
    var mid=previous.lerp(p,.5);var e=links[i][j];boolean hook=j==8;
    if(e==null||!e.isAlive()){
     e=links[i][j]=ForgeMesh.item(ForgeChains.world,mid,hook?"kiln_chain_hook":"kiln_chain_link",null,false);
     ((me.copimine.fabric.caldera.mixin.DisplayRig)e).cm$light(new Brightness(15,15));
    }
    ForgeMesh.pose(e,mid,p.subtract(previous),hook?.48f:.37f,(float)Math.max(.19,previous.distanceTo(p)*(hook?1.3:1.68)),hook?.48f:.37f,(float)(Math.toRadians(g.getYRot())+(j%2)*Math.PI/2+.065*sway));
    previous=p;
   }
   visible[i]=true;
  }
 }
 public static double outgoing(double d,Entity source){if(!Double.isFinite(d)||d<=0||!(source instanceof Guardian g))return d; return d*switch(g.phase()){case 0,1->1.25;case 2->1.4375;case 3->1.30;default->1.;};}
}
