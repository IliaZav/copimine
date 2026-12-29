package me.copimine.fabric.dungeon;

import java.util.*;
import me.copimine.client.admin.WorkshopScreen;
import me.copimine.client.admin.AdminHubClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;

/** A workflow over the original server-owned selection, gate and region commands. */
final class BuilderScreen extends WorkshopScreen {
    private static final String[] KEYS={"gate","entry","region","room","corridor","entrance","exit","spawn","trigger","secret","wave","music","checkpoint","camera"};
    private static final String[] NAMES={"Ворота","Вход ворот","Защита","Комната","Коридор","Вход в данж","Выход","Спавн","Триггер","Тайник","Волна","Музыка","Чекпоинт","Камера"};
    private static final String[] HELP={
        "Выдели пустой проём толщиной в один блок.","Имя должно совпадать с воротами.","Защита от установки и разрушения блоков.",
        "Границы одного зала.","Проход между залами.","Область входа игрока.","Выход после прохождения.",
        "Область появления мобов.","Граница срабатывания события.","Скрытая область.","Область волны.","Зона звука.","Сохранённая точка пути.","Область камеры."};
    private static final String[] PAGES={"Объекты","Тип зоны","Границы","Сдвиг","Действия","План","Ядро","Админка"};
    private static final Item[] ICONS={Items.BOOK,Items.COMPASS,Items.BLAZE_ROD,Items.ENDER_PEARL,Items.REDSTONE,Items.MAP,Items.END_CRYSTAL,Items.COMMAND_BLOCK};
    private static int kind=3,page=0,step=1;
    private static String id="",dimension="";
    private static java.lang.ref.WeakReference<Object> owner=new java.lang.ref.WeakReference<>(null);
    private final EditorFrame frame;
    private String filter="",participants="10";
    private static boolean expand;
    BuilderScreen(EditorFrame frame){
        super("Редактор данжа");this.frame=frame;
        var link=net.minecraft.client.Minecraft.getInstance().getConnection();
        String dim=frame.selection()==null?"":frame.selection().dimension();
        if(link!=owner.get()||!dimension.equals(dim)){owner=new java.lang.ref.WeakReference<>(link);dimension=dim;id="";page=0;kind=3;}
    }
    static boolean validName(String s){return s!=null&&s.matches("[a-z0-9_-]{1,40}");}
    static String toggleVerb(boolean gate,boolean enabled){return gate?(enabled?"open":"close"):(enabled?"disable":"enable");}
    static String size(BlockPos a,BlockPos b){
        if(a==null||b==null)return "";
        return (Math.abs((long)a.getX()-b.getX())+1)+" × "+(Math.abs((long)a.getY()-b.getY())+1)+" × "+(Math.abs((long)a.getZ()-b.getZ())+1);
    }
    private BlockPos first(){return frame.selection()==null?null:frame.selection().a();}
    private BlockPos second(){return frame.selection()==null?null:frame.selection().b();}
    private boolean both(){return first()!=null&&second()!=null;}
    private String point(BlockPos p){return p==null?"не задана":p.toShortString();}
    private String key(){return KEYS[kind].toUpperCase(Locale.ROOT)+"."+id;}
    private boolean exists(){return frame.names().contains(key()+":0")||enabled();}
    private boolean enabled(){return frame.names().contains(key()+":1");}
    @Override protected String heading(){return "Данж   /   "+PAGES[page];}
    @Override protected String caption(){return page==6?"Галерея → Крипта → Ядро → Печати":NAMES[kind]+"   ·   "+(id.isEmpty()?"новая область":id)+"    /    "+dimension.replace("minecraft:","");}
    // Dungeon Studio injects its button at the tail of this concrete screen lifecycle.
    @Override protected void init(){super.init();}
    @Override protected void controls(){
        if(page==6)field("Размер группы · 1–64",participants,2,s->participants=s);
        if(page==0)field("Найти по имени или типу",filter,40,s->filter=s);
        if(page==2||page==4&&!exists())field("Имя области · a-z, 0-9, _ и -",id,40,s->id=s.trim().toLowerCase(Locale.ROOT));
    }
    private void go(int p){if(p==7){command("cmhub");return;}page=p;reset();}
    @Override protected void menu(){for(int i=0;i<8;i++){int j=i;nav(i,8,ICONS[i],PAGES[i],page==i,()->go(j));}}
    @Override protected void navigate(int delta){go(Math.floorMod(page+delta,7));}
    private void issue(String cmd,boolean stay){
        command("cmdungeon "+cmd);
        if(stay)command("cmdungeon editor");else onClose();
    }
    private void plan(){
        var player=minecraft.player;
        var center=player==null?first():player.blockPosition();
        if(center==null){info("Нет точки отсчёта.",DIM);return;}
        int minX=center.getX(),maxX=minX,minZ=center.getZ(),maxZ=minZ;
        var boxes=new ArrayList<>(frame.boxes());
        if(both())boxes.add(new EditorFrame.Box(dimension,Math.min(first().getX(),second().getX()),0,
            Math.min(first().getZ(),second().getZ()),Math.max(first().getX(),second().getX()),0,
            Math.max(first().getZ(),second().getZ()),GREEN));
        for(var box:boxes){
            minX=Math.min(minX,box.minX());minZ=Math.min(minZ,box.minZ());
            maxX=Math.max(maxX,box.maxX());maxZ=Math.max(maxZ,box.maxZ());
        }
        int spanX=maxX-minX+1,spanZ=maxZ-minZ+1;
        info("Север ↑   "+spanX+" × "+spanZ+"   ·   Белая точка — ты",WHITE);
        int height=bottom-caret-43;
        double scale=Math.min((wide-14.0)/spanX,(height-14.0)/spanZ);
        int ox=x+(wide-(int)(spanX*scale))/2,oz=caret+(height-(int)(spanZ*scale))/2;
        area(x,caret,wide,height,RAIL);
        for(int a=x+8;a<x+wide;a+=12)for(int b=caret+8;b<caret+height;b+=12)area(a,b,1,1,LINE);
        for(var box:boxes){
            int a=ox+(int)((box.minX()-minX)*scale),b=oz+(int)((box.minZ()-minZ)*scale);
            int dx=Math.max(2,(int)((box.maxX()-box.minX()+1)*scale)),dz=Math.max(2,(int)((box.maxZ()-box.minZ()+1)*scale));
            area(a,b,dx,dz,0x25000000|(box.color()&0xffffff));g.outline(a,b,dx,dz,box.color());
        }
        area(ox+(int)((center.getX()-minX+.5)*scale)-2,oz+(int)((center.getZ()-minZ+.5)*scale)-2,4,4,WHITE);
        caret+=height+3;info(both()?"Зелёный контур · A–B   "+size(first(),second()):"Выдели A и B, чтобы проверить границы.",GREEN);
        grid(List.of(choice("К границам",WHITE,()->go(2)),choice("К объектам",WHITE,()->go(0))),2);
    }
    private void areaAction(String verb){
        if(!validName(id)){showToast(false,"Имя должно содержать 1–40 символов a-z, 0–9, _ или -.");return;}
        issue(KEYS[kind]+" "+verb+" "+id,!verb.equals("show"));
    }
    @Override protected void content(){
        var cells=new ArrayList<Choice>();
        int cols=wide>=390?3:2;
        if(page==5){plan();return;}
        if(page==6){
            info("1   Наведи прицел на пол у печатей.",WHITE);
            info("2   Введи размер группы и поставь ядро.",WHITE);
            String count=participants.strip();
            cells.add(choice("Проверить ядро",GREEN,()->AdminHubClient.sendAction("ev_cmd","","core status","")));
            cells.add(choice("Поставить ядро",GOLD,count.matches("[1-9]|[1-5][0-9]|6[0-4]")?()->ask("Поставить ядро под прицелом для "+count+" игроков?",()->AdminHubClient.sendAction("ev_cmd","","core set "+count,"")):null));
            cells.add(choice("Мой маршрут",WHITE,()->{onClose();command("cmroute");}));
            cells.add(choice("Волны и босс",WHITE,()->command("cmhub event")));
            cells.add(choice("Удалить ядро",RED,()->ask("Остановить попытку и удалить ядро? Взносы сбросятся.",()->AdminHubClient.sendAction("ev_cmd","","core delete",""))));
            grid(cells,2);return;
        }
        if(page==0){
            info("Сохранено в этом мире · "+frame.names().size(),DIM);
            cells.add(choice("+ Создать область",GREEN,()->{id="";go(1);}));
            cells.add(choice("Выделить границы",WHITE,()->go(2)));
            for(var name:frame.names()){
                int dot=name.indexOf('.'),split=name.lastIndexOf(':');if(dot<1||split<=dot+1)continue;
                int index=Arrays.asList(KEYS).indexOf(name.substring(0,dot).toLowerCase(Locale.ROOT));if(index<0)continue;
                String code=name.substring(dot+1,split),title=NAMES[index]+" · "+code;
                if(!title.toLowerCase(Locale.ROOT).contains(filter.trim().toLowerCase(Locale.ROOT)))continue;
                cells.add(choice(title,title+" · открыть действия",name.endsWith(":1")?GOLD:WHITE,()->{kind=index;id=code;go(4);}));
            }
            cols=wide>=410?2:1;
        }else if(page==1){
            info("1   Выбери назначение области",GREEN);
            for(int i=0;i<KEYS.length;i++){
                int k=i;cells.add(choice(NAMES[i],HELP[i],i==kind?GREEN:WHITE,()->{kind=k;go(2);}));
            }
        }else if(page==2){
            info(HELP[kind],GOLD);
            info("A   "+point(first())+"    B   "+point(second()),WHITE);
            info(both()?"Размер   "+size(first(),second()):"Встань в углу и нажми соответствующую точку.",DIM);
            cells.add(choice("A · мои ноги",WHITE,()->issue("pos1",true)));
            cells.add(choice("B · мои ноги",WHITE,()->issue("pos2",true)));
            cells.add(choice(frame.wand()?"Выключить жезл":"Включить жезл","Стержень ифрита · ЛКМ A, ПКМ B",WHITE,()->issue("wand",false)));
            cells.add(choice("Выйти к блокам",DIM,this::onClose));
            cells.add(choice("Сдвиг и размер",WHITE,both()?()->go(3):null));
            cells.add(choice("Далее · проверка",GREEN,both()&&validName(id)?()->go(4):null));
        }else if(page==3){
            tabs(new String[]{"Сдвиг","Расширение","Шаг "+step},expand?1:0,i->{
                if(i==2)step=step==1?4:step==4?16:1;else expand=i==1;
            });
            info("Выделение   "+(both()?size(first(),second()):"сначала нужны A и B"),DIM);
            String[] dirs={"east","west","up","down","south","north"};
            String[] titles={"Восток +X","Запад −X","Вверх +Y","Вниз −Y","Юг +Z","Север −Z"};
            for(int i=0;i<6;i++){
                int a=i/2,delta=(i%2==0?1:-1)*step;
                String cmd=expand?"expand "+dirs[i]+" "+step:"shift "+(a==0?delta:0)+" "+(a==1?delta:0)+" "+(a==2?delta:0);
                cells.add(choice(titles[i],WHITE,both()?()->issue(cmd,true):null));
            }
            cells.add(choice("К границам",GREEN,()->go(2)));
        }else{
            boolean gate=kind==0;
            info(HELP[kind],GOLD);
            if(exists()){
                info(gate?(enabled()?"Ворота закрыты":"Ворота открыты"):(enabled()?"Область включена":"Область выключена"),GREEN);
                if(kind<2){
                    int other=1-kind;
                    String linked=KEYS[other].toUpperCase(Locale.ROOT)+"."+id;
                    boolean paired=frame.names().contains(linked+":0")||frame.names().contains(linked+":1");
                    info(paired?"Вход и ворота связаны · при входе ворота закроются":"Нет пары · свяжи объекты одним именем.",paired?DIM:GOLD);
                    cells.add(choice((paired?"К объекту · ":"Связать · ")+NAMES[other],WHITE,()->{kind=other;go(paired?4:2);}));
                }
                cells.add(choice("Показать в мире",GREEN,()->areaAction("show")));
                String label=gate?(enabled()?"Открыть ворота":"Закрыть ворота"):(enabled()?"Выключить":"Включить");
                cells.add(choice(label,WHITE,()->ask(label+" · "+id+"?",()->areaAction(toggleVerb(gate,enabled())))));
                cells.add(choice("Новая область",WHITE,()->{id="";go(1);}));
                cells.add(choice("Удалить",gate&&enabled()?"Сначала открой ворота":"Удалить "+id,RED,
                    gate&&enabled()?null:()->ask("Удалить "+NAMES[kind]+" · "+id+" из этого мира?",()->areaAction("remove"))));
            }else{
                info("A   "+point(first())+"    B   "+point(second()),WHITE);
                info(!validName(id)?"Введи имя латиницей.":!both()?"Сначала задай обе точки.":"Размер   "+size(first(),second()),DIM);
                cells.add(choice("Изменить границы",WHITE,()->go(2)));
                cells.add(choice("Создать",GREEN,both()&&validName(id)?()->ask("Создать "+NAMES[kind]+" · "+id+"   "+size(first(),second())+"?",()->areaAction("set")):null));
            }
            cells.add(choice("Все объекты",DIM,()->go(0)));
        }
        grid(cells,cols);
    }
}
