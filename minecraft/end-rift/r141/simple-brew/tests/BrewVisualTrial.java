package me.copimine.client.brew;
import java.util.*;
import io.netty.buffer.Unpooled;
import me.copimine.fabric.brew.SimpleBrewFrame;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

/** Headless official registry wire codec and bounded native model placement. */
public final class BrewVisualTrial {
 static int checks=0;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void rejects(Runnable x,String why){try{x.run();throw new AssertionError(why);}catch(IllegalArgumentException good){checks++;}}
 static final UUID ID=new UUID(123,456);
 static SimpleBrewFrame frame(List<BlockPos> cells,float water,int phase,boolean remove,List<ItemStack> items){return new SimpleBrewFrame(ID,"minecraft:overworld",cells,0x765390,water,.45f,phase,4,true,remove,items);}
 static RegistryFriendlyByteBuf buf(){return new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));}
 static void old(RegistryFriendlyByteBuf b,SimpleBrewFrame v){b.writeUUID(v.id());b.writeUtf(v.dimension(),128);b.writeVarInt(v.cells().size());for(var p:v.cells())b.writeBlockPos(p);b.writeInt(v.color());b.writeFloat(v.water());b.writeFloat(v.progress());b.writeByte(v.phase());b.writeVarInt(v.stir());b.writeBoolean(v.warm());b.writeBoolean(v.remove());}
 public static void main(String[] args){
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(net.minecraft.data.registries.VanillaRegistries.createWorldLookup()).forEach(x->x.apply());
  var source=new ArrayList<>(List.of(new ItemStack(Items.NETHER_WART,5),new ItemStack(Items.REDSTONE,2),new ItemStack(Items.GLOWSTONE_DUST),new ItemStack(Items.GUNPOWDER),new ItemStack(Items.SUGAR),new ItemStack(Items.RABBIT_FOOT),new ItemStack(Items.BLAZE_POWDER),new ItemStack(Items.FERMENTED_SPIDER_EYE)));
  source.getFirst().set(DataComponents.ITEM_MODEL,Identifier.parse("minecraft:nether_wart"));source.getFirst().set(DataComponents.CUSTOM_NAME,Component.literal("Fixture ingredient"));
  var solo=List.of(new BlockPos(-14,62,7));var a=frame(solo,1,1,false,source);ok(a.ingredients().size()==8,"visual sample count");ok(source.getFirst().getCount()==5&&a.ingredients().getFirst().getCount()==1,"source modified or count not normalized");
  RegistryFriendlyByteBuf b=buf();SimpleBrewFrame.CODEC.encode(b,a);int wire=b.readableBytes();var round=SimpleBrewFrame.CODEC.decode(b);ok(!b.isReadable()&&round.ingredients().size()==8,"trailing packet data");b.release();
  for(int i=0;i<8;i++){ok(round.ingredients().get(i).getCount()==1&&ItemStack.isSameItemSameComponents(source.get(i),round.ingredients().get(i)),"changed item/components on wire "+i);}
  source.getFirst().setCount(3);ok(a.ingredients().getFirst().getCount()==1,"input alias");
  b=buf();old(b,a);ok(SimpleBrewFrame.CODEC.decode(b).ingredients().isEmpty()&&!b.isReadable(),"legacy empty payload");b.release();
  var duplicate=frame(solo,1,0,false,List.of(source.getFirst(),source.getFirst()));ok(duplicate.ingredients().size()==1,"duplicate sample");
  var named=source.getFirst().copy();named.set(DataComponents.CUSTOM_NAME,Component.literal("other fixture"));ok(frame(solo,1,1,false,List.of(source.getFirst(),named)).ingredients().size()==2,"distinct item components lost");
  rejects(()->frame(solo,1,1,false,Collections.nCopies(9,source.getFirst())),"oversize constructor allowed");
  rejects(()->frame(solo,1,1,false,List.of(ItemStack.EMPTY)),"empty visual item allowed");
  var too=buf();old(too,a);too.writeVarInt(9);rejects(()->SimpleBrewFrame.CODEC.decode(too),"oversize wire allowed");too.release();
  var many=buf();old(many,a);many.writeVarInt(1);ItemStack.STREAM_CODEC.encode(many,new ItemStack(Items.REDSTONE,2));rejects(()->SimpleBrewFrame.CODEC.decode(many),"wire stack count not one");many.release();
  ok(frame(solo,1,2,false,source).ingredients().isEmpty(),"ready ingredients linger");ok(frame(List.of(),0,0,true,source).ingredients().isEmpty(),"remove ingredients linger");ok(frame(solo,0,0,false,source).ingredients().isEmpty(),"dry ingredients linger");
  var forms=new ArrayList<List<BlockPos>>();forms.add(solo);forms.add(List.of(solo.getFirst(),solo.getFirst().east()));forms.add(List.of(solo.getFirst(),solo.getFirst().east(),solo.getFirst().south()));var grid=new ArrayList<BlockPos>();for(int i=0;i<5;i++)for(int j=0;j<5;j++)grid.add(solo.getFirst().offset(i,0,j));forms.add(grid);
  double minWall=1,minSpacing=1;int poses=0;
  for(var cells:forms)for(float water:new float[]{.3333f,.6666f,1})for(int count=1;count<=8;count++)for(int t=0;t<=420;t+=3){
   var f=frame(cells,water,1,false,source.subList(0,count));var geo=SimpleBrewClient.ingredientGeometry(f,t);ok(geo.size()==count,"missing display model");poses+=geo.size();
   for(int i=0;i<count;i++){
    var s=geo.get(i);var c=s.center();var cell=BlockPos.containing(c);double x=c.x-cell.getX(),z=c.z-cell.getZ(),rad=s.radius();
    ok(cells.contains(cell),"off authored vat");double wall=Math.min(Math.min(x,1-x),Math.min(z,1-z))-.125-rad;minWall=Math.min(minWall,wall);ok(wall>=.015,"sphere wall penetration "+wall);
    double h=SimpleBrewClient.surface(f,cell,t);ok(c.y>=h&&c.y-h<.075&&c.y+rad<=cell.getY()+.95,"outside surface/rim");
    ok(s.tilt()>=-57&&s.tilt()<=-45,"bad sprite inclination");
    for(int j=0;j<i;j++){var other=geo.get(j);double sep=s.center().distanceTo(other.center())-s.radius()-other.radius();minSpacing=Math.min(minSpacing,sep);ok(sep>=.004,"ingredient collision "+sep);}
   }
  }
  ok(SimpleBrewClient.ingredientGeometry(frame(solo,1,2,false,source),1).isEmpty(),"ready render stale");ok(SimpleBrewClient.ingredientGeometry(frame(List.of(),0,0,true,source),2).isEmpty(),"remove render stale");
  System.out.printf(Locale.ROOT,"BREW_VISUAL_PASS checks=%d poses=%d nativeWireBytes=%d max=8 actualComponents=true wallClearance=%.5f spacing=%.5f readyAndRemoveClean=true legacyDecode=true%n",checks,poses,wire,minWall,minSpacing);
 }
}
