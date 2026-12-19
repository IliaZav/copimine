package me.copimine.fabric.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import me.copimine.fabric.Panel;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.platform.PlatformBlocks;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ElectionCivicFixture implements DedicatedServerModInitializer {
    static final UUID A=new UUID(914,1),B=new UUID(914,2),VOTER=new UUID(914,3),OP=new UUID(914,4),OPEN=new UUID(914,5),CONFIRM=new UUID(914,6);
    static final Path FILE=Path.of("config/copimine/election.properties"), REQUEST=Path.of("confirm.json");
    static final String MODE=System.getProperty("copimine.test.civic.mode","first");
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private CompletableFuture<Void> pending;
    private int stage;
    private BlockPos tribune;
    private User a,b,voter,operator;
    record User(ServerPlayer p,EmbeddedChannel wire){}
    record Capture(PlayerMenu.Grant grant,Panel panel){}
    record Response(int code,JsonObject json){JsonObject data(){return json.getAsJsonObject("data");}}
    private static void must(boolean v,String info){if(!v)throw new AssertionError(info);}
    @Override public void onInitializeServer(){
        must(Boolean.getBoolean("copimine.test.civic"),"isolated test-only mod");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    private User join(MinecraftServer server,UUID id,String name,boolean administrator){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var wire=new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.snapTo(tribune.getX()+.5,tribune.getY()+1,tribune.getZ()+2.1,180,15);
        if(administrator)server.getPlayerList().op(new NameAndId(profile));
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
            RegistrationPayload.REGISTER,List.of(PlayerMenu.Grant.ID.id(),Panel.Menu.ID.id()))));
        var user=new User(player,wire);drain(user);return user;
    }
    private Capture drain(User user){
        PlayerMenu.Grant grant=null;Panel panel=null;
        for(Object value;(value=user.wire.readOutbound())!=null;)try{
            if(value instanceof ClientboundCustomPayloadPacket c){
                if(c.payload() instanceof PlayerMenu.Grant g)grant=g;
                if(c.payload() instanceof Panel.Menu m)panel=m.panel();
            }
        }finally{ReferenceCountUtil.release(value);}
        return new Capture(grant,panel);
    }
    private void command(MinecraftServer server,User user,String suffix){
        server.getCommands().performPrefixedCommand(user.p.createCommandSourceStack(),"cmelection "+suffix);drain(user);
    }
    private Capture physical(User user,int button){
        var p=user.p;
        var hit=new BlockHitResult(new Vec3(tribune.getX()+.5,tribune.getY()+1,tribune.getZ()+.5),Direction.UP,tribune,false);
        p.gameMode.useItemOn(p,p.level(),ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
        must(p.containerMenu instanceof ChestMenu,"physical main page is not a native inventory");
        var menu=p.containerMenu;
        var cursor=menu.getCarried();
        menu.clicked(button,0,ContainerInput.QUICK_MOVE,p);
        must(p.containerMenu==menu&&menu.getCarried().equals(cursor),"unexpected chest quick move");
        menu.clicked(button,0,ContainerInput.PICKUP,p);
        var view=drain(user);
        must(view.grant()!=null&&view.grant().page()==PlayerMenu.Page.ELECTION
                &&view.panel()!=null&&"vote".equals(view.panel().page()),"no native election control lease");
        return view;
    }
    private void vote(User user,int index){
        var view=physical(user,11);
        if(index>0){
            user.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
                new PlayerMenu.Request(view.grant().nonce(),PlayerMenu.Action.ELECTION_BROWSE,new PlayerMenu.Index(index))));
            view=drain(user);
        }
        must(view.grant()!=null&&view.panel()!=null&&!view.panel.lines().get(5).isEmpty(),"eligible ballot missing");
        act(user,view,PlayerMenu.Action.ELECTION_BALLOT,view.panel.lines().get(5));
    }
    private void act(User user,Capture view,PlayerMenu.Action action,String text){
        user.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new PlayerMenu.Request(view.grant().nonce(),action,new PlayerMenu.Text(text))));
        drain(user);
    }
    static Properties state()throws Exception{
        var p=new Properties();
        try(var in=Files.newInputStream(FILE)){p.load(in);}return p;
    }
    static JsonObject ledger()throws Exception{return JsonParser.parseString(state().getProperty("civic.v2")).getAsJsonObject();}
    static long revision()throws Exception{return ledger().get("revision").getAsLong();}
    static void phase(String expect)throws Exception{
        must(expect.equals(state().getProperty("phase")),"expected "+expect+" got "+state().getProperty("phase"));
    }
    private Response json(String path,JsonObject form,boolean authorized)throws Exception{
        var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+System.getenv("COPIMINE_SITE_BRIDGE_PORT")+"/api/v1/site/election"+path))
                .timeout(Duration.ofSeconds(4)).header("Content-Type","application/json");
        if(authorized)req.header("Authorization","Bearer "+System.getenv("COPIMINE_SITE_BRIDGE_TOKEN"));
        var result=http.send(form==null?req.GET().build():req.POST(HttpRequest.BodyPublishers.ofString(form.toString())).build(),
                HttpResponse.BodyHandlers.ofString());
        return new Response(result.statusCode(),JsonParser.parseString(result.body()).getAsJsonObject());
    }
    static JsonObject actor(UUID who){var p=new JsonObject();p.addProperty("actorUuid",who.toString());return p;}
    static JsonObject form(UUID id,long rev,String action,UUID subject,String reason){
        var p=actor(OP);p.addProperty("operationId",id.toString());p.addProperty("expectedRevision",rev);
        p.addProperty("action",action);p.addProperty("reason",reason);
        if(subject!=null)p.addProperty("subject",subject.toString());return p;
    }
    private void async(Callable<Void> action){
        pending=CompletableFuture.supplyAsync(()->{try{return action.call();}catch(Exception e){throw new CompletionException(e);}});
    }
    void test(MinecraftServer server){
        try {
            if(stage<0||server.getTickCount()<25)return;
            must(server.getTickCount()<1400,"fixture stalled");
            if(pending!=null&&!pending.isDone())return;
            if(pending!=null){pending.join();pending=null;}
            if(stage==0){
                must(Files.readString(Path.of("fixture.marker")).equals("isolated-civic\n"),"not a trial world");
                var w=server.overworld();var spawn=w.getRespawnData().pos();
                tribune=new BlockPos(spawn.getX(),74,spawn.getZ());
                for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)
                    w.setBlock(tribune.offset(x,-1,z),Blocks.STONE.defaultBlockState(),18);
                w.setBlock(tribune,PlatformBlocks.ELECTION.defaultBlockState(),18);
                a=join(server,A,"LocalQuartz",false);b=join(server,B,"LocalCopper",false);
                voter=join(server,VOTER,"LocalVoter",false);operator=join(server,OP,"LocalOperator",true);
                command(server,voter,"admin");
                must(!(voter.p.containerMenu instanceof ChestMenu),"player opened operator menu");
                command(server,operator,"admin");
                must(operator.p.containerMenu instanceof ChestMenu,"administrator page not opened via command");
                operator.p.closeContainer();
                if(MODE.equals("runoff")){
                    phase("COUNTING");
                    var old=ledger();
                    var pending=old.getAsJsonObject("pending");
                    must(pending.get("outcome").getAsString().equals("RUNOFF")&&pending.get("turnout").getAsInt()==2,
                            "cold start lost the tied tally");
                    must(old.getAsJsonArray("rounds").isEmpty()&&state().containsKey("vote."+A)&&state().containsKey("vote."+B),
                            "tentative close must not clear ballots before confirmation");
                    var request=JsonParser.parseString(Files.readString(REQUEST)).getAsJsonObject();
                    async(()->{
                        var status=json("",null,true);
                        must(status.data().getAsJsonArray("history").isEmpty(),"cold tentative tally leaked");
                        var replay=json("/action",request,true);
                        must(replay.code()==200&&"SECOND_ROUND".equals(replay.data().get("phase").getAsString()),"cold runoff confirmation failed");
                        return null;
                    });
                    stage=5;return;
                }
                if(MODE.equals("annul")||MODE.equals("expiry")){
                    if(MODE.equals("annul")){
                        phase("PRESIDENT");
                        command(server,operator,"admin annul Test cancellation retains certified outcomes");
                    }
                    stage=7;return;
                }
                if(MODE.equals("cold")){
                    phase("PRESIDENT");
                    var req=JsonParser.parseString(Files.readString(REQUEST)).getAsJsonObject();
                    long rev=revision();
                    async(()->{
                        var status=json("",null,true);
                        must(status.code()==200&&"LocalQuartz".equals(status.data().get("president").getAsString())
                                &&status.data().getAsJsonArray("mandates").size()==1,"cold restart lost term or published initiative");
                        var replay=json("/action",req,true);
                        must(replay.code()==200&&replay.data().get("operationId").getAsString().equals(CONFIRM.toString()),"cold request receipt lost");
                        must(revision()==rev,"same operation re-executed after restart");
                        return null;
                    });
                    stage=4;return;
                }
                phase("APPLICATIONS");
                must(state().getProperty("civic.v2")==null && state().containsKey("app."+A),"seed must be legacy input");
                act(b,physical(b,11),PlayerMenu.Action.ELECTION_APPLY,"Publish a market guide.");
                must(state().containsKey("app."+B),"native candidate application missing");
                command(server,operator,"admin review");phase("REVIEW");
                var approve=form(OPEN,revision(),"approve",A,"Reviewed local fixture rules");
                async(()->{
                    must(json("",null,false).code()==401,"loopback bearer missing gate");
                    var publicStatus=json("",null,true);
                    must(publicStatus.code()==200&&!publicStatus.data().toString().contains("LocalQuartz")
                            &&!publicStatus.data().toString().contains(A.toString()),"private queue exposed");
                    must(json("/admin",actor(VOTER),true).code()==403,"nonoperator read audit");
                    var privateStatus=json("/admin",actor(OP),true);
                    must(privateStatus.code()==200&&privateStatus.data().getAsJsonArray("applications").size()==2,"operator queue lacks both applications");
                    var success=json("/action",approve,true);must(success.code()==200,"cross-channel approve: "+success);
                    must(json("/action",approve,true).data().equals(success.data()),"retry returned different receipt");
                    var mismatch=approve.deepCopy();mismatch.addProperty("reason","Different bounded reason");
                    must(json("/action",mismatch,true).code()==409,"operation ID reuse accepted");
                    if(MODE.equals("tie"))blackReadback(approve);
                    return null;
                });stage=1;return;
            }
            if(stage==1){
                must(state().containsKey("cand."+A),"site approval did not change Fabric authority");
                long rev=revision();
                command(server,operator,"admin op "+(rev-1)+" reject "+B+" Stale admin window");
                must(state().containsKey("app."+B),"stale GUI overwrote candidate");
                if(MODE.equals("tie"))command(server,operator,"admin op "+rev+" approve "+B+" Confirmed second fixture applicant");
                else command(server,operator,"admin op "+rev+" reject "+B+" Not eligible in this fixture");
                command(server,operator,"admin campaign");command(server,operator,"admin debates");
                command(server,operator,"admin voting");phase("VOTING");
                if(MODE.equals("tie")){
                    // Actors can vote for their peer, never themselves. LocalCopper precedes LocalQuartz in the list.
                    vote(a,0);vote(b,1);
                    must(state().getProperty("vote."+A).equals(B.toString())&&state().getProperty("vote."+B).equals(A.toString()),"fixture did not produce 1:1");
                    command(server,operator,"admin close");phase("COUNTING");
                    var confirmation=form(CONFIRM,revision(),"confirm",null,"Tie certified after cold readback");
                    Files.writeString(REQUEST,confirmation.toString());
                    async(()->{
                        var publicly=json("",null,true).data();
                        var privately=json("/admin",actor(OP),true).data();
                        must(publicly.getAsJsonArray("history").isEmpty()&&publicly.get("president").getAsString().isBlank(),"tie leaked before certification");
                        checkNoBallotLinks(publicly,privately);
                        return null;
                    });
                    stage=8;return;
                }
                var ballot=physical(voter,11);
                must(ballot.panel.lines().get(3).equals("LocalQuartz"),"visible eligible ballot missing");
                act(voter,ballot,PlayerMenu.Action.ELECTION_BALLOT,ballot.panel.lines().get(5));
                must(state().getProperty("vote."+VOTER).equals(A.toString()),"authoritative ballot missing");
                var unable=physical(voter,11);
                must(unable.panel.lines().get(5).isEmpty(),"second vote got signed");
                command(server,operator,"admin close");phase("COUNTING");
                var confirmation=form(CONFIRM,revision(),"confirm",null,"Confirmed by game and web test");
                Files.writeString(REQUEST,confirmation.toString());
                async(()->{
                    var publicPending=json("",null,true);
                    must(publicPending.code()==200&&publicPending.data().get("president").getAsString().isBlank()
                            &&publicPending.data().getAsJsonArray("history").isEmpty()
                            &&!publicPending.data().toString().contains(VOTER.toString()),"tentative count leaked");
                    var result=json("/action",confirmation,true);
                    must(result.code()==200&&result.data().get("phase").getAsString().equals("PRESIDENT"),"explicit confirm failed");
                    return null;
                });
                stage=2;return;
            }
            if(stage==2){
                phase("PRESIDENT");
                act(a,physical(a,22),PlayerMenu.Action.ELECTION_PROGRAM,"Road lighting | Publish lantern positions for public review.");
                var entries=ledger().getAsJsonArray("mandates");
                must(entries.size()==1,"president failed to file an initiative through physical UI");
                var subject=entries.get(0).getAsJsonObject().get("id").getAsString();
                command(server,operator,"admin op "+revision()+" publish_mandate "+subject+" Public agenda approved");
                async(()->{
                    var body=json("",null,true).data();
                    must("LocalQuartz".equals(body.get("president").getAsString())
                       &&body.getAsJsonArray("history").get(0).getAsJsonObject().get("outcome").getAsString().equals("CONFIRMED")
                       &&body.getAsJsonArray("mandates").size()==1&&!body.toString().contains("LocalVoter"),"final authority did not publish safely");
                    return null;
                });
                stage=3;return;
            }
            if(stage==5){
                phase("SECOND_ROUND");
                must(!state().containsKey("vote."+A)&&!state().containsKey("vote."+B),"prior round ballots reused");
                var rounds=ledger().getAsJsonArray("rounds");
                must(rounds.size()==1&&rounds.get(0).getAsJsonObject().get("outcome").getAsString().equals("RUNOFF"),"first tally was not archived");
                String receipt=rounds.get(0).toString();Files.writeString(Path.of("round-one.json"),receipt);
                vote(b,1);vote(voter,1);
                command(server,operator,"admin count");phase("COUNTING");
                must(ledger().getAsJsonArray("rounds").get(0).toString().equals(receipt),"counting round two changed round one");
                command(server,operator,"admin confirm Confirmed second-round totals in test");
                phase("PRESIDENT");
                async(()->verifyClosed(true));stage=8;return;
            }
            if(stage==7){
                if(MODE.equals("expiry")&&server.getTickCount()<225)return;
                phase("IDLE");async(()->verifyClosed(false));stage=8;return;
            }
            if(stage==3||stage==4||stage==8){
                System.out.println("CIVIC_NATIVE_PASS "+MODE+" legacy_decoded=true signed_tribune=true web_game_authority=true private_ballots=true immutable_receipts=true");
                stage=-1;server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();stage=-1;server.halt(false);
        }
    }
    private void blackReadback(JsonObject previous)throws Exception{
        String script=System.getenv("COPIMINE_CIVIC_BLACK_QA");
        if(script==null||script.isBlank())return;
        Path json=Path.of("approve.fixture.json").toAbsolutePath();
        Files.writeString(json,previous.toString());
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);
        while(!Files.exists(Path.of(script))&&System.nanoTime()<end)Thread.sleep(150);
        must(Files.exists(Path.of(script)),"opt-in Black smoke script missing");
        String py=System.getenv().getOrDefault("COPIMINE_CIVIC_QA_PYTHON","/usr/bin/python3");
        var builder=new ProcessBuilder(py,script,previous.toString()).inheritIO();
        builder.environment().put("PYTHONPATH",Path.of(script).toAbsolutePath().getParent().getParent().resolve("candidate").toString());
        builder.environment().put("COPIMINE_CIVIC_QA_ADMIN_UUID",OP.toString());
        var process=builder.start();
        must(process.waitFor(28,TimeUnit.SECONDS)&&process.exitValue()==0,"Black ↔ native readback failed");
    }
    private void checkNoBallotLinks(JsonObject publicly,JsonObject privately){
        var audit=privately.getAsJsonArray("audit").toString();
        must(!publicly.toString().contains(VOTER.toString())&&!publicly.toString().contains("LocalVoter")
                &&!privately.toString().contains(VOTER.toString())&&!audit.contains("vote.")&&!audit.contains("vote_cast"),
                "an interface exposed a ballot identity");
        must(!publicly.has("audit")&&!publicly.has("applications"),"private structures on public view");
    }
    private Void verifyClosed(boolean hasPresident)throws Exception{
        var publicly=json("",null,true).data();
        var privately=json("/admin",actor(OP),true).data();
        checkNoBallotLinks(publicly,privately);
        var rows=ledger().getAsJsonArray("rounds");
        must(rows.size()>=(MODE.equals("annul")?3:2),"result rows truncated on "+MODE);
        must(rows.get(0).toString().equals(Files.readString(Path.of("round-one.json"))),"round-one tally mutated after subsequent actions");
        var first=rows.get(0).getAsJsonObject();var second=rows.get(1).getAsJsonObject();
        must(first.get("outcome").getAsString().equals("RUNOFF")&&first.get("round").getAsInt()==1
                &&first.getAsJsonArray("totals").get(0).getAsJsonObject().get("votes").getAsInt()==1
                &&first.getAsJsonArray("totals").get(1).getAsJsonObject().get("votes").getAsInt()==1,"invalid immutable first receipt");
        must(second.get("outcome").getAsString().equals("CONFIRMED")&&second.get("round").getAsInt()==2
                &&second.getAsJsonArray("totals").get(0).getAsJsonObject().get("votes").getAsInt()==2,"invalid immutable second receipt");
        must(hasPresident?publicly.get("president").getAsString().equals("LocalQuartz"):publicly.get("president").getAsString().isEmpty(),
                "unexpected mandate status");
        must(publicly.getAsJsonArray("history").size()>=2,"external archive does not retain both rounds");
        Files.writeString(Path.of("native-public-"+MODE+".json"),publicly.toString());
        System.out.println("CIVIC_ROUNDS_PASS "+MODE+" retained101="+first.getAsJsonArray("totals")+" retained202="+second.getAsJsonArray("totals")+" no_ballot_identity=true");
        return null;
    }

}
