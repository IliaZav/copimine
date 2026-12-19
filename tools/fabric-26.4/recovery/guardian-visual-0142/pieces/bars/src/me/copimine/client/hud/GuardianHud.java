package me.copimine.client.hud;

import me.copimine.client.hud.mixin.VanillaBossRowsAccessor;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SealSceneFractureFrame;
import me.copimine.fabric.hud.GuardianHudFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.GameType;

/** Pixel UI only; the foreground always uses the existing authoritative HP ratio. */
public final class GuardianHud {
    private static final String[] FORM={"Пробуждение","Разлом","Перегрузка","Последняя печать"};
    private static final String[] RUNES={"I","II","III","IV"};
    private static final int[] INK={0xffccb084,0xffbb9bc7,0xffdaa66c,0xffa4cbbb};
    private static final int[] FILL={0xffa38665,0xff8e739f,0xffb6864e,0xff729d90};
    private static final int[] DARK={0xff574532,0xff45344d,0xff604327,0xff304c48};
    private static final int PAPER=0xffefe7d5, MUTED=0xffc7bdad, RAIL=0xff332d28, BORDER=0xff5e5142;
    private static GuardianHudModel.Detail latest;
    private static GuardianHudModel.Decor decor;
    private static long gen=-1,dropAt;
    private static int form=-1;
    private static float lastRatio,tail;

