package me.copimine.waves.echoeyes;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
public final class EchoArmorForm {
 private static final WeakHashMap<HumanoidModel<?>,EquipmentSlot> slots=new WeakHashMap<>();
 public static void register(HumanoidModel<?> model,EquipmentSlot slot){slots.put(model,slot);}
 public static float progress(HumanoidModel<?> model,HumanoidRenderState s){var m=EchoPersonalLook.moment(s);var slot=slots.get(model);return m==null||m.age()<0||slot==null?1:EchoPersonalLook.armorAge(m.age(),slot);}
 public static void form(HumanoidModel<?> model,HumanoidRenderState s){
  var m=EchoPersonalLook.moment(s);if(m==null||m.age()<0||!slots.containsKey(model))return;EchoBodyPose.apply(model,m.age());
  float g=progress(model,s);if(g>=1)return;
  // Armor shell extrudes radially from inside each limb. Length stays anatomically aligned.
  for(var p:new net.minecraft.client.model.geom.ModelPart[]{model.head,model.hat,model.body,model.leftArm,model.rightArm,model.leftLeg,model.rightLeg}){
   float width=.67f+.33f*g;p.xScale*=width;p.zScale*=width;
  }
 }
 private EchoArmorForm(){}
}
