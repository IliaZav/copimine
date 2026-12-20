package me.copimine.fabric;

import java.util.*;
import static me.copimine.fabric.PlayerMenu.Action.*;
import me.copimine.fabric.PlayerMenu.Action;
import me.copimine.fabric.PlayerMenu.Args;
import com.mojang.blaze3d.platform.InputConstants;
import java.text.NumberFormat;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.platform.PlatformBlocks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;

/** A client presentation of server receipts, not an authority for balances or inventory. */
public final class ServiceScreen extends Screen {
    private static final int W=300,H=224,PER_PAGE=5;
    private static final int PAPER=0xffffefd3, MUTED=0xffbab8a6, GOLD=0xffefc579, GREEN=0xff8ad9b4, WARN=0xfff39e82;
    private static final int PLATE=0xff252521, INSET=0xff181b18, IRON=0xff514b3d, RULE=0xff42443a;
    private static final List<String> SECTIONS=List.of("Все предметы","Инструменты","Снаряжение","Талисманы");
    private final String page;
    private final PlayerMenu.Grant grant;
    private final List<String> data;
    private final boolean modern;
    private final long opened=System.nanoTime();
    private int x,y,accent=GOLD,listPage;
    private String title="",subtitle="",hint="",recipient="",amount="",withdrawAmount="",program="",chosen="";
    private List<String> text=List.of();
    private final List<ServiceCatalogFrame.Entry> catalog;
    private List<ServiceCatalogFrame.Entry> filtered=List.of();
    private ServiceCatalogFrame.Entry product;
    private List<ServiceCatalogRules.Pickup> pickups=List.of();
    private final List<Runnable> repaintRows=new ArrayList<>();
    private final Map<String,ItemStack> icons=new HashMap<>();
    private boolean noteTab;
    private EditBox finder;
    private String search="";
    private int section;
    private final List<Button> actions=new ArrayList<>();
    private boolean armed,withdrawArmed,busy;
    private long busySince;
    private Button expiring,pendingFocus;
    public ServiceScreen(Panel f){this(f,false);}
    public ServiceScreen(Panel f,boolean modern){this(f,modern,List.of());}
    public ServiceScreen(Panel f,boolean modern,List<ServiceCatalogFrame.Entry> catalog){
        super(Component.literal("CopiMine: игровые службы"));
        page=f.page();data=f.lines();this.modern=modern;this.catalog=List.copyOf(catalog);
        grant=PlayerMenuClient.take(PlayerMenu.Page.of(f));
        if(page.equals("vote"))program=row(9);
    }
    private String row(int i){return i<data.size()?data.get(i):"";}
    private String fit(String s,int width){
        return font.width(s)<=width?s:font.plainSubstrByWidth(s,Math.max(1,width-font.width("…")))+"…";
    }
    private void pending(){
        busy=true;busySince=System.nanoTime();
        actions.forEach(b->b.active=false);
        if(finder!=null)finder.setEditable(false);
    }
    private void sendStaff(String command){
        var c=minecraft.getConnection();if(c==null||busy)return;
        if(!PlayerMenuClient.staff()){hint="Откройте меню заново через игровой блок.";return;}
        if(!modern)onClose();
        else pending();
        c.sendCommand(command);
    }
    private void request(Action action,String staffCommand){request(action,PlayerMenu.None.INSTANCE,staffCommand);}
    private void request(Action action,Args args,String staffCommand){
        if(busy)return;
        if(grant!=null){
            if(PlayerMenuClient.send(grant,action,args))pending();
            else hint="Откройте меню заново через игровой блок.";
        }else sendStaff(staffCommand);
    }
    private void toBank(){
        if(grant!=null&&grant.page().service==PlayerMenu.Service.SHOP)hint="Откройте банковский терминал в мире.";
        else request(BANK_OPEN,"cmeco");
    }
    private void toShop(){
        if(grant!=null&&grant.page().service==PlayerMenu.Service.BANK)hint="Откройте прилавок лавки в мире.";
        else request(SHOP_ORDERS,"cmshop");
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
            int edge=hot?accent:active?IRON:0xff35362e;
            int face=hot?0xff3e3a2d:active?0xff302e27:0xff24251f;
            g.fill(l,t,r,b,edge);g.fill(l+1,t+1,r-1,b-1,face);
            g.fill(l+2,b-2,r-2,b-1,0xff1d201b);
            if(isFocused()&&active)g.fill(l,t+3,l+2,b-3,accent);
            String label=fit(getMessage().getString(),getWidth()-8);
            g.text(font,label,l+(getWidth()-font.width(label))/2,t+6,active?PAPER:MUTED);
        }
    }
    private EditBox field(int left,int top,int w,String label,int len,String value,java.util.function.Consumer<String> action){
        var e=addRenderableWidget(new EditBox(font,x+left,y+top,w,18,Component.literal(label)));
        e.setMaxLength(len);e.setHint(Component.literal(label));e.setValue(value);e.setResponder(action);
        e.setTextColor(PAPER);
        return e;
    }
    private void field(int left,int w,String label,int len,String value,java.util.function.Consumer<String> action){
        field(left,159,w,label,len,value,action);
    }
    private int count(){return text.size();}
    private void pagination(){
        if(count()<=PER_PAGE||catalogPage()||queuePage()||page.equals("bank"))return;
        btn(193,133,26,"‹",()->changePage(-1)).active=listPage>0;
        btn(258,133,26,"›",()->changePage(1)).active=(listPage+1)*PER_PAGE<count();
    }
    private void changePage(int delta){
        if(!busy){
            listPage=ServiceUi.pageIndex(listPage,delta,count(),PER_PAGE);
            rebuildWidgets();
        }
    }
    private boolean catalogPage(){return page.equals("catalog");}
    private boolean queuePage(){return page.equals("orders")||page.equals("orderItems");}
    private boolean enhancedQueue(){return page.equals("orderItems");}
    private static String ar(long value){return NumberFormat.getIntegerInstance(Locale.of("ru","RU")).format(value)+" AR";}
    private ItemStack icon(String id){
        return cachedStack(id,id.equals("ar_note")?EventItems.NOTE:Artifacts.ITEMS.get(id));
    }
    private ItemStack cachedStack(String id,Item item){
        ItemStack existing=icons.get(id);
        if(existing!=null)return existing;
        if(item==null||!item.builtInRegistryHolder().areComponentsBound())return ItemStack.EMPTY;
        ItemStack stack=new ItemStack(item);
        icons.put(id,stack);
        return stack;
    }
    private static int category(ServiceCatalogFrame.Entry e){
        var item=Artifacts.ITEMS.get(e.id());
        if(item==null)return 3;
        return switch(item.ability()){
            case BELL, BRIDGE, COMPASS, DIG, FARM, FOREST, HAMMER, MINER, PROSPECT, REPAIR, SHIFT, TORCH, VEIN, WIDE->1;
            case BELT, BLAST, BLINK, BOOST, CLOAK, DRAGON, DUTY, HELM, SCYTHE, TANK, TREASURY, WINGS->2;
            default->3;
        };
    }
    private void collectCatalog(){
        filtered=catalog.stream().filter(e->(section==0||section==category(e))
            &&ServiceCatalogRules.matches(e.label()+" "+e.id(),search)).toList();
        listPage=ServiceUi.pageIndex(listPage,0,filtered.size(),4);
    }
    private void showWebsite(){
        // Vanilla's external-link prompt; no action is taken in-game and no AR is debited.
        ConfirmLinkScreen.confirmLinkNow(this,ServiceCatalogRules.websiteUri(product==null?null:product.id()));
    }
    private List<String> itemHints(String item){
        var real=Artifacts.ITEMS.get(item);
        ItemStack stack=icon(item);
        if(real==null||stack.isEmpty())return List.of();
        var out=new ArrayList<String>();
        real.appendHoverText(stack,Item.TooltipContext.EMPTY,TooltipDisplay.DEFAULT,
            c->out.add(c.getString()),TooltipFlag.NORMAL);
        return out;
    }
    private void focus(Button b){pendingFocus=b;}
    private static final int SHOP_ROWS=4;
    private void shopPager(int entries,int footerY){
        btn(218,footerY,29,"‹",()->shopPage(-1)).active=listPage>0;
        btn(258,footerY,29,"›",()->shopPage(1)).active=(listPage+1)*SHOP_ROWS<entries;
    }
    private void shopPage(int step){
        if(busy)return;
        listPage=ServiceUi.pageIndex(listPage,step,catalogPage()?filtered.size():pickups.size(),SHOP_ROWS);
        if(catalogPage())repaintRows.forEach(Runnable::run);
        else rebuildWidgets();
    }
    private void returnToShop(){
        if(busy)return;
        product=null;chosen="";armed=false;
        rebuildWidgets();
        // Put keyboard focus back in the list, not on close.
        focus(shopFirst);
    }
    private Button shopFirst;
    private final class InventoryRow extends Button {
        private ItemStack stack=ItemStack.EMPTY;
        private String title="",status="";
        private boolean ready;
        InventoryRow(int top,Runnable task){
            super(x+13,y+top,274,19,Component.empty(),b->task.run(),DEFAULT_NARRATION);
        }
        void bind(String name,String right,ItemStack icon,boolean ready){
            title=name;status=right;stack=icon;this.ready=ready;
            setMessage(Component.literal(name+" "+right));
            visible=true;active=!busy;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY(),r=l+getWidth(),b=t+getHeight();
            boolean hot=active&&(isHovered()||isFocused());
            g.fill(l,t,r,b,hot?accent:RULE);
            g.fill(l+1,t+1,r-1,b-1,hot?0xff39382d:0xff242720);
            g.fill(l+2,t+1,l+21,b-1,INSET);
            if(!stack.isEmpty())g.item(stack,l+4,t+1);
            else {g.fill(l+9,t+8,l+14,t+10,IRON);}
            g.text(font,fit(title,161),l+27,t+5,PAPER);
            String right=fit(status,74);
            g.text(font,right,r-17-font.width(right),t+5,ready?GOLD:MUTED);
            g.text(font,"›",r-10,t+5,hot?accent:MUTED);
        }
    }
    private void catalogWidgets(){
        accent=GOLD;
        set("Лавка посёлка","ВИТРИНА AR","Оплата на сайте, выдача в игре.");
        btn(154,44,133,"Выдача",()->request(SHOP_ORDERS,"cmshop list"));
        collectCatalog();
        if(product!=null){
            btn(13,187,133,"К витрине",this::returnToShop);
            btn(154,187,133,"Открыть сайт",this::showWebsite).active=!icon(product.id()).isEmpty();
            return;
        }
        btn(13,68,116,SECTIONS.get(section)+"  ›",()->{
            section=(section+1)%SECTIONS.size();listPage=0;rebuildWidgets();
        });
        finder=field(136,68,151,"Название предмета",48,search,input->{
            search=input;listPage=0;collectCatalog();repaintRows.forEach(Runnable::run);
        });
        for(int i=0;i<SHOP_ROWS;i++){
            int n=i;
            var widget=addRenderableWidget(new InventoryRow(92+21*i,()->{
                int index=listPage*SHOP_ROWS+n;
                if(index>=filtered.size())return;
                product=filtered.get(index);rebuildWidgets();focus(actions.get(actions.size()-2));
            }));
            actions.add(widget);
            if(i==0)shopFirst=widget;
            repaintRows.add(()->{
                int index=listPage*SHOP_ROWS+n;
                if(index>=filtered.size()){widget.setVisible(false);widget.active=false;return;}
                var entry=filtered.get(index);
                widget.bind(entry.label(),ar(entry.price()),icon(entry.id()),true);
            });
        }
        var previous=btn(218,187,29,"‹",()->shopPage(-1));
        var next=btn(258,187,29,"›",()->shopPage(1));
        repaintRows.add(()->{previous.active=!busy&&listPage>0;next.active=!busy&&(listPage+1)*SHOP_ROWS<filtered.size();});
        repaintRows.forEach(Runnable::run);
    }
    private void queueWidgets(){
        set("Лавка посёлка","ВЫДАЧА","Заказы с сайта и снятые купюры.");
        if(enhancedQueue())btn(13,44,133,"Витрина AR",()->request(SHOP_CATALOG,"cmshop catalog"));
        else btn(13,44,133,"В банк",this::toBank);
        pickups=data.stream().map(enhancedQueue()?ServiceCatalogRules.Pickup::decode:ServiceCatalogRules.Pickup::decodeLegacy).toList();
        var selected=selectedPickup();
        if(selected!=null){
            btn(13,187,133,"К выдаче",this::returnToShop);
            var claim=btn(154,187,133,armed?"Подтвердить выдачу":"Забрать",()->{
                if(!selected.available()||!ServiceUi.order(selected.id()))return;
                if(!armed){armed=true;rebuildWidgets();focus(actions.getLast());}
                else request(SHOP_CLAIM,new PlayerMenu.Text(selected.id()),"cmshop claim "+selected.id());
            });
            claim.active=selected.available()&&ServiceUi.order(selected.id());
            return;
        }
        btn(13,187,86,"В банк",this::toBank);
        btn(105,187,97,"Обновить",()->request(SHOP_ORDERS,"cmshop list"));
        for(int i=0;i<SHOP_ROWS&&listPage*SHOP_ROWS+i<pickups.size();i++){
            var order=pickups.get(listPage*SHOP_ROWS+i);
            var widget=addRenderableWidget(new InventoryRow(68+24*i,()->{
                if(order.id().isEmpty())return;
                chosen=order.id();armed=false;rebuildWidgets();focus(actions.get(1));
            }));
            widget.bind(order.label(),order.available()?"Готово":"На сверке",icon(order.item()),order.available());
            if(order.id().isEmpty())widget.active=false;
            actions.add(widget);
            if(i==0)shopFirst=widget;
        }
        shopPager(pickups.size(),187);
    }
    private ServiceCatalogRules.Pickup selectedPickup(){
        return chosen.isEmpty()?null:pickups.stream().filter(o->o.id().equals(chosen)).findFirst().orElse(null);
    }
    private void bankWidgets(){
        accent=GREEN;set("Банк посёлка","РАСЧЁТНЫЙ ТЕРМИНАЛ",noteTab?"1 АР в руке = 1 АР на счёте. Без комиссии.":"Перевод сначала откроет окно проверки.");
        btn(13,107,81,noteTab?"Перевод":"Купюры",()->{noteTab=!noteTab;hint="";rebuildWidgets();focus(actions.getFirst());});
        btn(100,107,60,"История",()->request(BANK_HISTORY,"cmeco history"));
        btn(166,107,48,"Топ",()->request(BANK_TOP,"cmeco top"));
        btn(220,107,67,"Лавка",this::toShop);
        if(noteTab){
            field(159,153,128,"Сумма АР",7,withdrawAmount,v->withdrawAmount=v);
            btn(13,152,133,"Забрать купюру",()->{
                if(grant==null){hint="Откройте банковский терминал в мире.";return;}
                request(BANK_PICKUP,"");
            });
            btn(13,187,133,"Внести из руки",()->request(BANK_DEPOSIT,"cmeco deposit"));
            btn(154,187,133,"Проверить снятие",()->{
                if(ServiceUi.amount(withdrawAmount,1_000_000L))
                    request(BANK_WITHDRAW,new PlayerMenu.Amount(Long.parseLong(withdrawAmount)),"cmeco withdraw "+withdrawAmount);
                else hint="Сумма снятия: от 1 до 1 000 000 AR.";
            });
        }else{
            var playerName=field(13,153,141,"Ник игрока",16,recipient,v->recipient=v);
            btn(251,129,36,"›",()->{
                var connection=minecraft.getConnection();
                if(connection==null||minecraft.player==null)return;
                var names=connection.getOnlinePlayers().stream().map(p->p.getProfile())
                    .filter(p->!p.id().equals(minecraft.player.getUUID()))
                    .map(p->p.name()).filter(ServiceUi::nickname).sorted(String.CASE_INSENSITIVE_ORDER).toList();
                if(names.isEmpty()){hint="Других игроков в сети нет. Введите ник.";return;}
                playerName.setValue(names.get((names.indexOf(recipient)+1)%names.size()));
                hint="Получатель из списка игроков. Сверьте ник.";
            }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Следующий игрок онлайн")));
            field(160,153,127,"Сумма AR",10,amount,v->amount=v);
            btn(13,187,133,"Внести из руки",()->request(BANK_DEPOSIT,"cmeco deposit"));
            btn(154,187,133,"Проверить перевод",()->{
                if(!ServiceUi.nickname(recipient)||!ServiceUi.amount(amount,1_000_000_000L)){
                    hint="Нужны ник и сумма от 1 до 1 000 000 000 AR.";return;
                }
                request(BANK_DRAFT,new PlayerMenu.Transfer(recipient,Long.parseLong(amount)),"cmeco payname "+recipient+" "+amount);
            });
        }
    }
    private void nav(String left,String right,Runnable a,Runnable b){
        btn(13,187,133,left,a);btn(154,187,133,right,b);
    }
    private void closeOnly(){btn(13,187,274,"Закрыть",this::onClose);}
    private void set(String t,String s,String h){title=t;subtitle=s;hint=h;}
    private void wrap(String s){text=ServiceUi.wrap(s,120,v->font.plainSubstrByWidth(v,252));}
    private Button confirmation(String label,Action action,String command,String token){
        Button button=btn(154,187,133,label,()->{
            if(secondsRemaining()<=0||!ServiceUi.token(token))return;
            if(action==null)sendStaff(command+token);
            else request(action,new PlayerMenu.Token(UUID.fromString(token)),command+token);
        });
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
        if(pendingFocus!=null){
            Button target=pendingFocus;pendingFocus=null;
            if(target.active&&target.isVisible()&&children().contains(target))setInitialFocus(target);
        }
        if(expiring!=null&&secondsRemaining()==0)expiring.active=false;
    }
    @Override protected void init(){
        x=(width-W)/2;y=(height-H)/2;actions.clear();text=List.of();expiring=null;
        repaintRows.clear();finder=null;shopFirst=null;pendingFocus=null;
        Button close=btn(264,11,23,"×",this::onClose);actions.remove(close);
        switch(page){
            case "bank"->bankWidgets();
            case "catalog"->catalogWidgets();
            case "cash"->{
                set("Снять "+row(0),"БАНК   /   ПОДТВЕРЖДЕНИЕ","Купюра поступит в свободный слот инвентаря.");
                text=List.of("Списание со счёта: "+row(0),"Номинал купюры: "+row(0),"Комиссия: 0 АР.");
                btn(13,187,133,"В банк",this::toBank);
                confirmation("Подтвердить",BANK_CASH,"cmeco cash ",row(1));
            }
            case "orders","orderItems"->queueWidgets();
            case "shop"->{
                set("Лавка посёлка","ВЫДАЧА ПОКУПОК И КУПЮР","Лавка выдаёт предметы, заказанные на сайте.");
                text=data;
                btn(13,133,70,"В банк",this::toBank);
                nav("Обновить","Забрать следующий",this::toShop,()->sendStaff("cmshop claim"));
                actions.getLast().active=data.stream().anyMatch(s->!s.startsWith("Покупок к получению")&&!s.startsWith("Нужна сверка"));
            }
            case "bankHistory","bankTop"->{
                set(page.equals("bankHistory")?"История AR":"Счета посёлка","БАНК   /   "+(page.equals("bankHistory")?"ПОСЛЕДНИЕ ОПЕРАЦИИ":"ТОП БАЛАНСОВ"),
                    page.equals("bankHistory")?"Справа указан остаток после операции.":"Показаны только активные счета.");
                text=data;nav("В банк","Обновить",this::toBank,()->request(page.equals("bankHistory")?BANK_HISTORY:BANK_TOP,page.equals("bankHistory")?"cmeco history":"cmeco top"));
            }
            case "issue","confirm"->{
                boolean admin=page.equals("issue");
                boolean debit=admin&&row(1).startsWith("-");
                accent=debit?WARN:GREEN;
                set(admin?(debit?"Списание AR":"Начисление AR"):"Подтвердить перевод",admin?"АДМИНИСТРИРОВАНИЕ СЧЁТА":"БАНК   /   ПЕРЕВОД",
                    admin?"Изменение останется в журнале.":"Подтвердите только если ник и сумма верны.");
                text=admin?List.of("Игрок  "+row(0),"Изменение  "+row(1)+" AR","UUID  "+row(3)):
                    List.of("Получатель  "+row(0),"К списанию  "+row(1)+" AR");
                btn(13,187,133,"Отмена",admin?this::onClose:this::toBank);
                confirmation(admin?(debit?"Списать":"Начислить"):"Перевести",admin?null:BANK_CONFIRM,admin?"cmeco approve ":"cmeco confirm ",row(2));
            }
            case "bankCashReceipt"->{
                accent=GREEN;set("Купюра выдана","БАНК   /   КВИТАНЦИЯ","Передайте купюру игроку или внесите её в банк.");
                String id=row(1);
                text=List.of("Номинал   "+row(0),"Выдача   "+id);
                nav("В банк","Копировать номер",this::toBank,
                    ()->{if(!id.isEmpty()){minecraft.keyboardHandler.setClipboard(id);hint="Номер скопирован."; }});
            }
            case "receipt","pickupReceipt"->{
                boolean bank=page.equals("receipt");accent=GREEN;
                set(bank?"Перевод принят":"Предмет получен",bank?"БАНК   /   КВИТАНЦИЯ":"ЛАВКА   /   КВИТАНЦИЯ","Номер можно скопировать для проверки.");
                String id=row(bank?0:1);
                text=bank?List.of("Получатель  "+row(1),"Сумма  "+row(2)+" AR","Операция  "+id):List.of(row(0),"Выдача  "+id);
                nav(bank?"В банк":"В лавку","Копировать номер",bank?this::toBank:this::toShop,
                    ()->{if(!id.isEmpty()){minecraft.keyboardHandler.setClipboard(id);hint="Номер скопирован."; }});
            }
            case "serviceNotice"->{
                accent=GOLD;set("Ответ службы","БАНК И ЛАВКА","Если результат не ясен, проверьте историю перед повтором.");
                wrap(row(1));
                if(row(0).equals("admin"))closeOnly();
                else nav("В банк","В лавку",this::toBank,this::toShop);
            }
            case "vote"->{
                accent=0xffd0adfa;
                int i=nonnegative(row(1)),n=nonnegative(row(2));
                set(n>0?row(3):"Выборы посёлка",row(0)+(n>0?"  •  "+(i+1)+" / "+n:""),
                    row(6).isBlank()?(n>0?"Листайте кандидатов по карточкам.":"Список кандидатов пока пуст."):row(6));
                if(!row(10).isBlank())hint=row(10);
                if(!row(4).isBlank())wrap(row(4).replaceAll("[\\p{Cntrl}§]"," "));
                if(!row(12).isBlank()){
                    var withTally=new ArrayList<String>();withTally.add(row(12));withTally.addAll(text);text=withTally;
                }
                btn(13,133,67,"Итоги",()->request(ELECTION_RESULTS,"cmelection results"));
                if(row(11).equals("1"))btn(87,133,101,withdrawArmed?"Подтвердить":"Снять заявку",()->{
                    if(withdrawArmed)request(ELECTION_WITHDRAW,"cmelection withdraw");
                    else {withdrawArmed=true;rebuildWidgets();hint="Подтвердите снятие заявки.";}
                });
                String mode=modern?row(8):switch(row(7)){case "APPLICATIONS"->"apply";case "CAMPAIGN"->"edit";default->"browse";};
                if("apply".equals(mode)||"edit".equals(mode)){
                    boolean apply="apply".equals(mode);
                    boolean law=row(7).equals("PRESIDENT");
                    field(13,274,law?"Заголовок | текст закона":"Ваша программа",law?415:800,program,s->{program=s;armed=false;});
                    btn(13,187,274,law?"Передать закон комиссии":apply?"Подать заявку":"Сохранить программу",()->{
                        if(law){
                            int bar=program.indexOf('|');
                            if(bar<1||program.substring(0,bar).strip().length()<4||program.substring(0,bar).strip().length()>50
                              ||program.substring(bar+1).strip().length()<10||program.substring(bar+1).strip().length()>360){
                                hint="Заголовок 4–50 букв | текст 10–360 знаков.";return;
                            }
                            if(!armed){armed=true;hint="Проверьте текст и нажмите ещё раз.";return;}
                        }
                        if(program.isBlank()){hint="Напишите программу перед отправкой.";return;}
                        try{
                            request(apply?ELECTION_APPLY:ELECTION_PROGRAM,new PlayerMenu.Text(program),
                                "cmelection "+(apply?"apply ":"program ")+program);
                        }catch(IllegalArgumentException ex){hint="Используйте обычный текст, не больше 800 символов.";}
                    });
                }else{
                    btn(13,187,38,"‹",()->browse(i-1)).active=i>0;
                    btn(249,187,38,"›",()->browse(i+1)).active=i+1<n;
                    String key=row(5);
                    if(key.matches("[0-9]+-[0-9]+-[a-f0-9-]{36}"))btn(57,187,186,armed?"За "+row(3)+"?":"Опустить бюллетень",()->{
                        if(armed)request(ELECTION_BALLOT,new PlayerMenu.Text(key),"cmelection ballot "+key);
                        else {armed=true;rebuildWidgets();hint="Подтвердите голос за "+row(3)+".";}
                    });
                    else btn(57,187,186,"Обновить",()->browse(i));
                }
            }
            case "offline"->{accent=WARN;set("Служба недоступна","COPIMINE","Повторите запрос позже.");wrap(row(0));closeOnly();}
            case "lab"->{
                accent=0xffe6aa73;set(row(0),"АЛХИМИЯ   /   РЕЗУЛЬТАТ",row(1));
                if(data.size()>3)text=data.subList(2,data.size()-1);
                btn(13,187,274,"Новая смесь",()->request(LAB_OPEN,"cmlab"));
            }
            default->{set("Игровые службы","COPIMINE","");wrap(row(0));closeOnly();}
        }
        pagination();
        if(busy)actions.forEach(b->b.active=false);
    }
    private void browse(int i){
        if(i>=0&&i<=10000)request(ELECTION_BROWSE,new PlayerMenu.Index(i),"cmelection menu "+i);
    }
    private static int nonnegative(String s){
        try{return Math.max(0,Integer.parseInt(s));}catch(NumberFormatException e){return 0;}
    }
    private void frame(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+W+2,y+H+2,0xa8000000);
        g.fill(x,y,x+W,y+H,0xff111410);
        g.fill(x+1,y+1,x+W-1,y+H-1,IRON);
        g.fill(x+2,y+2,x+W-2,y+H-2,PLATE);
        g.fill(x+3,y+3,x+W-3,y+42,0xff302c23);
        g.fill(x+13,y+38,x+W-13,y+39,RULE);
        g.fill(x+13,y+38,x+41,y+39,accent);
        for(int dx:new int[]{5,W-8})for(int dy:new int[]{5,H-8}){
            g.fill(x+dx,y+dy,x+dx+3,y+dy+3,0xff8a7651);
            g.fill(x+dx+1,y+dy+1,x+dx+3,y+dy+3,0xff4c4536);
        }
        g.text(font,fit(title,242),x+13,y+10,PAPER);
        g.text(font,fit(subtitle,270),x+13,y+26,accent);
    }
    private void bankDraw(GuiGraphicsExtractor g){
        g.fill(x+13,y+46,x+287,y+99,RULE);
        g.fill(x+14,y+47,x+286,y+98,INSET);
        boolean frozen=row(0).contains("заморожен"),known=!row(0).isBlank();
        String balance=known?row(0).split(" • ",2)[0]:"Нет ответа";
        g.fill(x+20,y+52,x+46,y+78,0xff30312a);
        g.item(cachedStack("service.bank_terminal",PlatformBlocks.item("bank_terminal")),x+25,y+57);
        g.text(font,"Баланс счёта",x+53,y+54,MUTED);
        g.text(font,fit(balance,145),x+53,y+68,known&&!frozen?GREEN:PAPER);
        String state=frozen?"Заморожен":known?"Активен":"Нет данных";
        g.fill(x+265-font.width(state),y+57,x+268-font.width(state),y+60,frozen?WARN:known?GREEN:MUTED);
        g.text(font,state,x+272-font.width(state),y+54,frozen?WARN:MUTED);
        g.fill(x+20,y+80,x+280,y+81,RULE);
        if(!row(1).isBlank())g.text(font,fit(row(1),259),x+20,y+85,PAPER);
        g.text(font,noteTab?"Снять купюру":"Перевод игроку",x+13,y+132,GOLD);
        if(noteTab){
            var waiting=row(2);
            if(waiting.matches("[0-9]{1,19}")&&!waiting.equals("0"))
                g.text(font,fit("Готовых купюр: "+waiting,133),x+13,y+175,MUTED);
        }else{
            g.text(font,"Получатель",x+13,y+143,PAPER);
            if(!recipient.isBlank()&&ServiceUi.nickname(recipient)&&ServiceUi.amount(amount,1_000_000_000L))
                g.text(font,fit(recipient+"  ←  "+amount+" AR",266),x+14,y+175,GREEN);
        }
        g.text(font,noteTab?"Сумма снятия":"Сумма перевода",x+(noteTab?159:160),y+143,PAPER);
    }
    private void tab(GuiGraphicsExtractor g,int left,String label){
        g.fill(x+left,y+44,x+left+133,y+63,0xff3a3528);
        g.fill(x+left,y+61,x+left+133,y+63,GOLD);
        g.text(font,label,x+left+(133-font.width(label))/2,y+50,PAPER);
    }
    private void detail(GuiGraphicsExtractor g,String name,ItemStack icon,String status,boolean good,List<String> lines){
        g.fill(x+13,y+68,x+287,y+178,RULE);
        g.fill(x+14,y+69,x+286,y+177,INSET);
        g.fill(x+21,y+76,x+50,y+105,IRON);
        g.fill(x+22,y+77,x+49,y+104,0xff282822);
        if(!icon.isEmpty())g.item(icon,x+27,y+82);
        var names=ServiceUi.wrap(name,2,v->font.plainSubstrByWidth(v,214));
        for(int i=0;i<names.size();i++)g.text(font,fit(names.get(i),214),x+58,y+79+i*11,PAPER);
        g.text(font,fit(status,214),x+58,y+102,good?GOLD:WARN);
        g.fill(x+21,y+115,x+279,y+116,RULE);
        int dy=122;
        for(String paragraph:lines){
            var wrapped=ServiceUi.wrap(paragraph,5,v->font.plainSubstrByWidth(v,256));
            for(String line:wrapped){
                if(dy>166)return;
                g.text(font,line,x+22,y+dy,MUTED);dy+=11;
            }
        }
    }
    private void shopDraw(GuiGraphicsExtractor g){
        if(catalogPage()){
            tab(g,13,"Витрина AR");
            if(product!=null){
                ItemStack stack=icon(product.id());
                var lines=new ArrayList<>(itemHints(product.id()));
                if(stack.isEmpty())lines.add("Предмет не распознан этой версией мода.");
                else lines.add("Доступность и итоговая цена уточняются на сайте.");
                lines.add("Забрать можно во вкладке «Выдача».");
                detail(g,product.label(),stack,ar(product.price()),!stack.isEmpty(),lines);
            }else{
                g.text(font,filtered.size()+" из "+catalog.size(),x+13,y+193,MUTED);
                if(filtered.isEmpty())g.text(font,catalog.isEmpty()?"Нет предложений":"Ничего не найдено",x+20,y+108,PAPER);
            }
        }else{
            tab(g,154,"Выдача");
            var selected=selectedPickup();
            if(selected!=null){
                boolean note=selected.item().equals("ar_note");
                detail(g,selected.label(),icon(selected.item()),selected.available()?"Готово к выдаче":"Нужна сверка",
                    selected.available(),selected.available()?List.of(note?"Снятые AR выдаются одной купюрой.":"Заказ уже оплачен. Здесь ничего не спишется.",
                        "Освободите один слот в инвентаре.",armed?"Подтвердите получение этого предмета.":"После выдачи появится номер квитанции."):
                        List.of("Запись не потеряна, но выдача пока недоступна.","Проверьте статус заказа на сайте."));
            }else if(pickups.isEmpty())g.text(font,"Нет покупок и купюр к выдаче.",x+20,y+82,PAPER);
        }
        if(product==null&&selectedPickup()==null){
            int n=catalogPage()?filtered.size():pickups.size();
            if(n>0)g.text(font,(listPage+1)+"/"+((n-1)/SHOP_ROWS+1),x+244,y+176,MUTED);
        }
    }
    @Override public boolean keyPressed(KeyEvent event){
        if(event.key()==InputConstants.KEY_ESCAPE&&!busy&&(product!=null||selectedPickup()!=null)){returnToShop();return true;}
        return super.keyPressed(event);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        frame(g);
        if(page.equals("bank"))bankDraw(g);
        else if(catalogPage()||queuePage())shopDraw(g);
        else{
            g.fill(x+13,y+46,x+287,y+130,INSET);
            for(int i=0;i<PER_PAGE&&listPage*PER_PAGE+i<text.size();i++){
                int t=y+48+i*16;
                if((i&1)==0)g.fill(x+14,t,x+286,t+15,0xff262820);
                g.text(font,fit(text.get(listPage*PER_PAGE+i),260),x+19,t+4,PAPER);
            }
            if(count()==0)g.text(font,page.equals("bankHistory")?"Операций пока нет.":page.equals("vote")?"Нет опубликованной программы.":"Нет данных для этого раздела.",
                    x+19,y+57,MUTED);
            if(count()>PER_PAGE)g.text(font,(listPage+1)+"/"+((count()-1)/PER_PAGE+1),x+224,y+139,MUTED);
            if(expiring!=null)g.text(font,secondsRemaining()==0?"Срок истёк":secondsRemaining()+" с до истечения",x+19,y+139,secondsRemaining()==0?WARN:GOLD);
        }
        g.fill(x+13,y+209,x+287,y+210,RULE);
        if(busy){
            boolean late=System.nanoTime()-busySince>12_000_000_000L;
            g.text(font,late?"Нет ответа: Esc, затем проверьте историю.":"Ждём ответ сервера…",x+13,y+213,late?WARN:GOLD);
        }else g.text(font,fit(hint,274),x+13,y+213,MUTED);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
