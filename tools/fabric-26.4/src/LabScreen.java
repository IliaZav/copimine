package me.copimine.fabric;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Inventory slots only. Formula matching and input consumption run on the server. */
final class LabScreen extends Screen {
    private final List<String> data;
    private final boolean choose;
    private final LinkedHashSet<Integer> slots=new LinkedHashSet<>();
    private final long opened=System.nanoTime();
    private int x,y;
    private boolean sent;
    private long sentAt;
    private Button refresh;
    private Button start;
    LabScreen(Panel p){
        super(Component.literal("Лаборатория"));
        choose=p.page().equals("recipes");data=p.lines();
    }
    boolean selecting(){return choose;}
    private void send(String command){
        if(sent||expired()||minecraft.getConnection()==null)return;
        sent=true;sentAt=System.nanoTime();
        minecraft.getConnection().sendCommand(command);
        if(choose)onClose();
    }
    private void pick(int slot){
        if(!slots.remove(slot)&&slots.size()<6)slots.add(slot);
        start.active=validSelection();
    }
    private boolean validSelection(){
        if(minecraft.player==null||slots.size()<3)return false;
        var ingredients=new ArrayList<net.minecraft.world.item.ItemStack>();
        for(int slot:slots){
            var stack=minecraft.player.getInventory().getItem(slot);
            if(stack.isEmpty()||stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                    ||ingredients.stream().anyMatch(old->net.minecraft.world.item.ItemStack.isSameItemSameComponents(old,stack)))
                return false;
            ingredients.add(stack);
        }
        return true;
    }
    private final List<Button> sealActions=new ArrayList<>();
    private boolean expired(){return !choose&&(System.nanoTime()-opened)/1_000_000L>=n(7)*50L;}
    @Override public void tick(){
        super.tick();
        if(choose&&start!=null)start.active=!sent&&validSelection();
        if(expired()||sent)sealActions.forEach(b->b.active=false);
        if(refresh!=null)refresh.active=expired()||(sent&&System.nanoTime()-sentAt>=2_000_000_000L);
    }
    private final class Cell extends Button {
        private final int slot;
        Cell(int l,int t,int slot){
            super(l,t,21,21,Component.literal("Слот "+(slot+1)),b->pick(slot),DEFAULT_NARRATION);
            this.slot=slot;
            var stack=minecraft.player.getInventory().getItem(slot);
            active=!stack.isEmpty();
            if(active)setTooltip(Tooltip.create(stack.getHoverName()));
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int l=getX(),t=getY();
            g.fill(l,t,l+21,t+21,slots.contains(slot)?0xff64e2c0:isHovered()?0xffdba966:0xff403956);
            g.fill(l+1,t+1,l+20,t+20,slots.contains(slot)?0xff1a514f:0xff191627);
            var stack=minecraft.player.getInventory().getItem(slot);
            if(!stack.isEmpty()){g.item(stack,l+2,t+2);g.itemDecorations(font,stack,l+2,t+2);}
        }
    }
    @Override protected void init(){
        x=(width-302)/2;y=(height-212)/2;sealActions.clear();refresh=null;
        if(choose){
            for(int i=0;i<36;i++)addRenderableWidget(new Cell(x+12+i%9*23,y+66+i/9*23+(i>=27?4:0),(i+9)%36));
            start=addRenderableWidget(Button.builder(Component.literal("Начать варку"),b->{
                if(!validSelection())return;
                String list=String.join("_",slots.stream().map(String::valueOf).toList());
                send("cmlab start "+list+" "+data.getFirst());
            }).bounds(x+12,y+180,202,21).build());
            start.active=validSelection();
            addRenderableWidget(Button.builder(Component.literal("Сброс"),b->{slots.clear();start.active=false;})
                .bounds(x+221,y+180,69,21).build());
        }else {for(int i=0;i<4;i++){
            int action=i;
            var b=Button.builder(Component.literal(List.of("+1","+3","Сброс","Стаб.").get(i)),ignored->
                send("cmlab step "+data.getLast()+" "+action)).bounds(x+11+71*i,y+161,67,20).build();
            b.setTooltip(Tooltip.create(Component.literal(List.of("Шаг, +4 тепла","Рывок, +12 тепла","−24 тепла, −3 устойчивости","−9 тепла, +18 устойчивости").get(i))));
            addRenderableWidget(b);sealActions.add(b);b.active=!expired()&&!sent;
        }
            refresh=addRenderableWidget(Button.builder(Component.literal("Обновить"),b->{
                var connection=minecraft.getConnection();
                if(connection!=null){onClose();connection.sendCommand("cmlab");}
            }).bounds(x+211,y+184,77,18).build());
            refresh.active=expired()||(sent&&System.nanoTime()-sentAt>=2_000_000_000L);
        }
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
        g.text(font,choose?"ЛАБОРАТОРИЯ    /    СМЕСЬ":"ЛАБОРАТОРИЯ    /    ПЕЧАТЬ "+(n(0)+1)+" из 4",x+12,y+9,0xffffd689);
        if(choose){
            g.text(font,"Выберите 3–6 разных ингредиентов.",x+12,y+32,0xffe6dcef);
            g.text(font,"Спишется по 1 предмету. Котёл нужен полный.",x+12,y+46,0xffb7adce);
            int k=0;
            for(int i=0;i<6;i++){
                int l=x+230+i%2*28,t=y+71+i/2*28;
                g.fill(l,t,l+24,t+24,0xff584361);g.fill(l+1,t+1,l+23,t+23,0xff271d39);
            }
            for(int slot:slots){g.item(minecraft.player.getInventory().getItem(slot),x+234+k%2*28,y+75+k/2*28);k++;}
            g.text(font,"В котле "+k,x+228,y+157,0xff7fe4c8);
            if(k>=3&&!validSelection())g.text(font,"Нужны разные обычные ингредиенты.",x+12,y+204,0xfff39e82);
        }else{
            long ms=(System.nanoTime()-opened)/1000000;
            long left=Math.max(0,(n(7)*50L-ms+999)/1000);
            if(left==0)g.text(font,"Время вышло • Esc",x+123,y+9,0xffff8160);
            g.text(font,left+" с",x+251,y+9,left<10?0xffff815a:0xfff0d7b1);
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
            for(int edge:new int[]{n(8)-10,n(8)+10}){
                int mark=x+148+141*edge/100;
                g.fill(mark,y+61,mark+2,y+71,0xfffcf4cb);
            }
            bar(g,"Устойчивость",n(4),77,0xff67e4c4);
            bar(g,"Качество",n(5),102,0xffc48bff);
            g.text(font,"Запас ходов   "+n(6),x+148,y+130,0xfff7d29d);
            g.text(font,sent?"Печать отправлена":expired()?"Проверьте время варки":"Бонус при "+(n(8)-10)+"–"+(n(8)+10)+"°  •  предел 100°",
                    x+14,y+189,0xffffce8c);
        }
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}
