package me.copimine.client;

import java.util.List;
import java.util.Set;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.ServiceUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Server-authorized operator panel. It never edits game state locally. */
public final class AdminScreen extends Screen {
    private static final int WIDTH=318, HEIGHT=230, COLUMN=99, FIRST_ROW=79, ROW_STEP=22;
    private static final int RIM=0xff12130f, BACK=0xff1d201b, WOOD=0xff302a21, STONE=0xff272921,
        SEAM=0xff3d3f32, INK=0xfff2e7d4, MUTED=0xffbebaa8, BRONZE=0xffdbb983,
        ALERT=0xfff0b5a0, SAFE=0xffb7cfad, COLD=0xffaaa897;
    private static final String[] TABS={"Сервер","Игрок","Разлом","Сервисы","Сцены"};
    private static final String[] SCENES={"Чьи-то шаги","Дом без дверей","Взгляд из тьмы","Сердце бездны","Крипер Купидон",
        "Беглая монета","Акула на суше","След двойника","Метеор","Вальс огней","Подкоп","Ледяная спираль",
        "Стая в темноте","Ложный портал","Козий экспресс"};
    private static final String[] TIPS={
        "Результаты диагностики и запросов приходят в чат.",
        "Изменения применяются к выбранному игроку.",
        "Волны и стадии Стража запускаются отдельно от ивента.",
        "Меню служб открываются отдельно. Отчёты приходят в чат.",
        "Сцена видна выбранному игроку; это не запуск ивента."
    };
    private static final Set<String> CONFIRM=Set.of("cmrift start","cmrift stop","cmrift resume","cmrift cleanup","cmworld safecheck","save-all");
    private enum Tone { NORMAL, ACTIVE, CAUTION }
    private record Pending(String label,String target,String command){}
    private final Protocol.AdminFrame frame;
    private int x,y,tab,index,targetCount;
    private String amount="",selected="",notice="";
    private boolean error;
    private Pending pending;

