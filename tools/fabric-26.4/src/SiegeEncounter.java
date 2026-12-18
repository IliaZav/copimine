package me.copimine.fabric;

import java.util.*;
import me.copimine.fabric.event.ArenaConfig;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import static me.copimine.endevent.domain.RiftRamPolicy.*;
import static me.copimine.fabric.SiegeDrive.*;

/** Owns movement, collisions and stomp clocks for exactly one Wave 6 ram. */
public final class SiegeEncounter implements Trample.Output {
    private final ServerLevel world;
    private final RiftMobs.Ram ram;
    private final ArenaConfig arena;
    private RiftMobs.Tower tower;
    private RiftMobs.Harbinger sentinel;
    public boolean owns(RiftMobs.Harbinger h){return h==sentinel && tower!=null && tower.isAlive() && !tower.collapsing();}
    private long nextDeploy;
    private final List<RiftMobs.Tower> bastions=new ArrayList<>(2);
    private boolean deployed;
    public RiftMobs.Tower reinforcement(){
        if(deployed || tower==null || tower.collapsing() || tower.progress(0)<1)return null;
        deployed=true;
        return tower;
    }
    public String objective(){
        if(ram.armour()==0)return "Броня разбита • добейте тарана";
        return SiegePlan.values()[7-ram.armour()].title+" • направьте таран в башню";
    }
    private boolean arranged;
    private void fortify(){
        bastions.removeIf(b->{
            if(!b.collapsing() && b.progress(0)>.4 && b.progress(0)<.58
                    && !world.getEntities(b,b.getBoundingBox(),e->e instanceof LivingEntity).isEmpty())shatter(b);
            if(b.collapsing() && b.progress(0)>=1)b.discard();
            return !b.isAlive();
        });
        if(arranged || tower==null || tower.collapsing() || tower.progress(0)<.35f)return;
        arranged=true;
        var path=tower.position().subtract(ram.position()).multiply(1,0,1);
        double heading=Math.atan2(path.z,path.x);
        // Keep the entire bait lane open, including the exit behind the tower.
        for(int i=0;i<14 && bastions.size()<8;i++){
            double a=heading+i*Math.PI/7+tower.form()*.43;
            double radius=arena.radius()*(i%2==0?.41:.78);
            double x=Math.floor(arena.x()+Math.cos(a)*radius)+.5;
            double z=Math.floor(arena.z()+Math.sin(a)*radius)+.5;
            if(Math.abs((x-ram.getX())*Math.sin(heading)-(z-ram.getZ())*Math.cos(heading))<5)continue;
            var wall=RiftMobs.BASTION.create(world,EntitySpawnReason.EVENT);
            if(wall==null)continue;
            wall.snapTo(x,tower.getY(),z,0,0);
            var box=wall.getBoundingBox();
            if(!world.getWorldBorder().isWithinBounds(box)||!world.noCollision(wall,box)||
                    world.containsAnyLiquid(box)||world.noCollision(wall,box.move(0,-.08,0))||
                    !world.getEntities(wall,box.inflate(1),e->e instanceof LivingEntity).isEmpty())continue;
            wall.addTag("copimine.event");wall.addTag("copimine.gen."+ram.generation());
            wall.setup(ram.generation(),8);wall.animate(false);
            if(world.addFreshEntity(wall)){bastions.add(wall);sound(wall,SoundEvents.ANVIL_LAND,.6f);}
        }
    }
    private void shatter(RiftMobs.Tower wall){
        if(wall.collapsing())return;
        wall.animate(true);sound(wall,SoundEvents.GENERIC_EXPLODE.value(),.9f);
        world.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                wall.getX(),wall.getY()+1,wall.getZ(),16,1,.6,1,.03);
    }
    private void deploySentinel(){
        if(world.getGameTime()<nextDeploy)return;
        nextDeploy=world.getGameTime()+60;
        var h=RiftMobs.HARBINGER.create(world,EntitySpawnReason.EVENT);
        if(h==null)return;
        h.snapTo(tower.getX(),tower.getBoundingBox().maxY+.04,tower.getZ(),0,0);
        if(!world.noCollision(h,h.getBoundingBox()))return;
        h.setNoGravity(true);
        h.addTag("copimine.event");h.addTag("copimine.gen."+ram.generation());
        h.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
        h.setDropChance(EquipmentSlot.MAINHAND,0);
        h.nextShot=world.getGameTime()+35;
        if(world.addFreshEntity(h)){
            sentinel=h;sound(h,SoundEvents.SKELETON_AMBIENT,.65f);
        }
    }
    private List<ServerPlayer> party=List.of();
    private SiegeDrive drive;
    private Trample stomp;
    private UUID focus;
    private int rest,charges,blocked;
    private final SiegeBattery battery;
    private Vec3 recoil=Vec3.ZERO;
    private int retreat;
    private double run,floor;
    private long nextCharge, nextBash, bashAt;
    private double bashHeading;
    private static final double BASH_RADIUS=3.45,BASH_ANGLE=.94;
    private static final int BASH_TELL=14;
    public SiegeEncounter(ServerLevel world,RiftMobs.Ram ram,ArenaConfig arena){
        this.world=world;this.ram=ram;this.arena=arena;
        ram.setNoAi(true);battery=new SiegeBattery(world);
    }
    private void sound(Entity e,SoundEvent sound,float pitch){
        world.playSound(null,e.blockPosition(),sound,SoundSource.HOSTILE,1.5f,pitch);
    }
    private boolean raise(int stage){
        var t=RiftMobs.TOWER.create(world,EntitySpawnReason.EVENT);
        if(t==null)return false;
        int arenaY=BlockPos.containing(arena.x(),arena.y(),arena.z()).getY();
        if(!SiegePlacement.find(arena.x(),arena.z(),arena.radius(),arenaY,ram.getBlockY(),stage,blocked,site->{
            var at=new BlockPos(site.x(),site.y(),site.z());
            // A central support and clear feet are cheap rejections; a terrace is
            // only accepted after validating its entire footprint below and above.
            if(world.isOutsideBuildHeight(at.below()) || !world.hasChunkAt(at))return false;
            if(!world.getBlockState(at.below()).isFaceSturdy(world,at.below(),net.minecraft.core.Direction.UP))
                return false;
            t.snapTo(site.x()+.5,site.y(),site.z()+.5,0,0);
            var b=t.getBoundingBox();
            if(world.isOutsideBuildHeight(BlockPos.containing(b.minX,Math.nextDown(b.maxY),b.minZ)) || !world.getWorldBorder().isWithinBounds(b)
                    || arena.distanceSqr(b.minX,b.minZ)>arena.radius()*arena.radius()
                    || arena.distanceSqr(b.minX,b.maxZ)>arena.radius()*arena.radius()
                    || arena.distanceSqr(b.maxX,b.minZ)>arena.radius()*arena.radius()
                    || arena.distanceSqr(b.maxX,b.maxZ)>arena.radius()*arena.radius()
                    || !world.hasChunksAt(BlockPos.containing(b.minX,b.minY,b.minZ),BlockPos.containing(b.maxX,b.maxY,b.maxZ))
                    || !world.noCollision(t,b) || world.containsAnyLiquid(b)
                    || !world.getEntities(t,b,e->e instanceof LivingEntity).isEmpty())return false;
            for(double x=b.minX+.5;x<b.maxX;x++)for(double z=b.minZ+.5;z<b.maxZ;z++){
                var support=BlockPos.containing(x,b.minY-.01,z);
                if(!world.getBlockState(support).isFaceSturdy(world,support,net.minecraft.core.Direction.UP))
                    return false;
            }
            return true;
        }))return false;
        t.addTag("copimine.event");t.addTag("copimine.gen."+ram.generation());
        t.setup(ram.generation(),stage+1);
        t.animate(false);
        if(!world.addFreshEntity(t))return false;
        tower=t;rest=54;blocked=0;deployed=false;arranged=false;
        sound(t,SoundEvents.BEACON_ACTIVATE,.6f);
        return true;
    }
    private double contact(Entity e,Vec3 delta) {
        var b=e.getBoundingBox();
        var r=ram.getBoundingBox();
        if(r.maxY<=b.minY || r.minY>=b.maxY)return Double.POSITIVE_INFINITY;
        return sweep(delta.x,delta.z,b.minX-r.maxX,b.minZ-r.maxZ,b.maxX-r.minX,b.maxZ-r.minZ);
    }
    private boolean supports(Vec3 step){
        var box=ram.getBoundingBox();
        var next=box.move(step);
        var path=box.expandTowards(step);
        double limit=Math.pow(arena.radius(),2);
        return arena.distanceSqr(next.minX,next.minZ)<=limit && arena.distanceSqr(next.minX,next.maxZ)<=limit
            && arena.distanceSqr(next.maxX,next.minZ)<=limit && arena.distanceSqr(next.maxX,next.maxZ)<=limit
            && world.hasChunksAt(BlockPos.containing(path.minX,path.minY,path.minZ),BlockPos.containing(path.maxX,path.maxY,path.maxZ))
            && world.getWorldBorder().isWithinBounds(path) && world.noCollision(ram,path) && !world.containsAnyLiquid(path)
            && !world.noCollision(null,next.move(0,-.09,0));
    }
    private boolean move(Vec3 step) {
        var next=ram.position().add(step);
        if(!supports(step))return false;
        ram.move(MoverType.SELF,step);
        return ram.position().distanceToSqr(next)<1e-8;
    }
    private void warnCharge(float yaw){
        var from=ram.position().add(0,.35,0);
        double a=Math.toRadians(yaw);
        var direction=new Vec3(-Math.sin(a),0,Math.cos(a));
        double length=0;
        for(int i=1;i<=19;i++){
            // Sample the whole width; do not warn through cliffs or a door-sized gap.
            if(!supports(direction.scale(i)))break;
            length=i;
        }
        if(length==0)return;
        var end=from.add(direction.scale(length));
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Fx.ID))
            ServerPlayNetworking.send(p,new Protocol.Fx(Protocol.Fx.BEAM,from.x,from.y,from.z,
                    end.x,end.y,end.z,0xC68A59,BRACE,"trial_warning"));
    }
    private void turn(float yaw){
        ram.setYRot(yaw);ram.setYBodyRot(yaw);ram.setYHeadRot(yaw);
    }
    // Give a player holding the line in front of a tower a chance to draw the next rush.
    private double baitScore(ServerPlayer player){
        var v=player.position().subtract(ram.position()).multiply(1,0,1);
        double score=v.length()+(ram.hasLineOfSight(player)?0:20);
        if(tower!=null && v.length()>5){
            var t=tower.position().subtract(ram.position()).multiply(1,0,1);
            double along=t.dot(v.normalize());
            if(along>4 && along<v.length()+12 && t.subtract(v.normalize().scale(along)).length()<4)score-=14;
        }
        return score;
    }
    public boolean advance(List<ServerPlayer> players) {
        party=players;
        if(tower!=null && !tower.isAlive())return false;
        if(tower!=null && !tower.collapsing() && tower.form()==5 && tower.progress(0)>=1 && sentinel==null)
            deploySentinel();
        fortify();
        battery.tick(tower,party);
        if(rest>0){rest--;if(rest==0 && drive==null && stomp==null)ram.motion(0);return true;}
        if(retreat>0){
            ram.motion(0);
            retreat--;
            if(!move(recoil)){
                var tangent=new Vec3(-recoil.z,0,recoil.x);
                if(!move(recoil.add(tangent).scale(.7)) && !move(recoil.subtract(tangent).scale(.7)))retreat=0;
            }
            return true;
        }
        if(tower!=null && tower.collapsing()){tower.discard();tower=null;}
        if(tower==null && ram.armour()>0){
            if(!raise(7-ram.armour())){rest=19;return ++blocked<15;}
            return true;
        }
        if(party.isEmpty()){
            drive=null;stomp=null;focus=null;bashAt=0;ram.stopStomp();ram.motion(0);return true;
        }
        var target=party.stream().filter(p->p.getUUID().equals(focus)).findFirst().orElseGet(()->
            party.stream().min(Comparator.comparingDouble(this::baitScore)).orElseThrow());
        focus=target.getUUID();
        var delta=target.position().subtract(ram.position());
        long now=world.getGameTime();
        if(stomp!=null){
            float elapsed=ram.stompTime(0);
            if(elapsed<RamMotion.WINDUP)return true;
            var s=RamMotion.march(ram.getYRot(),delta.x,delta.z,elapsed,ram.beats());
            turn(s.yaw());
            move(new Vec3(s.dx(),0,s.dz()));
            var bodies=new ArrayList<Trample.Body>();
            for(var p:party)bodies.add(new Trample.Body(p.getUUID(),p.getX(),p.getZ(),p.getY()-floor,p.onGround()));
            if(!stomp.advance(ram.getX(),ram.getZ(),ram.getYRot(),bodies,this)){
                stomp=null;ram.stopStomp();rest=20;focus=null;
            }
            return true;
        }
        if(bashAt>0){
            if(now<bashAt)return true;
            bashAt=0;nextBash=now+48;rest=14;ram.motion(4);
            for(var p:party){
                var local=p.position().subtract(ram.position());
                double along=local.x*Math.cos(bashHeading)+local.z*Math.sin(bashHeading);
                if(local.horizontalDistanceSqr()>BASH_RADIUS*BASH_RADIUS || Math.abs(local.y)>1.45
                        || along<local.horizontalDistance()*Math.cos(BASH_ANGLE) || !ram.hasLineOfSight(p))continue;
                var source=ram.damageSources().mobAttack(ram);
                if(p.hurtServer(world,source,8))p.knockback(.88,-local.x,-local.z,source,5);
            }
            sendBash(0xECAF75,12,"hit");
            sound(ram,SoundEvents.RAVAGER_ATTACK,.86f);
            return true;
        }
        if(drive==null && ram.armour()==0 && now>=nextBash && now<nextCharge && charges<2
                && delta.horizontalDistanceSqr()<=BASH_RADIUS*BASH_RADIUS && Math.abs(delta.y)<1.45
                && ram.hasLineOfSight(target)){
            bashHeading=Math.atan2(delta.z,delta.x);bashAt=now+BASH_TELL;ram.motion(2);
            turn((float)Math.toDegrees(bashHeading)-90);
            sendBash(0xBC8B55,BASH_TELL,"trial_warning");
            sound(ram,SoundEvents.RAVAGER_AMBIENT,.62f);
            return true;
        }
        if(drive==null){
            if(charges>=2){
                charges=0;floor=ram.getY();
                Set<UUID> ids=new HashSet<>();
                for(var p:party)ids.add(p.getUUID());
                stomp=new Trample(ids);
                ram.beginStomp(now,ids.size());
                sound(ram,SoundEvents.RAVAGER_ROAR,.55f);
                return true;
            }
            if(now<nextCharge){
                var walk=RamMotion.march(ram.getYRot(),delta.x,delta.z,-1,5);
                turn(walk.yaw());
                if(delta.horizontalDistanceSqr()>100){
                    var stride=new Vec3(walk.dx(),0,walk.dz());
                    if(!move(stride)){
                        var side=new Vec3(-stride.z,0,stride.x);
                        if(!move(side))move(side.scale(-1));
                    }
                }
                return true;
            }
            drive=new SiegeDrive(ram.getYRot());run=0;charges++;
            nextCharge=now+CHARGE_COOLDOWN_TICKS;
        }
        var s=drive.advance(delta.x,delta.z);
        turn(s.yaw());
        if(s.age()==0){
            ram.motion(s.phase().ordinal()+1);
            switch(s.phase()){
                case AIMING -> sound(ram,SoundEvents.RAVAGER_AMBIENT,.8f);
                case BRACING -> {sound(ram,SoundEvents.RAVAGER_ROAR,.72f);warnCharge(s.yaw());}
                case RUNNING -> sound(ram,SoundEvents.RAVAGER_ATTACK,.8f);
                case DONE -> {drive=null;ram.motion(0);focus=null;}
                default -> {}
            }
        }
        if(s.phase()!=Phase.RUNNING)return true;
        var step=new Vec3(s.dx(),0,s.dz()).scale(chargeSpeed(7-ram.armour())/.94);
        double first=tower==null?Double.POSITIVE_INFINITY:contact(tower,step);
        ServerPlayer victim=null;
        for(var p:party){
            double t=contact(p,step);
            if(t<first){first=t;victim=p;}
        }
        // A charge can break one reachable bastion without consuming a plate.
        // Confirm the approach to the wall first; terrain can block the same segment.
        RiftMobs.Tower reachable=null;
        double wallContact=Double.POSITIVE_INFINITY;
        for(var wall:bastions){
            if(wall.collapsing() || wall.progress(0)<=.55f)continue;
            double hit=contact(wall,step);
            if(hit<=1 && hit<first && hit<wallContact){
                wallContact=hit;reachable=wall;
            }
        }
        if(reachable!=null && supports(step.scale(Math.max(0,wallContact-1e-5))))shatter(reachable);
        var motion=step.scale(Math.max(0,Math.min(1,first)-1e-5));
        if(!move(motion)){
            drive.finish(Impact.WALL);
            ram.motion(4);
            sound(ram,SoundEvents.ANVIL_LAND,.75f);
            return true;
        }
        run+=motion.length();
        if(first>1){
            if(s.age()%4==0)sound(ram,SoundEvents.RAVAGER_STEP,.7f);
        }else if(victim!=null){
            drive.finish(Impact.PLAYER);
            if(victim.hurtServer(world,ram.damageSources().mobAttack(ram),(float)CHARGE_DAMAGE)){
                victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,CHARGE_BLINDNESS_TICKS));
                victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,CHARGE_STUN_TICKS,6));
                rest=CHARGE_STUN_TICKS;
            }
            ram.motion(4);
        }else if(run<4){
            // A glancing impact cannot strip armour. Make room for a fresh charge
            // even if the bait player remains immediately behind the keep.
            drive.finish(Impact.WALL);
            drive=null;focus=null;rest=14;ram.motion(4);
            recoil=step.normalize().scale(-.32);
            retreat=18;
            sound(ram,SoundEvents.ANVIL_LAND,.65f);
        }else if(drive.finish(Impact.TOWER)){
            battery.cancel(party);
            ram.armour(ram.armour()-1);
            // Back away along the known approach so another four-block charge is possible.
            recoil=step.normalize().scale(-.32);
            retreat=ram.armour()==0?0:Math.min(22,(int)(run/.32));
            bastions.forEach(this::shatter);
            if(sentinel!=null){sentinel.discard();sentinel=null;}
            tower.animate(true);
            sound(tower,SoundEvents.GENERIC_EXPLODE.value(),.65f);
            ram.motion(4);rest=40;drive=null;focus=null;
        }
        return true;
    }
    private void sendBash(int color,int ticks,String label){
        var at=ram.position();
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Fx.ID))
            ServerPlayNetworking.send(p,new Protocol.Fx(Protocol.Fx.ARC,at.x,at.y+.14,at.z,
                    BASH_RADIUS,bashHeading,BASH_ANGLE,color,ticks,label));
    }
    public void draw(Trample.Front f){
        if(!f.contact())return;
        world.playSound(null,f.x(),floor,f.z(),SoundEvents.RAVAGER_STEP,SoundSource.HOSTILE,1.4f,f.finale()?.5f:.8f);
        var shock=new Protocol.Shock(world.getGameTime(),f.x(),floor,f.z(),f.finale());
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Shock.ID))ServerPlayNetworking.send(p,shock);
    }
    public void hit(UUID id,double amount){
        for(var p:party)if(p.getUUID().equals(id) && p.hurtServer(world,ram.damageSources().mobAttack(ram),(float)amount))
            p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,40));
    }
}
