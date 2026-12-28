package me.copimine.fabric.event;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.*;
import me.copimine.fabric.RiftMobs.Guardian;

/** Optional outer-ring rescue. No terrain edits, forced moves or client hit reports. */
public final class ArenaResonance implements DedicatedServerModInitializer {
    static final int PERIOD=400;
    private UUID boss;
    private long run;
    private final Set<UUID> warned=new HashSet<>();
    private int engaged,claimed=-1,claimedAt,previousPhase=-1;
    private List<Vec3> seals=List.of();
    private long lastTickNanos;
    private int slowTickCooldown;
    // A sweeping hit on a trial mob also hits bystanders, even when the target
    // filter rejects direct PvP. Guard damage at resolution, including arrows.
    static boolean arenaPvP(ServerPlayer target, ServerPlayer attacker) {
        if (target == attacker || target.level() != attacker.level()) return false;
        var r = RiftService.get();
        if (r == null || !r.active() || r.phase() == me.copimine.endevent.domain.EventPhase.RECOVERY_REQUIRED)
            return false;
        if (!r.state().roster.contains(target.getUUID()) && !r.state().roster.contains(attacker.getUUID()))
            return false;
        var a = r.arena();
        if (a == null || !target.level().dimension().identifier().toString().equals(a.world())) return false;
        double dy = target.getY() - a.y();
        return dy >= -12 && dy <= 42 && a.distanceSqr(target.getX(), target.getZ()) <= (double)a.radius()*a.radius();
    }
    public void onInitializeServer(){
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register(
            (life,source,amount) -> !(life instanceof ServerPlayer target
                && source.getEntity() instanceof ServerPlayer attacker && arenaPvP(target,attacker)));
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{reset();lastTickNanos=0;slowTickCooldown=0;});
    }
    private static void pruneArenaArrows(ServerLevel w,ArenaConfig a){
        double r=Math.clamp(a.radius()+18.0,24.0,96.0);
        var box=new AABB(a.x()-r,a.y()-12.0,a.z()-r,a.x()+r,a.y()+42.0,a.z()+r);
        var stuck=new ArrayList<net.minecraft.world.entity.projectile.arrow.AbstractArrow>();
        for(var arrow:w.getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.AbstractArrow.class,box)){
            if(arrow.pickup==net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.ALLOWED)continue;
            if(arrow.getDeltaMovement().lengthSqr()<1e-4){
                if(arrow.tickCount>=60){arrow.discard();}
                else if(arrow.tickCount>=18){stuck.add(arrow);}
            }
        }
        if(stuck.size()>64){
            stuck.sort((x,y)->Integer.compare(y.tickCount,x.tickCount));
            for(int i=0;i<stuck.size()-48;i++)stuck.get(i).discard();
        }
    }
    private void reset(){
        warned.clear();boss=null;engaged=0;claimed=-1;previousPhase=-1;seals=List.of();
    }
    static int family(RiftService r){
        if(RiftEffects.SEAL==null)return 0;
        try{
            var controller=(LastSealController)RiftEffects.SEAL.get(r);
            var f=controller==null?null:controller.activeFamily();
            if(f==null)return 0;
            return switch(f.name()){
                case "SWEEP360"->1;case "RING_WAVES"->2;case "ERUPTION"->3;
                case "SCATTER"->4;case "GRAB_THROW"->5;case "BEAM"->6;default->0;
            };
        }catch(IllegalAccessException ex){return 0;}
    }
    static Vec3 candidate(Vec3 center,double radius,long run,int cycle,int slot,int attempt){
        double a=Math.floorMod(run,720)*Math.PI/360+cycle*2.39996323+slot*2*Math.PI/3
                +((attempt%3)-1)*.142;
        double d=radius*(.785-.066*(attempt/3));
        return center.add(d*Math.cos(a),0,d*Math.sin(a));
    }
    static boolean walkable(ServerLevel w,BlockPos p){
        if(!w.hasChunkAt(p)||!w.getWorldBorder().isWithinBounds(p))return false;
        var floor=w.getBlockState(p.below());
        return floor.isCollisionShapeFullBlock(w,p.below())&&!floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                && w.getBlockState(p).isAir()&&w.getBlockState(p.above()).isAir();
    }
    static List<Vec3> choose(ServerLevel w,Vec3 center,double radius,long run,int cycle){
        var points=new ArrayList<Vec3>();
        for(int i=0;i<3;i++){
            next:for(int j=0;j<9;j++){
                var guess=BlockPos.containing(candidate(center,radius,run,cycle,i,j));
                for(int y:new int[]{0,1,-1,2,-2}){
                    var p=guess.above(y);
                    if(walkable(w,p)&&walkable(w,p.east())&&walkable(w,p.west())&&walkable(w,p.north())&&walkable(w,p.south())){
                        points.add(new Vec3(p.getX()+.5,p.getY()+.045,p.getZ()+.5));break next;
                    }
                }
            }
        }
        return List.copyOf(points);
    }
    static boolean live(ServerPlayer p,ServerLevel w){
        return p.level()==w&&p.isAlive()&&!p.isSpectator()&&!p.isRemoved();
    }
    private void pulse(ServerLevel w,List<ServerPlayer> players,Vec3 center,double radius){
        int age=(engaged-1)%PERIOD;
        if(age==0){
            claimed=-1;seals=choose(w,center,radius,run,engaged/PERIOD);
            if(Boolean.getBoolean("copimine.qa.finalBeam"))
                System.out.println("R81_VAULT radius="+radius+" seals="+seals.size()+" distances="+seals.stream().map(p->Math.round(p.distanceTo(center))).toList());
            if(!seals.isEmpty())for(var player:players)if(live(player,w)){
                if(engaged==1)player.sendSystemMessage(Component.literal("Бирюзовая печать лечит отряд и гасит удар по секторам"),true);
                player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.62f,.72f);
            }
        }
        if(claimed>=0||age>=372)return;
        for(int i=0;i<seals.size();i++){
            var point=seals.get(i);
            if(!walkable(w,BlockPos.containing(point)))continue;
            if(age%12==0)w.sendParticles(ParticleTypes.END_ROD,point.x,point.y+.7,point.z,4,.34,.65,.34,.008);
            if(age<16)continue;
            for(var p:players)if(live(p,w)&&p.onGround()&&!p.isPassenger()&&
               Math.abs(p.getY()-point.y)<.8&&p.position().subtract(point).horizontalDistanceSqr()<=2.25*2.25){
                claimed=i;claimedAt=engaged;
                for(var ally:players)if(live(ally,w)&&ally.position().distanceToSqr(center)<radius*radius){
                    ally.heal(3f);
                    ally.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.92f,1.44f);
                    w.sendParticles(ParticleTypes.HAPPY_VILLAGER,ally.getX(),ally.getY()+1,ally.getZ(),6,.32,.5,.32,.02);
                }
                if(Boolean.getBoolean("copimine.qa.finalBeam"))System.out.println("R81_SEAL_COLLECT slot="+i+" age="+age);
                return;
            }
        }
    }
    private void sectors(RiftService r,ServerLevel w,Guardian guardian,List<ServerPlayer> players,Vec3 center,double radius) {
        int age=VaultSector.age(engaged);
        if(age==0||age==VaultSector.WIND)warned.clear();
        if(claimed>=0 || age<VaultSector.WIND || age>VaultSector.HIT) return;
        if(age==VaultSector.WIND || age==VaultSector.HIT){
            for(var p:players) if(live(p,w))
                p.playSound(age==VaultSector.HIT?SoundEvents.ANVIL_LAND:SoundEvents.AMETHYST_BLOCK_CHIME,.69f,age==VaultSector.HIT?.54f:.70f);
        }
        if((age-VaultSector.WIND)%10==0 || age==VaultSector.HIT){
            for(int i=0;i<3;i++) for(int side:new int[]{-1,1}){
                double a=VaultSector.bearing(run,engaged,i)+side*VaultSector.ARC;
                for(int j=0;j<=4;j++){
                    double d=radius*(VaultSector.INNER+(VaultSector.OUTER-VaultSector.INNER)*j/4);
                    var point=center.add(Math.cos(a)*d,.25,Math.sin(a)*d);
                    w.sendParticles(age==VaultSector.HIT?ParticleTypes.REVERSE_PORTAL:ParticleTypes.END_ROD,
                        point.x,point.y,point.z,age==VaultSector.HIT?6:1,.08,.14,.08,.022);
                }
            }
        }
        if(age!=VaultSector.HIT)return;
        int struck=0;
        for(var p:players)if(live(p,w)&&warned.contains(p.getUUID())&&ServerPlayNetworking.canSend(p,ArenaFrame.ID)&&r.bossParticipant(p)&&!p.isPassenger()&&!p.isCreative()
                &&VaultSector.contains(p.position().subtract(center),radius,run,engaged)
                &&r.bossClear(guardian,guardian.getEyePosition(),p.getEyePosition())
                &&r.bossDamage(p,guardian,4.0))struck++;
        if(Boolean.getBoolean("copimine.qa.finalBeam"))System.out.println("R102_SECTOR_STRIKE players="+struck);
    }
    private void tick(MinecraftServer server){
        long nowNs=System.nanoTime();
        var r=RiftService.get();
        if(lastTickNanos!=0&&slowTickCooldown<=0){
            long ms=(nowNs-lastTickNanos)/1_000_000L;
            if(ms>=250L&&r.active()){
                slowTickCooldown=200;
                System.out.println("COPIMINE_SLOW_TICK ms="+ms+" wave="+r.wave()+" state="+r.state());
            }
        }
        if(slowTickCooldown>0)slowTickCooldown--;
        lastTickNanos=nowNs;
        if(!r.active()){reset();return;}
        if(server.getTickCount()%15==0){
            var aw=r.bossWorld();var aa=r.arena();
            if(aw!=null&&aa!=null)pruneArenaArrows(aw,aa);
        }
        Guardian g=r.bossMob();var a=r.bossArena();
        if(g==null||!g.isAlive()||a==null||!(g.level() instanceof ServerLevel w)){reset();return;}
        int phase=g.phase();
        if(phase<0||phase>3||a.radius()<4||a.radius()>256)return;
        if(!g.getUUID().equals(boss)||run!=r.bossGeneration()||previousPhase!=phase){
            reset();run=r.bossGeneration();boss=g.getUUID();previousPhase=phase;
        }
        var center=new Vec3(a.x(),a.y(),a.z());
        var players=r.bossPlayers();
        boolean active=phase==3&&a.radius()>=35&&r.bossVulnerable(g);
        if(active){
            engaged++;
            pulse(w,players,center,a.radius());
            sectors(r,w,g,players,center,a.radius());
        }
        if((server.getTickCount()&3)!=0&&!(active&&engaged==claimedAt&&claimed>=0))return;
        int cast=g.cast(),duration=g.castTicks(),impact=(int)(duration*.56);
        for(var skill:GuardianDirector.Skill.values())if(skill.id==cast){impact=skill.impact;break;}
        int family=phase==3?family(r):0;
        var timing=family==0?SealClock.IDLE:SealClock.read(r);
        var frame=new ArenaFrame(run,w.getGameTime(),w.dimension().identifier().toString(),g.getId(),
                phase,cast,Math.max(0,(int)g.castAge(0)),duration,impact,family,engaged,
                center,a.radius(),engaged>0?seals:List.of(),claimed,claimed<0?0:engaged-claimedAt,timing);
        for(var p:players)if(live(p,w)&&ServerPlayNetworking.canSend(p,ArenaFrame.ID)){
            ServerPlayNetworking.send(p,frame);
            int sectorAge=VaultSector.age(engaged);
            if(active&&sectorAge>=VaultSector.WIND&&sectorAge<=VaultSector.HIT-48)warned.add(p.getUUID());
        }
    }
}
