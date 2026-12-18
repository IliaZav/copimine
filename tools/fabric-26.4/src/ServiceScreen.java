package me.copimine.fabric;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A client presentation of server receipts, not an authority for balances or inventory. */
public final class ServiceScreen extends Screen {
    private static final int W=300,H=224,PER_PAGE=5;
    private static final int PAPER=0xffffefd3, MUTED=0xffbab8a6, GOLD=0xffefc579, GREEN=0xff8ad9b4, WARN=0xfff39e82;
    private final String page;
    private final List<String> data;
    private final boolean modern;
    private final long opened=System.nanoTime();
    private int x,y,accent=GOLD,listPage;
    private String title="",subtitle="",hint="",recipient="",amount="",program="",chosen="";
    private List<String> text=List.of();
    private List<ServiceUi.Order> orders=List.of();
    private final List<Button> actions=new ArrayList<>();
    private boolean armed,busy;
    private long busySince;
    private Button expiring;
    public ServiceScreen(Panel f){this(f,false);}
    public ServiceScreen(Panel f,boolean modern){
        super(Component.literal("CopiMine • игровые службы"));page=f.page();data=f.lines();this.modern=modern;
        if(page.equals("vote"))program=row(9);
    }
    private String row(int i){return i<data.size()?data.get(i):"";}
    private String fit(String s,int width){
        return font.width(s)<=width?s:font.plainSubstrByWidth(s,Math.max(1,width-font.width("…")))+"…";
    }
    private void send(String command){
        var c=minecraft.getConnection();if(c==null||busy)return;
        if(!modern){onClose();c.sendCommand(command);return;}
        busy=true;busySince=System.nanoTime();
        actions.forEach(b->b.active=false);
        c.sendCommand(command);
    }
    private Button btn(int left,int top,int w,String label,Runnable task){
        Button b=addRenderableWidget(new TimberButton(x+left,y+top,w,label,task));
        actions.add(b);
        return b;
    }
    private final class TimberButton extends Button {
        TimberButton(int x,int y,int w,String label,Runnable task){
            super(x,y,w,19,Component.literal(label),b->task.run(),DEFAULT_NARRATION);
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY(),r=l+getWidth(),b=t+getHeight();
            boolean hot=active&&(isHovered()||isFocused());
            int edge=hot?accent:active?0xff77604a:0xff484139;
            int face=hot?0xff4b3b2e:active?0xff322c25:0xff26241f;
            g.fill(l,t,r,b,edge);g.fill(l+1,t+1,r-1,b-1,face);
            g.fill(l+1,t+2,r-1,t+3,hot?0xff725743:0xff3d362c);
            String label=fit(getMessage().getString(),getWidth()-8);
            g.text(font,label,l+(getWidth()-font.width(label))/2,t+6,active?PAPER:MUTED);
        }
    }
    private void field(int left,int w,String label,int len,String value,java.util.function.Consumer<String> action){
        var e=addRenderableWidget(new EditBox(font,x+left,y+159,w,18,Component.literal(label)));
        e.setMaxLength(len);e.setHint(Component.literal(label));e.setValue(value);e.setResponder(action);
    }
    private int count(){return page.equals("orders")?orders.size():text.size();}
    private void pagination(){
        if(count()<=PER_PAGE)return;
        btn(193,133,26,"‹",()->changePage(-1)).active=listPage>0;
        btn(258,133,26,"›",()->changePage(1)).active=(listPage+1)*PER_PAGE<count();
    }
    private void changePage(int delta){
        if(!busy){
            listPage=ServiceUi.pageIndex(listPage,delta,count(),PER_PAGE);
            if(page.equals("orders"))chosen="";
            rebuildWidgets();
        }
    }
    private void nav(String left,String right,Runnable a,Runnable b){
        btn(13,187,133,left,a);btn(154,187,133,right,b);
    }
    private void closeOnly(){btn(13,187,274,"Закрыть",this::onClose);}
    private void set(String t,String s,String h){title=t;subtitle=s;hint=h;}
    private void wrap(String s){text=ServiceUi.wrap(s,120,v->font.plainSubstrByWidth(v,252));}
    private Button confirmation(String label,String command,String token){
        Button button=btn(154,187,133,label,()->{if(secondsRemaining()>0&&ServiceUi.token(token))send(command+token);});
        button.active=ServiceUi.token(token)&&secondsRemaining()>0;
        expiring=button;
        return button;
    }
    private long secondsRemaining(){
        long limit=page.equals("cash")?45:30;
        return Math.max(0,limit-(System.nanoTime()-opened)/1_000_000_000L);
    }
    @Override public void tick(){
        super.tick();
        if(expiring!=null&&secondsRemaining()==0)expiring.active=false;
    }
    @Override protected void init(){
        x=(width-W)/2;y=(height-H)/2;actions.clear();text=List.of();orders=List.of();expiring=null;
        Button close=btn(264,11,23,"×",this::onClose);actions.remove(close);
        switch(page){
            case "bank"->{
                accent=GREEN;set("Банк посёлка","СЧЁТ   /   "+row(0),"Положите подлинную купюру в основную руку.");
                text=data.size()>1?data.subList(1,data.size()):List.of();
                field(13,153,"Ник получателя",16,recipient,s->recipient=s);
                field(172,115,"Сумма AR",10,amount,s->amount=s);
                btn(13,133,61,"История",()->send("cmeco history"));
                btn(78,133,49,"Топ",()->send("cmeco top"));
                btn(131,133,52,"Лавка",()->send("cmshop"));
                btn(13,187,74,"Внести AR",()->send("cmeco deposit"));
                btn(92,187,72,"Снять",()->{
                    if(ServiceUi.amount(amount,1_000_000))send("cmeco withdraw "+amount);
                    else hint="Для снятия укажите от 1 до 1 000 000 AR.";
                });
                btn(169,187,118,"Проверить перевод",()->{
                    if(!ServiceUi.nickname(recipient)||!ServiceUi.amount(amount,1_000_000_000L)){
                        hint="Нужны ник и сумма от 1 до 1 000 000 000 AR.";return;
                    }
                    send("cmeco payname "+recipient+" "+amount);
                });
            }
            case "cash"->{
                set("Снять "+row(0),"БАНК   /   ПОДТВЕРЖДЕНИЕ","Купюра выдаётся в лавке, а не сразу в руку.");
                text=List.of("Списание со счёта: "+row(0),"Купюру можно передать игроку.","Погашение возможно один раз.");
                btn(13,187,133,"В банк",()->send("cmeco"));
                confirmation("Подтвердить","cmeco cash ",row(1));
            }
            case "orders"->{
                set("Лавка посёлка","ВЫДАЧА ПОКУПОК И КУПЮР",chosen.isEmpty()?"Покупки оформляются на сайте. Здесь только выдача.":hint);
                orders=data.stream().map(ServiceUi.Order::decode).toList();
                if(orders.stream().noneMatch(o->o.id().equals(chosen)&&o.available()))chosen="";
                for(int i=0;i<PER_PAGE&&listPage*PER_PAGE+i<orders.size();i++){
                    var order=orders.get(listPage*PER_PAGE+i);
                    var item=btn(13,48+i*16,274,(chosen.equals(order.id())?"◆  ":"")+order.label(),()->{
                        chosen=order.id();hint="Проверьте выбранное: "+order.label();rebuildWidgets();
                    });
                    item.setHeight(15);item.active=order.available();
                    item.setTooltip(Tooltip.create(Component.literal(order.available()?order.label():"Эта позиция ждёт сверки.")));
                }
                btn(13,133,62,"В банк",()->send("cmeco"));
                nav("Обновить","Забрать выбранное",()->send("cmshop"),()->{
                    if(orders.stream().anyMatch(o->o.id().equals(chosen)&&o.available()))send("cmshop claim "+chosen);
                });
                actions.getLast().active=!chosen.isEmpty();
            }
            case "shop"->{
                set("Лавка посёлка","ВЫДАЧА ПОКУПОК И КУПЮР","Лавка выдаёт предметы, заказанные на сайте.");
                text=data;
                btn(13,133,70,"В банк",()->send("cmeco"));
                nav("Обновить","Забрать следующий",()->send("cmshop"),()->send("cmshop claim"));
                actions.getLast().active=data.stream().anyMatch(s->!s.startsWith("Покупок к получению")&&!s.startsWith("Нужна сверка"));
            }
            case "bankHistory","bankTop"->{
                set(page.equals("bankHistory")?"История AR":"Счета посёлка","БАНК   /   "+(page.equals("bankHistory")?"ПОСЛЕДНИЕ ОПЕРАЦИИ":"ТОП БАЛАНСОВ"),
                    page.equals("bankHistory")?"Справа указан остаток после операции.":"Показаны только активные счета.");
                text=data;nav("В банк","Обновить",()->send("cmeco"),()->send(page.equals("bankHistory")?"cmeco history":"cmeco top"));
            }
            case "issue","confirm"->{
                boolean admin=page.equals("issue");
                boolean debit=admin&&row(1).startsWith("-");
                accent=debit?WARN:GREEN;
                set(admin?(debit?"Списание AR":"Начисление AR"):"Подтвердить перевод",admin?"АДМИНИСТРИРОВАНИЕ СЧЁТА":"БАНК   /   ПЕРЕВОД",
                    admin?"Изменение останется в журнале.":"Подтвердите только если ник и сумма верны.");
                text=admin?List.of("Игрок  "+row(0),"Изменение  "+row(1)+" AR","UUID  "+row(3)):
                    List.of("Получатель  "+row(0),"К списанию  "+row(1)+" AR");
                btn(13,187,133,"Отмена",admin?()->send("cmadmin gui"):()->send("cmeco"));
                confirmation(admin?(debit?"Списать":"Начислить"):"Перевести",admin?"cmeco approve ":"cmeco confirm ",row(2));
            }
            case "receipt","pickupReceipt"->{
                boolean bank=page.equals("receipt");accent=GREEN;
                set(bank?"Перевод принят":"Предмет получен",bank?"БАНК   /   КВИТАНЦИЯ":"ЛАВКА   /   КВИТАНЦИЯ","Номер можно скопировать для проверки.");
                String id=row(bank?0:1);
                text=bank?List.of("Получатель  "+row(1),"Сумма  "+row(2)+" AR","Операция  "+id):List.of(row(0),"Выдача  "+id);
                nav(bank?"В банк":"В лавку","Копировать номер",()->send(bank?"cmeco":"cmshop"),
                    ()->{if(!id.isEmpty()){minecraft.keyboardHandler.setClipboard(id);hint="Номер скопирован."; }});
            }
            case "serviceNotice"->{
                accent=GOLD;set("Ответ службы","БАНК И ЛАВКА","Если результат не ясен, проверьте историю перед повтором.");
                wrap(row(1));
                if(row(0).equals("admin"))nav("В админку","Закрыть",()->send("cmadmin gui"),this::onClose);
                else nav("В банк","В лавку",()->send("cmeco"),()->send("cmshop"));
            }
            case "vote"->{
                accent=0xffd0adfa;
                int i=nonnegative(row(1)),n=nonnegative(row(2));
                set(n>0?row(3):"Выборы посёлка",row(0)+(n>0?"  •  "+(i+1)+" / "+n:""),
                    row(6).isBlank()?(n>0?"Листайте кандидатов по карточкам.":"Список кандидатов пока пуст."):row(6));
                if(!row(10).isBlank())hint=row(10);
                if(!row(4).isBlank())wrap(row(4).replaceAll("[\\p{Cntrl}§]"," "));
                String mode=modern?row(8):switch(row(7)){case "APPLICATIONS"->"apply";case "CAMPAIGN"->"edit";default->"browse";};
                if("edit".equals(mode)&&program.length()>210){
                    hint="Длинную программу правьте через /cmelection program.";
                    btn(13,187,274,"Обновить",()->send("cmelection menu "+i));
                }else if("apply".equals(mode)||"edit".equals(mode)){
                    boolean apply="apply".equals(mode);
                    field(13,274,"Ваша программа",210,program,s->program=s);
                    btn(13,187,274,apply?"Подать заявку":"Сохранить программу",()->{
                        if(!program.isBlank())send("cmelection "+(apply?"apply ":"program ")+program);
                        else hint="Напишите программу перед отправкой.";
                    });
                }else{
                    btn(13,187,38,"‹",()->send("cmelection menu "+(i-1))).active=i>0;
                    btn(249,187,38,"›",()->send("cmelection menu "+(i+1))).active=i+1<n;
                    String key=row(5);
                    if(key.matches("[0-9]+-[0-9]+-[a-f0-9-]{36}"))btn(57,187,186,armed?"Подтвердить голос":"Проголосовать",()->{
                        if(armed)send("cmelection ballot "+key);
                        else {armed=true;hint="Подтвердите голос за "+row(3)+".";rebuildWidgets();}
                    });
                    else btn(57,187,186,"Обновить",()->send("cmelection menu "+i));
                }
            }
            case "lab"->{
                accent=0xffe6aa73;set(row(0),"АЛХИМИЯ   /   РЕЗУЛЬТАТ",row(1));
                if(data.size()>3)text=data.subList(2,data.size()-1);
                btn(13,187,274,"Новая смесь",()->send("cmlab"));
            }
            default->{set("Игровые службы","COPIMINE","");wrap(row(0));closeOnly();}
        }
        pagination();
        if(busy)actions.forEach(b->b.active=false);
    }
    private static int nonnegative(String s){
        try{return Math.max(0,Integer.parseInt(s));}catch(NumberFormatException e){return 0;}
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+W+2,y+H+2,0xa8000000);
        g.fill(x,y,x+W,y+H,0xff1d201b);
        g.fill(x+1,y+1,x+W-1,y+42,0xff302d22);
        g.fill(x+11,y+40,x+W-11,y+41,accent);
        g.fill(x+10,y+46,x+W-10,y+131,0xff262822);
        g.fill(x+10,y+155,x+W-10,y+180,0xff27261f);
        g.text(font,fit(title,242),x+13,y+10,PAPER);
        g.text(font,fit(subtitle,270),x+13,y+27,accent);
        if(!page.equals("orders")){
            for(int i=0;i<PER_PAGE&&listPage*PER_PAGE+i<text.size();i++){
                int t=y+48+i*16;
                if((i&1)==0)g.fill(x+12,t,x+288,t+15,0xff2e3027);
                g.text(font,fit(text.get(listPage*PER_PAGE+i),260),x+17,t+4,PAPER);
            }
        }
        if(count()==0)g.text(font,page.equals("orders")?"Нечего забирать.":page.equals("bankHistory")?"Операций пока нет.":page.equals("vote")?"Нет опубликованной программы.":"Нет данных для этого раздела.",
                x+17,y+57,MUTED);
        if(count()>PER_PAGE)g.text(font,(listPage+1)+"/"+((count()-1)/PER_PAGE+1),x+224,y+139,MUTED);
        if(expiring!=null)g.text(font,secondsRemaining()==0?"Срок истёк":secondsRemaining()+" с до истечения",x+17,y+139,secondsRemaining()==0?WARN:GOLD);
        if(busy){
            boolean late=System.nanoTime()-busySince>12_000_000_000L;
            g.text(font,late?"Нет ответа • Esc, затем проверьте состояние":"Ждём ответ сервера…",x+13,y+211,late?WARN:GOLD);
        }else g.text(font,fit(hint,274),x+13,y+211,MUTED);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
