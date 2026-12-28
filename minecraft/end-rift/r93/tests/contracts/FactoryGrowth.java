package me.copimine.fabric.brew;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.minecraft.core.*;
import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.GameType;import java.util.*;
/** Private demo only: support blocks and sample inventory. Every comparison block is placed with the real client's hand. */
public class FactoryGrowth implements DedicatedServerModInitializer {
 public static volatile boolean commissioned=false,requestValve=false;public static volatile int vcount=0,wetcount=0,pipeCount=0;public static volatile float pressure=0;
 static final BlockPos P=new BlockPos(8,130,8);int t=0;boolean did=false,mid=false,back=false,atVat=false,atValve=false;
 static void room(ServerLevel w){
  for(int x=1;x<21;x++)for(int z=3;z<15;z++)w.setBlock(new BlockPos(x,128,z),FactoryScene.block((x%4==0&&z%4==0)?"polished_andesite":"stone_bricks"),2);
  for(int x=1;x<=20;x++)for(int y=129;y<=133;y++)w.setBlock(new BlockPos(x,y,13),FactoryScene.block(x%5==1?"stripped_dark_oak_log":y==129?"deepslate_bricks":y==131||y==132?"glass":"spruce_planks"),2);
  // Enclosed workshop instead of an outdoor chimney: valve use must produce a measurable gauge response.
  for(int x=3;x<=17;x++)for(int z=3;z<=12;z++)w.setBlock(new BlockPos(x,136,z),FactoryScene.block((x%4==0)?"stripped_spruce_log":"spruce_planks"),2);
  for(int x:new int[]{5,10,15}){w.setBlock(new BlockPos(x,135,10),FactoryScene.block("iron_chain"),2);w.setBlock(new BlockPos(x,134,10),FactoryScene.block("lantern"),2);}
  // Signature of the hot chemistry run: a contained vanilla lava firebox + second magma bed.
  // Contrast the already filmed cool single-bed rig. Never change server pressure or progression directly.
  for(var d:Direction.Plane.HORIZONTAL)w.setBlock(P.below().relative(d),Blocks.STONE_BRICKS.defaultBlockState(),2);
  w.setBlock(P.below(),Blocks.LAVA.defaultBlockState(),2);w.setBlock(P,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),2);
  w.setBlock(P.west().below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
  w.setBlock(P.north(),FactoryScene.block("copper_block"),2);
  w.setBlock(P.north(2),Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),2);
  w.setBlock(P.east(),FactoryScene.block("lightning_rod").setValue(BlockStateProperties.FACING,Direction.EAST),2);w.setBlock(P.east(2),FactoryScene.block("lightning_rod").setValue(BlockStateProperties.FACING,Direction.EAST),2);
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{var p=s.getPlayerList().getPlayerByName("FactoryReview");if(p==null)return;var w=s.overworld();if(!did){
  did=true;room(w);p.setGameMode(GameType.SURVIVAL);
  var inv=p.getInventory();inv.setItem(0,new ItemStack(Items.IRON_INGOT));inv.setItem(1,new ItemStack(Items.CAULDRON));inv.setItem(2,new ItemStack(Items.WATER_BUCKET));inv.setItem(3,new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("lightning_rod")),6));inv.setItem(4,new ItemStack(Items.LAVA_BUCKET));inv.setItem(5,new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("white_dye"))));inv.setItem(6,new ItemStack(Items.GLOWSTONE_DUST));inv.setItem(7,new ItemStack(Items.RABBIT_FOOT));inv.setItem(8,PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS));
  p.containerMenu.broadcastChanges();FactoryScene.pose(p,6.65,129,5.7,Vec3.atCenterOf(P).add(0,.15,0));System.out.println("LAB_GROWTH_JOIN");}
  if(++t%5==0){var q=BrewGraph.scan(w,P);var l=BrewLabModule.instance();var st=l.nearestStill(w,P,4);if(q!=null){
    var a=new BrewLabModule.Still(w,q);commissioned=st!=null&&st.commissioned;vcount=q.vatCount();wetcount=BrewLabModule.capacity(a);pipeCount=q.pipeSpan();pressure=st==null?0:st.pressure;if(t%30==0)System.out.printf(java.util.Locale.ROOT,"LAB_GROWTH t=%d vats=%d wet=%d pipes=%d cool=%.3f valve=%s assembled=%s pressure=%.3f%n",t,q.vatCount(),BrewLabModule.capacity(a),q.pipeSpan(),q.pipeCoolingBonus(),q.valveOpenFromWorld(),st!=null&&st.commissioned,st==null?0:st.pressure);if(t%30==0&&st!=null)System.out.println("LAB_GAUGE fuel="+st.fuelTicks+" temp="+st.temperature+" n="+st.ingredientKeys.size()+" reaction="+st.active+" open="+st.valveOpen+" pressure="+st.pressure+" exhaust="+st.topo.hasOutdoorExhaust());
    if(!mid&&q.vatCount()==2&&BrewLabModule.capacity(a)==2){mid=true;FactoryScene.pose(p,12.3,129,6.25,new Vec3(11.9,130.3,8.5));}
    if(mid&&!back&&q.pipeSpan()>=6){back=true;FactoryScene.pose(p,7.3,129,4.95,new Vec3(8.15,130.45,7.6));}
   if(back&&commissioned&&!atVat){atVat=true;FactoryScene.pose(p,8.22,129,10.7,new Vec3(8.5,130.2,8.5));}
   if(atVat&&!atValve&&requestValve){atValve=true;FactoryScene.pose(p,7.3,129,4.95,new Vec3(8.3,130.34,6.6));}
  }}
 });}
}
