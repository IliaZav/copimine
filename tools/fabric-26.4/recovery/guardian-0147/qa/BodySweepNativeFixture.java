package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

public final class BodySweepNativeFixture implements DedicatedServerModInitializer {
    static final Identifier BODY=Identifier.fromNamespaceAndPath("copimine","seal_body_sweep_v1");
    static final int WINDUP=19, SWING=8, LIFE=46;
    final String mode=System.getProperty("copimine.test.bodyMode","combat");
    final RiftService r=RiftService.get();
    ServerLevel w; Fighter a,b,c,d; Frame lock; double x,y,z;
    int start=-1, formAt=-1, firstAge=-1, clearAt=-1, starts, clears, legacy, warm, lateVisual, acceptedA, damageB, damageD;
    long joined=-1; float lastA,lastB,lastD,totalA;
    boolean done, caps, interruption;
    final List<BlockPos> wall=new ArrayList<>();

    record Fighter(ServerPlayer p, EmbeddedChannel pipe){}
    record Frame(long generation,long id,long tick,int boss,int mode,double x,double feet,double z,double heading,int side) {}
    static void need(boolean v,String why){if(!v)throw new AssertionError(why);}
    @Override public void onInitializeServer(){
        need(Boolean.getBoolean("copimine.test.bodySweep"),"explicit local opt-in required");
        ServerTickEvents.START_SERVER_TICK.register(this::before);
        ServerTickEvents.END_SERVER_TICK.register(this::after);
    }
    Fighter add(MinecraftServer s,String name,double ox,double oz,boolean typed){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(s,w,profile,cookie.clientInformation());
        var net=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(net);
        s.getPlayerList().placeNewPlayer(net,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        place(p,x+ox,y,z+oz);
        enable(p,typed);
        return new Fighter(p,pipe);
    }
    static void enable(ServerPlayer p,boolean typed){
        var ids=new ArrayList<Identifier>(); ids.add(Protocol.State.ID.id());
        if(typed)ids.add(BODY);
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,ids)));
    }
    static void place(ServerPlayer p,double x,double y,double z){
        p.snapTo(x,y,z,0,0); p.setDeltaMovement(Vec3.ZERO); p.resetFallDistance();
    }
    void before(MinecraftServer s){
        if(done||start<0)return;
        try{
            var boss=r.bossMob();
            if(boss==null||boss.phase()!=3||!r.phase().name().equals("BOSS_ACTIVE"))return;
            if(formAt<0)formAt=s.getTickCount();
            int elapsed=s.getTickCount()-formAt;
            if(lock==null){
                // Control geometry only, not stock slot/cast clocks, cooldowns or damage.
                boss.snapTo(x,y,z,-90,0);
                boss.setYBodyRot(-90);boss.setYHeadRot(-90);
                for(var f:List.of(a,b,c,d))if(f.p.isAlive())f.p.setHealth(f.p.getMaxHealth());
                place(a.p,x+3.20,y,z);
                place(b.p,x+8.50,y,z+6.1);
                place(c.p,x+9.00,y,z-6.1);
                place(d.p,x+46,y,z);
                if(!caps&&elapsed==125){
                    need(starts==0&&legacy>0,"old negotiated state supposed to keep working and prevent hidden sweep");
                    enable(c.p,true);caps=true;
                }
                return;
            }
            long age=w.getGameTime()-lock.tick;
            double ux=Math.cos(lock.heading), uz=Math.sin(lock.heading);
            place(a.p,lock.x+ux*3.2,lock.feet,lock.z+uz*3.2);
            place(b.p,lock.x-uz*6.2,lock.feet,lock.z+ux*6.2);
            place(c.p,lock.x+ux*11,lock.feet,lock.z+uz*11);
            if(age>=11&&mode.equals("combat")){
                place(d.p,lock.x+ux*3.7,lock.feet,lock.z+uz*3.7);
                if(joined<0)joined=w.getGameTime();
            }
            if(age>=5&&!interruption && mode.equals("wall")){
                double px=lock.x+ux*1.95,pz=lock.z+uz*1.95;
                for(int l=-1;l<=1;l++)for(int h=0;h<3;h++){
                    var bp=BlockPos.containing(px-uz*l,lock.feet+h,pz+ux*l);
                    need(w.setBlock(bp,Blocks.BEDROCK.defaultBlockState(),18),"obstruction not placed");
                    wall.add(bp);
                }
                interruption=true;
            }
            if(age>=11&&!interruption && mode.equals("phase")){
                interruption=true;boss.phase(2);
            }
        }catch(Throwable t){fail(s,t);}
    }
    void after(MinecraftServer s){
        if(done)return;
        try{
            if(start<0){
                if(s.getTickCount()<25)return;
                need(Files.readString(Path.of("loopback-fixture.marker")).equals("isolated-seal-test\n"),"not the isolated test world");
                w=s.overworld(); w.getGameRules().set(GameRules.SPAWN_MOBS,false,s);
                var p=w.getRespawnData().pos(); x=p.getX()+.5;z=p.getZ()+.5;y=72;
                for(int cx=-3;cx<=3;cx++)for(int cz=-3;cz<=3;cz++)
                    w.getChunk(Math.floorDiv(p.getX(),16)+cx,Math.floorDiv(p.getZ(),16)+cz);
                for(int fx=-36;fx<=36;fx++)for(int fz=-36;fz<=36;fz++)
                    w.setBlock(new BlockPos(p.getX()+fx,71,p.getZ()+fz),Blocks.DEEPSLATE_TILES.defaultBlockState(),18);
                a=add(s,"BodyArmor",3.2,0,true); b=add(s,"BodyDodge",8.5,6.1,true);
                c=add(s,"BodyLegacy",9,-6.1,false);d=add(s,"BodyLate",12,0,true);
                need(r.setArenaAt(s,x,y,z,34)==1,"arena setup");
                need(r.boss(a.p,4)==1,"practice IV entry");
                start=s.getTickCount();
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 62");
                return;
            }
            drain(a,0);drain(b,1);drain(c,2);drain(d,3);
            int elapsed=formAt<0?0:s.getTickCount()-formAt;
            need(s.getTickCount()-start<1800,"timed out: "+r.statusLine()+" elapsed="+elapsed+" caps="+caps+" starts="+starts+" clears="+clears);
            if(lock==null){
                if(mode.equals("baseline")&&elapsed>=440){
                    need(starts==0&&legacy>0&&caps&&r.phase().name().equals("BOSS_ACTIVE"),"did not exercise baseline IV");
                    System.out.printf("SEAL_BODY_BASELINE_NO_TYPED_PASS activeTicks=%d legacy=%d%n",elapsed,legacy);
                    done=true;s.halt(false);
                }
                if(elapsed>0&&elapsed%130==129){
                    var boss=r.bossMob();
                    System.out.printf("SEAL_BODY_WAIT tick=%d caps=%s legacy=%d bossCast=%d phase=%s boss=%s target=%s eligible=%s roster=%d%n",
                            elapsed,caps,legacy,boss!=null?boss.cast():-1,r.phase(),boss==null?"null":boss.position(),a.p.position(),r.bossParticipant(a.p),r.bossPlayers().size());
                }
                return;
            }
            int age=(int)(w.getGameTime()-lock.tick);
            if(age>firstAge){
                float ha=a.p.getHealth(), hb=b.p.getHealth(), hd=d.p.getHealth();
                if(ha<lastA-.01f){
                    need(age>WINDUP&&age<=WINDUP+SWING,"hit outside real strike: "+age);
                    acceptedA++;totalA+=lastA-ha;
                    System.out.printf("SEAL_BODY_LIVE age=%d healthBefore=%.3f after=%.3f damage=%.3f%n",age,lastA,ha,lastA-ha);
                }
                if(hb<lastB-.01f)damageB++;
                if(hd<lastD-.01f)damageD++;
                lastA=ha;lastB=hb;lastD=hd;
            }
            if(clears==0||age<LIFE+4)return;
            need(damageB==0&&damageD==0,"escaped/late player hurt: "+damageB+"/"+damageD);
            if(mode.equals("combat")){
                need(acceptedA==1&&totalA>0&&starts>=3&&clearAt>=LIFE-1,"expected one legitimate hit with natural cleanup: "+acceptedA+" START "+starts+" CLEAR "+clearAt);
                need(joined>lock.tick&&lateVisual>0,"late player must see the attack but never be a witness");
            }else{
                need(interruption&&acceptedA==0&&clearAt<=WINDUP,"obstacle/phase must cancel before live: "+clearAt+" hits="+acceptedA);
                for(var bp:wall)need(w.getBlockState(bp).is(Blocks.BEDROCK),"committed wall was modified");
            }
            System.out.printf("SEAL_BODY_NATIVE_PASS mode=%s warm=%d startPackets=%d clearAge=%d legacy=%d acceptedA=%d damage=%.3f sidelane=%d late=%d lateVisual=%d%n",
                    mode,warm,starts,clearAt,legacy,acceptedA,totalA,damageB,damageD,lateVisual);
            done=true;s.halt(false);
        }catch(Throwable t){fail(s,t);}
    }
    void drain(Fighter f,int i)throws ReflectiveOperationException{
        for(Object item;(item=f.pipe.readOutbound())!=null;){
            try{
                if(item instanceof ClientboundKeepAlivePacket k)
                    f.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
                if(item instanceof ClientboundCustomPayloadPacket packet) {
                    var p=packet.payload();
                    if(i==2&&p instanceof Protocol.State)legacy++;
                    if(!BODY.equals(p.type().id()))continue;
                    need(!mode.equals("baseline"),"typed body sweep unexpectedly exists in baseline");
                    if(i==2)need(caps,"unnegotiated body packet");
                    // Local test watches the runtime ABI by channel (can load on baseline without new classes).
                    Class<?> k=p.getClass();
                    Frame got=new Frame((long)k.getMethod("generation").invoke(p),(long)k.getMethod("castId").invoke(p),
                         (long)k.getMethod("startTick").invoke(p),(int)k.getMethod("bossId").invoke(p),(byte)k.getMethod("mode").invoke(p),
                         (double)k.getMethod("x").invoke(p),(double)k.getMethod("feet").invoke(p),(double)k.getMethod("z").invoke(p),
                         (double)k.getMethod("heading").invoke(p),(int)k.getMethod("side").invoke(p));
                    if(i==0 && got.mode==0){
                        if(lock==null){
                            lock=got;warm=w.getServer().getTickCount()-formAt;
                            firstAge=(int)(w.getGameTime()-got.tick);
                            lastA=a.p.getHealth();lastB=b.p.getHealth();lastD=d.p.getHealth();
                            need(firstAge>=0&&firstAge<=1&&caps&&legacy>0,"warning wasn't delivered at commitment");
                            double range=Math.hypot(a.p.getX()-got.x,a.p.getZ()-got.z);
                            need(range>=3.05&&range<=3.9,"unexpected target range at warning: "+range);
                            System.out.printf("SEAL_BODY_WARN warm=%d age=%d side=%d range=%.3f generation=%d cast=%d%n",warm,firstAge,got.side,range,got.generation,got.id);
                        }
                        if(got.id==lock.id){need(lock.equals(got),"body sweep changed signed origin");starts++;}
                    }else if(i==0&&lock!=null&&got.mode==1&&got.id==lock.id){
                        need(got.generation==lock.generation&&got.tick==lock.tick,"clear used incorrect identity");
                        clears++;clearAt=(int)(w.getGameTime()-lock.tick);
                        System.out.println("SEAL_BODY_CLEAR age="+clearAt);
                    }else if(i==3&&lock!=null&&got.mode==0&&got.id==lock.id){
                        need(joined>=0,"outside late actor received original WARN");
                        lateVisual++;
                    }
                }
            }finally{ReferenceCountUtil.release(item);}
        }
    }
    void fail(MinecraftServer s,Throwable t){
        t.printStackTrace();System.err.println("SEAL_BODY_NATIVE_FAIL mode="+mode+" "+r.statusLine()); done=true;s.halt(false);
    }
}
