package capture;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import me.copimine.client.AdminScreen;
import me.copimine.client.WorldScreen;
import me.copimine.fabric.Panel;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.ServiceScreen;
import me.copimine.fabric.dungeon.EditorFrame;
import me.copimine.fabric.dungeon.SelectionFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import me.copimine.fabric.ServiceCatalogFrame.Entry;

public final class ExactMenuMatrix implements ClientModInitializer {
    @FunctionalInterface interface ScreenOp { Screen make() throws Exception; }
    record Shot(String name,ScreenOp show,int page) {}
    private final List<Shot> all=new ArrayList<>();
    private int shot=-1,ticks=0;
    private boolean starting,finished,seeded;
    private static final String TX="aaaaaaaa-1111-4111-8111-111111111111";
    private static final String OID="bbbbbbbb-2222-4222-8222-222222222222";
    private static final String TOKEN="cccccccc-3333-4333-8333-333333333333";

    private void panel(String name,String page,boolean modern,String... data){
        all.add(new Shot(name,()->new ServiceScreen(new Panel(page,List.of(data)),modern),-1));
    }
    private void add(String name,ScreenOp op,int page){all.add(new Shot(name,op,page));}
    private static Screen construct(String cls,Class<?> p,Object value) throws Exception {
        Constructor<?> c=Class.forName(cls).getDeclaredConstructor(p);
        c.setAccessible(true);
        return (Screen)c.newInstance(value);
    }
    @Override public void onInitializeClient(){
        if(!Boolean.getBoolean("copimine.capture.exact0141"))throw new IllegalStateException("Tests only");
        panel("01-bank","bank",true,"128 AR","Купюры в инвентаре • 20 AR");
        panel("02-shop-orders","orderItems",true,OID+"\t1\tzhilorez_pickaxe\tЖилорез",TX+"\t0\tar_note\tКупюра AR • сверка");
        panel("03-transfer-confirm","confirm",true,"DemoBuilder","12",TOKEN);
        add("04-admin-overview",()->new AdminScreen(new Protocol.AdminFrame(4,0,"IDLE",true,false,3500,82)),0);
        add("05-world",()->new WorldScreen(new Protocol.WorldFrame(true,false,3500)),-1);
        add("06-alchemy-inventory",()->construct("me.copimine.fabric.LabScreen",Panel.class,
                new Panel("recipes",List.of("Алхимическая колба","Выберите ингредиенты для новой смеси."))),-1);
        add("07-dungeon-editor",()->construct("me.copimine.fabric.dungeon.BuilderScreen",EditorFrame.class,
                new EditorFrame(new SelectionFrame("minecraft:overworld",new BlockPos(21,64,33),new BlockPos(28,72,41)),true,
                                List.of("trial_gate","stone_vault"),List.of())),0);
        panel("08-cash-withdraw","cash",true,"20",TOKEN);
        panel("09-bank-history","bankHistory",true,"Сегодня · внесение 20 AR · остаток 128 AR",
              "Вчера · перевод DemoBuilder 12 AR · остаток 108 AR");
        panel("10-bank-top","bankTop",false,"1. DemoMiner · 320 AR","DemoBuilder · 240 AR","CapturePlayer · 128 AR");
        panel("11-bank-issue","issue",false,"DemoMiner","+50",TOKEN,TX);
        panel("12-bank-debit","issue",false,"DemoMiner","-25",TOKEN,TX);
        panel("13-bank-receipt","receipt",false,TX,"DemoBuilder","12");
        panel("14-pickup-receipt","pickupReceipt",true,"Медный компас",OID);
        panel("15-service-notice","serviceNotice",true,"bank","Служба временно недоступна на тестовом стенде.");
        panel("16-shop-legacy","shop",false,"Медный компас","Купюра AR");
        panel("17-elections-idle","vote",true,"IDLE · цикл 0 · кандидатов 0","0","0","Нет кандидатов","","","","IDLE","browse","","Следующий цикл ещё не открыт.");
        panel("18-elections-campaign","vote",true,"CAMPAIGN · цикл 1 · кандидатов 1","0","1","DemoBuilder","Починить дороги и открыть общий склад.","","Ваша заявка принята.","CAMPAIGN","edit","Починить дороги и открыть общий склад.","Демо-выборы");
        panel("19-alchemy-result","lab",false,"Смесь готова","Качество: 88%","Стабильность: 76%","Получена 1 колба");
        add("20-alchemy-process",()->construct("me.copimine.fabric.LabScreen",Panel.class,
            new Panel("labPlay",List.of("1","3","5","52","74","20","11","900","55",TOKEN))),-1);
        panel("21-elections-apply","vote",true,"APPLICATIONS · цикл 1","0","1","DemoBuilder","Дороги и общий склад.","","Приём заявок открыт.","APPLICATIONS","apply","","Демо-выборы");
        panel("22-elections-ballot","vote",true,"FIRST_ROUND · цикл 1","0","1","DemoBuilder","Дороги и общий склад.","1-1-"+TX,"Голосующий ещё не выбрал кандидата.","FIRST_ROUND","browse","","Демо-выборы");
        panel("23-admin-service-notice","serviceNotice",true,"admin","Демонстрационное сообщение администратору.");
        for(int i=1;i<5;i++){
            int t=i;add("admin-tab-"+(t+1),()->new AdminScreen(new Protocol.AdminFrame(4,0,"IDLE",true,false,3500,82)),t);
        }
        panel("24-service-offline","offline",false,"Служба недоступна на тестовом стенде.");
        panel("25-alchemy-failure","lab",false,"Срыв","Связь с котлом потеряна","Проверьте воду, огонь и расстояние.","");
        add("26-shop-catalog",()->new ServiceScreen(new Panel("catalog",List.of()),true,List.of(
            new Entry("zhilorez_pickaxe","Жилорез",17),
            new Entry("kaska_prorab_huev","Каска прораба",12),
            new Entry("lost_compass","Компас потерянного",25),
            new Entry("angel_seal","Печать ангела",31))),-1);
        System.out.println("CAPTURE_FIXTURE_READY "+all.size());
        ClientTickEvents.END_CLIENT_TICK.register(this::capture);
    }
    private void capture(Minecraft client){
        if(finished)return;
        if(!starting){
            if(client.gui.overlay()!=null||client.gui.screen()==null||!client.isGameLoadFinished())return;
            starting=true;
            var parent=client.gui.screen();
            var cfg=new LevelSettings("CopiMine 0.14.1 menu QA",GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            client.execute(()->client.createWorldOpenFlows().createFreshLevel("exact-menu-matrix",cfg,
                new WorldOptions(49,false,false),WorldPresets::createTestWorldDimensions,parent));
            return;
        }
        if(client.player==null||client.gui.overlay()!=null)return;
        if(!seeded){
            seeded=true;
            var inv=client.player.getInventory();
            inv.setItem(9,new ItemStack(Items.NETHER_WART,4)); inv.setItem(10,new ItemStack(Items.GLOWSTONE_DUST,4));
            inv.setItem(11,new ItemStack(Items.REDSTONE,4)); inv.setItem(12,new ItemStack(Items.FERMENTED_SPIDER_EYE,2));
            inv.setItem(13,new ItemStack(Items.AMETHYST_SHARD,5)); inv.setItem(14,new ItemStack(Items.GLASS_BOTTLE,3));
            client.player.setXRot(16);client.player.setYRot(35);
        }
        if(++ticks<12)return;
        if(shot>=0&&shot<all.size()&&ticks==12){
            try{
                var s=all.get(shot);
                Screenshot.grab(client.gameDirectory,s.name+".png",client.gameRenderer.mainRenderTarget(),1,
                    m->System.out.println("NATIVE_FRAME "+s.name+" "+m.getString()));
            }catch(Throwable e){System.err.println("CAPTURE_ERROR "+all.get(shot).name()+" "+e);}
        }
        if(ticks<24)return;
        try{
            if(++shot>=all.size()){finished=true;System.out.println("COPIMINE_EXACT_MENU_MATRIX_PASS "+all.size());client.stop();return;}
            var s=all.get(shot);
            Screen sc=s.show.make();
            if(s.page>=0&&sc instanceof AdminScreen){
                Field f=sc.getClass().getDeclaredField("tab");f.setAccessible(true);f.setInt(sc,s.page);
            }
            client.gui.setScreen(sc);
            System.out.printf("NATIVE_SCREEN %s %s%n",s.name,client.gui.screen().getClass().getName());
            ticks=0;
        }catch(Throwable e){ System.err.println("SETUP_ERROR "+all.get(shot).name()+" "+e);e.printStackTrace(); ticks=23; }
    }
}
