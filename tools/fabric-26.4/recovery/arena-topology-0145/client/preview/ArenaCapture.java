package capture;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import me.copimine.client.SealArenaRevealRenderer;
import me.copimine.client.SealSceneRenderer;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealSceneFractureFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

public final class ArenaCapture implements ClientModInitializer {
    static final String[] NAMES={"01-native-ceiling-rift","02-native-structure-collapse","03-native-amphitheatre-reveal"};
    final AtomicInteger screenshots=new AtomicInteger();
    boolean starting,finished;
    int clock,shot;
    int settle;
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
            var cfg=new LevelSettings("Synthetic arena art fixture",GameType.CREATIVE,
                   new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            c.execute(()->c.createWorldOpenFlows().createFreshLevel("arena-art-fixture",cfg,
                   new WorldOptions(49,false,false),WorldPresets::createTestWorldDimensions,parent));
            System.out.println("ARENA_CAPTURE_OPEN_WORLD");
            return;
        }
        if(c.player==null||c.gui.overlay()!=null||c.gui.screen()!=null)return;
        if(center==null){
            if(++clock<20)return;
            var p=c.player.blockPosition();
            center=new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);
            makeFloor(c);
            clock=0;
            return;
        }
        if(settle++<64)return;
        if(clock==0){
            if(shot==NAMES.length){if(screenshots.get()!=shot)return;finished=true;System.out.println("ARENA_CAPTURE_PASS shots="+shot);c.stop();return;}
            scene(c,shot);
        }
        c.player.setYRot(0);c.player.setXRot(shot==0?-46:shot==1?-40:18);
        if(shot<3&&clock==17){
            String name=NAMES[shot];
            Screenshot.grab(c.gameDirectory,name+".png",c.gameRenderer.mainRenderTarget(),1,m->{
                System.out.println("ARENA_NATIVE_PNG "+name+" "+m.getString());screenshots.incrementAndGet();
            });
        }
        if(++clock>=27){clock=0;shot++;}
    }
    void makeFloor(Minecraft c){
        var level=c.level; var p=BlockPos.containing(center);
        // Fixture visuals only: production chunks are never accessed.
        for(int x=-26;x<=26;x++)for(int z=-17;z<=45;z++)if(level.hasChunkAt(p.offset(x,0,z))) {
            var b=x*x+(z-17)*(z-17)<25*25?(Math.floorMod(x+z,9)==0?Blocks.TUFF_BRICKS:Blocks.POLISHED_DEEPSLATE):Blocks.DEEPSLATE_TILES;
            level.setBlock(p.offset(x,-1,z),b.defaultBlockState(),3);
        }
        for(int x=-27;x<=27;x++)for(int z=-25;z<=46;z++)if(level.hasChunkAt(p.offset(x,0,z))){
            level.setBlock(p.offset(x,40,z),(Math.floorMod(x+z,5)==0?Blocks.POLISHED_TUFF:Blocks.DEEPSLATE_TILES).defaultBlockState(),3);
            if(x==-27||x==27||z==46||z==-25){
                for(int y=0;y<40;y++){
                    var b=(y%8==0)?Blocks.CHISELED_TUFF:(x%7==0||z%7==0)?Blocks.TUFF_BRICKS:Blocks.POLISHED_DEEPSLATE;
                    level.setBlock(p.offset(x,y,z),b.defaultBlockState(),3);
                }
            }
        }
        for(int x=-20;x<=20;x+=8)for(int z=7;z<=38;z+=10){
            var b=p.offset(x,-1,z);
            if(level.hasChunkAt(b))level.setBlock(b,Blocks.SEA_LANTERN.defaultBlockState(),3);
        }
    }
    void scene(Minecraft c,int i){
        var t=c.level.getGameTime(); double x=center.x,y=center.y,z=center.z+20;
        var scene=new SealSceneFrame(4+i,802,t,new int[]{61,132,235}[i],33411,SealSceneFrame.ACTIVE,false,
          x,y,z,34,y+40,0,x,y,z,y+38,x,y,z,false,0);
        SealSceneRenderer.accept(scene);SealArenaRevealRenderer.scene(scene);
        if(i==1){
            var anchors=new ArrayList<SealSceneFractureFrame.Anchor>();
            for(int j=0;j<20;j++){
                int dx=(j/4)*4-8,dz=1+(j%4);
                var b=BlockPos.containing(x+dx,y+27,z+dz);
                anchors.add(new SealSceneFractureFrame.Anchor(b.getX(),b.getY(),b.getZ(),(j/3)%3));
            }
            SealArenaRevealRenderer.accept(new SealSceneFractureFrame(5,802,t,SealSceneFractureFrame.BURST,x,y+33.3,z,List.copyOf(anchors)));
        }
        if(i==2){
            var anchors=new ArrayList<SealSceneFractureFrame.Anchor>();
            for(int j=0;j<8;j++){
                double a=(j+.37)*Math.PI*2/8;
                var b=BlockPos.containing(x+Math.cos(a)*15,y-1,z+Math.sin(a)*15);
                anchors.add(new SealSceneFractureFrame.Anchor(b.getX(),b.getY(),b.getZ(),j%6));
            }
            SealArenaRevealRenderer.accept(new SealSceneFractureFrame(6,802,t,SealSceneFractureFrame.DECOR,x,y,z,List.copyOf(anchors)));
        }
        System.out.println("ARENA_CAPTURE_SCENE "+i+" nativeTime="+t);
    }
}
