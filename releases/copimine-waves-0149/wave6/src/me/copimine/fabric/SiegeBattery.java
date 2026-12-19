package me.copimine.fabric;

import java.util.*;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import me.copimine.fabric.event.ArenaConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** One finite volley per battery. No projectiles left ticking after a tower breaks. */
final class SiegeBattery {
    private static final int WINDUP=SiegeBatteryWarning.WINDUP, LATE_NOTICE=16;
    private static final double CONTACT_TOLERANCE_SQR=.6*.6;
    private record Contact(Vec3 pos,Direction face,int travel) {}
    private record Shot(long id,SiegeBallistics path,Contact warning, Map<ServerGamePacketListenerImpl,Integer> warningSince) {}
    private final ServerLevel level;
    private final ArenaConfig arena;
    private final Consumer<Protocol.Fx> observe;
    private final List<Shot> shots=new ArrayList<>(6);
    private final Set<UUID> struck=new HashSet<>(), audience=new HashSet<>();
    private int age,cooldown=38,cursor,towerId;
    private long sequence;
    SiegeBattery(ServerLevel level,ArenaConfig arena){this(level,arena,effect->{});}
    SiegeBattery(ServerLevel level,ArenaConfig arena,Consumer<Protocol.Fx> observe){
        this.level=level;this.arena=arena;this.observe=observe;
    }
    boolean busy(){return !shots.isEmpty();}
    private String label(String action,long id){return action+":"+towerId+":"+id;}

