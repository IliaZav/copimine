package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.Set;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.ServiceUi;
import me.copimine.fabric.admin.OperatorStatus;
import me.copimine.fabric.platform.PlatformBlocks;
import me.copimine.client.OperatorRoster.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;

/** Server-authorized operator panel. It never edits game state locally. */
public final class AdminScreen extends Screen {
    private static final int WIDTH=318, HEIGHT=230, COLUMN=99, FIRST_ROW=79, ROW_STEP=22;
    private static final int RIM=0xff12130f, BACK=0xff1d201b, WOOD=0xff302a21, STONE=0xff272921,
        SEAM=0xff3d3f32, INK=0xfff2e7d4, MUTED=0xffbebaa8, BRONZE=0xffdbb983,
        ALERT=0xfff0b5a0, SAFE=0xffb7cfad, COLD=0xffaaa897;
    private static final String[] TABS={"Сервер","Игроки","Разлом","Сервисы","Сцены","Меню"};
    private static final String[] SCENES={"Чьи-то шаги","Дом без дверей","Взгляд из тьмы","Сердце бездны","Крипер Купидон",
        "Беглая монета","Акула на суше","След двойника","Метеор","Вальс огней","Подкоп","Ледяная спираль",
        "Стая в темноте","Ложный портал","Козий экспресс"};
    private static final String[] TIPS={
        "Результаты диагностики и запросов приходят в чат.",
        "Найдите и выберите игрока. Офлайн-игроки не показаны.",
        "Волны и стадии Стража запускаются отдельно от ивента.",
        "Модули используют свои команды. Отчёты в чате.",
        "Сцена видна выбранному игроку; это не запуск ивента.",
        "Все разделы панели управления."
    };
    private static final Set<String> CONFIRM=Set.of("cmrift start","cmrift stop","cmrift resume","cmrift cleanup","cmworld safecheck","save-all");
    private enum Tone { NORMAL, ACTIVE, CAUTION }
    private static final String GIVE_BLOCK="cmblocks supply ";
    private static final Pattern COORDINATES=Pattern.compile("(-?[0-9]{1,8}) +(-?[0-9]{1,4}) +(-?[0-9]{1,8})");
    private record Pending(String label,Entry target,String command){}
    private record Gate(Button button,BooleanSupplier enabled){}
    private final Protocol.AdminFrame frame;
    private OperatorStatus operatorStatus;
    private final List<Gate> gates=new ArrayList<>();
    private final List<Button> rosterButtons=new ArrayList<>();
    private List<Entry> online=List.of(), matches=List.of();
    private Button previousPlayers,nextPlayers;
    private Entry selected;
    private int x,y,tab,filterPage,scenePage,servicePage,playerPage,ticks;
    private String amount="",coordinates="",filter="",notice="";
    private boolean error;
    private Pending pending;

    public AdminScreen(Protocol.AdminFrame frame){
        super(Component.literal("Управление сервером"));
        this.frame=frame;
        this.tab=5;
    }

    private static final class AdminButton extends Button {
        private final Tone tone;

        AdminButton(int x,int y,int w,String title,Tone tone,Runnable run){
            super(x,y,w,19,Component.literal(title),b->run.run(),DEFAULT_NARRATION);
            this.tone=tone;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g){
            boolean focus=isHovered()||isFocused();
            int x=getX(),y=getY(),right=getRight(),bottom=getBottom();
            int border=!active?0xff444439:focus?0xffd0ae7a:tone==Tone.ACTIVE?0xffa58759:tone==Tone.CAUTION?0xff9b6955:0xff655744;
            int fill=!active?0xff24251f:focus?0xff463b2b:tone==Tone.ACTIVE?0xff42382a:tone==Tone.CAUTION?0xff3b2b25:WOOD;
            int ink=!active?0xff9d9989:tone==Tone.CAUTION?ALERT:INK;
            g.fill(x,y,right,bottom,border);
            g.fill(x+1,y+1,right-1,bottom-1,fill);
            if(active)g.fill(x+1,y+1,right-1,y+2,0xff484035);
            var font=Minecraft.getInstance().font;
            String title=getMessage().getString();
            if(font.width(title)>getWidth()-8)title=font.plainSubstrByWidth(title,getWidth()-15)+"…";
            g.text(font,title,x+(getWidth()-font.width(title))/2,y+5,ink);
        }
    }

