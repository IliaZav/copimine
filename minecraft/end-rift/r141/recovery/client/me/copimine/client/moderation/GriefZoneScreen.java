package me.copimine.client.moderation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import me.copimine.fabric.moderation.GriefBlueprintWire.BlueprintFrame;
import me.copimine.fabric.moderation.GriefBlueprintWire.Checkpoint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Responsive, server-confirmed recovery controls; no edit occurs while selecting a checkpoint. */
public final class GriefZoneScreen extends Screen {
    private static final int BG=0xff14191c, HEADER=0xff1c2429, CARD=0xff1b2226, BORDER=0xff32414a;
    private static final int TEXT=0xffeef6f2, MUTED=0xffa4b8b2, CYAN=0xff45e0d0, GREEN=0xff4be89a, GOLD=0xfff5cb69, RED=0xffff707a;
    private static final DateTimeFormatter TS=DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final String ARMED="Подтверждение: ";
    private BlueprintFrame frame;
    private int x,y,w,h,cpOffset,rows,actionsY;
    private boolean rollbackArmed,undoArmed;
    public GriefZoneScreen(BlueprintFrame initial){super(Component.literal("Восстановление зоны"));this.frame=initial==null?BlueprintFrame.clear():initial;}
    public void updateFrame(BlueprintFrame updated){
        frame=updated==null?BlueprintFrame.clear():updated;
        rollbackArmed=frame.autoSpikeSummary().startsWith(ARMED);
        if(!frame.canUndo())undoArmed=false;
        rebuildWidgets();
    }
    private String fit(String s,int n){if(s==null)return "";return font.width(s)<=n?s:font.plainSubstrByWidth(s,Math.max(1,n-font.width("…")))+"…";}
    private Button btn(int rx,int ry,int ww,int hh,String label,int accent,Runnable run){var b=addRenderableWidget(new FlatBtn(x+rx,y+ry,Math.max(8,ww),hh,label,accent,run)); b.setTooltip(Tooltip.create(Component.literal(label)));return b;}
    private final class FlatBtn extends Button {
        final int accent;
        FlatBtn(int bx,int by,int bw,int bh,String label,int a,Runnable run){super(bx,by,bw,bh,Component.literal(label),b->run.run(),DEFAULT_NARRATION);accent=a;}
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY(),r=l+getWidth(),b=t+getHeight();boolean hot=active&&(isHovered()||isFocused());
            g.fill(l,t,r,b,hot?accent:active?BORDER:0xff262f35);g.fill(l+1,t+1,r-1,b-1,hot?0xff25333a:active?CARD:0xff161b1e);
            String txt=fit(getMessage().getString(),getWidth()-6);g.text(font,txt,l+(getWidth()-font.width(txt))/2,t+(getHeight()-8)/2,active?TEXT:MUTED);
        }
    }
    private boolean selected(){return frame.hasPos1()&&frame.hasPos2();}
    private void select(String type,long time,String val){rollbackArmed=false;undoArmed=false;GriefSchematicRenderer.sendAction(type,time,val);}
    private void actor(int delta){
        List<String> options=frame.actors();if(options.isEmpty())return;
        int pos=frame.actorFilter().isEmpty()?0:options.indexOf(frame.actorFilter())+1;
        int next=Math.floorMod(pos+delta,options.size()+1);select("SET_ACTOR",0L,next==0?"":options.get(next-1));
    }
    @Override protected void init(){
        w=Math.min(436,Math.max(294,width-16));h=Math.min(278,Math.max(216,height-16));x=(width-w)/2;y=(height-h)/2;
        int gap=4,pad=10,total=w-2*pad;actionsY=h-47;rows=Math.max(2,(actionsY-116)/19);
        cpOffset=Math.clamp(cpOffset,0,Math.max(0,frame.checkpoints().size()-rows));
        btn(w-28,6,18,18,"×",RED,this::onClose);
        long at=frame.targetTimeMs()>0?frame.targetTimeMs():System.currentTimeMillis();
        String[] timeNames={"Авто", "−1ч", "−15м", "−1м", "+1м", "+15м", "↻"};
        long[] delta={0,-3_600_000L,-900_000L,-60_000L,60_000L,900_000L,0};
        int tw=(total-gap*6)/7;
        for(int i=0;i<timeNames.length;i++){int j=i;btn(pad+i*(tw+gap),60,i==6?total-i*(tw+gap):tw,18,timeNames[i],i==0?GOLD:CYAN,()->{
            if(j==0)select("AUTO_SPIKE",0L,"");else if(j==6)select("REFRESH",0L,"");else select("SET_TIME",Math.clamp(at+delta[j],0L,System.currentTimeMillis()),"");
        }).active=selected();}
        int aw=(total-gap*2)*41/100,mw=(total-gap*2)*30/100,ow=total-gap*2-aw-mw;
        btn(pad,82,18,18,"‹",CYAN,()->actor(-1)).active=!frame.actors().isEmpty();
        btn(pad+20,82,aw-40,18,frame.actorFilter().isEmpty()?"Все игроки":frame.actorFilter(),CYAN,()->actor(1)).active=!frame.actors().isEmpty();
        btn(pad+aw-18,82,18,18,"›",CYAN,()->actor(1)).active=!frame.actors().isEmpty();
        String mode=switch(frame.mode()){case "DAMAGE"->"Сломанные";case "HAZARDS"->"Блоки и опасности";default->"Все изменения";};
        var modeButton=btn(pad+aw+gap,82,mw,18,mode,CYAN,()->select("SET_MODE",0L,switch(frame.mode()){case "ALL"->"DAMAGE";case "DAMAGE"->"HAZARDS";default->"ALL";}));modeButton.active=selected();modeButton.setTooltip(Tooltip.create(Component.literal(mode+". Цикл: все изменения → только сломанные → поставленные, вода, лава, TNT, огонь.")));
        btn(pad+aw+mw+2*gap,82,ow,18,GriefSchematicRenderer.isRenderEnabled()?"3D: вкл":"3D: выкл",GREEN,()->{GriefSchematicRenderer.toggleRender();rebuildWidgets();});
        var cps=frame.checkpoints();
        if(cps.size()>rows){btn(w-56,102,20,12,"▲",CYAN,()->{cpOffset=Math.max(0,cpOffset-1);rebuildWidgets();}).active=cpOffset>0;
            btn(w-32,102,20,12,"▼",CYAN,()->{cpOffset=Math.min(cps.size()-rows,cpOffset+1);rebuildWidgets();}).active=cpOffset+rows<cps.size();}
        for(int i=0;i<rows&&cpOffset+i<cps.size();i++){
            Checkpoint cp=cps.get(cpOffset+i);boolean active=cp.timeMs()==frame.targetTimeMs();
            String tag=(active?"✓ ":cp.autoSpike()?"★ ":"")+TS.format(Instant.ofEpochMilli(cp.timeMs()))+"  • "+cp.blockCount()+" соб.  • "+cp.actors();
            btn(pad,116+i*19,total,17,tag,active?GREEN:cp.autoSpike()?GOLD:CYAN,()->select("SET_TIME",cp.timeMs(),""));
        }
        int rollbackW=(total-gap*2)*49/100,undoW=(total-gap*2)*29/100,clearW=total-gap*2-rollbackW-undoW;
        btn(pad,actionsY,rollbackW,21,rollbackArmed?"Подтвердить ("+frame.totalAffected()+")":"Проверить и восстановить",rollbackArmed?GOLD:GREEN,()->{
            undoArmed=false;GriefSchematicRenderer.sendAction(rollbackArmed?"ROLLBACK":"ARM_ROLLBACK",frame.targetTimeMs(),"");
        }).active=selected()&&frame.totalAffected()>0;
        btn(pad+rollbackW+gap,actionsY,undoW,21,undoArmed?"Подтвердить отмену":"Отменить откат",GOLD,()->{undoArmed=!undoArmed;rollbackArmed=false;GriefSchematicRenderer.sendAction("UNDO",0L,"");rebuildWidgets();}).active=frame.canUndo();
        btn(pad+rollbackW+undoW+2*gap,actionsY,clearW,21,"Сброс зоны",RED,()->{select("CLEAR",0L,"");onClose();});
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+w+2,y+h+2,0xb0000000);g.fill(x,y,x+w,y+h,BORDER);g.fill(x+1,y+1,x+w-1,y+h-1,BG);g.fill(x+1,y+1,x+w-1,y+29,HEADER);g.fill(x+10,y+28,x+105,y+29,CYAN);
        g.text(font,"Восстановление зоны",x+10,y+7,TEXT);
        String zone=selected()?"["+Math.min(frame.pos1().getX(),frame.pos2().getX())+"…"+Math.max(frame.pos1().getX(),frame.pos2().getX())+", "+Math.min(frame.pos1().getY(),frame.pos2().getY())+"…"+Math.max(frame.pos1().getY(),frame.pos2().getY())+", "+Math.min(frame.pos1().getZ(),frame.pos2().getZ())+"…"+Math.max(frame.pos1().getZ(),frame.pos2().getZ())+"]  "+frame.dimension():"Выделите углы жезлом: ЛКМ и ПКМ";
        g.text(font,fit(zone,w-46),x+10,y+18,MUTED);
        g.fill(x+10,y+32,x+w-10,y+56,BORDER);g.fill(x+11,y+33,x+w-11,y+55,CARD);
        String time=frame.targetTimeMs()>0?TS.format(Instant.ofEpochMilli(frame.targetTimeMs())):"нет";
        g.text(font,fit(time+"  • +"+frame.restoreCount()+"  −"+frame.removeCount()+"  • NBT "+frame.containerCount(),w-30),x+15,y+35,GREEN);
        String status=frame.autoSpikeSummary().isBlank()?"Выберите точку времени. Пока мир не меняется.":frame.autoSpikeSummary();
        g.text(font,fit(status,w-30),x+15,y+46,rollbackArmed?GOLD:MUTED);
        g.text(font,"История • выберите момент",x+10,y+104,MUTED);
        if(frame.checkpoints().isEmpty())g.text(font,"Нет событий в выбранной зоне.",x+16,y+130,MUTED);
        g.text(font,fit("Зелёный: вернуть   Красный: убрать   Золотой: NBT",w-20),x+10,y+h-24,MUTED);
        g.text(font,fit("Сначала проверка. Затем подтверждение (20 с). Предметы с земли не отзываются.",w-20),x+10,y+h-12,MUTED);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
