package me.copimine.client;

import me.copimine.fabric.Protocol;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Server-authorized operator panel. It never edits game state locally. */
public final class AdminScreen extends Screen {
    private final Protocol.AdminFrame frame;
    private int x,y;
    public AdminScreen(Protocol.AdminFrame frame){super(Component.literal("CopiMine Admin"));this.frame=frame;}
    private int tab,index;
    private String amount="";
    private String selected="",pending="";
    private static final String[] TABS={"Сервер","Игрок","Разлом","Сервисы","Приколы"};
    private static final String[] SCENES={"Чьи-то шаги","Дом без дверей","Взгляд из тьмы","Сердце бездны","Крипер Купидон",
        "Беглая монета","Акула на суше","След двойника","Метеор","Вальс огней","Подкоп","Ледяная спираль",
        "Стая в темноте","Ложный портал","Козий экспресс"};
    private void button(int dx,int dy,int w,String title,Runnable run){
        addRenderableWidget(Button.builder(Component.literal(title),b->run.run()).bounds(x+dx,y+dy,w,19).build());
    }
    private void page(int next){tab=next;pending="";rebuildWidgets();}
    private void send(String cmd){
        var c=minecraft.getConnection();
        if(c!=null)c.sendCommand(cmd);
    }
    private void adjust(String op){
        if(!amount.matches("[1-9][0-9]{0,9}")||Long.parseLong(amount)>1000000000L||selected.isEmpty())return;
        send("cmeco admin "+op+" "+selected+" "+amount+" confirm");onClose();
    }
    private void action(int n,String label,String cmd){
        boolean confirm=cmd.startsWith("cmeco admin ") || cmd.startsWith("cmrift ")&&!cmd.endsWith("status") || cmd.startsWith("gamemode") || cmd.startsWith("weather") || cmd.startsWith("time ");
        button(7+n%3*102,79+n/3*22,99,cmd.equals(pending)?"Подтвердить":label,()->{
            if(confirm && !cmd.equals(pending)){pending=cmd;rebuildWidgets();return;}
            if(cmd.contains("@player") && selected.isEmpty())return;
            send(cmd.replace("@player",selected));
            if(!cmd.startsWith("cmadmin scene "))onClose();
        });
    }
    @Override protected void init(){
        x=(width-318)/2;y=(height-220)/2;
        for(int i=0;i<TABS.length;i++){
            int k=i;button(7+61*i,30,59,(tab==i?"• ":"")+TABS[i],()->page(k));
        }
        if(tab==1 || tab==4){
            var names=minecraft.getConnection().getOnlinePlayers().stream().map(p->p.getProfile().name())
                .filter(name->name.matches("[A-Za-z0-9_]{1,16}")).sorted().toList();
            if(!names.isEmpty()){
                index=Math.floorMod(index,names.size());selected=names.get(index);
                button(7,54,34,"<",()->{index--;page(tab);});
                button(43,54,231,selected+"   "+(index+1)+" / "+names.size(),()->page(tab));
                button(276,54,34,">",()->{index++;page(tab);});
            }else selected="";
        }
        switch(tab){
            case 0->{
                action(0,"Нагрузка","cmadmin performance");action(1,"Диагностика","cmadmin check");action(2,"Онлайн","cmadmin players");
                action(3,"Рассвет","time set day");action(4,"Полночь","time set midnight");action(5,"Ясно","weather clear");
                action(6,"Дождь","weather rain");action(7,"Гроза","weather thunder");action(8,"Сохранить","save-all");
                action(9,"Белый список","whitelist list");action(10,"Сложность","difficulty");action(11,"Граница","cmworld border status");
            }
            case 1->{
                action(0,"Вылечить","cmadmin heal @player");action(1,"Накормить","cmadmin feed @player");action(2,"Инвентарь","cmadmin inventory @player");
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
                action(13,"Старт","cmrift start");action(14,"Остановить","cmrift stop");
            }
            case 3->{
                action(0,"Миры","cmworld gui");action(1,"Данжи","cmdungeon editor");action(2,"Проверка зон","cmworld safecheck");
                action(3,"Банк","cmeco");action(4,"Выборы","cmelection menu 0");action(5,"Алхимия","cmlab");
                action(6,"Блоки","cmblocks list");action(7,"Артефакты","cmartifacts list");action(8,"Вещества","cmnarcotics list");
                action(9,"Возобновить","cmrift resume");action(10,"Уборка","cmrift cleanup");action(11,"Сверка AR","cmeco admin reconcile");
            }
            case 4->{
                for(int i=0;i<SCENES.length;i++)action(i,SCENES[i],"cmadmin scene @player "+(i+1));
                button(7,193,196,"Остановить сцену",()->{if(!selected.isEmpty())send("cmadmin scene "+selected+" 0");});
            }
        }
        button(211,193,99,"Закрыть",this::onClose);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+318,y+220,0xf5101421);
        g.fill(x,y,x+318,y+2,0xff69e5d6);
        g.text(font,"COPIMINE   /   "+TABS[tab],x+9,y+11,0xffdafaff);
        g.text(font,"Онлайн "+frame.online(),x+236,y+11,0xff69e5d6);
        if(tab!=1 && tab!=4)g.text(font,"Волна "+frame.wave()+"   "+frame.phase()+"   •   R "+frame.radius(),x+9,y+60,0xffaac5df);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
