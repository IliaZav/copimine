package me.copimine.fabric.narcotics;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import me.copimine.endevent.domain.EndRiftAiPolicy;
import static net.minecraft.commands.Commands.*;

/**
 * Native narcotic items and a bounded effect lease. The visual shader bridge of
 * the old client is not copied into the mod; the server applies the documented
 * potion-equivalent effect and clears it when the item effect expires.
 */
public final class NarcoticsModule implements DedicatedServerModInitializer {
    private static NarcoticsModule INSTANCE;
    private Laboratory laboratory;
    private static final Map<UUID,Long> trips=new HashMap<>();
    public enum Narcotic { BORSHEVIK, CHUPS, DRUN, FETA, GIRION, KOLA, SBP, SOS, ZHUZEVO, ASHVEIL, SOULFIRE, VOIDTEAR }
    public static final Map<String,DrugItem> ITEMS=new LinkedHashMap<>();
    public static final class DrugItem extends Item {
        private final String id; private final Narcotic type;
        public DrugItem(String id,Narcotic type,Properties p){
            super(p.stacksTo(16).rarity(Rarity.UNCOMMON).setId(ResourceKey.create(Registries.ITEM,
                    Identifier.fromNamespaceAndPath("copimine","narcotic_"+id))));
            this.id=id;this.type=type;
        }
        public String id(){return id;}
        public Narcotic type(){return type;}
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
            if(level.isClientSide())return InteractionResult.SUCCESS;
            var stack=player.getItemInHand(hand);
            if(player.getCooldowns().isOnCooldown(stack))return InteractionResult.FAIL;
            var effect=EndRiftAiPolicy.randomNarcoticEffect(type.ordinal());
            var potion=switch(effect){
                case DESATURATE->MobEffects.DARKNESS;
                case COLOR_CONVOLVE->MobEffects.NAUSEA;
                case SCAN_PINCUSHION->MobEffects.GLOWING;
                case GREEN_NOISE->MobEffects.POISON;
                case INVERT->MobEffects.SPEED;
                case WOBBLE->MobEffects.NAUSEA;
                case BLOBS->MobEffects.SLOWNESS;
                case PENCIL->MobEffects.MINING_FATIGUE;
                case CHAOS->MobEffects.WEAKNESS;
            };
            if(player instanceof net.minecraft.server.level.ServerPlayer p){
                me.copimine.fabric.Panel.show(p,"trip",effect.name());
                trips.put(p.getUUID(),p.level().getGameTime()+160);
                sendTripVisual(p,tripMode(type),160);
            }
            player.addEffect(new MobEffectInstance(potion,effect==EndRiftAiPolicy.NarcoticEffect.INVERT?120:160,
                    0,false,true));
            if(effect==EndRiftAiPolicy.NarcoticEffect.CHAOS){
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA,120,0,false,false));
                player.addEffect(new MobEffectInstance(MobEffects.LEVITATION,8,0,false,false));
            }
            if(effect==EndRiftAiPolicy.NarcoticEffect.WOBBLE){
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA,120,0,false,false));
            }
            player.getCooldowns().addCooldown(stack,300);
            if(!player.getAbilities().instabuild)stack.shrink(1);
            return InteractionResult.CONSUME;
        }
    }
    private static void register(String id,Narcotic type){
        var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine","narcotic_"+id));
        var item=new DrugItem(id,type,new Item.Properties());
        Registry.register(BuiltInRegistries.ITEM,key,item);ITEMS.put(id,item);
    }
    private static String tripMode(Narcotic type){
        return switch(type){
            case BORSHEVIK -> "GIANT";
            case CHUPS -> "TINY";
            case DRUN -> "RAINBOW";
            case FETA -> "SOUL";
            case GIRION -> "ASH";
            case KOLA -> "TINY";
            case SBP -> "RAINBOW";
            case SOS -> "VOID";
            case ZHUZEVO -> "GIANT";
            case ASHVEIL -> "ASH";
            case SOULFIRE -> "SOUL";
            case VOIDTEAR -> "VOID";
        };
    }
    private static void sendTripVisual(net.minecraft.server.level.ServerPlayer player,String mode,int ticks){
        var packet=new me.copimine.fabric.Protocol.TripVisual(player.getId(),player.getUUID(),mode,ticks);
        for(var target:player.level().getServer().getPlayerList().getPlayers())
            if(ServerPlayNetworking.canSend(target,me.copimine.fabric.Protocol.TripVisual.ID))
                ServerPlayNetworking.send(target,packet);
    }
    private void tickTrips(net.minecraft.server.MinecraftServer server){
        if(trips.isEmpty())return;
        long now=server.getTickCount();
        var it=trips.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var p=server.getPlayerList().getPlayer(entry.getKey());
            if(p==null||!p.isAlive()||p.isSpectator()||now>entry.getValue()){
                it.remove();continue;
            }
            if(now%20!=0)continue;
            p.addEffect(new MobEffectInstance(MobEffects.NAUSEA,50,0,false,false));
            p.level().sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                    p.getX(),p.getY()+1,p.getZ(),8,.8,.8,.8,.02);
            if(now%40==0)p.addEffect(new MobEffectInstance(MobEffects.DARKNESS,30,0,false,false));
            if(now%60==0)p.addEffect(new MobEffectInstance(MobEffects.LEVITATION,5,0,false,false));
            if(now%30==0){
                var sound=switch((int)(now/30)%3){
                    case 0->net.minecraft.sounds.SoundEvents.WARDEN_AMBIENT;
                    case 1->net.minecraft.sounds.SoundEvents.PHANTOM_AMBIENT;
                    default->net.minecraft.sounds.SoundEvents.ENDERMAN_AMBIENT;
                };
                p.level().playSound(null,p.blockPosition(),sound,net.minecraft.sounds.SoundSource.AMBIENT,
                        .45f,.55f+java.util.concurrent.ThreadLocalRandom.current().nextFloat()*.7f);
            }
        }
    }
    public static void registerItems(){
        for(var n:Narcotic.values())register(n.name().toLowerCase(Locale.ROOT),n);
    }
    @Override public void onInitializeServer(){
        INSTANCE=this;
        laboratory=new Laboratory();
        laboratory.register();
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler,server)->trips.remove(handler.player.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(this::tickTrips);
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmnarcotics").requires(hasPermission(
                    new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            root.then(literal("list").executes(c->{
                c.getSource().sendSuccess(()->Component.literal("Вещества: "+String.join(", ",ITEMS.keySet())),false);
                return ITEMS.size();
            }));
            root.then(literal("give").then(argument("player",net.minecraft.commands.arguments.EntityArgument.player())
                .then(argument("id",net.minecraft.commands.arguments.StringArgument.word()).executes(c->{
                    var p=net.minecraft.commands.arguments.EntityArgument.getPlayer(c,"player");
                    var item=ITEMS.get(net.minecraft.commands.arguments.StringArgument.getString(c,"id"));
                    if(item==null){c.getSource().sendFailure(Component.literal("Неизвестное вещество"));return 0;}
                    var stack=new ItemStack(item,4);
                    stack.set(DataComponents.CUSTOM_NAME,Component.literal(item.id()));
                    if(!p.getInventory().add(stack))p.level().addFreshEntity(
                            new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),stack));
                    return 1;
                }))));
            dispatcher.register(root);
        });
    }
}