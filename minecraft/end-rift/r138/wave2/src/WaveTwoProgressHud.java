package me.copimine.client;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.event.WaveTwoProgressWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Owner's current species only. One quiet HUD line above hotbar, not a chat message or world label. */
public final class WaveTwoProgressHud {
    private static final String[] NAMES={"Эндермены","Пауки","Скелеты"};
    private WaveTwoProgressHud(){}
    public static void draw(GuiGraphicsExtractor g,Font font,Protocol.State s){
        int f=s.flags();if(!WaveTwoProgressWire.visible(s.wave(),f)||!"WAVE_2".equals(s.phase()))return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||!p.isAlive()||p.isSpectator()||p.isCreative())return;
        int n=WaveTwoProgressWire.remaining(f),total=WaveTwoProgressWire.total(f),group=WaveTwoProgressWire.group(f);
        int x=g.guiWidth()/2,y=g.guiHeight()-71,w=Math.min(112,g.guiWidth()-16);
        if(w<40||y<14)return;
        String t=NAMES[group]+" · осталось "+n+" / "+total;
        // Numerator and shrinking fill both mean enemies REMAINING (not active or pending spawns).
        if((f&WaveTwoProgressWire.AWAY)!=0)g.centeredText(font,"Вернись на арену",x,y-21,0xFFF0D396);
        g.centeredText(font,t,x,y-10,0xFFEDE6EF);
        int l=x-w/2;
        g.fill(l-1,y-1,l+w+1,y+3,0xBB1B1623);
        g.fill(l,y,l+w,y+2,0xFF554E60);
        if(n!=0)g.fill(l,y,l+(w*n+total-1)/total,y+2,0xFFBDA9C8);
    }
}
