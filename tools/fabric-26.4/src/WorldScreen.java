package me.copimine.client;

import me.copimine.fabric.Protocol;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Client presentation only; every button sends an authorized server command. */
public final class WorldScreen extends Screen {
    private final Protocol.WorldFrame frame;
    private int x,y;
    public WorldScreen(Protocol.WorldFrame frame){super(Component.literal("Миры CopiMine"));this.frame=frame;}
    private void command(String text){
        var connection=minecraft.getConnection();
        if(connection!=null)connection.sendCommand(text);
        onClose();
    }
    private Button button(int left,int top,int width,String label,Runnable action){
        return addRenderableWidget(Button.builder(Component.literal(label),b->action.run())
                .bounds(x+left,y+top,width,20).build());
    }
    @Override protected void init(){
        x=(width-300)/2;y=(height-190)/2;
        button(8,38,136,frame.nether()?"Закрыть Незер":"Открыть Незер",
                ()->command("cmworld nether "+(frame.nether()?"close":"open")));
        button(156,38,136,frame.end()?"Закрыть Энд":"Открыть Энд",
                ()->command("cmworld end "+(frame.end()?"close":"open")));
        button(8,66,284,"Применить границу",()->command("cmworld border apply"));
        button(8,94,92,"5000",()->command("cmworld border set 5000"));
        button(104,94,92,"10000",()->command("cmworld border set 10000"));
        button(200,94,92,"20000",()->command("cmworld border set 20000"));
        button(8,132,136,"Проверить эвакуацию",()->command("cmworld safecheck"));
        button(156,132,136,"Закрыть",this::onClose);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+300,y+190,0xf3101120);
        g.fill(x+8,y+22,x+292,y+23,0xff69e5d6);
        g.text(font,"МИРЫ  /  WORLD CORE",x+9,y+8,0xffdafaff);
        g.text(font,"Радиус: "+frame.radius(),x+10,y+25,0xff81dddf);
        g.text(font,"Незер: "+(frame.nether()?"открыт":"закрыт")
                +"   Энд: "+(frame.end()?"открыт":"закрыт"),x+10,y+174,0xff96a6bd);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}