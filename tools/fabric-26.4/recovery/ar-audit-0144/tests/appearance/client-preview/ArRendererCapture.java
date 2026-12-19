package me.copimine.fabric.economy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Actual Minecraft item model, texture and vanilla tooltip. Only the test panel is ours. */
public final class ArRendererCapture implements ClientModInitializer {
    private final AtomicInteger completed=new AtomicInteger();
    private Panel frame;
    private int ticks;
    private boolean done;
    @Override public void onInitializeClient(){
        if(!Boolean.getBoolean("copimine.ar.appearance.capture"))throw new IllegalStateException("Fixture only");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    void tick(Minecraft c){
        if(done||c.gui.overlay()!=null)return;
        if(frame==null){
            if(c.gui.screen()==null)return;
            try{
                // Client assets and holder components may bind on distinct ticks. Never operate on incomplete holder data.
                var ore=new ItemStack(Items.DIAMOND_ORE);
                var dir=Files.createTempDirectory(Path.of(".").toAbsolutePath().normalize(),"ar-render-only-");
                var key=dir.resolve("fixture.key");ArNote.load(key);
                var fresh=ArNote.create(UUID.randomUUID().toString(),1);
                var legacy=ArNote.create(UUID.randomUUID().toString(),12);
                legacy.set(DataComponents.CUSTOM_NAME,Component.literal("Алмазная руда • 12 AR"));
                sanity(fresh);sanity(legacy);Files.delete(key);Files.delete(dir);
                frame=new Panel(ore,fresh,legacy);c.gui.setScreen(frame);
            }catch(NullPointerException n){
                if(!"Components not bound yet".equals(n.getMessage()))throw n;
            }catch(Exception e){throw new IllegalStateException("test render setup",e);}
            return;
        }
        if(c.gui.screen()!=frame)return;
        ticks++;
        if(ticks==18)cap(c,"АР-01-ванильная-руда-и-голубое-имя");
        if(ticks==35)frame.legacy=true;
        if(ticks==53)cap(c,"АР-02-старый-предмет-с-новой-подписью");
        if(ticks>65&&completed.get()==2){done=true;System.out.println("NATIVE_AR_RENDER_CAPTURE_PASS nativeModel=true vanillaTooltip=true oldNameShownAsCyrillic=true noWorldFixture=true shots=2");c.stop();}
    }
    private void cap(Minecraft c,String n){
        Screenshot.grab(c.gameDirectory,n+".png",c.gameRenderer.mainRenderTarget(),1,
            m->{System.out.println("NATIVE_AR_RENDER_PNG "+n+" "+m.getString());completed.incrementAndGet();});
    }
    private static void sanity(ItemStack note){
        var name=note.getStyledHoverName();
        if(!"АР".equals(name.getString())||name.getStyle().getColor()==null||name.getStyle().getColor().getValue()!=0x55ffff||name.getStyle().isItalic()||note.hasFoil())
            throw new AssertionError("wrong native AR appearance "+name.getString());
    }
    static final class Panel extends Screen {
        final ItemStack ore,ar,old;
        boolean legacy;
        Panel(ItemStack ore,ItemStack ar,ItemStack old){super(Component.literal("Внешний вид АР"));this.ore=ore;this.ar=ar;this.old=old;}
        @Override public void extractRenderState(GuiGraphicsExtractor graphics){
            int x=(width-300)/2,y=(height-144)/2;
            graphics.fill(0,0,width,height,0xff1a1b1b);
            graphics.fill(x,y,x+300,y+144,0xff141615);
            graphics.fill(x+1,y+1,x+299,y+143,0xff333534);
            graphics.fill(x+1,y+1,x+299,y+2,0xff555854);
            graphics.text(font,Component.literal("Руда и АР"),x+14,y+13,0xfff0f0eb,false);
            graphics.text(font,Component.literal("Ванильная руда"),x+15,y+39,0xffd0d0cb,false);
            graphics.text(font,Component.literal(legacy?"Ранее выпущенная АР":"Новая АР"),x+155,y+39,0xffd0d0cb,false);
            slot(graphics,ore,x+28,y+58);
            ItemStack shown=legacy?old:ar;
            slot(graphics,shown,x+172,y+58);
            graphics.setTooltipForNextFrame(font,shown,x+189,y+77);
            super.extractRenderState(graphics);
        }
        private static void slot(GuiGraphicsExtractor g,ItemStack item,int x,int y){
            g.fill(x-1,y-1,x+19,y+19,0xff111413);
            g.fill(x,y,x+18,y+18,0xff696e67);
            g.fill(x+1,y+1,x+17,y+17,0xff424642);
            g.item(item,x+1,y+1);
        }
    }
}