    private Button button(int dx,int dy,int w,String title,Tone tone,boolean active,String tip,Runnable run){
        var b=new AdminButton(x+dx,y+dy,w,title,tone,run);
        b.active=active;
        if(!tip.isEmpty()) b.setTooltip(Tooltip.create(Component.literal(tip)));
        return addRenderableWidget(b);
    }

    private void page(int next){
        if(tab!=next)notice="";
        tab=next;
        pending=null;
        rebuildWidgets();
    }

    void acceptStatus(OperatorStatus value){operatorStatus=value;}

    private boolean rosterPage(){return tab==1||tab==4;}

    private List<Entry> players(){
        var connection=minecraft.getConnection();
        if(connection==null)return List.of();
        return connection.getOnlinePlayers().stream().map(p->p.getProfile())
            .filter(p->ServiceUi.nickname(p.name())).map(p->new Entry(p.id(),p.name())).toList();
    }

    private void updateRoster(){
        online=players();
        matches=OperatorRoster.matches(online,filter);
        filterPage=OperatorRoster.clampPage(matches,filterPage);
        if(selected!=null&&!OperatorRoster.stillOnline(matches,selected)){
            boolean left=!OperatorRoster.stillOnline(online,selected);
            selected=null;
            if(left)setNotice("Игрок вышел. Выберите получателя заново.",true);
        }
        var shown=OperatorRoster.page(matches,filterPage);
        for(int i=0;i<rosterButtons.size();i++){
            var choice=rosterButtons.get(i);
            boolean filled=i<shown.size();
            Entry entry=filled?shown.get(i):null;
            choice.setMessage(Component.literal(filled?entry.name():"—"));
            choice.active=filled;
            choice.setTooltip(filled?Tooltip.create(Component.literal("Выбрать "+entry.name())):null);
        }
        if(previousPlayers!=null)previousPlayers.active=filterPage>0;
        if(nextPlayers!=null)nextPlayers.active=(filterPage+1)*OperatorRoster.PAGE_SIZE<matches.size();
        refreshControls();
    }

    private void listen(Button widget,BooleanSupplier enabled){
        gates.add(new Gate(widget,enabled));
        widget.active=enabled.getAsBoolean();
    }

    private void refreshControls(){
        for(var gate:gates)gate.button().active=gate.enabled().getAsBoolean();
        if(editable!=null){editable.active=selected!=null;editable.setEditable(editable.active);}
    }

    @Override public void tick(){
        if(pending==null&&++ticks%10==0){
            if(rosterPage())updateRoster();
            else refreshControls();
        }
    }

    private void roster(){
        var search=addRenderableWidget(new EditBox(font,x+7,y+55,190,18,Component.literal("Поиск по нику")));
        search.setMaxLength(16);
        search.setValue(filter);
        search.setHint(Component.literal("Поиск по нику"));
        search.setTextColor(INK);
        search.setResponder(value->{filter=value;filterPage=0;notice="";updateRoster();});
        previousPlayers=button(208,54,23,"<",Tone.NORMAL,false,"Предыдущая страница игроков.",()->{filterPage--;updateRoster();});
        nextPlayers=button(287,54,23,">",Tone.NORMAL,false,"Следующая страница игроков.",()->{filterPage++;updateRoster();});
        for(int i=0;i<OperatorRoster.PAGE_SIZE;i++){
            int idx=i;
            rosterButtons.add(button(7+i*102,77,COLUMN,"—",Tone.NORMAL,false,"",()->{
                var visible=OperatorRoster.page(matches,filterPage);
                if(idx>=visible.size())return;
                selected=visible.get(idx);notice="";
                refreshControls();
            }));
        }
        updateRoster();
    }

