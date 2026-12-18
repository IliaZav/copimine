package me.copimine.client;

import me.copimine.fabric.Protocol;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/** Authored pixel plates and health meter, selected only by an active Wave 6 RAM snapshot. */
final class RamHud {
    private static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/gui/ram_hud.png");
    private static volatile RamHudLayout.View view;
    private RamHud(){}

    static boolean active(Protocol.State state){
        return state.wave()==6 && "WAVE_6".equals(state.phase()) && "RAM".equals(state.bossPhase())
                && (state.flags()&Protocol.State.FLAG_BOSS)!=0;
    }
    static void accept(Protocol.State state){
        if(!active(state)){reset();return;}
        view=RamHudLayout.observe(view,state.generation(),state.gameTime(),state.progress(),state.target(),state.bossHealth(),
                                 System.nanoTime());
    }
    static void reset(){view=null;}

    static void draw(GuiGraphicsExtractor graphics,Font font,Protocol.State state){
        var snapshot=view;
        int w=graphics.guiWidth();
        if(snapshot==null||snapshot.generation()!=state.generation()||w<RamHudLayout.WIDTH+4){
            String hint=snapshot==null?"":snapshot.exposed()?(snapshot.hasHealth()?" · "+snapshot.hpText():""):" · Броня";
            graphics.centeredText(font,"Таран Разлома"+hint,w/2,10,0xFFF9E7CF);
            return;
        }
        final int y=7,x=RamHudLayout.centeredX(w);
        boolean exposed=snapshot.exposed();
        blit(graphics,x,y,0,exposed?42:0,RamHudLayout.WIDTH,RamHudLayout.HEIGHT);
        graphics.text(font,"Таран Разлома",x+26,y+6,0xFFF9E7CF);
        String tag=exposed?snapshot.hpText():"Броня";
        graphics.text(font,tag,x+140-font.width(tag),y+6,exposed?0xFF92E2DA:0xFFFFCF85);
        long now=System.nanoTime();
        for(int i=0;i<RamHudLayout.PLATES;i++){
            int u=i*RamHudLayout.PLATE_W;
            int left=x+RamHudLayout.PLATE_X+u,top=y+RamHudLayout.PLATE_Y;
            var phase=snapshot.plate(i,now);
            blit(graphics,left,top,u,phase==RamHudLayout.Plate.INTACT?RamHudLayout.INTACT:RamHudLayout.SOCKET,
                 RamHudLayout.PLATE_W,RamHudLayout.PLATE_H);
            int overlay=switch(phase){
                case CRACK->RamHudLayout.CRACK;
                case SHED->RamHudLayout.SHED;
                case DUST->RamHudLayout.DUST;
                default->-1;
            };
            if(overlay!=-1)blit(graphics,left,top,u,overlay,RamHudLayout.PLATE_W,RamHudLayout.PLATE_H);
        }
        if(exposed){
            int fill=snapshot.hpPixels();
            if(fill>0)blit(graphics,x+RamHudLayout.HP_X,y+RamHudLayout.HP_Y,RamHudLayout.HP_U,RamHudLayout.HP_V,fill,RamHudLayout.HP_H);
        }else graphics.centeredText(font,"Направьте в башню",w/2,y+33,0xFFDFC3A3);
    }

    private static void blit(GuiGraphicsExtractor graphics,int x,int y,int u,int v,int width,int height){
        graphics.blit(GuiPipeline.TEXTURED,ATLAS,x,y,(float)u,(float)v,width,height,RamHudLayout.ATLAS_WIDTH,RamHudLayout.ATLAS_HEIGHT);
    }
}
