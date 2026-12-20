package me.copimine.fabric;

import java.util.*;
import me.copimine.fabric.narcotics.AlchemyIngredient;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Inventory slots only. Formula matching and input consumption run on the server. */
final class LabScreen extends Screen {
    private final List<String> data;
    private final boolean choose;
    private final PlayerMenu.Grant grant;
    private final LinkedHashMap<Integer,String> slots=new LinkedHashMap<>();
    private final List<Cell> cells=new ArrayList<>();
    private final long opened=System.nanoTime();
    private int x,y;
    private boolean sent;
    private long sentAt;
    private Button refresh;
    private Button start;
    LabScreen(Panel p){
        super(Component.literal("Лаборатория"));
        choose=p.page().equals("recipes");data=p.lines();
        grant=PlayerMenuClient.take(choose?PlayerMenu.Page.LAB_SELECT:PlayerMenu.Page.LAB_PLAY);
    }
    boolean selecting(){return choose;}
    private boolean transportAvailable(){return grant!=null||PlayerMenuClient.staff();}
    private void send(PlayerMenu.Action action,PlayerMenu.Args args,String legacy){
        // The estimate is UI only. Step validity uses authoritative game time.
        if(sent||minecraft.getConnection()==null)return;
        if(grant!=null){
            if(!PlayerMenuClient.send(grant,action,args))return;
        }else{
            if(!PlayerMenuClient.staff())return;
            minecraft.getConnection().sendCommand(legacy);
            if(choose)onClose();
        }
        sent=true;sentAt=System.nanoTime();
    }
    private ItemStack item(int slot){
        return minecraft.player==null?ItemStack.EMPTY:minecraft.player.getInventory().getItem(slot);
    }
    private void pick(int slot){
        if(slots.remove(slot)==null && slots.size()<6){
            String key=AlchemyIngredient.key(item(slot));
            if(!key.isEmpty()&&!slots.containsValue(key))slots.put(slot,key);
        }
        start.active=transportAvailable()&&!sent&&validSelection();
    }
    private boolean validSelection(){
        return minecraft.player!=null&&slots.size()>=3&&slots.entrySet().stream()
            .allMatch(e->e.getValue().equals(AlchemyIngredient.key(item(e.getKey()))));
    }
    private final List<Button> sealActions=new ArrayList<>();
    private boolean refreshReady(){return transportAvailable()&&!sent;}
    private void requestRefresh(){
        // A grant belongs to one view only. For a lost response reopen the actual block.
        if(grant!=null){
            send(PlayerMenu.Action.LAB_REFRESH,PlayerMenu.None.INSTANCE,"");
        }else if(PlayerMenuClient.staff()){
            var connection=minecraft.getConnection();
            if(connection!=null){onClose();connection.sendCommand("cmlab");}
        }
    }
    @Override public void tick(){
        super.tick();
        if(choose&&start!=null){
            slots.entrySet().removeIf(e->!e.getValue().equals(AlchemyIngredient.key(item(e.getKey()))));
            cells.forEach(Cell::refreshItem);
            start.active=transportAvailable()&&!sent&&validSelection();
        }
        if(sent)sealActions.forEach(b->b.active=false);
        if(refresh!=null)refresh.active=refreshReady();
    }
    private final class Cell extends Button {
        private final int slot;
        private Component contents;
        Cell(int l,int t,int slot){
            super(l,t,21,21,Component.literal("Слот "+(slot+1)),b->pick(slot),DEFAULT_NARRATION);
            this.slot=slot;
            refreshItem();
        }
        void refreshItem(){
            var stack=item(slot);
            active=slots.containsKey(slot)||!AlchemyIngredient.key(stack).isEmpty();
            var next=stack.isEmpty()?null:stack.getHoverName();
            if(!Objects.equals(contents,next)){
                contents=next;
                setTooltip(next==null?null:Tooltip.create(next));
            }
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY();
            g.fill(l,t,l+21,t+21,slots.containsKey(slot)?0xff64e2c0:isHovered()?0xffdba966:0xff403956);
            g.fill(l+1,t+1,l+20,t+20,slots.containsKey(slot)?0xff1a514f:0xff191627);
            var stack=item(slot);
            if(!stack.isEmpty()){g.item(stack,l+2,t+2);g.itemDecorations(font,stack,l+2,t+2);}
        }
    }
    @Override protected void init(){
        x=(width-302)/2;y=(height-212)/2;sealActions.clear();cells.clear();refresh=null;
        if(choose){
            for(int i=0;i<36;i++)cells.add(addRenderableWidget(new Cell(x+12+i%9*23,y+66+i/9*23+(i>=27?4:0),(i+9)%36)));
            start=addRenderableWidget(Button.builder(Component.literal("Начать варку"),b->{
                if(!validSelection())return;
                String list=String.join("_",slots.keySet().stream().map(String::valueOf).toList());
                send(PlayerMenu.Action.LAB_START,new PlayerMenu.LabStart(List.copyOf(slots.keySet()),data.getFirst()),
                    "cmlab start "+list+" "+data.getFirst());
            }).bounds(x+12,y+180,144,21).build());
            start.active=transportAvailable()&&!sent&&validSelection();
            addRenderableWidget(Button.builder(Component.literal("Сброс"),b->{slots.clear();start.active=false;})
                .bounds(x+160,y+180,60,21).build());
            refresh=addRenderableWidget(Button.builder(Component.literal("Обновить"),b->requestRefresh())
                .bounds(x+224,y+180,66,21).build());
            refresh.active=refreshReady();
        }else {for(int i=0;i<4;i++){
            int action=i;
            var b=Button.builder(Component.literal(List.of("+1","+3","Остудить","Стабилиз.").get(i)),ignored->
                send(PlayerMenu.Action.LAB_STEP,new PlayerMenu.LabStep(UUID.fromString(data.get(9)),action),
                    "cmlab step "+data.get(9)+" "+action)).bounds(x+11+71*i,y+161,67,20).build();
            b.setTooltip(Tooltip.create(Component.literal(List.of("Шаг, +4 тепла","Рывок, +12 тепла","−24 тепла, −3 устойчивости","−9 тепла, +18 устойчивости").get(i))));
            addRenderableWidget(b);sealActions.add(b);b.active=transportAvailable()&&!sent;
        }
            refresh=addRenderableWidget(Button.builder(Component.literal("Обновить"),b->requestRefresh())
                .bounds(x+211,y+184,77,18).build());
            refresh.active=refreshReady();
        }
    }
    private String waiting(){
        return System.nanoTime()-sentAt<2_000_000_000L?"Ответ сервера…":"Нет ответа · Esc, затем ПКМ";
    }
    private int n(int i){return Integer.parseInt(data.get(i));}
    private void bar(GuiGraphicsExtractor g,String label,int value,int top,int color){
        g.text(font,label,x+148,y+top,0xffded8ed);
        g.text(font,value+"%",x+262,y+top,color);
        g.fill(x+148,y+top+11,x+289,y+top+16,0xff0a0813);
        g.fill(x+148,y+top+11,x+148+141*Math.clamp(value,0,100)/100,y+top+16,color);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-2,y-2,x+304,y+214,0xff765542);g.fill(x,y,x+302,y+212,0xff1d201b);
        g.fill(x+2,y+2,x+300,y+24,0xff302d22);
        g.text(font,choose?"ЛАБОРАТОРИЯ    /    СМЕСЬ":"АЛХИМИЯ   /   ПЕЧАТЬ "+(n(0)+1),x+12,y+9,0xffffd689);
        if(choose){
            g.text(font,"Выберите 3–6 разных ингредиентов.",x+12,y+32,0xffe6dcef);
            if(transportAvailable()&&!sent)g.text(font,"Только обычные предметы. Спишется по 1.",x+12,y+46,0xffb7adce);
            int k=0;
            for(int i=0;i<6;i++){
                int l=x+230+i%2*28,t=y+71+i/2*28;
                g.fill(l,t,l+24,t+24,0xff584361);g.fill(l+1,t+1,l+23,t+23,0xff271d39);
            }
            for(int slot:slots.keySet()){g.item(item(slot),x+234+k%2*28,y+75+k/2*28);k++;}
            g.text(font,k+" / 6",x+230,y+157,k<3?0xffefac51:0xff7fe4c8);
            for(int i=0;i<6;i++)g.fill(x+229+9*i,y+169,x+236+9*i,y+172,
                    i<k?0xff7fe4c8:i<3?0xff9f7547:0xff4c455f);
            if(!transportAvailable()||sent){
                String info=!transportAvailable()?"ПКМ по котлу, чтобы открыть смесь.":waiting();
                g.text(font,info,x+12,y+46,0xfff39e82);
            }
        }else{
            long ms=(System.nanoTime()-opened)/1000000;
            long left=Math.max(0,(n(7)*50L-ms+999)/1000);
            
            g.text(font,left+" с",x+251,y+9,left<10?0xffff815a:0xfff0d7b1);
            for(int i=0;i<4;i++){
                int l=x+145+25*i;
                g.fill(l,y+6,l+19,y+19,i==n(0)?0xff856841:0xff544b3e);
                g.fill(l+1,y+7,l+18,y+18,i<n(0)?0xff3d6354:i==n(0)?0xff453625:0xff292722);
                g.text(font,String.valueOf(i+1),l+7,y+8,i<n(0)?0xffa4d5ba:i==n(0)?0xffffd689:0xffa8a195);
            }
            g.text(font,"Совместите золотую стрелку с мятной руной.",x+12,y+31,0xffd6c6e7);
            for(int i=0;i<7;i++){
                double angle=i*Math.PI*2/7-Math.PI/2;
                int l=x+71+(int)Math.round(Math.cos(angle)*44),t=y+100+(int)Math.round(Math.sin(angle)*44);
                int color=i==n(2)?0xff65fdd1:0xff594871;
                g.fill(l-10,t-10,l+10,t+10,color);
                g.fill(l-8,t-8,l+8,t+8,i==n(2)?0xff1f675e:0xff201a33);
                g.text(font,""+i,l-3,t-4,0xffffffff);
                if(i==n(1))for(int j=3;j<=32;j++){
                    int px=x+71+(int)(Math.cos(angle)*j),py=y+100+(int)(Math.sin(angle)*j);
                    g.fill(px-1,py-1,px+2,py+2,0xffffcf73);
                }
            }
            g.fill(x+67,y+96,x+76,y+105,0xfff7ce80);
            bar(g,"Нагрев",n(3),52,n(3)>88?0xffff6757:0xffefac51);
            int lower=Math.max(0,n(8)-10),upper=Math.min(100,n(8)+10);
            for(int edge:new int[]{lower,upper}){
                int mark=x+148+141*edge/100;
                g.fill(mark,y+61,mark+2,y+71,0xfffcf4cb);
            }
            bar(g,"Устойчивость",n(4),77,0xff67e4c4);
            bar(g,"Качество",n(5),102,0xffc48bff);
            g.text(font,"Запас ходов   "+n(6),x+148,y+130,0xfff7d29d);
            String help=!transportAvailable()?"ПКМ по котлу для продолжения":sent?waiting():left==0?"Сверьте оставшееся время":
                n(3)>88?"Перегрев близко: остудите":
                n(4)<25?"Мало устойчивости: стабилизируйте":
                "Бонус при "+lower+"–"+upper+"% нагрева";
            g.text(font,font.plainSubstrByWidth(help,191),x+14,y+189,0xffffce8c);
            int mx=g.mouseX(),my=g.mouseY();
            if(!sent&&my>=y+161&&my<y+181&&mx>=x+11&&mx<x+295){
                int pick=(mx-x-11)/71;
                int heat=Math.clamp(n(3)+switch(pick){case 0->4;case 1->12;case 2->-24;default->-9;},0,100);
                int mark=x+148+141*heat/100;
                g.fill(mark-1,y+60,mark+2,y+72,heat>88?0xffff6757:0xff7ce5ff);
                if(pick<2){
                    int next=(n(1)+(pick==0?1:3))%7;
                    double angle=next*Math.PI*2/7-Math.PI/2;
                    int l=x+71+(int)Math.round(Math.cos(angle)*44),t=y+100+(int)Math.round(Math.sin(angle)*44);
                    g.fill(l-7,t+6,l+8,t+9,0xff7ce5ff);
                }
            }
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
