package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import me.copimine.fabric.Panel;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.dungeon.EditorFrame;
import me.copimine.fabric.dungeon.DungeonLayout;
import me.copimine.fabric.dungeon.DungeonModule;
import me.copimine.fabric.dungeon.RuneGate;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.commands.arguments.EntityAnchorArgument;

public final class ModulesFixture implements DedicatedServerModInitializer {
    static final UUID A=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a31");
    static final UUID B=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a32");
    static final UUID C=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a33");
    static final String G="qa_simple_gate";
    static final Path ELECTION=Path.of("config/copimine/election.properties");
    static final Path DUNGEON=Path.of("config/copimine/dungeon.layout");
    static final String GFINAL="GATE qa_simple_gate";
    boolean reload;
    final boolean modern=Boolean.getBoolean("fixture.modernServiceMenus");
    int stage,start;
    ServerPlayer a,b,c;
    ServerLevel level;
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<List<String>> feedback=new ArrayList<>();
    final List<List<CustomPacketPayload>> frames=new ArrayList<>();
    BlockPos first,last;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.modules"))throw new IllegalStateException("test-only");
        reload=Boolean.getBoolean("copimine.test.modules.reload");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    void check(boolean ok,String what){if(!ok)throw new AssertionError(what+" stage="+stage+" feedback="+feedback);}
    ServerPlayer join(MinecraftServer server,UUID id,String name){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        channels.add(channel);feedback.add(new ArrayList<>());frames.add(new ArrayList<>());
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        if(modern)p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(
                Panel.ID.id(),Panel.Menu.ID.id(),Protocol.AdminFrame.ID.id(),Protocol.WorldFrame.ID.id(),EditorFrame.ID.id()))));
        return p;
    }
    void drain(){
        for(int i=0;i<channels.size();i++){
            Object msg;
            while((msg=channels.get(i).readOutbound())!=null){
                if(msg instanceof ClientboundSystemChatPacket chat)feedback.get(i).add(chat.content().getString());
                if(msg instanceof ClientboundCustomPayloadPacket frame)frames.get(i).add(frame.payload());
                ReferenceCountUtil.release(msg);
            }
        }
    }
    <T extends CustomPacketPayload> T frame(int player,Class<T> cls){
        drain();
        return frames.get(player).stream().filter(cls::isInstance).map(cls::cast).reduce((a,b)->b).orElse(null);
    }
    List<String> electionFrame(int player){
        Panel.Menu latest=frame(player,Panel.Menu.class);
        check(latest!=null&&latest.panel().page().equals("vote"),"missing native election frame");
        return latest.panel().lines();
    }
    boolean said(int player,String msg){drain();return feedback.get(player).stream().anyMatch(x->x.contains(msg));}
    void cmd(ServerPlayer p,String text){p.connection.handleChatCommand(new ServerboundChatCommandPacket(text));drain();}
    void admin(MinecraftServer s,String text){s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),text);}
    Properties election()throws Exception{
        var p=new Properties();
        try(var in=Files.newInputStream(ELECTION)){p.load(in);}
        return p;
    }
    long voteCount(Properties p){return p.stringPropertyNames().stream().filter(k->k.startsWith("vote.")).count();}
    void phase(String expected)throws Exception{check(expected.equals(election().getProperty("phase")),"expected "+expected);}
    String key(Properties p,UUID id){return p.getProperty("cycle")+"-"+p.getProperty("round")+"-"+id;}
    void vote(ServerPlayer p,UUID id)throws Exception{cmd(p,"cmelection ballot "+key(election(),id));}
    void elected()throws Exception{
        var p=election();
        check("PRESIDENT".equals(p.getProperty("phase")),"not president after count");
        check(A.toString().equals(p.getProperty("president")),"unexpected winner");
        check("2".equals(p.getProperty("round")),"unexpected round");
        check(voteCount(p)==3,"unexpected final total");
        check(A.toString().equals(p.getProperty("vote."+C)),"repeat vote changed ballot");
    }
    void electionRun(MinecraftServer s)throws Exception{
        admin(s,"cmelection admin open");phase("APPLICATIONS");
        if(modern){cmd(a,"cmelection menu");check(electionFrame(0).get(8).equals("apply"),"eligible application missing");}
        cmd(a,"cmelection apply Improve the roads");
        cmd(b,"cmelection apply Improve the depot");
        check(said(0,"Заявка принята")&&said(1,"Заявка принята"),"candidate application rejected");
        if(modern){
            var submitted=electionFrame(0);
            check(submitted.get(8).equals("browse")&&submitted.get(6).contains("на рассмотрении"),"applicant did not get live confirmation");
        }
        cmd(c,"cmelection admin review");phase("APPLICATIONS");
        admin(s,"cmelection admin review");phase("REVIEW");
        admin(s,"cmelection admin approve "+a.getName().getString());
        admin(s,"cmelection admin approve "+b.getName().getString());
        admin(s,"cmelection admin campaign");phase("CAMPAIGN");
        if(modern){
            cmd(c,"cmelection menu");check(electionFrame(2).get(8).equals("browse"),"unregistered player offered editing");
            cmd(a,"cmelection menu");check(electionFrame(0).get(8).equals("edit")&&electionFrame(0).get(9).equals("Improve the roads"),
                "candidate did not get own real program");
        }
        cmd(a,"cmelection program Better roads for all");check(said(0,"Программа обновлена"),"campaign edit failed");
        admin(s,"cmelection admin debates");phase("DEBATES");
        cmd(c,"cmelection vote "+a.getName().getString());
        check(said(2,"Голосование не открыто"),"premature vote did not hit wrong phase");
        admin(s,"cmelection admin voting");phase("VOTING");
        vote(a,A);check(said(0,"Нельзя голосовать за себя"),"accepted self vote");
        var old=key(election(),A);
        vote(a,B);cmd(b,"cmelection vote "+a.getName().getString());
        check(voteCount(election())==2,"first-round votes not persisted");
        vote(a,B);check(said(0,"Голос уже учтён"),"first-round duplicate not denied");
        check(voteCount(election())==2,"duplicate persisted");
        admin(s,"cmelection admin close");phase("SECOND_ROUND");
        check(voteCount(election())==0,"previous-round ballots retained");
        cmd(c,"cmelection ballot "+old);check(said(2,"Бюллетень устарел"),"old key accepted");
        vote(a,B);vote(b,A);vote(c,A);vote(c,B);
        check(said(2,"Голос уже учтён"),"second-round duplicate not denied");
        check(A.toString().equals(election().getProperty("vote."+C)),"repeat changed ballot");
        if(modern)check(electionFrame(2).get(6).equals("Ваш голос принят")&&electionFrame(2).get(5).isEmpty(),
            "voted account still receives a ballot");
        admin(s,"cmelection admin close");elected();
        cmd(c,"cmelection results");
        check(said(2,"голосов 3"),"client command results count");
        System.out.println("COPIMINE_ELECTION_USER_FIXTURE PASS application, operator review, campaign, self/duplicate rejection, stale ballot, runoff and 2:1 result");
    }
    void operator(MinecraftServer s){
        s.getPlayerList().op(new NameAndId(c.getGameProfile()),Optional.empty(),Optional.empty());
        check(c.permissions().hasPermission(Permissions.COMMANDS_ADMIN),"operator permissions not applied");
    }
    void adminWorldScreens(){
        cmd(a,"cmadmin gui");check(frame(0,Protocol.AdminFrame.class)==null,"non-operator received admin menu");
        cmd(c,"cmadmin gui");
        var admin=frame(2,Protocol.AdminFrame.class);check(admin!=null&&admin.online()==3,"admin did not receive actual status");
        cmd(c,"cmworld nether open");
        cmd(c,"cmworld gui");
        var world=frame(2,Protocol.WorldFrame.class);
        check(world!=null&&world.nether()&&world.radius()>0,"world frame did not reflect the committed setting");
        cmd(c,"cmworld nether close confirm");
        cmd(c,"cmworld gui");
        check(!frame(2,Protocol.WorldFrame.class).nether(),"closed world not reflected");
        System.out.println("COPIMINE_NATIVE_ADMIN_UI PASS authorized status, real world open + close, native state frames");
    }
    Panel labFrame(String page){
        drain();
        return frames.get(2).stream().filter(Panel.class::isInstance).map(Panel.class::cast)
            .filter(p->p.page().equals(page)).reduce((a,b)->b).orElse(null);
    }
    void physicalAlchemy(){
        var spawn=level.getRespawnData().pos();
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ())+4;
        var pos=new BlockPos(spawn.getX()+12,y,spawn.getZ()+4);
        level.getChunkAt(pos);
        level.setBlock(pos.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),3);
        level.setBlock(pos,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),3);
        c.snapTo(pos.getX()+.5,pos.getY()+1.2,pos.getZ()+.5,0,90);
        c.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(pos));
        var inv=c.getInventory();
        inv.setItem(1,new ItemStack(Items.STICK,2));
        inv.setItem(2,new ItemStack(Items.SAND,2));
        inv.setItem(3,new ItemStack(Items.COBBLESTONE,2));
        var ray=c.pick(5,1,false);
        check(ray instanceof BlockHitResult hit&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos),
                "fixture ray missed the actual cauldron at "+pos+" ray="+ray.getType()+"/"+ray.getLocation()
                    +" eyes="+c.getEyePosition()+" look="+c.getViewVector(1)+" block="+level.getBlockState(pos));
        c.gameMode.useItemOn(c,level,ItemStack.EMPTY,InteractionHand.MAIN_HAND,(BlockHitResult)ray);
        var recipes=labFrame("recipes");
        check(recipes!=null&&recipes.lines().equals(List.of("1")),"real cauldron did not open fixture catalog");
        cmd(c,"cmlab start 1_2_3 "+recipes.lines().getFirst());
        check(inv.getItem(1).getCount()==1&&inv.getItem(2).getCount()==1&&inv.getItem(3).getCount()==1,
            "ingredient consumption differs from the native screen");
        int seen=-1;
        for(int i=0;i<32&&labFrame("lab")==null;i++){
            var puzzle=labFrame("labPlay");
            check(puzzle!=null&&puzzle.lines().size()==10,"missing real rune state");
            var data=puzzle.lines();
            int stage=Integer.parseInt(data.get(0));
            check(stage>=seen&&stage<4,"unexpected rune stage");
            seen=stage;
            int dial=Integer.parseInt(data.get(1)),target=Integer.parseInt(data.get(2));
            int delta=Math.floorMod(target-dial,7);
            int action=Integer.parseInt(data.get(3))>88?2:delta>=3||delta==0?1:0;
            cmd(c,"cmlab step "+data.getLast()+" "+action);
        }
        var result=labFrame("lab");
        check(result!=null&&result.lines().get(1).contains("Печати собраны"),"native brew was not completed");
        int count=0;
        for(int slot=0;slot<36;slot++){
            var item=inv.getItem(slot);
            if(!item.isEmpty()&&BuiltInRegistries.ITEM.getKey(item.getItem()).getPath().equals("narcotic_borshevik"))count+=item.getCount();
        }
        check(count>=1&&count<=3,"real brew output missing");
        check(level.getBlockState(pos).is(Blocks.CAULDRON),"completed cauldron was not drained");
        level.setBlock(pos,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(pos.below(),Blocks.AIR.defaultBlockState(),3);
        System.out.println("COPIMINE_NATIVE_ALCHEMY_UI PASS real cauldron click, exact inventory, four runes, receipt and item");
    }
    DungeonLayout.Area gate()throws Exception{return DungeonLayout.load(DUNGEON).find(DungeonLayout.Kind.GATE,G);}
    void snap(ServerPlayer p,BlockPos x){p.snapTo(x.getX()+.5,x.getY(),x.getZ()+.5,0,0);}
    void loadArea(){
        for(var pos:BlockPos.betweenClosed(first,last))level.getChunkAt(pos);
        snap(c,last.offset(0,0,4));
    }
    void createGate()throws Exception{
        var spawn=level.getRespawnData().pos();
        int x=spawn.getX()+4,z=spawn.getZ()+6,y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)+4;
        first=new BlockPos(x,y,z);last=first.offset(2,2,0);
        loadArea();
        snap(c,last);cmd(c,"cmdungeon pos1");
        snap(c,first);cmd(c,"cmdungeon pos2");
        snap(c,last.offset(0,0,4));
        cmd(c,"cmdungeon gate set "+G);check(said(2,GFINAL+" • set"),"set command not acknowledged");
        var file=gate();check(file!=null&&!file.enabled()&&file.box().sizeX()==3&&file.box().sizeY()==3&&file.box().sizeZ()==1,"unexpected file coordinates");
        cmd(c,"cmdungeon gate show "+G);check(said(2,GFINAL+" • show"),"show command did not read gate");
        if(modern){
            cmd(c,"cmdungeon editor");
            var editor=frame(2,EditorFrame.class);
            check(editor!=null&&editor.names().contains("GATE."+G+":0")&&editor.boxes().size()==1,"editor did not receive named gate plus geometry");
        }
        cmd(c,"cmdungeon gate close "+G);check(said(2,GFINAL+" • close"),"close command not acknowledged");
    }
    boolean gateBlocks(boolean closed){
        for(var p:BlockPos.betweenClosed(first,last)){
            var b=level.getBlockState(p);
            if(closed?!b.is(RuneGate.PANEL):!b.isAir())return false;
        }
        return true;
    }
    void tick(MinecraftServer server){
        try{
            drain();
            int now=server.getTickCount();
            if(stage>0&&stage<8)check(now-start<300,"timeout");
            if(stage==0 && now>=25){
                level=server.overworld();start=now;
                a=join(server,A,"CuriousCandidate");
                b=join(server,B,"CivicCandidate");
                c=join(server,C,"DungeonTester");
                if(!reload){
                    electionRun(server);
                    operator(server);if(modern){adminWorldScreens();physicalAlchemy();}createGate();stage=1;
                }else{
                    elected();
                    cmd(c,"cmelection results");check(said(2,"голосов 3"),"results not restored");
                    operator(server);
                    var stored=gate();check(stored!=null&&stored.enabled(),"closed gate state missing after restart");
                    var box=stored.box();
                    first=new BlockPos(box.minX(),box.minY(),box.minZ());
                    last=new BlockPos(box.maxX(),box.maxY(),box.maxZ());
                    loadArea();
                    cmd(c,"cmdungeon list");check(said(2,"GATE."+G),"list did not display reloaded gate");
                    stage=4;
                }
            }else if(stage==1&&gateBlocks(true)){
                check(gate().enabled()&&DungeonModule.protectedBlock(level,first),"closed gate not saved or protected");
                cmd(c,"cmdungeon gate open "+G);stage=2;
            }else if(stage==2&&gateBlocks(false)){
                check(!gate().enabled()&&!DungeonModule.protectedBlock(level,first),"open gate not saved or still protected");
                cmd(c,"cmdungeon gate close "+G);stage=3;
            }else if(stage==3&&gateBlocks(true)){
                check(gate().enabled(),"reclose not saved");
                System.out.println("COPIMINE_DUNGEON_USER_FIXTURE PASS reversed positions, create/read, physical close/open/reclose, protection and persistence");
                stage=8;server.halt(false);
            }else if(stage==4&&gateBlocks(true)){
                cmd(c,"cmdungeon gate open "+G);stage=5;
            }else if(stage==5&&gateBlocks(false)){
                cmd(c,"cmdungeon gate remove "+G);
                check(gate()==null&&said(2,GFINAL+" • remove"),"reloaded gate could not be removed cleanly");
                System.out.println("COPIMINE_MODULES_RELOAD PASS election result and committed physical gate survived restart; open/remove");
                stage=8;server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();System.err.println("COPIMINE_MODULES_FIXTURE FAIL");
            stage=8;server.halt(false);
        }
    }
}
