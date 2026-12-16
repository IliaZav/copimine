package me.copimine.client;

import me.copimine.fabric.RamMotion;
import net.minecraft.client.model.monster.ravager.RavagerModel;
import net.minecraft.client.renderer.entity.state.RavagerRenderState;

final class SiegeModel extends RavagerModel {
    static final class Frame extends RavagerRenderState {
        float elapsed;
        int plates,beats;
    }
    SiegeModel(){super(RiftRamArmorGeometry.layer().bakeRoot());}
    @Override public void setupAnim(RavagerRenderState input) {
        super.setupAnim(input);
        if(!(input instanceof Frame state))return;
        var motion=RamMotion.sample(state.elapsed,state.beats);
        var neck=root().getChild("neck");
        var jaw=neck.getChild("head").getChild("mouth");
        var body=root().getChild("body");
        var right=root().getChild("right_front_leg");
        var left=root().getChild("left_front_leg");
        float up=motion.lift(),down=motion.compression(),side=motion.side()*up;
        boolean last=state.elapsed>=RamMotion.WINDUP+
                me.copimine.endevent.domain.RamMovingEarthquakePolicy.beatStartTick(state.beats-1);
        float r=last?up:Math.max(0,side), l=last?up:Math.max(0,-side);
        right.y-=6*r;
        left.y-=6*l;
        float plant=Math.min(1,down);
        right.xRot=right.xRot*(1-plant)*(1-Math.min(1,r))-.46f*r;
        left.xRot=left.xRot*(1-plant)*(1-Math.min(1,l))-.46f*l;
        body.zRot+=.12f*(r-l);
        neck.zRot-=.09f*(r-l);
        body.y+=1.3f*down-1.6f*up+.8f*motion.brace();
        body.xRot+=.14f*up-.07f*down;
        neck.y+=2.1f*down-2.8f*up+motion.brace();
        neck.xRot+=.18f*down-.24f*up+.25f*motion.brace();
        jaw.xRot+=.35f*up+.72f*motion.brace();
        RiftRamArmorGeometry.applyStage(root(),state.plates);
        RiftRamArmorGeometry.animate(root(),state.plates,Float.POSITIVE_INFINITY,
                state.walkAnimationPos,state.walkAnimationSpeed);
    }
}
