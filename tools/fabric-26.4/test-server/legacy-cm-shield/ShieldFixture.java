package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

public final class ShieldFixture implements DedicatedServerModInitializer {
    final ArrayList<ServerPlayer> players=new ArrayList<>();
    final ArrayList<EmbeddedChannel> channels=new ArrayList<>();
    ServerLevel level;
    ServerPlayer attacker;
    ServerPlayer[] victims;
    ItemStack[] shields;
    BlockPos course;
    int start;
    boolean done;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.shield"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private ServerPlayer join(MinecraftServer server,String name,int x,int z){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        check(p.connection.hasClientLoaded(),"vanilla client-loaded packet");
        players.add(p);
        snap(p,x,z);
        return p;
    }
    private void snap(ServerPlayer player,int x,int z){
        player.snapTo(course.getX()+x+.5,course.getY(),course.getZ()+z+.5,0,0);
        player.setYHeadRot(0);
    }
    static ItemStack prototype(){
        var x=new ItemStack(Items.SHIELD);
        var v=x.get(DataComponents.BLOCKS_ATTACKS);
        // Keep singleton vanilla damage angle/reductions, delay, damage tags and sounds.
        // Scale zero is no axe disable; retain vanilla minimum damaging blocked amount.
        x.set(DataComponents.BLOCKS_ATTACKS,new BlocksAttacks(v.blockDelaySeconds(),0,v.damageReductions(),
            new BlocksAttacks.ItemDamageFunction(v.itemDamage().threshold(),1,0),
            v.bypassedBy(),v.blockSound(),v.disableSound()));
        return x;
    }
    void ready(MinecraftServer server,int now){
        level=server.overworld();start=now;
        var spawn=level.getRespawnData().pos();
        int x=spawn.getX()+5,z=spawn.getZ()+8;
        course=new BlockPos(x,level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)+4,z);
        for(int dx=-1;dx<=13;dx++)for(int dz=-3;dz<=3;dz++){
            var b=course.offset(dx,-1,dz);level.getChunkAt(b);level.setBlockAndUpdate(b,Blocks.SMOOTH_STONE.defaultBlockState());
        }
        attacker=join(server,"ShieldAttacker",0,2);
        victims=new ServerPlayer[5];shields=new ItemStack[5];
        for(int i=0;i<5;i++){
            boolean vanilla=i==0||i==2||i==4;
            var p=victims[i]=join(server,"ShieldVictim"+i,i*3,0);
            var active=shields[i]=vanilla?new ItemStack(Items.SHIELD):prototype();
            p.setItemInHand(InteractionHand.OFF_HAND,active);
            // A prototype in the OTHER hand must not protect the actual vanilla shield.
            if(i==4)p.setItemInHand(InteractionHand.MAIN_HAND,prototype());
            check(p.gameMode.useItem(p,level,active,InteractionHand.OFF_HAND).consumesAction(),"real shield use case "+i);
        }
        check(victims[1].getItemBlockingWith()==null,"use must respect vanilla startup delay");
    }
    void hit(int i,ItemStack weapon,boolean front){
        var p=victims[i];
        snap(p,i*3,0);
        snap(attacker,i*3,front?2:-2);
        attacker.setItemInHand(InteractionHand.MAIN_HAND,weapon);
        var active=shields[i];
        check(p.getItemBlockingWith()==active,"wrong blocking hand "+i);
        float before=p.getHealth();
        p.hurtServer(level,level.damageSources().playerAttack(attacker),12);
        boolean disabled=p.getCooldowns().isOnCooldown(active);
        System.out.printf(java.util.Locale.ROOT,
            "COPIMINE_SHIELD CASE index=%d front=%b damage=%.1f wear=%d disabled=%b useContinues=%b axeDisableSeconds=%.2f%n",
            i,front,before-p.getHealth(),active.getDamageValue(),disabled,p.isUsingItem(),attacker.getSecondsToDisableBlocking());
        if(!front){
            check(p.getHealth()<before&&active.getDamageValue()==0&&!disabled,"back hit was blocked");
        }else{
            int expectedWear=(i==0||i==2||i==4)?13:1;
            boolean expectedDisabled=i==2||i==4;
            check(p.getHealth()==before&&active.getDamageValue()==expectedWear,"front damage/wear mismatch "+i);
            check(disabled==expectedDisabled&&p.isUsingItem()==!expectedDisabled,"axe cooldown/lifecycle mismatch "+i);
        }
    }
    void tick(MinecraftServer server){
        try{
            if(done)return;
            for(var p:players)p.doTick();
            for(var c:channels){Object packet;while((packet=c.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            int now=server.getTickCount();
            if(level==null&&now>=25)ready(server,now);
            if(level!=null&&now>=start+25){
                hit(0,new ItemStack(Items.IRON_SWORD),true);
                hit(1,new ItemStack(Items.IRON_SWORD),true);
                hit(2,new ItemStack(Items.IRON_AXE),true);
                hit(3,new ItemStack(Items.IRON_AXE),true);
                hit(4,new ItemStack(Items.IRON_AXE),true);
                // Re-arm the already active custom shield with a new undamaged copy.
                var p=victims[3];p.stopUsingItem();var x=shields[3]=prototype();
                p.setItemInHand(InteractionHand.OFF_HAND,x);
                p.startUsingItem(InteractionHand.OFF_HAND);
                for(int k=0;k<8;k++)p.doTick();
                hit(3,new ItemStack(Items.IRON_SWORD),false);
                System.out.println("COPIMINE_SHIELD_RUNTIME_FIXTURE PASS shield use delay, ordinary/axe frontal hits, wrong hand, rear hit, durability");
                done=true;server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();System.err.println("COPIMINE_SHIELD_RUNTIME_FIXTURE FAIL");
            done=true;server.halt(false);
        }
    }
}
