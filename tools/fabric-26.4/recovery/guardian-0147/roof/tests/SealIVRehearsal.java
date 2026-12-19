package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.util.UUID;
import java.util.List;
import java.util.TreeSet;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealSceneFractureFrame;
import me.copimine.fabric.SealVictoryFrame;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import me.copimine.fabric.event.RiftService;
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
import net.minecraft.world.level.gamerules.GameRules;

public final class SealIVRehearsal implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    ServerLevel level; ServerPlayer a,b;
    EmbeddedChannel ca,cb;
    int start=-1, form=-1, lastLethalAt=-1, finish=-1, ticksInCombat;
    boolean done, sceneDecor, sceneClear, victoryPacket;
    int cx, cz;
    long enter=-1, sceneId, generation;
    final TreeSet<Long> stages=new TreeSet<>();
    @Override public void onInitializeServer() {
        if(!Boolean.getBoolean("copimine.test.sealIVRehearsal"))
            throw new IllegalStateException("loopback fixture requires explicit operator opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static void must(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
    private ServerPlayer player(MinecraftServer s,String name,double x,double y,double z,boolean first){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(s,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        if(first)ca=channel;else cb=channel;
        s.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
            RegistrationPayload.REGISTER,List.of(SealSceneFrame.ID.id(),SealSceneFractureFrame.ID.id(),SealVictoryFrame.ID.id()))));
        p.snapTo(x,y,z,0,0);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }
    private void drain(ServerPlayer p,EmbeddedChannel c, boolean watched){
        if(p==null)return;
        Object packet;
        while((packet=c.readOutbound())!=null){
            if(packet instanceof ClientboundKeepAlivePacket k)
                p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
            if(watched && packet instanceof ClientboundCustomPayloadPacket custom){
                if(custom.payload() instanceof SealSceneFrame f){
                    if(f.mode()==SealSceneFrame.ACTIVE && enter<0){
                        must(f.age()==0 && f.locked(),"expected negotiated active lock at tick zero");
                        must(f.compact()==Boolean.getBoolean("copimine.test.roofCompact"),"measured Y112 compact="+f.compact());
                        if(!f.compact())must(f.liftY()-f.startY()>=4.0,"noncompact wire must retain the real native ascent");
                        enter=f.tick();sceneId=f.sceneId();generation=f.generation();
                        System.out.println("REHEARSAL_ACTIVE roof="+f.ceilingY()+" compact="+f.compact()+" start="+f.startX()+","+f.startY()+","+f.startZ());
                    }
                    if(f.sceneId()==sceneId && f.generation()==generation){
                        if(f.mode()==SealSceneFrame.ACTIVE || f.mode()==SealSceneFrame.DECOR)
                            must(f.ceilingY()==111.915,"wire did not use underside: "+f.ceilingY());
                        if(f.mode()==SealSceneFrame.DECOR){
                            must(f.age()==272 && !f.locked(),"wrong boundary: "+f.age());
                            sceneDecor=true;
                        }
                        if(f.mode()==SealSceneFrame.CLEAR){must(!f.locked(),"clear still locked"); sceneClear=true;}
                    }
                }else if(custom.payload() instanceof SealSceneFractureFrame f && f.sceneId()==sceneId
                        && f.generation()==generation && f.mode()==SealSceneFractureFrame.BURST && !sceneDecor){
                    must(enter>=0 && Math.abs(f.originY()-111.395)<1e-8,"burst didn't originate just below tear: "+f.originY());
                    must(!f.anchors().isEmpty(),"signed burst had no peeled blocks");
                    for(var a:f.anchors()){
                        must(a.y()<112 && a.x()!=cx-34,"burst signed a permanent roof/corridor block");
                        must(level.getBlockState(new BlockPos(a.x(),a.y(),a.z())).isAir(),"signed block was not actually removed");
                    }
                    stages.add(f.tick()-enter);
                    System.out.println("REHEARSAL_BURST ticks="+(f.tick()-enter)+" cells="+f.anchors().size());
                }else if(custom.payload() instanceof SealVictoryFrame v && v.mode()==SealVictoryFrame.ACTIVE){
                    if(!v.compact()) must(v.ceilingY()==111.915,"full-sized victory closure ignored original underside");
                    victoryPacket=true;
                }
            }
            ReferenceCountUtil.release(packet);
        }
    }
    private static int seals(ServerPlayer p){
        int n=0;
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            var stack=p.getInventory().getItem(i);
            if(stack.is(me.copimine.fabric.items.EventItems.SEAL))n+=stack.getCount();
        }
        return n;
    }

    private void tick(MinecraftServer s){
        if(done)return;
        try{
            int now=s.getTickCount();
            drain(a,ca,true);drain(b,cb,false);
            if(start<0){
                if(now<25)return;
                must(Files.readString(java.nio.file.Path.of("loopback-fixture.marker")).equals("isolated-seal-test\n"),"no verified fixture workspace");
                level=s.overworld();level.getGameRules().set(GameRules.SPAWN_MOBS,false,s);
                var spawn=level.getRespawnData().pos();
                cx=spawn.getX();cz=spawn.getZ(); double x=cx+.5,z=cz+.5,y=72;
                // Disposable local representation of the surveyed dimensional relationships,
                // not any copied production map or source coordinates.
                for(int dx=-34;dx<=34;dx++)for(int dz=-34;dz<=34;dz++){
                    level.setBlock(new BlockPos(cx+dx,71,cz+dz),Blocks.DEEPSLATE_TILES.defaultBlockState(),18);
                    level.setBlock(new BlockPos(cx+dx,112,cz+dz),dx==0&&dz==0?Blocks.SEA_LANTERN.defaultBlockState():Blocks.DEEPSLATE_TILES.defaultBlockState(),18);
                    if(dx==-34 && Math.abs(dz)<=4)for(int py=72;py<=80;py++)
                        level.setBlock(new BlockPos(cx+dx,py,cz+dz),Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),18);
                }
                a=player(s,"GuardianReplayA",x+8,y,z,true);
                b=player(s,"GuardianReplayB",x-8,y,z,false);
                must(r.setArenaAt(s,x,y,z,34)==1,"arena setup failed");
                must(r.boss(a,1)==1,"practice entry for form 1 rejected");
                must(!r.state().official,"fixture setup incorrectly entered official mode");
                must(r.state().roster.containsAll(List.of(a.getUUID(),b.getUUID())),"official fixture roster missing");
                // The normal admin practice route intentionally skips the 272-tick hold.
                // Synthetic roster only: exercise the release's real official transition in this disposable world.
                r.state().official=true;
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 55");
                start=now;return;
            }
            must(now-start<3200,"four-form test timeout");
            String phase=r.phase().name();
            must(!phase.equals("RECOVERY_REQUIRED"), "recovery unexpectedly triggered: "+r.statusLine());
            if(finish>=0){
                if(phase.equals("BOSS_FINISH"))return;
                must(now-finish>=399 && now-finish<=401, "victory must play 400 ticks: "+(now-finish));
                var ledger=r.dir().resolve("rewards.log");
                // Each approved owner has an item entitlement plus a separate pending AR entitlement.
                // No PostgreSQL in this fixture: verify honest durable queueing, not a balance credit.
                var keys=Files.readAllLines(ledger);
                var pending=Files.readAllLines(r.dir().resolve("pending-rewards.tsv"));
                for(var p:List.of(a,b)){
                    String key=r.state().generation+":"+p.getUUID()+":boss";
                    must(keys.stream().filter(x->x.equals(key)).count()==1 &&
                        keys.stream().filter(x->x.equals(key+":ar")).count()==1,
                        "fixture owner lacks exactly one item key and one AR key");
                    must(pending.stream().filter(x->x.startsWith(key+":ar\t")&&x.endsWith("\tAR:250")).count()==1,
                        "AR entitlement not queued exactly once while its database is offline");
                }
                must(seals(a)==1&&seals(b)==1,"official branch did not deliver the two earned seals");
                r.deliverPending(a);r.deliverPending(b);r.deliverPending(a);
                must(seals(a)==1&&seals(b)==1,"replaying pending delivery duplicated a seal");
                must(Files.readString(r.dir().resolve("worlds.properties")).contains("end=true"),"victory did not open the fixture End");
                must(enter>=0 && sceneDecor && sceneClear && victoryPacket,"missing scene lifecycle receipt active="+enter+" decor="+sceneDecor+" clear="+sceneClear+" victory="+victoryPacket);
                must(stages.equals(new TreeSet<>(List.of(120L,132L,142L,146L,153L,161L,193L,204L))),"unexpected real cascade: "+stages);
                for(int dx=-34;dx<=34;dx++)for(int dz=-34;dz<=34;dz++){
                    must(level.getBlockState(new BlockPos(cx+dx,112,cz+dz)).is(dx==0&&dz==0?Blocks.SEA_LANTERN:Blocks.DEEPSLATE_TILES),"load-bearing ceiling was modified");
                    if(dx==-34&&Math.abs(dz)<=4)for(int py=72;py<=80;py++)
                        must(level.getBlockState(new BlockPos(cx+dx,py,cz+dz)).is(Blocks.POLISHED_BLACKSTONE_BRICKS),"permanent corridor wall was modified");
                }
                System.out.println("SEAL_IV_REHEARSAL_PASS forms=4 collapseBeats="+stages+" sceneTicks=272 victoryTicks="+(now-finish)+" ceilingAndWallIntact=true seededOfficialRoster=true itemAwardKeys=2 arAwardKeys=2 arQueued=2 seals=1+1 replayNoDuplicate=true fixtureEndOpened=true");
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
            System.err.println("SEAL_IV_REHEARSAL_FAIL form="+(form+1)+" "+r.statusLine());
            done=true;s.halt(false);
        }
    }
}
