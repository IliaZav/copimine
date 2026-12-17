package me.copimine.client;

import java.util.List;
import me.copimine.fabric.Protocol;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/**
 * Wave, objective and boss presentation. It only reflects the latest server
 * snapshot; no local counter can advance progress.
 */
public final class EventHud implements HudElement {
    public static final EventHud INSTANCE=new EventHud();
    private static volatile Protocol.State state;
    private static volatile Protocol.Fog fog;
    private static final Identifier PORTRAIT=Identifier.fromNamespaceAndPath("copimineclient",
            "textures/entity/end_rift_guardian_head_portrait.png");
    private int titleTicks;
    private String lastPhase="";
    private volatile String cinematic="";
    private volatile int cinematicTicks;

    public static void accept(Protocol.State snapshot){
        if(state==null || state.generation()!=snapshot.generation())reset();
        if((snapshot.flags()&Protocol.State.FLAG_FOG)==0)fog=null;
        if("RAM".equals(snapshot.bossPhase()) && state!=null && "RAM".equals(state.bossPhase())
                && snapshot.progress()>state.progress())INSTANCE.breakAt=System.nanoTime();
        state=snapshot;
    }
    private long breakAt;
    public static void accept(Protocol.Fog snapshot){fog=snapshot;}
    public static void acceptCinematic(String name,int ticks){INSTANCE.cinematic=name;INSTANCE.cinematicTicks=ticks;}
    public static void reset(){state=null;fog=null;INSTANCE.titleTicks=0;INSTANCE.cinematic="";INSTANCE.cinematicTicks=0;}

    @Override public void update(DeltaTracker delta){
        var s=state;
        if(s!=null&&!s.phase().equals(lastPhase)){lastPhase=s.phase();titleTicks=80;}
        if(titleTicks>0)titleTicks--;
        if(cinematicTicks>0)cinematicTicks=Math.max(0,cinematicTicks-(int)Math.max(1,Math.round(delta.getGameTimeDeltaTicks())));
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var font=Minecraft.getInstance().font;
        int w=g.guiWidth(),h=g.guiHeight();
        if(cinematicTicks>0&&!cinematic.isBlank()){
            g.fill(0,0,w,h,0x33000000);
            g.centeredText(font,cinematic,w/2,90,0xFFFFFFFF);
            return;
        }
        var s=state;
        if(s==null)return;
        // fog lease: the safe rectangle is server-owned and identical for all players
        var f=fog;
        if(f!=null&&f.active()){
            double dx=0,dz=0;
            var p=Minecraft.getInstance().player;
            if(p!=null){dx=p.getX()-f.centerX();dz=p.getZ()-f.centerZ();}
            boolean inside=Math.abs(dx)<=f.half()&&Math.abs(dz)<=f.half();
            if(!inside) g.fill(0,0,w,h,0x99000000);
            else {
                g.fill(0,0,w,h,0x55000000);
                int pad=(int)Math.min(w,h)*22/100;
                g.fill(w/2-pad,h/2-pad,w/2+pad,h/2+pad,0x22000000);
            }
        }
        if(s.flags()==0)return;
        int accent=switch(s.bossPhase()){
            case "RAM"->0xffffb44d;case "WARDEN"->0xff42dec8;case "MARKSMEN"->0xffd9ce95;case "ARCHMAGE"->0xffb378fe;
            case "AWAKENING"->0xFF9A62FF;case "RIFT"->0xFFF34CDB;
            case "OVERLOAD"->0xFFFFC857;case "LAST_SEAL"->0xFFF4F4FF;default->0xFF69E5D6;
        };
        if((s.flags()&Protocol.State.FLAG_WAVE)!=0){
            String head="ВОЛНА "+s.wave()+" / 7";
            int panel=Math.min(360,w-32);
            g.fill((w-panel)/2,6,(w+panel)/2,66,0x66100A1C);
            g.fill((w-panel)/2,6,(w-panel)/2+3,66,0xAA000000|(accent&0xFFFFFF));
            g.centeredText(font,head,w/2,12,0xFFE8D9FF);
            g.centeredText(font,s.title(),w/2,26,0xFFB79CFF);
            g.centeredText(font,s.objective(),w/2,40,0xFFD9CFFF);
            int barW=Math.min(300,w-40),x=(w-barW)/2,y=54;
            g.fill(x-1,y-1,x+barW+1,y+4,0xCC160F22);
            int fill=s.target()<=0?0:(int)(barW*Math.clamp(s.progress()/(double)s.target(),0,1));
            g.fill(x,y,x+fill,y+3,accent);
        }
        if("RAM".equals(s.bossPhase())){
            double age=(System.nanoTime()-breakAt)/650000000d;
            for(int i=0;i<7;i++){
                int x=w/2-67+i*20,y=68;
                if(i==s.progress()-1 && age>=0 && age<1){
                    int d=(int)(age*8);
                    g.fill(x-d,y+d,x+6-d,y+10+d,0xffffbf63);
                    g.fill(x+8+d,y+d,x+14+d,y+10+d,0xffff8531);
                }else if(i>=s.progress()){
                    g.fill(x,y,x+14,y+10,0xff682f21);
                    g.fill(x+2,y+2,x+12,y+9,0xffffb44d);
                    g.fill(x+4,y+9,x+10,y+12,0xffcb6534);
                }else g.fill(x+2,y+4,x+12,y+6,0xff604257);
            }
        }
        if((s.flags()&Protocol.State.FLAG_BOSS)!=0){
            int barW=Math.min(440,w-32),x=(w-barW)/2,y=h-68;
            g.fill(x-3,y-3,x+barW+3,y+20,0xE0100A18);
            g.fill(x-3,y-3,x+barW+3,y-1,accent);
            if(s.wave()==8)g.blit(GuiPipeline.TEXTURED,PORTRAIT,x+2,y-8,0,0,28,28,28,28);
            else {
                g.fill(x+5,y+2,x+24,y+17,accent);
                g.fill(x+7,y+6,x+22,y+10,0xff25182e);
            }
            String boss=s.bossPhase().isBlank()?s.title():s.bossTitle();
            g.text(font,boss,x+34,y+2,0xFFF1E6FF);
            int fill=(int)((barW-40)*Math.clamp(s.bossHealth(),0,1));
            g.fill(x+34,y+14,x+34+fill,y+17,accent);
            String pct=Math.round(s.bossHealth()*100)+"%";
            g.text(font,pct,x+barW-font.width(pct)-2,y+2,0xFFD8C8FF);
            String phase=s.bossPhase();

        }
        if((s.flags()&Protocol.State.FLAG_CINEMATIC)!=0){
            g.fill(0,0,w,h,0x44000000);
            g.centeredText(font,s.title(),w/2,h/2-10,0xFFFFFFFF);
        }
    }
}