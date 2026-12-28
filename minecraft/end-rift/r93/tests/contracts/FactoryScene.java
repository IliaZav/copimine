package me.copimine.fabric.brew;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.*;import net.minecraft.world.level.GameType;import net.minecraft.world.entity.*;import net.minecraft.world.entity.animal.golem.CopperGolem;import net.minecraft.world.phys.*;import java.util.*;
/** Isolated capture-only fixture; deliberately absent from the shipped mod. Ordinary game input commissions and fuels the physical build. */
public class FactoryScene implements DedicatedServerModInitializer{
 static final BlockPos VAT=new BlockPos(8,130,8);static final BlockPos CHEST=VAT.west(2);
 static void set(ServerLevel w,BlockPos p,Block b){w.setBlock(p,b.defaultBlockState(),2);}
 static BlockState block(String id){return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState();}
 static void build(ServerLevel w){
  for(int x=-9;x<=25;x++)for(int z=-7;z<=22;z++){set(w,new BlockPos(x,127,z),block("deepslate_bricks").getBlock());set(w,new BlockPos(x,128,z),((x%5==0||z%5==0)&&x>0)?block("polished_andesite").getBlock():block("stone_bricks").getBlock());}
  for(int x=-2;x<=21;x++)for(int y=129;y<=135;y++){boolean post=(x+2)%5==0;set(w,new BlockPos(x,y,1),post?block("stripped_dark_oak_log").getBlock():y<=130?block("deepslate_bricks").getBlock(): y==134?block("cut_copper").getBlock():block("spruce_planks").getBlock());if(!post&&y>=132&&y<=133)set(w,new BlockPos(x,y,1),block("glass_pane").getBlock());}
  for(int x:new int[]{0,5,10,15,20}){set(w,new BlockPos(x,134,2),block("iron_chain").getBlock());set(w,new BlockPos(x,133,2),block("lantern").getBlock());}
  set(w,VAT.below(),block("magma_block").getBlock());w.setBlock(VAT,block("water_cauldron").getBlock().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),2);
  // Preserve the actual R93 geometry, with copper structure, stepped feed and visible glass sight window.
  BlockPos wall=VAT.north();set(w,wall,block("cut_copper").getBlock());set(w,wall.above(),block("copper_block").getBlock());set(w,wall.above(2),block("cut_copper").getBlock());
  set(w,wall.above().east(),block("copper_grate").getBlock());set(w,wall.above(2).east(),block("oxidized_cut_copper").getBlock());set(w,wall.above().west(),block("orange_stained_glass").getBlock());set(w,wall.above(2).west(),block("orange_stained_glass").getBlock());
  set(w,wall.above(3),block("copper_trapdoor").getBlock());w.setBlock(wall.above(4),block("lightning_rod"),2);
  set(w,VAT.above(2),block("iron_bars").getBlock());w.setBlock(VAT.east(),block("lightning_rod"),2);w.setBlock(VAT.east().above(),block("lightning_rod"),2);set(w,VAT.east(2).above(),block("cut_copper").getBlock());
  set(w,VAT.east(2).above().north(),block("cut_copper").getBlock());w.setBlock(VAT.east(2).above().south(),block("lever").getBlock().defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH),2);
  set(w,VAT.east(2),block("barrel").getBlock());set(w,VAT.east(2).below(),block("tuff_bricks").getBlock());set(w,VAT.west().below(),block("tuff_bricks").getBlock());set(w,VAT.west(),block("anvil").getBlock());set(w,VAT.south().below(),block("tuff_bricks").getBlock());set(w,VAT.south(),block("heavy_weighted_pressure_plate").getBlock());
  set(w,CHEST.below(),block("tuff_bricks").getBlock());set(w,CHEST,block("chest").getBlock());
  for(var pos:new BlockPos[]{new BlockPos(4,129,8),new BlockPos(13,129,10)}){set(w,pos,block("tuff_bricks").getBlock());set(w,pos.above(),block("lantern").getBlock());}
  set(w,new BlockPos(9,129,14),block("stone_bricks").getBlock());if(valveDemo()||calibrating()||trayTest()){set(w,new BlockPos(11,129,12),Blocks.STONE_BRICKS);set(w,new BlockPos(10,129,10),Blocks.STONE_BRICK_SLAB);}
  if(valveDemo()||calibrating()||trayTest()){
   // A sealed two-firebox native installation. The player runs a real batch without a worker, then
   // puts the operator on duty once the gauge approaches the actual closed-valve threshold.
   var v2=VAT.east(); for(var v:new BlockPos[]{VAT,v2}){for(var d:Direction.Plane.HORIZONTAL){var q=v.below().relative(d);if(!q.equals(VAT.below())&&!q.equals(v2.below()))set(w,q,Blocks.POLISHED_BLACKSTONE_BRICKS);}set(w,v.below(),Blocks.LAVA);}
   for(int dx=0;dx<2;dx++)for(int dz=0;dz<1;dz++){var q=VAT.offset(dx,0,dz);for(var d:Direction.Plane.HORIZONTAL){var e=q.below().relative(d);if(e.getX()<VAT.getX()||e.getX()>VAT.getX()+1||e.getZ()<VAT.getZ()||e.getZ()>VAT.getZ())set(w,e,Blocks.POLISHED_BLACKSTONE_BRICKS);}set(w,q.below(),Blocks.LAVA);w.setBlock(q,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),2);}
   w.setBlock(VAT.east(2).above().south(),Blocks.AIR.defaultBlockState(),2);set(w,VAT.east(2),block("copper_block").getBlock());
   w.setBlock(VAT.east(2).south(),Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH),2);
   for(int x=3;x<=16;x++)for(int z=3;z<=12;z++)w.setBlock(new BlockPos(x,136,z),block(x%4==0?"stripped_spruce_log":"spruce_planks"),2);
   for(int x:new int[]{5,9,13}){w.setBlock(new BlockPos(x,135,10),block("iron_chain"),2);w.setBlock(new BlockPos(x,134,10),block("lantern"),2);}
  }
  var c=(Container)w.getBlockEntity(CHEST);c.setItem(0,new ItemStack(Items.LAVA_BUCKET));c.setItem(1,new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_dye")),4));c.setItem(2,new ItemStack(Items.GLOWSTONE_DUST,4));c.setItem(3,new ItemStack(Items.RABBIT_FOOT,4));c.setItem(4,PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS));c.setItem(5,new ItemStack(Items.GLASS_BOTTLE,12));c.setItem(6,new ItemStack(Items.WATER_BUCKET));
 }
 static void pose(ServerPlayer p,double x,double y,double z,Vec3 look){double dx=look.x-x,dy=look.y-(y+1.62),dz=look.z-z;float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz)),pitch=(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));p.teleportTo((ServerLevel)p.level(),x,y,z,Set.of(),yaw,pitch,true);}
 public static volatile boolean bindValveNow=false,alreadyBound=false,finishedVent=false;static boolean valveDemo(){return "single-valve".equals(System.getenv("COPIMINE_REVIEW_KIND"));} static boolean trayTest(){return "single-tray".equals(System.getenv("COPIMINE_REVIEW_KIND"));} public static volatile BlockPos traySpot; public static volatile float trueTray=-1; public static volatile boolean trayFinished=false; static boolean calibrating(){return "single-gauge".equals(System.getenv("COPIMINE_REVIEW_KIND"));} public static volatile int gaugeStage=-1; public static volatile BlockPos gaugeRack; int localGauge=0; int t=0;boolean did=false,wentWide=false;CopperGolem g;String lastTask="";boolean probePower;int ventClose=-1;final boolean isOperator="single-worker".equals(System.getenv("COPIMINE_REVIEW_KIND"))||valveDemo();
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{var w=s.overworld();var p=s.getPlayerList().getPlayerByName("FactoryReview");if(p==null||!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
  if(!did){did=true;build(w);p.setGameMode(GameType.SURVIVAL);p.getInventory().setItem(0,new ItemStack(Items.IRON_INGOT));p.getInventory().setItem(1,new ItemStack(Items.LAVA_BUCKET));p.getInventory().setItem(2,new ItemStack(Items.COPPER_INGOT));p.getInventory().setItem(3,new ItemStack(Items.STICK));p.getInventory().setItem(4,new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_dye")),2));p.getInventory().setItem(5,new ItemStack(Items.GLOWSTONE_DUST,2));p.getInventory().setItem(6,new ItemStack(Items.RABBIT_FOOT,2));p.getInventory().setItem(7,PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS));if(valveDemo()){for(int i=4;i<=6;i++){var a=p.getInventory().getItem(i).copy();a.setCount(8);p.getInventory().setItem(i,a);}for(int i=9;i<=15;i++)p.getInventory().setItem(i,PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS));}
  p.containerMenu.broadcastChanges();pose(p,9.3,129,11.3,Vec3.atCenterOf(VAT).add(0,.35,0));System.out.println("LAB_CAMERA_JOIN realClient=true");}
  if(t==2||t==55||t==80){pose(p,9.3,129,11.3,Vec3.atCenterOf(VAT).add(0,.35,0));}
  t++;var openStill=BrewLabModule.instance().stillAt(VAT);
  if(trayTest()){
    if(openStill!=null&&openStill.commissioned){traySpot=openStill.topo.powderPos();trueTray=openStill.powderFill;
      if(++localGauge==45){Vec3 camera=new Vec3(8.5,130,11.58);set(w,BlockPos.containing(camera).below(),Blocks.STONE_BRICKS);pose(p,camera.x,camera.y,camera.z,Vec3.atCenterOf(traySpot).add(0,.15,0));}
      if(localGauge%60==0)System.out.println("R97_NATIVE_TRAY n="+openStill.ingredientKeys.size()+" fill="+trueTray+" ready="+openStill.progress+" outputs="+openStill.pendingUnits+" w="+w.getGameTime());
    }return;
  }
  if(calibrating()){
   if(openStill==null||!openStill.commissioned)return;
   int k=++localGauge; int stage=k<95?0:k<190?1:k<285?2:k<380?3:k<475?4:5;
   if(gaugeStage!=stage||k==3){gaugeStage=stage;gaugeRack=openStill.topo.rackPos();var f=openStill.toFrame(false);Direction front=Direction.from3DDataValue(Math.clamp(f.frontFace(),2,5));BlockPos seat0=f.valvePos().relative(front.getOpposite()).above(); Vec3 mid=Vec3.atCenterOf(seat0), normal=Vec3.atLowerCornerOf(front.getUnitVec3i()),side=new Vec3(normal.z,0,-normal.x);Vec3 cam=stage<3?mid.add(normal.scale(3.0)).add(0,-1.62,0):stage==3?new Vec3(8.7,130,12.95):stage==4?new Vec3(12.4,130,6.65):new Vec3(5.2,130,11.8);Vec3 look=stage<3?mid.add(normal.scale(.57)):new Vec3(8.65,131.1,8.4);set(w,BlockPos.containing(cam).below(),Blocks.STONE_BRICKS);pose(p,cam.x,cam.y,cam.z,look);System.out.println("R97_NATIVE_GAUGE_STAGE "+stage+" seat="+seat0+" front="+front+" rack="+gaugeRack+" loc="+cam);if(k==1||k==3){p.getInventory().setItem(8,new ItemStack(Items.FERN,2));p.containerMenu.broadcastChanges();}}
   float shown=stage==0?0:stage==1?.3f:stage==2?.7f:.3f;openStill.pressure=shown; if(k%4==0){var q=openStill.toFrame(false);net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,q);}
   return;
  }
  if(valveDemo()&&!bindValveNow&&openStill!=null&&openStill.pressure>=.285f)bindValveNow=true;
  if((!valveDemo()&&t==170||valveDemo()&&bindValveNow)&&g==null){g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPos(valveDemo()?10.5:7.5,129,valveDemo()?11.4:10.15);g.setPersistenceRequired();w.addFreshEntity(g);System.out.println("LAB_GOLEM_SPAWN");}
  if(!isOperator&&t==340)pose(p,11.3,129,12.25,new Vec3(8.7,130.9,8.35));
  if(!isOperator&&t==570)pose(p,5.7,129,11.9,new Vec3(8.6,130.55,8.5));
  if(!isOperator&&t==835)pose(p,12.3,129,11.0,new Vec3(9.2,130.65,8.7));
  if(!wentWide&&isOperator&&(!valveDemo()&&t==280||valveDemo()&&alreadyBound)){wentWide=true;if(valveDemo())pose(p,11.75,130,12.40,new Vec3(10.21,130.15,9.74));else pose(p,9.28,130,14.4,new Vec3(8.55,130.38,8.44));}
  if(isOperator&&g!=null){var ws=BrewLabModule.instance().golemManager().workerState(g.getUUID());var st=BrewLabModule.instance().stillAt(VAT);if(ws!=null&&st!=null){String state=ws.task+"/"+ws.phase;if(!state.equals(lastTask)){lastTask=state;System.out.println("LAB_NATIVE_WORK t="+t+" op="+state+" pos="+g.blockPosition()+" work="+ws.workPos+" held="+g.getMainHandItem().getItem()+" n="+st.ingredientKeys.size()+" p="+st.progress+" press="+st.pressHits+" barrel="+st.barrelFill+" actualPress="+st.topo.pressPos()+" powder="+st.topo.powderPos());}}}
  if(valveDemo()&&openStill!=null&&openStill.commissioned&&t%2==0){
   var pos=openStill.topo.valvePos();boolean power=pos!=null&&w.getBlockState(pos).getOptionalValue(BlockStateProperties.POWERED).orElse(false);
   if(power!=probePower||t%40==0){System.out.println("R96_PRESS_SAMPLE t="+t+" p="+openStill.pressure+" open="+openStill.valveOpen+" lever="+power+" authority="+openStill.autoValveOwned+" world="+w.getGameTime());if(probePower&&!power)ventClose=t;probePower=power;}}
  if(ventClose>0&&t-ventClose>150)finishedVent=true;
  if(t%100==0){var st=BrewLabModule.instance().stillAt(VAT);System.out.println("LAB_FACTORY_FRAME t="+t+" assembled="+(st!=null&&st.commissioned)+" inputs="+(st==null?0:st.ingredientKeys.size())+" progress="+(st==null?0:st.progress)+" portions="+(st==null?0:st.portions)+" pressure="+(st==null?0:st.pressure)+" valve="+(st!=null&&st.valveOpen)+" temp="+(st==null?0:st.temperature)+" golem="+(g!=null&&BrewLabModule.instance().golemManager().busy(g)));}
 });}
}
