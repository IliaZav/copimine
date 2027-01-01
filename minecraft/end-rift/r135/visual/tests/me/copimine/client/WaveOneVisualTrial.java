package me.copimine.client;

import me.copimine.fabric.WaveOneScene;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.resources.Identifier;

/** Headless actual model/texture test; no user client, world or OpenGL initialization. */
public final class WaveOneVisualTrial {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);}
    static void eq(float a,float b,String what){req(Math.abs(a-b)<.00001f,what+" "+a+" != "+b);}
    static void arm(ModelPart a,ModelPart b,String what){
        eq(a.xRot,b.xRot,what+" pitch");eq(a.yRot,b.yRot,what+" yaw");eq(a.zRot,b.zRot,what+" roll");
        eq(a.xScale,b.xScale,what+" sx");eq(a.yScale,b.yScale,what+" sy");eq(a.zScale,b.zScale,what+" sz");
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args)throws Exception {
        req(WaveOneScene.IMPACT==WaveOneVisualPolicy.IMPACT&&WaveOneScene.SUPPORT==WaveOneVisualPolicy.SUPPORT&&WaveOneScene.INTRO==WaveOneVisualPolicy.INTRO,"wire ages changed");
        var root=EndermanModel.createBodyLayer().bakeRoot();
        var original=EndermanModel.createBodyLayer().bakeRoot();
        String renderer="me.copimine.client.RiftRenderers$CarrierRenderer";
        var constructor=Class.forName(renderer+"$RitualModel").getDeclaredConstructor(ModelPart.class);constructor.setAccessible(true);
        var model=(EndermanModel<EndermanRenderState>)constructor.newInstance(root);
        var vanilla=new EndermanModel<EndermanRenderState>(original);
        var stateClass=Class.forName(renderer+"$State");var stateCtor=stateClass.getDeclaredConstructor();stateCtor.setAccessible(true);
        var c=stateClass.getDeclaredField("cycle");c.setAccessible(true);
        var s=stateClass.getDeclaredField("support");s.setAccessible(true);
        var a=stateClass.getDeclaredField("sceneAge");a.setAccessible(true);
        var texture=Class.forName(renderer).getDeclaredMethod("texture",int.class,boolean.class,float.class);texture.setAccessible(true);
        int count=0;
        for(int cycle=0;cycle<=3;cycle++)for(boolean support:new boolean[]{false,true})for(int tick=0;tick<=220;tick++){
            float age=tick+.35f;
            var state=(EndermanRenderState)stateCtor.newInstance();
            c.setInt(state,cycle);s.setBoolean(state,support);a.setFloat(state,age);state.ageInTicks=age;
            state.walkAnimationSpeed=.35f;state.walkAnimationPos=age*.12f;
            boolean scream=cycle>0&&!support&&age>=81&&age<89;
            state.isCreepy=scream;
            String name=cycle==0?"end_rift_enderman":scream?"end_rift_user_enderman_scream":"end_rift_user_enderman";
            var expected=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png");
            req(texture.invoke(null,cycle,support,age).equals(expected),"texture at "+cycle+"/"+support+"/"+age);
            model.setupAnim(state);vanilla.setupAnim(state);
            for(String part:new String[]{"right_arm","left_arm"})arm(root.getChild(part),original.getChild(part),part+" "+cycle+"/"+support+"/"+age);
            count++;
        }
        req(WaveOneVisualPolicy.recoil(83)>0.99f&&WaveOneVisualPolicy.recoil(100)==0&&WaveOneVisualPolicy.settle(100)==0,"impact window");
        req(WaveOneVisualPolicy.skin(3,true,220)==WaveOneVisualPolicy.Skin.ARTIST_NORMAL,"pursuit support artist skin");
        System.out.println("W1_VISUAL_POLICY_PASS samples="+count+" arms=vanilla-only artist=exact normal/scream legacy=unchanged");
    }
}
