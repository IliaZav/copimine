package me.copimine.client.admin;

import java.util.*;
import me.copimine.fabric.admin.AdminHubWire;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class AdminHubScreen extends WorkshopScreen {
    static final String[] TITLES={"Обзор","Игроки","Мир","Разлом","Варка","Модерация","Модули","Сервер"};
    static final Item[] ICONS={Items.COMPASS,Items.PLAYER_HEAD,Items.GRASS_BLOCK,Items.END_CRYSTAL,
        Items.CAULDRON,Items.SHIELD,Items.COMMAND_BLOCK,Items.BLAZE_ROD};
    private AdminHubWire.SyncFrame data;
    private int tab,group,ticks;
    private String selected="",appealCode="",query="",value="",reason="",nonce="",dimension="";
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
    private void open(int id){tab=Math.clamp(id,0,7);group=0;selected="";appealCode="";value=reason="";reset();}
    private void section(int id){group=id;appealCode="";value="";reset();}
    @Override protected void navigate(int delta){for(int i=0;i<8;i++)if(ORDER[i]==tab){open(ORDER[Math.floorMod(i+delta,8)]);return;}}
    private static final int[] ORDER={0,1,7,2,5,3,4,6};
    @Override protected void menu(){for(int i=0;i<8;i++){int id=ORDER[i];nav(i,8,ICONS[id],TITLES[id],tab==id,()->open(id));}}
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
            case 7->"Сервер работает "+data.uptimeSec()/3600+" ч "+data.uptimeSec()/60%60+" мин    ·    "+data.onlineCount()+" онлайн";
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
        if(tab==7&&group==1)field("Радиус границы · 1000–100000",value,8,s->value=s);
        if(tab==5&&group==0)field("Ник или UUID для снятия бана",value,40,s->value=s);
        if(tab==5&&group==1)field("Объявление для всех игроков",value,150,s->value=s);
        if(tab==5&&group==2&&!appealCode.isEmpty())field("Комментарий к решению по обращению",reason,140,s->reason=s);
        if(tab==7&&group==0)field("Поиск по списку или ник для добавления",value,16,s->value=s);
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
    private boolean match(String s){return s.toLowerCase(Locale.ROOT).contains(value.strip().toLowerCase(Locale.ROOT));}
    private void metric(int col,String title,String val,double fraction,int color){
        int stride=(wide+4)/3,a=x+stride*col;
        area(a,caret,stride-4,33,RAIL);
        text(title,a+5,caret+4,stride-13,DIM);text(val,a+5,caret+17,stride-13,color);
        area(a,caret+31,stride-4,2,LINE);
        area(a,caret+31,Math.max(1,(int)((stride-4)*Math.max(0,Math.min(1,fraction)))),2,color);
    }
    private String state(String label,boolean on){return label+" · "+(on?"вкл":"выкл");}
    @Override protected void content(){
        cells.clear();int cols=wide>=430?3:2;
        switch(tab){
            case 0->{
                metric(0,"Игроки",data.onlineCount()+" / "+data.maxPlayers(),data.onlineCount()/(double)Math.max(1,data.maxPlayers()),GREEN);
                metric(1,"Сервер",String.format(Locale.ROOT,"%.1f TPS",data.tps()),data.tps()/20.,data.tps()<18?RED:GREEN);
                double ram=data.heapUsedMb()/(double)Math.max(1,data.heapMaxMb());
                metric(2,"Память",Math.round(ram*100)+" %",ram,ram>.85?RED:GOLD);caret+=38;
                info(String.format(Locale.ROOT,"%.1f мс/тик   ·   %d / %d МБ   ·   %d ч %d мин",data.mspt(),data.heapUsedMb(),data.heapMaxMb(),data.uptimeSec()/3600,data.uptimeSec()/60%60),DIM);
                info("Разлом · "+phase(),GOLD);
                item("Игроки",GREEN,()->open(1));item("Доступ",GREEN,()->open(7));item("Правила мира",GREEN,()->{open(2);section(1);});
                item("Модерация",WHITE,()->open(5));item("Управление боем",WHITE,()->open(3));item("Открыть данж",WHITE,()->command("cmdungeon editor"));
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
                    info("Доступ и обслуживание находятся в разделе «Сервер».",DIM);
                    item("Белый список",GREEN,()->open(7));item("Граница мира",WHITE,()->{open(7);section(1);});
                    item("Обслуживание",WHITE,()->{open(7);section(2);});
                }
            }
            case 3->{
                tabs(new String[]{"Событие","Репетиции","Босс","Музыка"},group,this::section);
                if(group==0){
                    if("RECOVERY_REQUIRED".equals(data.eventPhase())){
                        info("Сбой · открой сводку и проверь арену.",GOLD);
                        info("Освободи проёмы перед восстановлением.",WHITE);
                    }else info("Сначала проверь ядро и допуск группы.",DIM);
                    item("Данж и ядро",GREEN,()->command("cmdungeon editor"));ev("Сводка","status",false);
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
                tabs(new String[]{"Блокировки","Чат","Обращения"},group,this::section);
                if(group==0){
                    cols=1;
                    String id=value.strip();
                    if(!id.isEmpty())item("Снять бан · "+id,GOLD,()->ask("Снять бан · "+id+"?",()->send("pardon",id,"","")));
                    for(var row:data.bans()){
                        var r=row.split("[|]",3);if(r.length<3||!match(r[0])&&!match(r[1]))continue;
                        cells.add(choice(r[0]+"   ·   "+r[2],"Снять блокировку "+r[0],WHITE,()->ask("Снять бан · "+r[0]+"? "+r[2],()->send("pardon",r[1],"",""))));
                    }
                    if(data.bans().isEmpty())info("Список блокировок пуст.",DIM);
                    else if(data.bannedCount()>data.bans().size())info("Первые 128 · для остальных введи точный ник или UUID",GOLD);
                    item("Карточки игроков",GREEN,()->open(1));
                }else if(group==1){
                    info(data.globalChatMuted()?"Общий чат отключён":"Общий чат открыт",GREEN);
                    action(data.globalChatMuted()?"Включить чат":"Выключить чат","chat_mute_toggle","",true);action("Очистить чат","chat_clear","",true);
                    action("Объявление","broadcast",value,true);action("На весь экран","title_all",value,true);
                }else{
                    AdminHubWire.AppealRow picked=null;
                    for(var a:data.appeals())if(a.code().equals(appealCode)){picked=a;break;}
                    if(picked!=null){
                        cols=2;
                        var ap=picked;
                        info("Обращение "+ap.code()+"   ·   "+ap.player(),GREEN);
                        info("Причина: "+ap.rule()+"   ·   "+ap.created(),DIM);
                        item("Одобрить и разбанить",GREEN,()->ask("Одобрить "+ap.code()+" и снять бан с "+ap.player()+"?",()->{send("ac_approve",ap.code(),reason,"");appealCode="";reason="";reset();}));
                        item("Отклонить",RED,()->ask("Отклонить обращение "+ap.code()+" ("+ap.player()+")?",()->{send("ac_reject",ap.code(),reason,"");appealCode="";reason="";reset();}));
                        item("К списку обращений",WHITE,()->{appealCode="";reason="";reset();});
                    }else{
                        cols=1;if(data.appeals().isEmpty())info("Новых обращений нет.",DIM);
                        for(var a:data.appeals())item(a.code()+" · "+a.player()+" · "+a.rule(),WHITE,()->{appealCode=a.code();reason="";reset();});
                    }
                }
            }
            case 6->{
                tabs(new String[]{"Инструменты","Журнал"},group,this::section);
                if(group==1){cols=1;for(String line:data.recentFeed())item(line,WHITE,()->showToast(true,line));if(cells.isEmpty())info("Журнал пока пуст.",DIM);}
                else{
                    String[] ops={"list","whitelist reload","spark tps","spark health","spark profiler start","spark profiler stop","grim alerts","cmelection status","cmeco status","cmshop","cmmap list","cmadmin blocks","bluemap","lp editor","lp sync","cmnarcotics reload"};
                    String[] names={"Онлайн","Обновить whitelist","TPS","Состояние","Spark старт","Spark стоп","Оповещения AC","Выборы","Экономика","Магазин","Карты","Блоки","Карта мира","Права","Синхр. прав","Перечитать варку"};
                    for(int i=0;i<ops.length;i++)action(names[i],"server_cmd",ops[i],i>=13);
                }
            }
            case 7->{
                tabs(new String[]{"Доступ","Граница","Обслуживание"},group,this::section);
                if(group==0){
                    cols=wide>=390?2:1;
                    info((data.whitelist()?"Только по списку":"Свободный вход")+"   ·   "+data.allowed().size()+(data.allowed().size()==128?"+":"" )+" записей",GREEN);
                    action(data.whitelist()?"Открыть вход":"Вход по списку","whitelist_toggle","",true);
                    String name=value.strip();
                    cells.add(choice("+ Добавить ник","Введи полный ник в поле сверху",GREEN,name.matches("[a-zA-Z0-9_]{1,16}")?()->ask("Добавить "+name+" в белый список?",()->send("allow_add","",name,"")):null));
                    for(var row:data.allowed()){
                        var r=row.split("[|]",2);if(r.length!=2||!match(r[0]))continue;
                        cells.add(choice(r[0]+"   ·   убрать","Закрыть доступ по списку для "+r[0],WHITE,()->ask("Убрать "+r[0]+" из белого списка?",()->send("allow_remove","",r[0],r[1]))));
                    }
                }else if(group==1){
                    info("Текущий радиус   "+data.borderRadius()+" блоков",GREEN);
                    info("Новое значение   1 000 – 100 000",DIM);
                    action("Задать радиус","border_set",value,true);
                    action(data.endOpen()?"Закрыть Энд":"Открыть Энд","end_toggle","",false);
                    action(data.netherOpen()?"Закрыть Незер":"Открыть Незер","nether_toggle","",false);
                }else{
                    info("Очистка затрагивает все миры сервера.",GOLD);
                    action("Сохранить мир","save_all","",true);
                    action("Очистить дроп","purge_drops","",true);action("Убрать монстров","purge_hostiles","",true);
                    item("Модули",WHITE,()->open(6));item("Журнал",WHITE,()->{open(6);section(1);});
                    item("Общий чат",WHITE,()->{open(5);section(1);});
                }
            }
        }
        grid(cells,cols);
    }
    private void presets(String code,String keys,String labels,boolean confirm){
        String[] parts=keys.split(" "),names=labels.split("[|]");
        for(int i=0;i<parts.length;i++)action(names[i],code,(code.equals("ev_cmd")?"music ":"")+parts[i],confirm);
    }
}