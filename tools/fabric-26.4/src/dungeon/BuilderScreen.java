package me.copimine.fabric.dungeon;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** The client offers editing actions. Every operation is authorized and validated by the server. */
final class BuilderScreen extends Screen {
    private static final String[] KEYS={"gate","entry","region","room","corridor","entrance","exit",
            "spawn","trigger","secret","wave","music","checkpoint","camera"};
    private static final String[] LABELS={"Ворота","Вход","Защита","Комната","Коридор","Вход в данж",
            "Выход","Точка спавна","Триггер","Секрет","Волна","Музыка","Чекпоинт","Камера"};
    private static String lastName="";
    private static int tab;
    private final EditorFrame frame;
    private EditBox id;
    private Button toggle,save,show,remove,type;
    private String pending="";
    private int x,y;
    BuilderScreen(EditorFrame frame) {
        super(Component.literal("Редактор данжа"));
        this.frame=frame;
    }
    private Button button(int left,int top,int width,String label,Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label),b->action.run())
                .bounds(x+left,y+top,width,18).build());
    }
    private void run(String command) {
        var connection=minecraft.getConnection();
        if(connection!=null)connection.sendCommand("cmdungeon "+command);
        onClose();
    }
    private String prefix(){return KEYS[tab].toUpperCase(Locale.ROOT)+".";}
    private boolean gate(){return KEYS[tab].equals("gate");}
    private String matching(){
        String key=prefix()+lastName+":";
        for(var n:frame.names())if(n.startsWith(key))return n;
        return "";
    }
    private boolean enabled(){return matching().endsWith(":1");}
    private void action(String op){
        if(!lastName.matches("[a-z0-9_-]{1,40}"))return;
        if(op.equals("remove")&&!pending.equals(op)){
            pending=op;remove.setMessage(Component.literal("Подтвердить"));return;
        }
        run(KEYS[tab]+" "+op+" "+lastName);
    }
    private void cycle(int step){
        var names=frame.names().stream().filter(n->n.startsWith(prefix()))
                .map(n->n.substring(prefix().length(),n.lastIndexOf(':'))).toList();
        if(names.isEmpty())return;
        int at=names.indexOf(lastName);
        id.setValue(names.get(at<0?0:Math.floorMod(at+step,names.size())));
    }
    private void refresh(){
        pending="";
        remove.setMessage(Component.literal("Удалить"));
        if(type!=null)type.setMessage(Component.literal("Тип: "+LABELS[tab]));
        boolean exists=!matching().isEmpty();
        toggle.setMessage(Component.literal(gate()?(enabled()?"Открыть":"Закрыть"):(enabled()?"Отключить":"Включить")));
        save.active=!exists && lastName.matches("[a-z0-9_-]{1,40}") &&
                frame.selection().a()!=null && frame.selection().b()!=null;
        remove.active=exists && !(gate() && enabled());
        toggle.active=show.active=exists;
    }
    private void changeKind(int step){
        tab=Math.floorMod(tab+step,KEYS.length);
        refresh();
    }
    private void commandMain(String text){
        var connection=minecraft.getConnection();
        if(connection!=null){onClose();connection.sendCommand(text);}
    }
    @Override protected void init(){
        x=(width-300)/2;y=(height-210)/2;
        button(8,27,24,"‹",()->changeKind(-1));
        type=button(37,27,226,"Тип: "+LABELS[tab],()->changeKind(1));
        button(268,27,24,"›",()->changeKind(1));
        button(8,50,24,"<",()->cycle(-1));
        button(268,50,24,">",()->cycle(1));
        id=addRenderableWidget(new EditBox(font,x+37,y+50,226,18,Component.literal("Имя области")));
        id.setMaxLength(40);
        id.setHint(Component.literal("Имя, например vault_01"));
        id.setValue(lastName);
        button(8,113,80,"Точка A",()->run("pos1"));
        button(92,113,80,"Точка B",()->run("pos2"));
        button(176,113,116,frame.wand()?"Убрать жезл":"Включить жезл",()->run("wand"));
        save=button(8,138,140,"Создать",()->action("set"));
        show=button(152,138,140,"Выделить",()->action("show"));
        toggle=button(8,160,140,"",()->action(gate()?(enabled()?"open":"close"):(enabled()?"disable":"enable")));
        remove=button(152,160,140,"Удалить",()->action("remove"));
        button(220,185,72,"В админку",()->commandMain("cmadmin gui"));
        id.setResponder(value->{lastName=value;refresh();});
        refresh();
    }
    private String point(BlockPos p){return p==null?"—":p.toShortString();}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+300,y+210,0xff1d201b);
        g.fill(x+1,y+1,x+299,y+24,0xff302d22);
        g.fill(x+8,y+22,x+292,y+23,0xffefc579);
        g.text(font,"Редактор данжа",x+9,y+8,0xffffefd3);
        g.fill(x+8,y+71,x+292,y+110,0xff2e3027);
        String status=matching().isEmpty()?"Новая область":gate()?(enabled()?"Цель: закрыть":"Цель: открыть"):(enabled()?"Включено":"Выключено");
        g.text(font,status,x+290-font.width(status),y+8,0xff81dddf);
        var a=frame.selection().a();var b=frame.selection().b();
        g.text(font,"A   "+point(a),x+10,y+75,0xff73f5df);
        g.text(font,"B   "+point(b),x+10,y+87,0xffffbf54);
        if(a!=null&&b!=null){
            String size=(Math.abs(a.getX()-b.getX())+1)+" × "+(Math.abs(a.getY()-b.getY())+1)+" × "+(Math.abs(a.getZ()-b.getZ())+1);
            g.text(font,size,x+10,y+99,0xffe6eaff);
        }
        g.text(font,font.plainSubstrByWidth(hint(),204),x+10,y+185,0xffe6d9bb);
        g.text(font,"Жезл • ЛКМ: A / ПКМ: B",x+10,y+198,0xffbab8a6);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
    private String hint(){
        return switch(KEYS[tab]){
            case "gate"->"Пустой проём толщиной в один блок";
            case "entry"->"Имя входа должно совпадать с именем ворот";
            case "region"->"Запрет разрушения и установки блоков игроками";
            case "room"->"Комната как отдельная единица данжа";
            case "corridor"->"Коридор между комнатами";
            case "entrance"->"Точка входа игрока в данж";
            case "exit"->"Точка выхода после прохождения";
            case "spawn"->"Точка появления мобов";
            case "trigger"->"Триггер события или условия";
            case "secret"->"Скрытая зона или секрет";
            case "wave"->"Зона волны мобов";
            case "music"->"Зона смены музыки";
            case "checkpoint"->"Контрольная точка прогресса";
            case "camera"->"Точка кинематографической камеры";
            default->"";
        };
    }
}
