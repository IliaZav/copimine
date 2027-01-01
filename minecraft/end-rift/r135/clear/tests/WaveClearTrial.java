package me.copimine.fabric.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.items.EventItems;
import me.copimine.endevent.domain.EventPhase;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

public final class WaveClearTrial implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
    CommandDispatcher<CommandSourceStack> d;
    PersonalWaveReviewServer.Peer admin,guest,noAuth;
    int stage,at;
    long generation;
    Set<UUID> roster;
    Set<String> paid;
    UUID oldCarrier;
    byte[] originalJournal;
    Path journalPath;
    Object journalObject;
    Entity foreign,ordinary;
    ItemEntity oldCharge,ordinaryItem;
    static final BlockPos MARK=new BlockPos(25,PersonalWaveReviewServer.Y,25);
    static void req(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Field field(Class<?> owner,String name)throws ReflectiveOperationException{
        var f=owner.getDeclaredField(name);f.setAccessible(true);return f;
    }
    static Object get(Object who,String name)throws ReflectiveOperationException{
        return field(who.getClass(),name).get(who);
    }
    void phase(EventPhase p)throws Exception{
        field(RiftService.class,"phase").set(r,p);r.state().phase=p.name();
    }
    int cmd(ServerPlayer p,String text){
        try{return d.execute(text,p.createCommandSourceStack());}catch(CommandSyntaxException e){return 0;}
    }
    boolean own(Entity e){
        return e.entityTags().contains("copimine.event")&&e.entityTags().contains("copimine.gen."+generation);
    }
    List<Entity> ownActors(){
        return f.w.getEntities((Entity)null,new AABB(-45,20,-45,45,140,45),e->e.isAlive()&&own(e));
    }
    ItemStack shard(long gen,UUID from){
        ItemStack x=new ItemStack(EventItems.CHARGE);
        CustomData.update(DataComponents.CUSTOM_DATA,x,tag->{tag.putLong("copimine_attempt",gen);tag.putString("copimine_origin",from.toString());});
        return x;
    }
    void preserve(){
        req(r.state().generation==generation && r.state().roster.equals(roster) && r.state().paid.equals(paid)&&r.state().official,"prior attempt/paid/roster changed");
        req(r.state().cooldowns.getOrDefault("fixture.previous",0L)==37L,"previous wave marker lost");
        req(f.w.getBlockState(MARK).is(Blocks.DIAMOND_BLOCK),"unrelated block mutated");
        req(foreign.isAlive()&&ordinary.isAlive()&&ordinaryItem.isAlive(),"foreign entity or vanilla drop removed");
    }
    void afterClear()throws Exception{
        req(r.phase()==EventPhase.RECOVERY_REQUIRED&&r.state().progress==0,"wave not paused and zeroed");
        req(ownActors().isEmpty(),"owned mobs remain: "+ownActors().size());
        req(!oldCharge.isAlive()&&admin.p.getInventory().getItem(7).isEmpty(),"old wave charge remains");
        req(admin.p.getInventory().getItem(8).is(Items.DIAMOND),"foreign item lost");
        req(((Map<?,?>)field(WaveOneRitual.class,"scenes").get(null)).isEmpty(),"ritual task not cancelled");
        preserve();
        var runFile=(Path)field(RiftService.class,"runFile").get(r);
        var saved=RunState.load(runFile);
        req(saved!=null&&saved.generation==generation&&saved.phase.equals("RECOVERY_REQUIRED")&&saved.progress==0&&saved.paid.equals(paid)&&saved.roster.equals(roster)&&saved.official,"durable reset invalid");
        req(cmd(admin.p,"cmend wave clear")==0,"repeated clear not no-op");
        preserve();
    }
    @Override public void onInitializeServer(){
        req(Boolean.getBoolean("copimine.test.wave2")&&Files.exists(Path.of("loopback-fixture.marker")),"isolated only");
        CommandRegistrationCallback.EVENT.register((dispatcher,access,env)->d=dispatcher);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    @SuppressWarnings("unchecked")
    void tick(MinecraftServer s){
        try {
            int now=s.getTickCount();
            if(stage==0){
                if(now<45)return;
                req("127.0.0.1".equals(s.getLocalIp())&&!AuthModule.required(),"wrong fixture");
                req(d.getRoot().getChild("cmend").getChild("wave").getChild("clear")!=null,"missing /cmend wave clear node");
                f.build(s);
                admin=f.connect(s,"ClearFixtureAdmin",new Vec3(0.5,PersonalWaveReviewServer.Y,-4.5));
                guest=f.connect(s,"ClearFixtureGuest",new Vec3(3.5,PersonalWaveReviewServer.Y,-4.5));
                noAuth=f.connect(s,"ClearFixtureNoAuth",new Vec3(-3.5,PersonalWaveReviewServer.Y,-4.5));
                s.getPlayerList().op(admin.p.nameAndId());
                s.getPlayerList().op(noAuth.p.nameAndId());
                field(AuthModule.class,"required").setBoolean(null,true);
                var verified=(Set<Object>)field(AuthModule.class,"authenticated").get(null);
                verified.add(admin.p.connection);verified.add(guest.p.connection);verified.remove(noAuth.p.connection);
                req(AuthModule.isAuthenticated(admin.p)&&AuthModule.isAuthenticated(guest.p)&&!AuthModule.isAuthenticated(noAuth.p),"auth fixture");
                admin.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(Protocol.State.ID.id()))));
                req(cmd(admin.p,"cmend wave clear")==0,"idle clear mutated state");
                req(cmd(admin.p,"cmend wave 1")==1,"wave start command");
                stage=1;at=now;return;
            }
            f.drain(admin);f.drain(guest);f.drain(noAuth);
            if(stage==1){
                if(r.phase()!=EventPhase.WAVE_1 || ownActors().isEmpty()){
                    generation=r.state().generation;req(now-at<300,"wave did not create actual mobs");return;
                }
                generation=r.state().generation;
                var carrier=ownActors().stream().filter(e->e instanceof RiftMobs.Carrier).findFirst().orElse(null);
                if(carrier==null){req(now-at<300,"carrier absent");return;}
                oldCarrier=carrier.getUUID();
                journalPath=(Path)field(RiftService.class,"journalFile").get(r);
                journalObject=field(RiftService.class,"journal").get(r);
                originalJournal=Files.readAllBytes(journalPath);
                System.out.println("CLEAR_JOURNAL_WITNESS bytes="+originalJournal.length);
                r.state().official=true;r.state().paid.add("fixture-previous-wave-paid");
                r.state().cooldowns.put("fixture.previous",37L);
                roster=new LinkedHashSet<>(r.state().roster);paid=new LinkedHashSet<>(r.state().paid);
                r.state().progress=1;r.state().deliveries=1;r.state().cycles=1;
                r.state().deliveredCharges.add(UUID.nameUUIDFromBytes("fixture-prior-delivery".getBytes()).toString());
                f.w.setBlock(MARK,Blocks.DIAMOND_BLOCK.defaultBlockState(),3);
                foreign=EntityTypes.ARMOR_STAND.create(f.w,EntitySpawnReason.COMMAND);
                foreign.snapTo(20.5,PersonalWaveReviewServer.Y,20.5,0,0);foreign.addTag("copimine.event");foreign.addTag("copimine.gen."+(generation+1));req(f.w.addFreshEntity(foreign),"foreign spawn");
                ordinary=EntityTypes.COW.create(f.w,EntitySpawnReason.COMMAND);
                ordinary.snapTo(20.5,PersonalWaveReviewServer.Y,18.5,0,0);req(f.w.addFreshEntity(ordinary),"cow spawn");
                ordinaryItem=new ItemEntity(f.w,19.5,PersonalWaveReviewServer.Y+1,19.5,new ItemStack(Items.DIAMOND));req(f.w.addFreshEntity(ordinaryItem),"drop spawn");
                oldCharge=new ItemEntity(f.w,2.5,PersonalWaveReviewServer.Y+1,1.5,shard(generation,oldCarrier));oldCharge.addTag("copimine.event");req(f.w.addFreshEntity(oldCharge),"charge spawn");
                ((Set<String>)get(r,"issuedCharges")).add(oldCarrier.toString());
                admin.p.getInventory().setItem(7,shard(generation,oldCarrier));
                admin.p.getInventory().setItem(8,new ItemStack(Items.DIAMOND));
                req(cmd(guest.p,"cmend wave clear")==0&&r.phase()==EventPhase.WAVE_1&&r.state().progress==1,"signed guest accepted");
                req(cmd(noAuth.p,"cmend wave clear")==0&&r.phase()==EventPhase.WAVE_1,"unauth OP accepted");
                req(cmd(admin.p,"cmend wave clear")==1,"authorized wave clear failed");
                afterClear();req(r.state().deliveries==0&&r.state().cycles==0&&r.state().deliveredCharges.isEmpty(),"wave 1 counters not reset");
                req(Arrays.equals(originalJournal,Files.readAllBytes(journalPath)),"clear changed prior arena journal bytes");
                System.out.println("CLEAR_CASE_W1_PASS guestDenied=true authDenied=true repeatNoop=true durable=true originalWorld=true");
                stage=2;at=now;return;
            }
            if(stage==2){
                if(now-at<30){req(ownActors().isEmpty()&&r.phase()==EventPhase.RECOVERY_REQUIRED,"wave respawned during pause");return;}
                req(cmd(admin.p,"cmend wave 1")==1,"restart command failed");
                stage=3;at=now;return;
            }
            if(stage==3){
                var fresh=ownActors().stream().filter(e->e instanceof RiftMobs.Carrier&&!e.getUUID().equals(oldCarrier)).findFirst().orElse(null);
                if(r.phase()!=EventPhase.WAVE_1||fresh==null){req(now-at<400,"restart did not spawn new native carrier");return;}
                preserve();req(r.state().progress==0&&r.state().deliveries==0,"restart used stale progress");
                req(Arrays.equals(originalJournal,Files.readAllBytes(journalPath))&&field(RiftService.class,"journal").get(r)==journalObject,"restart discarded or rewrote existing arena journal");
                req(cmd(admin.p,"cmend wave clear")==1,"second attempt clear failed");
                preserve();
                System.out.println("CLEAR_CASE_RESTART_PASS newNativeCarrier=true sameRun=true journalByteIdentical=true");
                // Reattach the persisted native journal after losing its
                // process-local pointer (crash/reload ownership witness).
                journalObject=field(RiftService.class,"journal").get(r);
                field(RiftService.class,"journal").set(r,null);
                oldCarrier=fresh.getUUID();
                req(cmd(admin.p,"cmend resume")==1,"resume command");
                stage=4;at=now;return;
            }
            if(stage==4){
                var fresh=ownActors().stream().filter(e->e instanceof RiftMobs.Carrier&&!e.getUUID().equals(oldCarrier)).findFirst().orElse(null);
                if(r.phase()!=EventPhase.WAVE_1||fresh==null){req(now-at<400,"journal reattach restart failed");return;}
                req(field(RiftService.class,"journal").get(r)!=null&&field(RiftService.class,"journal").get(r)!=journalObject,"disk journal was not reattached");
                req(Arrays.equals(originalJournal,Files.readAllBytes(journalPath)),"cold journal bytes changed");
                req(!r.state().cooldowns.containsKey("cmend.waveClear"),"pause marker survived successful resume");
                preserve();
                req(cmd(admin.p,"cmend wave clear")==1,"third W1 clear");
                // Starting a different explicit nonofficial test wave retains
                // the existing admin jump semantics. Our following synthetic
                // prior-wave objective receipts model a legitimate W1 finish.
                r.state().official=false;
                req(cmd(admin.p,"cmend wave 2")==1,"Wave II setup");
                stage=5;at=now;
                System.out.println("CLEAR_CASE_DISK_REATTACH_PASS journalBytesPreserved=true markerRetired=true");
                return;
            }
            if(stage==5){
                if(r.phase()!=EventPhase.WAVE_2||WaveTwoPersonal.nativeLive()==0){
                    req(now-at<950,"Wave II native actor not spawned: "+r.phase());
                    return;
                }
                r.state().official=true;r.state().deliveries=3;r.state().cycles=7;
                String completed=UUID.nameUUIDFromBytes("fixture-completed-wave-one".getBytes()).toString();
                r.state().deliveredCharges.add(completed);
                r.state().paid.add("fixture-wave-one-paid");
                r.state().cooldowns.put("fixture.previous",37L);
                r.state().cooldowns.put("w2.personal."+admin.p.getUUID(),1L);
                r.state().cooldowns.put("w2_intro_seen",1L);r.state().progress=1;
                paid=new LinkedHashSet<>(r.state().paid);
                var w2Foreign=EntityTypes.ARMOR_STAND.create(f.w,EntitySpawnReason.COMMAND);
                w2Foreign.snapTo(20.5,PersonalWaveReviewServer.Y,20.5,0,0);
                w2Foreign.addTag("copimine.event");w2Foreign.addTag("copimine.gen."+(generation+1));
                req(f.w.addFreshEntity(w2Foreign),"W2 foreign spawn");
                req(cmd(admin.p,"cmend wave clear")==1,"Wave II clear");
                req(r.phase()==EventPhase.RECOVERY_REQUIRED&&r.state().wave==2&&r.state().progress==0,"Wave II paused progress");
                req(WaveTwoPersonal.nativeLive()==0&&w2Foreign.isAlive(),"Wave II actors not scoped");
                req(r.state().deliveries==3&&r.state().cycles==7&&r.state().deliveredCharges.contains(completed),"previous Wave I progress erased");
                req(r.state().paid.equals(paid)&&r.state().roster.equals(roster)&&r.state().generation==generation&&r.state().official,"previous attempt data changed");
                req(r.state().cooldowns.keySet().stream().noneMatch(k->k.startsWith("w2.")||k.equals("w2_intro_seen")),"Wave II receipts not reset");
                req(r.state().cooldowns.getOrDefault("fixture.previous",0L)==37L&&f.w.getBlockState(MARK).is(Blocks.DIAMOND_BLOCK),"other history/block changed");
                req(cmd(admin.p,"cmend wave clear")==0,"Wave II repeated clear changed state");
                req(cmd(admin.p,"cmend resume")==1,"Wave II resume");
                stage=6;at=now;System.out.println("CLEAR_CASE_W2_PASS priorWaveProgress=true actualNativeActorsCleared=true paidPreserved=true");return;
            }
            if(stage==6){
                if(r.phase()!=EventPhase.WAVE_2){req(now-at<400,"Wave II resume failed");return;}
                req(r.state().deliveries==3&&r.state().cycles==7&&r.state().paid.equals(paid)&&r.state().official,"Wave II resumed with previous progress lost");
                req(cmd(admin.p,"cmend wave clear")==1,"second Wave II clear");
                // Explicit no-op in a native boss FSM, with a real guardian
                // witness, then intermission. Never run the actual boss fight.
                var boss=RiftMobs.GUARDIAN.create(f.w,EntitySpawnReason.COMMAND);
                boss.snapTo(1.5,PersonalWaveReviewServer.Y,1.5,0,0);
                boss.addTag("copimine.event");boss.addTag("copimine.gen."+generation);
                req(f.w.addFreshEntity(boss)&&boss.isAlive(),"boss witness spawn");
                field(RiftService.class,"bossId").set(r,boss.getUUID());
                phase(EventPhase.BOSS_ACTIVE);r.state().wave=8;
                float hp=boss.getHealth();int prev=r.state().progress;
                req(cmd(admin.p,"cmend wave clear")==0&&r.phase()==EventPhase.BOSS_ACTIVE&&r.state().progress==prev&&boss.isAlive()&&boss.getHealth()==hp,"boss changed");
                phase(EventPhase.INTERMISSION_2);r.state().wave=2;
                req(cmd(admin.p,"cmend wave clear")==0&&r.phase()==EventPhase.INTERMISSION_2&&boss.isAlive(),"intermission changed");
                boss.discard();
                System.out.println("CLEAR_CASE_NOOP_PASS liveBossUntouched=true intermissionUntouched=true");
                System.out.println("WAVE_CLEAR_PASS");
                stage=99;s.halt(false);return;
            }
        } catch(Throwable t){System.err.println("CLEAR_CASE_FAIL "+t);t.printStackTrace();stage=99;s.halt(false);}
    }
}