    private boolean can(String command){
        var connection=minecraft.getConnection();
        if(connection==null)return true; // Disposable local visual fixtures can show the static screen.
        int space=command.indexOf(' ');
        String root=space<0?command:command.substring(0,space);
        if(minecraft.player==null)return false;
        var permissions=minecraft.player.permissions();
        if(!permissions.hasPermission(Permissions.COMMANDS_ADMIN))return false;
        return switch(root){
            case "gamemode","tp","weather","time","difficulty","experience"->permissions.hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case "kick"->permissions.hasPermission(Permissions.COMMANDS_MODERATOR);
            case "save-all"->permissions.hasPermission(Permissions.COMMANDS_ADMIN);
            default->true;
        };
    }

    private boolean validAmount(){return ServiceUi.amount(amount,1_000_000_000L);}

    private String validCoordinates(){
        var m=COORDINATES.matcher(coordinates.strip());
        if(!m.matches())return null;
        int xPos=Integer.parseInt(m.group(1)),yPos=Integer.parseInt(m.group(2)),zPos=Integer.parseInt(m.group(3));
        if(Math.abs(xPos)>29_999_984||Math.abs(zPos)>29_999_984||Math.abs(yPos)>2_048)return null;
        return xPos+" "+yPos+" "+zPos;
    }

    private void setNotice(String message,boolean error){this.notice=message;this.error=error;}

    private void adjust(boolean credit){
        if(!validAmount()||selected==null)return;
        request((credit?"Выдать ":"Списать ")+amount+" AR",selected,
            "cmeco admin "+(credit?"credit":"debit")+" "+selected.name()+" "+amount+" confirm");
    }

    private static boolean requiresConfirmation(String cmd){
        return cmd.startsWith("cmgroup ")||cmd.startsWith("cmeco admin freeze ")||cmd.startsWith("cmeco admin unfreeze ")
            ||cmd.startsWith("cmeco admin credit ")||cmd.startsWith("cmeco admin debit ")
            ||cmd.startsWith("gamemode ")||cmd.startsWith("weather ")||cmd.startsWith("time ")
            ||cmd.startsWith("tp ")||cmd.startsWith("cmadmin tp ")||cmd.startsWith("cmadmin clear ")||cmd.startsWith("kick ")
            ||cmd.startsWith("cmrift wave ")||cmd.startsWith("cmrift boss ")
            ||cmd.startsWith(GIVE_BLOCK)||cmd.startsWith("cmadmin scene ")||cmd.startsWith("cmeco admin reconcile")||CONFIRM.contains(cmd);
    }

    private void request(String label,Entry target,String command){
        if(requiresConfirmation(command)){
            pending=new Pending(label,target,command);
            rebuildWidgets();
        }else execute(label,command,target);
    }

    private void execute(String label,String command,Entry target){
        var c=minecraft.getConnection();
        String failure=c==null?"Соединение с сервером недоступно."
            :!can(command)?"Команда сейчас недоступна с вашими правами."
            :target!=null&&!OperatorRoster.stillOnline(players(),target)?"Игрок вышел. Выберите получателя заново.":null;
        if(failure==null&&command.startsWith(GIVE_BLOCK))
            failure=blockDeliveryFailure(command.substring(GIVE_BLOCK.length()));
        if(failure!=null){
            pending=null;
            setNotice(failure,true);
            rebuildWidgets();
            return;
        }
        c.sendCommand(command);
        if(!command.startsWith("cmadmin scene ")){
            pending=null;
            onClose();
        }else{
            setNotice("Команда отправлена. Ответ сервера в чате.",false);
            if(pending!=null){pending=null;rebuildWidgets();}
        }
    }

    private void action(int n,String label,String cmd){action(n,FIRST_ROW,label,cmd);}

