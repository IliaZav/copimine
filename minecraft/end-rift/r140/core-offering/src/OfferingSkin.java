package me.copimine.client;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.*;
/** Only hide the old idle voxel above a presently tracked offering skin. Combat cores and all legacy setups remain unmodified. */
final class OfferingSkin {
 private static final Identifier S=Identifier.fromNamespaceAndPath("copimine","slumbering_core"),A=Identifier.fromNamespaceAndPath("copimine","awakened_core");
 static boolean owns(int hp,int max,double x,double y,double z,double sx,double sy,double sz,Identifier model){
  return hp==0&&max==3&&Math.abs(x-sx)<.09&&Math.abs(z-sz)<.09&&y-sy>=.40&&y-sy<=1.60&&(S.equals(model)||A.equals(model));
 }
 public static boolean owns(RiftStructures.StructureState core){
  if(core.hp!=0||core.max!=3)return false;
  var world=Minecraft.getInstance().level;if(world==null)return false;
  var near=new AABB(core.x-.09,core.y-1.61,core.z-.09,core.x+.09,core.y-.39,core.z+.09);
  for(var display:world.getEntitiesOfClass(Display.ItemDisplay.class,near,e->true)){
   var frame=display.itemRenderState();if(frame==null||frame.itemTransform()!=ItemDisplayContext.FIXED)continue;
   var item=frame.itemStack();if(item.is(Items.PAPER)&&owns(core.hp,core.max,core.x,core.y,core.z,display.getX(),display.getY(),display.getZ(),item.get(DataComponents.ITEM_MODEL)))return true;
  }
  return false;
 }
}
