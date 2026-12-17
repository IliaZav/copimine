package me.copimine.fabric.artifacts;

import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import static net.minecraft.commands.Commands.*;

/**
 * Native item implementation for the first-party artifacts. Item identity is
 * a real registry entry, not a renamed vanilla item. Cooldowns are server
 * authoritative through the player's ItemCooldowns.
 */
public final class Artifacts implements DedicatedServerModInitializer {
    public enum Ability { BERSERK, CLOAK, ANGEL, TOTEM, BELL, MINER, COMPASS }
    public static final Map<String,ArtifactItem> ITEMS=new LinkedHashMap<>();

    public static final class ArtifactItem extends Item {
        private final String id;
        private final Ability ability;
        public ArtifactItem(String id,Ability ability,Properties properties){
            super(properties.stacksTo(1).rarity(Rarity.RARE).setId(ResourceKey.create(Registries.ITEM,
                    Identifier.fromNamespaceAndPath("copimine","artifact_"+id))));
            this.id=id;this.ability=ability;
        }
        public String id(){return id;}
        public Ability ability(){return ability;}
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
            if(level.isClientSide())return InteractionResult.SUCCESS;
            var stack=player.getItemInHand(hand);
            if(player.getCooldowns().isOnCooldown(stack))return InteractionResult.FAIL;
            if(!(player instanceof ServerPlayer p))return InteractionResult.PASS;
            switch(ability){
                case BERSERK -> {
                    p.setHealth(Math.min(p.getMaxHealth(),p.getHealth()+6));
                    p.addEffect(new MobEffectInstance(MobEffects.STRENGTH,100,1,false,true));
                    p.addEffect(new MobEffectInstance(MobEffects.SPEED,80,0,false,true));
                }
                case CLOAK -> {
                    p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,180,0,false,false));
                    p.addEffect(new MobEffectInstance(MobEffects.SPEED,100,0,false,true));
                    p.removeEffect(MobEffects.GLOWING);
                }
                case ANGEL -> {
                    p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,300,0,false,true));
                    p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST,300,1,false,true));
                }
                case TOTEM -> p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,240,2,false,true));
                case BELL -> {
                    for(var e:p.level().getEntities((net.minecraft.world.entity.Entity)null,
                            p.getBoundingBox().inflate(24),e->e instanceof net.minecraft.world.entity.Mob)){
                        if(e instanceof net.minecraft.world.entity.LivingEntity l)
                            l.addEffect(new MobEffectInstance(MobEffects.GLOWING,160,0,false,false));
                    }
                    p.level().playSound(null,p.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.PLAYERS,1.2f,1);
                }
                case MINER -> {
                    p.addEffect(new MobEffectInstance(MobEffects.HASTE,240,1,false,true));
                    p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,400,0,false,false));
                }
                case COMPASS -> {
                    p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,300,0,false,false));
                }
            }
            p.getCooldowns().addCooldown(stack,cooldown());
            return InteractionResult.CONSUME;
        }
        private int cooldown(){return switch(ability){case BERSERK->300;case CLOAK->400;case ANGEL->500;
            case TOTEM->600;case BELL->300;case MINER->300;case COMPASS->200;};}
    }

    private static void register(String id,Ability ability){
        var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine","artifact_"+id));
        var item=new ArtifactItem(id,ability,new Item.Properties());
        Registry.register(BuiltInRegistries.ITEM,key,item);
        ITEMS.put(id,item);
    }
    public static void registerItems(){
        register("berserker_heart",Ability.BERSERK);
        register("night_cloak",Ability.CLOAK);
        register("angel_seal",Ability.ANGEL);
        register("eternal_totem",Ability.TOTEM);
        register("signal_bell",Ability.BELL);
        register("miner_pickaxe",Ability.MINER);
        register("lost_compass",Ability.COMPASS);
    }
    @Override public void onInitializeServer(){
        var artifacts=new ArrayList<Map<String,Object>>();
        ITEMS.forEach((id,item)->artifacts.add(Map.of("id",id,"name",displayName(id),
                "ability",item.ability().name())));
        me.copimine.fabric.PublicFeed.publish("artifacts",artifacts);
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmartifacts").requires(hasPermission(
                    new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            root.then(literal("list").executes(c->{
                c.getSource().sendSuccess(()->Component.literal("Артефакты: "+String.join(", ",ITEMS.keySet())),false);
                return ITEMS.size();
            }));
            root.then(literal("give").then(argument("player",net.minecraft.commands.arguments.EntityArgument.player())
                .then(argument("id",net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->{
                        var p=net.minecraft.commands.arguments.EntityArgument.getPlayer(c,"player");
                        String id=net.minecraft.commands.arguments.StringArgument.getString(c,"id");
                        var item=ITEMS.get(id);
                        if(item==null){
                            c.getSource().sendFailure(Component.literal("Неизвестный артефакт"));
                            return 0;
                        }
                        var stack=new ItemStack(item);
                        stack.set(DataComponents.CUSTOM_NAME,Component.literal(displayName(id)));
                        if(!p.getInventory().add(stack)){
                            var drop=new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY()+.5,p.getZ(),stack);
                            p.level().addFreshEntity(drop);
                        }
                        return 1;
                    }))));
            dispatcher.register(root);
        });
    }
    private static String displayName(String id){
        return switch(id){
            case "berserker_heart"->"Сердце берсерка";
            case "night_cloak"->"Плащ ночи";
            case "angel_seal"->"Печать ангела";
            case "eternal_totem"->"Вечный тотем";
            case "signal_bell"->"Сигнальный колокол";
            case "miner_pickaxe"->"Кирка старателя";
            case "lost_compass"->"Компас потерянного";
            default->id;
        };
    }
}