package me.copimine.client;

import me.copimine.fabric.Protocol;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static me.copimine.client.StoneToolPanel.*;

/** UI for the same server-authoritative global gates, border and evacuation commands. */
public final class WorldScreen extends Screen {
    private final Protocol.WorldFrame frame;
    private Grid a;
    private EditBox entry;
    private String pending="",proposal="",detail="",radius,notice="";
    private boolean risk,noticeError;
    public WorldScreen(Protocol.WorldFrame frame){
        super(Component.literal("Миры CopiMine"));this.frame=frame;this.radius=Integer.toString(frame.radius());
    }
    private void command(String cmd){
        var connection=minecraft.getConnection();
        if(connection!=null){onClose();connection.sendCommand(cmd);}
    }
    private Button btn(int left,int row,int w,String label,int accent,boolean primary,Runnable task){
        return addRenderableWidget(new ToolButton(font,a.near()+left,a.row(row),w,a.buttonH(),label,accent,primary,task));
    }
    private void confirm(String cmd,String title,String explanation,boolean destructive){
        pending=cmd;proposal=title;detail=explanation;risk=destructive;rebuildWidgets();
    }
    private void chooseDimension(String dim,String label,boolean open){
        confirm(dimCommand(dim,open),(open?"Закрыть ":"Открыть ")+label,
                open?"Игроков из этого мира вернёт сервер.":"Сервер проверит, можно ли открыть доступ.",open);
    }
    private void proposeRadius(String value){
        radius=value;
        var c=StoneToolPanel.radius(value,frame.radius());
        if(c.command().isEmpty()){notice=c.title();noticeError=c.risk();return;}
        confirm(c.command(),c.title(),c.detail(),c.risk());
    }
    @Override protected void init(){
        a=fit(width,height);entry=null;
        int w=a.inner(),h=(w-6)/2,right=h+6;
        if(!pending.isEmpty()){
            var cancel=btn(0,7,h,"Отмена",GOLD,false,()->{
                pending="";notice="";rebuildWidgets();
            });
            btn(right,7,w-right,"Подтвердить",risk?WARN:GREEN,true,()->command(pending));
            setInitialFocus(cancel);
            return;
        }
        var n=btn(0,1,h,frame.nether()?"Закрыть Незер":"Открыть Незер",
                frame.nether()?WARN:GREEN,true,()->chooseDimension("nether","Незер",frame.nether()));
        tip(n,frame.nether()?"Закрытие вернёт игроков из Незера.":"Открытие будет проверено сервером.");
        var e=btn(right,1,w-right,frame.end()?"Закрыть Энд":"Открыть Энд",
                frame.end()?WARN:GREEN,true,()->chooseDimension("end","Энд",frame.end()));
        tip(e,frame.end()?"Закрытие вернёт игроков из Энда.":"Энд закрыт. Готовность определяет сервер.");
        entry=addRenderableWidget(new ToolField(font,a.near()+3,a.row(3),h-6,a.buttonH(),Component.literal("Радиус в блоках")));
        entry.setMaxLength(6);
        entry.setValue(radius);entry.setHint(Component.literal("1 000 – 100 000"));
        entry.setResponder(v->{radius=v;notice="";});
        btn(right,3,w-right,"Проверить радиус",GOLD,true,()->proposeRadius(radius));
        int preset=(w-12)/3;
        for(int i=0;i<3;i++){
            int v=new int[]{5000,10000,20000}[i];
            var quick=btn(i*(preset+6),4,i==2?w-2*(preset+6):preset,number(v),GOLD,false,
                            ()->proposeRadius(Integer.toString(v)));
            tip(quick,"Предложить радиус "+number(v)+" блоков");
        }
        btn(0,5,h,"Применить границу",GOLD,false,()->confirm("cmworld border apply","Применить сохранённую границу",
            "Сервер повторно выставит сохранённый радиус.",false));
        btn(right,5,w-right,"Эвакуация",WARN,false,()->confirm("cmworld safecheck","Проверить закрытые зоны",
            "Игроков из закрытых миров вернёт сервер.",true));
        btn(0,7,w,"Назад в админку",GOLD,false,()->command("cmadmin gui"));
    }
    private void status(GuiGraphicsExtractor g,int x,int w,String label,boolean open){
        int y=a.row(0),h=a.buttonH();
        well(g,x,y,w,h);
        String s=open?"Открыт":"Закрыт";
        g.text(font,label,x+6,a.lineY(0),PAPER);
        g.text(font,s,x+w-font.width(s)-7,a.lineY(0),open?GREEN:WARN);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        String caption="Обычный мир  /  Радиус "+(frame.radius()>0?number(frame.radius()):"нет данных");
        shell(g,font,a,"Миры и границы",caption,GOLD);
        int x=a.near(),w=a.inner(),half=(w-6)/2,right=half+6;
        if(pending.isEmpty()){
            status(g,x,half,"Незер",frame.nether());
            status(g,x+right,w-right,"Энд",frame.end());
            g.text(font,"Радиус границы · в блоках",x+2,a.lineY(2),MUTED);
            field(g,entry);
            String note=notice.isEmpty()?(frame.end()?"Доступ и граница общие для сервера.":"Энд закрыт. Готовность проверит сервер."):notice;
            g.text(font,clip(font,note,w-4),x+2,a.lineY(6),noticeError?WARN:MUTED);
        }else{
            int y=a.row(0);
            well(g,x,y,w,a.row(6)+a.buttonH()-y);
            g.fill(x+1,y+1,x+3,a.row(6)+a.buttonH()-1,risk?WARN:GOLD);
            g.text(font,risk?"ВНИМАНИЕ  /  ОБЩЕЕ ДЕЙСТВИЕ":"ПРОВЕРКА  /  ОБЩЕЕ ДЕЙСТВИЕ",x+10,a.lineY(1),risk?WARN:GOLD);
            g.text(font,clip(font,proposal,w-20),x+10,a.lineY(2),PAPER);
            g.text(font,clip(font,detail,w-20),x+10,a.lineY(4),MUTED);
            g.text(font,"Итог сообщит сервер.",x+10,a.lineY(5),MUTED);
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
