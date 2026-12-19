package me.copimine.fabric.moderation;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.*;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import static me.copimine.fabric.moderation.ModerationPolicy.*;

public final class ModerationFixture implements DedicatedServerModInitializer {
    static final UUID ADMIN=UUID.fromString("915196b2-37d1-46ae-b46e-e62681b77d01");
    static final UUID BUILDER=UUID.fromString("915196b2-37d1-46ae-b46e-e62681b77d02");
    static final UUID OTHER=UUID.fromString("915196b2-37d1-46ae-b46e-e62681b77d03");
    static final String MODE=System.getProperty("copimine.test.moderation.mode","green");
    boolean done;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.moderation"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void need(boolean b,String message){if(!b)throw new AssertionError(message);}
    private static ServerPlayer connect(MinecraftServer server,ServerLevel level,UUID id,String name,BlockPos at){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.snapTo(at.getX()+.5,at.getY()+.1,at.getZ()+.5,0,0);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }
    private static void set(ServerLevel level,BlockPos pos,BlockState state){level.setBlockAndUpdate(pos,state);}
    private static void place(ServerPlayer p,BlockPos pos,Item item){
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        var support=pos.below();var hit=new BlockHitResult(Vec3.atCenterOf(support).add(0,.499,0),Direction.UP,support,false);
        need(p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,hit)).consumesAction(),
            "vanilla placement did not apply at "+pos);
    }
    private static void run(MinecraftServer s,ServerPlayer p,String cmd){
        s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),cmd);
    }
    private void tick(MinecraftServer s){
        if(done||s.getTickCount()<12)return;
        done=true;
        try{
            var level=s.overworld();var spawn=level.getRespawnData().pos();
            level.getChunk(spawn.getX()>>4,spawn.getZ()>>4);
            var here=new BlockPos(spawn.getX(),level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ())+5,spawn.getZ());
            var target=here.offset(2,0,1);set(level,target.below(),Blocks.STONE.defaultBlockState());
            var gp=new NameAndId(new GameProfile(ADMIN,"ModTestAdmin"));
            s.getPlayerList().op(gp);
            var admin=connect(s,level,ADMIN,"ModTestAdmin",here);
            var builder=connect(s,level,BUILDER,"ModTestBuilder",here.offset(1,0,0));
            var other=connect(s,level,OTHER,"ModTestOther",here.offset(-1,0,0));
            if(MODE.equals("baseline")){
                try { Class.forName("me.copimine.fabric.moderation.BlockAudit",false,getClass().getClassLoader());
                    throw new AssertionError("baseline already has audit");
                }catch(ClassNotFoundException expected){}
                set(level,target,Blocks.STONE.defaultBlockState());
                need(builder.gameMode.destroyBlock(target),"native baseline break rejected");
                place(builder,target,Items.BRICKS);
                need(level.getBlockState(target).is(Blocks.BRICKS),"native baseline place rejected");
                System.out.println("COPIMINE_MODERATION_NATIVE_BASELINE missingModule=true ordinaryBreakPlace=true");
                s.halt(false);return;
            }
            need(ModerationModule.admin(admin)&&!ModerationModule.admin(other),"incorrect permissions");
            run(s,other,"cmadmin moderation");
            need(!(other.containerMenu instanceof ModerationMenu),"non-op opened menu");
            run(s,admin,"cmadmin moderation");
            need(admin.containerMenu instanceof ModerationMenu,"operator command did not open real menu");
            admin.closeContainer();
            var b=BlockAudit.live;need(b!=null&&b.healthy(),"block journal missing");
            var dir=s.getWorldPath(LevelResource.ROOT).resolve("copimine-moderation");
            if(MODE.equals("restart")){
                need(Files.size(dir.resolve("cases.jsonl"))>0,"cases not persisted");
                int recovered=0;boolean safe=true;
                for(int x=here.getX()-5;x<=here.getX()+5;x++)for(int y=here.getY()-5;y<=here.getY()+5;y++)
                    for(int z=here.getZ()-5;z<=here.getZ()+5;z++){
                        var pos=new BlockPos(x,y,z);
                        var rows=b.at(level,pos);
                        if(rows.stream().anyMatch(a->a.actor().equals(BUILDER.toString()))){
                            recovered++;
                            var restored=b.preview(admin,level,pos,0,BUILDER.toString(),0);
                            if(restored!=null&&!restored.changes().isEmpty())safe=false;
                        }
                    }
                need(recovered>=2&&safe,"historical replay / offline-edits fail closed");
                System.out.println("COPIMINE_MODERATION_RESTART_PASS historical="+recovered+" cases=true oldPlansDenied=true");
                s.halt(false);return;
            }
            set(level,target,Blocks.STONE.defaultBlockState());
            need(builder.gameMode.destroyBlock(target),"native break rejected");
            place(builder,target,Items.BRICKS);
            var h=b.at(level,target);
            need(h.size()==2&&h.getFirst().edit()==Edit.PLACE&&h.getLast().edit()==Edit.BREAK&&h.getFirst().actor().equals(BUILDER.toString()),"break/place attribution actual: "+h);
            var first=b.preview(admin,level,target,0,BUILDER.toString(),0);
            need(first!=null&&first.changes().size()==1&&level.getBlockState(target).is(Blocks.BRICKS),"dry-run mutated live state");
            need(b.restore(other,first.lease().toString())==-1&&level.getBlockState(target).is(Blocks.BRICKS),"foreign preview accepted");
            need(b.restore(admin,first.lease().toString())==1&&level.getBlockState(target).is(Blocks.STONE),"restore did not reconstruct stone");
            need(b.restore(admin,first.lease().toString())==-1,"preview replay");
            var raced=here.offset(-2,0,1);set(level,raced.below(),Blocks.STONE.defaultBlockState());
            set(level,raced,Blocks.STONE.defaultBlockState());
            need(builder.gameMode.destroyBlock(raced),"native race setup break");
            place(builder,raced,Items.BRICKS);
            var stale=b.preview(admin,level,raced,0,BUILDER.toString(),0);
            need(stale!=null&&stale.changes().size()==1,"race preview");
            need(other.gameMode.destroyBlock(raced),"later actor break");
            place(other,raced,Items.BRICKS);
            need(b.restore(admin,stale.lease().toString())==-1&&level.getBlockState(raced).is(Blocks.BRICKS),"same-state later edit overwritten");
            var chest=here.offset(2,0,-1);set(level,chest.below(),Blocks.STONE.defaultBlockState());
            place(builder,chest,Items.CHEST);
            need(level.getBlockState(chest).is(Blocks.CHEST)&&!b.at(level,chest).getFirst().safe(),"containers classified safe");
            var forbidden=b.preview(admin,level,chest,0,BUILDER.toString(),0);
            need(forbidden!=null&&forbidden.changes().isEmpty(),"container restoration offered");
            var logPos=here.offset(-2,0,-1);
            set(level,logPos.below(),Blocks.GRASS_BLOCK.defaultBlockState());
            set(level,logPos,Blocks.SPRUCE_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,Direction.Axis.X));
            need(builder.gameMode.destroyBlock(logPos),"horizontal log break");
            var logPreview=b.preview(admin,level,logPos,0,BUILDER.toString(),0);
            need(logPreview!=null&&logPreview.changes().size()==1&&b.restore(admin,logPreview.lease().toString())==1
                &&level.getBlockState(logPos).is(Blocks.SPRUCE_LOG)
                &&level.getBlockState(logPos).getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)==Direction.Axis.X,
                "safe wood orientation around real turf");
            var targetId=new NameAndId(other.getGameProfile());
            run(s,other,"cmadmin moderation ban ModTestBuilder Unauthorized moderation");
            need(s.getPlayerList().getBans().get(new NameAndId(builder.getGameProfile()))==null,"non-op banned other user");
            var socket=new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(),25565);
            var baselineAdmission=s.getPlayerList().canPlayerLogin(socket,targetId);
            run(s,admin,"cmadmin moderation warn ModTestOther Test-only warning");
            run(s,admin,"cmadmin moderation tempban ModTestOther 5 Test-only temporary ban");
            var blocked=s.getPlayerList().getBans().get(targetId);
            need(blocked!=null&&blocked.getExpires()!=null&&blocked.getExpires().getTime()>System.currentTimeMillis(),"native tempban not applied");
            var banned=s.getPlayerList().canPlayerLogin(socket,targetId);
            need(banned!=null && banned.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                && tr.getKey().equals("multiplayer.disconnect.banned.reason"),"native PlayerList did not reject banned identity");
            run(s,admin,"cmadmin moderation unban "+OTHER+" Test-only appeal granted");
            var ordinaryAdmission=s.getPlayerList().canPlayerLogin(socket,targetId);
            need(s.getPlayerList().getBans().get(targetId)==null&&java.util.Objects.equals(
                baselineAdmission==null?null:baselineAdmission.getString(),ordinaryAdmission==null?null:ordinaryAdmission.getString()),
                "native unban did not restore original admission policy");
            run(s,admin,"cmadmin moderation ban ModTestBuilder Test-only permanent ban");
            var disabled=s.getPlayerList().getBans().get(new NameAndId(builder.getGameProfile()));
            need(disabled!=null&&disabled.getExpires()==null,"permanent ban did not apply");
            var cases=Files.readString(dir.resolve("cases.jsonl"));
            need(cases.contains("\"outcome\":\"INTENT\"")&&cases.contains("\"outcome\":\"APPLIED\"")&&cases.contains("Test-only appeal granted")
                &&!cases.contains("Unauthorized moderation"),"durable private case log");
            System.out.println("COPIMINE_MODERATION_NATIVE_PASS break-place=true same-state-race=true container-denied=true operator-menu=true outsider-denied=true durable-cases=true warn-tempban-unban-ban=true");
            s.halt(false);
        }catch(Throwable e){e.printStackTrace();s.halt(false);}
    }
}
