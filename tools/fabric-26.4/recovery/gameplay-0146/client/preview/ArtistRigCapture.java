package me.copimine.client;

import java.util.concurrent.atomic.AtomicInteger;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealTentacleStrikeFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

public final class ArtistRigCapture implements ClientModInitializer {
    static final String[] NAMES={"01-native-artist-ordinary","02-native-artist-grip","03-native-artist-giant-tell","04-native-artist-giant-impact"};
    final AtomicInteger screenshots=new AtomicInteger();
    boolean starting,finished;
    RiftMobs.Tentacle near,far;
    int clock,shot,settle,fixtureId=111_000;
    Vec3 center;
    @Override public void onInitializeClient(){
        if(!Boolean.getBoolean("copimine.test.arenaCapture"))throw new IllegalStateException("Tests only");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    void tick(Minecraft c){
        if(finished)return;
        if(!starting){
            if(c.gui.overlay()!=null||c.gui.screen()==null||!c.isGameLoadFinished())return;
            starting=true;
            var parent=c.gui.screen();
            var cfg=new LevelSettings("Synthetic artist rig fixture",GameType.CREATIVE,
                   new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            c.execute(()->c.createWorldOpenFlows().createFreshLevel("artist-rig-fixture",cfg,
                   new WorldOptions(49,false,false),WorldPresets::createTestWorldDimensions,parent));
            return;
        }
        if(c.player==null||c.gui.overlay()!=null||c.gui.screen()!=null)return;
        if(center==null){
            if(++clock<20)return;
            var p=c.player.blockPosition();center=new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);
            makeFloor(c);clock=0;return;
        }
        if(settle++<64)return;
        if(clock==0){
            if(shot==NAMES.length){
                if(screenshots.get()!=shot)return;
                finished=true;System.out.println("ARTIST_NATIVE_CAPTURE_PASS shots="+shot);c.stop();return;
            }
            scene(c,shot);
        }
        c.player.setYRot(0);c.player.setXRot(shot==0?-12:shot==1?-8:shot==2?-16:9);
        if(shot<4&&clock==new int[]{21,9,13,6}[shot]){
            String name=NAMES[shot];
            Screenshot.grab(c.gameDirectory,name+".png",c.gameRenderer.mainRenderTarget(),1,m->{
                System.out.println("ARTIST_NATIVE_PNG "+name+" "+m.getString());screenshots.incrementAndGet();
            });
        }
        if(++clock>=27){clock=0;shot++;}
    }
    void makeFloor(Minecraft c){
        var level=c.level; var p=BlockPos.containing(center);
        for(int x=-26;x<=26;x++)for(int z=-15;z<=38;z++)if(level.hasChunkAt(p.offset(x,0,z))) {
            var b=Math.floorMod(x+z,9)==0?Blocks.TUFF_BRICKS:Blocks.POLISHED_DEEPSLATE;
            level.setBlock(p.offset(x,-1,z),b.defaultBlockState(),3);
            level.setBlock(p.offset(x,24,z),Blocks.DEEPSLATE_TILES.defaultBlockState(),3);
            if(x==-26||x==26||z==38||z==-15)for(int y=0;y<24;y++)
                level.setBlock(p.offset(x,y,z),(y%7==0?Blocks.CHISELED_TUFF:Blocks.DEEPSLATE_BRICKS).defaultBlockState(),3);
        }
        for(int x=-18;x<=18;x+=6)for(int z=3;z<=35;z+=7) {
            var b=p.offset(x,-1,z);
            if(level.hasChunkAt(b))level.setBlock(b,Blocks.SEA_LANTERN.defaultBlockState(),3);
        }
    }
    RiftMobs.Tentacle arm(Minecraft c,int role,int v,double x,double z,double dx,double dz){
        var arm=new RiftMobs.Tentacle(RiftMobs.TENTACLE,c.level);
        arm.setId(++fixtureId);
        arm.bind(111,role,v);
        arm.setPos(center.x+x,center.y,center.z+z);
        arm.prime(dx,dz);
        c.level.addEntity(arm);
        return arm;
    }
    void scene(Minecraft c,int i){
        var t=c.level.getGameTime();
        if(i==0){near=arm(c,20,0,-2.6,8.5,5,0);far=arm(c,22,1,3.8,12,.2,.9);}
        if(i==1){
            remove(c);near=arm(c,21,0,-1.7,9,1,0);far=arm(c,23,1,3.7,13,1,0);
            near.gripStage(1);
        }
        if(i>=2){
            remove(c);
            if(SealTentacleStrikeClient.instance==null)throw new AssertionError("Client lease entrypoint missing");
            var f=new SealTentacleStrikeFrame(111,i+1,t-(i==2?7:31),1,SealTentacleStrikeFrame.START,
              c.level.dimension().identifier().toString(),center.x-4.9,center.y,center.z+12,.08,16.3);
            SealTentacleStrikeClient.instance.receive(f,c.level);
        }
        System.out.println("ARTIST_NATIVE_FRAME "+i+" t="+t);
    }
    void remove(Minecraft c){
        if(near!=null)c.level.removeEntity(near.getId(),Entity.RemovalReason.DISCARDED);
        if(far!=null)c.level.removeEntity(far.getId(),Entity.RemovalReason.DISCARDED);
        near=far=null;
    }
}
