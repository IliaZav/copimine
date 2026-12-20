package me.copimine.fabric.artifacts;

import java.util.*;
import me.copimine.fabric.artifacts.Artifacts.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.dungeon.DungeonModule;
import me.copimine.fabric.world.WorldModule;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.equipment.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import static me.copimine.fabric.artifacts.Artifacts.Ability.*;

final class ShopPowers {
    private static final int[][] LANDING_COLUMNS={{0,0},{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{-1,1},{1,-1},{1,1}};
    private record Flight(ServerLevel level,int expires){}
    private static final Map<UUID,Flight> flight=new HashMap<>();
    private static final class Watch {
        final GlobalPos anchor;
        final java.lang.ref.WeakReference<net.minecraft.world.level.block.entity.BlockEntity> chest;
        long lastAlert=Long.MIN_VALUE;
        Watch(ServerLevel world,BlockPos pos){
            anchor=GlobalPos.of(world.dimension(),pos.immutable());
            chest=new java.lang.ref.WeakReference<>(world.getBlockEntity(pos));
        }
    }
    private static final Map<UUID,Watch> bells=new HashMap<>();
    static Item.Properties properties(Ability ability){
        var p=new Item.Properties();
        return switch(ability){
            case MINER,SHIFT,WIDE,VEIN,PROSPECT->p.pickaxe(ToolMaterial.NETHERITE,1,-2.8f);
            case FOREST,BELT->p.axe(ToolMaterial.NETHERITE,5,-3);
            case FARM->p.hoe(ToolMaterial.NETHERITE,-4,0);
            case DIG->p.shovel(ToolMaterial.NETHERITE,1.5f,-3);
            case DRAGON,DUTY->p.sword(ToolMaterial.NETHERITE,3,-2.4f);
            case SCYTHE->p.sword(ToolMaterial.NETHERITE,3,-2.6f);
            case HAMMER->p.axe(ToolMaterial.NETHERITE,6,-3.3f);
            case TANK->p.humanoidArmor(armor("vest_tank"),ArmorType.CHESTPLATE);
            case TREASURY->p.humanoidArmor(armor("vest_treasurer"),ArmorType.CHESTPLATE);
            case HELM->p.humanoidArmor(armor("helmet_foreman"),ArmorType.HELMET);
            default->p;
        };
    }
    private static ArmorMaterial armor(String asset){
        var base=ArmorMaterials.NETHERITE;
        var key=net.minecraft.resources.ResourceKey.create(EquipmentAssets.ROOT_ID,
            net.minecraft.resources.Identifier.fromNamespaceAndPath("copimine",asset));
        return new ArmorMaterial(base.durability(),base.defense(),base.enchantmentValue(),base.equipSound(),
            base.toughness(),base.knockbackResistance(),base.repairIngredient(),key);
    }
    static boolean eligible(ServerPlayer p){
        return p.isAlive()&&!p.isSpectator()&&AuthModule.isAuthenticated(p);
    }
    static boolean canEdit(ServerPlayer p,BlockPos pos){
        var w=p.level();
        return eligible(p)&&p.mayBuild()&&!RiftService.get().participant(p)&&!WorldModule.locked(w)
            && w.hasChunkAt(pos)&&!w.isOutsideBuildHeight(pos)&&w.getWorldBorder().isWithinBounds(pos)
            && w.mayInteract(p,pos)&&!DungeonModule.protectedBlock(w,pos)&&!RiftService.get().eventBlock(w,pos);
    }
    static void cooldown(ServerPlayer p,ArtifactItem item){
        if(item.seconds>0)for(var other:Artifacts.ITEMS.values())if(item.ability==other.ability)
            p.getCooldowns().addCooldown(new ItemStack(other),item.seconds*20);
    }
    private static boolean has(ItemStack stack,Ability a){return stack.getItem() instanceof ArtifactItem i && i.ability==a;}
    private static void buff(LivingEntity p,Holder<MobEffect> effect,int ticks,int level){
        p.addEffect(new MobEffectInstance(effect,ticks,level,false,false));
    }
    private static void pulse(ServerPlayer p,ParticleOptions type,SoundEvent sound){
        p.level().sendParticles(type,p.getX(),p.getY()+.95,p.getZ(),13,.45,.55,.45,.035);
        p.level().playSound(null,p.blockPosition(),sound,SoundSource.PLAYERS,.6f,1.1f);
    }
    private static List<Monster> nearby(ServerPlayer p,Vec3 center,double radius){
        return p.level().getEntitiesOfClass(Monster.class,new AABB(center,center).inflate(radius),
            m->m.isAlive()&&m.distanceToSqr(center)<radius*radius&&p.hasLineOfSight(m))
            .stream().sorted(Comparator.comparingDouble(m->m.distanceToSqr(center))).limit(24).toList();
    }
    private static InteractionResult feedback(ServerPlayer p,String text){
        p.sendSystemMessage(Component.literal(text),true);
        return InteractionResult.FAIL;
    }
    static InteractionResult use(ServerPlayer p,ArtifactItem item,InteractionHand hand,UseOnContext ctx){
        var stack=p.getItemInHand(hand);
        var w=p.level();
        if(!eligible(p)||p.getCooldowns().isOnCooldown(stack))return InteractionResult.FAIL;
        if(item.ability==BELL && ctx!=null && !p.isShiftKeyDown() && w.getBlockState(ctx.getClickedPos()).getBlock() instanceof ChestBlock)
            return InteractionResult.PASS;
        ParticleOptions color=ParticleTypes.ENCHANT;
        SoundEvent sound=SoundEvents.AMETHYST_BLOCK_CHIME;
        switch(item.ability){
            case REPAIR->{
                var tool=p.getItemInHand(hand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
                if(!tool.isDamaged()||tool.getItem() instanceof ArtifactItem)return feedback(p,"Возьмите повреждённый обычный предмет в другую руку.");
                tool.setDamageValue(0);
                if(!p.isCreative())stack.shrink(1);
                color=ParticleTypes.WAX_OFF;sound=SoundEvents.ANVIL_LAND;
            }
            case BERSERK->{
                boolean low=p.getHealth()<p.getMaxHealth()*.5f;
                if(!low)return feedback(p,"Нужно меньше половины здоровья.");
                p.heal(6);buff(p,MobEffects.STRENGTH,100,1);buff(p,MobEffects.SPEED,80,0);
                color=ParticleTypes.CRIT;sound=SoundEvents.RAVAGER_ROAR;
            }
            case CLOAK->{
                buff(p,MobEffects.INVISIBILITY,180,0);buff(p,MobEffects.SPEED,100,0);p.removeEffect(MobEffects.GLOWING);
                color=ParticleTypes.REVERSE_PORTAL;sound=SoundEvents.ENDERMAN_TELEPORT;
            }
            case ANGEL->{buff(p,MobEffects.SLOW_FALLING,300,0);buff(p,MobEffects.JUMP_BOOST,300,1);color=ParticleTypes.CLOUD;}
            case WINGS->{
                if(p.getAbilities().mayfly||RiftService.get().participant(p)||p.isPassenger())return InteractionResult.FAIL;
                p.getAbilities().mayfly=true;p.getAbilities().flying=true;p.onUpdateAbilities();
                flight.put(p.getUUID(),new Flight(w,w.getServer().getTickCount()+300));
                color=ParticleTypes.CLOUD;
            }
            case BELL->{
                if(ctx!=null && p.isShiftKeyDown() && w.getBlockState(ctx.getClickedPos()).getBlock() instanceof ChestBlock){
                    var pos=ctx.getClickedPos();
                    if(!canEdit(p,pos)||w.getBlockEntity(pos)==null)return InteractionResult.FAIL;
                    Watch old=bells.get(p.getUUID());
                    if(old!=null&&old.chest.get()==w.getBlockEntity(pos)){
                        bells.remove(p.getUUID());
                        p.sendSystemMessage(Component.literal("Дозор снят."));
                    }else{
                        bells.put(p.getUUID(),new Watch(w,pos));
                        p.sendSystemMessage(Component.literal("Дозор включён. Держите колокол в любой руке."));
                    }
                }else{
                    var visible=nearby(p,p.position(),22);
                    if(visible.isEmpty())return feedback(p,"В пределах 22 блоков не видно монстров.");
                    for(var m:visible)buff(m,MobEffects.GLOWING,140,0);
                }
                color=ParticleTypes.NOTE;
                sound=SoundEvents.BELL_BLOCK;
            }
            case SHIFT,MINER->{
                buff(p,MobEffects.HASTE,item.ability==SHIFT?3600:240,1);
                if(item.ability==MINER)buff(p,MobEffects.NIGHT_VISION,400,0);
                color=ParticleTypes.WAX_OFF;
            }
            case COMPASS->{
                var drop=w.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(32),e->e.isAlive()&&e.distanceToSqr(p)<=32*32)
                    .stream().min(Comparator.comparingDouble(e->e.distanceToSqr(p))).orElse(null);
                if(drop==null){p.sendSystemMessage(Component.literal("Поблизости нет выпавших предметов"));return InteractionResult.FAIL;}
                var origin=p.getEyePosition();
                var delta=drop.position().subtract(origin);
                // The slotted compass traces a short bearing; the brass locator places a pin on the drop.
                int points=item.id.equals("lost_compass")?8:18;
                double length=item.id.equals("lost_compass")?Math.min(delta.length(),5.0):delta.length();
                var step=delta.normalize().scale(length/points);
                for(int i=1;i<=points;i++){
                    var v=origin.add(step.scale(i));
                    w.sendParticles(p,ParticleTypes.END_ROD,false,false,v.x,v.y,v.z,1,0,0,0,0);
                }
                if(!item.id.equals("lost_compass"))
                    w.sendParticles(p,ParticleTypes.WAX_ON,false,false,drop.getX(),drop.getY()+.25,drop.getZ(),8,.24,.2,.24,.01);
                // Precise inventory-help information stays with the user, not in public chat.
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(
                    Component.literal("До предмета: "+Math.max(1,Math.round(delta.length()))+" бл.")));
                cooldown(p,item);
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_CHIME),
                    SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.55f,1.35f,p.getRandom().nextLong()));
                return InteractionResult.CONSUME;
            }
            case NOTE->{
                sound=SoundEvents.BOOK_PAGE_TURN.value();
                p.sendSystemMessage(Component.literal(me.copimine.fabric.narcotics.NarcoticsModule.hint(item.id.substring(16))));
            }
            case HOME,GRAVE->{
                var cfg=p.getRespawnConfig();
                var spawn=cfg==null?w.getServer().overworld().getRespawnData():cfg.respawnData();
                var go=item.ability==HOME?GlobalPos.of(spawn.dimension(),spawn.pos()):p.getLastDeathLocation().orElse(null);
                if(go==null||!relocate(p,w.getServer().getLevel(go.dimension()),go.pos()))return feedback(p,"Безопасное место для переноса не найдено.");
                if(item.ability==GRAVE&&!p.isCreative())stack.shrink(1);
                color=ParticleTypes.PORTAL;sound=SoundEvents.ENDERMAN_TELEPORT;
            }
            case TORCH->{
                if(ctx==null)return InteractionResult.PASS;
                var side=ctx.getClickedFace();
                var pos=ctx.getClickedPos().relative(side);
                if(!canEdit(p,pos)||!w.getBlockState(pos).isAir())return InteractionResult.FAIL;
                var torch=Blocks.TORCH.defaultBlockState();
                if(side.getAxis().isHorizontal()){
                    var wall=Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING,side);
                    if(wall.canSurvive(w,pos))torch=wall;
                }
                if(!torch.canSurvive(w,pos)||!w.setBlock(pos,torch,3))return InteractionResult.FAIL;
                color=ParticleTypes.FLAME;
            }
            case BOOST->{
                if(!p.isFallFlying()||p.isPassenger())return feedback(p,"Сначала раскройте элитры.");
                p.setDeltaMovement(p.getDeltaMovement().scale(.35).add(p.getLookAngle().scale(1.4)));p.syncVelocity=true;
                color=ParticleTypes.FIREWORK;sound=SoundEvents.ARROW_SHOOT;
            }
            case CLEANSE->{
                boolean removed=false;
                for(var e:List.of(MobEffects.POISON,MobEffects.WEAKNESS,MobEffects.SLOWNESS,MobEffects.MINING_FATIGUE))
                    removed|=p.removeEffect(e);
                if(!removed)return feedback(p,"Нет эффектов, которые можно снять.");
                color=ParticleTypes.HAPPY_VILLAGER;sound=SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES;
            }
            case HAMMER,TIME->{
                var targets=nearby(p,p.position(),item.ability==TIME?10:6);
                if(targets.isEmpty())return feedback(p,"В зоне удара нет видимых монстров.");
                for(var m:targets){
                    buff(m,MobEffects.SLOWNESS,item.ability==TIME?80:30,3);
                    if(item.ability==HAMMER){
                        var away=m.position().subtract(p.position()).multiply(1,0,1).normalize();
                        m.push(away.x*.28,.84,away.z*.28);
                    }
                }
                for(int i=0;i<Math.min(6,targets.size());i++){
                    var hit=targets.get(i);
                    w.sendParticles(item.ability==TIME?ParticleTypes.ENCHANT:ParticleTypes.CLOUD,
                        hit.getX(),hit.getY()+.18,hit.getZ(),3,.2,.08,.2,.015);
                }
                if(item.ability==TIME){
                    color=ParticleTypes.ENCHANT;sound=SoundEvents.BELL_BLOCK;
                }else{
                    color=ParticleTypes.CLOUD;sound=SoundEvents.ANVIL_LAND;
                }
            }
            case HELM,TANK,TREASURY->{return InteractionResult.PASS;}
            case FARM->{
                if(ctx==null||!p.isShiftKeyDown()||!ShopTools.harvest(p,ctx.getClickedPos(),stack))return InteractionResult.PASS;
                color=ParticleTypes.HAPPY_VILLAGER;sound=SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES;
            }
            case BLINK,BRIDGE,BLAST->{
                if(!ShopTools.shoot(p,item.ability))return InteractionResult.FAIL;
                cooldown(p,item);
                return InteractionResult.CONSUME;
            }
            default->{return InteractionResult.PASS;}
        }
        cooldown(p,item);pulse(p,color,sound);return InteractionResult.CONSUME;
    }
    static boolean relocate(ServerPlayer p,ServerLevel world,BlockPos pos){
        if(world==null||WorldModule.locked(world)||RiftService.get().participant(p)||p.isPassenger()
            ||!world.getWorldBorder().isWithinBounds(pos)||world.isOutsideBuildHeight(pos))return false;
        // Only the recorded destination may request a chunk. Projectiles stay in loaded chunks.
        world.getChunkAt(pos);
        for(int dy:new int[]{0,1,-1,2,-2,3})for(var column:LANDING_COLUMNS){
            var q=pos.offset(column[0],dy,column[1]);
            var head=q.above();var ground=q.below();
            if(!world.hasChunkAt(q)||world.isOutsideBuildHeight(head)||world.isOutsideBuildHeight(ground)
                ||DungeonModule.protectedBlock(world,q)||DungeonModule.protectedBlock(world,head)
                ||RiftService.get().eventBlock(world,q)||RiftService.get().eventBlock(world,head)
                ||!world.getBlockState(q).isAir()||!world.getBlockState(head).isAir())continue;
            var floor=world.getBlockState(ground);
            if(!floor.isFaceSturdy(world,ground,Direction.UP)||floor.is(Blocks.MAGMA_BLOCK)
                ||((floor.is(Blocks.CAMPFIRE)||floor.is(Blocks.SOUL_CAMPFIRE))
                    &&floor.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)))continue;
            var at=Vec3.atBottomCenterOf(q);
            var box=p.getBoundingBox().move(at.subtract(p.position()));
            if(world.getWorldBorder().isWithinBounds(box)&&world.noCollision(null,box)
                &&p.teleportTo(world,at.x,at.y,at.z,Set.of(),p.getYRot(),0f,true)){p.resetFallDistance();return true;}
        }
        return false;
    }
    static void hit(ServerPlayer p,LivingEntity target,ArtifactItem item,ItemStack stack){
        if(!eligible(p)||target==p||(!target.isAlive()&&item.ability!=SCYTHE)||p.getCooldowns().isOnCooldown(stack)
            ||target instanceof ServerPlayer other&&!p.canHarmPlayer(other))return;
        switch(item.ability){
            case DRAGON->{buff(target,MobEffects.WEAKNESS,65,0);target.igniteForSeconds(3);}
            case DUTY->{buff(target,MobEffects.SLOWNESS,60,1);buff(target,MobEffects.WEAKNESS,80,1);}
            case BELT->{var v=p.getLookAngle();target.push(v.x*.9,.4,v.z*.9);buff(target,MobEffects.SLOWNESS,50,0);}
            case SCYTHE->{
                if(!(target instanceof Monster||target instanceof ServerPlayer)||p.getHealth()>=p.getMaxHealth())return;
                p.heal(4);
            }
            default->{return;}
        }
        cooldown(p,item);
        p.level().playSound(null,target.blockPosition(),item.ability==DRAGON?SoundEvents.GENERIC_EXPLODE.value():
            item.ability==SCYTHE?SoundEvents.AMETHYST_BLOCK_CHIME:SoundEvents.RAVAGER_ATTACK,SoundSource.PLAYERS,.38f,1.4f);
        p.level().sendParticles(item.ability==DRAGON?ParticleTypes.FLAME:item.ability==SCYTHE?ParticleTypes.ENCHANTED_HIT:ParticleTypes.CRIT,
            target.getX(),target.getY()+1,target.getZ(),12,.35,.4,.35,.05);
        if(item.ability==SCYTHE)
            p.level().sendParticles(ParticleTypes.HEART,p.getX(),p.getY()+1.1,p.getZ(),3,.2,.28,.2,0);
    }
    private static void land(ServerPlayer p){
        if(flight.remove(p.getUUID())==null||p.isCreative()||p.isSpectator())return;
        p.getAbilities().mayfly=false;p.getAbilities().flying=false;p.onUpdateAbilities();
        p.resetFallDistance();buff(p,MobEffects.SLOW_FALLING,160,0);
    }
    static void init(){
        ShopTools.init();
        ServerLivingEntityEvents.ALLOW_DEATH.register((e,src,damage)->{
            if(e instanceof ServerPlayer p && eligibleDying(p)){
                var held=p.getMainHandItem();
                if(has(held,TOTEM)&&!p.getCooldowns().isOnCooldown(held)&&!src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)){
                    cooldown(p,(ArtifactItem)held.getItem());p.setHealth(2);
                    buff(p,MobEffects.REGENERATION,120,1);buff(p,MobEffects.ABSORPTION,200,1);
                    p.level().broadcastEntityEvent(p,(byte)35);
                    return false;
                }
            }
            return true;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity,source,base,actual,blocked)->{
            if(actual<=0||blocked||!(entity instanceof ServerPlayer p)||!eligible(p))return;
            var chest=p.getItemBySlot(EquipmentSlot.CHEST);
            if((has(chest,TANK)||has(chest,TREASURY))&&!p.getCooldowns().isOnCooldown(chest)){
                cooldown(p,(ArtifactItem)chest.getItem());
                if(has(chest,TANK))buff(p,MobEffects.RESISTANCE,80,1);
                else buff(p,MobEffects.ABSORPTION,120,1);
                if(has(chest,TANK))pulse(p,ParticleTypes.CRIT,SoundEvents.SHIELD_BLOCK.value());
                else pulse(p,ParticleTypes.WAX_OFF,SoundEvents.AMETHYST_BLOCK_CHIME);
            }
        });
        UseBlockCallback.EVENT.register((who,w,hand,hit)->{
            if(who instanceof ServerPlayer opener && hand==InteractionHand.MAIN_HAND && eligible(opener)
                && w.getBlockState(hit.getBlockPos()).getBlock() instanceof ChestBlock){
                var pos=GlobalPos.of(w.dimension(),hit.getBlockPos());
                bells.forEach((id,watch)->{
                    if(!watch.anchor.equals(pos)||opener.getUUID().equals(id)
                            ||watch.chest.get()==null||watch.chest.get()!=w.getBlockEntity(pos.pos())
                            ||opener.level().getGameTime()<watch.lastAlert+60)return;
                    var owner=opener.level().getServer().getPlayerList().getPlayer(id);
                    if(owner!=null&&owner.level()==opener.level()&&eligible(owner)
                            &&(has(owner.getMainHandItem(),BELL)||has(owner.getOffhandItem(),BELL))){
                        watch.lastAlert=opener.level().getGameTime();
                        owner.sendSystemMessage(Component.literal("К сундуку прикасается "+opener.getName().getString()));
                        pulse(owner,ParticleTypes.NOTE,SoundEvents.BELL_BLOCK);
                    }
                });
            }
            return InteractionResult.PASS;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{land(h.player);bells.remove(h.player.getUUID());});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{
            var players=s.getPlayerList();
            if(players!=null)players.getPlayers().forEach(ShopPowers::land);
            flight.clear();bells.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(s->{
            if(s.getTickCount()%10!=0)return;
            bells.values().removeIf(watch->{
                var chest=watch.chest.get();
                return chest==null||chest.isRemoved();
            });
            for(var p:s.getPlayerList().getPlayers()){
                var until=flight.get(p.getUUID());
                if(until!=null&&(!eligible(p)||s.getTickCount()>=until.expires()||p.level()!=until.level()
                        ||p.isPassenger()||RiftService.get().participant(p)))land(p);
                if(s.getTickCount()%100==0&&eligible(p)&&has(p.getItemBySlot(EquipmentSlot.HEAD),HELM)
                    &&!p.level().canSeeSky(p.blockPosition()))buff(p,MobEffects.NIGHT_VISION,320,0);
            }
        });
    }
    private static boolean eligibleDying(ServerPlayer p){return !p.isSpectator()&&AuthModule.isAuthenticated(p);}
}
