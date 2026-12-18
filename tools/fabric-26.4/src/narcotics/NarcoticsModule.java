package me.copimine.fabric.narcotics;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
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
    static Laboratory laboratory(){return INSTANCE==null?null:INSTANCE.laboratory;}
    public static String hint(String id){return Laboratory.hint(id);}
    private record Trip(int start,int length,int[] phases,Narcotic type,ServerLevel level,int entityId,Set<UUID> viewers){
        Trip(ServerPlayer player,int length,int[] phases,Narcotic type){
            this(player.level().getServer().getTickCount(),length,phases,type,player.level(),player.getId(),new HashSet<>());
        }
    }
    private static final Map<UUID,Trip> trips=new HashMap<>();
    public enum Narcotic { BORSHEVIK, CHUPS, DRUN, FETA, GIRION, KOLA, SBP, SOS, ZHUZEVO, ASHVEIL, SOULFIRE, VOIDTEAR }
    public static String nameOf(String id){
        return switch(id){
            case "feta"->"Фета";case "kola"->"Кола";case "girion"->"Гирион";case "sos"->"СОС";
            case "sbp"->"СБП";case "drun"->"Друн";case "chups"->"Чупс";case "borshevik"->"Борщевик";
            case "ashveil"->"Пепельная вуаль";case "soulfire"->"Огонь душ";case "voidtear"->"Слеза пустоты";
            default->"Жужево";
        };
    }
    public static final Map<String,DrugItem> ITEMS=new LinkedHashMap<>();
    public static final class DrugItem extends Item {
        private final String id; private final Narcotic type;
        public DrugItem(String id,Narcotic type,Properties p){
            super(p.stacksTo(16).rarity(Rarity.UNCOMMON).setId(ResourceKey.create(Registries.ITEM,
                    Identifier.fromNamespaceAndPath("copimine","narcotic_"+id))));
            this.id=id;this.type=type;
        }
        @Override public Component getName(ItemStack stack){return Component.literal(nameOf(id));}
        public String id(){return id;}
        public Narcotic type(){return type;}
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,
                net.minecraft.world.item.component.TooltipDisplay display,
                java.util.function.Consumer<Component> output,TooltipFlag flag){
            String hint=switch(type){
                case BORSHEVIK,ASHVEIL->"Тьма · 8 с";
                case CHUPS,SOULFIRE->"Тошнота · 8 с";
                case DRUN,VOIDTEAR->"Свечение · 8 с";
                case FETA->"Отравление · 8 с";
                case GIRION->"Скорость и зеркало управления · до 6 с";
                case KOLA->"Тошнота · 8 с  /  скорость · 2 с";
                case SBP->"Замедление · 8 с";
                case SOS->"Утомление · 8 с";
                case ZHUZEVO->"Меняющийся эффект · 12–20 с";
            };
            output.accept(Component.literal(hint).withStyle(net.minecraft.ChatFormatting.GRAY));
            output.accept(Component.literal("Не сочетается с другими настоями").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
            if(level.isClientSide())return InteractionResult.SUCCESS;
            var stack=player.getItemInHand(hand);
            if(player.getCooldowns().isOnCooldown(stack))return InteractionResult.FAIL;
            if(!(player instanceof ServerPlayer user)||!user.isAlive()||user.isSpectator()
                ||!me.copimine.fabric.auth.AuthModule.isAuthenticated(user)||trips.containsKey(user.getUUID()))return InteractionResult.FAIL;
            if(type==Narcotic.ZHUZEVO){
                int[] phases=new int[3+user.getRandom().nextInt(3)];
                for(int i=0;i<phases.length;i++){
                    int k=user.getRandom().nextInt(6);
                    if(i==0 && k==5)k=0;
                    if(i>0 && phases[i-1]==k)k=(k+1)%6;
                    phases[i]=k;
                }
                var trip=new Trip(user,phases.length*80,phases,type);
                trips.put(user.getUUID(),trip);surge(user,phases[0]);
                user.getCooldowns().addCooldown(stack,trip.length+200);
                if(!user.getAbilities().instabuild)stack.shrink(1);
                return InteractionResult.CONSUME;
            }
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
                trips.put(p.getUUID(),new Trip(p,160,null,type));
                sendTripVisual(p,tripMode(type),160,true);
            }
            player.addEffect(new MobEffectInstance(potion,effect==EndRiftAiPolicy.NarcoticEffect.INVERT?120:160,
                    0,false,true));
            if(effect==EndRiftAiPolicy.NarcoticEffect.CHAOS){
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA,120,0,false,false));
                player.addEffect(new MobEffectInstance(MobEffects.LEVITATION,8,0,false,false));
            }
            if(type==Narcotic.KOLA){
                player.addEffect(new MobEffectInstance(MobEffects.SPEED,40,0,false,false));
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
            case KOLA -> "RAINBOW";
            case SBP -> "RAINBOW";
            case SOS -> "VOID";
            case ZHUZEVO -> "GIANT";
            case ASHVEIL -> "ASH";
            case SOULFIRE -> "SOUL";
            case VOIDTEAR -> "VOID";
        };
    }
    private static void sendTripVisual(ServerPlayer player,String mode,int ticks,boolean refresh){
        var trip=trips.get(player.getUUID());
        if(trip==null)return;
        var packet=new me.copimine.fabric.Protocol.TripVisual(trip.entityId,player.getUUID(),mode,ticks);
        // A newly arrived client gets only the remaining duration. Leaving the area clears immediately
        // on the next 10-tick refresh, without replaying the animation on existing observers.
        var retained=new HashSet<UUID>();
        for(var target:player.level().getServer().getPlayerList().getPlayers()){
            if(target.level()!=trip.level || target.distanceToSqr(player)>96*96
                    || !target.isAlive() || !me.copimine.fabric.auth.AuthModule.isAuthenticated(target)
                    || !ServerPlayNetworking.canSend(target,me.copimine.fabric.Protocol.TripVisual.ID))continue;
            var id=target.getUUID();
            if(refresh || !trip.viewers.contains(id))ServerPlayNetworking.send(target,packet);
            retained.add(id);
        }
        var reset=new me.copimine.fabric.Protocol.TripVisual(trip.entityId,player.getUUID(),"NONE",0);
        for(var id:trip.viewers)if(!retained.contains(id)){
            var old=player.level().getServer().getPlayerList().getPlayer(id);
            if(old!=null&&ServerPlayNetworking.canSend(old,me.copimine.fabric.Protocol.TripVisual.ID))
                ServerPlayNetworking.send(old,reset);
        }
        trip.viewers.retainAll(retained);
        trip.viewers.addAll(retained);
    }
    private static void clearTrip(net.minecraft.server.MinecraftServer server,UUID owner,Trip trip){
        var packet=new me.copimine.fabric.Protocol.TripVisual(trip.entityId,owner,"NONE",0);
        for(var id:trip.viewers){
            var target=server.getPlayerList().getPlayer(id);
            if(target!=null && ServerPlayNetworking.canSend(target,me.copimine.fabric.Protocol.TripVisual.ID))
                ServerPlayNetworking.send(target,packet);
        }
    }
    private static String surgeMode(int phase){
        return switch(phase){case 0->"VOID";case 1->"GIANT";case 2->"TINY";case 3->"ASH";case 4->"SOUL";default->"RAINBOW";};
    }
    private static void surge(ServerPlayer p,int phase){
        sendTripVisual(p,surgeMode(phase),80,true);
        me.copimine.fabric.Panel.show(p,"trip",phase==2?"MIRROR":"RESET");
        switch(phase){
            case 0->{
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS,60,0,false,false));
                p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,75,1,false,false));
            }
            case 1->{
                p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,76,2,false,false));
                p.addEffect(new MobEffectInstance(MobEffects.STRENGTH,64,0,false,false));
            }
            case 2->p.addEffect(new MobEffectInstance(MobEffects.SPEED,58,1,false,false));
            case 3->{
                p.addEffect(new MobEffectInstance(MobEffects.POISON,70,0,false,false));
                p.addEffect(new MobEffectInstance(MobEffects.HUNGER,75,1,false,false));
            }
            case 4->{
                p.addEffect(new MobEffectInstance(MobEffects.LEVITATION,16,0,false,false));
                p.addEffect(new MobEffectInstance(MobEffects.GLOWING,72,0,false,false));
            }
            default->p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,60,0,false,false));
        }
        var sound=switch(phase%3){
            case 0->net.minecraft.sounds.SoundEvents.WARDEN_AMBIENT;
            case 1->net.minecraft.sounds.SoundEvents.PHANTOM_AMBIENT;
            default->net.minecraft.sounds.SoundEvents.ENDERMAN_AMBIENT;
        };
        p.level().playSound(null,p.blockPosition(),sound,net.minecraft.sounds.SoundSource.AMBIENT,
                .45f,.55f+p.getRandom().nextFloat()*.7f);
    }
    private void tickTrips(net.minecraft.server.MinecraftServer server){
        var it=trips.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var trip=entry.getValue();
            int age=server.getTickCount()-trip.start;
            var p=server.getPlayerList().getPlayer(entry.getKey());
            if(p==null||!p.isAlive()||p.isSpectator()||p.level()!=trip.level||p.getId()!=trip.entityId
                    ||!me.copimine.fabric.auth.AuthModule.isAuthenticated(p)||age>=trip.length){
                clearTrip(server,entry.getKey(),trip);
                if(p!=null)me.copimine.fabric.Panel.show(p,"trip","RESET");
                it.remove();continue;
            }
            if(trip.phases!=null && age>0 && age%80==0)surge(p,trip.phases[age/80]);
            else if(age>0 && age%10==0)
                sendTripVisual(p,trip.phases==null?tripMode(trip.type):surgeMode(trip.phases[age/80]),
                        trip.phases==null?trip.length-age:80-age%80,false);
            if(age%16==0)p.level().sendParticles(tripParticles(trip.type),
                    p.getX(),p.getY()+1,p.getZ(),4,.35,.48,.35,.025);
        }
    }

    private static net.minecraft.core.particles.ParticleOptions tripParticles(Narcotic type){
        return switch(type){
            case BORSHEVIK,ASHVEIL->net.minecraft.core.particles.ParticleTypes.ASH;
            case CHUPS,KOLA->net.minecraft.core.particles.ParticleTypes.BUBBLE_POP;
            case DRUN,VOIDTEAR->net.minecraft.core.particles.ParticleTypes.END_ROD;
            case FETA,SBP->net.minecraft.core.particles.ParticleTypes.MYCELIUM;
            case GIRION,SOS->net.minecraft.core.particles.ParticleTypes.ENCHANT;
            case SOULFIRE->net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME;
            case ZHUZEVO->net.minecraft.core.particles.ParticleTypes.PORTAL;
        };
    }

    public static void registerItems(){
        for(var n:Narcotic.values())register(n.name().toLowerCase(Locale.ROOT),n);
    }
    @Override public void onInitializeServer(){
        INSTANCE=this;
        laboratory=new Laboratory();
        laboratory.register();
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler,server)->{
                    var owner=handler.player.getUUID();
                    var trip=trips.remove(owner);
                    if(trip!=null){
                        trip.viewers.remove(owner);
                        clearTrip(server,owner,trip);
                    }
                    for(var active:trips.values())active.viewers.remove(owner);
                });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server->trips.clear());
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

                    if(!p.getInventory().add(stack))p.level().addFreshEntity(
                            new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),stack));
                    return 1;
                }))));
            dispatcher.register(root);
        });
    }
}
