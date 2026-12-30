package review;
import java.nio.file.*;import java.util.*;import java.nio.charset.StandardCharsets;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import me.copimine.fabric.artifacts.Artifacts;
public class NativeItemProbe implements DedicatedServerModInitializer{
 static void yes(boolean v,String msg){if(!v)throw new IllegalStateException(msg);}
 static com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher;
 public void onInitializeServer(){net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((d,registry,selection)->dispatcher=d); ServerLifecycleEvents.SERVER_STARTED.register(s->{
 try{
 var actual=new TreeSet<String>();for(var k:BuiltInRegistries.ITEM.keySet())if(k.getNamespace().equals("copimine"))actual.add(k.getPath());
 var expected=new TreeSet<String>();int art=0,products=0,controls=0;
 for(var line:Files.readAllLines(Path.of("expected.tsv"),StandardCharsets.UTF_8)){
 var cols=line.split("\\t",-1);String id=cols[0],name=cols[1];
 expected.add(id);
 var key=Identifier.fromNamespaceAndPath("copimine",id);
 var item=BuiltInRegistries.ITEM.getValue(key);yes(item!=null&&item!=Items.AIR,"missing item "+id);
 var stack=new ItemStack(item);
 var model=stack.get(DataComponents.ITEM_MODEL);yes(key.equals(model),"model mismatch "+id+": "+model);
 if(id.startsWith("artifact_")&&!id.equals("artifact_shop_counter")){
   art++;yes(item instanceof Artifacts.ArtifactItem,"missing item hooks "+id);
   yes(name.equals(item.getName(stack).getString()),"item label "+id);
   var a=(Artifacts.ArtifactItem)item;yes(!a.id().isBlank()&&a.ability()!=null,"missing ability "+id);
   if(id.contains("kaska_prorab")||id.endsWith("_vest")||id.contains("treasurer_chestplate")){
     var equip=stack.get(DataComponents.EQUIPPABLE);yes(equip!=null && equip.slot()==(id.contains("kaska")?EquipmentSlot.HEAD:EquipmentSlot.CHEST),"wrong equipment slot "+id);controls++;
   }
 }else if(id.startsWith("narcotic_")){
   products++;yes(name.equals(item.getName(stack).getString()),"product name "+id);
   if(Boolean.getBoolean("review.productLook")){
    var method=me.copimine.fabric.brew.BrewLabModule.class.getDeclaredMethod("buildProductStack",String.class,byte.class,byte.class,float.class,long.class);method.setAccessible(true);
    String keyName=id.substring("narcotic_".length());int last=-1,previousQ=-1;
    for(int q:new int[]{20,50,95}){
     ItemStack real=(ItemStack)method.invoke(me.copimine.fabric.brew.BrewLabModule.instance(),keyName,(byte)1,(byte)0,q/100f,1234567L);
     yes(!real.has(DataComponents.LORE),"new lore "+id);var meta=real.get(DataComponents.CUSTOM_DATA);
     yes(meta!=null&&meta.copyTag().getLongOr("cm_brew_timestamp",0)==1234567,"no receipt "+id);
     int grade=meta.copyTag().getIntOr("cm_brew_quality",-1);yes(grade>0,"no grade");
     // Legacy saved stacks retained their formerly visible components; leave those bytes unmodified when viewing.
     real.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("STALE BATCH 1970"));
     real.set(DataComponents.LORE,new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("STALE QUALITY"))));
     for(var flag:List.of(TooltipFlag.NORMAL,TooltipFlag.ADVANCED)){
      var lines=real.getTooltipLines(Item.TooltipContext.EMPTY,null,flag);yes(lines.size()==1&&lines.getFirst().getString().equals(name),"tooltip leak "+id+lines);
      yes(lines.getFirst().getStyle().getColor()!=null,"missing colored name");
     }
     var text=real.getHoverName();yes(text.getString().equals(name)&&meta.equals(real.get(DataComponents.CUSTOM_DATA)),"legacy name/metadata");
     int color=text.getStyle().getColor().getValue();yes(last<0||previousQ==grade||last!=color,"grade did not change colour "+id);
     last=color;previousQ=grade;
    }
   }
   if(!cols[2].isEmpty())yes(item.getUseAnimation(stack).toString().equalsIgnoreCase(cols[2]),"wrong default use "+id+": "+item.getUseAnimation(stack));
 }
 }
 yes(expected.equals(actual),"registered ID mismatch: expected-only="+expected.stream().filter(i->!actual.contains(i)).toList()+" actual-only="+actual.stream().filter(i->!expected.contains(i)).toList());
 yes(art==43&&products==12&&controls==3,"coverage");
 var root=dispatcher.getRoot().getChild("cmend");yes(root!=null,"missing cmend");
 for(var child:List.of("core","status","damage","hp","heal","phase","cinematic","special","music","wave","despawn","clearmobs","stop","reset"))yes(root.getChild(child)!=null,"invalid help subcommand "+child);
 for(var child:List.of("set","delete","status"))yes(root.getChild("core").getChild(child)!=null,"invalid core subcommand "+child);
 System.out.println("R121_REVIEW_NATIVE_ITEMS PASS registered="+actual.size()+" artifactNames="+art+" productNames="+products+" equipmentSlots="+controls+" cmendHelp=true cleanTooltips="+Boolean.getBoolean("review.productLook"));
 }catch(Throwable e){System.out.println("R121_REVIEW_NATIVE_ITEMS FAIL "+e); }finally{s.halt(false);}
 });}
}
