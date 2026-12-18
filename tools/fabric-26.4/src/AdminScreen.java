package me.copimine.client;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.ServiceUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Server-authorized operator panel. It never edits game state locally. */
public final class AdminScreen extends Screen {
    private final Protocol.AdminFrame frame;
    private int x,y;
    public AdminScreen(Protocol.AdminFrame frame){super(Component.literal("CopiMine Admin"));this.frame=frame;}
    private int tab,index,targetCount;
    private String amount="";
    private String selected="",notice="";
    private record Pending(String label,String target,String command){}
    private Pending pending;
    private static final String[] TABS={"Сервер","Игрок","Разлом","Сервисы","Сцены"};
    private static final String[] SCENES={"Чьи-то шаги","Дом без дверей","Взгляд из тьмы","Сердце бездны","Крипер Купидон",
        "Беглая монета","Акула на суше","След двойника","Метеор","Вальс огней","Подкоп","Ледяная спираль",
        "Стая в темноте","Ложный портал","Козий экспресс"};
    private void button(int dx,int dy,int w,String title,Runnable run){
        addRenderableWidget(Button.builder(Component.literal(title),b->run.run()).bounds(x+dx,y+dy,w,19).build());
    }
    private void page(int next){tab=next;pending=null;notice="";rebuildWidgets();}
    private void send(String cmd){
        var c=minecraft.getConnection();
        if(c!=null)c.sendCommand(cmd);
    }
    private java.util.List<String> players(){
        var connection=minecraft.getConnection();
        if(connection==null)return java.util.List.of();
        return connection.getOnlinePlayers().stream().map(p->p.getProfile().name())
            .filter(ServiceUi::nickname).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }
    private void adjust(String op){
        if(!ServiceUi.amount(amount,1_000_000_000L)||selected.isEmpty()){
            notice="Выберите игрока и укажите сумму AR.";return;
        }
        send("cmeco admin "+op+" "+selected+" "+amount+" confirm");onClose();
    }
    private static boolean requiresConfirmation(String cmd){
        return cmd.startsWith("cmeco admin freeze ")||cmd.startsWith("cmeco admin unfreeze ")
            ||cmd.startsWith("gamemode ")||cmd.startsWith("weather ")||cmd.startsWith("time ")
            ||cmd.startsWith("tp ")||cmd.equals("save-all")
            ||cmd.startsWith("cmrift wave ")||cmd.startsWith("cmrift boss ")
            ||java.util.Set.of("cmrift start","cmrift stop","cmrift resume","cmrift cleanup","cmworld safecheck").contains(cmd);
    }
    private void execute(String command,String target){
        if(!target.isEmpty()&&!players().contains(target)){
            pending=null;notice="Игрок вышел. Выберите получателя заново.";rebuildWidgets();return;
        }
        send(command);
        if(!command.startsWith("cmadmin scene "))onClose();
    }
    private void action(int n,String label,String cmd){
        String target=cmd.contains("@player")?selected:"";
        var btn=Button.builder(Component.literal(label),b->{
            String resolved=cmd.replace("@player",target);
            if(requiresConfirmation(cmd)){
                pending=new Pending(label,target,resolved);rebuildWidgets();return;
            }
            execute(resolved,target);
        }).bounds(x+7+n%3*102,y+79+n/3*22,99,19).build();
        btn.active=!cmd.contains("@player")||!target.isEmpty();
        addRenderableWidget(btn);
    }
    @Override protected void init(){
        x=(width-318)/2;y=(height-220)/2;
        if(pending!=null){
            var action=pending;
            button(8,184,147,"Отмена",()->page(tab));
            button(163,184,147,"Подтвердить",()->execute(action.command(),action.target()));
            return;
        }
        for(int i=0;i<TABS.length;i++){
            int k=i;button(7+61*i,30,59,(tab==i?"• ":"")+TABS[i],()->page(k));
        }
        if(tab==1 || tab==4){
            var names=players();targetCount=names.size();
            if(!names.isEmpty()){
                index=Math.floorMod(index,names.size());selected=names.get(index);
                button(7,54,34,"<",()->{index--;page(tab);});
                button(276,54,34,">",()->{index++;page(tab);});
            }else selected="";
        }
        switch(tab){
            case 0->{
                action(0,"Память","cmadmin performance");action(1,"Диагностика","cmadmin check");action(2,"Онлайн","cmadmin players");
                action(3,"Рассвет","time set day");action(4,"Полночь","time set midnight");action(5,"Ясно","weather clear");
                action(6,"Дождь","weather rain");action(7,"Гроза","weather thunder");action(8,"Сохранить","save-all");
                action(9,"Белый список","whitelist list");action(10,"Сложность","difficulty");action(11,"Граница","cmworld border status");
            }
            case 1->{
                action(0,"Вылечить","cmadmin heal @player");action(1,"Накормить","cmadmin feed @player");action(2,"Слоты и вещи","cmadmin inventory @player");
                action(3,"К игроку","tp @s @player");action(4,"Ко мне","tp @player @s");action(5,"Опыт","experience query @player levels");
                action(9,"Баланс","cmeco balance @player");
                action(10,"Заморозить","cmeco admin freeze @player");
                action(11,"Разморозить","cmeco admin unfreeze @player");
                var field=addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font,x+8,y+168,96,18,Component.literal("Сумма AR")));
                field.setHint(Component.literal("Сумма AR"));field.setMaxLength(10);
                field.setValue(amount);field.setResponder(v->amount=v);
                button(109,167,99,"Выдать AR",()->adjust("credit"));
                button(211,167,99,"Списать AR",()->adjust("debit"));
                action(6,"Выживание","gamemode survival @player");action(7,"Творческий","gamemode creative @player");action(8,"Наблюдатель","gamemode spectator @player");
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
                button(7,193,196,"Остановить сцену",()->{if(!selected.isEmpty())send("cmadmin scene "+selected+" 0");});
            }
        }
        button(211,193,99,"Закрыть",this::onClose);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+318,y+220,0xff1d201b);
        g.fill(x+1,y+1,x+317,y+27,0xff302d22);
        g.fill(x+8,y+26,x+310,y+27,0xffefc579);
        g.text(font,"Управление сервером   /   "+TABS[tab],x+9,y+10,0xffffefd3);
        g.text(font,"Онлайн "+frame.online(),x+249,y+10,0xffefc579);
        if(pending!=null){
            g.fill(x+8,y+41,x+310,y+165,0xff302b23);
            g.text(font,"Подтверждение",x+17,y+57,0xffefc579);
            g.text(font,pending.label(),x+17,y+81,0xffffefd3);
            g.text(font,pending.target().isEmpty()?"Область: сервер":"Игрок: "+pending.target(),x+17,y+99,0xffc7c0a9);
            g.text(font,font.plainSubstrByWidth("/"+pending.command(),280),x+17,y+130,0xffc7c0a9);
        }else if(tab==1||tab==4){
            String target=selected.isEmpty()?"Нет игроков онлайн":"Игрок: "+selected+"  •  "+(index+1)+" / "+targetCount;
            g.text(font,target,x+(318-font.width(target))/2,y+59,0xffefc579);
            if(!notice.isEmpty())g.text(font,font.plainSubstrByWidth(notice,195),x+8,y+205,0xfff39e82);
        }else{
            g.fill(x+7,y+52,x+311,y+73,0xff2e3027);
            g.text(font,"Разлом: "+frame.phase()+" / волна "+frame.wave()+"   •   радиус "+frame.radius(),x+10,y+59,0xffe6d9bb);
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
