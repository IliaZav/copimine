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
    private long nextCharge;
    public SiegeEncounter(ServerLevel world,RiftMobs.Ram ram,ArenaConfig arena){
        this.world=world;this.ram=ram;this.arena=arena;
        ram.setNoAi(true);battery=new SiegeBattery(world);
    }
    private void sound(Entity e,SoundEvent sound,float pitch){
        world.playSound(null,e.blockPosition(),sound,SoundSource.HOSTILE,1.5f,pitch);
    }
    private boolean raise(int stage){
        double radius=Math.min(26,arena.radius()*.56);
        for(int i=0;i<8;i++){
            double angle=stage*Math.PI*.5+(i%2==0?1:-1)*((i+1)/2)*.24;
            var type=stage>=4?RiftMobs.KEEP:RiftMobs.TOWER;
            var t=type.create(world,EntitySpawnReason.EVENT);
            if(t==null)return false;
            t.snapTo(Math.floor(arena.x()+radius*Math.cos(angle))+.5,ram.getY(),
                    Math.floor(arena.z()+radius*Math.sin(angle))+.5,0,0);
            var b=t.getBoundingBox();
            if(!world.getWorldBorder().isWithinBounds(b) ||
                    !world.hasChunksAt(BlockPos.containing(b.minX,b.minY,b.minZ),BlockPos.containing(b.maxX,b.maxY,b.maxZ))
                    || !world.noCollision(t,b) || world.containsAnyLiquid(b)
                    || !world.getEntities(t,b,e->e instanceof LivingEntity).isEmpty())continue;
            boolean supported=true;
            for(double x=b.minX+.5;x<b.maxX && supported;x++)for(double z=b.minZ+.5;z<b.maxZ;z++){
                if(world.noCollision(t,new AABB(x-.15,b.minY-.08,z-.15,x+.15,b.minY,z+.15))){
                    supported=false;break;
                }
            }
            if(!supported)continue;
            t.addTag("copimine.event");t.addTag("copimine.gen."+ram.generation());
            t.setup(ram.generation(),stage+1);
            t.animate(false);
            if(!world.addFreshEntity(t))return false;
            tower=t;rest=54;blocked=0;
            sound(t,SoundEvents.BEACON_ACTIVATE,.6f);
            return true;
        }
        return false;
    }
    private double contact(Entity e,Vec3 delta) {
        var b=e.getBoundingBox();
        var r=ram.getBoundingBox();
        if(r.maxY<=b.minY || r.minY>=b.maxY)return Double.POSITIVE_INFINITY;
        return sweep(delta.x,delta.z,b.minX-r.maxX,b.minZ-r.maxZ,b.maxX-r.minX,b.maxZ-r.minZ);
    }
    private boolean move(Vec3 step) {
        var next=ram.position().add(step);
        var path=ram.getBoundingBox().expandTowards(step);
        if(arena.distanceSqr(next.x,next.z)>Math.pow(arena.radius()-1,2)
                || !world.hasChunkAt(BlockPos.containing(next)) || !world.getWorldBorder().isWithinBounds(path)
                || !world.noCollision(ram,path) || world.containsAnyLiquid(path)
                || world.noCollision(ram,ram.getBoundingBox().move(step).move(0,-.09,0)))return false;
        ram.move(MoverType.SELF,step);
        return ram.position().distanceToSqr(next)<1e-8;
    }
    private void turn(float yaw){
        ram.setYRot(yaw);ram.setYBodyRot(yaw);ram.setYHeadRot(yaw);
    }
    public boolean advance(List<ServerPlayer> players) {
        party=players;
        if(tower!=null && !tower.isAlive())return false;
        if(tower!=null && !tower.collapsing() && tower.form()>=4 && tower.progress(0)>=1 && sentinel==null)
            deploySentinel();
        battery.tick(tower,party);
        if(rest>0){rest--;return true;}
        if(retreat>0){
            ram.motion(0);
            retreat--;
            if(!move(recoil))retreat=0;
            return true;
        }
        if(tower!=null && tower.collapsing()){tower.discard();tower=null;}
        if(tower==null && ram.armour()>0){
            if(!raise(7-ram.armour())){rest=19;return ++blocked<15;}
            return true;
        }
        if(party.isEmpty()){
            drive=null;stomp=null;ram.motion(0);return true;
        }
        var target=party.stream().filter(p->p.getUUID().equals(focus)).findFirst().orElseGet(()->
            party.stream().min(Comparator.comparingDouble(p->p.distanceToSqr(ram))).orElseThrow());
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
                if(delta.horizontalDistanceSqr()>100)move(new Vec3(walk.dx(),0,walk.dz()));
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
                case BRACING -> sound(ram,SoundEvents.RAVAGER_ROAR,.72f);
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
        var motion=step.scale(Math.max(0,Math.min(1,first)-1e-5));
        if(!move(motion)){
            drive.finish(Impact.WALL);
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
            drive.finish(Impact.WALL);
        }else if(drive.finish(Impact.TOWER)){
            battery.cancel(party);
            ram.armour(ram.armour()-1);
            // Back away along the known approach so another four-block charge is possible.
            recoil=step.normalize().scale(-.32);
            retreat=ram.armour()==0?0:Math.min(22,(int)(run/.32));
            int stage=7-ram.armour();
            if(stage==7 && sentinel!=null)sentinel.discard();
            if(stage<=4 || stage==7)tower.animate(true);
            else tower.form(stage);
            sound(tower,SoundEvents.GENERIC_EXPLODE.value(),.65f);
            ram.motion(4);rest=40;drive=null;focus=null;
        }
        return true;
    }
    public void draw(Trample.Front f){
        if(!f.contact())return;
        world.playSound(null,f.x(),floor,f.z(),SoundEvents.RAVAGER_STEP,SoundSource.HOSTILE,1.4f,f.finale()?.5f:.8f);
        var shock=new Protocol.Shock(world.getGameTime(),f.x(),floor,f.z(),f.finale());
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Shock.ID))ServerPlayNetworking.send(p,shock);
    }
    public void hit(UUID id,double amount){
        for(var p:party)if(p.getUUID().equals(id))p.hurtServer(world,ram.damageSources().mobAttack(ram),(float)amount);
    }
}
