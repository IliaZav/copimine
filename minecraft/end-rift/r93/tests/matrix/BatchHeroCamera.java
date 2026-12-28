package review;
import me.copimine.fabric.brew.BatchHero;import net.minecraft.client.*;import net.minecraft.world.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.*;import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;import net.minecraft.world.entity.player.Input;import java.nio.file.*;import java.io.*;
/** User-path capture only. All item/recipe transitions are accepted by the regular server use-item and use-block handlers. */
final class BatchHeroCamera{
 final RawMovie film=new RawMovie();int t,rest,stirs,assembledAt=-1,stage=0,last=-150;boolean took1,took2,done;final BlockPos v=BatchHero.VAT;
 void img(Minecraft c,String label){Screenshot.takeScreenshot(c.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(Path.of("factory-hero-"+label+".png"));}catch(IOException e){throw new RuntimeException(e);}});}
 void look(Minecraft c,Vec3 goal){var eyes=c.player.getEyePosition();double x=goal.x-eyes.x,y=goal.y-eyes.y,z=goal.z-eyes.z;c.player.setYRot((float)Math.toDegrees(Math.atan2(-x,z)));c.player.setXRot((float)-Math.toDegrees(Math.atan2(y,Math.hypot(x,z))));}
 void shift(Minecraft c,boolean value){c.options.keyShift.setDown(value);c.player.connection.send(new ServerboundPlayerInputPacket(new Input(false,false,false,false,false,value,false)));}
 boolean click(Minecraft c,BlockPos pos,int slot,boolean sneak){
   var eyes=c.player.getEyePosition();var target=Vec3.atCenterOf(pos).add(0,0,.37);if(pos.getY()>v.getY())target=Vec3.atCenterOf(pos).add(0,-.29,0);
   var hit=c.level.clip(new ClipContext(eyes,target.add(target.subtract(eyes).normalize().scale(1.0)),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,c.player));
   if(hit.getType()!=HitResult.Type.BLOCK||!pos.equals(hit.getBlockPos())){System.out.println("HERO_OCCLUDED wanted="+pos.toShortString()+" seen="+hit.getBlockPos().toShortString()+" d="+eyes.distanceTo(target));return false;}
   look(c,hit.getLocation());c.player.getInventory().setSelectedSlot(slot);shift(c,sneak);
   var r=c.gameMode.useItemOn(c.player,InteractionHand.MAIN_HAND,hit);
   System.out.println("HERO_REAL_INPUT t="+t+" target="+pos.toShortString()+" side="+hit.getDirection()+" d="+eyes.distanceTo(hit.getLocation())+" slot="+slot+" shift="+sneak+" result="+r);last=t;return true;
 }
 void tick(Minecraft c){if(c.gui.screen()!=null||!BatchHero.ready||c.player.distanceToSqr(v.getX()+.5,v.getY(),v.getZ()+.5)>35||done)return;t++;
  if(t>3050||!BatchHero.assembled&&t>420){done=true;film.end();System.out.println("HERO_FAILED_TIMEOUT n="+BatchHero.qt+" progress="+BatchHero.progress+" physical="+BatchHero.result);c.stop();return;}
  if(t<=40)return;film.capture(c);if(t==42)img(c,"01-unassembled");
  if(!BatchHero.assembled){if(t%24==4)shift(c,true);if(t>=60&&t-last>=32)click(c,v,0,true);return;}
  if(assembledAt<0){assembledAt=t;shift(c,false);return;}int a=t-assembledAt;
  // Fuel may also be paid at the rim for non-ingredient fuels (coal blocks).
  if(BatchHero.fuel<=0&&a>12&&t-last>=20){if(!click(c,v.below(),1,false))click(c,v,1,false);return;}
  if(BatchHero.fuel<=0)return;
  if(!BatchHero.opened&&a<100&&t-last>=20){if(!click(c,v.north().above(2),7,false)){last=t;}return;}
  if(crossed(a)&&BatchHero.qt<5){if(t-last>=18){click(c,v,2+BatchHero.qt,false);}return;}
  if(BatchHero.qt==5&&stage==0){stage++;img(c,"02-ingredients");}
  var p=BatchHero.progress;if(stirs<3&&p>=new double[]{.24,.49,.74}[stirs]&&p<.95&&t-last>18){click(c,v,7,false);stirs++;if(stirs==2)img(c,"03-boiling");}
  if(BatchHero.qt==5&&p>=1&&BatchHero.result==0&&t-last>=18){click(c,v,8,false);took1=true;}
  if(took1&&BatchHero.result==1&&!took2&&++rest>30){click(c,v,8,false);took2=true;img(c,"04-second-bottle");}
  if(BatchHero.complete&&++rest>115){done=true;img(c,"05-finished");film.end();System.out.println("HERO_REAL_CLIENT_PASS ticks="+t+" actualClipMillis="+film.since());c.stop();}
 }
 boolean crossed(int a){return a>=65&&!took1;}
}
