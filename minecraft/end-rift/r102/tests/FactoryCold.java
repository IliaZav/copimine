package me.copimine.fabric.brew;
import static me.copimine.fabric.brew.BrewLabTrial.*;
import java.util.*;import java.nio.file.*;import com.google.gson.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.resources.Identifier;import net.minecraft.server.MinecraftServer;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.properties.*;
/** Run three separate native JVMs on the same disposable world; shutdown is orderly, not a Runtime.halt. */
public class FactoryCold implements DedicatedServerModInitializer{
 int ticks=0;boolean done;
 final BlockPos p=new BlockPos(231,130,263), h=p.south(9),reserve=p.north(6);final Path receipt=Path.of("cold-step.json");
 static void require(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
 static Item item(String n){return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(n));}
 void build(BlockPos p){
  var w=level;w.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);w.setBlock(p,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),2);
  w.setBlock(p.east(),BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("lightning_rod")).defaultBlockState(),2);w.setBlock(p.east(2),Blocks.BARREL.defaultBlockState(),2);
  w.setBlock(p.north(),BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("copper_block")).defaultBlockState(),2);
  w.setBlock(p.north(2),Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),2);
 }
 static void loadInputs(BlockPos q){use(q,item("white_dye"));use(q,Items.GLOWSTONE_DUST);use(q,Items.RABBIT_FOOT);click(q,PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS));}
 void run(MinecraftServer server)throws Exception{
  level=server.overworld();lab=BrewLabModule.instance();tick=BrewLabModule.class.getDeclaredMethod("onTick",MinecraftServer.class);tick.setAccessible(true);
  brewer=connect(server,"FactoryColdTester",p);
  JsonObject r=Files.exists(receipt)?JsonParser.parseString(Files.readString(receipt)).getAsJsonObject():new JsonObject();
  int step=r.has("step")?r.get("step").getAsInt():1;
  if(step==1){
   build(p);build(h);assemble(p);assemble(h);use(p.below(),Items.LAVA_BUCKET);use(h.below(),Items.LAVA_BUCKET);loadInputs(p);loadInputs(h);
   var s=lab.stillAt(p);var out=lab.stillAt(h);require(s.active&&s.ingredientKeys.size()==4&&out.active&&s.fuelTicks>0,"physical recipe/energy input");
   // Pin only completion clock of the second, independent batch; authentic cook/distribution/collection paths remain in use.
   out.progress=.999999f;out.temperature=.82f;out.pressure=.04f;out.quality=.82f;out.cookSeconds=1;
   var lever=level.getBlockState(p.north(2));((LeverBlock)lever.getBlock()).pull(lever,level,p.north(2),null);advance(20);
   require(s.active&&s.progress<1&&out.barrelFill>=.25f&&s.commissionedLeverState!=null,"separate pending output vs in-flight batch: "+out.barrelFill);
   build(reserve);assemble(reserve);use(reserve.below(),Items.LAVA_BUCKET);advance(12);var rs=lab.stillAt(reserve);
   try{var own=s.getClass().getField("autoValveOwned");var time=s.getClass().getField("autoValveNext");
      // Actuate the separate output station using the production physical valve path, leave the first one manually open.
      lab.golemSetValve(out,true);require(own.getBoolean(out)&&!own.getBoolean(s),"separate output and manual ownership");
      r.addProperty("autoNext",time.getLong(out));}catch(NoSuchFieldException legacy){}
   r.addProperty("reserveFuel",rs.fuelTicks);r.addProperty("reserveCharge",rs.heatCharge);
   brewer.setShiftKeyDown(true);use(reserve,Items.IRON_INGOT);brewer.setShiftKeyDown(false);require(lab.stillAt(reserve)==null,"record dormant reserve");
   var carrier=net.minecraft.world.entity.EntityTypes.COPPER_GOLEM.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);carrier.setPos(p.getX()+1.5,p.getY(),p.getZ()+2.1);carrier.setPersistenceRequired();var cargo=new ItemStack(Items.COPPER_INGOT);cargo.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("FactoryColdCargo"));carrier.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,cargo);require(level.addFreshEntity(carrier),"carrier join");lab.golemManager().bind(carrier,p);r.addProperty("carrier",carrier.getUUID().toString());
   r.addProperty("stamp",s.batchTimestamp);r.addProperty("output",out.barrelStamp);r.addProperty("fill",out.barrelFill);r.addProperty("fuel",s.fuelTicks);r.addProperty("keys",String.join(",",s.ingredientKeys));r.addProperty("progress",s.progress);r.addProperty("step",2);Files.writeString(receipt,r.toString());
   System.out.println("FACTORY_COLD_PREPARED active=true samples="+s.samples.size()+" fuel="+s.fuelTicks+" output="+out.barrelFill+" originalPower=false currentPower="+level.getBlockState(p.north(2)).getValue(BlockStateProperties.POWERED));
  } else if(step==2){
   var s=lab.stillAt(p);var out=lab.stillAt(h);require(s!=null&&out!=null,"COLD_MISSING pre-existing physical stills did not reattach");
   require(s.active&&s.batchTimestamp==r.get("stamp").getAsLong()&&s.samples.size()==4&&String.join(",",s.ingredientKeys).equals(r.get("keys").getAsString()),"active identity & ingredients");
   require(s.samples.stream().anyMatch(x->x.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS)!=null),"complete sample component");
   require(s.fuelTicks>0&&s.fuelTicks<=r.get("fuel").getAsInt()&&s.fuelTicks>=r.get("fuel").getAsInt()-150&&s.progress>=r.get("progress").getAsFloat(),"fuel/progress resumed");
   assemble(reserve);var rs=lab.stillAt(reserve);require(rs!=null&&rs.fuelTicks==r.get("reserveFuel").getAsInt()&&Math.abs(rs.heatCharge-r.get("reserveCharge").getAsFloat())<.00001,"idle disassembled firebox retained exact fuel");
   var carrier=level.getEntity(java.util.UUID.fromString(r.get("carrier").getAsString()));require(carrier instanceof net.minecraft.world.entity.animal.golem.CopperGolem,"persisted golem");
   var held=((net.minecraft.world.entity.animal.golem.CopperGolem)carrier).getMainHandItem();require(held.getCount()==1&&held.getHoverName().getString().equals("FactoryColdCargo"),"golem retained exactly one existing cargo");
   require(s.commissionedLeverState!=null&&!s.commissionedLeverState.getValue(BlockStateProperties.POWERED)&&level.getBlockState(p.north(2)).getValue(BlockStateProperties.POWERED),"original/current valve survive restart");
   if(r.has("autoNext")){var cl=out.getClass();require(cl.getField("autoValveOwned").getBoolean(out)&&!cl.getField("autoValveOwned").getBoolean(s)&&cl.getField("autoValveNext").getLong(out)==r.get("autoNext").getAsLong(),"lost regulator ownership or manual position");System.out.println("FACTORY_REGULATOR_RESTART retained=true separateManual=true");}
   require(out.barrelStamp==r.get("output").getAsLong()&&out.barrelFill==r.get("fill").getAsFloat(),"pending payout unchanged");
   var inventory=(net.minecraft.world.Container)level.getBlockEntity(h.east(2));int count=0;while(out.barrelFill>=.24f){use(h.east(2),Items.GLASS_BOTTLE);require(count<4,"unlimited output");var paid=output(out.barrelStamp,BrewPalette.productSuffix(BrewGraph.OUT_BARREL));inventory.setItem(count,paid.split(1));count++;}inventory.setChanged();
   r.addProperty("paid",count);r.addProperty("step",3);Files.writeString(receipt,r.toString());
   System.out.println("FACTORY_COLD_RESUMED active=true completePotion=true fuel="+s.fuelTicks+" paidUnits="+count+" protectedLever=true reserve=true originalCargo=1");
  } else{
   var out=lab.stillAt(h);require(out!=null&&out.barrelFill<.001f&&out.pendingUnits==0,"spent output replayed");
   var box=(net.minecraft.world.Container)level.getBlockEntity(h.east(2));int units=0;for(int slot=0;slot<box.getContainerSize();slot++){var it=box.getItem(slot);if(!it.isEmpty())units+=it.getCount();}require(units==r.get("paid").getAsInt(),"physical stored products");
   require(!lab.golemCollectBarrel(out,new ItemStack(Items.GLASS_BOTTLE)).getItem().equals(Items.POTION),"duplicate collection");
   System.out.println("FACTORY_COLD_PASS boots=3 active=true completePotion=true retainedHeat=true originalValve=true durablePayout=true noReplay=true");
  }
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{if(done)return;if(++ticks==1){s.overworld().setChunkForced(14,16,true);s.overworld().setChunkForced(14,17,true);s.overworld().getChunk(14,16);s.overworld().getChunk(14,17);}
  if(ticks<45)return;done=true;try{run(s);}catch(Throwable e){e.printStackTrace();System.out.println("FACTORY_COLD_FAIL "+e);}finally{s.halt(false);}});}
}
