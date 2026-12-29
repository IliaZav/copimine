package me.copimine.client.admin;

import java.util.*;
import me.copimine.fabric.admin.AdminHubWire;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class AdminHubScreen extends WorkshopScreen {
    static final String[] TITLES={"Обзор","Игроки","Мир","Разлом","Варка","Модерация","Модули","Данж"};
    static final Item[] ICONS={Items.COMPASS,Items.PLAYER_HEAD,Items.GRASS_BLOCK,Items.END_CRYSTAL,
        Items.CAULDRON,Items.SHIELD,Items.COMMAND_BLOCK,Items.BLAZE_ROD};
    private AdminHubWire.SyncFrame data;
    private int tab,group,ticks;
    private String selected="",query="",value="",reason="",size="10",nonce="",dimension="";
    private long expires;
    private final List<Choice> cells=new ArrayList<>();
    public AdminHubScreen(AdminHubWire.SyncFrame frame){
        super("Управление CopiMine");data=frame;tab=Math.clamp(frame.openTab(),0,7);
    }
    public void applySync(AdminHubWire.SyncFrame next){
        data=next;
        if(next.openTab()>=0){open(next.openTab());return;}
        if(!selected.isEmpty()&&player()==null){selected="";reason="";group=0;reset();showToast(false,"Игрок вышел. Действие отменено.");}
    }
    @Override public void tick(){
        super.tick();if(++ticks%20==0)AdminHubClient.requestRefresh(tab);
    }
    private void open(int id){tab=Math.clamp(id,0,7);group=0;selected="";value=reason="";reset();}
    private void section(int id){group=id;value="";reset();}
    @Override protected void navigate(int delta){open(Math.floorMod(tab+delta,8));}
    @Override protected void menu(){for(int i=0;i<8;i++){int id=i;nav(i,8,ICONS[i],TITLES[i],tab==i,()->open(id));}}
    private AdminHubWire.PlayerRow player(){
        for(var p:data.players())if(p.uuid().equals(selected))return p;return null;
    }
    @Override protected String heading(){return player()==null?TITLES[tab]:"Игроки   /   "+player().name();}
    @Override protected String caption(){
        return switch(tab){
            case 1->player()==null?"Выбери игрока в сети · "+data.onlineCount()+" онлайн":"Действие применяется только к выбранному профилю";
            case 2->"Настройки мира действуют для всего сервера";
            case 3->phase()+"   ·   "+(data.bossMaxHp()>0?"Босс "+(int)data.bossHp()+" / "+(int)data.bossMaxHp():"Волна "+data.eventWave());
            case 4->"Собрано установок · "+data.activeStills();
            case 5->"Баны "+data.bannedCount()+"    Заявки "+data.appeals().size();
            case 6->"Серверные инструменты и журнал действий";
            case 7->"Галерея  →  Крипта  →  Ядро  →  Печати";
            default->"Игроки "+data.onlineCount()+" / "+data.maxPlayers()+"    Администраторы "+data.adminCount();
        };
    }
    private String phase(){return switch(data.eventPhase()){
        case "RECOVERY_REQUIRED"->"Пауза · нужно восстановление";
        case "COLLECTING"->"Сбор осколков";
        case "READY_FOR_PLAYERS"->"Ожидание на печатях";
        case "BOSS_ACTIVE"->"Бой с боссом";
        case "IDLE","UNCONFIGURED"->"Ожидание запуска";
        default->data.eventPhase().replace("INTERMISSION_","Печати · ").replace("WAVE_","Волна ").replace('_',' ');};}
    @Override protected void controls(){
        if(tab==0)field("Объявление для всех игроков",value,150,s->value=s);
        if(tab==1&&selected.isEmpty())field("Поиск по нику",query,32,s->query=s);
        if(tab==1&&!selected.isEmpty()&&(group==0||group==2))
            field(group==0?"Текст личного сообщения":"Причина предупреждения или санкции",reason,140,s->reason=s);
        if(tab==2&&group==2)field("Радиус границы · 1000–100000",value,8,s->value=s);
        if(tab==5)field("Ник или UUID для снятия бана",value,40,s->value=s);
        if(tab==7)field("Расчётное число участников · 1–64",size,2,s->size=s);
    }
    private void send(String code,String target,String a,String b){AdminHubClient.sendAction(code,target,a,b);}
    public void offerDimension(AdminHubWire.ConfirmDimension notice){
        nonce=notice.nonce();dimension=notice.action();expires=System.nanoTime()+10_000_000_000L;
        ask(notice.summary().split("Нажмите")[0],()->{
            if(System.nanoTime()<expires)send(dimension,"","",nonce);else showToast(false,"Подтверждение устарело.");
            nonce="";});
    }
    private void item(String label,int color,Runnable fn){cells.add(choice(label,color,fn));}
    private void action(String label,String code,String arg,boolean confirm){
        item(label,confirm?GOLD:WHITE,()->{
            Runnable run=()->send(code,"",arg,"");
            if(confirm)ask(label+"? "+arg,run);else run.run();
        });
    }
    private void ev(String label,String cmd,boolean confirm){action(label,"ev_cmd",cmd,confirm);}
    private void target(String label,String code,String a,String b,boolean dangerous){
        var p=player();String ref=p.name()+"#"+p.uuid();
        boolean required=Set.of("pm","warn","kick","ban","tempban").contains(code);
        item(label,dangerous?RED:WHITE,()->{
            if(required&&a.isBlank()){showToast(false,code.equals("pm")?"Введи сообщение сверху.":"Укажи причину сверху.");return;}
            Runnable run=()->send(code,ref,a,b);
            if(dangerous)ask(label+" · "+p.name()+"? "+(required?a:""),run);else run.run();
        });
    }
    private void me(String label,String code){target(label,code,"","",false);}
    private void players(){
        var p=player();
        if(p==null){
            for(var row:data.players()){
                if(!row.name().toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT)))continue;
                var state=!row.authOk()?"вход":row.frozen()?"заморожен":row.muted()?"мут":row.supreme()?"владелец":row.op()?"админ":row.ping()+" мс";
                cells.add(choice(row.name()+"   ·   "+state,row.name()+"   "+(int)row.hp()+" HP   "+row.dim(),row.authOk()?WHITE:DIM,()->{
                    selected=row.uuid();reason="";section(0);
                }));
            }
            if(cells.isEmpty())info("Нет игроков по этому запросу.",DIM);
            grid(cells,wide>390?2:1);return;
        }
        tabs(new String[]{"Помощь","Режимы","Санкции","К списку"},group,i->{if(i==3)open(1);else{reason="";section(i);}});
        info((int)p.hp()+"/"+(int)p.maxHp()+" HP   ·   еда "+p.food()+"   ·   "+p.ping()+" мс   ·   "+mode(p.mode()),GREEN);
        info(p.dim().replace("minecraft:","")+"   "+p.x()+"  "+p.y()+"  "+p.z()+"    AC "+p.acVl(),DIM);
        if(!p.authOk()){info("Дождись подтверждения входа.",GOLD);return;}
        if(group==0){
            target("Сообщение","pm",reason,"",false);me("Сводка","player_report");
            me("К игроку","tp_to");target("Позвать к себе","tp_here","","",true);
            me("Лечить","heal");me("Накормить","feed");me("Потушить","extinguish");
            target("Убрать эффекты","clear_effects","","",true);
            me("Инвентарь","open_inv");me("Эндер-сундук","open_ec");
            me("Этап данжа","route_player");me("Дать подсказку","route_hint");
        }else if(group==1){
            for(String s:new String[]{"survival","creative","adventure","spectator"})target(mode(s),"gamemode",s,"",true);
            target("Полёт вкл/выкл","fly","","",true);
            target(p.vanished()?"Сделать видимым":"Скрыть игрока","vanish","","",true);
            target("Наблюдать за ним","spectate","","",true);
            action("Вернуться назад","return_visit","",false);
        }else{
            target(p.frozen()?"Разморозить":"Заморозить","freeze","","",true);
            target(p.muted()?"Снять мут":"Ограничить чат","mute",reason,"",true);
            target("Предупредить","warn",reason,"",true);target("Кик","kick",reason,"",true);
            for(String days:new String[]{"1","7","30"})target("Бан · "+days+" дн.","tempban",reason,days,true);
            target("Бан навсегда","ban",reason,"",true);target("Сбросить AC","ac_reset","","",true);
        }
        grid(cells,wide>=395?3:2);
    }
    private static String mode(String key){return switch(key.toLowerCase(Locale.ROOT)){
        case "survival"->"Выживание";case "adventure"->"Приключение";case "creative"->"Творчество";case "spectator"->"Зритель";default->key;};}
    private String state(String label,boolean on){return label+" · "+(on?"вкл":"выкл");}
    @Override protected void content(){
        cells.clear();int cols=wide>=430?3:2;
        switch(tab){
            case 0->{
                info(String.format(Locale.ROOT,"%.1f TPS    %.1f мс/тик    %d / %d МБ",data.tps(),data.mspt(),data.heapUsedMb(),data.heapMaxMb()),GREEN);
                info("Разлом · "+phase(),GOLD);
                item("Игроки",GREEN,()->open(1));item("Маршрут данжа",GREEN,()->open(7));item("Управление боем",GREEN,()->open(3));
                action("Объявление","broadcast",value,true);action("На весь экран","title_all",value,true);
                action("После слежки · назад","return_visit","",false);action("Сохранить мир","save_all","",true);item("Журнал",WHITE,()->{open(6);section(1);});
            }
            case 1->{players();return;}
            case 2->{
                tabs(new String[]{"Время и погода","Правила","Сервер"},group,this::section);
                if(group==0){
                    presets("time_set","day noon sunset night","Утро|Полдень|Закат|Ночь",false);
                    presets("weather_set","clear rain thunder","Ясно|Дождь|Гроза",false);
                    presets("difficulty","peaceful easy normal hard","Мирная|Лёгкая|Обычная|Сложная",true);
                }else if(group==1){
                    String[] keys={"pvp","keep_inv","mob_grief","mob_spawn","daylight","weather"};
                    String[] labels={"PvP","Вещи при смерти","Урон блокам","Спавн мобов","Смена дня","Смена погоды"};
                    boolean[] flags={data.pvp(),data.keepInv(),data.mobGrief(),data.mobSpawn(),data.advanceTime(),data.advanceWeather()};
                    for(int i=0;i<keys.length;i++)action(state(labels[i],flags[i]),"gamerule_toggle",keys[i],true);
                    action(data.endOpen()?"Закрыть Энд":"Открыть Энд","end_toggle","",false);
                    action(data.netherOpen()?"Закрыть Незер":"Открыть Незер","nether_toggle","",false);
                }else{
                    info("Радиус сейчас · "+data.borderRadius()+" блоков",DIM);
                    action("Задать радиус","border_set",value,true);action(state("Белый список",data.whitelist()),"whitelist_toggle","",true);
                    action("Очистить дроп","purge_drops","",true);action("Убрать монстров","purge_hostiles","",true);
                }
            }
            case 3->{
                tabs(new String[]{"Событие","Репетиции","Босс","Музыка"},group,this::section);
                if(group==0){
                    if("RECOVERY_REQUIRED".equals(data.eventPhase())){
                        info("Сбой · открой сводку и проверь арену.",GOLD);
                        info("Освободи проёмы перед восстановлением.",WHITE);
                    }else info("Сначала проверь ядро и допуск группы.",DIM);
                    item("Данж и ядро",GREEN,()->open(7));ev("Сводка","status",false);
                    ev("Продолжить","resume",true);item("Остановить",RED,()->ask("Завершить попытку и вернуть блоки арены?",()->send("ev_cmd","","stop","")));ev("Принудит. старт","start",true);
                    action("На арену","ev_tp_arena","",false);
                }else if(group==1){
                    info("Без наград и открытия Энда.",GOLD);
                    for(int i=1;i<=7;i++)ev("Волна "+i,"wave "+i,true);
                    for(int i=1;i<=4;i++)ev("Фаза "+i,"phase "+i,true);
                }else if(group==2){
                    ev("Сцена III","cinematic 3",true);ev("Сцена IV","cinematic 4",true);
                    ev("Крест","special cross",true);ev("Схлопывание","special implosion",true);
                    ev("Урон 150","damage 150",true);ev("Убрать босса","despawn",true);ev("Убрать мобов","clearmobs",true);
                }else presets("ev_cmd","boss_awakening boss_rift boss_overload boss_last_seal victory stop","Пробуждение|Разлом|Перегрузка|Печать|Победа|Выключить",false);
            }
            case 4->{
                info("Железный слиток + Shift + ПКМ по котлу или люку.",DIM);
                action("Статус цехов","brew_cmd","status",false);action("Ближайший цех","brew_tp_nearest","",false);
                action("Получить набор","brew_kit","",true);action("Охладить все","brew_cmd","cool",true);action("Смыть налёт","brew_cmd","wash",true);
                String[] types={"Основа","Медь","Корпус","Цех"};
                for(int i=0;i<4;i++)action("Чертёж · "+types[i],"brew_cmd","blueprint "+i,false);
            }
            case 5->{
                cells.add(choice("Разбанить",GOLD,()->{
                    var id=value.strip();if(id.isEmpty()){showToast(false,"Нужен ник или UUID.");return;}
                    ask("Снять бан · "+id+"?",()->send("pardon",id,"",""));
                }));
                action(data.globalChatMuted()?"Включить чат":"Выключить чат","chat_mute_toggle","",true);action("Очистить чат","chat_clear","",true);
                item("Карточки игроков",WHITE,()->open(1));
                for(var a:data.appeals())item(a.player()+" · "+a.rule(),DIM,()->showToast(true,a.code()+" · "+a.player()+" · "+a.created()+" · "+a.rule()));
            }
            case 6->{
                tabs(new String[]{"Инструменты","Журнал"},group,this::section);
                if(group==1){cols=1;for(String line:data.recentFeed())item(line,WHITE,()->showToast(true,line));if(cells.isEmpty())info("Журнал пока пуст.",DIM);}
                else{
                    String[] ops={"list","spark tps","spark health","grim alerts","cmelection status","cmeco status","cmshop","cmmap list","cmadmin blocks","bluemap","lp editor","lp sync","cmnarcotics reload"};
                    String[] names={"Онлайн","TPS","Состояние","Оповещения","Выборы","Экономика","Магазин","Карты","Блоки","Карта мира","Права","Синхр. прав","Перечитать варку"};
                    for(int i=0;i<ops.length;i++)action(names[i],"server_cmd",ops[i],i>=10);
                }
            }
            case 7->{
                info("1   Настрой залы и отметь границы.",WHITE);
                info("2   Наведи прицел на пол возле печатей.",WHITE);
                info("3   Задай число участников и поставь ядро.",WHITE);
                item("Редактор данжа",GREEN,()->command("cmdungeon editor"));
                item("Мой маршрут",GREEN,()->{onClose();command("cmroute");});
                item("Поставить ядро",GOLD,()->{
                    if(!size.matches("[1-9]|[1-5][0-9]|6[0-4]")){showToast(false,"Нужно число от 1 до 64.");return;}
                    String count=size;ask("Установить ядро под прицелом? Расчёт на "+count+" чел.",()->send("ev_cmd","","core set "+count,""));
                });
                ev("Проверить ядро","core status",false);item("Волны и босс",WHITE,()->open(3));
                item("Удалить ядро",RED,()->ask("Остановить попытку и удалить ядро? Личные взносы этой попытки сбросятся.",()->send("ev_cmd","","core delete","")));
            }
        }
        grid(cells,cols);
    }
    private void presets(String code,String keys,String labels,boolean confirm){
        String[] parts=keys.split(" "),names=labels.split("[|]");
        for(int i=0;i<parts.length;i++)action(names[i],code,(code.equals("ev_cmd")?"music ":"")+parts[i],confirm);
    }
}
