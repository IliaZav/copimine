package me.copimine.fabric.dungeon;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import static me.copimine.client.StoneToolPanel.*;

/** Editor chrome for existing dungeon controls. All edits still validate and execute on the server. */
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
    private Grid a;
    BuilderScreen(EditorFrame frame) {
        super(Component.literal("Редактор данжа"));
        this.frame=frame;
    }
    private Button button(int left,int row,int width,String label,int accent,boolean primary,Runnable action) {
        return addRenderableWidget(new ToolButton(font,a.near()+left,a.row(row),width,a.buttonH(),label,accent,primary,action));
    }
    private void run(String command) {
        var connection=minecraft.getConnection();
        if(connection!=null)connection.sendCommand("cmdungeon "+command);
        onClose();
    }
    private String prefix(){return KEYS[tab].toUpperCase(Locale.ROOT)+".";}
    private boolean gate(){return KEYS[tab].equals("gate");}
    static boolean validName(String s){return s.matches("[a-z0-9_-]{1,40}");}
    private String matching(){
        String key=prefix()+lastName+":";
        for(var n:frame.names())if(n.startsWith(key))return n;
        return "";
    }
    private boolean enabled(){return matching().endsWith(":1");}
    static String toggleVerb(boolean gate,boolean enabled){
        return gate?(enabled?"open":"close"):(enabled?"disable":"enable");
    }
    private void action(String op){
        if(!validName(lastName))return;
        if(op.equals("remove")&&!pending.equals(op)){
            pending=op;rebuildWidgets();return;
        }
        run(KEYS[tab]+" "+op+" "+lastName);
    }
    private void cycle(int step){
        var prefix=prefix();
        var names=frame.names().stream().filter(n->n.startsWith(prefix)&&n.lastIndexOf(':')>prefix.length())
                .map(n->n.substring(prefix.length(),n.lastIndexOf(':'))).toList();
        if(names.isEmpty())return;
        int at=names.indexOf(lastName);
        id.setValue(names.get(at<0?0:Math.floorMod(at+step,names.size())));
    }
    private void refresh(){
        pending="";
        remove.setMessage(Component.literal("Удалить"));
        type.setMessage(Component.literal(LABELS[tab]+"   "+String.format(Locale.ROOT,"%02d",tab+1)+"/14"));
        boolean exists=!matching().isEmpty();
        toggle.setMessage(Component.literal(gate()?(enabled()?"Открыть ворота":"Закрыть ворота"):(enabled()?"Отключить":"Включить")));
        save.active=!exists && validName(lastName) && first()!=null && second()!=null;
        remove.active=exists && !(gate() && enabled());
        toggle.active=show.active=exists;
        tip(type,hint());
        tip(save,exists?"Объект уже сохранён.":first()==null||second()==null?"Сначала поставьте обе точки.":"Создать объект с этим именем и выделением.");
        tip(remove,gate()&&enabled()?"Откройте ворота перед удалением.":"Удаление требует подтверждения.");
        tip(show,"Показать владельцу редактора сохранённый объём объекта.");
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
        a=fit(width,height);id=null;
        int w=a.inner(),h=(w-6)/2,right=h+6;
        if(!pending.isEmpty()){
            var cancel=button(0,7,h,"Отмена",GOLD,false,()->{pending="";rebuildWidgets();});
            button(right,7,w-right,"Удалить объект",WARN,true,()->action("remove"));
            setInitialFocus(cancel);
            return;
        }
        final int edge=24, centre=edge+5,middle=w-centre*2;
        var prevKind=button(0,0,edge,"‹",GOLD,false,()->changeKind(-1));
        type=button(centre,0,middle,"",GOLD,true,()->changeKind(1));
        var nextKind=button(w-edge,0,edge,"›",GOLD,false,()->changeKind(1));
        tip(prevKind,"Предыдущий тип объекта");tip(nextKind,"Следующий тип объекта");
        var prevName=button(0,1,edge,"‹",GREEN,false,()->cycle(-1));
        var nextName=button(w-edge,1,edge,"›",GREEN,false,()->cycle(1));
        tip(prevName,"Предыдущий сохранённый объект этого типа");tip(nextName,"Следующий сохранённый объект этого типа");
        id=addRenderableWidget(new ToolField(font,a.near()+centre+3,a.row(1),middle-6,a.buttonH(),Component.literal("Имя объекта")));
        id.setMaxLength(40);
        id.setHint(Component.literal("Имя: vault_01"));
        id.setValue(lastName);
        int three=(w-10)/3;
        var p1=button(0,4,three,"Точка A",GREEN,false,()->run("pos1"));
        var p2=button(three+5,4,three,"Точка B",GOLD,false,()->run("pos2"));
        var wand=button(2*(three+5),4,w-2*(three+5),frame.wand()?"Убрать жезл":"Взять жезл",GOLD,false,()->run("wand"));
        tip(p1,"Поставить A по положению игрока");tip(p2,"Поставить B по положению игрока");
        tip(wand,"С жезлом: ЛКМ ставит A, ПКМ ставит B.");
        save=button(0,5,h,"Создать",GREEN,true,()->action("set"));
        show=button(right,5,w-right,"Показать объём",GOLD,false,()->action("show"));
        toggle=button(0,6,h,"",GOLD,false,()->action(toggleVerb(gate(),enabled())));
        remove=button(right,6,w-right,"Удалить",WARN,false,()->action("remove"));
        button(w-69,7,69,"В админку",GOLD,false,()->commandMain("cmadmin gui"));
        id.setResponder(value->{lastName=value;refresh();});
        refresh();
    }
    private BlockPos first(){return frame.selection()==null?null:frame.selection().a();}
    private BlockPos second(){return frame.selection()==null?null:frame.selection().b();}
    static String size(BlockPos a,BlockPos b){
        return a==null||b==null?"":(Math.abs((long)a.getX()-b.getX())+1)+" × "+
            (Math.abs((long)a.getY()-b.getY())+1)+" × "+(Math.abs((long)a.getZ()-b.getZ())+1);
    }
    private void point(GuiGraphicsExtractor g,int x,int w,String label,BlockPos p,int accent){
        well(g,x,a.row(2),w,a.buttonH());
        g.text(font,label,x+5,a.lineY(2),accent);
        g.text(font,clip(font,p==null?"не задана":p.toShortString(),w-26),x+21,a.lineY(2),p==null?MUTED:PAPER);
    }
    private String guidance(boolean exists){
        if(!validName(lastName))return lastName.isEmpty()?"Введите имя нового объекта.":"Имя: a–z, 0–9, _ или дефис.";
        if(!exists&&(first()==null||second()==null))return frame.wand()?"Жезл: ЛКМ ставит A, ПКМ ставит B.":"Отметьте точки A и B.";
        if(exists&&gate()&&enabled())return "Откройте ворота перед удалением.";
        return hint();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        String dim=frame.selection()==null?"":frame.selection().dimension();
        if(dim.startsWith("minecraft:"))dim=dim.substring(10);
        if("overworld".equals(dim))dim="Обычный мир";
        else if("the_nether".equals(dim))dim="Незер";
        else if("the_end".equals(dim))dim="Энд";
        String sub=(dim.isEmpty()?"Мир не указан":dim)+"  /  Жезл: "+(frame.wand()?"включён":"выключен");
        shell(g,font,a,"Редактор данжа",sub,GOLD);
        int x=a.near(),w=a.inner(),half=(w-6)/2,right=half+6;
        if(!pending.isEmpty()){
            int y=a.row(0);
            well(g,x,y,w,a.row(6)+a.buttonH()-y);
            g.fill(x+1,y+1,x+3,a.row(6)+a.buttonH()-1,WARN);
            g.text(font,"ВНИМАНИЕ  /  УДАЛЕНИЕ",x+10,a.lineY(1),WARN);
            g.text(font,clip(font,LABELS[tab]+" · "+lastName,w-20),x+10,a.lineY(2),PAPER);
            g.text(font,clip(font,"Сервер проверит, можно ли удалить объект.",w-20),x+10,a.lineY(4),MUTED);
        }else{
            field(g,id);
            point(g,x,half,"A",first(),GREEN);
            point(g,x+right,w-right,"B",second(),GOLD);
            var extent=size(first(),second());
            boolean exists=!matching().isEmpty(),on=exists&&enabled();
            String state=exists?(gate()?(on?"Ворота закрыты":"Ворота открыты"):(on?"Включён":"Выключен")):"Новый объект";
            g.text(font,clip(font,extent.isEmpty()?"Выделение не готово":"Размер: "+extent,half-2),x+2,a.lineY(3),MUTED);
            g.text(font,state,x+w-2-font.width(state),a.lineY(3),exists?(gate()&&on?WARN:GREEN):GOLD);
            g.text(font,clip(font,guidance(exists),w-77),x+2,a.lineY(7),MUTED);
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
    private String hint(){
        return switch(KEYS[tab]){
            case "gate"->"Пустой проём толщиной в один блок";
            case "entry"->"Имя входа должно совпадать с именем ворот";
            case "region"->"Защита от разрушения и установки блоков";
            case "room"->"Комната как отдельная часть данжа";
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
