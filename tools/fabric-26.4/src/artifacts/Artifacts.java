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
    public enum Ability { ANGEL, BELL, BELT, BERSERK, BLAST, BLINK, BOOST, BRIDGE, CLEANSE, CLOAK, COMPASS, DIG, DRAGON, DUTY, FARM, FOREST, GRAVE, HAMMER, HELM, HOME, MINER, NOTE, PROSPECT, REPAIR, SCYTHE, SHIFT, TANK, TIME, TORCH, TOTEM, TREASURY, VEIN, WIDE, WINGS }
    public static final Map<String,ArtifactItem> ITEMS=new LinkedHashMap<>();

    public static final class ArtifactItem extends Item {
        final String id,label,hint;
        final Ability ability;
        final int seconds;
        ArtifactItem(String id,String label,Ability ability,int seconds,String hint){
            super(ShopPowers.properties(ability).stacksTo(1).rarity(Rarity.RARE).setId(ResourceKey.create(Registries.ITEM,
                    Identifier.fromNamespaceAndPath("copimine","artifact_"+id))));
            this.id=id;this.label=label;this.ability=ability;this.seconds=seconds;this.hint=hint;
        }
        public String id(){return id;}
        public Ability ability(){return ability;}
        @Override public Component getName(ItemStack stack){return Component.literal(label);}
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,net.minecraft.world.item.component.TooltipDisplay display,
                java.util.function.Consumer<Component> output,TooltipFlag flag){
            output.accept(Component.literal(hint).withStyle(net.minecraft.ChatFormatting.AQUA));
            if(seconds>0)output.accept(Component.literal("Перезарядка   "+seconds+" с").withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
            if(ability==Ability.HELM||ability==Ability.TANK||ability==Ability.TREASURY)return super.use(level,player,hand);
            if(level.isClientSide())return InteractionResult.SUCCESS;
            if(!(player instanceof ServerPlayer p))return InteractionResult.PASS;
            return ShopPowers.use(p,this,hand,null);
        }
        @Override public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx){
            if(ctx.getLevel().isClientSide())return InteractionResult.SUCCESS;
            if(!(ctx.getPlayer() instanceof ServerPlayer p))return InteractionResult.PASS;
            return ShopPowers.use(p,this,ctx.getHand(),ctx);
        }
        @Override public void hurtEnemy(ItemStack stack,net.minecraft.world.entity.LivingEntity target,net.minecraft.world.entity.LivingEntity attacker){
            super.hurtEnemy(stack,target,attacker);
            if(attacker instanceof ServerPlayer p)ShopPowers.hit(p,target,this,stack);
        }
    }

    private static void register(String id,String label,Ability ability,int seconds,String hint){
        var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine","artifact_"+id));
        var item=new ArtifactItem(id,label,ability,seconds,hint);
        Registry.register(BuiltInRegistries.ITEM,key,item);ITEMS.put(id,item);
    }
    public static void registerItems(){
        register("batin_remen_sudnogo_dnya","Батин ремень Судного дня",Ability.BELT,16,"Удар отбрасывает и замедляет врага");
        register("nu_ty_i_nakopal_blyat_pickaxe","Ну ты и накопал, блять",Ability.PROSPECT,35,"Ускоряет добычу после руды");
        register("kosa_nalogovoy_inspekcii","Коса налоговой инспекции",Ability.SCYTHE,20,"Высасывает здоровье в ближнем бою");
        register("kaska_prorab_huev","Каска прораба",Ability.HELM,18,"Ночное зрение под землёй");
        register("mne_pohuy_ya_v_tanke_vest","Я в танке",Ability.TANK,28,"Защитная стойка при получении урона");
        register("pohuy_na_debaffy_amulet","Амулет против дебаффов",Ability.CLEANSE,38,"Снимает отравление, слабость и замедление");
        register("vremya_platit_nalogi_clock","Время платить налоги",Ability.TIME,55,"Замедляет монстров вокруг на 4 секунды");
        register("gde_moy_lut_blyat_compass","Где мой лут?",Ability.COMPASS,10,"Показывает путь к ближайшему дропу");
        register("zhilorez_pickaxe","Жилорез",Ability.VEIN,5,"Разрабатывает до 12 блоков жилы");
        register("donation_night_cloak","Плащ ночи",Ability.CLOAK,20,"Скрывает и ускоряет на короткое время");
        register("berserker_heart","Сердце берсерка",Ability.BERSERK,15,"Сила и лечение при низком здоровье");
        register("night_cloak","Плащ ночи",Ability.CLOAK,20,"Скрывает и ускоряет на короткое время");
        register("angel_seal","Печать ангела",Ability.ANGEL,25,"Прыжок и плавное падение");
        register("miner_pickaxe","Кирка старателя",Ability.MINER,15,"Спешка и ночное зрение");
        register("lost_compass","Компас потерянного",Ability.COMPASS,10,"Показывает путь к ближайшему дропу");
        register("zmei_gorynych","Змей Горыныч",Ability.DRAGON,12,"Огненный удар ослабляет противника");
        register("repair_kit","Ремкомплект",Ability.REPAIR,1,"Чинит обычный предмет в другой руке");
        register("return_stone","Камень возвращения",Ability.HOME,300,"Возвращает к точке возрождения");
        register("gravedigger_contract","Контракт могильщика",Ability.GRAVE,10,"Расходуется при возврате к месту гибели");
        register("signal_bell","Сигнальный колокол",Ability.BELL,15,"Сканирует монстров. Shift по сундуку для дозора");
        register("angel_wings","Крылья ангела",Ability.WINGS,300,"Полёт на 15 секунд с мягкой посадкой");
        register("infinite_torch","Бесконечный факел",Ability.TORCH,1,"Установка на твёрдой поверхности");
        register("combat_crossbow","Лук телепортации",Ability.BLINK,200,"Стрела переноса к безопасной точке");
        register("cobblestone_trail_bow","Лук блоков",Ability.BRIDGE,15,"Мост из булыжника в инвентаре");
        register("explosive_crossbow","Взрывной арбалет",Ability.BLAST,30,"Взрыв по монстрам без разрушения карты");
        register("narcotic_recipe_feta","Обрывок из книги рецептов • feta",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_kola","Обрывок из книги рецептов • kola",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_girion","Обрывок из книги рецептов • girion",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_sbp","Обрывок из книги рецептов • sbp",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_sos","Обрывок из книги рецептов • sos",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_drun","Обрывок из книги рецептов • drun",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_chups","Обрывок из книги рецептов • chups",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("narcotic_recipe_borshevik","Обрывок из книги рецептов • borshevik",Ability.NOTE,2,"Одна подсказка к старой формуле");
        register("smena_bez_perekura_pickaxe","Кирка «Смена без перекура»",Ability.SHIFT,420,"Спешка II на 3 минуты");
        register("lesnoy_bespredel_axe","Топор «Лесной беспредел»",Ability.FOREST,45,"Рубит до 8 связанных брёвен с листвой");
        register("kopatel_transhey_shovel","Лопата «Копатель траншей»",Ability.DIG,0,"Редкая находка в песке и гравии");
        register("fermer_bez_sna_hoe","Мотыга «Фермер без сна»",Ability.FARM,20,"Сбор спелых культур на грядке 5×5");
        register("dezhurniy_argument_sword","Меч «Дежурный аргумент»",Ability.DUTY,30,"Удар замедляет и ослабляет цель");
        register("vechniy_razgon_firework","Фейерверк «Вечный разгон II»",Ability.BOOST,3,"Разгон в полёте на элитрах");
        register("eternal_totem","Тотем бессмертия — бесконечный",Ability.TOTEM,120,"В основной руке спасает от смерти");
        register("treasurer_chestplate","Нагрудник Казначея",Ability.TREASURY,28,"Щит при получении урона");
        register("copimine_miner_pickaxe","Кирка CopiMine Miner",Ability.WIDE,0,"Проход 3×3 в камне. Shift для одного блока");
        register("craftsman_hammer","Молот Ветра",Ability.HAMMER,300,"Ударная волна подбрасывает монстров");
    }
    @Override public void onInitializeServer(){
        ShopPowers.init();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server->{
            for(var item:ITEMS.values()){
                var stack=new ItemStack(item);
                if(stack.isEmpty()||stack.getMaxStackSize()!=1||stack.getHoverName().getString().isBlank())
                    throw new IllegalStateException("Invalid shop item "+item.id);
            }
            System.out.println("COPIMINE_ARTIFACTS_READY count="+ITEMS.size());
        });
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
    private static String displayName(String id){return ITEMS.get(id).label;}
}
