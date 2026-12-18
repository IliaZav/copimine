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
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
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
    private boolean arranged,closed;
    private Vec3 towerLane=Vec3.ZERO;
    private final List<Arrow> arrows=new ArrayList<>(32);
    private final Set<UUID> audience=new HashSet<>();
    private float walkingYaw;
    private long walkWaypointUntil;
    private int turnSide=1;
    private void fortify(){
        bastions.removeIf(b->{
            if(!b.collapsing() && b.progress(0)>.4 && b.progress(0)<.58
                    && !world.getEntities(b,b.getBoundingBox(),e->e instanceof LivingEntity).isEmpty())shatter(b);
            if(b.collapsing() && b.progress(0)>=1)b.discard();
            return !b.isAlive();
        });
        if(arranged || tower==null || tower.collapsing() || tower.progress(0)<.35f)return;
        arranged=true;
        var path=towerLane.lengthSqr()>0?towerLane:tower.position().subtract(ram.position()).multiply(1,0,1);
        double heading=Math.atan2(path.z,path.x);
        // Keep the entire bait lane open, including the exit behind the tower.
        for(int i=0;i<14 && bastions.size()<8;i++){
            double a=heading+i*Math.PI/7+tower.form()*.43;
            double radius=arena.radius()*(i%2==0?.41:.78);
            double x=Math.floor(arena.x()+Math.cos(a)*radius)+.5;
            double z=Math.floor(arena.z()+Math.sin(a)*radius)+.5;
            if(Math.abs((x-tower.getX())*Math.sin(heading)-(z-tower.getZ())*Math.cos(heading))<5)continue;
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
        cue(Protocol.Fx.DEBRIS,wall.position().add(0,.65,0),1.35,0,0,0xA27E6B,22,SiegeVisualFrame.FORT_BREAK);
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
    private static final double BASH_RADIUS=SiegeVisualFrame.HORN_RADIUS,BASH_ANGLE=SiegeVisualFrame.HORN_HALF_ANGLE;
    private static final int BASH_TELL=SiegeVisualFrame.HORN_WARN_TICKS;
    public SiegeEncounter(ServerLevel world,RiftMobs.Ram ram,ArenaConfig arena){
        this.world=world;this.ram=ram;this.arena=arena;
        ram.setNoAi(true);battery=new SiegeBattery(world,arena);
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
            var route=inspectLane(t.position());
            if(route==null)return false;
            towerLane=route;
            return true;
        }))return false;
        t.addTag("copimine.event");t.addTag("copimine.gen."+ram.generation());
        t.setup(ram.generation(),stage+1);
        t.animate(false);
        if(!world.addFreshEntity(t))return false;
        tower=t;rest=54;blocked=0;deployed=false;arranged=false;
        cue(Protocol.Fx.SPAWN,t.position().add(0,.06,0),Math.max(1.3,(t.getBbWidth()*.58)),stage*.34,stage,
                0xD5A16B,34,SiegeVisualFrame.RISE);
        sound(t,SoundEvents.BEACON_ACTIVATE,.6f);
        return true;
    }
    /** A supported lure lane and a sideways player exit, not an AI target. */
    private Vec3 inspectLane(Vec3 site){
        var ramBox=ram.getBoundingBox().move(ram.position().scale(-1));
        for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            var radial=new Vec3(Math.cos(angle),0,Math.sin(angle));
            var end=site.add(radial.scale(3.55));
            var start=site.add(radial.scale(9.2));
            if(!clear(ramBox.move(start).expandTowards(end.subtract(start))))continue;
            boolean flat=true;
            for(double d=3.55;d<=9.3;d+=.65){
                if(!supported(ramBox.move(site.add(radial.scale(d))),true)){flat=false;break;}
            }
            if(!flat)continue;
            var side=new Vec3(-radial.z,0,radial.x);
            var bait=site.add(radial.scale(-4.75));
            var p=new AABB(bait.x-.3,bait.y,bait.z-.3,bait.x+.3,bait.y+1.8,bait.z+.3);
            if(!clear(p)||!supported(p,true))continue;
            for(int sign:new int[]{1,-1}){
                var escape=side.scale(sign*2.7);
                if(!clear(p.expandTowards(escape)))continue;
                boolean footing=true;
                for(int step=1;step<=6;step++){
                    if(!supported(p.move(escape.scale(step/6.0)),true)){footing=false;break;}
                }
                if(footing)return radial;
            }
        }
        return null;
    }
    private double contact(Entity e,Vec3 delta){return contact(ram.getBoundingBox(),e.getBoundingBox(),delta);}
    private static double contact(AABB r,AABB b,Vec3 delta){
        if(r.maxY<=b.minY||r.minY>=b.maxY)return Double.POSITIVE_INFINITY;
        return sweep(delta.x,delta.z,b.minX-r.maxX,b.minZ-r.maxZ,b.maxX-r.minX,b.maxZ-r.minZ);
    }
    private boolean clear(AABB path){
        double limit=Math.pow(arena.radius(),2);
        return arena.distanceSqr(path.minX,path.minZ)<=limit && arena.distanceSqr(path.minX,path.maxZ)<=limit
            && arena.distanceSqr(path.maxX,path.minZ)<=limit && arena.distanceSqr(path.maxX,path.maxZ)<=limit
            && world.hasChunksAt(BlockPos.containing(path.minX,path.minY,path.minZ),BlockPos.containing(path.maxX,path.maxY,path.maxZ))
            && world.getWorldBorder().isWithinBounds(path) && world.noCollision(ram,path) && !world.containsAnyLiquid(path);
    }
    private boolean supported(AABB next,boolean centre){
        var floor=next.move(0,-.09,0);
        if(world.noCollision(null,floor))return false;
        if(!centre)return true;
        var pos=next.getCenter();
        return !world.noCollision(null,new AABB(pos.x-.12,next.minY-.09,pos.z-.12,pos.x+.12,next.minY,pos.z+.12));
    }
    private boolean supports(AABB box,Vec3 step){
        return clear(box.expandTowards(step)) && supported(box.move(step),true);
    }
    private boolean supports(Vec3 step){return supports(ram.getBoundingBox(),step);}
    private boolean move(Vec3 step) {
        var next=ram.position().add(step);
        if(!supports(step))return false;
        ram.move(MoverType.SELF,step);
        return ram.position().distanceToSqr(next)<1e-8;
    }
    private int walkingRise(Vec3 stride){
        var box=ram.getBoundingBox();
        if(supports(box,stride))return 0;
        var up=new Vec3(0,1,0);
        // Use the ordinary block collider for headroom/ledge/landing, no teleport.
        if(clear(box.expandTowards(up)) && clear(box.move(up).expandTowards(stride))
                && supported(box.move(up).move(stride),false))return 1;
        if(clear(box.expandTowards(stride)) && clear(box.move(stride).expandTowards(up.scale(-1)))
                && supported(box.move(stride).move(up.scale(-1)),true))return -1;
        return Integer.MIN_VALUE;
    }
    private static Vec3 heading(float yaw,double speed){
        double a=Math.toRadians(yaw);
        return new Vec3(-Math.sin(a)*speed,0,Math.cos(a)*speed);
    }
    private void walk(Vec3 toward,long now){
        float direct=(float)(Math.toDegrees(Math.atan2(toward.z,toward.x))-90);
        if(now>=walkWaypointUntil){
            float aim=direct;
            for(int offset:new int[]{0,30*turnSide,-30*turnSide,60*turnSide,-60*turnSide,95*turnSide,-95*turnSide}){
                float probe=direct+offset;
                if(walkingRise(heading(probe,.22))!=Integer.MIN_VALUE){
                    aim=probe;
                    if(offset!=0){walkingYaw=aim;walkWaypointUntil=now+12;turnSide=offset>0?1:-1;}
                    break;
                }
            }
            if(walkWaypointUntil<=now)walkingYaw=aim;
        }
        float old=ram.getYRot();
        float error=(float)Math.IEEEremainder(walkingYaw-old,360);
        float yaw=old+Math.clamp(error,-7f,7f);
        turn(yaw);
        // Turn in place rather than visibly crab-walking across the chosen heading.
        if(Math.abs(error)>34)return;
        var step=heading(yaw,.20);
        int rise=walkingRise(step);
        if(rise==Integer.MIN_VALUE){walkWaypointUntil=0;return;}
        if(rise>0)ram.move(MoverType.SELF,new Vec3(0,rise,0));
        ram.move(MoverType.SELF,step);
        if(rise<0)ram.move(MoverType.SELF,new Vec3(0,rise,0));
    }
    private double warnCharge(float yaw){
        var from=ram.position().add(0,.35,0);
        var box=ram.getBoundingBox();
        double distance=0;
        double scale=chargeSpeed(7-ram.armour())/.94;
        for(int age=0;age<RUN;age++){
            var step=heading(yaw,speedAt(age)*scale);
            double clip=tower!=null&&!tower.collapsing()?contact(box,tower.getBoundingBox(),step):Double.POSITIVE_INFINITY;
            if(clip<=1)step=step.scale(Math.max(0,clip-1e-5));
            if(!supports(box,step))break;
            box=box.move(step);distance+=step.length();
            if(clip<=1)break;
        }
        if(distance<.16)return distance;
        var end=from.add(heading(yaw,distance));
        cue(SiegeVisualFrame.charge(from,end,BRACE),party);
        return distance;
    }
    private void faceBait(Vec3 target){
        var aim=RamMotion.march(ram.getYRot(),target.x,target.z,-1,5);
        turn(aim.yaw());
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
    private Vec3 sentinelAim;
    private long sentinelRelease;
    public void tickSentinel(RiftMobs.Harbinger shooter,ServerPlayer target){
        long now=world.getGameTime();
        if(sentinelAim!=null){
            if(target==null){
                sentinelAim=null;shooter.stopUsingItem();shooter.setAggressive(false);shooter.nextShot=now+23;
                return;
            }
            if(now<sentinelRelease)return;
            var aim=sentinelAim;sentinelAim=null;
            boolean fan=shooter.mode++%2==0;
            shooter.stopUsingItem();shooter.setAggressive(false);
            shooter.nextShot=now+(fan?62:86);
            shot(shooter,aim,fan?5:3,fan?.095:.035,2.1);
            return;
        }
        if(drive!=null || stomp!=null || now<shooter.nextShot || target==null || !shooter.hasLineOfSight(target))return;
        var aim=target.position().add(0,1,0);
        float yaw=(float)(Math.toDegrees(Math.atan2(aim.z-shooter.getZ(),aim.x-shooter.getX()))-90);
        shooter.setYRot(yaw);shooter.setYBodyRot(yaw);shooter.setYHeadRot(yaw);
        sentinelAim=aim;sentinelRelease=now+19;
        cue(SiegeVisualFrame.muzzle(shooter.getEyePosition(),aim.subtract(shooter.getEyePosition()),true,true,19),party);
        shooter.setAggressive(true);shooter.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        sound(shooter,SoundEvents.CROSSBOW_LOADING_START.value(),.74f);
    }
    private boolean legalArrowTarget(Entity entity){
        return !closed && entity instanceof ServerPlayer p && p.isAlive() && !p.isSpectator()
            && p.level()==world && arena.distanceSqr(p.getX(),p.getZ())<=arena.radius()*arena.radius() && party.contains(p);
    }
    public void shot(Mob shooter,Vec3 target,int count,double spread,double speed){
        if(closed||!shooter.isAlive()||arrows.size()+count>32)return;
        var origin=shooter.getEyePosition();
        var delta=target.subtract(origin);
        double flight=Math.min(24,delta.length()/speed);
        var aim=delta.add(0,.025*flight*flight,0).normalize();
        boolean released=false;
        for(int i=0;i<count;i++){
            var arrow=new Arrow(world,shooter,new ItemStack(Items.ARROW),new ItemStack(Items.BOW)){
                @Override protected boolean canHitEntity(Entity e){return legalArrowTarget(e)&&super.canHitEntity(e);}
                @Override public boolean shouldBeSaved(){return false;}
                @Override public void tick(){
                    if(closed||tickCount>82||!shooter.isAlive()
                            || arena.distanceSqr(getX(),getZ())>arena.radius()*arena.radius())discard();
                    else super.tick();
                }
            };
            arrow.pickup=net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED;
            arrow.setPos(origin);
            arrow.setDeltaMovement(aim.yRot((float)((i-count/2)*spread)).scale(speed));
            var appearance=SiegeArrowVisual.shot(count,i);
            if(appearance!=null)appearance.mark(arrow);
            arrow.addTag("copimine.event");arrow.addTag("copimine.gen."+ram.generation());
            if(world.addFreshEntity(arrow)){arrows.add(arrow);released=true;}
        }
        if(released)cue(SiegeVisualFrame.muzzle(origin,aim,shooter instanceof RiftMobs.Harbinger,false,8),party);
        sound(shooter,SoundEvents.SKELETON_SHOOT,count>1?.83f:1.04f);
    }
    private List<ServerPlayer> priorAudience(){
        return world.players().stream().filter(p->audience.contains(p.getUUID())).toList();
    }
    public void end(){
        if(closed)return;
        closed=true;clearSiegeVisuals();party=List.of();audience.clear();
        stopMotions();
        if(tower!=null)tower.discard();
        if(sentinel!=null)sentinel.discard();
        for(var wall:bastions)wall.discard();
        for(var arrow:arrows)arrow.discard();
        bastions.clear();arrows.clear();ram.discard();
    }
    private void clearSiegeVisuals(){
        var viewers=priorAudience();
        battery.cancel(viewers);
        cue(SiegeVisualFrame.clear(SiegeVisualFrame.CLEAR_ALL),viewers);
        var stop=new Protocol.Shock(-1,0,0,0,false);
        for(var p:viewers)if(ServerPlayNetworking.canSend(p,Protocol.Shock.ID))
            ServerPlayNetworking.send(p,stop);
    }
    private void stopMotions(){
        drive=null;stomp=null;focus=null;bashAt=0;walkWaypointUntil=0;
        sentinelAim=null;
        if(sentinel!=null){sentinel.stopUsingItem();sentinel.setAggressive(false);}
        ram.stopStomp();ram.motion(0);
    }
    public boolean advance(List<ServerPlayer> players) {
        if(closed)return false;
        party=players;
        arrows.removeIf(Entity::isRemoved);
        if(party.isEmpty()){
            clearSiegeVisuals();audience.clear();
            for(var arrow:arrows)arrow.discard();
            arrows.clear();stopMotions();return true;
        }
        for(var p:party)audience.add(p.getUUID());
        if(tower!=null && !tower.isAlive())return false;
        if(tower!=null && !tower.collapsing() && tower.form()==5 && tower.progress(0)>=1 && sentinel==null)
            deploySentinel();
        fortify();
        long now=world.getGameTime();
        // An armed volley always resolves. Do not start a fresh one under a
        // committed charge, stomp, or on the tick the ram can reserve either.
        boolean ramReady=rest==0 && retreat==0 && now>=nextCharge;
        battery.tick(tower,party,drive==null && stomp==null && bashAt==0 && !ramReady);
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
        var target=party.stream().filter(p->p.getUUID().equals(focus)).findFirst().orElse(null);
        if(target==null){
            if(drive!=null && drive.tracking()){
                drive=null;focus=null;rest=12;nextCharge=now+24;ram.motion(0);
                return true;
            }
            target=party.stream().min(Comparator.comparingDouble(this::baitScore)).orElseThrow();
        }
        focus=target.getUUID();
        var delta=target.position().subtract(ram.position());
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
                if(local.horizontalDistanceSqr()>BASH_RADIUS*BASH_RADIUS || Math.abs(local.y)>SiegeVisualFrame.HORN_MAX_HEIGHT
                        || along<local.horizontalDistance()*Math.cos(BASH_ANGLE) || !ram.hasLineOfSight(p))continue;
                var source=ram.damageSources().mobAttack(ram);
                if(p.hurtServer(world,source,8))p.knockback(.88,-local.x,-local.z,source,5);
            }
            cue(SiegeVisualFrame.horn(ram.position(),bashHeading,true),party);
            siegeSound(ram,RiftSounds.RAM_HORN_IMPACT,1.0f);
            return true;
        }
        if(drive==null && !battery.busy() && ram.armour()==0 && now>=nextBash && now<nextCharge && charges<2
                && delta.horizontalDistanceSqr()<=BASH_RADIUS*BASH_RADIUS && Math.abs(delta.y)<SiegeVisualFrame.HORN_MAX_HEIGHT
                && ram.hasLineOfSight(target)){
            bashHeading=Math.atan2(delta.z,delta.x);bashAt=now+BASH_TELL;ram.motion(2);
            turn((float)Math.toDegrees(bashHeading)-90);
            cue(SiegeVisualFrame.horn(ram.position(),bashHeading,false),party);
            sound(ram,SoundEvents.RAVAGER_AMBIENT,.62f);
            return true;
        }
        if(drive==null){
            if(battery.busy() || sentinelAim!=null)return true;
            if(charges>=2){
                charges=0;floor=ram.getY();
                Set<UUID> ids=new HashSet<>();
                for(var p:party)ids.add(p.getUUID());
                stomp=new Trample(ids);
                ram.beginStomp(now,ids.size());
                cue(Protocol.Fx.ARC,ram.position().add(0,.07,0),2.10,Math.toRadians(ram.getYRot())+Math.PI*.5,0,
                        0xC99DE2,RamMotion.WINDUP,SiegeVisualFrame.TREMOR);
                sound(ram,SoundEvents.RAVAGER_ROAR,.55f);
                return true;
            }
            if(now<nextCharge){
                if(delta.horizontalDistanceSqr()>100 || (Math.abs(delta.y)>.65 && delta.horizontalDistanceSqr()>5))walk(delta,now);
                else faceBait(delta);
                return true;
            }
            drive=new SiegeDrive(ram.getYRot());run=0;
            nextCharge=now+CHARGE_COOLDOWN_TICKS;
        }
        var s=drive.advance(delta.x,delta.z);
        turn(s.yaw());
        if(s.age()==0){
            ram.motion(s.phase().ordinal()+1);
            switch(s.phase()){
                case AIMING -> sound(ram,SoundEvents.RAVAGER_AMBIENT,.8f);
                case BRACING -> {
                    if(warnCharge(s.yaw())<.16){
                        drive=null;focus=null;rest=10;nextCharge=now+44;
                        recoil=heading(s.yaw(),-.26);retreat=17;
                        ram.motion(4);sound(ram,SoundEvents.RAVAGER_STEP,.56f);return true;
                    }
                    siegeSound(ram,RiftSounds.RAM_WINDUP,1.02f);
                }
                case RUNNING -> {charges++;cue(SiegeVisualFrame.clear(SiegeVisualFrame.CLEAR_CHARGE),priorAudience());sound(ram,SoundEvents.RAVAGER_ATTACK,.8f);}
                case DONE -> {drive=null;ram.motion(0);focus=null;}
                default -> {}
            }
        }
        if(s.phase()!=Phase.RUNNING)return true;
        var step=new Vec3(s.dx(),0,s.dz()).scale(chargeSpeed(7-ram.armour())/.94);
        double first=tower==null||tower.collapsing()?Double.POSITIVE_INFINITY:contact(tower,step);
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
            chargeImpact(SiegeVisualFrame.WALL,step,null);
            drive.finish(Impact.WALL);
            ram.motion(4);drive=null;focus=null;rest=18;
            recoil=step.normalize().scale(-.25);retreat=12;
            sound(ram,SoundEvents.ANVIL_LAND,.75f);
            return true;
        }
        run+=motion.length();
        if(first>1){
            if(s.age()%4==0)sound(ram,SoundEvents.RAVAGER_STEP,.7f);
        }else if(victim!=null){
            chargeImpact(SiegeVisualFrame.RAM_CONTACT,step,victim.position().add(0,.62,0));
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
            chargeImpact(SiegeVisualFrame.WALL,step,null);
            drive.finish(Impact.WALL);
            drive=null;focus=null;rest=14;ram.motion(4);
            recoil=step.normalize().scale(-.32);
            retreat=18;
            sound(ram,SoundEvents.ANVIL_LAND,.65f);
        }else if(drive.finish(Impact.TOWER)){
            battery.cancel(party);
            ram.armour(ram.armour()-1);
            cue(Protocol.Fx.DEBRIS,ram.position().add(0,1.18,0),1.67,Math.atan2(step.z,step.x),ram.armour(),
                    0xE8AE72,34,SiegeVisualFrame.PLATE);
            chargeImpact(SiegeVisualFrame.FORT_BREAK,step,ram.position().add(step.normalize().scale(.96)).add(0,.54,0));
            // Back away along the known approach so another four-block charge is possible.
            recoil=step.normalize().scale(-.32);
            retreat=ram.armour()==0?0:Math.min(22,(int)(run/.32));
            bastions.forEach(this::shatter);
            if(sentinel!=null){sentinel.discard();sentinel=null;sentinelAim=null;}
            tower.animate(true);
            siegeSound(tower,RiftSounds.RAM_PLATE_BREAK,1.04f);
            ram.motion(4);rest=40;drive=null;focus=null;
        }
        return true;
    }
    private void siegeSound(Entity source,SoundEvent effect,float volume){
        world.playSound(null,source.getX(),source.getY(),source.getZ(),effect,SoundSource.HOSTILE,volume,1.0f);
    }
    private static void cue(Protocol.Fx frame,List<ServerPlayer> viewers){
        for(var player:viewers)if(ServerPlayNetworking.canSend(player,Protocol.Fx.ID))ServerPlayNetworking.send(player,frame);
    }
    private void cue(byte kind,Vec3 at,double a,double b,double c,int color,int ticks,String label){
        cue(SiegeVisualFrame.point(kind,at,a,b,c,color,ticks,label),party);
    }
    private void chargeImpact(String label,Vec3 motion,Vec3 at){
        if(at==null)at=ram.position().add(motion.normalize().scale(.92)).add(0,.55,0);
        cue(Protocol.Fx.DEBRIS,at,label.equals(SiegeVisualFrame.FORT_BREAK)?2.0:1.04,
                Math.atan2(motion.z,motion.x),0,0xD79561,20,label);
    }
    public void draw(Trample.Front f){
        if(!f.contact())return;
        world.playSound(null,f.x(),floor,f.z(),RiftSounds.RAM_STOMP,SoundSource.HOSTILE,
                f.finale()?1.10f:.90f,f.finale()?.93f:1.04f);
        cue(Protocol.Fx.DEBRIS,new Vec3(f.x(),floor+.045,f.z()),f.finale()?1.38:.94,
                Math.toRadians(ram.getYRot())+Math.PI*.5,0,f.finale()?0xEDBC80:0xBA8AD7,15,SiegeVisualFrame.HOOF);
        var shock=new Protocol.Shock(world.getGameTime(),f.x(),floor,f.z(),f.finale());
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Shock.ID))ServerPlayNetworking.send(p,shock);
    }
    public void hit(UUID id,double amount){applyStomp(id,amount);}
    public void hit(UUID id,double amount,double x,double z){
        for(var p:party)if(p.getUUID().equals(id) && world.clip(new ClipContext(
                new Vec3(x,floor+.14,z),p.position().add(0,.24,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,ram)).getType()==HitResult.Type.MISS){
            applyStomp(id,amount);return;
        }
    }
    private void applyStomp(UUID id,double amount){
        for(var p:party)if(p.getUUID().equals(id) && p.hurtServer(world,ram.damageSources().mobAttack(ram),(float)amount))
            p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,40));
    }
}
