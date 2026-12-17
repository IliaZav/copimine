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
    private void command(String text){
        var c=minecraft.getConnection();
        if(c!=null)c.sendCommand(text);
        onClose();
    }
    private Button b(int left,int top,int width,String label,String command){
        return addRenderableWidget(Button.builder(Component.literal(label),x->command(command))
                .bounds(this.x+left,this.y+top,width,20).build());
    }
    @Override protected void init(){
        x=(width-320)/2;y=(height-264)/2;
        b(8,42,98,"Игроки","cmadmin players");
        b(110,42,98,"Ивент","cmrift status");
        b(212,42,100,"Мониторинг","cmadmin performance");
        b(8,68,98,"Старт","cmrift start");
        b(110,68,98,"Стоп","cmrift stop");
        b(212,68,100,"Очистить","cmrift cleanup");
        b(8,94,98,"Страж","cmrift boss");
        b(110,94,98,"Волна 6","cmrift wave 6");
        b(212,94,100,"Selftest","cmrift selftest");
        b(8,120,98,"Незер","cmworld nether open");
        b(110,120,98,"Энд","cmworld end open");
        b(212,120,100,"Граница","cmworld border apply");
        b(8,146,98,"Миры","cmworld gui");
        b(110,146,98,"Данж","cmdungeon editor");
        b(212,146,100,"Музыка","cmrift music wave_1");
        b(8,172,98,"Банк","cmeco");
        b(110,172,98,"Выборы","cmelection menu 0");
        b(212,172,100,"Алхимия","cmlab");
        b(8,198,98,"Блоки","cmblocks list");
        b(110,198,98,"Проверка","cmadmin check");
        addRenderableWidget(Button.builder(Component.literal("Закрыть"),x->onClose())
                .bounds(this.x+8,this.y+242,304,20).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x,y,x+320,y+264,0xf3101120);
        g.fill(x+8,y+22,x+312,y+23,0xff69e5d6);
        g.text(font,"COPIMINE  /  ADMIN",x+9,y+8,0xffdafaff);
        g.text(font,"онлайн "+frame.online()+"   волна "+frame.wave()
                +"   "+frame.phase(),x+10,y+28,0xff81dddf);
        g.text(font,"Незер "+(frame.nether()?"open":"closed")
                +"   Энд "+(frame.end()?"open":"closed")
                +"   R="+frame.radius(),x+10,y+228,0xff96a6bd);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
}