    private GuardianHud(){}
    public static int phaseOf(String s){
        return switch(s){
            case "AWAKENING" -> 0;
            case "RIFT" -> 1;
            case "OVERLOAD" -> 2;
            case "LAST_SEAL" -> 3;
            default -> -1;
        };
    }
    public static void accept(GuardianHudFrame f){
        latest=new GuardianHudModel.Detail(f.generation(),f.time(),f.form(),f.hp(),f.max(),
                f.protection(),System.nanoTime());
    }
    public static void acceptedDecor(SealSceneFractureFrame f){
        if(f.mode()==SealSceneFractureFrame.CLEAR){decor=null;return;}
        if(f.mode()==SealSceneFractureFrame.DECOR)
            decor=new GuardianHudModel.Decor(f.generation(),f.anchors().size(),System.nanoTime());
    }
    public static void resetDecor(){decor=null;}
    public static void reset(){
        latest=null;decor=null;gen=-1;form=-1;lastRatio=0;tail=0;dropAt=0;
    }
    private static float lag(long now){
        float p=Math.clamp((now-dropAt-70_000_000L)/320_000_000f,0f,1f);
        return lastRatio+Math.max(0,tail-lastRatio)*(1-p)*(1-p);
    }
    private static void updateLag(Protocol.State s,GuardianHudModel.View v,long now){
        if(gen!=s.generation()||form!=v.form()||v.ratio()>lastRatio){
            lastRatio=v.ratio();tail=v.ratio();dropAt=0;form=v.form();gen=s.generation();
        }else if(v.ratio()<lastRatio){
            tail=Math.max(lastRatio,lag(now));lastRatio=v.ratio();dropAt=now;
        }
    }
    public static void draw(GuiGraphicsExtractor g,Protocol.State s){
        var client=Minecraft.getInstance();
        // The interaction manager updates before the player object when the
        // game-mode packet switches HUD visibility. Clear during that boundary too.
        if(client.player==null||client.player.isSpectator()
                ||(client.gameMode!=null&&client.gameMode.getPlayerMode()==GameType.SPECTATOR)
                ||client.gui.hud.isHidden()||!"BOSS_ACTIVE".equals(s.phase())){
            reset();
            return;
        }
        int phase=phaseOf(s.bossPhase());
        long now=System.nanoTime();
        var v=GuardianHudModel.resolve(new GuardianHudModel.Base(s.generation(),s.gameTime(),s.wave(),phase,s.flags(),s.bossHealth()),latest,now);
        if(v==null){reset();return;}
        updateLag(s,v,now);
        int vanilla=((VanillaBossRowsAccessor)client.gui.hud.getBossOverlay()).copimine$guardianRows().size();
        var layout=GuardianHudModel.layout(g.guiWidth(),g.guiHeight(),vanilla,(s.flags()&Protocol.State.FLAG_WAVE)!=0);
        if(layout==null)return;
        if(phase==3)seal(g,client.font,layout,v,lag(now),GuardianHudModel.decorCount(s.generation(),decor,now));
        else rite(g,client.font,layout,v,lag(now));
    }
    private static void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int color){
        if(w>0&&h>0)g.fill(x,y,x+w,y+h,color);
    }
    private static void caption(GuiGraphicsExtractor g,Font f,String s,int x,int y,int width,int color){
        if(width<8)return;
        if(f.width(s)>width)s=f.plainSubstrByWidth(s,width-f.width("…"))+"…";
        g.text(f,s,x,y,color);
    }
    private static String hp(Font f,GuardianHudModel.View v,int width) {
        String percent=v.percent()+"%";
        if(v.hp()<0)return percent;
        String signed=Math.max(1,Math.round(v.hp()))+" / "+Math.max(1,Math.round(v.max()));
        return f.width(signed)<=width?signed:percent;
    }
    private static void right(GuiGraphicsExtractor g,Font f,String s,int x,int y,int color){
        g.text(f,s,x-f.width(s),y,color);
    }
    private static void corners(GuiGraphicsExtractor g,int x,int y,int w,int h,int tone) {
        box(g,x,y,7,1,tone);box(g,x,y,1,7,tone);
        box(g,x+w-7,y,7,1,tone);box(g,x+w-1,y,1,7,tone);
        box(g,x,y+h-1,7,1,tone);box(g,x,y+h-7,1,7,tone);
        box(g,x+w-7,y+h-1,7,1,tone);box(g,x+w-1,y+h-7,1,7,tone);
    }
    private static void phaseGem(GuiGraphicsExtractor g,int x,int y,int form,int color){
        switch(form){
            case 0 -> {box(g,x+3,y,2,8,color);box(g,x+1,y+2,6,4,color);}
            case 1 -> {box(g,x+1,y+1,2,5,color);box(g,x+3,y+1,4,1,color);
                       box(g,x+5,y+3,2,5,color);box(g,x+1,y+6,4,1,color);}
            case 2 -> {box(g,x,y+3,2,4,color);box(g,x+3,y,2,7,color);box(g,x+6,y+3,2,4,color);}
            default -> {box(g,x+2,y,4,1,color);box(g,x+2,y+7,4,1,color);
                        box(g,x,y+2,1,4,color);box(g,x+7,y+2,1,4,color);box(g,x+3,y+3,2,2,color);}
        }
    }
    private static void bar(GuiGraphicsExtractor g,int x,int y,int w,int h,
                            GuardianHudModel.View v,float trail,boolean seal) {
        int p=v.form(),n=v.fill(w),t=Math.clamp(Math.round(trail*w),n,w);
        box(g,x-1,y-1,w+2,h+2,seal?0xff416158:0xff2e211b);
        box(g,x,y,w,h,seal?0xff263535:RAIL);
        box(g,x,y,t,h,seal?0xff676550:0xff725e47);
        int ink=seal&&v.ratio()<=.05f?0xffb89b78:FILL[p];
        box(g,x,y,n,h,ink);box(g,x,y,n,1,seal&&v.ratio()<=.05f?0xffdac29d:INK[p]);
        if(n>0)box(g,x,y+h-1,n,1,DARK[p]);
        if(!seal){
            for(int mark:new int[]{30,50,70}){
                int s=x+mark*w/100;
                box(g,s,y-1,1,h+2,0xff281f1b);
                box(g,s,y-2,1,1,0xffdbbe99);
            }
        }else{
            // The final form keeps the same (global) HP denominator as I–III.
            // A fine squared seam gives long/low health a consistent scale.
            for(int i=1;i<10;i++)box(g,x+i*w/10,y+h-1,1,1,0xff152526);
        }
    }
    private static void rite(GuiGraphicsExtractor g,Font f,GuardianHudModel.Layout l,GuardianHudModel.View v,float trail){
        int x=l.x(),y=l.y(),w=l.width(),p=v.form();
        box(g,x,y,w,34,0xf5161817);box(g,x+1,y+1,w-2,11,0xf324221e);
        corners(g,x,y,w,34,BORDER);
        phaseGem(g,x+6,y+3,p,INK[p]);
        caption(g,f,FORM[p],x+18,y+3,w-94,PAPER);
        String hp=hp(f,v,w>=200?66:34);
        right(g,f,hp,x+w-6,y+3,INK[p]);
        bar(g,x+7,y+15,w-14,6,v,trail,false);
        for(int i=0;i<4;i++){
            int left=x+6+13*i;
            box(g,left,y+24,12,8,i==p?DARK[p]:0xff282623);
            g.centeredText(f,RUNES[i],left+6,y+24,i==p?INK[p]:MUTED);
        }
        String advice=v.protection()==GuardianHudFrame.TRANSITION?"Смена формы":w>=196?"Хранитель Разлома":"";
        caption(g,f,advice,x+64,y+24,w-70,MUTED);
    }
    private static void seal(GuiGraphicsExtractor g,Font f,GuardianHudModel.Layout l,GuardianHudModel.View v,float trail,int supportCount){
        int x=l.x(),y=l.y(),w=l.width();
        box(g,x,y,w,34,0xf310181a);box(g,x+1,y+1,w-2,11,0xf1263536);
        corners(g,x,y,w,34,0xff728e81);corners(g,x+2,y+2,w-4,30,0xff283a38);
        phaseGem(g,x+5,y+3,3,INK[3]);
        String hp=hp(f,v,w>=200?66:34);
        g.text(f,"IV",x+16,y+3,INK[3]);
        caption(g,f,FORM[3],x+31,y+3,w-39-f.width(hp),PAPER);
        right(g,f,hp,x+w-6,y+3,INK[3]);
        bar(g,x+7,y+15,w-14,6,v,trail,true);
        String support=supportCount>=0?"Опоры: "+supportCount:"";
        if(w>=168&&!support.isEmpty()){
            int r=x+w-7-f.width(support);
            box(g,r-6,y+26,3,3,0xff738984);
            g.text(f,support,r,y+24,MUTED);
        }
        String status=switch(v.protection()){
            case GuardianHudFrame.TRANSITION -> "Печать закрыта";
            case GuardianHudFrame.OPEN -> "Уязвим";
            default -> "";
        };
        caption(g,f,status,x+7,y+24,w-14-(w>=168&&!support.isEmpty()?f.width(support)+10:0),
                v.protection()==GuardianHudFrame.OPEN?0xffc2d6c6:INK[3]);
    }
}
