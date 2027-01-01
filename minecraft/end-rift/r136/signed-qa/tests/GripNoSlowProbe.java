package me.copimine.fabric.event;
import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.predictionengine.predictions.input.impl.ModernInputTransformer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import ac.grim.grimac.utils.math.Vec2;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import io.netty.channel.embedded.EmbeddedChannel;
import me.copimine.fabric.anticheat.ServerAntiCheat;
import me.copimine.fabric.items.EventItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import java.util.UUID;

/** Real server-issued charge + signed native survival fixture, then real Grim inventory and checked prediction model. */
public final class GripNoSlowProbe {
 static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void verify(ServerPlayer p,EmbeddedChannel channel) {
  req(p.gameMode()==GameType.SURVIVAL && p.isUsingItem() && p.getMainHandItem().is(EventItems.CHARGE) && ServerAntiCheat.admitted(true,p),"not genuine signed native charge use");
  var user=new User(channel,ConnectionState.PLAY,ClientVersion.V_26_4,new UserProfile(p.getUUID(),p.getGameProfile().name()));
  user.setEntityId(p.getId()); var manager=com.github.retrooper.packetevents.PacketEvents.getAPI().getProtocolManager(); manager.setChannel(p.getUUID(),channel); manager.setUser(channel,user);
  var g=new GrimPlayer(user);g.platformPlayer=GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromNativePlayerType(p);
  req(g.platformPlayer!=null,"native Grim platform player unavailable");
  g.gamemode=com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL;
  g.inventory.isPacketInventoryActive=false;
  var real=g.inventory.getHeldItem();
  req(real.getType().getName().toString().equals("copimine:rift_charge")&&!real.isEmpty(),"Grim platform did not observe actual held charge");
  req(real.hasComponent(com.github.retrooper.packetevents.protocol.component.ComponentTypes.CUSTOM_DATA),"genuine origin component dropped");
  g.inventory.isPacketInventoryActive=true;g.inventory.inventory.setSelected(0);g.packetStateData.lastSlotSelected=0;
  // Correcting storage must reconcile to native held stack rather than treating it as AIR.
  g.inventory.inventory.getInventoryStorage().setItem(36,real);
  g.packetStateData.setItemInUseHand(com.github.retrooper.packetevents.protocol.player.InteractionHand.MAIN_HAND);g.packetStateData.setSlowedByUsingItem(true);
  var speed=p.getMainHandItem().getOrDefault(DataComponents.USE_EFFECTS,UseEffects.DEFAULT).speedMultiplier();
  var transformer=new ModernInputTransformer();var result=transformer.modifyInput(g,new Vec2(1,0));
  double correct=Math.abs(result.x()-.98f*speed);req(correct<.00001,"native and Grim input disagree: "+result.x()+" / "+speed);
  var check=g.checkManager.getNoSlow();double initial=check.getViolations();
  var point=new Vector3d(p.getX(),p.getY(),p.getZ()); var update=new PositionUpdate(point,point,true,null,null,false);
  for(int i=0;i<8;i++){check.handlePredictionAnalysis(correct);check.onPredictionComplete(new PredictionComplete(correct,update,true));}
  req(check.getViolations()==initial,"legitimate native use input flagged");
  System.out.println("R136_SIGNED_W1_GRIM_INPUT_PASS survival=true attested=true genuineOrigin=true nativeUseSpeed="+speed+" prediction="+result.x()+" noSlowViolations="+check.getViolations());
  // Separate synthetic prediction peer (no native network movement). Normal apple use must still reject mismatched movement.
  var negUser=new User(new EmbeddedChannel(),ConnectionState.PLAY,ClientVersion.V_26_4,new UserProfile(UUID.randomUUID(),"NoSlowFixture"));
  var neg=new GrimPlayer(negUser);neg.gamemode=com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL;
  var apple=ac.grim.grimac.platform.fabric.FabricPlatformServices.conversionUtil().fromFabricItemStack(new ItemStack(Items.GOLDEN_APPLE));
  neg.inventory.isPacketInventoryActive=true;neg.inventory.inventory.setSelected(0);neg.packetStateData.lastSlotSelected=0;
  neg.inventory.inventory.getInventoryStorage().setItem(36,apple);neg.packetStateData.setItemInUseHand(com.github.retrooper.packetevents.protocol.player.InteractionHand.MAIN_HAND);neg.packetStateData.setSlowedByUsingItem(true);
  var noSlow=neg.checkManager.getNoSlow();var before=noSlow.getViolations();
  for(int i=0;i<4;i++){noSlow.handlePredictionAnalysis(.1);noSlow.onPredictionComplete(new PredictionComplete(.1,update,true));}
  req(noSlow.getViolations()>before,"vanilla mismatched-use prediction no longer flagged");
  System.out.println("R136_VANILLA_NOSLOW_NEGATIVE_PASS violations="+noSlow.getViolations());
 }
}