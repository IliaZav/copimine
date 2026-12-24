package me.copimine.waves.echoeyes;
import net.minecraft.client.model.HumanoidModel;import net.minecraft.util.Mth;
public final class EchoBodyPose {
 public static void apply(HumanoidModel<?> model,float t){float recovery=EchoPersonalLook.ease(t,68,101),zombie=1-recovery;
    float struggle=EchoPersonalLook.ease(t,20,36)*(1-EchoPersonalLook.ease(t,57,79));
    model.rightArm.xRot=Mth.lerp(zombie,model.rightArm.xRot,-1.47f+.25f*struggle*(float)Math.sin(t*.36));
    model.leftArm.xRot=Mth.lerp(zombie,model.leftArm.xRot,-1.50f+.22f*struggle*(float)Math.sin(t*.31+1.2));
    model.rightArm.zRot+=.28f*struggle;model.leftArm.zRot-=.33f*struggle;
    model.head.xRot+=.21f*zombie+.30f*struggle*(float)Math.sin(t*.21);
    model.head.zRot+=.19f*struggle*(float)Math.cos(t*.25);
    model.body.yRot+=.16f*struggle*(float)Math.sin(t*.19);
    model.rightLeg.xRot+=.09f*struggle;model.leftLeg.xRot-=.08f*struggle;
 }

 private EchoBodyPose(){}
}
