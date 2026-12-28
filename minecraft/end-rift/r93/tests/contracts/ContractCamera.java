package review;
import me.copimine.fabric.brew.*;import net.minecraft.client.*;import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;import net.minecraft.core.*;import net.minecraft.world.*;import net.minecraft.world.entity.animal.golem.*;import net.minecraft.world.item.*;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.phys.*;import java.nio.file.*;import java.io.*;
public final class ContractCamera{
 int state=-1,t,all,releaseAt,partialPct;boolean end,auth,holding,breakStarted;final RawMovie film=new RawMovie();
 void shot(Minecraft m,String n){Screenshot.takeScreenshot(m.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(Path.of("r99-"+n+".png"));}catch(Exception e){throw new RuntimeException(e);}});}
 void next(int n){System.out.println("R99_INPUT_STATE "+state+" -> "+n+" ticks="+t);state=n;t=0;}
 void stop(Minecraft m,boolean pass,String why){end=true;System.out.println("R99_NATIVE_"+(pass?"PASS":"FAIL")+" cold="+ContractScene.COLD+" "+why+" state="+state+" soot="+ContractScene.soot+" ticks="+all);shot(m,pass?"done":"fail");m.options.keyUse.setDown(false);m.options.keyShift.setDown(false);film.end();m.stop();}
 int slot(Minecraft m,Item item){for(int i=0;i<9;i++)if(m.player.getInventory().getItem(i).is(item))return i;return -1;}
 void select(Minecraft m,Item it){int i=slot(m,it);if(i>=0)m.player.getInventory().setSelectedSlot(i);}
 CopperGolem golem(Minecraft m){for(var g:m.level.getEntitiesOfClass(CopperGolem.class,m.player.getBoundingBox().inflate(40)))if(g.getUUID().equals(ContractScene.id))return g;return null;}
 void aim(Minecraft m,CopperGolem g){var delta=g.getBoundingBox().getCenter().subtract(m.player.getEyePosition());m.player.setYRot((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));m.player.setXRot((float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z))));}
 void entity(Minecraft m,Item tool,boolean shift){var g=golem(m);if(g==null)return;aim(m,g);select(m,tool);m.options.keyShift.setDown(shift);if(t%16==8)m.gameMode.interact(m.player,g,new EntityHitResult(g),InteractionHand.MAIN_HAND);}
 void block(Minecraft m,int mode,BlockPos pos,boolean shift,Item it){ContractScene.mode=mode;m.options.keyShift.setDown(shift);select(m,it);if(t>=12&&t%25==16)FactoryCamera.click(m,pos,slot(m,it));}
 void tick(Minecraft m){if(end||m.level==null||m.player==null||m.gameMode==null)return;if(!auth&&System.getenv("COPIMINE_LOCAL_FIXTURE_ACCOUNT")!=null&&net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(me.copimine.fabric.auth.AuthWire.LoginSubmit.ID)){auth=true;net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new me.copimine.fabric.auth.AuthWire.LoginSubmit(System.getenv("COPIMINE_LOCAL_FIXTURE_ACCOUNT")));}
 if(!ContractScene.ready)return;if(state<0){if(m.gui.screen()!=null)return;next(ContractScene.COLD?20:0);}if(m.gui.screen() instanceof AbstractContainerScreen)m.player.closeContainer();t++;all++;film.capture(m);
 if(t>(state==7?2400:500)||all>6500){stop(m,false,"timeout");return;}switch(state){
 case 0->{block(m,0,ContractScene.A,true,Items.IRON_INGOT);if(ContractScene.aOn)next(1);}
 case 1->{block(m,1,ContractScene.B,true,Items.IRON_INGOT);if(ContractScene.bOn){next(10);}}
 case 10->{block(m,1,ContractScene.B.below(),false,Items.LAVA_BUCKET);if(ContractScene.secondHot){ContractScene.mode=2;next(2);}}
 case 2->{ContractScene.mode=2;if(t>12)entity(m,Items.IRON_INGOT,true);if(ContractScene.stage==1){m.options.keyShift.setDown(false);next(3);}}
 case 3->{block(m,0,ContractScene.A,false,Items.IRON_INGOT);if(ContractScene.stage==2)next(4);}
 case 4->{block(m,3,ContractScene.IN,false,Items.IRON_INGOT);if(ContractScene.stage==3)next(5);}
 case 5->{block(m,4,ContractScene.OUT,false,Items.IRON_INGOT);if(ContractScene.stage==4){ContractScene.mode=2;next(6);}}
 case 6->{if(t>12)entity(m,Items.IRON_INGOT,true);if(ContractScene.bound&&ContractScene.stage==0&&(!ContractScene.COLD||ContractScene.reappointed)){m.options.keyShift.setDown(false);ContractScene.mode=0;next(ContractScene.COLD?24:7);}}
 case 7->{if(t==35)shot(m,"01-appointed");if(ContractScene.returned&&ContractScene.otherSafe){ContractScene.phase=1;ContractScene.mode=5;next(8);}}
 case 8->{if(t==35)shot(m,"02-heavy-soot");if(t>=60&&ContractScene.soot>75){ContractScene.phase=2;next(9);}}
 case 9->{if(t>50&&Files.isRegularFile(Path.of("r99-cold-card.json")))stop(m,true,"twoWorkingMachines exactInputPaid singleEmptyBucketAtOutput foreignUnchanged warmSave");}
 case 20->{if(!ContractScene.restored)return;ContractScene.mode=3;select(m,Items.DIAMOND_AXE);if(t>=20&&m.level.getBlockState(ContractScene.IN).is(Blocks.CHEST)){var v=Vec3.atCenterOf(ContractScene.IN).subtract(m.player.getEyePosition());m.player.setYRot((float)Math.toDegrees(Math.atan2(-v.x,v.z)));m.player.setXRot((float)-Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))));m.options.keyAttack.setDown(true);if(m.hitResult instanceof BlockHitResult h&&h.getBlockPos().equals(ContractScene.IN)&&!m.gameMode.isDestroying()&&t%8==0)m.gameMode.startDestroyBlock(ContractScene.IN,h.getDirection());}if(ContractScene.brokenOnly){m.options.keyAttack.setDown(false);m.gameMode.stopDestroyBlock();next(21);}}
 case 21->{if(t==22||t%45==22)FactoryCamera.click(m,ContractScene.IN.below(),slot(m,Items.CHEST));if(ContractScene.replacedStillStopped&&t>=55){shot(m,"03-replaced-stopped");ContractScene.phase=4;ContractScene.mode=2;next(2);}}
 case 24->{ContractScene.mode=5;if(t>=20){ContractScene.phase=5;var g=golem(m);if(g!=null){aim(m,g);select(m,Items.BRUSH);m.options.keyUse.setDown(true);if(!ContractScene.cleaning&&t%16==8)entity(m,Items.BRUSH,false);}}
 if(ContractScene.cleaning&&++releaseAt>=36){partialPct=ContractScene.soot;m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(m.player);next(25);}}
 case 25->{if(t==20)shot(m,"04-brush-interrupted");if(t>=45&&!ContractScene.cleaning&&ContractScene.soot>0){System.out.println("R99_BRUSH_CANCEL soot="+partialPct+" remaining="+ContractScene.soot);next(26);}}
 case 26->{ContractScene.mode=6;var g=golem(m);if(g!=null&&t>15){aim(m,g);select(m,Items.BRUSH);m.options.keyUse.setDown(true);if(!ContractScene.cleaning&&t%16==8)entity(m,Items.BRUSH,false);}if(t==80)shot(m,"05-brushing");if(ContractScene.clean){m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(m.player);next(27);}}
 case 27->{if(t==24)shot(m,"06-clean");if(t>=45){ContractScene.phase=6;entity(m,Items.SHEARS,true);}if(ContractScene.free&&ContractScene.otherSafe){m.options.keyShift.setDown(false);stop(m,true,"coldRestore exactIDs noNeighbourFallback replacedSameBlockRefuses brushes120t itemDurability="+m.player.getInventory().getItem(slot(m,Items.BRUSH)).getDamageValue()+" shearsRestoresVanilla");}}
 }}
}
