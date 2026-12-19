package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.util.UUID;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.hud.GuardianHudFrame;
import me.copimine.endevent.domain.BossPhase;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;

public final class GuardianHudNativeReplay implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    ServerLevel level; ServerPlayer a,b,c;
    EmbeddedChannel ca,cb,cc;
    Protocol.State lastBaseA;
    int seenOld,seenSpectator, seenAfterEnd;
    int[] openCount=new int[4],lockedCount=new int[4];
    float[] first=new float[4], min={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE};
    boolean finalPartialStrike;
    int start=-1, form=-1, lastLethalAt=-1, finish=-1, ticksInCombat;
    boolean done;
    @Override public void onInitializeServer() {
        if(!Boolean.getBoolean("copimine.test.guardianHud"))
            throw new IllegalStateException("loopback fixture requires explicit operator opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static void must(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
    private ServerPlayer player(MinecraftServer s,String name,double x,double y,double z,int kind){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(s,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        if(kind==0)ca=channel;else if(kind==1)cb=channel;else cc=channel;
        s.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.snapTo(x,y,z,0,0);
        p.setGameMode(kind==2?GameType.SPECTATOR:GameType.SURVIVAL);
        var ids=new ArrayList<>(List.of(Protocol.State.ID.id()));
        if(kind!=1) ids.add(GuardianHudFrame.ID.id());
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,ids)));
        return p;
    }
    private void drain(ServerPlayer p,EmbeddedChannel channel,int kind){
        if(p==null)return;
        Object packet;
        while((packet=channel.readOutbound())!=null){
            try{
                if(packet instanceof ClientboundKeepAlivePacket k)
                    p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
                if(packet instanceof ClientboundCustomPayloadPacket wire){
                    if(wire.payload() instanceof Protocol.State snapshot){
                        if(kind==0)lastBaseA=snapshot;
                        else if(kind==1 && snapshot.wave()==8)seenOld++;
                        else if(kind==2)seenSpectator++;
                    }
                    if(wire.payload() instanceof GuardianHudFrame v){
                        must(kind==0,"optional detail leaked to legacy client or spectator");
                        must(finish<0 || v.time()<=finish,"stale HUD after official final damage");
                        if(finish>=0)seenAfterEnd++;
                        var legacy=lastBaseA;
                        must(legacy!=null&&v.generation()==legacy.generation()&&v.time()==legacy.gameTime(),
                            "detail must follow the exact legacy frame on wire");
                        must(legacy.wave()==8&&(legacy.flags()&Protocol.State.FLAG_BOSS)!=0
                            &&"BOSS_ACTIVE".equals(legacy.phase())&&BossPhase.values()[v.form()].name().equals(legacy.bossPhase()),
                            "the new wire disagrees with actual legacy phase");
                        must(Math.abs(v.hp()/v.max()-legacy.bossHealth())<=1e-6f&&v.hp()>0&&v.hp()<=v.max(),
                            "the new wire disagrees with authoritative health");
                        if(first[v.form()]==0){
                            first[v.form()]=v.hp();
                            System.out.printf("GUARDIAN_HUD_EXACT_FIRST %d hp=%.3f / %.3f protection=%d%n",v.form()+1,v.hp(),v.max(),v.protection());
                        }
                        min[v.form()]=Math.min(min[v.form()],v.hp());
                        if(v.protection()==GuardianHudFrame.OPEN)openCount[v.form()]++;
                        else if(v.protection()==GuardianHudFrame.TRANSITION)lockedCount[v.form()]++;
                        else throw new AssertionError("invalid combat protection value");
                    }
                }
            }finally{ReferenceCountUtil.release(packet);}
        }
    }
    private void tick(MinecraftServer s){
        if(done)return;
        try{
            int now=s.getTickCount();
            drain(a,ca,0);drain(b,cb,1);drain(c,cc,2);
            if(start<0){
                if(now<25)return;
                level=s.overworld();var spawn=level.getRespawnData().pos();
                double x=spawn.getX()+.5,z=spawn.getZ()+.5,
                        y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ());
                a=player(s,"GuardianReplayA",x+8,y,z,0);
                b=player(s,"GuardianReplayB",x-8,y,z,1);
                c=player(s,"GuardianObserver",x,y,z+4,2);
                must(r.setArenaAt(s,x,y,z,40)==1,"arena setup failed");
                must(r.boss(a,1)==1,"practice entry for form 1 rejected");
                must(!r.state().official,"practice incorrectly official");
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 70");
                start=now;return;
            }
            must(now-start<3200,"four-form test timeout");
            String phase=r.phase().name();
            must(!phase.equals("RECOVERY_REQUIRED"), "recovery unexpectedly triggered: "+r.statusLine());
            if(finish>=0){
                if(phase.equals("BOSS_FINISH"))return;
                must(now-finish>=399 && now-finish<=401, "victory must play 400 ticks: "+(now-finish));
                must(Files.notExists(r.dir().resolve("rewards.log")),"practice wrote official reward log");
                var flags=r.dir().resolve("worlds.properties");
                must(Files.notExists(flags)||Files.readString(flags).contains("end=false"),"practice opened the End");
                System.out.println("GUARDIAN_FOUR_NATIVE_PASS forms=4 victoryTicks="+(now-finish)+" practiceNoRewards=true");
                must(seenOld>0,"legacy client must keep its original Guardian frame");
                for(int i=0;i<4;i++){
                    must(openCount[i]>0&&min[i]<first[i],"phase "+i+" failed authoritative accepted-Hit samples: first="+first[i]+" min="+min[i]+" open="+openCount[i]);
                    if(i==1||i==2)must(lockedCount[i]>0,"actual transition lock absent in phase "+(i+1));
                    if(i==3)must(lockedCount[i]==0,"practice IV must not invent a shield outside its actual active state");
                    System.out.printf("GUARDIAN_HUD_WIRE_FORM %d first=%.3f min=%.3f open=%d transition=%d%n",i+1,first[i],min[i],openCount[i],lockedCount[i]);
                }
                System.out.printf("GUARDIAN_HUD_REAL_PASS legacy=%d spectatorDetails=0 spectatorBase=%d stalePostDeath=0%n",seenOld,seenSpectator);
                done=true;s.halt(false);return;
            }
            var boss=r.bossMob();if(boss==null || !phase.equals("BOSS_ACTIVE"))return;
            if(form!=boss.phase()){
                must(boss.phase()==form+1,"skipped Guardian form from "+(form+1)+" to "+(boss.phase()+1));
                form=boss.phase();ticksInCombat=0;
                System.out.println("GUARDIAN_NATIVE_FORM entered="+(form+1));
            }
            // Restore test players between observations. The Guardian only receives actual player damage,
            // never a direct health setter, and no invulnerability gets disabled by the test.
            if(a.isAlive())a.setHealth(a.getMaxHealth());
            if(b.isAlive())b.setHealth(b.getMaxHealth());
            must(a.isAlive() && b.isAlive(),"fixture player unexpectedly died");
            if(!r.bossVulnerable(boss))return;
            ticksInCombat++;
            if(ticksInCombat<118 || now-lastLethalAt<21)return;
            float old=boss.getHealth();int oldForm=form;
            double offset=oldForm==3?3.5:3.0;
            a.snapTo(boss.getX()+offset,boss.getY(),boss.getZ(),0,0);
            b.snapTo(boss.getX()-offset,boss.getY(),boss.getZ(),0,0);
            if(oldForm==3&&!finalPartialStrike){
                must(boss.hurtServer(level,level.damageSources().playerAttack(a),boss.getMaxHealth()*.038f)
                            &&boss.getHealth()<old,"real final nonlethal hit rejected");
                finalPartialStrike=true;lastLethalAt=now;return;
            }
            boolean accepted=boss.hurtServer(level,level.damageSources().playerAttack(a),boss.getMaxHealth()*3);
            must(accepted && boss.getHealth()<old, "legitimate lethal-sized strike rejected for form "+(form+1));
            lastLethalAt=now;
            if(oldForm<3){
                float boundary=boss.getHealth();
                must(boss.isAlive() && boundary>0 && boss.phase()==oldForm,"lethal strike skipped a form");
                must(!boss.hurtServer(level,level.damageSources().playerAttack(b),boss.getMaxHealth()*3)
                            && boss.getHealth()==boundary,"two attackers skipped phase in one tick");
                System.out.println("GUARDIAN_NATIVE_DAMAGE form="+(oldForm+1)+" protectedNext=true accepted="+(old-boundary));
            }else{
                must(r.phase().name().equals("BOSS_FINISH") && boss.isAlive(),
                        "last hit discarded Guardian before victory scene");
                finish=now;
                System.out.println("GUARDIAN_NATIVE_DAMAGE form=4 retainedVictoryScene=true");
            }
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("GUARDIAN_FOUR_NATIVE_FAILED form="+(form+1)+" "+r.statusLine());
            done=true;s.halt(false);
        }
    }
}