    private void action(int n,int top,String label,String cmd){
        boolean targeted=cmd.contains("@player");
        boolean guarded=requiresConfirmation(cmd);
        var b=button(7+n%3*102,top+n/3*ROW_STEP,COLUMN,label,guarded?Tone.CAUTION:Tone.NORMAL,false,
            guarded?consequence(cmd):label,()->{
                Entry target=targeted?selected:null;
                if(targeted&&target==null)return;
                request(label,target,targeted?cmd.replace("@player",target.name()):cmd);
            });
        listen(b,()->can(cmd)&&(!targeted||selected!=null));
    }

    private void modes(int y,String[] modes,int current,java.util.function.IntConsumer switchTo){
        int w=(304-(modes.length-1)*3)/modes.length;
        for(int i=0;i<modes.length;i++){
            int next=i;
            button(7+(w+3)*i,y,w,modes[i],i==current?Tone.ACTIVE:Tone.NORMAL,true,"",()->switchTo.accept(next));
        }
    }

    @Override protected void init(){
        x=(width-WIDTH)/2;y=(height-HEIGHT)/2;
        gates.clear();rosterButtons.clear();previousPlayers=null;nextPlayers=null;editable=null;
        if(pending!=null){
            var action=pending;
            button(8,181,147,"Отмена",Tone.NORMAL,true,"Вернуться без отправки.",()->page(tab));
            button(163,181,147,"Подтвердить",Tone.CAUTION,true,"Отправить команду серверу.",
                ()->execute(action.label(),action.command(),action.target()));
            return;
        }
        for(int i=0;i<TABS.length;i++){
            int next=i;
            button(7+51*i,34,49,TABS[i],i==tab?Tone.ACTIVE:Tone.NORMAL,true,TIPS[i],()->page(next));
        }
        button(287,7,23,"×",Tone.NORMAL,true,"Закрыть панель.",this::onClose);
        if(rosterPage())roster();
        switch(tab){
            case 0->{
                action(0,"Нагрузка","cmadmin performance");action(1,"Диагностика","cmadmin check");action(2,"Кто онлайн","cmadmin players");
                action(3,"Рассвет","time set day");action(4,"Полночь","time set midnight");action(5,"Ясно","weather clear");
                action(6,"Дождь","weather rain");action(7,"Гроза","weather thunder");action(8,"Сохранить мир","save-all");
                action(9,"Белый список","whitelist list");action(10,"Сложность","difficulty");action(11,"Граница","cmworld border status");
            }
            case 1->playerActions();
            case 2->{
                for(int i=1;i<=7;i++)action(i-1,"Волна "+i,"cmrift wave "+i);
                action(7,"Состояние","cmrift status");action(8,"Редактор","cmrift editor");
                for(int i=1;i<=4;i++)action(8+i,"Страж "+i,"cmrift boss "+i);
                action(13,"Начать ивент","cmrift start");action(14,"Остановить","cmrift stop");
            }
            case 3->services();
            case 4->scenes();
            case 5->{
                section(0,"Игроки","Выбор игрока и действия с его инвентарём.",()->{playerPage=0;page(1);});
                section(1,"Экономика","Счёт и операции конкретного игрока.",()->{playerPage=3;page(1);});
                action(2,"Выборы","cmelection admin");
                action(3,"Алхимия","cmlab");
                section(4,"Разлом","Стадии Стража и волны.",()->page(2));
                section(5,"Мир и данжи","Миры, карта, очистка и эвакуация.",()->{servicePage=0;page(3);});
                action(6,"Журнал выборов","cmelection admin audit");
                section(7,"Банк и лавка","Сервисы экономики и сверка.",()->{servicePage=1;page(3);});
                section(8,"Другие службы","Блоки, артефакты и вещества.",()->{servicePage=2;page(3);});
                section(9,"Весь сервер","Время, погода и сохранение.",()->page(0));
                section(10,"Все игроки","Общие действия вне ивента.",()->{playerPage=4;page(1);});
                section(11,"Сцены","Выберите получателя и сцену.",()->page(4));
            }
            default->throw new IllegalStateException("Unknown admin tab: "+tab);
        }
    }

