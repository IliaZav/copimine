package me.copimine.fabric;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ServiceScreen extends Screen {
    private final Panel frame;
    private final List<String> data;
    private int x,y,accent,offset;
    private String title="",hint="",recipient="",amount="",program="";
    private List<String> text=List.of();
    private boolean armed;
    private int choice;
    boolean catalog(){return frame.page().equals("recipes");}
    public ServiceScreen(Panel f){super(Component.literal("CopiMine"));frame=f;data=f.lines();}
    private void send(String command){
        var c=minecraft.getConnection();if(c==null)return;
        onClose();c.sendCommand(command);
    }
    private Button btn(int left,int top,int w,String label,Runnable task){
        if(banking())return addRenderableWidget(new BankButton(x+left,y+top,w,label,task));
        return addRenderableWidget(Button.builder(Component.literal(label),b->task.run()).bounds(x+left,y+top,w,18).build());
    }
    private final class BankButton extends Button {
        private final String label;
        BankButton(int x,int y,int w,String label,Runnable task){
            super(x,y,w,18,Component.literal(label),b->task.run(),DEFAULT_NARRATION);
            this.label=label;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY(),r=l+getWidth(),b=t+getHeight();
            boolean hot=isHovered()||isFocused();
            boolean primary=getWidth()>=155&&!label.startsWith("История");
            int edge=hot?0xffffdc8c:primary?0xff61daba:0xff497187;
            int face=hot?0xff345766:primary?0xff145648:0xff1a3347;
            g.fill(l+1,t,r-1,b,edge);g.fill(l,t+1,r,b-1,edge);
            g.fill(l+1,t+1,r-1,b-2,face);
            g.fill(l+1,b-3,r-1,b-1,0xff0a2132);
            int start=l+(getWidth()-font.width(label))/2;
            if(getWidth()>=96 && start-l>16){
                g.fill(l+6,t+8,l+13,t+10,edge);
                g.fill(l+10,t+6,l+12,t+12,edge);
                g.fill(l+12,t+7,l+14,t+11,edge);
            }
            g.text(font,label,start,t+5,hot?0xffffeabe:0xffedfffa);
        }
    }
    private void field(int left,int w,String label,int len,java.util.function.Consumer<String> action){
        var e=addRenderableWidget(new EditBox(font,x+left,y+125,w,18,Component.literal(label)));
        e.setMaxLength(len);e.setHint(Component.literal(label));e.setResponder(action);
    }
    private void pages(){
        if(text.size()>5){
            btn(264,56,22,"↑",()->offset=Math.max(0,offset-5));
            btn(264,98,22,"↓",()->{if(offset+5<text.size())offset+=5;});
        }
    }
    @Override protected void init(){
        x=(width-300)/2;y=(height-206)/2;accent=0xff62e3bc;
        recipient=amount=program="";armed=false;
        btn(267,7,23,"×",this::onClose);
        switch(frame.page()){
            case "bank"->{
                title="БАНК    /    "+data.getFirst();hint="Последние операции";
                text=data.size()==1?List.of("Операций пока нет"):data.subList(1,data.size());pages();
                field(14,150,"Получатель",16,s->recipient=s);field(170,116,"Сумма AR",10,s->amount=s);
                btn(14,153,100,"Обновить",()->send("cmeco"));
                btn(120,153,166,"Проверить перевод",()->{
                    if(recipient.matches("[A-Za-z0-9_]{1,16}") && amount.matches("[1-9][0-9]{0,9}") && Long.parseLong(amount)<=1000000000L)
                        send("cmeco payname "+recipient+" "+amount);
                    else hint="Укажите ник и сумму от 1 до 1 млрд";
                });
                btn(14,175,100,"Топ счетов",()->send("cmeco top"));
                btn(120,175,166,"История в чате",()->send("cmeco history"));
            }
            case "bankTop"->{
                accent=0xffd9a441;title="ТОП БАЛАНСОВ";hint="Активные счета AR";
                text=data;pages();
                btn(14,175,272,"Назад",()->send("cmeco"));
            }
            case "issue"->{
                boolean debit=data.get(1).startsWith("-");
                accent=debit?0xffff9576:0xff6cedbc;
                title=debit?"СПИСАНИЕ AR":"ВЫДАЧА AR";hint="Администратор   /   подтверждение за 30 с";
                text=List.of("Игрок   "+data.get(0),"Изменение   "+data.get(1)+" AR",data.get(3),"Запись в журнале обязательна");
                btn(14,153,102,"Отменить",this::onClose);
                btn(122,153,164,debit?"Списать":"Начислить",()->{
                    if(data.get(2).matches("[a-f0-9-]{36}"))send("cmeco approve "+data.get(2));});
            }
            case "confirm"->{
                title="ПРОВЕРКА ПЕРЕВОДА";hint="Подтверждение действует 30 секунд";
                text=List.of("Получатель   "+data.get(0),"Списание   "+data.get(1)+" AR","Проверьте ник перед отправкой.");
                btn(14,153,102,"Отменить",()->send("cmeco"));
                btn(122,153,164,"Перевести",()->{if(data.get(2).matches("[a-f0-9-]{36}"))send("cmeco confirm "+data.get(2));});
            }
            case "receipt"->{
                accent=0xff7ee0b0;title="КВИТАНЦИЯ";hint="Операция подтверждена";
                text=List.of("Получатель   "+data.get(1),"Сумма   "+data.get(2)+" AR","ID операции",data.get(0));
                btn(14,153,272,"Закрыть",this::onClose);
            }
            case "vote"->{
                accent=0xffbda1ff;int i=Integer.parseInt(data.get(1)),n=Integer.parseInt(data.get(2));
                title="ВЫБОРЫ    /    "+data.get(0);hint=data.get(3)+(n>0?"   •   "+(i+1)+" / "+n:"")+"   "+data.get(6);
                var rows=new ArrayList<String>();String rest=data.get(4).replaceAll("[\\p{Cntrl}§]"," ");
                while(!rest.isEmpty()){
                    String row=font.plainSubstrByWidth(rest,235);
                    if(row.isEmpty())break;
                    rows.add(row);rest=rest.substring(row.length());
                }
                text=rows;pages();
                if(data.get(7).equals("APPLICATIONS")){
                    field(14,272,"Ваша программа",210,s->program=s);
                    btn(14,153,272,"Подать заявку",()->{if(!program.isBlank())send("cmelection apply "+program);});
                }else if(data.get(7).equals("CAMPAIGN")){
                    field(14,272,"Изменить программу",210,s->program=s);
                    btn(14,153,272,"Сохранить программу",()->{if(!program.isBlank())send("cmelection program "+program);});
                }else{
                    btn(14,153,44,"←",()->send("cmelection menu "+(i-1))).active=i>0;
                    btn(242,153,44,"→",()->send("cmelection menu "+(i+1))).active=i+1<n;
                    String key=data.get(5);
                    if(key.matches("[0-9]+-[0-9]+-[a-f0-9-]{36}")){
                        var vote=btn(64,153,172,"Выбрать",()->{
                            if(armed)send("cmelection ballot "+key);
                            else {armed=true;hint="Ещё раз для подтверждения • "+data.get(3);}
                        });
                    }else btn(64,153,172,"Обновить",()->send("cmelection menu "+i));
                }
            }
            case "lab"->{
                accent=0xfff0ac62;title="АЛХИМИЯ   /   "+data.get(0);hint=data.get(1);
                text=data.subList(2,data.size()-1);
                String key=data.getLast();
                if(key.matches("[0-9a-f-]{36}")){
                    for(int i=0;i<4;i++){int j=i;btn(14+68*i,153,64,List.of("+1"," +3","Остудить","Стаб.").get(i),
                        ()->send("cmlab step "+key+" "+j));}
                }else btn(14,153,272,"К рецептам",()->send("cmlab"));
            }
            case "recipes"->{
                accent=0xfff0ac62;title="АЛХИМИЯ    /    "+data.getFirst();
                if(data.size()==1){hint="Рецепты временно отключены";break;}
                choice=Math.clamp(choice,0,data.size()-2);
                for(int i=0;i<data.size()-1;i++){
                    int slot=i;
                    var id=data.get(i+1).split(" ")[0];
                    btn(12+92*(i%3),51+21*(i/3),89,(i==choice?"• ":"")+id,()->{choice=slot;rebuildWidgets();});
                }
                var r=data.get(choice+1).split(" ");
                String material=Component.translatable("item.minecraft."+r[1]).getString();
                if(material.startsWith("item.minecraft."))material=Component.translatable("block.minecraft."+r[1]).getString();
                hint=r[2]+" × "+material+"   +   "+r[3]+" × аметист";
                text=List.of((r[6].equals("true")?"Ад • огонь душ":"Котёл над огнём")+"   /   "+r[4]+" с   /   до "+r[5]+" шт.");
                btn(12,169,276,"Начать варку",()->send("cmlab start "+r[0]+" "+data.getFirst()));
            }
            default->{title="COPIMINE";hint=data.getFirst();}
        }
    }
    private boolean banking(){
        return switch(frame.page()){case "bank","confirm","issue","receipt","bankTop"->true;default->false;};
    }
    private static final String[] MINT={
        "......ggg......","....ggwyggg....","..ggwygggyygg..","ggwyggggggyyggg",
        ".bbbbbbbbbbbbb.",".ggggggggggggg.","..wb..wb..wb...","..gb..gb..gb...",
        "..gb..gb..gb...","..gb..gb..gb...","..gb..gb..gb...",".yyyyyyyyyyyyy.",
        "ggggggggggggggg","bbbbbbbbbbbbbbb"};
    private void bankArt(GuiGraphicsExtractor g){
        g.fill(x+4,y+2,x+298,y+47,0xff122c38);
        g.fill(x+4,y+46,x+298,y+47,0xff337572);
        for(int i=0;i<5;i++){
            int top=y+54+12*i;
            if((i&1)==0)g.fill(x+13,top,x+260,top+12,0xff203044);
            if(offset+i<text.size()){
                var line=text.get(i+offset);
                int tint=line.contains("−")?0xffff936c:line.contains("+")?0xff61e7bb:0xffe6c374;
                g.fill(x+15,top+4,x+21,top+8,tint);
                g.fill(x+16,top+3,x+20,top+9,tint);
                g.fill(x+16,top+4,x+18,top+5,0xfffff3d9);
            }
        }
        for(int i=0;i<MINT.length;i++)for(int j=0;j<MINT[i].length();j++){
            int color=switch(MINT[i].charAt(j)){
                case 'w'->0xfffff3ce;case 'y'->0xffffd371;case 'g'->0xffc88736;case 'b'->0xff754627;default->0;};
            int l=x+12+j*2,t=y+9+i*2;
            if(color!=0)g.fill(l,t,l+2,t+2,color);
        }
        if(frame.page().equals("bank")){
            g.fill(x+118,y+151,x+288,y+173,0xff3fccab);
            g.fill(x+12,y+123,x+288,y+145,0xff345060);
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+302,y+208,0x77000000);
        g.fill(x,y,x+300,y+206,0xfa101825);g.fill(x,y,x+3,y+206,accent);
        g.fill(x+10,y+51,x+290,y+119,0xff192638);
        boolean bank=banking();
        if(bank)bankArt(g);
        g.text(font,font.plainSubstrByWidth(title,bank?208:246),x+(bank?51:14),y+(bank?9:13),accent);
        g.text(font,font.plainSubstrByWidth(hint,bank?214:270),x+(bank?51:14),y+(bank?27:34),0xffc7d2e3);
        for(int i=0;i<5 && i+offset<text.size();i++)
            g.text(font,font.plainSubstrByWidth(text.get(i+offset),bank?232:242),x+(bank?26:17),y+(catalog()?144:57)+i*12,0xffe6f0ff);
        if(frame.page().equals("lab")&&data.getLast().length()==36)
            g.text(font,"Не перегревайте котёл. Сброс −24, стаб. −9",x+14,y+130,0xffefba84);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
