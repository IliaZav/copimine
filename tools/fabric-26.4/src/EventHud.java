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
    private static long changedAt;
    private static float trailing;
    private int titleTicks;
    private String lastPhase="";
    private volatile String cinematic="";
    private volatile int cinematicTicks;

    public static void accept(Protocol.State snapshot){
        if(state==null || state.generation()!=snapshot.generation())reset();
        if((snapshot.flags()&Protocol.State.FLAG_FOG)==0)fog=null;
        if("RAM".equals(snapshot.bossPhase()) && state!=null && "RAM".equals(state.bossPhase())
                && snapshot.progress()>state.progress())INSTANCE.breakAt=System.nanoTime();
        if(state==null || state.wave()!=snapshot.wave() || !state.bossTitle().equals(snapshot.bossTitle())){
            trailing=snapshot.bossHealth();changedAt=0;
        }else if(snapshot.bossHealth()<state.bossHealth()){
            trailing=Math.max(state.bossHealth(),lag(state.bossHealth()));changedAt=System.nanoTime();
        }
        state=snapshot;
    }
    private static float lag(float hp){
        float age=Math.clamp((System.nanoTime()-changedAt-85000000L)/360000000f,0,1);
        return hp+Math.max(0,trailing-hp)*(1-age)*(1-age);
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
        var s=state;
        if(s==null)return;
        // fog lease: the safe rectangle is server-owned and identical for all players
        var f=fog;
        if(f!=null&&f.active()){
            double dx=0,dz=0;
            var p=Minecraft.getInstance().player;
            if(p!=null){dx=p.getX()-f.centerX();dz=p.getZ()-f.centerZ();}
            boolean inside=Math.abs(dx)<=f.half()&&Math.abs(dz)<=f.half();
            if(!inside){
                int edge=Math.max(2,Math.min(w,h)/18);
                g.fill(0,0,w,edge,0x78100c19);
                g.fill(0,h-edge,w,h,0x78100c19);
                g.fill(0,edge,edge,h-edge,0x78100c19);
                g.fill(w-edge,edge,w,h-edge,0x78100c19);
            }
        }
        if(s.flags()==0)return;
        int accent=switch(s.bossPhase()){
            case "RAM"->0xffffb44d;case "WARDEN"->0xff42dec8;case "MARKSMEN"->0xffd9ce95;case "ARCHMAGE"->0xffb378fe;
            case "AWAKENING"->0xFF9A62FF;case "RIFT"->0xFFF34CDB;
            case "OVERLOAD"->0xFFFFC857;case "LAST_SEAL"->0xFFF4F4FF;default->0xFF69E5D6;
        };
        if((s.flags()&Protocol.State.FLAG_WAVE)!=0){
            var player=Minecraft.getInstance().player;
            if(s.wave()==1 && player!=null && player.isUsingItem() && player.getUseItem().is(me.copimine.fabric.items.EventItems.CHARGE)){
                int total=me.copimine.fabric.event.ChargeChannel.TICKS;
                int t=Math.clamp(player.getTicksUsingItem(),0,total);
                int y=h/2+27;
                g.fill(w/2-62,y-2,w/2+62,y+6,0xc4151025);
                for(int i=0;i<15;i++){
                    int left=w/2-60+i*8;
                    g.fill(left,y,left+7,y+4,0xff463658);
                    int n=Math.clamp(t-i*20,0,20);
                    if(n>0)g.fill(left,y,left+(7*n+19)/20,y+4,n==20?0xff96eadc:0xffe6c6ff);
                }
                g.centeredText(font,"Удерживайте  •  "+((total-t+19)/20)+" с",w/2,y+9,0xffeee2ff);
            }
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
            boolean guardian=s.wave()==8;
            int bw=Math.min(guardian?386:290,w-38),x=(w-bw)/2,y=guardian?12:"RAM".equals(s.bossPhase())?89:76;
            float hp=Math.clamp(s.bossHealth(),0,1);
            int fill=Math.round(bw*hp);
            g.fill(x-6,y-4,x+bw+6,y+21,0xc40c0b15);
            g.fill(x,y+12,x+bw,y+18,0xff332b3e);
            g.fill(x,y+12,x+Math.min(bw,Math.round(lag(hp)*bw)),y+18,0xfff6d6b8);
            g.fill(x,y+12,x+fill,y+18,accent);
            g.fill(x,y+12,x+fill,y+13,0x88ffffff);
            if(guardian){
                for(int threshold:new int[]{30,50,70}){
                    int q=x+bw*threshold/100;
                    g.fill(q-1,y+11,q+1,y+19,0xff130f1d);
                    g.fill(q,y+10,q+1,y+12,0xfffbefd8);
                }
            }
            String name=s.bossTitle().isBlank()?s.title():s.bossTitle();
            String percent=(hp>0?Math.max(1,Math.round(hp*100)):0)+"%";
            g.text(font,name,x,y,0xfff5ecff);
            g.text(font,percent,x+bw-font.width(percent),y,0xfff5ecff);
        }
        if((s.flags()&Protocol.State.FLAG_CINEMATIC)!=0){
            g.fill(0,0,w,h,0x44000000);
            g.centeredText(font,s.title(),w/2,h/2-10,0xFFFFFFFF);
        }
    }
}