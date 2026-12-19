package me.copimine.client;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.ServiceUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Gates and evacuation are real global operations. Show the proposed change before sending it. */
public final class WorldScreen extends Screen {
    private final Protocol.WorldFrame frame;
    private int x,y;
    private String pending="",proposal="",radius="";
    public WorldScreen(Protocol.WorldFrame frame){
        super(Component.literal("Миры CopiMine"));this.frame=frame;this.radius=Integer.toString(frame.radius());
    }
    private void command(String cmd){
        var connection=minecraft.getConnection();
        if(connection!=null){onClose();connection.sendCommand(cmd);}
    }
    private Button button(int left,int top,int w,String label,Runnable action){
        return addRenderableWidget(Button.builder(Component.literal(label),b->action.run())
                .bounds(x+left,y+top,w,20).build());
    }
    private void chooseDimension(String dim,String label,boolean open){
        pending="cmworld "+dim+(open?" close confirm":" open");
        proposal=open?"Закрыть "+label+" и вернуть игроков":"Открыть доступ: "+label;
        rebuildWidgets();
    }
    private void proposeRadius(String value){
        if(!ServiceUi.amount(value,100_000)||Integer.parseInt(value)<1000){proposal="Укажите радиус 1000–100 000";return;}
        int n=Integer.parseInt(value);
        if(n==frame.radius()){proposal="Такой радиус уже установлен";return;}
        pending="cmworld border set "+n+" confirm";
        proposal="Радиус "+n+" вокруг текущего спавна";
        rebuildWidgets();
    }
    @Override protected void init(){
        x=(width-300)/2;y=(height-224)/2;
        if(!pending.isEmpty()){
            button(12,172,132,"Отмена",()->{pending="";proposal="";rebuildWidgets();});
            button(156,172,132,"Подтвердить",()->command(pending));
            return;
        }
        button(12,65,132,frame.nether()?"Закрыть Незер":"Открыть Незер",()->chooseDimension("nether","Незер",frame.nether()));
        button(156,65,132,frame.end()?"Закрыть Энд":"Открыть Энд",()->chooseDimension("end","Энд",frame.end()));
        var entry=addRenderableWidget(new EditBox(font,x+12,y+108,131,20,Component.literal("Новый радиус")));
        entry.setMaxLength(6);entry.setValue(radius);entry.setHint(Component.literal("Радиус, блоки"));entry.setResponder(v->radius=v);
        button(156,108,132,"Проверить изменение",()->proposeRadius(radius));
        button(12,136,83,"5 000",()->proposeRadius("5000"));
        button(103,136,88,"10 000",()->proposeRadius("10000"));
        button(199,136,89,"20 000",()->proposeRadius("20000"));
        button(12,160,132,"Применить границу",()->{
            pending="cmworld border apply confirm";proposal="Применить границу вокруг текущего спавна";rebuildWidgets();
        });
        button(156,160,132,"Эвакуация",()->{
            pending="cmworld safecheck";proposal="Переместить игроков из закрытых зон";rebuildWidgets();
        });
        button(12,184,276,"В админку",()->command("cmadmin gui"));
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+300,y+224,0xff1d201b);
        g.fill(x+1,y+1,x+299,y+39,0xff302d22);
        g.fill(x+11,y+38,x+289,y+39,0xffefc579);
        g.text(font,"Миры и границы",x+12,y+8,0xffffefd3);
        g.text(font,"OVERWORLD   /   РАДИУС "+frame.radius()+" БЛОКОВ",x+12,y+24,0xffefc579);
        if(pending.isEmpty()){
            g.text(font,"Незер: "+(frame.nether()?"открыт":"закрыт"),x+12,y+49,0xffe6d9bb);
            g.text(font,"Энд: "+(frame.end()?"открыт":"закрыт"),x+156,y+49,0xffe6d9bb);
            g.text(font,"Новый радиус границы",x+12,y+94,0xffe6d9bb);
            if(!proposal.isEmpty())g.text(font,proposal,x+12,y+211,0xfff39e82);
        }else{
            g.fill(x+10,y+47,x+290,y+153,0xff302b23);
            g.text(font,"Проверьте действие",x+18,y+61,0xffefc579);
            g.text(font,font.plainSubstrByWidth(proposal,260),x+18,y+83,0xffffefd3);
            g.text(font,pending.startsWith("cmworld border")
                    ?"Игроков за новой границей вернёт на спавн.":"Параметры общие для всего сервера.",
                    x+18,y+110,0xffcbc4ac);
            g.text(font,"Сервер проверит действие и сообщит итог.",x+18,y+126,0xffcbc4ac);
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
