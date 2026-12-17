package me.copimine.fabric.narcotics;

import java.util.*;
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
    public enum Narcotic { BORSHEVIK, CHUPS, DRUN, FETA, GIRION, KOLA, SBP, SOS, ZHUZEVO }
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
                if(effect.name().equals("INVERT")||effect.name().equals("CHAOS"))
                    p.sendSystemMessage(Component.literal("Зеркальное движение • 6 с"));
            }
            player.addEffect(new MobEffectInstance(potion,160,0,false,true));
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
    public static void registerItems(){
        for(var n:Narcotic.values())register(n.name().toLowerCase(Locale.ROOT),n);
    }
    public static void openAlchemy(net.minecraft.server.level.ServerPlayer player){
        if(INSTANCE==null||INSTANCE.laboratory==null)
            me.copimine.fabric.Panel.show(player,"offline","Алхимия ещё не инициализирована");
        else INSTANCE.laboratory.openRecipes(player);
    }
    @Override public void onInitializeServer(){
        INSTANCE=this;
        laboratory=new Laboratory();
        laboratory.register();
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