    private void send(List<ServerPlayer> party, Protocol.Fx effect){
        observe.accept(effect);
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Fx.ID))ServerPlayNetworking.send(p,effect);
    }
    private List<ServerPlayer> viewers(List<ServerPlayer> party){
        for(var p:party)audience.add(p.getUUID());
        return level.players().stream().filter(p->audience.contains(p.getUUID())).toList();
    }
    void cancel(List<ServerPlayer> party){
        if(!shots.isEmpty())send(viewers(party),new Protocol.Fx(Protocol.Fx.BATTERY,0,0,0,0,0,0,0,0,"cancel:"+towerId));
        shots.clear();struck.clear();audience.clear();cooldown=38;
    }
    private BlockHitResult trace(Vec3 a,Vec3 b,RiftMobs.Tower tower){
        return level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,tower));
    }
    private boolean scoped(Vec3 p){
        return arena.distanceSqr(p.x,p.z)<=arena.radius()*arena.radius() && level.hasChunkAt(BlockPos.containing(p));
    }
    private BlockHitResult collision(SiegeBallistics path,int tick,RiftMobs.Tower tower){
        var b=path.at(tick);
        return trace(path.at(tick-1),tick==path.duration()?b.add(0,-.04,0):b,tower);
    }
    private Contact forecast(SiegeBallistics path,RiftMobs.Tower tower){
        if(!scoped(path.origin()))return null;
        for(int tick=1;tick<=path.duration();tick++){
            if(!scoped(path.at(tick)))return null;
            var hit=collision(path,tick,tower);
            if(hit.getType()!=HitResult.Type.MISS)return new Contact(hit.getLocation(),hit.getDirection(),tick);
        }
        return null;
    }
    private static boolean seesTell(ServerPlayer player){
        return player.isAlive() && !player.isSpectator() && player.connection!=null && !player.hasDisconnected()
                && player.connection.hasClientLoaded() && ServerPlayNetworking.canSend(player,Protocol.Fx.ID);
    }
    private Shot warn(Shot shot,List<ServerPlayer> receiving,List<ServerPlayer> active, int windup){
        var hit=shot.warning;
        var pos=hit.pos;
        var fx=new Protocol.Fx(Protocol.Fx.RING,pos.x,pos.y,pos.z,3,hit.face.ordinal(),hit.travel,
                shot.path.cannon()?SiegeBatteryWarning.CANNON_COLOR:SiegeBatteryWarning.MORTAR_COLOR,
                windup+hit.travel,label("siege_warning",shot.id));
        var warned=new HashMap<>(shot.warningSince);
        observe.accept(fx);
        for(var player:receiving)if(seesTell(player)){
            ServerPlayNetworking.send(player,fx);
            // Old viewers may still need a corrected image/clear, but only
            // current players acquire permission to take this delayed hit.
            if(active.contains(player))warned.putIfAbsent(player.connection,-windup);
        }
        return new Shot(shot.id,shot.path,hit,Map.copyOf(warned));
    }
    static boolean warningMature(Integer since,int impactAge){
        return since!=null && (long)impactAge-since>=LATE_NOTICE;
    }
    private void terminal(Shot shot,List<ServerPlayer> party,Vec3 where,String action){
        var t=shot.path.target();
        send(party,new Protocol.Fx(Protocol.Fx.BATTERY,where.x,where.y,where.z,t.x,t.y,t.z,0,0,label(action,shot.id)));
    }
    void tick(RiftMobs.Tower tower,List<ServerPlayer> party,boolean canArm){
        if(tower==null || !tower.isAlive() || tower.collapsing() || (tower.form()!=3 && tower.form()!=4) || party.isEmpty()
                || (!shots.isEmpty() && towerId!=tower.getId())){
            if(!shots.isEmpty())cancel(party);
            return;
        }
        if(tower.progress(0)<1)return;
        boolean cannon=tower.form()==4;
        if(shots.isEmpty()){
            if(!canArm || --cooldown>0)return;
            age=-WINDUP;struck.clear();audience.clear();cooldown=cannon?72:100;towerId=tower.getId();
            var receiving=viewers(party);
            int n=Math.clamp(3+party.size()/8,3,6);
            for(int i=0;i<n;i++){
                var p=party.get(Math.floorMod(cursor+i,party.size()));
                double theta=2*Math.PI*i/n+cursor*.71;
                double spread=i>=party.size()?4.5:0;
                var aim=p.position().add(spread*Math.cos(theta),1,spread*Math.sin(theta));
                if(!scoped(aim))continue;
                var floor=trace(aim,aim.add(0,-10,0),tower);
                if(floor.getType()==HitResult.Type.MISS)continue;
                var target=floor.getLocation();
                if(arena.distanceSqr(target.x,target.z)>Math.pow(arena.radius()-2,2))continue;
                var d=target.subtract(tower.position());
                if(d.horizontalDistanceSqr()<(cannon?36:12))continue;
                var origin=tower.position().add(Math.cos(theta)*TowerMesh.MORTAR_MUZZLE_RADIUS,
                        TowerMesh.MORTAR_MUZZLE_HEIGHT,Math.sin(theta)*TowerMesh.MORTAR_MUZZLE_RADIUS);
                if(cannon)origin=tower.position().add(Math.abs(d.x)>Math.abs(d.z)?
                        new Vec3(Math.copySign(TowerMesh.CANNON_MUZZLE_RADIUS,d.x),TowerMesh.CANNON_MUZZLE_HEIGHT,0):
                        new Vec3(0,TowerMesh.CANNON_MUZZLE_HEIGHT,Math.copySign(TowerMesh.CANNON_MUZZLE_RADIUS,d.z)));
                var path=new SiegeBallistics(origin,target,cannon);
                var contact=forecast(path,tower);
                if(contact==null)continue; // Neither a visible corridor nor a legal landing.
                var shot=new Shot(++sequence,path,contact,Map.of());
                shots.add(warn(shot,receiving,party,WINDUP));
            }
            cursor+=n;
            if(!shots.isEmpty())level.playSound(null,tower.getX(),tower.getY()+9,tower.getZ(),cannon?RiftSounds.BATTERY_CHARGE:RiftSounds.MORTAR_CHARGE,SoundSource.HOSTILE,.96f,1.0f);
            return;
        }
        // Departure drops the receipt even for a same-connection re-entry;
        // the cached effect may have been cleared across that arena boundary.
        var retained=new HashSet<ServerGamePacketListenerImpl>();
        for(var player:party)if(player.level()==level && seesTell(player))retained.add(player.connection);
        shots.replaceAll(shot->{
            if(retained.containsAll(shot.warningSince.keySet()))return shot;
            var warned=new HashMap<>(shot.warningSince);
            warned.keySet().retainAll(retained);
            return new Shot(shot.id,shot.path,shot.warning,Map.copyOf(warned));
        });
        age++;
        if(age<0)return;
        if(age==0){
            var receiving=viewers(party);
            for(var it=shots.listIterator();it.hasNext();){
                var shot=it.next();
                var path=shot.path;
                // Terrain may have changed during the tell. Re-pin the real zone,
                // never steer the shell towards a new position.
                var contact=forecast(path,tower);
                if(contact==null){
                    terminal(shot,receiving,path.origin(),"cancel-shot");it.remove();continue;
                }
                boolean changed=changedContact(shot.warning,contact);
                if(changed)shot=new Shot(shot.id,path,contact,Map.of());
                // Replacement under the same ID keeps the precise lifetime and
                // also reaches an eligible player who entered during the tell.
                it.set(warn(shot,receiving,party,0));
                var origin=path.origin();var target=path.target();
                send(receiving,new Protocol.Fx(Protocol.Fx.BATTERY,origin.x,origin.y,origin.z,target.x,target.y,target.z,
                        cannon?0xFF7028:0xFFCA78,path.duration(),label(cannon?"cannon":"stone",shot.id)));
            }
            if(!shots.isEmpty())level.playSound(null,tower.getX(),tower.getY()+10,tower.getZ(),cannon?RiftSounds.BATTERY_FIRE:RiftSounds.MORTAR_FIRE,SoundSource.HOSTILE,1.10f,1.0f);
            return;
        }
        boolean firstImpactSound=true;
        for(var it=shots.iterator();it.hasNext();){
            var shot=it.next();var path=shot.path;
            var b=path.at(age);
            if(!scoped(b)){
                it.remove();terminal(shot,viewers(party),b,"cancel-shot");continue;
            }
            var hit=collision(path,age,tower);
            if(hit.getType()==HitResult.Type.MISS){
                if(age>=path.duration()){
                    it.remove();terminal(shot,viewers(party),b,"cancel-shot");
                }
                continue;
            }
            it.remove();
            var v=hit.getLocation();
            var receiving=viewers(party);
            terminal(shot,receiving,v,"impact");
            send(receiving,SiegeVisualFrame.ordnance(v,hit.getDirection(),cannon));
            if(firstImpactSound){
                level.playSound(null,v.x,v.y,v.z,SoundEvents.DEEPSLATE.breakSound().map(net.minecraft.core.Holder::value).orElse(SoundEvents.ANVIL_LAND),SoundSource.HOSTILE,.86f,cannon?.66f:.88f);
                firstImpactSound=false;
            }
            if(hit.getDirection()!=shot.warning.face || !sameWarnedContact(shot,v))continue;
            // Put the LOS ray just outside the struck face, not inside a wall
            // and not silently on its opposite side. Unwarned moved impacts
            // still make debris, but aren't an invisible damage zone.
            var face=hit.getDirection();
            var surface=v.add(face.getStepX()*.04,face.getStepY()*.04,face.getStepZ()*.04);
            for(var p:party)if(p.isAlive() && !p.isSpectator() && p.level()==level && seesTell(p)
                    && warningMature(shot.warningSince.get(p.connection),age)
                    && p.distanceToSqr(v)<9 && p.distanceToSqr(shot.warning.pos)<9
                    && !struck.contains(p.getUUID())
                    && trace(surface,p.getEyePosition(),tower).getType()==HitResult.Type.MISS
                    && p.hurtServer(level,level.damageSources().fallingBlock(tower),cannon?9f:6f))struck.add(p.getUUID());
        }
    }
    private static boolean changedContact(Contact before,Contact after){
        return before.pos.distanceToSqr(after.pos)>1e-8 || before.face!=after.face || before.travel!=after.travel;
    }
    private static boolean sameWarnedContact(Shot shot,Vec3 actual){
        return shot.warning.pos.distanceToSqr(actual)<=CONTACT_TOLERANCE_SQR;
    }
}
