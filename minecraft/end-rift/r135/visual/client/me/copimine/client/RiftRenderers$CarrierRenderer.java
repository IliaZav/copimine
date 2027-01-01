package me.copimine.client;

import me.copimine.fabric.*;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.EnderEyesLayer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;

/** Wave I stays on vanilla Enderman geometry, using the original artist atlas on all carriers.
 * No generated molt or vanilla-eye layer covers the artist's face during this encounter. */
final class RiftRenderers$CarrierRenderer extends MobRenderer<RiftMobs.Carrier,EndermanRenderState,EndermanModel<EndermanRenderState>> {
    private static final Identifier LEGACY=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_enderman.png");
    private static final Identifier ARTIST=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_user_enderman.png");
    private static final Identifier SCREAM=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_user_enderman_scream.png");
    // Retained ABI for archived unused layers; neither is registered in the current W1 renderer.
 private static final Identifier[][] SKINS=new Identifier[3][6];static{for(int c=0;c<3;c++)for(int i=0;i<6;i++)SKINS[c][i]=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/w1_infected_"+(c+1)+"_"+i+".png");}
 private static final Identifier[][] MOLT=new Identifier[3][14]; static{for(int c=0;c<3;c++)for(int n=0;n<14;n++)MOLT[c][n]=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/w1_molt_"+(c+1)+"_"+n+".png");}
    private final java.util.WeakHashMap<RiftMobs.Carrier,PoseClock> clocks=new java.util.WeakHashMap<>();
    private static final class PoseClock{int form=Integer.MIN_VALUE,tick;}
    static final class State extends EndermanRenderState {int cycle,stage; boolean support;float sceneAge;}

    static final class RitualModel extends EndermanModel<EndermanRenderState> {
        RitualModel(ModelPart p){super(p);}
        @Override public void setupAnim(EndermanRenderState state) {
            super.setupAnim(state);
            if(!(state instanceof State s)||s.cycle==0)return;
            if(!s.support){
                float hit=WaveOneVisualPolicy.recoil(s.sceneAge),settle=WaveOneVisualPolicy.settle(s.sceneAge);
                // Sharp chest/head recoil, one small weight shift, then settle. Arms use vanilla gait only.
                body.xRot+=-.14f*hit+.055f*settle;
                body.zRot+=.055f*hit-.025f*settle;
                head.xRot+=-.32f*hit+.07f*settle;
                head.zRot+=.065f*hit;
            }else{
                head.xRot-=.055f*WaveOneVisualPolicy.supportNod(s.sceneAge);
            }
            if(s.sceneAge>=WaveOneScene.INTRO)body.xRot+=s.support?.015f:.035f+s.cycle*.015f;
        }
    }

 static final class MoltLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<EndermanRenderState,EndermanModel<EndermanRenderState>>{MoltLayer(RiftRenderers$CarrierRenderer p){super(p);}@Override public void submit(PoseStack pose,SubmitNodeCollector out,int light,EndermanRenderState st,float y,float x){if(!(st instanceof State s)||s.cycle==0||s.support||s.sceneAge<WaveOneScene.IMPACT||s.sceneAge>=WaveOneScene.INTRO)return;int n=Math.clamp((int)((s.sceneAge-WaveOneScene.IMPACT)*13/91.),0,13); if(n<=0)return;coloredCutoutModelCopyLayerRender(getParentModel(),MOLT[s.cycle-1][n],pose,out,light,s,-1,0);}}
 static final class VeinLayer extends EyesLayer<EndermanRenderState,EndermanModel<EndermanRenderState>>{final int cycle;final RenderType type;VeinLayer(RiftRenderers$CarrierRenderer p,int c){super(p);cycle=c;type=RenderTypes.eyes(Identifier.fromNamespaceAndPath("copimineclient","textures/entity/w1_infected_"+c+"_veins.png"));}@Override public RenderType renderType(){return type;}@Override public void submit(PoseStack pose,SubmitNodeCollector out,int light,EndermanRenderState st,float y,float x){if(st instanceof State s&&!s.support&&s.cycle==cycle&&s.stage>=4)super.submit(pose,out,light,st,y,x);}}
    /** Other encounters retain their exact prior vanilla eye overlay. */
    static final class LegacyEyes extends EnderEyesLayer {
        LegacyEyes(RiftRenderers$CarrierRenderer p){super(p);}
        @Override public void submit(PoseStack pose,SubmitNodeCollector out,int light,EndermanRenderState st,float y,float x){
            if(!(st instanceof State s)||s.cycle==0)super.submit(pose,out,light,st,y,x);
        }
    }
    RiftRenderers$CarrierRenderer(EntityRendererProvider.Context ctx){
        super(ctx,new RitualModel(ctx.bakeLayer(ModelLayers.ENDERMAN)),1f);
        addLayer(new LegacyEyes(this));
    }
    @Override public EndermanRenderState createRenderState(){return new State();}
    @Override public void extractRenderState(RiftMobs.Carrier carrier,EndermanRenderState st,float partial){
        super.extractRenderState(carrier,st,partial);
        State s=(State)st;int v=carrier.form();
        s.cycle=0;s.stage=0;s.support=false;s.sceneAge=0;s.isCreepy=false;
        if(!WaveOneScene.owns(v))return;
        s.cycle=WaveOneScene.cycle(v);s.support=WaveOneScene.support(v);
        var clock=clocks.computeIfAbsent(carrier,k->new PoseClock());
        if(clock.form!=v){clock.form=v;clock.tick=carrier.tickCount;}
        s.sceneAge=Math.min(WaveOneScene.INTRO,WaveOneScene.age(v)+Math.clamp(carrier.tickCount-clock.tick+partial,0f,3.98f));
        s.stage=Math.clamp((int)((s.sceneAge-(s.support?WaveOneScene.SUPPORT:WaveOneScene.IMPACT))/3f),0,5);
        s.isCreepy=WaveOneVisualPolicy.skin(s.cycle,s.support,s.sceneAge)==WaveOneVisualPolicy.Skin.ARTIST_SCREAM;
    }
    static Identifier texture(int cycle,boolean support,float age){
        return switch(WaveOneVisualPolicy.skin(cycle,support,age)){
            case LEGACY->LEGACY;case ARTIST_NORMAL->ARTIST;case ARTIST_SCREAM->SCREAM;
        };
    }
    @Override public Identifier getTextureLocation(EndermanRenderState st){
        State s=(State)st;return texture(s.cycle,s.support,s.sceneAge);
    }
}
