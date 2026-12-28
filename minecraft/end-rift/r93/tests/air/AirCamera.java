package review;
import me.copimine.fabric.brew.*;import net.minecraft.client.*;import net.minecraft.core.*;import net.minecraft.world.*;import net.minecraft.world.item.*;import net.minecraft.world.phys.*;import java.nio.file.*;
/** Native sample camera. It never writes gameplay state nor synthesizes visual evidence. */
final class AirCamera{
 final ContractCamera pre=new ContractCamera();int state=-1,t,all,hold,partial,marker;boolean end,auth;
 void next(int n){System.out.println("R100_INPUT "+state+"->"+n+" after "+t);state=n;t=0;}
 void shot(Minecraft m,String n){Screenshot.takeScreenshot(m.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(Path.of("r100-"+n+".png"));}catch(Exception e){throw new RuntimeException(e);}});}
 void stop(Minecraft m,boolean yes,String msg){end=true;System.out.println("R100_NATIVE_"+(yes?"PASS ":"FAIL ")+msg+" case="+state+" frames="+pre.film.sent);shot(m,yes?"final":"fail");m.options.keyUse.setDown(false);m.options.keyShift.setDown(false);pre.film.end();m.stop();}
 void point(Minecraft m,Vec3 at){var v=at.subtract(m.player.getEyePosition());m.player.setYRot((float)Math.toDegrees(Math.atan2(-v.x,v.z)));m.player.setXRot((float)-Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))));}
 void axe(Minecraft m){var g=pre.golem(m);if(g==null)return;pre.aim(m,g);pre.select(m,Items.DIAMOND_AXE);m.options.keyUse.setDown(true);if(!AirScene.cleaning&&t%12==7)pre.entity(m,Items.DIAMOND_AXE,false);}
 void tick(Minecraft m){if(end||m.level==null||m.player==null||m.gameMode==null)return;
 if(!auth&&System.getenv("COPIMINE_LOCAL_FIXTURE_ACCOUNT")!=null&&net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(me.copimine.fabric.auth.AuthWire.LoginSubmit.ID)){auth=true;net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new me.copimine.fabric.auth.AuthWire.LoginSubmit(System.getenv("COPIMINE_LOCAL_FIXTURE_ACCOUNT")));}
 if(!AirScene.ready)return;if(AirScene.reason!=0){stop(m,false,"server assertion");return;}
 if(!AirScene.COLD&&!AirScene.submitted){if(!ContractScene.returned){pre.tick(m);return;}AirScene.submitted=true;AirScene.mode=0;m.options.keyShift.setDown(false);pre.select(m,Items.IRON_INGOT);next(0);}
 if(state<0){if(m.gui.screen()!=null)return;next(AirScene.COLD?10:0);}if(m.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen)m.player.closeContainer();t++;all++;pre.film.capture(m);
 if(t>2100||all>6800){stop(m,false,"timeout");return;}
 switch(state){case 0->{if(t==35)shot(m,"01-source");if(t>120){AirScene.mode=2;next(1);}}
 case 1->{if(t==42)shot(m,"02-filtered");if(t>90){AirScene.mode=3;next(2);}}
 case 2->{if(t==75||t==315)shot(m,t==75?"03-in-air":"04-dense-air");if(AirScene.aged){AirScene.mode=4;next(3);}}
 case 3->{if(t==36)shot(m,"05-real-face");if(t>65){AirScene.mode=5;next(4);}}
 case 4->{if(t==31)shot(m,"06-grime");if(t>55)stop(m,true,"warm two heated stations crop test physical film");}
 case 10->{if(t==35)shot(m,"10-cold-golem");if(t>=45&&AirScene.coldRestored){AirScene.phase=1;next(11);}}
 case 11->{axe(m);if(AirScene.cleaning&&++hold>=32){partial=AirScene.soot;m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(m.player);next(12);}}
 case 12->{if(t==28)shot(m,"11-partial-axe");if(t>=45&&!AirScene.cleaning&&AirScene.soot>0){System.out.println("R100_AXE_INTERRUPTED "+partial+"=>"+AirScene.soot+" skipped="+t);AirScene.phase=2;next(13);}}
 case 13->{axe(m);if(t==67)shot(m,"12-scraping");if(AirScene.axeOK){m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(m.player);next(14);}}
 case 14->{if(t==33)shot(m,"13-clean-worker");if(t>52){AirScene.mode=4;AirScene.phase=3;pre.select(m,Items.BRUSH);next(15);}}
 case 15->{var d=AirScene.faceDir;var q=AirScene.facePos;if(q==null||d==null)return;var at=Vec3.atCenterOf(q).add(d.getStepX()*.505,d.getStepY()*.505,d.getStepZ()*.505);point(m,at);pre.select(m,Items.BRUSH);if(t==27)shot(m,"14-wall-before");if(t>35&&t%15==4){if(m.hitResult instanceof BlockHitResult h&&h.getBlockPos().equals(q)&&h.getDirection()==d){m.gameMode.useItemOn(m.player,InteractionHand.MAIN_HAND,h);}else if(t%60==49)System.out.println("R100_PICK_EXPECTED "+q+"/"+d+" actual="+m.hitResult);}
 if(AirScene.faceOK){next(16);}}
 case 16->{if(t==26)shot(m,"15-wall-clean");if(t>45){AirScene.phase=6;AirScene.mode=5;next(19);}}
 case 19->{if(t>18&&AirScene.lightReady)axe(m);if(AirScene.lightClean){m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(m.player);AirScene.phase=4;AirScene.mode=0;next(17);}}
 case 17->{if(t==60)shot(m,"16-vent-filter");if(AirScene.vented){System.out.println("R100_VENT measured "+AirScene.peak+" -> "+AirScene.finalAir);AirScene.phase=5;next(18);}}
 case 18->{if(AirScene.quiet&&t>55){shot(m,"17-clear-after");stop(m,true,"cold axe + interrupted, independent brush, vent & decay");}}
 }}
}
