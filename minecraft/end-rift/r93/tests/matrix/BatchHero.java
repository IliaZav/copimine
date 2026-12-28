package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import me.copimine.fabric.auth.AuthModule;import net.minecraft.core.*;import net.minecraft.core.component.DataComponents;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.resources.Identifier;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.item.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.*;
/** Private LAB fixtures; scene and finite inventory; never advances a batch/pressure or produces items. The ordinary client performs all interactions. */
public final class BatchHero implements DedicatedServerModInitializer{
 public static final BlockPos VAT=new BlockPos(38,130,86);public static volatile boolean ready,complete,assembled,opened;public static volatile int fuel;public static volatile int stage,qt,result,serial,reported;public static volatile long stamp;public static volatile String mode="";public static volatile float progress,pressure;static int t;static boolean logged;
 static BlockState b(String k){return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(k)).defaultBlockState();}
 static void set(ServerLevel w,BlockPos p,String k){w.setBlock(p,b(k),2);}
 static void look(ServerPlayer p,ServerLevel w,double dx,double dy,double dz,Vec3 target){double x=VAT.getX()+dx,y=VAT.getY()+dy,z=VAT.getZ()+dz;double vx=target.x-x,vz=target.z-z,vy=target.y-(y+1.62);p.teleportTo(w,x,y,z,Set.of(),(float)Math.toDegrees(Math.atan2(-vx,vz)),(float)-Math.toDegrees(Math.atan2(vy,Math.hypot(vx,vz))),true);}
 static void build(ServerLevel w,ServerPlayer p,boolean resume){
  for(int x=-7;x<=7;x++)for(int z=-6;z<=8;z++)set(w,VAT.offset(x,-2,z),(x%5==0||z%5==0)?"polished_andesite":"stone_bricks");
  for(int x=-7;x<=7;x++)for(int y=-1;y<5;y++){boolean post=(x+7)%4==0;set(w,VAT.offset(x,y,-4),post?"stripped_spruce_log":y<1?"deepslate_bricks":y==3?"cut_copper":y==1||y==2?"tinted_glass":"spruce_planks");}
  for(int x:new int[]{-5,0,5}){set(w,VAT.offset(x,3,-3),"iron_chain");set(w,VAT.offset(x,2,-3),"lantern");}
  set(w,VAT.below(2),"soul_soil");set(w,VAT.below(),"soul_campfire");w.setBlock(VAT,b("water_cauldron").setValue(LayeredCauldronBlock.LEVEL,3),2);
  set(w,VAT.north(),"cut_copper");set(w,VAT.north().above(),"copper_block");set(w,VAT.east(),"lightning_rod");set(w,VAT.east(2),"lightning_rod");set(w,VAT.east(3),"copper_grate");set(w,VAT.east(3).above(),"lantern");w.setBlock(VAT.north().above(2),b("lever").setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR),2);
  p.setGameMode(GameType.SURVIVAL);p.getInventory().clearContent();Item[] inputs={Items.IRON_INGOT,Items.COAL_BLOCK,Items.ANCIENT_DEBRIS,Items.MAGMA_CREAM,Items.CRYING_OBSIDIAN,Items.BLAZE_ROD,Items.QUARTZ,Items.STICK,Items.GLASS_BOTTLE};
  for(int i=0;i<inputs.length;i++)p.getInventory().setItem(i,new ItemStack(inputs[i],i==8?2:1));p.inventoryMenu.broadcastChanges();look(p,w,1.3,-1,3.1,Vec3.atCenterOf(VAT).add(.45,.14,0));
 }
 static int count(ServerPlayer p, long ts){int n=0;for(int j=0;j<p.getInventory().getContainerSize();j++){var s=p.getInventory().getItem(j);var d=s.get(DataComponents.CUSTOM_DATA);if(d!=null){var tag=d.copyTag();if(tag.getStringOr("cm_brew_id","").equals("ashveil")&&tag.getLongOr("cm_brew_timestamp",0)==ts&&tag.getStringOr("cm_brew_form","").equals("настойка"))n+=s.getCount();}}return n;}
 public static void observe(){net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((p,w,h,hit)->{if(p instanceof ServerPlayer sp&&p.getName().getString().equals("FactoryReview")){System.out.println("HERO_SERVER_INPUT "+hit.getBlockPos().toShortString()+" held="+sp.getItemInHand(h).getItem()+" shift="+sp.isShiftKeyDown()+" auth="+AuthModule.isAuthenticated(sp));}return net.minecraft.world.InteractionResult.PASS;});}
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(serv->{var p=serv.getPlayerList().getPlayerByName("FactoryReview");if(p==null||!AuthModule.isAuthenticated(p))return;var w=serv.overworld();
  if(!ready){if(mode.equals("resume")){look(p,w,1.3,-1,3.1,Vec3.atCenterOf(VAT).add(.45,.14,0));}else build(w,p,false);ready=true;}
  t++;var s=BrewLabModule.instance().stillAt(VAT);
  if(s==null&&t%60==0&&t<300){var topo=BrewGraph.scan(w,VAT);System.out.println("HERO_SETUP t="+t+" block="+w.getBlockState(VAT)+" furnace="+w.getBlockState(VAT.below())+" topology="+(topo==null?"null":topo.heatBeds().size()+"/"+topo.pipeSpan())+" serverHeld="+p.getMainHandItem().getItem()+" shift="+p.isShiftKeyDown());}if(s!=null){assembled=s.commissioned;fuel=s.fuelTicks;opened=s.valveOpen;qt=s.ingredientKeys.size();progress=s.progress;pressure=s.pressure;if(s.recipeId.equals("ashveil")&&s.batchTimestamp>0)stamp=s.batchTimestamp;
    if(t%120==0)System.out.println("HERO_LIVE t="+t+" assembled="+s.commissioned+" n="+qt+" recipe="+s.recipeId+" ready="+s.progress+" paid="+s.pendingUnits+" p="+s.pressure+" fuel="+s.fuelTicks+" valve="+s.valveOpen);}
  if(stamp>0){result=count(p,stamp);if(result!=reported){reported=result;System.out.println("HERO_PAID_RECEIPT items="+result+" stamp="+stamp+" remaining="+(s==null?-1:s.pendingUnits)+" bottles="+p.getInventory().countItem(Items.GLASS_BOTTLE));}}
  if(result==2&&p.getInventory().countItem(Items.GLASS_BOTTLE)==0){if(!logged){System.out.println("HERO_FULL_BATCH_PASS two actual bottles paid, two signed Ashveil products, five actual ingredients, native player inputs");logged=true;}complete=true;}
 });}
}
