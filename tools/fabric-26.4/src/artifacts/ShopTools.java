package me.copimine.fabric.artifacts;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import me.copimine.fabric.artifacts.Artifacts.*;
import static me.copimine.fabric.artifacts.Artifacts.Ability.*;

final class ShopTools {
    private static final Set<UUID> mining=new HashSet<>();
    private static final Map<UUID,Bolt> shots=new HashMap<>();
    private static boolean ore(BlockState state){
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("minecraft")&&id.getPath().endsWith("_ore");
    }
    private static boolean breakOne(ServerPlayer p,BlockPos pos,ItemStack held){
        if(p.getMainHandItem()!=held || held.isEmpty() || held.getDamageValue()>=held.getMaxDamage()-1
          || p.distanceToSqr(Vec3.atCenterOf(pos))>49 || !ShopPowers.canEdit(p,pos))return false;
        var state=p.level().getBlockState(pos);
        return !state.hasBlockEntity()&&state.getDestroySpeed(p.level(),pos)>=0 && p.gameMode.destroyBlock(pos);
    }
    private static void spread(ServerPlayer p,BlockPos pos,BlockState initial,ArtifactItem item,ItemStack held){
        var w=p.level();
        if(item.ability==DIG){
            if((initial.is(Blocks.SAND)||initial.is(Blocks.GRAVEL)) && p.getRandom().nextInt(160)==0){
                var drop=new ItemEntity(w,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,new ItemStack(p.getRandom().nextBoolean()?Items.RAW_GOLD:Items.RAW_IRON));
                drop.setTarget(p.getUUID());w.addFreshEntity(drop);
                w.sendParticles(ParticleTypes.HAPPY_VILLAGER,pos.getX(),pos.getY()+.5,pos.getZ(),6,.3,.2,.3,.01);
            }
            return;
        }
        if(item.ability==PROSPECT && ore(initial)){
            p.addEffect(new MobEffectInstance(MobEffects.HASTE,220,2,false,false));
            ShopPowers.cooldown(p,item);
        }
        if(item.ability==WIDE && !ore(initial) && !initial.hasBlockEntity() &&
                (initial.is(BlockTags.BASE_STONE_OVERWORLD)||initial.is(BlockTags.BASE_STONE_NETHER)
                 ||initial.is(Blocks.STONE)||initial.is(Blocks.COBBLESTONE)||initial.is(Blocks.COBBLED_DEEPSLATE))
                && held.isCorrectToolForDrops(initial)){
            boolean vertical=Math.abs(p.getXRot())>52;
            boolean x=p.getDirection().getAxis()==Direction.Axis.X;
            int chipped=0;
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                if(i==0 && j==0)continue;
                var cell=vertical?pos.offset(i,0,j):pos.offset(x?0:i,j,x?i:0);
                if(!w.hasChunkAt(cell))continue;
                var state=w.getBlockState(cell);
                if(state.is(initial.getBlock())&&held.isCorrectToolForDrops(state)&&breakOne(p,cell,held))chipped++;
            }
            if(chipped>0){
                w.sendParticles(ParticleTypes.CRIT,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,
                    chipped,.35,.3,.35,.035);
                w.playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.38f,.76f);
            }
        }
        boolean tree=item.ability==FOREST&&initial.is(BlockTags.LOGS);
        if(!tree && !(item.ability==VEIN&&ore(initial)))return;
        if(!tree&&!held.isCorrectToolForDrops(initial))return;
        if(tree){
            boolean leaves=false;
            for(int y=1;y<=8;y++)if(w.getBlockState(pos.above(y)).is(BlockTags.LEAVES)){leaves=true;break;}
            if(!leaves)return;
        }
        var seen=new HashSet<BlockPos>();seen.add(pos);
        var queue=new ArrayDeque<BlockPos>();queue.add(pos);
        int mined=1,cap=tree?8:12;
        while(!queue.isEmpty()&&mined<cap){
            var origin=queue.remove();
            for(var side:Direction.values()){
                var q=origin.relative(side);
                if(tree&&q.getY()<pos.getY())continue;
                if(!seen.add(q)||!w.hasChunkAt(q)||!w.getBlockState(q).is(initial.getBlock()))continue;
                if(breakOne(p,q,held)){queue.add(q);if(++mined>=cap)break;}
            }
        }
        if(mined>1){
            ShopPowers.cooldown(p,item);
            w.sendParticles(tree?ParticleTypes.HAPPY_VILLAGER:ParticleTypes.CRIT,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,
                Math.min(8,mined),.32,.42,.32,.035);
            w.playSound(null,pos,tree?SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES:SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.38f,1.24f);
        }
    }
    private static boolean harvestOne(ServerPlayer p,BlockPos pos,ItemStack held){
        if(!ripe(p,pos))return false;
        // Vanilla zero-hardness crops consume no tool durability when broken. The powered harvest has a
        // per-crop cost; only charge where Vanilla cannot, preserving normal Unbreaking computation.
        boolean vanillaFree=p.level().getBlockState(pos).getDestroySpeed(p.level(),pos)==0;
        if(!breakOne(p,pos,held))return false;
        if(vanillaFree&&!p.isCreative())held.hurtAndBreak(1,p,EquipmentSlot.MAINHAND);
        return true;
    }
    static boolean harvest(ServerPlayer p,BlockPos pos,ItemStack held){
        if(p.getMainHandItem()!=held||!harvestOne(p,pos,held))return false;
        // The clicked crop consumes wear first; progress expands from the centre, never from a corner first.
        for(int ring=1;ring<=2;ring++)
            for(int x=-ring;x<=ring;x++)for(int z=-ring;z<=ring;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=ring)continue;
                var q=pos.offset(x,0,z);
                harvestOne(p,q,held);
            }
        return true;
    }
    private static boolean ripe(ServerPlayer p,BlockPos cell){
        if(!p.level().hasChunkAt(cell))return false;
        var state=p.level().getBlockState(cell);
        return state.getBlock() instanceof CropBlock crop&&crop.isMaxAge(state);
    }
    static boolean shoot(ServerPlayer p,Ability a){
        if(shots.containsKey(p.getUUID())||p.isPassenger()||!p.mayBuild()
            ||me.copimine.fabric.event.RiftService.get().participant(p))return false;
        ItemStack ammo=p.getOffhandItem();
        if(!ammo.is(Items.ARROW)){
            ammo=ItemStack.EMPTY;
            for(int i=0;i<36;i++)if(p.getInventory().getItem(i).is(Items.ARROW)){ammo=p.getInventory().getItem(i);break;}
        }
        if(ammo.isEmpty()&&!p.isCreative()){
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Нужна обычная стрела"));return false;
        }
        if(a==BRIDGE && !p.isCreative()){
            boolean stones=p.getOffhandItem().is(Items.COBBLESTONE);
            for(int i=0;i<36;i++)if(p.getInventory().getItem(i).is(Items.COBBLESTONE)){stones=true;break;}
            if(!stones){p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Для моста нужен булыжник"));return false;}
        }
        if(!p.isCreative())ammo.shrink(1);
        shots.put(p.getUUID(),new Bolt(p,a));
        p.level().playSound(null,p.blockPosition(),SoundEvents.ARROW_SHOOT,SoundSource.PLAYERS,.8f,1);
        return true;
    }
    /** Server swept projectiles. Terrain is never deleted by explosive shots. */
    private static final class Bolt {
        final ServerPlayer p;
        final Ability ability;
        final ServerLevel level;
        final int floor;
        Vec3 at,velocity;
        int age;
        Bolt(ServerPlayer player,Ability a){
            p=player;level=p.level();ability=a;floor=p.blockPosition().getY()-1;
            at=p.getEyePosition();velocity=p.getLookAngle().scale(1.65);
        }
        boolean step(){
            if(!ShopPowers.eligible(p)||p.level()!=level||p.isRemoved()||++age>30
                ||me.copimine.fabric.event.RiftService.get().participant(p))return true;
            Vec3 to=at.add(velocity);
            if(!level.hasChunkAt(BlockPos.containing(to))||!level.getWorldBorder().isWithinBounds(to))return true;
            var hit=level.clip(new ClipContext(at,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            Vec3 end=hit.getLocation();
            boolean stopped=hit.getType()!=HitResult.Type.MISS;
            if(ability==BLAST){
                Vec3 closest=end;
                double reach=at.distanceToSqr(end);
                for(var m:level.getEntitiesOfClass(Monster.class,new AABB(at,end).inflate(.35),Monster::isAlive)){
                    var box=m.getBoundingBox().inflate(.25);
                    var cut=box.contains(at)?at:box.clip(at,end).orElse(null);
                    if(cut==null)continue;
                    double d=at.distanceToSqr(cut);
                    if(d<reach){closest=cut;reach=d;stopped=true;}
                }
                end=closest;
            }
            for(int i=0;i<4;i++){
                var spot=at.lerp(end,(i+1)/4.0);
                level.sendParticles(ability==BLINK?ParticleTypes.REVERSE_PORTAL:ability==BLAST?ParticleTypes.FLAME:ParticleTypes.CRIT,
                    spot.x,spot.y,spot.z,1,0,0,0,0);
                if(ability==BRIDGE){
                    var q=BlockPos.containing(spot.x,floor,spot.z);
                    if(p.distanceToSqr(Vec3.atCenterOf(q))>18*18)return true;
                    if(!bridge(q))return true;
                }
            }
            at=end;velocity=velocity.add(0,-.023,0);
            if(!stopped)return false;
            if(ability==BLINK){
                var landing=hit.getBlockPos().relative(hit.getDirection());
                if(level.hasChunkAt(landing)&&ShopPowers.relocate(p,level,landing)){
                    level.playSound(null,p.blockPosition(),SoundEvents.ENDERMAN_TELEPORT,SoundSource.PLAYERS,.65f,1.2f);
                    level.sendParticles(ParticleTypes.PORTAL,p.getX(),p.getY()+.6,p.getZ(),12,.3,.45,.3,.1);
                }else p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Нет места для безопасного переноса"));
            }
            if(ability==BLAST){
                level.sendParticles(ParticleTypes.EXPLOSION,at.x,at.y,at.z,3,.6,.35,.6,.04);
                level.playSound(null,BlockPos.containing(at),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.PLAYERS,.8f,1.3f);
                var targets=level.getEntitiesOfClass(Monster.class,new AABB(at,at).inflate(4)).stream()
                    .filter(m->m.isAlive()&&m.distanceToSqr(at)<=16)
                    .sorted(java.util.Comparator.comparingDouble(m->m.distanceToSqr(at))).limit(24).toList();
                for(var m:targets){
                    if(!m.isAlive())continue;
                    var ray=level.clip(new ClipContext(at,m.getEyePosition(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
                    if(ray.getType()==HitResult.Type.MISS)m.hurtServer(level,p.damageSources().playerAttack(p),10);
                }
            }
            return true;
        }
        boolean bridge(BlockPos pos){
            if(!ShopPowers.canEdit(p,pos))return false;
            var state=level.getBlockState(pos);
            if(!state.isAir())return state.isFaceSturdy(level,pos,Direction.UP)&&state.getFluidState().isEmpty();
            if(!level.getEntities((Entity)null,new AABB(pos),e->e instanceof LivingEntity).isEmpty())return false;
            if(p.isCreative())return level.setBlock(pos,Blocks.COBBLESTONE.defaultBlockState(),3);
            for(int i=-1;i<36;i++){
                var stack=i<0?p.getOffhandItem():p.getInventory().getItem(i);
                if(!stack.is(Items.COBBLESTONE))continue;
                if(!level.setBlock(pos,Blocks.COBBLESTONE.defaultBlockState(),3))return false;
                stack.shrink(1);
                if(age%4==0)level.playSound(null,pos,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,.12f,1.6f);
                return true;
            }
            return false;
        }
    }
    static void init(){
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
            (handler,server)->shots.remove(handler.player.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(
            server->{shots.clear();mining.clear();});
        ServerTickEvents.END_SERVER_TICK.register(server->shots.values().removeIf(Bolt::step));
        PlayerBlockBreakEvents.AFTER.register((world,player,pos,state,block)->{
            if(!(player instanceof ServerPlayer p)||p.isCreative()||p.isShiftKeyDown()||!ShopPowers.eligible(p))return;
            var stack=p.getMainHandItem();
            if(!(stack.getItem() instanceof ArtifactItem item)||p.getCooldowns().isOnCooldown(stack)||!mining.add(p.getUUID()))return;
            try{spread(p,pos,state,item,stack);}finally{mining.remove(p.getUUID());}
        });
    }
}
