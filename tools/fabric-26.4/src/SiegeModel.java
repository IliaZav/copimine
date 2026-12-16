package me.copimine.client;

import me.copimine.fabric.RamMotion;
import net.minecraft.client.model.monster.ravager.RavagerModel;
import net.minecraft.client.renderer.entity.state.RavagerRenderState;

final class SiegeModel extends RavagerModel {
    static final class Frame extends RavagerRenderState {
        float elapsed;
        int plates;
    }
    SiegeModel(){super(RiftRamArmorGeometry.layer().bakeRoot());}
    @Override public void setupAnim(RavagerRenderState input) {
        super.setupAnim(input);
        if(!(input instanceof Frame state))return;
        var motion=RamMotion.sample(state.elapsed,me.copimine.endevent.domain.RamMovingEarthquakePolicy.beatsFor(1));
        var neck=root().getChild("neck");
        var jaw=neck.getChild("head").getChild("mouth");
        var body=root().getChild("body");
        var right=root().getChild("right_front_leg");
        var left=root().getChild("left_front_leg");
        float up=motion.lift(),down=motion.compression(),side=motion.side()*up;
        right.y-=4*up+side;
        left.y-=4*up-side;
        right.xRot-=.33f*up;
        left.xRot-=.33f*up;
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
