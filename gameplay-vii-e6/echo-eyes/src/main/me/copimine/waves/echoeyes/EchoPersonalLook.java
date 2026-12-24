package me.copimine.waves.echoeyes;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.*;
import me.copimine.fabric.RiftMobs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
/** Server-clocked personal opening, not an always-on world filter. No opacity/silhouette changes after release. */
public final class EchoPersonalLook {
 public static final int SHADE=0xFFDEDAE3,MARKER=7;
 public record Moment(float age,float floor,boolean surface) {}
 private static final WeakHashMap<EntityRenderState,Moment> marked=new WeakHashMap<>();
 public static void update(RiftMobs.Echo e,LivingEntityRenderState s,float dt){
  int tag=e.armour();if(e.role()!=7||tag!=MARKER&&(tag<32||tag>171)){marked.remove(s);return;}
  if(tag==MARKER){marked.put(s,new Moment(-1,0,false));return;}
  float t=tag-32+Math.clamp(dt,0,1);var from=e.position().add(0,.24,0);var to=e.position().add(0,-.8,0);
  var hit=e.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,e));
  boolean floor=hit.getType()==HitResult.Type.BLOCK&&hit.getDirection()==net.minecraft.core.Direction.UP;
  marked.put(s,new Moment(t,floor?(float)(hit.getLocation().y-e.getY()):0,floor));s.shadowPieces.clear();s.shadowRadius=0;
  if(s instanceof HumanoidRenderState h){
   // Client-only reveal, the immutable captured outfit and server armour remain intact.
   if(t<80)h.feetEquipment=ItemStack.EMPTY;if(t<86)h.legsEquipment=ItemStack.EMPTY;
   if(t<91)h.chestEquipment=ItemStack.EMPTY;if(t<99)h.headEquipment=ItemStack.EMPTY;
   if(t<105){h.leftHandItemStack=ItemStack.EMPTY;h.rightHandItemStack=ItemStack.EMPTY;h.leftHandItemState.clear();h.rightHandItemState.clear();}
  }
 }
 public static Moment moment(EntityRenderState s){return marked.get(s);}
 public static boolean owns(EntityRenderState s){return marked.containsKey(s);}
 public static float ease(float t,float a,float b){float n=Math.clamp((t-a)/(b-a),0,1);return n*n*(3-2*n);}
 public static int tint(EntityRenderState s){Moment m=moment(s);if(m==null||m.age()<0)return SHADE;return m.age()<62?0xffffffff:SHADE;}
 public static float armorAge(float tick, net.minecraft.world.entity.EquipmentSlot slot){float start=switch(slot){case FEET->80;case LEGS->86;case CHEST->91;case HEAD->99;default->140;};return ease(tick,start,start+20);}
 public static float weaponAge(float tick){return ease(tick,105,126);}
 public static boolean showEyes(EntityRenderState s){var m=moment(s);return m==null||m.age()<0||m.age()>=126;}
 public static int eyeLight(EntityRenderState s){var m=moment(s);return m==null?7:m.age()<0?15:7+Math.round(8*ease(m.age(),126,135));}
 private EchoPersonalLook(){}
}