    private void section(int n,String label,String tip,Runnable callback){
        button(7+n%3*102,FIRST_ROW+n/3*ROW_STEP,COLUMN,label,Tone.NORMAL,true,tip,callback);
    }

    private void playerActions(){
        int top=140;
        modes(117,new String[]{"Игрок","Режим","Вещи","Банк","Все"},playerPage,n->{playerPage=n;page(tab);});
        switch(playerPage){
            case 4->{
                action(0,top,"Кто онлайн","cmadmin players");
                action(1,top,"Вылечить всех","cmgroup heal confirm");
                action(2,top,"Накормить всех","cmgroup feed confirm");
            }
            case 0->{
                action(0,top,"Вылечить","cmadmin heal @player");
                action(1,top,"Накормить","cmadmin feed @player");
                action(2,top,"Кикнуть","kick @player");
                action(3,top,"К игроку","tp @s @player");
                action(4,top,"Ко мне","tp @player @s");
                action(5,top,"Опыт","experience query @player levels");
                var field=field(185,196,coordinates,"Координаты: X Y Z");
                var move=button(211,184,COLUMN,"Телепорт XYZ",Tone.CAUTION,false,
                    "Целые X Y Z через пробел, в текущем измерении игрока.",()->{
                        String xyz=validCoordinates();
                        if(xyz!=null&&selected!=null)
                            request("Телепорт: "+xyz,selected,"cmadmin tp "+selected.name()+" "+xyz);
                    });
                listen(move,()->selected!=null&&validCoordinates()!=null&&can("cmadmin"));
                field.setResponder(v->{coordinates=v;refreshControls();});
            }
            case 1->{
                action(0,top,"Выживание","gamemode survival @player");
                action(1,top,"Творческий","gamemode creative @player");
                action(2,top,"Наблюдатель","gamemode spectator @player");
                action(3,top,"Приключение","gamemode adventure @player");
            }
            case 2->{
                action(0,top,"Сводка вещей","cmadmin inventory @player");
                action(1,top,"Очистить вещи","cmadmin clear @player");
            }
            case 3->{
                action(0,top,"Баланс AR","cmeco balance @player");
                action(1,top,"Заморозить","cmeco admin freeze @player");
                action(2,top,"Разморозить","cmeco admin unfreeze @player");
                var field=field(163,COLUMN,amount,"Сумма AR");
                field.setMaxLength(10);
                var credit=button(109,162,COLUMN,"Выдать AR",Tone.CAUTION,false,"От 1 до 1 000 000 000 AR.",()->adjust(true));
                var debit=button(211,162,COLUMN,"Списать AR",Tone.CAUTION,false,"От 1 до 1 000 000 000 AR.",()->adjust(false));
                listen(credit,()->selected!=null&&validAmount()&&can("cmeco admin credit"));
                listen(debit,()->selected!=null&&validAmount()&&can("cmeco admin debit"));
                field.setResponder(v->{amount=v;refreshControls();});
            }
        }
    }

    private EditBox field(int dy,int w,String value,String label){
        var field=addRenderableWidget(new EditBox(font,x+7,y+dy,w,18,Component.literal(label)));
        field.setMaxLength(33);
        field.setValue(value);
        field.setHint(Component.literal(label));
        field.setTextColor(INK);
        field.setTextColorUneditable(COLD);
        listenField(field,()->selected!=null);
        return field;
    }

    private void listenField(EditBox field,BooleanSupplier enabled){
        // Profile selection can change without rebuilding the focused search field.
        field.active=enabled.getAsBoolean();
        field.setEditable(field.active);
        editable=field;
    }
    private EditBox editable;

