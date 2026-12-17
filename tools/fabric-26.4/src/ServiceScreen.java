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
    public ServiceScreen(Panel f){super(Component.literal("CopiMine"));frame=f;data=f.lines();}
    private void send(String command){
        var c=minecraft.getConnection();if(c==null)return;
        onClose();c.sendCommand(command);
    }
    private Button btn(int left,int top,int w,String label,Runnable task){
        return addRenderableWidget(Button.builder(Component.literal(label),b->task.run()).bounds(x+left,y+top,w,18).build());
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
                btn(14,175,100,"Топ",()->send("cmeco top"));
            }
            case "bankTop"->{
                accent=0xffd9a441;title="ТОП БАЛАНСОВ";hint="Активные счета AR";
                text=data;pages();
                btn(14,175,272,"Назад",()->send("cmeco"));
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
                    for(int i=0;i<4;i++){int j=i;btn(14+68*i,153,64,List.of("Руна","Пульс","Сброс","Стаб").get(i),
                        ()->send("cmlab step "+key+" "+j));}
                }else btn(14,153,272,"К рецептам",()->send("cmlab"));
            }
            case "recipes"->{
                accent=0xfff0ac62;title="АЛХИМИЯ";hint="У стойки • осколок аметиста в руке";
                for(int i=0;i<data.size();i++){String id=data.get(i);if(id.matches("[a-z]+"))
                    btn(14+92*(i%3),60+32*(i/3),88,id,()->send("cmlab start "+id));}
            }
            default->{title="COPIMINE";hint=data.getFirst();}
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+302,y+208,0x77000000);
        g.fill(x,y,x+300,y+206,0xfa101825);g.fill(x,y,x+3,y+206,accent);
        g.fill(x+10,y+51,x+290,y+119,0xff192638);
        g.text(font,font.plainSubstrByWidth(title,246),x+14,y+13,accent);
        g.text(font,font.plainSubstrByWidth(hint,270),x+14,y+34,0xffc7d2e3);
        for(int i=0;i<5 && i+offset<text.size();i++)
            g.text(font,font.plainSubstrByWidth(text.get(i+offset),242),x+17,y+57+i*12,0xffe6f0ff);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
