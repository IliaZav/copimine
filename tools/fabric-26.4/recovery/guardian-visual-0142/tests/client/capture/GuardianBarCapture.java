package capture;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.client.EventHud;
import me.copimine.client.SealArenaRevealRenderer;
import me.copimine.client.SealSceneRenderer;
import me.copimine.client.hud.GuardianHud;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealSceneFractureFrame;
import me.copimine.fabric.hud.GuardianHudFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class GuardianBarCapture implements ClientModInitializer {
    static final UUID VANILLA=UUID.fromString("19fa6213-2b36-47bd-a86b-142258819011");
    static final long GEN=802;
    static final String[] PHASES={"AWAKENING","RIFT","OVERLOAD","LAST_SEAL"};
    static final String[] SHOTS={"01-Пробуждение","02-Разлом","03-Перегрузка","04-Смена-формы-IV",
      "05-Последняя-печать","06-Последняя-печать-мало-HP","07-Ванильная-шкала-и-Страж",
      "08-Ноль-HP","09-Режим-наблюдателя","10-Независимая-волна-VII","11-Неподдерживаемый-сервер"};
    boolean starting,finished;
    int index=-1,delay;
    @Override public void onInitializeClient(){
        if(!Boolean.getBoolean("copimine.test.guardianBarCapture"))throw new IllegalStateException("Tests only");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    void tick(Minecraft c){
        if(finished)return;
        if(!starting){
            if(c.gui.overlay()!=null||c.gui.screen()==null||!c.isGameLoadFinished())return;
            starting=true;
            var parent=c.gui.screen();
            if(Boolean.getBoolean("copimine.test.reuseGuardianWorld")){
                c.execute(()->c.createWorldOpenFlows().openWorld("guardian-hud-capture",()->c.gui.setScreen(parent)));
                return;
            }
            var cfg=new LevelSettings("Guardian HUD test only",GameType.CREATIVE,
                   new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            c.execute(()->c.createWorldOpenFlows().createFreshLevel("guardian-hud-capture",cfg,
                   new WorldOptions(49,false,false),WorldPresets::createTestWorldDimensions,parent));
            return;
        }
        if(c.player==null||c.gui.overlay()!=null||c.gui.screen()!=null)return;
        if(++delay==14&&index>=0&&index<SHOTS.length){
            String name=SHOTS[index];
            Screenshot.grab(c.gameDirectory,name+".png",c.gameRenderer.mainRenderTarget(),1,
                m->System.out.println("GUARDIAN_HUD_NATIVE_PNG "+name+" "+m.getString()));
        }
        if(delay<24)return;
        if(++index>=SHOTS.length){
            finished=true;System.out.println("GUARDIAN_HUD_CAPTURE_PASS shots="+SHOTS.length);
            c.stop();return;
        }
        c.player.setXRot(-12);c.player.setYRot(20);
        configure(c,index);
        delay=0;
    }
    static void send(Minecraft c,int phase,float hp,int mode,boolean wire){
        long t=c.level.getGameTime();
        EventHud.accept(new Protocol.State(GEN,"BOSS_ACTIVE",8,"Разлом","",0,0,hp/6000,
                PHASES[phase],"Хранитель Разлома",Protocol.State.FLAG_BOSS,t));
        if(wire&&hp>0)GuardianHud.accept(new GuardianHudFrame(GEN,t,phase,hp,6000,mode));
    }
    static void decor(Minecraft c){
        long t=c.level.getGameTime();
        int x=c.player.getBlockX(),y=c.player.getBlockY(),z=c.player.getBlockZ();
        var scene=new SealSceneFrame(4,GEN,t,272,33411,SealSceneFrame.DECOR,false,
                x,y,z,30,y+22,c.player.getId(),x,y,z,y+19,x,y,z,false,0);
        SealSceneRenderer.accept(scene);SealArenaRevealRenderer.scene(scene);
        var anchors=new ArrayList<SealSceneFractureFrame.Anchor>();
        for(int i=0;i<6;i++)anchors.add(new SealSceneFractureFrame.Anchor(x+12+i*2,y,z+1,i%3));
        SealArenaRevealRenderer.accept(new SealSceneFractureFrame(4,GEN,t,SealSceneFractureFrame.DECOR,x,y,z,List.copyOf(anchors)));
    }
    static void configure(Minecraft c,int i){
        switch(i){
            case 0 -> send(c,0,5700,GuardianHudFrame.OPEN,true);
            case 1 -> send(c,1,3890,GuardianHudFrame.OPEN,true);
            case 2 -> send(c,2,2330,GuardianHudFrame.OPEN,true);
            case 3 -> send(c,3,1799,GuardianHudFrame.TRANSITION,true);
            case 4 -> {send(c,3,1164,GuardianHudFrame.OPEN,true);decor(c);}
            case 5 -> {send(c,3,104,GuardianHudFrame.OPEN,true);decor(c);}
            case 6 -> {
                var vanilla=new ServerBossEvent(VANILLA,Component.literal("Ванильная шкала"),BossEvent.BossBarColor.BLUE,
                        BossEvent.BossBarOverlay.PROGRESS);
                vanilla.setProgress(.7f);
                c.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(vanilla));
                send(c,3,250,GuardianHudFrame.OPEN,true);decor(c);
            }
            case 7 -> {c.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createRemovePacket(VANILLA));send(c,3,0,GuardianHudFrame.OPEN,false);}
            case 8 -> {c.gameMode.setLocalMode(GameType.SPECTATOR);send(c,3,1024,GuardianHudFrame.OPEN,true);}
            case 9 -> {
                c.gameMode.setLocalMode(GameType.CREATIVE);SealArenaRevealRenderer.clear();
                EventHud.accept(new Protocol.State(GEN,"WAVE_7",7,"Испытания","Варден",1,4,.72f,"WARDEN",
                        "Варден Разлома",Protocol.State.FLAG_BOSS|Protocol.State.FLAG_WAVE,c.level.getGameTime()));
            }
            case 10 -> {EventHud.reset();send(c,3,802,GuardianHudFrame.OPEN,false);}
        }
    }
}