    private void services(){
        int top=103;
        modes(78,new String[]{"Мир","Экономика","Игровые службы"},Math.min(2,servicePage),n->{servicePage=n;page(tab);});
        switch(servicePage){
            case 0->{
                action(0,top,"Миры","cmworld gui");action(1,top,"Данжи","cmdungeon editor");action(2,top,"Эвакуация","cmworld safecheck");
                action(3,top,"Карта","cmmap status");action(4,top,"Уборка разлома","cmrift cleanup");action(5,top,"Продолжить","cmrift resume");
            }
            case 1->{
                action(0,top,"Банк","cmeco");action(1,top,"Лавка","cmshop");action(2,top,"Сверка AR","cmeco admin reconcile");
            }
            case 2->{
                action(0,top,"Заявки на выборы","cmelection admin applications");action(1,top,"Алхимия","cmlab");
                button(211,top,COLUMN,"Блоки",Tone.NORMAL,true,"Получить служебные блоки.",()->{servicePage=3;page(tab);});
                action(3,top,"Артефакты","cmartifacts list");action(4,top,"Вещества","cmnarcotics list");
                action(5,top,"Статус выборов","cmelection status");
            }
            case 3->{
                blockButton(0,top,"Терминал AR","bank_terminal");
                blockButton(1,top,"Трибуна","election_tribune");
                blockButton(2,top,"Прилавок","artifact_shop_counter");
                action(3,top,"Список блоков","cmblocks list");
                button(211,top+ROW_STEP,COLUMN,"Назад",Tone.NORMAL,true,"Вернуться к игровым службам.",()->{servicePage=2;page(tab);});
            }
        }
    }

    private String blockDeliveryFailure(String id){
        var item=PlatformBlocks.item(id);
        if(item==null)return "Блока нет в установленной версии CopiMine.";
        if(minecraft.player==null)return "Нужен подключённый игровой клиент.";
        var bag=minecraft.player.getInventory();
        if(bag.getFreeSlot()<0&&bag.getSlotWithRemainingSpace(new ItemStack(item))<0)
            return "Освободите место в инвентаре.";
        return null;
    }

    private void blockButton(int n,int dy,String label,String id){
        boolean available=PlatformBlocks.item(id)!=null;
        var b=button(7+102*n,dy,COLUMN,label,Tone.CAUTION,false,
            available?"Получить один блок в свой инвентарь.":"Недоступно в этой версии.",
            ()->{if(blockDeliveryFailure(id)==null)request("Получить: "+label,null,GIVE_BLOCK+id);});
        listen(b,()->can("cmblocks")&&blockDeliveryFailure(id)==null);
    }

    private void scenes(){
        int first=scenePage*6;
        for(int n=0;n<6&&first+n<SCENES.length;n++){
            int i=first+n;
            action(n,117,SCENES[i],"cmadmin scene @player "+(i+1));
        }
        button(7,164,92,"<  Сцены",Tone.NORMAL,scenePage>0,"",()->{scenePage--;page(tab);});
        button(219,164,92,"Сцены  >",Tone.NORMAL,scenePage<2,"",()->{scenePage++;page(tab);});
        action(0,188,"Остановить","cmadmin scene @player 0");
    }

    private void line(GuiGraphicsExtractor g,String text,int dx,int dy,int maxWidth,int tint){
        String visible=font.width(text)>maxWidth?font.plainSubstrByWidth(text,maxWidth-font.width("…"))+"…":text;
        g.text(font,visible,x+dx,y+dy,tint);
    }

    private String phase(){
        return switch(frame.phase()){
            case "UNCONFIGURED"->"не настроен"; case "IDLE"->"ожидание"; case "COLLECTING"->"сбор"; case "WAVE","RUNNING"->"бой";
            case "BOSS"->"Страж"; case "COMPLETE","COMPLETED"->"завершён"; default->frame.phase();
        };
    }

    private void backdrop(GuiGraphicsExtractor g){
        g.fill(x,y,x+WIDTH,y+HEIGHT,RIM);
        g.fill(x+2,y+2,x+WIDTH-2,y+HEIGHT-2,BACK);
        g.fill(x+3,y+3,x+WIDTH-3,y+30,WOOD);
        g.fill(x+7,y+29,x+WIDTH-7,y+30,SEAM);
        line(g,"Управление сервером",10,8,210,INK);
        line(g,pending==null?TABS[tab]:"Подтверждение",10,19,160,MUTED);
        String online="Онлайн при открытии: "+frame.online();
        int right=pending==null?281:310;
        line(g,online,right-Math.min(135,font.width(online)),13,135,BRONZE);
    }

