package me.copimine.fabric.event;

import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.*;
import me.copimine.fabric.items.EventItems;
import me.copimine.endevent.domain.EventPhase;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Native disposable QA. Only fixture healing/teleport; all objective progress from real damage/pickup/use. */
public final class WaveOneScaleNativeTrial implements DedicatedServerModInitializer {
    final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
    final RiftService r=RiftService.get();
    final int members=Integer.getInteger("copimine.test.wave2.members",1);
    final List<PersonalWaveReviewServer.Peer> peers=new ArrayList<>();
    final List<String> failed=new ArrayList<>();
    int stage,at,seq,holdAt,damageEvents,acceptedDamage,expectedEscorts,expectedHunts;
    boolean done,countChecked,hunterChecked,holdFailed;
    ServerLevel w; ServerPlayer holder; UUID origin;
    long samples; double msptSum,msptMax;
    static final Vec3 CORE=new Vec3(.5,63,.5);
    static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
    void check(String name,boolean pass,String details){
        System.out.println("W1_SCALE_CASE_"+(pass?"PASS ":"FAIL ")+name+" "+details);
        if(!pass)failed.add(name);
    }
    static int baseEscort(int n,int cycle){return Math.min(25,4+Math.clamp((long)n,1,20)+(cycle-1)*(n<3?1:2));}
    static int baseHunt(int n,int cycle){return Math.min(20,3+(int)Math.ceil(Math.clamp((long)n,1,20)*.87)+(cycle-1)*(n<3?1:2));}
    List<me.copimine.fabric.RiftMobs.Carrier> carriers(){return w.getEntitiesOfClass(me.copimine.fabric.RiftMobs.Carrier.class,
        new AABB(-30,56,-30,30,90,30),x->x.isAlive()&&WaveOneScene.owns(x.form()));}
    List<ItemEntity> drops(){return w.getEntitiesOfClass(ItemEntity.class,new AABB(-30,56,-30,30,90,30),
        x->x.isAlive()&&x.getItem().is(EventItems.CHARGE));}
    long tagged(String tag){return carriers().stream().filter(c->c.entityTags().contains(tag)).count();}
    int slot(ServerPlayer p){for(int i=0;i<9;i++)if(p.getInventory().getItem(i).is(EventItems.CHARGE))return i;return -1;}
    ChargeChannel hold()throws Exception {var x=RiftService.class.getDeclaredField("chargeHold");x.setAccessible(true);return (ChargeChannel)x.get(r);}
    PersonalWaveReviewServer.Peer holderPeer(){return peers.stream().filter(q->q.p==holder).findFirst().orElseThrow();}
    int wireFlags(){f.drain(holderPeer());var states=holderPeer().bossStates;return states.isEmpty()?0:states.getLast().flags();}
    int wireProgress(){return (wireFlags()>>>8)&511;}
    boolean wireActive(){return (wireFlags()&(1<<17))!=0;}
    void nearCore(double offset){var c=r.arena().core();holder.connection.teleport(c.getX()+.5,c.getY(),c.getZ()+.5+offset,0,0);}
    void startHold()throws Exception{
        int k=slot(holder);req(k>=0,"genuine shard missing");
        holder.getInventory().setSelectedSlot(k);holder.connection.send(new ClientboundSetHeldSlotPacket(k));
        nearCore(2.5);
        f.drain(peers.stream().filter(q->q.p==holder).findFirst().orElseThrow());
        // Actual native ChargeItem.use, not direct ledger edits.
        var use=holder.getMainHandItem().getItem().use(w,holder,InteractionHand.MAIN_HAND);
        req(holder.isUsingItem() && hold().players().contains(holder.getUUID()),"native charge start refused use="+use+" held="+holder.getMainHandItem()+" phase="+r.phase()+" participant="+r.participant(holder)+" pos="+holder.position()+" core="+r.arena().core());
    }
    @Override public void onInitializeServer(){
        req(Files.exists(Path.of("loopback-fixture.marker"))&&Boolean.getBoolean("copimine.ac.testMode"),"disposable only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((life,d,base,taken,blocked)->{
            if(holder!=null&&life==holder&&stage>=7&&stage<=12&&taken>0&&!blocked)damageEvents++;
        });
    }
    void tick(MinecraftServer s) {
        if(done||s.getTickCount()<25)return;
        try{
            int now=s.getTickCount();
            for(var q:peers) {
                me.copimine.fabric.anticheat.FixturePeer.respond(q.p,q.c,false);
                f.drain(q);q.p.doTick();
                req(q.p.isAlive(),"fixture peer died");
                q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);
            }
            if(stage>=3){samples++;double mspt=s.getCurrentSmoothedTickTime();msptSum+=mspt;msptMax=Math.max(msptMax,mspt);}
            if(stage==0){
                req("127.0.0.1".equals(s.getLocalIp()),"loopback only");f.build(s);w=f.w;
                stage=1;at=now;return;
            }
            if(stage==1){
                if(now-at<50)return;
                for(int i=0;i<members;i++){double a=i*Math.PI*2/members;
                    var q=f.connect(s,"ScaleLab"+i,new Vec3(.5+Math.sin(a)*8,63,.5+Math.cos(a)*8));
                    f.kit(q.p);peers.add(q);
                }
                stage=2;at=now;return;
            }
            if(stage==2){
                if(now-at<75)return;
                req(r.wave(peers.getFirst().p,1)==1,"actual wave entry");req(r.state().roster.size()==members,"roster size");
                expectedEscorts=Math.min(79,5*(baseEscort(members,1)+1)-1);
                expectedHunts=Math.min(60,5*baseHunt(members,1));
                stage=3;at=now;return;
            }
            req(r.phase()!=EventPhase.RECOVERY_REQUIRED,"unexpected recovery "+r.statusLine());
            if(stage==3){
                req(now-at<500,"no primary carrier");
                var live=carriers();var primary=live.stream().filter(c->!WaveOneScene.support(c.form())).toList();
                if(primary.isEmpty())return;
                req(primary.size()==1,"multiple main carriers");
                var c=primary.getFirst();int age=WaveOneScene.age(c.form());
                if(!countChecked&&age>=8){
                    countChecked=true;
                    long actual=tagged("copimine.w1.ritual.support");
                    check("ESCORT_COUNT_5X",actual==expectedEscorts,"party="+members+" actualEscort="+actual+" expected="+expectedEscorts+" main="+primary.size());
                    check("SINGLE_PRIMARY",primary.size()==1&&r.state().deliveries==0,"unchanged three-stage charge start");
                }
                if(age<WaveOneScene.INTRO)return;
                origin=c.getUUID();var p=peers.getFirst().p;
                p.connection.teleport(c.getX()+1.0,63,c.getZ(),0,0);
                if(c.hurtServer(w,p.damageSources().playerAttack(p),4096f)&&!c.isAlive()){
                    stage=4;at=now;return;
                }
                return;
            }
            if(stage==4){
                req(now-at<100,"genuine shard from primary death absent");
                for(var q:peers)if(slot(q.p)>=0)holder=q.p;
                if(holder==null){
                    var drop=drops().stream().findFirst().orElse(null);if(drop==null)return;
                    holder=peers.getFirst().p;
                    holder.connection.teleport(drop.getX(),drop.getY(),drop.getZ(),0,0);
                    drop.playerTouch(holder);if(slot(holder)<0){holder=null;return;}
                }
                var custom=holder.getInventory().getItem(slot(holder)).get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                req(custom!=null&&origin.toString().equals(custom.copyTag().getStringOr("copimine_origin","")),"not real issued shard origin");
                check("ONE_GENUINE_SHARD",peers.stream().mapToInt(q->q.p.getInventory().countItem(EventItems.CHARGE)).sum()==1&&drops().isEmpty(),"real carrier death+pickup origin="+origin);
                nearCore(2.5);
                stage=5;at=now;return;
            }
            if(stage==5){
                // Hold off delivery to let the real pursuit finish its spawn budget.
                long actual=tagged("copimine.w1.hunter");
                if(now-at<Math.max(180,expectedHunts*8)&&actual<expectedHunts)return;
                hunterChecked=true;
                check("HUNTER_COUNT_5X",actual==expectedHunts,"party="+members+" actualHunters="+actual+" expected="+expectedHunts);
                startHold();stage=6;at=now;return;
            }
            if(stage==6){
                holder.setDeltaMovement(Vec3.ZERO); if(now%10==0)nearCore(2.5);
                if(now-at<90)return;
                int before=hold().chargeTicks(holder.getUUID());
                holder.releaseUsingItem();
                int after=hold().chargeTicks(holder.getUUID());
                check("SEGMENT_RELEASE",before>=85&&before<=95&&after==75&&!holder.isUsingItem()&&!hold().players().contains(holder.getUUID())&&r.state().deliveries==0&&slot(holder)>=0,"before="+before+" released="+after);
                stage=7;at=now;return;
            }
            if(stage==7){
                if(now-at<12)return;
                check("PAUSED_WIRE",wireProgress()==75&&!wireActive()&&(wireFlags()&8)!=0,"wire="+wireProgress()+" flags="+wireFlags());
                check("IDLE_NO_ADVANCE",hold().chargeTicks(holder.getUUID())==75,"paused="+hold().chargeTicks(holder.getUUID()));
                startHold();
                check("RESUME_AT_75",hold().chargeTicks(holder.getUUID())==75,"resume="+hold().chargeTicks(holder.getUUID()));
                stage=8;at=now;return;
            }
            if(stage==8){
                holder.setDeltaMovement(Vec3.ZERO); if(now%10==0)nearCore(2.5);
                if(now-at<90)return;
                nearCore(10.5);stage=10;at=now;return;
            }
            if(stage==10){
                if(now-at<5)return;
                check("RANGE_PAUSE_150",!holder.isUsingItem()&&hold().chargeTicks(holder.getUUID())==150&&r.state().deliveries==0&&slot(holder)>=0,"range checkpoint="+hold().chargeTicks(holder.getUUID()));
                startHold();
                check("RESUME_AT_150",hold().chargeTicks(holder.getUUID())==150,"resume="+hold().chargeTicks(holder.getUUID()));
                stage=9;at=holdAt=now;damageEvents=0;return;
            }
            if(stage==9){
                int age=now-holdAt; holder.setDeltaMovement(Vec3.ZERO);
                if(r.state().deliveries==0&&age%25==0&&age>=25&&age<150){
                    nearCore(2.5);
                    float b=holder.getHealth();
                    boolean hit=holder.hurtServer(w,holder.damageSources().generic(),3f);
                    if(hit&&holder.getHealth()<b)acceptedDamage++;
                }
                if(r.state().deliveries==0&&!holder.isUsingItem()&&age<150){
                    check("DAMAGE_DOES_NOT_CANCEL",false,"age="+age+" actualDamageEvents="+damageEvents+" directDamage="+acceptedDamage+" ticks="+hold().chargeTicks(holder.getUUID()));
                    holdFailed=true;finish(s);return;
                }
                if(r.state().deliveries>0){
                    check("DAMAGE_DOES_NOT_CANCEL",damageEvents>0,"actualDamageEvents="+damageEvents+" directDamage="+acceptedDamage+" elapsed="+age);
                    check("NATIVE_REMAINING_150",age>=149&&age<=152&&r.state().deliveries==1&&r.state().deliveredCharges.size()==1&&slot(holder)<0,"elapsed="+age+" deliveries="+r.state().deliveries+" ledger="+r.state().deliveredCharges.size());
                    check("TARGET_STILL_THREE",WaveOneRitual.target(r)==2&&r.phase()==EventPhase.WAVE_1,"second cycle follows exactly one delivery");
                    finish(s);return;
                }
                req(age<340,"native complete did not fire");return;
            }
        }catch(Throwable e){e.printStackTrace();check("FIXTURE_FATAL",false,String.valueOf(e));finish(s);}
    }
    void finish(MinecraftServer s){
        done=true;
        System.out.printf(Locale.ROOT,"W1_SCALE_PERF members=%d samples=%d meanSmoothedMSPT=%.3f peakSmoothedMSPT=%.3f%n",members,samples,msptSum/Math.max(1,samples),msptMax);
        System.out.println("W1_SCALE_"+(failed.isEmpty()?"PASS":"FAIL")+" members="+members+" failed="+failed);
        s.halt(false);
    }
}