    public AdminScreen(Protocol.AdminFrame frame){
        super(Component.literal("Управление сервером"));
        this.frame=frame;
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

    private List<String> players(){
        var connection=minecraft.getConnection();
        if(connection==null)return List.of();
        return connection.getOnlinePlayers().stream().map(p->p.getProfile().name())
            .filter(ServiceUi::nickname).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    private boolean validAmount(){return ServiceUi.amount(amount,1_000_000_000L);}

    private void setNotice(String message,boolean error){
        this.notice=message;
        this.error=error;
    }

    private void adjust(boolean credit){
        if(!validAmount()||selected.isEmpty()){
            setNotice("Нужны игрок и сумма от 1 до 1 000 000 000 AR.",true);
            return;
        }
        request((credit?"Выдать ":"Списать ")+amount+" AR",selected,
            "cmeco admin "+(credit?"credit":"debit")+" "+selected+" "+amount+" confirm");
    }

    private static boolean requiresConfirmation(String cmd){
        return cmd.startsWith("cmeco admin freeze ")||cmd.startsWith("cmeco admin unfreeze ")
            ||cmd.startsWith("cmeco admin credit ")||cmd.startsWith("cmeco admin debit ")
            ||cmd.startsWith("gamemode ")||cmd.startsWith("weather ")||cmd.startsWith("time ")
            ||cmd.startsWith("tp ")||cmd.startsWith("cmrift wave ")||cmd.startsWith("cmrift boss ")
            ||cmd.startsWith("cmadmin scene ")&&cmd.endsWith(" 0")||CONFIRM.contains(cmd);
    }

    private void request(String label,String target,String command){
        if(requiresConfirmation(command)){
            pending=new Pending(label,target,command);
            rebuildWidgets();
        }else execute(label,command,target);
    }

    private void execute(String label,String command,String target){
        var c=minecraft.getConnection();
        if(c==null||!target.isEmpty()&&!players().contains(target)){
            pending=null;
            setNotice(c==null?"Соединение с сервером недоступно.":"Игрок вышел. Выберите получателя заново.",true);
            rebuildWidgets();
            return;
        }
        c.sendCommand(command);
        if(!command.startsWith("cmadmin scene ")){
            pending=null;
            onClose();
        }else{
            setNotice("Отправлено: "+label+". Ответ сервера в чате.",false);
            if(pending!=null){pending=null;rebuildWidgets();}
        }
    }

    private void action(int n,String label,String cmd){
        String target=cmd.contains("@player")?selected:"";
        String command=cmd.replace("@player",target);
        boolean needsTarget=cmd.contains("@player");
        boolean ready=!needsTarget||!target.isEmpty();
        // Keep the classification correct even when a target is absent.
        boolean guarded=requiresConfirmation(cmd);
        button(7+n%3*102,FIRST_ROW+n/3*ROW_STEP,COLUMN,label,guarded?Tone.CAUTION:Tone.NORMAL,ready,
            !ready?"Нужен игрок онлайн.":guarded?"Потребуется подтверждение.":label,
            ()->request(label,target,command));
    }

    @Override protected void init(){
        x=(width-WIDTH)/2;y=(height-HEIGHT)/2;
        if(pending!=null){
            var action=pending;
            button(8,181,147,"Отмена",Tone.NORMAL,true,"Вернуться без отправки.",()->page(tab));
            button(163,181,147,"Подтвердить",Tone.CAUTION,true,"Отправить команду серверу.",
                ()->execute(action.label(),action.command(),action.target()));
            return;
        }
        for(int i=0;i<TABS.length;i++){
            int next=i;
            button(7+61*i,34,59,TABS[i],i==tab?Tone.ACTIVE:Tone.NORMAL,true,TIPS[i],()->page(next));
        }
        if(tab==1||tab==4){
            var names=players();
            targetCount=names.size();
            selected=names.isEmpty()?"":names.get(index=Math.floorMod(index,names.size()));
            if(targetCount>1){
                button(7,56,22,"<",Tone.NORMAL,true,"Предыдущий игрок.",()->{index--;page(tab);});
                button(289,56,22,">",Tone.NORMAL,true,"Следующий игрок.",()->{index++;page(tab);});
            }
        }
        switch(tab){
            case 0->{
                action(0,"Нагрузка","cmadmin performance");action(1,"Диагностика","cmadmin check");action(2,"Кто онлайн","cmadmin players");
                action(3,"Рассвет","time set day");action(4,"Полночь","time set midnight");action(5,"Ясно","weather clear");
                action(6,"Дождь","weather rain");action(7,"Гроза","weather thunder");action(8,"Сохранить мир","save-all");
                action(9,"Белый список","whitelist list");action(10,"Сложность","difficulty");action(11,"Граница","cmworld border status");
            }
            case 1->{
                action(0,"Вылечить","cmadmin heal @player");action(1,"Накормить","cmadmin feed @player");action(2,"Слоты и вещи","cmadmin inventory @player");
                action(3,"К игроку","tp @s @player");action(4,"Ко мне","tp @player @s");action(5,"Опыт","experience query @player levels");
                action(6,"Выживание","gamemode survival @player");action(7,"Творческий","gamemode creative @player");action(8,"Наблюдатель","gamemode spectator @player");
                action(9,"Баланс AR","cmeco balance @player");action(10,"Заморозить","cmeco admin freeze @player");action(11,"Разморозить","cmeco admin unfreeze @player");
                addAmount();
            }
            case 2->{
                for(int i=1;i<=7;i++)action(i-1,"Волна "+i,"cmrift wave "+i);
                action(7,"Состояние","cmrift status");action(8,"Редактор","cmrift editor");
                for(int i=1;i<=4;i++)action(8+i,"Страж "+i,"cmrift boss "+i);
                action(13,"Начать ивент","cmrift start");action(14,"Остановить","cmrift stop");
            }
            case 3->{
                action(0,"Миры","cmworld gui");action(1,"Данжи","cmdungeon editor");action(2,"Эвакуация","cmworld safecheck");
                action(3,"Банк","cmeco");action(4,"Выборы","cmelection menu 0");action(5,"Алхимия","cmlab");
                action(6,"Блоки","cmblocks list");action(7,"Артефакты","cmartifacts list");action(8,"Вещества","cmnarcotics list");
                action(9,"Лавка","cmshop");action(10,"Уборка разлома","cmrift cleanup");action(11,"Сверка AR","cmeco admin reconcile");
                action(12,"Продолжить","cmrift resume");
            }
            case 4->{
                for(int i=0;i<SCENES.length;i++)action(i,SCENES[i],"cmadmin scene @player "+(i+1));
                var target=selected;
                button(7,193,196,"Остановить сцену",Tone.CAUTION,!target.isEmpty(),
                    target.isEmpty()?"Нужен игрок онлайн.":"Потребуется подтверждение.",
                    ()->request("Остановить сцену",target,"cmadmin scene "+target+" 0"));
            }
            default->throw new IllegalStateException("Unknown admin tab: "+tab);
        }
        button(211,193,99,"Закрыть",Tone.NORMAL,true,"Закрыть панель.",this::onClose);
    }

    private void addAmount(){
        boolean hasPlayer=!selected.isEmpty();
        String tip=hasPlayer?"Введите целую сумму AR; затем подтвердите.":"Нужен игрок онлайн.";
        var field=addRenderableWidget(new EditBox(font,x+7,y+168,COLUMN,18,Component.literal("Сумма AR")));
        field.setMaxLength(10);
        field.setValue(amount);
        field.setHint(Component.literal("Сумма AR"));
        field.setEditable(hasPlayer);
        field.setTextColor(INK);
        field.setTextColorUneditable(COLD);
        field.active=hasPlayer;
        var credit=button(109,167,COLUMN,"Выдать AR",Tone.CAUTION,hasPlayer&&validAmount(),tip,()->adjust(true));
        var debit=button(211,167,COLUMN,"Списать AR",Tone.CAUTION,hasPlayer&&validAmount(),tip,()->adjust(false));
        field.setResponder(v->{amount=v;credit.active=hasPlayer&&validAmount();debit.active=credit.active;});
    }

    private void line(GuiGraphicsExtractor g,String text,int dx,int dy,int maxWidth,int tint){
        String visible=font.width(text)>maxWidth?font.plainSubstrByWidth(text,maxWidth-font.width("…"))+"…":text;
        g.text(font,visible,x+dx,y+dy,tint);
    }

    private String phase(){
        return switch(frame.phase()){
            case "IDLE"->"ожидание"; case "COLLECTING"->"сбор"; case "WAVE","RUNNING"->"бой";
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
        line(g,online,WIDTH-10-font.width(online),13,135,BRONZE);
    }

    private void context(GuiGraphicsExtractor g){
        if(tab==1||tab==4){
            int left=targetCount>1?34:7,right=targetCount>1?284:311;
            g.fill(x+left,y+56,x+right,y+75,STONE);
            String current=selected.isEmpty()?"Нет доступных игроков онлайн":selected+"   /   "+(index+1)+" из "+targetCount;
            line(g,current,(WIDTH-font.width(current))/2,62,256,selected.isEmpty()?COLD:INK);
            return;
        }
        g.fill(x+7,y+56,x+311,y+75,STONE);
        if(tab==0){
            line(g,"Незер: "+(frame.nether()?"открыт":"закрыт"),12,62,91,frame.nether()?SAFE:COLD);
            line(g,"Энд: "+(frame.end()?"открыт":"закрыт"),107,62,83,frame.end()?SAFE:COLD);
            line(g,"Граница: "+frame.radius(),202,62,104,MUTED);
        }else if(tab==2){
            line(g,"Разлом: "+phase(),12,62,191,INK);
            line(g,frame.wave()>0?"Волна "+frame.wave():"Вне волны",207,62,98,MUTED);
        }else{
            line(g,"Меню модулей сервера",12,62,295,INK);
        }
    }

    private void confirmation(GuiGraphicsExtractor g){
        g.fill(x+7,y+42,x+311,y+172,STONE);
        g.fill(x+7,y+42,x+9,y+172,0xff9b6955);
        line(g,"ИЗМЕНЕНИЕ НА СЕРВЕРЕ",16,54,277,ALERT);
        line(g,pending.label(),16,74,277,INK);
        line(g,pending.target().isEmpty()?"Область: сервер":"Игрок: "+pending.target(),16,94,277,MUTED);
        g.fill(x+15,y+113,x+303,y+132,BACK);
        line(g,"/"+pending.command(),20,119,276,BRONZE);
        line(g,"Команда уйдёт только после подтверждения.",16,144,277,MUTED);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g){
        backdrop(g);
        if(pending!=null)confirmation(g);else context(g);
        g.fill(x+7,y+215,x+311,y+216,SEAM);
        boolean invalidAmount=tab==1&&!amount.isEmpty()&&!selected.isEmpty()&&!validAmount();
        String footer=pending!=null?"Ответ сервера появится в игровом чате."
            :!notice.isEmpty()?notice:invalidAmount?"Сумма должна быть целой: от 1 до 1 000 000 000 AR.":((tab==1||tab==4)&&selected.isEmpty()?"Нет игрока для выбора. Адресные действия выключены.":TIPS[tab]);
        line(g,footer,8,219,302,pending!=null?MUTED:!notice.isEmpty()?(error?ALERT:SAFE):invalidAmount?ALERT:MUTED);
        super.extractRenderState(g);
    }

    @Override public void onClose(){
        if(pending!=null){
            page(tab);
        }else super.onClose();
    }

    @Override public boolean isPauseScreen(){return false;}
}
