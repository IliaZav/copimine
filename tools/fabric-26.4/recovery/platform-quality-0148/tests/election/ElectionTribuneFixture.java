package me.copimine.fabric.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import me.copimine.fabric.Panel;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.admin.OperatorStatus;
import me.copimine.fabric.platform.PlatformBlocks;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ElectionTribuneFixture implements DedicatedServerModInitializer {
    static final UUID FIRST=new UUID(911,1), SECOND=new UUID(911,2), VOTER=new UUID(911,3), OP=new UUID(911,4);
    static final String A="QueueLocalA",B="QueueLocalB",V="QueueLocalV",O="QueueLocalOp";
    static final String PA="Improve public roads.",PB="Document new builds.",PV="Private review-only draft.";
    static final String STATUS_ROUTE="/api/v1/elections/current", WORLD_ROUTE="/api/v1/worlds/status";
    static final Path FILE=Path.of("config/copimine/election.properties");
    final String mode=System.getProperty("copimine.test.electionMode","first");
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    boolean done;
    BlockPos tribune;
    record User(ServerPlayer p,EmbeddedChannel channel){}
    record Captured(List<Component> chat, PlayerMenu.Grant grant,Panel panel,Protocol.AdminFrame admin,OperatorStatus status){
        String text(){return chat.stream().map(Component::getString).reduce("",(a,b)->a+"\n"+b);}
    }
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    @Override public void onInitializeServer(){
        need(Boolean.getBoolean("copimine.test.tribune"),"explicit isolated opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    User join(MinecraftServer s,UUID id,String name,boolean operator){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(s,s.overworld(),profile,cookie.clientInformation());
        var net=new Connection(PacketFlow.SERVERBOUND);
        var wire=new EmbeddedChannel(net);
        s.getPlayerList().placeNewPlayer(net,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.snapTo(tribune.getX()+.5,tribune.getY()+1,tribune.getZ()+2.1,180,15);
        if(operator)s.getPlayerList().op(new NameAndId(profile));
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
            RegistrationPayload.REGISTER,List.of(PlayerMenu.Grant.ID.id(),Panel.Menu.ID.id(),Protocol.AdminFrame.ID.id(),OperatorStatus.ID.id()))));
        drain(new User(p,wire)); return new User(p,wire);
    }
    Captured drain(User user){
        var chat=new ArrayList<Component>();
        PlayerMenu.Grant grant=null; Panel panel=null; Protocol.AdminFrame admin=null; OperatorStatus status=null;
        for(Object item;(item=user.channel.readOutbound())!=null;){
            try{
                if(item instanceof ClientboundSystemChatPacket c)chat.add(c.content());
                if(item instanceof ClientboundCustomPayloadPacket c){
                    if(c.payload() instanceof PlayerMenu.Grant g)grant=g;
                    if(c.payload() instanceof Panel.Menu m)panel=m.panel();
                    if(c.payload() instanceof Protocol.AdminFrame a)admin=a;
                    if(c.payload() instanceof OperatorStatus o)status=o;
                }
            }finally{ReferenceCountUtil.release(item);}
        }
        return new Captured(List.copyOf(chat),grant,panel,admin,status);
    }
    Captured cmd(MinecraftServer s,User user,String command){
        drain(user);
        s.getCommands().performPrefixedCommand(user.p.createCommandSourceStack(),command);
        return drain(user);
    }
    Captured op(MinecraftServer s,User user,String command){
        var c=cmd(s,user,command);need(!c.chat().isEmpty(),"operator action reported no feedback: "+command);return c;
    }
    Captured click(User user){
        var p=user.p;
        drain(user);
        var hit=new BlockHitResult(new Vec3(tribune.getX()+.5,tribune.getY()+1,tribune.getZ()+.5),Direction.UP,tribune,false);
        p.gameMode.useItemOn(p,p.level(),ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
        var view=drain(user);
        need(view.grant()!=null&&view.grant().page()==PlayerMenu.Page.ELECTION&&view.panel()!=null&&"vote".equals(view.panel().page()),
            "regular player did not receive bound Tribune UI: "+view.text());
        return view;
    }
    Captured act(User u,Captured current,PlayerMenu.Action action,PlayerMenu.Args args){
        u.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new PlayerMenu.Request(current.grant().nonce(),action,args)));
        return drain(u);
    }
    static Properties state()throws Exception{
        var state=new Properties();
        try(var in=Files.newInputStream(FILE)){state.load(in);}
        return state;
    }
    static void phase(String expect)throws Exception{
        need(expect.equals(state().getProperty("phase")),"expected "+expect+" got "+state().getProperty("phase"));
    }
    JsonObject api(String route)throws Exception{
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+System.getenv("COPIMINE_FEED_PORT")+route))
            .header("Authorization","Bearer "+System.getenv("COPIMINE_FEED_TOKEN")).timeout(Duration.ofSeconds(3)).GET().build();
        var reply=http.send(request,HttpResponse.BodyHandlers.ofString());
        need(reply.statusCode()==200,"loopback feed returned "+reply.statusCode()+" "+route);
        var envelope=JsonParser.parseString(reply.body()).getAsJsonObject();
        need(envelope.get("schema").getAsInt()==1,"unexpected feed schema");
        return envelope.getAsJsonObject("data");
    }
    JsonObject election(String expected,int turnout)throws Exception{
        var data=api(STATUS_ROUTE);
        need(expected.equals(data.get("phase").getAsString())&&data.get("turnout").getAsInt()==turnout,
            "game/API diverged: "+data);
        need(!data.toString().contains(V)&&!data.toString().contains(PV)&&!data.toString().contains(VOTER.toString()),
          "public election leaked the private ballot/applicant");
        return data;
    }
    void test(MinecraftServer server){
        if(done||server.getTickCount()<25)return;done=true;
        try{
            need(Files.readString(Path.of("loopback-fixture.marker")).equals("isolated-election-0148\n"),"not a fresh loopback fixture");
            var w=server.overworld();var spawn=w.getRespawnData().pos();
            tribune=new BlockPos(spawn.getX(),74,spawn.getZ());
            for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)
                w.setBlock(tribune.offset(dx,-1,dz),Blocks.STONE.defaultBlockState(),18);
            w.setBlock(tribune,PlatformBlocks.ELECTION.defaultBlockState(),18);
            var operator=join(server,OP,O,true);
            var voter=join(server,VOTER,V,false);
            need(cmd(server,voter,"cmelection menu").panel()==null,"ordinary player opened voting UI from a command");
            need(cmd(server,voter,"cmadmin gui").admin()==null,"ordinary player opened operator screen");
            var admin=cmd(server,operator,"cmadmin gui");
            need(admin.admin()!=null&&admin.status()!=null&&admin.admin().online()>=2&&admin.admin().radius()>0,
                "operator panel not fed real live status");
            if(mode.equals("reboot")){
                phase("VOTING");
                need(FIRST.toString().equals(state().getProperty("vote."+VOTER)), "cold reboot lost the original vote");
                election("VOTING",1);
                var view=click(voter);
                need("Ваш голос принят".equals(view.panel.lines().get(6))&&view.panel.lines().get(5).isEmpty(),
                    "already-voted player received a fresh selectable ballot after restart");
                op(server,operator,"cmelection admin close");
                phase("PRESIDENT");
                var closed=election("PRESIDENT",1);
                need(A.equals(closed.get("president").getAsString())&&state().getProperty("president","").equals(FIRST.toString()),
                    "result and durable winner differ");
                need(closed.getAsJsonArray("candidates").get(0).getAsJsonObject().get("votes").getAsInt()==1,
                    "vote total incorrect after closing");
                need(cmd(server,operator,"cmadmin gui").admin().nether()&&admin.admin().nether(),
                    "operator world state failed to persist");
                System.out.println("ELECTION_0148_REBOOT_PASS persistedBallot=true secondVoteUnavailable=true publicWinner=true actualWorldState=true");
                return;
            }
            need(!admin.admin().nether(),"expected a fresh closed Nether");
            op(server,operator,"cmadmin world nether open");
            var after=cmd(server,operator,"cmadmin gui").admin();
            need(after!=null&&after.nether(),"operator panel reopened without updated world state");
            op(server,operator,"cmelection admin open");
            phase("APPLICATIONS");
            var a=join(server,FIRST,A,false);var b=join(server,SECOND,B,false);
            need(act(a,click(a),PlayerMenu.Action.ELECTION_APPLY,new PlayerMenu.Text(PA)).panel!=null,"Tribune A application");
            need(act(b,click(b),PlayerMenu.Action.ELECTION_APPLY,new PlayerMenu.Text(PB)).panel!=null,"Tribune B application");
            need(act(voter,click(voter),PlayerMenu.Action.ELECTION_APPLY,new PlayerMenu.Text(PV)).panel!=null,"Tribune private draft");
            need(PA.equals(state().getProperty("app."+FIRST))&&PB.equals(state().getProperty("app."+SECOND))
                &&PV.equals(state().getProperty("app."+VOTER)),"physical applications not durably stored");
            server.getPlayerList().remove(a.p);server.getPlayerList().remove(b.p);
            need(server.getPlayerList().getPlayer(FIRST)==null&&server.getPlayerList().getPlayer(SECOND)==null,"offline accounts still online");
            op(server,operator,"cmelection admin review");
            phase("REVIEW");
            var privateView=election("REVIEW",0);
            need(privateView.getAsJsonArray("candidates").isEmpty()&&!privateView.toString().contains(A)&&!privateView.toString().contains(B),
                "public snapshot published names before their approval");
            var denied=cmd(server,voter,"cmelection admin applications");
            need(!denied.text().contains(A)&&!denied.text().contains(PA),"ordinary command returned a private applicant");
            op(server,operator,"cmelection admin campaign");phase("REVIEW");
            var queue=cmd(server,operator,"cmelection admin applications");
            if(mode.equals("baseline")){
                need(!queue.text().contains(A)&&!queue.text().contains(PA),
                    "baseline already included a queue");
                System.out.println("ELECTION_0148_BASELINE_RED privateQueueMissing=true persistentApplicants=3 reviewBlocked=true nativeTribune=true operatorState=true publicNoLeaks=true");
                return;
            }
            need(queue.text().contains(A)
                &&queue.text().contains(B)&&queue.text().contains(V)&&!queue.text().contains(PV)
                &&queue.text().contains(FIRST.toString()),"OP queue failed to show offline cases with private detail: "+queue.text());
            var invalid=cmd(server,operator,"cmelection admin applications 2");
            need(invalid.text().contains("Всего страниц: 1"),"invalid page did not return a useful result");
            var detail=op(server,operator,"cmelection admin application "+FIRST);
            need(detail.text().contains(PA)&&detail.text().contains("Допустить"),"OP detail did not include program and action");
            int cycle=Integer.parseInt(state().getProperty("cycle"));
            op(server,operator,"cmelection admin decide "+(cycle+1)+" "+FIRST+" approve");
            need(state().containsKey("app."+FIRST),"stale-cycle decision was applied");
            op(server,operator,"cmelection admin decide "+cycle+" "+FIRST+" approve");
            op(server,operator,"cmelection admin approve "+B.toLowerCase(java.util.Locale.ROOT));
            op(server,operator,"cmelection admin decide "+cycle+" "+VOTER+" reject");
            need(!state().containsKey("app."+FIRST)&&!state().containsKey("app."+SECOND)&&!state().containsKey("app."+VOTER)
                &&"true".equals(state().getProperty("reject."+VOTER)),"queue decisions were not saved");
            op(server,operator,"cmelection admin campaign");phase("CAMPAIGN");
            op(server,operator,"cmelection admin debates");phase("DEBATES");
            op(server,operator,"cmelection admin voting");phase("VOTING");
            var ballot=click(voter);
            need(ballot.panel.lines().get(3).equals(A)&&!ballot.panel.lines().get(5).isEmpty(),"candidate order/key unavailable");
            var vote=act(voter,ballot,PlayerMenu.Action.ELECTION_BALLOT,new PlayerMenu.Text(ballot.panel.lines().get(5)));
            need(vote.panel!=null&&"Ваш голос принят".equals(vote.panel.lines().get(6))
                &&vote.panel.lines().get(5).isEmpty(),"native vote response didn't consume ballot");
            var reopened=click(voter);
            need(reopened.panel.lines().get(5).isEmpty()&&!reopened.grant().nonce().equals(ballot.grant().nonce()),
                "new valid Tribunal view let an already-voted player vote again");
            need(FIRST.toString().equals(state().getProperty("vote."+VOTER))
                &&state().stringPropertyNames().stream().filter(k->k.startsWith("vote.")).count()==1,"unexpected vote count");
            var open=election("VOTING",1);
            need(open.getAsJsonArray("candidates").size()==2&&open.getAsJsonArray("candidates")
                .get(0).getAsJsonObject().get("votes").getAsInt()==-1,"showing interim voting split");
            System.out.println("ELECTION_0148_FIRST_PASS privateQueue=true offlineNames=true secureDecisionCycle=true moderatorProgress=true nativeTribune=true oneVote=true publicTurnout=true liveWorld=true");
        }catch(Throwable failure){
            failure.printStackTrace();System.err.println("ELECTION_0148_FAIL "+mode);
        }finally{server.halt(false);}
    }
}
