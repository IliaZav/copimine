package review;
import net.minecraft.client.Minecraft;import net.minecraft.core.*;import net.minecraft.world.*;import net.minecraft.world.item.Items;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;
public class BuildCamera{
 final BlockPos v=new BlockPos(8,130,8);int t=0,f=0,stage=0,age=0;
 void hit(Minecraft c,BlockPos p,Direction d,int slot){c.player.getInventory().setSelectedSlot(slot);var at=Vec3.atCenterOf(p).add(d.getStepX()*.491,d.getStepY()*.491,d.getStepZ()*.491);var h=new BlockHitResult(at,d,p,false);c.gameMode.useItemOn(c.player,InteractionHand.MAIN_HAND,h);System.out.println("LAB_BUILDER_INPUT "+stage+" "+p+" "+d+" "+slot);}
 boolean near(Minecraft c,BlockPos p){return c.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))<18;}
 int step=0,n=0;final RawMovie film=new RawMovie();
 void tick(Minecraft c){
  if(c.level==null||c.player==null||c.gameMode==null||c.gui.screen()!=null||!c.level.hasChunkAt(v)||t==0&&!c.level.getBlockState(v).is(Blocks.WATER_CAULDRON))return;
  if(++t==2)c.gui.hud.toggle();if(t>3)film.capture(c);++n;
  boolean a=me.copimine.fabric.brew.FactoryGrowth.commissioned;int wet=me.copimine.fabric.brew.FactoryGrowth.wetcount,pipes=me.copimine.fabric.brew.FactoryGrowth.pipeCount;
  if(step==0||step==1||step==5){
    boolean need=step!=1;
    if(n==16)c.options.keyShift.setDown(true);
    if(n==29)hit(c,step==5?v.west():v,Direction.UP,0);
    if(n==39)c.options.keyShift.setDown(false);
    if(n>65&&a==need){step++;n=0;}
    else if(n>135){n=0;}
  }else if(step==2){
    if(c.level.getBlockState(v.west()).is(Blocks.CAULDRON)||c.level.getBlockState(v.west()).is(Blocks.WATER_CAULDRON)){step++;n=0;}
    else if(n%22==4)hit(c,v.west().below(),Direction.UP,1);
  }else if(step==3){
    if(wet>=2){step++;n=0;}
    else if(n%22==4)hit(c,v.west(),Direction.UP,2);
  }else if(step==4){
    if(pipes>=6&&near(c,v.west())){step++;n=0;}
    else if(n%18==4)for(int j=3;j<=6;j++)if(c.level.getBlockState(v.east(j)).isAir()){if(near(c,v.east(j-1)))hit(c,v.east(j-1),Direction.EAST,3);break;}
  }else if(step==6){
    if(n==20)hit(c,v,Direction.UP,4);
    if(n>=43&&n<=118&&(n-43)%25==0)hit(c,v,Direction.UP,5+(n-43)/25);
    if(n==140) c.player.getInventory().setSelectedSlot(1);
    if(n==470)me.copimine.fabric.brew.FactoryGrowth.requestValve=true;if(n==500||n==660)hit(c,v.north(2),Direction.NORTH,1);
    if(n==755){System.out.println("LAB_GROWTH_CAPTURE_FINISHED");film.end();c.stop();}
  }
  if(t%40==0)System.out.println("LAB_GROWTH_CLIENT step="+step+" active="+a+" wet="+wet+" pipes="+pipes);
  if(t>2000){film.end();System.out.println("LAB_GROWTH_TIMEOUT step="+step);c.stop();}
 }
}
