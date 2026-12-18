package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import me.copimine.fabric.event.RiftService;
import me.copimine.endevent.domain.EventPhase;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** Ordinary server deaths and vanilla respawn. Never installed on production. */
public final class PartyWipeFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final List<EmbeddedChannel> pipes=new ArrayList<>();
    final java.util.Map<UUID,EmbeddedChannel> playerPipes=new java.util.HashMap<>();
    ServerPlayer a,b,late,oldA;
    ServerLevel level;
    double x,y,z;
    int stage,start,logoutAt;
    long generation,firstDeadline;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.partyWipe"))throw new IllegalStateException("fixture opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private ServerPlayer join(MinecraftServer server,GameProfile profile,double dx,GameType gameType){
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(connection);
        pipes.add(pipe);playerPipes.put(profile.id(),pipe);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(gameType);
        clientReady(p,pipe);
        place(p,dx);
        return p;
    }
    private void place(ServerPlayer p,double dx){p.snapTo(x+dx,y,z,0,0);}
    private boolean running(){return r.phase()==EventPhase.WAVE_1 && r.state().official;}
    private void kill(ServerPlayer p){
        must(p.isAlive(),"fixture attempted to kill a non-living player");
        // Ordinary fall damage, through the real protection and death pipeline.
        boolean accepted=p.hurtServer(level,level.damageSources().fall(),100f);
        must(accepted && !p.isAlive(),"vanilla death did not occur for "+p.getName().getString()
                +" accepted="+accepted+" health="+p.getHealth()+" ready="+p.connection.hasClientLoaded()
                +" changingDimension="+p.isChangingDimension());
    }
    private long deadline(ServerPlayer p) throws Exception {
        var file=r.dir().resolve("event.properties");
        if(Files.notExists(file))return 0;
        var state=new Properties();
        try(var in=Files.newInputStream(file)){state.load(in);}
        return Long.parseLong(state.getProperty("partyDown."+p.getUUID(),"0"));
    }
    private boolean hasDiamonds(ServerPlayer p){
        for(int i=0;i<p.getInventory().getContainerSize();i++)
            if(p.getInventory().getItem(i).is(Items.DIAMOND) && p.getInventory().getItem(i).getCount()==3)return true;
        return false;
    }
    private boolean hasSeal(ServerPlayer p){
        for(int i=0;i<p.getInventory().getContainerSize();i++)
            if(p.getInventory().getItem(i).is(me.copimine.fabric.items.EventItems.SEAL))return true;
        return false;
    }
    private ServerPlayer respawn(MinecraftServer s,ServerPlayer p,double dx){
        // A direct PlayerList replacement omits the listener's waiting-for-
        // respawn transition. Use the same command packet as the real client.
        p.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(
                net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        var newPlayer=s.getPlayerList().getPlayer(p.getUUID());
        must(newPlayer!=null && newPlayer!=p && newPlayer.isAlive(),"client respawn did not replace the old actor");
        clientReady(newPlayer,playerPipes.get(p.getUUID()));
        place(newPlayer,dx);
        return newPlayer;
    }
    private static void clientReady(ServerPlayer p,EmbeddedChannel pipe){
        Object packet;
        net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket position=null;
        while((packet=pipe.readOutbound())!=null){
            if(packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket value) position=value;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(
                    position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
    }
    private void tick(MinecraftServer s){
        try{
            for(var pipe:pipes){Object packet;while((packet=pipe.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            int now=s.getTickCount();
            if(stage==99)return;
            if(stage==0 && now>=20){
                level=s.overworld();var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;
                level.getChunk(spawn);
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=join(s,new GameProfile(UUID.randomUUID(),"WipeTestA"),6,GameType.SURVIVAL);
                b=join(s,new GameProfile(UUID.randomUUID(),"WipeTestB"),-6,GameType.SURVIVAL);
                var observer=join(s,new GameProfile(UUID.randomUUID(),"WipeObserver"),1,GameType.SPECTATOR);
                must(r.setArenaAt(s,x,y,z,40)==1,"arena");
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"execute as WipeTestA run cmrift start");
                must(running() && r.state().roster.size()==2 && !r.state().roster.contains(observer.getUUID()),"roster must freeze at two");
                late=join(s,new GameProfile(UUID.randomUUID(),"WipeLate"),3,GameType.SURVIVAL);
                must(!r.participant(late),"late join entered roster");
                generation=r.state().generation;start=now;stage=1;return;
            }
            if(stage==0)return;
            must(now-start<1200,"fixture stalled at stage "+stage+" "+r.statusLine());
            switch(stage){
                case 1->{
                    if(level.getEntities((Entity)null,new AABB(x-40,y-3,z-40,x+40,y+15,z+40),
                            e->e.entityTags().contains("copimine.event")).isEmpty())return;
                    kill(late);
                    must(running() && deadline(late)==0,"late player death counted");
                    late=respawn(s,late,3);
                    must(late.isAlive() && !r.participant(late),"late living player admitted by respawn");
                    a.getInventory().setItem(0,new ItemStack(Items.DIAMOND,3));
                    must(!level.getGameRules().get(GameRules.KEEP_INVENTORY),"test expects default gamerule false");
                    oldA=a;kill(a);
                    firstDeadline=deadline(a);
                    must(running() && !r.participant(a) && b.isAlive() && firstDeadline>System.currentTimeMillis(),
                          "single death must preserve battle and record original deadline");
                    var profile=b.getGameProfile();
                    s.getPlayerList().remove(b);
                    b=null;pendingB=profile;
                    logoutAt=now;stage=2;
                }
                case 2->{
                    must(running() && deadline(a)==firstDeadline,"logout changed attempt or deadline");
                    if(now-logoutAt<4)return;
                    b=join(s,pendingB,-6,GameType.SURVIVAL);
                    must(r.participant(b),"original teammate could not rejoin");
                    a=respawn(s,a,60);
                    a.setHealth(9f);a.getFoodData().setFoodLevel(0);
                    must(a.isAlive() && hasDiamonds(a),"real respawn lost personal kept inventory");
                    stage=3;
                }
                case 3->{
                    must(running() && !r.participant(a) && deadline(a)==firstDeadline,"outside respawn reset the death receipt");
                    place(a,6);stage=4;
                }
                case 4->{
                    must(running() && r.participant(a) && deadline(a)==0 && a.getHealth()==9f,
                          "return did not restore eligibility, or changed HP");
                    kill(b);
                    must(running() && deadline(b)>0,"returned teammate did not prevent false wipe");
                    kill(a);
                    must(running() && deadline(a)>0 && deadline(b)>0,"both real deaths were not durably recorded");
                    stage=5;
                }
                case 5->{
                    must(r.phase()==EventPhase.UNCONFIGURED && r.state()==null,"real wipe did not terminate attempt");
                    must(!Files.exists(r.dir().resolve("event.properties")) && !Files.exists(r.dir().resolve("arena.journal")),"wipe leaked attempt/arena journal");
                    var area=new AABB(x-64,y-12,z-64,x+64,y+30,z+64);
                    must(level.getEntities((Entity)null,area,e->e.isAlive()&&e.entityTags().contains("copimine.event")).isEmpty(),"wipe left live actors");
                    must(Files.notExists(r.dir().resolve("rewards.log")) && !hasSeal(a) && !hasSeal(b) && !hasSeal(late),
                            "wipe granted rewards or a winner's seal");
                    must(Files.readString(r.dir().resolve("worlds.properties")).contains("end=false"),"wipe opened End");
                    a=respawn(s,a,6);b=respawn(s,b,-6);late.setGameMode(GameType.SPECTATOR);
                    must(r.start(a)==1 && running() && r.state().generation!=generation,"new attempt not created");
                    r.recordParticipantDeath(oldA); // Actual old dead instance, stale generation and player identity.
                    must(r.participant(a)&&r.participant(b)&&deadline(a)==0&&deadline(b)==0,"stale prior death leaked into new roster");
                    stage=6;
                }
                case 6->{
                    must(running()&&r.participant(a)&&r.participant(b),"new attempt did not survive new tick");
                    must(r.stop(a)==1,"fixture cleanup");
                    System.out.println("COPIMINE_PARTY_WIPE PASS official=true singleSurvivor=true realRespawn=true sameHP=true inventoryRetained=true lateDeathIgnored=true disconnectIgnored=true deadlinePreserved=true wipeClean=true noRewards=true endClosed=true freshGeneration=true staleIgnored=true");
                    stage=99;s.halt(false);
                }
                default->{}
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_PARTY_WIPE FAILED stage="+stage+" "+r.statusLine());
            failure.printStackTrace();stage=99;s.halt(false);
        }
    }
    GameProfile pendingB;
}
