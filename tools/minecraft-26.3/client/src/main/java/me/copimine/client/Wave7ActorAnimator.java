package me.copimine.client;

import me.copimine.protocol.Wave7AnimationFrame;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** Authored local-space clips layered over gait; no entity lookups, timers or gameplay. */
public final class Wave7ActorAnimator {
    private Wave7ActorAnimator() { }
    public static void apply(ModelPart root, LivingEntityRenderState state, boolean warden) {
        if (!(state instanceof EndRiftRenderStateAccess access)) return;
        // Legacy HIT/DEATH own the interruption; never stack a cast or another recoil over it.
        Wave7AnimationFrame frame = access.copimine$trialFrame();
        if ((frame == null || frame.stage() != Wave7AnimationFrame.Stage.DYING)
                && ("WAVE_HIT".equals(access.copimine$wavePose()) || "WAVE_DEATH".equals(access.copimine$wavePose()))) return;
        ModelPart body = part(root, warden ? "bone/body" : "body");
        ModelPart head = part(root, warden ? "bone/body/head" : "head");
        ModelPart right = part(root, warden ? "bone/body/right_arm" : "right_arm");
        ModelPart left = part(root, warden ? "bone/body/left_arm" : "left_arm");
        if (frame != null && frame.stage() == Wave7AnimationFrame.Stage.DYING) {
            float t=frame.progress(), fall=t*t*(3-2*t);
            // Rotate the whole rig about its feet: head/arms are siblings of the torso.
            float pitch=.95F*fall, roll=.18F*fall;
            root.xRot+=pitch; root.zRot+=roll;
            root.x+=24F*(float)(Math.cos(pitch)*Math.sin(roll));
            root.y+=24F-24F*(float)(Math.cos(pitch)*Math.cos(roll))+3F*fall;
            root.z-=24F*(float)Math.sin(pitch);
            rotate(head,.25F*fall,0,0);
            rotate(right,.65F*fall,0,.22F*fall); rotate(left,.65F*fall,0,-.22F*fall);
            return;
        }
        if (frame != null) {
            float p = frame.progress(), smooth = p*p*(3-2*p);
            if (!warden && frame.stage() == Wave7AnimationFrame.Stage.EMERGE) {
                translate(root,0,9F*(1-smooth),0);
                rotate(head,.18F*(1-smooth),0,0);
                rotate(right,-.45F*(1-smooth),0,-.12F*(1-smooth));
                rotate(left,-.45F*(1-smooth),0,.12F*(1-smooth));
                return;
            }
            float draw = switch(frame.stage()) {
                case WINDUP, EMERGE -> smooth;
                case CHANNEL -> .92F;
                case RELEASE -> 1-smooth*.7F;
                case RECOVERY -> .3F*(1-smooth);
                default -> 0;
            };
            // Contact is the final windup frame, exactly when Paper releases
            // damage/projectiles. Release starts there and recoils, never hits late.
            float contact = Math.clamp((p-.72F)/.28F, 0F, 1F);
            float strike = frame.stage() == Wave7AnimationFrame.Stage.WINDUP ? contact*contact*(3-2*contact)
                    : frame.stage() == Wave7AnimationFrame.Stage.RELEASE ? 1-smooth : 0;
            String action = frame.action().name();
            if (action.startsWith("MARKSMAN_")) {
                // Draw -> string release -> bow recoil. Legs retain the real gait.
                rotate(right, -1.45F*draw, -.15F*draw, -.07F*draw);
                rotate(left, -1.4F*draw, .65F*draw, .12F*draw);
                rotate(body, .06F*draw, -.18F*draw, 0);
                translate(left, 0, 0, strike*2.8F);
                rotate(head, -.05F*draw, .10F*draw, 0);
                ModelPart bowArm = part(root, "right_arm/right_forearm");
                ModelPart stringArm = part(root, "left_arm/left_forearm");
                rotate(stringArm, -.38F*draw+.56F*strike, .25F*draw, 0);
                if (frame.stage() == Wave7AnimationFrame.Stage.RECOVERY) {
                    rotate(stringArm, -.55F*(float)Math.sin(p*Math.PI), 0, -.28F*(1-smooth));
                }
                float brace = draw * (1F - strike);
                if (action.equals("MARKSMAN_PAIRED_CROSSFIRE")) {
                    rotate(body, -.14F * brace, .24F * brace, -.12F * brace);
                    translate(root, 0, 1.35F * brace, 0);
                    rotate(bowArm, -.21F * brace, 0, .13F * strike);
                } else if (action.equals("MARKSMAN_SPREAD_SHOT")) {
                    rotate(bowArm, .08F * draw, (p - .5F) * .55F * draw, -.57F * draw);
                    rotate(stringArm, -.25F * brace, -.21F * draw, .4F * draw);
                } else if (action.equals("MARKSMAN_SUPPORT") || action.equals("MARKSMAN_DEFENDER")) {
                    rotate(left, -1.05F * draw, 0, .68F * draw);
                    rotate(head, -.38F * draw, .28F * draw, 0);
                } else if (action.equals("MARKSMAN_QUICK_SHOT")) {
                    rotate(body, .16F * brace, 0, .13F * draw);
                    translate(right, 0, 0, 1.3F * strike);
                }
                if (action.equals("MARKSMAN_HEAVY_SHOT")) {
                    rotate(bowArm, -.15F*draw+.35F*strike, 0, -.18F*strike);
                    rotate(body, -.12F*draw+.25F*strike, -.16F*draw, 0);
                    translate(right, 0, 0, strike*2);
                } else if (action.equals("MARKSMAN_SPREAD_SHOT") || action.equals("MARKSMAN_PAIRED_CROSSFIRE")) {
                    rotate(body, 0, (p-.5F)*.32F*draw, 0);
                    rotate(left, 0, .18F*draw, -.15F*draw);
                }
            } else if (action.startsWith("ARCHMAGE_")) {
                switch (frame.action()) {
                    case ARCHMAGE_FANGS, ARCHMAGE_FANGS_GROUP -> {
                        rotate(right, -2.4F*draw+1.9F*strike, -.2F*draw, -.25F*draw);
                        rotate(left, -1.8F*draw+1.6F*strike, .35F*draw, .48F*draw);
                        rotate(body, -.08F*draw+.42F*strike, 0, 0);
                        translate(body, 0, strike*.9F, 0);
                    }
                    case ARCHMAGE_SPEAR -> {
                        rotate(right, -1.6F*draw, -.20F*draw, -.16F*draw);
                        rotate(left, -.9F*draw, .3F*draw, .7F*draw);
                        translate(right, 0, 0, -4.5F*strike);
                        rotate(body, .15F*strike, -.3F*draw, 0);
                    }
                    case ARCHMAGE_CIRCLE -> {
                        rotate(right, -1.8F*draw+.55F*strike, -.22F*draw, -.28F*draw);
                        rotate(left, -1.9F*draw+.8F*strike, .52F*draw, .62F*draw);
                        rotate(body, .24F*strike, 0, -.08F*draw);
                        translate(left, 0, 0, -2.5F*strike);
                    }
                    case ARCHMAGE_CROWN -> {
                        float pulse = frame.stage() == Wave7AnimationFrame.Stage.CHANNEL
                                ? (float)Math.sin((frame.elapsedMillis() % 750) * Math.PI / 750)*.2F : 0;
                        rotate(right, -2.8F*draw+.25F*strike, -.2F*draw, -.32F*draw);
                        rotate(left, -1.35F*draw, .58F*draw, .9F*draw + pulse);
                        rotate(body, -.18F*draw+.08F*pulse, .12F*draw, 0);
                        rotate(head, -.21F*draw, -.07F*draw, 0);
                    }
                    case ARCHMAGE_REPULSE -> {
                        rotate(right, -1.21F*draw+1.77F*strike, -.62F*draw+.92F*strike, -.18F*draw);
                        rotate(left, -.68F*draw, .5F*draw, .44F*draw);
                        rotate(body, .41F*strike, -.25F*draw+.52F*strike, 0);
                        translate(root, 0, 1.1F*strike, 0);
                    }
                    case ARCHMAGE_BEAM -> {
                        rotate(right, -1.5F*draw, -.25F*draw, -.38F*draw);
                        rotate(left, -1.5F*draw, .25F*draw, .38F*draw);
                        translate(right, 0, 0, -strike*2);
                        translate(left, 0, 0, -strike*2);
                        rotate(body, -.07F*draw+.15F*strike, 0, 0);
                    }
                    case ARCHMAGE_STEP -> {
                        rotate(right, -.5F*draw, 0, -.45F*draw);
                        rotate(left, -.5F*draw, 0, .45F*draw);
                        rotate(body, .12F*draw, .4F*strike, -.08F*draw);
                    }
                    default -> { }
                }
                float weave = (float) Math.sin(p * Math.PI) * draw;
                if (action.equals("ARCHMAGE_CIRCLE") || action.equals("ARCHMAGE_CROWN")) {
                    float orbit = frame.elapsedMillis() * .004F;
                    rotate(left, .21F * weave, .52F * (float) Math.cos(orbit) * draw, 0);
                    translate(left, (float) Math.cos(orbit) * weave, (float) Math.sin(orbit) * weave, 0);
                } else if (action.equals("ARCHMAGE_BEAM")) {
                    translate(root, 0, .88F * draw, 1.6F * strike);
                    rotate(head, -.18F * weave, 0, -.1F * draw);
                } else {
                    rotate(body, -.12F * weave, .16F * weave, 0);
                    translate(right, .7F * weave, -.75F * weave, 0);
                }
                ModelPart ring = part(root, "right_arm/rift_sigil_ring");
                if (ring != null) { ring.visible=frame.stage() != Wave7AnimationFrame.Stage.RECOVERY; ring.yRot += p*1.5F; ring.xScale=ring.zScale=1+draw*.25F; }
            } else {
                switch(frame.action()) {
                    case WARDEN_NARROW_STRIKE -> {
                        rotate(right, -1.3F*draw+1.7F*strike, -.25F*draw, -.2F*draw);
                        rotate(body, .15F*strike, -.28F*draw+.42F*strike, 0);
                    }
                    case WARDEN_WIDE_STRIKE -> {
                        translate(root, 0, 1.8F * draw, -1.7F * strike);
                        rotate(head, .18F * draw - .28F * strike, .23F * draw, 0);
                        rotate(right, -.8F*draw, -.5F*draw+.9F*strike, -.7F*draw);
                        rotate(left, -.8F*draw, .5F*draw-.9F*strike, .7F*draw);
                        rotate(body, .12F*strike, -.45F*draw+.85F*strike, 0);
                    }
                    case WARDEN_SONIC_LUNGE -> {
                        rotate(right, -.65F*draw, 0, -.7F*draw);
                        rotate(left, -.65F*draw, 0, .7F*draw);
                        rotate(body, -.12F*draw+.5F*strike, 0, 0);
                        rotate(head, -.15F*draw, 0, 0);
                    }
                    case WARDEN_SCULK_TRACE -> {
                        rotate(head, .35F*draw-.18F*strike, .21F*draw, -.31F*draw);
                        rotate(body, .16F*draw+.27F*strike, .17F*draw, 0);
                        rotate(right, -.68F*draw-1.01F*strike, .18F*draw, -.47F*draw);
                        rotate(left, -.62F*draw-.78F*strike, -.18F*draw, .47F*draw);
                    }
                    case WARDEN_SLAM -> {
                        translate(root, 0, -1.6F * draw + 3.4F * strike, 0);
                        rotate(head, -.36F * draw + .64F * strike, 0, 0);
                        rotate(right, -2.6F*draw+2.5F*strike, 0, -.2F*draw);
                        rotate(left, -2.6F*draw+2.5F*strike, 0, .2F*draw);
                        rotate(body, -.2F*draw+.65F*strike, 0, 0);
                        translate(body, 0, strike*2, 0);
                    }
                    default -> { }
                }
                if (frame.stage() == Wave7AnimationFrame.Stage.EMERGE) {
                    rotate(body, -.25F*(1-smooth), 0, 0);
                    rotate(right, -.5F*(1-smooth), 0, -.15F);
                    rotate(left, -.5F*(1-smooth), 0, .15F);
                }
            }
        }
        // These native counters reflect accepted Paper damage/death. Canceled
        // attacks do not invent a hurt pose; cast ownership remains unchanged.
        if (state.hasRedOverlay) {
            float recoil=(float)Math.sin(Math.min(1F, (float)(state.ageInTicks % 10F)/10F)*Math.PI)*.14F;
            rotate(body,-recoil,0,recoil*.45F);
        }
        if (state.deathTime > 0) {
            float fall=Math.min(1F,state.deathTime/20F);
            rotate(body,.7F*fall,0,.16F*fall);
            rotate(right,.55F*fall,0,-.15F*fall); rotate(left,.55F*fall,0,.15F*fall);
        }
    }
    private static ModelPart part(ModelPart root,String path) {
        ModelPart current=root;
        for (String name:path.split("/")) { if (!current.hasChild(name)) return null; current=current.getChild(name); }
        return current;
    }
    private static void rotate(ModelPart p,float x,float y,float z) { if(p!=null){p.xRot+=x;p.yRot+=y;p.zRot+=z;} }
    private static void translate(ModelPart p,float x,float y,float z) { if(p!=null){p.x+=x;p.y+=y;p.z+=z;} }
}
