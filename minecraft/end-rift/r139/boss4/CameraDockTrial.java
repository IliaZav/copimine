package me.copimine.client.input;

import java.lang.reflect.*;
import me.copimine.client.SealSceneCamera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Exercise the camera injection itself, faking only the provider of an already-resolved View. No client/audio. */
public final class CameraDockTrial extends SealSceneCameraMixin {
    Vec3 eye;float yaw,pitch;
    public Vec3 position(){return eye;}
    public float xRot(){return pitch;}
    public float yRot(){return yaw;}
    protected void setRotation(float y,float p){yaw=y;pitch=p;}
    protected void setPosition(Vec3 p){eye=p;}
    static SealSceneCamera.View shot;
    public static SealSceneCamera.View view(Vec3 vanilla,float y,float p){return shot;}
    public static void main(String[] args)throws Exception{
        boolean green=args[0].equals("green");var c=new CameraDockTrial();Field d=SealSceneCameraMixin.class.getDeclaredField("detached");
        Method apply=SealSceneCameraMixin.class.getDeclaredMethod("copimine$sealView",DeltaTracker.class,CallbackInfo.class);apply.setAccessible(true);d.setAccessible(true);
        var nativeEye=new Vec3(2041,74.62,2050);int checks=0,oldBad=0;
        for(boolean third:new boolean[]{false,true})for(double angle:new double[]{0, .8, 2.4, 4.7})for(int tick=0;tick<=40;tick++){
           double dist=tick/10.;c.eye=nativeEye;c.yaw=90;c.pitch=-40;d.setBoolean(c,third);
           var target=nativeEye.add(Math.cos(angle)*dist,0,Math.sin(angle)*dist);
           shot=new SealSceneCamera.View(target,31,-12);apply.invoke(c,null,null);
           boolean detached=d.getBoolean(c);
           if(!c.eye.equals(target)||c.yaw!=31||c.pitch!=-12)throw new AssertionError("shot mutated");
           boolean expected=third||dist>=1.25;
           if(detached!=expected){if(green)throw new AssertionError("helmet clipping near head at "+dist);oldBad++;}
           checks++;
        }
        for(boolean third:new boolean[]{false,true}){c.eye=nativeEye;d.setBoolean(c,third);shot=null;apply.invoke(c,null,null);
            if(!c.eye.equals(nativeEye)||d.getBoolean(c)!=third)throw new AssertionError("vanilla not preserved");}
        if(!green&&oldBad<=0)throw new AssertionError("R138 did not reproduce");
        System.out.println("CAMERA_HANDOFF_"+args[0]+" PASS samples="+checks+" helmetFalseThirdPerson="+oldBad+" vanillaNullViews=2");
    }
}