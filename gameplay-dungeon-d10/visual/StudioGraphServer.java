package me.copimine.fabric.test;
import java.nio.file.*;import java.util.*;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.server.players.NameAndId;import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.entity.ChestBlockEntity;
public final class StudioGraphServer implements DedicatedServerModInitializer {
 boolean built,ready;int ticks;
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.test.dungeonProgression")||!Files.isRegularFile(Path.of("loopback-fixture.marker")))throw new IllegalStateException("Lab only");ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 private static boolean cmd(MinecraftServer s,ServerPlayer p,String c){int[] answer={0};s.getCommands().performPrefixedCommand(p.createCommandSourceStack().withCallback((success,n)->answer[0]=success?n:0),c);return answer[0]>0;}
 static BlockPos pos(int a,int y,int z){return new BlockPos(a,63+y,z);}
 private void tick(MinecraftServer s){if(s.getTickCount()<25)return;var w=s.overworld();if(!built){if(!s.getLocalIp().equals("127.0.0.1"))throw new IllegalStateException();
   for(int a=-2;a<=4;a++)for(int b=-2;b<=2;b++)w.getChunk(a,b);
   for(int dx:new int[]{0,32})for(int y=0;y<=6;y++)for(int x=-8;x<=8;x++)for(int z=-6;z<=6;z++){
     if(Math.abs(x)==8&&z==0&&y<3)continue;
     if(Math.abs(x)==8||Math.abs(z)==6||y==6)w.setBlock(pos(dx+x,y,z),Blocks.DEEPSLATE_BRICKS.defaultBlockState(),3);
     if(y==5&&Math.abs(z)==5&&x%4==0)w.setBlock(pos(dx+x,y,z),Blocks.SEA_LANTERN.defaultBlockState(),3);
   }
   for(int y=0;y<2;y++)for(int x=-7;x<=7;x++)if(x%5==0)w.setBlock(pos(x,y,-5),Blocks.CHISELED_DEEPSLATE.defaultBlockState(),3);
   w.setBlock(pos(1,0,5),Blocks.BARREL.defaultBlockState(),3);((net.minecraft.world.level.block.entity.BarrelBlockEntity)w.getBlockEntity(pos(1,0,5))).setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,net.minecraft.resources.Identifier.parse("copimine_qa:reward")));
   w.setBlock(pos(0,0,5),Blocks.CHEST.defaultBlockState(),3);var chest=(ChestBlockEntity)w.getBlockEntity(pos(0,0,5));
   chest.setItem(0,new ItemStack(Items.AMETHYST_SHARD,7));chest.setItem(4,new ItemStack(Items.GOLDEN_APPLE,1));chest.setItem(7,new ItemStack(Items.IRON_INGOT,12));chest.setItem(11,new ItemStack(Items.DIAMOND,2));
   built=true;System.out.println("D10_GRAPH_READY");
 }
 if(ready)return;
 var p=s.getPlayerList().getPlayerByName("StudioReview");if(p==null||!AuthModule.isAuthenticated(p))return;
 if(++ticks<20)return;
 s.getPlayerList().op(new NameAndId(p.getGameProfile()));p.setGameMode(GameType.CREATIVE);
 p.connection.teleport(6.5,63,.5,90,0);
 if(!cmd(s,p,"/dunencounter draft gallery hall entry gin out gout 2")
    ||!cmd(s,p,"/dunencounter wave gallery w0 s0 marksman 1 70 0 .30")
    ||!cmd(s,p,"/dunencounter wave gallery w1 s1 archmage 1 70 0 .30")
    ||!cmd(s,p,"/dunencounter wave gallery w2 s2 warden 1 140 0 .30")
    ||!cmd(s,p,"/dunencounter reward gallery copimine_qa:reward"))throw new IllegalStateException("Native route setup failed");
 p.connection.teleport(-1.5,63,-3.5,-50,0);
 if(!cmd(s,p,"/cmdungeon editor"))throw new IllegalStateException("Existing editor not open");
 ready=true;System.out.println("D10_GRAPH_AUTHOR_READY");
 }
}