    private void context(GuiGraphicsExtractor g){
        if(rosterPage()){
            var pageCount=(matches.size()+OperatorRoster.PAGE_SIZE-1)/OperatorRoster.PAGE_SIZE;
            String pageText=pageCount==0?"0 / 0":(filterPage+1)+" / "+pageCount;
            line(g,pageText,236,60,48,MUTED);
            g.fill(x+7,y+99,x+311,y+115,STONE);
            String current=selected==null?(matches.isEmpty()?"По этому запросу нет игроков":"Выберите игрока из списка"):selected.name()+"  /  онлайн";
            if(selected!=null&&minecraft.getConnection()!=null){
                var info=minecraft.getConnection().getPlayerInfo(selected.id());
                if(info!=null){
                    String mode=switch(info.getGameMode()){
                        case null->"режим уточняется";
                        case SURVIVAL->"выживание"; case CREATIVE->"творческий";
                        case SPECTATOR->"наблюдатель"; case ADVENTURE->"приключение";
                    };
                    current+="  /  "+mode+"  /  "+Math.max(0,info.getLatency())+" мс";
                }
            }
            if(tab==1&&playerPage==4){
                line(g,"Вся группа • выбор ника не влияет на действие",12,104,293,BRONZE);
                line(g,"Только вошедшие в игру, кроме наблюдателей",12,168,292,MUTED);
                line(g,"и участников Разлома. Эффекты сохранятся.",12,181,292,MUTED);
            }else line(g,current,12,104,293,selected==null?COLD:SAFE);
            if(tab==4)line(g,(scenePage+1)+" / 3",146,170,64,MUTED);
            return;
        }
        g.fill(x+7,y+56,x+311,y+75,STONE);
        if(tab==0){
            line(g,"Незер: "+(frame.nether()?"открыт":"закрыт"),12,62,91,frame.nether()?SAFE:COLD);
            line(g,"Энд: "+(frame.end()?"открыт":"закрыт"),107,62,83,frame.end()?SAFE:COLD);
            line(g,"Граница: "+frame.radius(),202,62,104,MUTED);
            if(operatorStatus!=null){
                line(g,"Занято памяти: "+operatorStatus.memoryMiB()+" МиБ",10,176,296,MUTED);
                line(g,"Состояние на момент открытия.",10,192,296,MUTED);
            }
        }else if(tab==2){
            line(g,"Разлом: "+phase(),12,62,191,INK);
            line(g,frame.wave()>0?"Волна "+frame.wave():"Вне волны",207,62,98,MUTED);
        }else{
            if(operatorStatus==null)line(g,"Статус модулей не передан. Подробности в диагностике.",12,62,294,COLD);
            else{
                line(g,"Банк: "+(operatorStatus.bankReady()?"работает":"недоступен"),12,62,106,operatorStatus.bankReady()?SAFE:COLD);
                line(g,"Карта: "+(operatorStatus.mapAvailable()?"есть":"нет"),125,62,97,operatorStatus.mapAvailable()?SAFE:COLD);
                line(g,"Блоков: "+operatorStatus.blockCount(),233,62,72,MUTED);
            }
        }
    }

    private void confirmation(GuiGraphicsExtractor g){
        g.fill(x+7,y+42,x+311,y+172,STONE);
        g.fill(x+7,y+42,x+9,y+172,0xff9b6955);
        line(g,"ИЗМЕНЕНИЕ НА СЕРВЕРЕ",16,54,277,ALERT);
        line(g,pending.label(),16,74,277,INK);
        line(g,pending.command().startsWith("cmgroup ")?"Все активные игроки вне события":pending.command().startsWith(GIVE_BLOCK)?"Получатель: вы":pending.target()==null
            ?"Область: сервер":"Игрок: "+pending.target().name(),16,94,277,MUTED);
        g.fill(x+15,y+113,x+303,y+132,BACK);
        line(g,"/"+pending.command(),20,119,276,BRONZE);
        line(g,consequence(pending.command()),16,144,277,COLD);
    }

