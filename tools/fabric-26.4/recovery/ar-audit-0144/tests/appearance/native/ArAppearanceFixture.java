package me.copimine.fabric.economy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;

/** Tests real native names/formatting and persisted signed currency on a disposable instance only. */
public final class ArAppearanceFixture implements DedicatedServerModInitializer {
    private static final String TITLE="АР";
    private boolean ran;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.ar.appearance.witness")) throw new IllegalStateException("Fixture only");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    private void test(MinecraftServer server){
        if(ran)return; ran=true;
        try{
            Path root=Files.createTempDirectory(Path.of(".").toAbsolutePath().normalize(),"ar-witness-private-");
            Path localKey=root.resolve("appearance-fixture.key");
            ArNote.load(localKey);
            var fresh=ArNote.create(UUID.randomUUID().toString(),1);
            var old=ArNote.create(UUID.randomUUID().toString(),12);
            old.set(DataComponents.CUSTOM_NAME,Component.literal("Алмазная руда • 12 AR"));
            var oldComponent=old.get(DataComponents.CUSTOM_NAME);
            var oldCustomData=old.get(DataComponents.CUSTOM_DATA);
            var validBefore=ArNote.read(old);
            demand(validBefore!=null&&validBefore.amount()==12,"legacy note must be recognized before display");
            demand(fresh.is(EventItems.NOTE) && fresh.getCount()==1,"currency identity changed");
            title(fresh.getHoverName(),"new note raw visible hover");
            title(fresh.get(DataComponents.CUSTOM_NAME),"new note persisted title");
            title(old.getHoverName(),"old note visible hover");
            title(old.getStyledHoverName(),"old note styled hover");
            var tips=old.getTooltipLines(Item.TooltipContext.EMPTY,null,TooltipFlag.NORMAL);
            title(tips.getFirst(),"old note actual tooltip first line");
            demand(tips.size()>1&&tips.get(1).getString().contains("12"),"legacy amount no longer visible");
            var freshTips=fresh.getTooltipLines(Item.TooltipContext.EMPTY,null,TooltipFlag.NORMAL);
            demand(freshTips.size()>1&&freshTips.get(1).getString().contains("1"),"new note amount no longer visible");
            demand(oldComponent.equals(old.get(DataComponents.CUSTOM_NAME))&&oldCustomData.equals(old.get(DataComponents.CUSTOM_DATA)),"rendering rewrote an existing note");
            demand(validBefore.equals(ArNote.read(old))&&ArNote.read(fresh).amount()==1,"denomination or live signing changed");
            var vanilla=new ItemStack(Items.DIAMOND_ORE);
            var vanillaName=vanilla.getHoverName().getString();
            demand(!vanillaName.equals(TITLE)&&ArNote.read(vanilla)==null,"normal ore was changed to currency");
            demand(!fresh.hasFoil(),"decorative enchant glint appeared");
            Files.delete(localKey);Files.delete(root);
            System.out.println("NATIVE_AR_APPEARANCE_PASS new=cyan legacy=cyan tooltipValue=true notItalic=true vanillaUnchanged=true legacyDataUntouched=true validDenominations=1/12 noFoil=true");
        }catch(Throwable ex){
            ex.printStackTrace();System.err.println("NATIVE_AR_APPEARANCE_FAIL");
        }finally{if(server!=null)server.halt(false);}
    }
    private static void title(Component c,String path){
        demand(c!=null && TITLE.equals(c.getString()),path+" expected exactly Cyrillic АР, got "+(c==null?"null":c.getString()));
        var st=c.getStyle();
        demand(st.getColor()!=null&&st.getColor().getValue()==0x55ffff&&!st.isItalic(),path+" expected vanilla AQUA without italic");
    }
    private static void demand(boolean b,String m){if(!b)throw new AssertionError(m);}
}
