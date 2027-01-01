package me.copimine.fabric.event;

import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.WaveOneScene;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.items.EventItems;
import me.copimine.endevent.domain.EventPhase;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.*;

/** Actual server intro, signed player, shard display, impact packet receipt and original combat cutoff. */
public final class WaveOneImpactNativeTrial implements DedicatedServerModInitializer {
    final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
    final RiftService r=RiftService.get();
    PersonalWaveReviewServer.Peer q; ServerLevel w; int stage,at;
    boolean done,displaySeen,impactReceived,growthReady,afterImpact,precombatProtected,escortChecked;
    final int expectedEscorts=Integer.getInteger("copimine.test.wave1.expectedEscorts",5);
    int sparkPackets,reversePackets,portalPackets,rimPackets,trailPackets; double grown;
    static final AABB AREA=new AABB(-30,56,-30,30,90,30);
    static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
    void inspect(Object msg,Vec3 chest){
        if(msg instanceof ClientboundBundlePacket b){for(var nested:b.subPackets())inspect(nested,chest);return;}
        if(!(msg instanceof ClientboundLevelParticlesPacket p))return;
        if(chest==null||chest.distanceTo(new Vec3(p.x(),p.y(),p.z()))>1.3)return;
        if(p.particle()==ParticleTypes.END_ROD){
            if(p.count()==5){sparkPackets++;impactReceived=true;}else if(p.count()==1)trailPackets++;
        }
        if(p.particle()==ParticleTypes.REVERSE_PORTAL&&p.count()==14)reversePackets++;
        if(p.particle()==ParticleTypes.PORTAL){
            if(p.count()==10)portalPackets++;
            else if(p.count()==1)rimPackets++;
        }
    }
    void tick(MinecraftServer s){
        if(done||s.getTickCount()<25)return;
        try{
            int now=s.getTickCount();
            if(stage==0){req(Files.exists(Path.of("loopback-fixture.marker"))&&"127.0.0.1".equals(s.getLocalIp()),"disposable only");f.build(s);w=f.w;at=now;stage=1;return;}
            var live=w.getEntitiesOfClass(RiftMobs.Carrier.class,AREA,x->x.isAlive()&&WaveOneScene.owns(x.form()));
            var main=live.stream().filter(x->!WaveOneScene.support(x.form())).toList();
            var actor=main.isEmpty()?null:main.getFirst();Vec3 chest=actor==null?null:actor.position().add(0,1.65,0);
            if(q!=null){
                me.copimine.fabric.anticheat.FixturePeer.respond(q.p,q.c,false);
                q.c.runPendingTasks();q.c.flushOutbound();
                if(stage==3)for(var packet:q.c.outboundMessages())inspect(packet,chest);
                f.drain(q);q.p.doTick();
                req(q.p.isAlive(),"fixture peer died");q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);
            }
            if(stage==1){
                if(now-at<50)return;
                q=f.connect(s,"ImpactLab",new Vec3(.5,63,8.5));f.kit(q.p);stage=2;at=now;return;
            }
            if(stage==2){
                if(now-at<75)return;
                req(r.wave(q.p,1)==1&&r.state().roster.size()==1,"native W1 entry");
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 60");
                stage=3;at=now;return;
            }
            req(now-at<550,"scene timeout "+r.statusLine());
            req(r.phase()!=EventPhase.RECOVERY_REQUIRED&&r.state().deliveries==0,"scene must not progress objective");
            if(actor==null)return;
            req(main.size()==1,"exactly one primary");
            int age=WaveOneScene.age(actor.form());
            if(!escortChecked&&age>=8){
                long n=live.stream().filter(x->WaveOneScene.support(x.form())&&x.entityTags().contains("copimine.w1.ritual.support")).count();
                req(n==expectedEscorts,"wrong actual escort count: "+n+" expected "+expectedEscorts);
                escortChecked=true;
                System.out.println("W1_VISUAL_NATIVE_ESCORTS actual="+n+" expected="+expectedEscorts);
            }
            boolean shard=!w.getEntitiesOfClass(Display.ItemDisplay.class,AREA,ent->ent.entityTags().contains("copimine.w1.ritual.shard")).isEmpty();
            if(age>=36&&age<78&&shard)displaySeen=true;
            if(age>=84){req(!shard,"decorative shard should be gone at impact");afterImpact=true;}
            if(age<WaveOneScene.INTRO){req(actor.isPermanentlyInvulnerable(),"combat starts early");precombatProtected=true;}
            if(age>=104&&age<WaveOneScene.SUPPORT&&!growthReady){
                grown=actor.getAttributeValue(Attributes.SCALE);
                double target=1+(.25+.073);
                growthReady=Math.abs(grown-target)<.015;
            }
            if(age>=WaveOneScene.INTRO){
                req(displaySeen&&afterImpact&&precombatProtected,"missing native scene receipts");
                req(impactReceived&&sparkPackets>=1&&reversePackets>=1&&portalPackets>=1&&rimPackets>=8&&trailPackets>=3,
                      "vanilla impact particle packet receipt spark="+sparkPackets+" reverse="+reversePackets+" portal="+portalPackets+" rim="+rimPackets+" trail="+trailPackets);
                req(growthReady,"growth did not finish in short window: scale="+grown);
                req(!actor.isPermanentlyInvulnerable()&&r.phase()==EventPhase.WAVE_1,"original combat boundary changed");
                long buffed=live.stream().filter(x->WaveOneScene.support(x.form())&&x.hasEffect(MobEffects.SPEED)&&x.hasEffect(MobEffects.STRENGTH)).count();
                req(escortChecked&&buffed==expectedEscorts,"all actual escorts must receive buff, expected="+expectedEscorts+" got="+buffed);
                req(r.state().deliveries==0&&q.p.getInventory().countItem(EventItems.CHARGE)==0,"unexpected free charge");
                System.out.println("W1_VISUAL_NATIVE_PASS age="+age+" growBy104="+grown+" spark="+sparkPackets+" reverse="+reversePackets+" portal="+portalPackets+" rim="+rimPackets+" trail="+trailPackets+" display=true support="+buffed+" delivery=0");
                done=true;s.halt(false);
            }
        }catch(Throwable failure){failure.printStackTrace();System.out.println("W1_VISUAL_NATIVE_FAIL "+failure);done=true;s.halt(false);}
    }
    @Override public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(this::tick);}
}