    static String consequence(String cmd){
        if(cmd.startsWith("cmgroup heal "))return "Восстановит здоровье всем вне Разлома.";
        if(cmd.startsWith("cmgroup feed "))return "Накормит всех вне Разлома.";
        if(cmd.startsWith("cmadmin clear "))return "Удалит вещи игрока без возможности отмены.";
        if(cmd.startsWith("cmeco admin freeze "))return "Ограничит операции по счёту игрока.";
        if(cmd.startsWith("cmeco admin unfreeze "))return "Снимет ограничение операций по счёту.";
        if(cmd.startsWith("cmeco admin debit "))return "Спишет AR. Отмена отдельной операцией.";
        if(cmd.startsWith("cmeco admin credit "))return "Зачислит новые AR. Запись останется в журнале.";
        if(cmd.startsWith("cmeco admin reconcile"))return "Запросит сверку банковских записей.";
        if(cmd.startsWith("gamemode "))return "Сменит режим и доступные игроку действия.";
        if(cmd.startsWith("time "))return "Сменит время для всех игроков.";
        if(cmd.startsWith("weather "))return "Сменит погоду для всех игроков.";
        if(cmd.startsWith("tp ")||cmd.startsWith("cmadmin tp "))return "Переместит игрока. Проверьте место прибытия.";
        if(cmd.startsWith("kick "))return "Прервёт подключение. Повторный вход разрешён.";
        if(cmd.startsWith(GIVE_BLOCK))return "Добавит служебный блок в ваш инвентарь.";
        if(cmd.startsWith("cmadmin scene "))return cmd.endsWith(" 0")?"Прервёт сцену у выбранного игрока.":"Запустит сцену у выбранного игрока.";
        if(cmd.startsWith("cmrift wave "))return "Запустит отдельную волну на арене.";
        if(cmd.startsWith("cmrift boss "))return "Запустит отдельную фазу Стража.";
        return switch(cmd){
            case "cmrift start"->"Запустит событие на арене.";
            case "cmrift stop"->"Остановит бой для всех участников.";
            case "cmrift cleanup"->"Запустит очистку объектов события.";
            case "cmrift resume"->"Возобновит прерванное событие.";
            case "cmworld safecheck"->"Проверит необходимость эвакуации игроков.";
            case "save-all"->"Сохранит все миры. Возможна короткая пауза.";
            default->"Проверьте цель и параметры команды.";
        };
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g){
        backdrop(g);
        if(pending!=null)confirmation(g);else context(g);
        g.fill(x+7,y+215,x+311,y+216,SEAM);
        boolean invalidAmount=tab==1&&playerPage==3&&!amount.isEmpty()&&selected!=null&&!validAmount();
        boolean invalidCoordinates=tab==1&&playerPage==0&&!coordinates.isEmpty()&&selected!=null&&validCoordinates()==null;
        String footer=pending!=null?"Ответ сервера появится в игровом чате."
            :!notice.isEmpty()?notice:invalidAmount?"Сумма должна быть целой: от 1 до 1 000 000 000 AR."
            :invalidCoordinates?"Координаты: три целых числа X Y Z через пробел."
            :rosterPage()&&selected==null?"Адресные действия доступны после выбора игрока."
            :tab==3&&servicePage==3?"Выдача в инвентарь. Для установки поставьте блок сами.":TIPS[tab];
        line(g,footer,8,219,302,pending!=null?MUTED:!notice.isEmpty()?(error?ALERT:SAFE):(invalidAmount||invalidCoordinates)?ALERT:MUTED);
        super.extractRenderState(g);
    }

    @Override public void onClose(){
        if(pending!=null){
            page(tab);
        }else super.onClose();
    }

    @Override public boolean isPauseScreen(){return false;}
}
