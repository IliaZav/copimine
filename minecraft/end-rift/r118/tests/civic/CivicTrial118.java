package me.copimine.fabric.election;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import me.copimine.fabric.Panel;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.anticheat.FixturePeer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

/** Offline loopback world with signed native peers, real AuthMe registration and actual tribune clicks. */
public final class CivicTrial118 implements DedicatedServerModInitializer{
 record Peer(ServerPlayer p,EmbeddedChannel c){}
 final List<Peer> peers=new ArrayList<>();final Set<UUID> registered=new HashSet<>();
 final BlockPos tribune=new BlockPos(145,85,145);int t,authTicks;boolean built,done;
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 @SuppressWarnings("unchecked") static Map<String,Object> publicView(){return (Map<String,Object>)ElectionModule.publicBridge().data();}
 @SuppressWarnings("unchecked") static Map<String,Object> adminView(){return (Map<String,Object>)ElectionModule.siteAdminBridge(0).data();}
 static int turnout(){return ((Number)publicView().get("turnout")).intValue();}
 static long revision(){return ((Number)publicView().get("revision")).longValue();}
 static int count(Map<String,Object> map,String key){return ((List<?>)map.get(key)).size();}
 static String phase(){return publicView().get("phase").toString();}
 static String ballot(UUID id){var v=publicView();return v.get("cycle")+"-"+v.get("round")+"-"+id;}
 static void cmd(MinecraftServer s,String c){s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),c);}
 static void step(MinecraftServer s,String c,String expected){cmd(s,"cmelection admin "+c);ok(phase().equals(expected),"phase "+c+" "+phase());}
 static void approve(MinecraftServer s,UUID id){cmd(s,"cmelection admin op "+revision()+" approve "+id+" Isolated fixture");}
 Peer connect(MinecraftServer s,String name)throws Exception{
  var profile=new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name);
  var cookie=CommonListenerCookie.createInitial(profile,false);var p=new ServerPlayer(s,s.overworld(),profile,cookie.clientInformation());
  var conn=new Connection(PacketFlow.SERVERBOUND);var channel=new EmbeddedChannel(conn);
  var f=Connection.class.getDeclaredField("address");f.setAccessible(true);f.set(conn,new java.net.InetSocketAddress("127.0.0.1",45000+p.getId()%1000));
  s.getPlayerList().placeNewPlayer(conn,p,cookie);p.setGameMode(GameType.SURVIVAL);FixturePeer.join(p,channel);
  p.connection.teleport(145.5,85,147.2,180,25);
  p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(Panel.ID.id(),Panel.Menu.ID.id(),PlayerMenu.Grant.ID.id()))));
  return new Peer(p,channel);
 }
 void open(Peer peer,boolean ballot){
  var p=peer.p;var w=p.level();p.connection.teleport(145.5,85,147.2,180,20);p.setShiftKeyDown(ballot);
  p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
  var hit=new BlockHitResult(Vec3.atCenterOf(tribune).add(0,0,.5),Direction.SOUTH,tribune,false);
  p.gameMode.useItemOn(p,w,ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
  p.setShiftKeyDown(false);
  ok(tribune.equals(PlayerMenu.anchor(p,PlayerMenu.Service.ELECTION)),"real tribune did not establish player lease");
  if(!ballot){ok(p.containerMenu.slots.size()>=27,"election cabinet did not open");p.containerMenu.clicked(11,0,ContainerInput.PICKUP,p);}
  ok(PlayerMenu.ticket(p)!=null,"missing eligible panel ticket");
  ok(grant(peer)!=null,"client did not receive actual view grant");
 }
 UUID grant(Peer p){UUID id=null;for(Object o:p.c.outboundMessages())if(o instanceof ClientboundCustomPayloadPacket cp&&cp.payload() instanceof PlayerMenu.Grant g&&g.page()==PlayerMenu.Page.ELECTION)id=g.nonce();return id;}
 void send(Peer p,PlayerMenu.Action a,String val){
  p.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new PlayerMenu.Request(grant(p),a,new PlayerMenu.Text(val))));
 }
 void run(MinecraftServer s)throws Exception{
  if(done||s.getTickCount()<25)return;ok("127.0.0.1".equals(s.getLocalIp())&&java.nio.file.Files.exists(java.nio.file.Path.of("loopback-fixture.marker")),"lab only");
  if("2".equals(System.getenv("CIVIC_BOOT"))){
    ok(phase().equals("PRESIDENT")&&publicView().get("president").equals("CivicLabA")&&turnout()==2,"cold elected president/ballot ledger lost");
    System.out.println("CIVIC118_COLD PASS president=fixtureA ballotCount=2 phase=PRESIDENT");done=true;s.halt(false);return;
  }
  var w=s.overworld();
  if(!built){
    w.setChunkForced(9,9,true);for(int x=141;x<150;x++)for(int z=142;z<151;z++)w.setBlockAndUpdate(new BlockPos(x,84,z),Blocks.STONE.defaultBlockState());
    var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("copimine","election_tribune"));
    ok(block!=Blocks.AIR,"missing native tribune");w.setBlockAndUpdate(tribune,block.defaultBlockState());
    for(String name:List.of("CivicLabA","CivicLabB","CivicLabVoter","CivicLabSite"))peers.add(connect(s,name));
    built=true;return;
  }
  for(var peer:peers){peer.p.doTick();peer.c.outboundMessages().clear();}
  for(var peer:peers){var p=peer.p;if(!AuthModule.isAuthenticated(p)){if(registered.add(p.getUUID())){String pw=System.getenv("CM_TEST_PASSWORD");s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"register "+pw+" "+pw);}ok(authTicks++<400,"fixture auth timeout");return;}}
  var a=peers.get(0);var b=peers.get(1);var c=peers.get(2);var d=peers.get(3);t++;
  if(t==1){step(s,"open","APPLICATIONS");ok(ElectionModule.adminBridge(c.p,0).status()==403,"ordinary admin read");ok(ElectionModule.actionBridge(c.p,UUID.randomUUID(),revision(),"review",null,"unauthorized fixture").status()==403,"ordinary admin action");
   d.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new PlayerMenu.Request(UUID.randomUUID(),PlayerMenu.Action.ELECTION_APPLY,new PlayerMenu.Text("Invalid remote application"))));}
  if(t==6){ok(count(adminView(),"applications")==0,"forged lease mutated applications");open(a,false);send(a,PlayerMenu.Action.ELECTION_APPLY,"Fixture roads and farms");open(b,false);send(b,PlayerMenu.Action.ELECTION_APPLY,"Fixture public bridges");}
  if(t==16){ok(count(adminView(),"applications")==2,"actual tribune application packets not committed");step(s,"review","REVIEW");approve(s,a.p.getUUID());approve(s,b.p.getUUID());ok(count(adminView(),"applications")==0&&count(publicView(),"candidates")==2,"review did not approve");step(s,"campaign","CAMPAIGN");open(a,false);send(a,PlayerMenu.Action.ELECTION_PROGRAM,"Updated fixture roads");}
  if(t==26){ok(publicView().toString().contains("Updated fixture roads"),"campaign edit failed");step(s,"debates","DEBATES");step(s,"voting","VOTING");open(a,true);send(a,PlayerMenu.Action.ELECTION_BALLOT,ballot(a.p.getUUID()));}
  if(t==36){ok(turnout()==0,"self vote accepted");open(c,true);send(c,PlayerMenu.Action.ELECTION_BALLOT,ballot(a.p.getUUID()));}
  if(t==46){ok(turnout()==1,"physical native vote did not commit");open(c,true);send(c,PlayerMenu.Action.ELECTION_BALLOT,ballot(b.p.getUUID()));}
  if(t==56){ok(turnout()==1,"duplicate game vote increased turnout");var op=UUID.randomUUID();var result=ElectionModule.siteVoteBridge(d.p.getUUID(),d.p.getGameProfile().name(),a.p.getUUID(),op);ok(result.status()==200&&turnout()==2,"site vote bridge did not commit");ok(ElectionModule.siteVoteBridge(d.p.getUUID(),d.p.getGameProfile().name(),a.p.getUUID(),op).status()==200&&turnout()==2,"site replay doubled vote");ok(ElectionModule.siteVoteBridge(d.p.getUUID(),d.p.getGameProfile().name(),b.p.getUUID(),op).status()==409,"site operation conflict");
   for(Object row:(List<?>)publicView().get("candidates"))ok(((Number)((Map<?,?>)row).get("votes")).intValue()==-1,"secret tally leaked");step(s,"count","COUNTING");step(s,"confirm Isolated fixture","PRESIDENT");ok(publicView().get("president").equals("CivicLabA"),"wrong president");ok(CivicRoles.president(a.p)&&!CivicRoles.president(b.p),"presidential role assigned incorrectly");
   System.out.println("CIVIC118_BALLOT PASS applications=2 physicalVote=1 siteVote=1 self/duplicate/replay/forged/ordinaryAdmin=denied secretTally=true president=fixtureA");
   s.getCommands().performPrefixedCommand(a.p.createCommandSourceStack(),"president");
  }
  if(t==66){
    int slot=-1;for(int n=0;n<Math.min(54,a.p.containerMenu.slots.size());n++){var item=a.p.containerMenu.slots.get(n).getItem();if(item.getHoverName().getString().toLowerCase(Locale.ROOT).contains("корон")){slot=n;break;}}
    ok(slot>=0,"president cabinet missing crown action");a.p.containerMenu.clicked(slot,0,ContainerInput.PICKUP,a.p);
  }
  if(t==87){ok(CivicRoles.enabled(a.p)&&!CivicRoles.enabled(b.p),"crown did not toggle for elected president");System.out.println("CIVIC118_CROWN PASS actual cabinet click");s.getPlayerList().saveAll();done=true;s.halt(false);}
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{try{run(s);}catch(Throwable e){e.printStackTrace();System.out.println("CIVIC118_FAIL "+e);done=true;s.halt(false);}});}
}
