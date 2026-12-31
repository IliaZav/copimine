package me.copimine.fabric.narcotics;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.*;
import java.util.function.Consumer;
import me.copimine.fabric.Panel;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * CopiMine R129 Upgraded Alchemy Elixir Effects Module:
 * - Preserves all 12 registered elixir items, admin commands, and Laboratory bridge.
 * - Gives EVERY SINGLE ONE of the 12 elixirs BOTH:
 *     1) A genuinely useful, purity-scaled tactical gameplay buff (mining, building reach, PvP tank,
 *        underwater/mobility, Nether mastery, villager trade/luck, poison cleanse, astral radar, phase blink), AND
 *     2) A wild, memorable, distinct trip (GLSL post-shader, VoiceChat DSP, scale/tint deformation,
 *        playful hallucinations, custom audio/particle bursts, and physics quirks).
 * - Cleans up ALL owned potion effects and transient attribute modifiers reliably on expiry, death,
 *   disconnect, admin clear, or server stop without wiping unrelated beacon/potion buffs.
 */
public final class NarcoticsModule implements DedicatedServerModInitializer {
    private static NarcoticsModule INSTANCE;
    private Laboratory laboratory;
    static final Map<UUID, Trip> trips = new HashMap<>();
    public static final Map<String, DrugItem> ITEMS = new LinkedHashMap<>();

    // Fixed transient attribute modifier IDs (always removed on trip end / clear / disconnect / stop)
    private static final Identifier ATTR_REACH = Identifier.fromNamespaceAndPath("copimine", "trip_reach");
    private static final Identifier ATTR_KB = Identifier.fromNamespaceAndPath("copimine", "trip_kb_resist");
    private static final Identifier ATTR_STEP = Identifier.fromNamespaceAndPath("copimine", "trip_step");
    private static final Identifier ATTR_SAFE_FALL = Identifier.fromNamespaceAndPath("copimine", "trip_safe_fall");
    private static final Identifier ATTR_WATER_MOVE = Identifier.fromNamespaceAndPath("copimine", "trip_water_move");
    private static final Identifier ATTR_MINE_SUB = Identifier.fromNamespaceAndPath("copimine", "trip_sub_mine");
    private static final Identifier ATTR_ATK_SPD = Identifier.fromNamespaceAndPath("copimine", "trip_atk_speed");

    public enum Narcotic {
        BORSHEVIK,
        CHUPS,
        DRUN,
        FETA,
        GIRION,
        KOLA,
        SBP,
        SOS,
        ZHUZEVO,
        ASHVEIL,
        SOULFIRE,
        VOIDTEAR
    }

    record OwnedBuff(MobEffectInstance instance, int initialDuration, int initialAmplifier, int appliedAt) {}

    record Trip(
        int start, int length, int[] phases, Narcotic type, int grade, int strain,
        ServerLevel level, int entityId, Set<UUID> viewers, List<OwnedBuff> owned
    ) {
        Trip(ServerPlayer p, int length, int[] phases, Narcotic type) {
            this(p, length, phases, type, 50, 0);
        }
        Trip(ServerPlayer p, int length, int[] phases, Narcotic type, int grade, int strain) {
            this(p.level().getServer().getTickCount(), length, phases, type, grade, strain,
                p.level(), p.getId(), new HashSet<>(), new ArrayList<>(6));
        }
    }

    public static final class DrugItem extends Item {
        private final String id;
        private final Narcotic type;

        public DrugItem(String id, Narcotic type, Properties props) {
            super(props.stacksTo(16)
                .rarity(type == Narcotic.ASHVEIL || type == Narcotic.SOULFIRE || type == Narcotic.VOIDTEAR ? Rarity.RARE : Rarity.UNCOMMON)
                .setId(ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("copimine", "narcotic_" + id))));
            this.id = id;
            this.type = type;
        }

        @Override
        public Component getName(ItemStack stack) {
            return Component.literal(nameOf(id));
        }

        public String id() { return id; }

        public Narcotic type() { return type; }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, TooltipDisplay disp, Consumer<Component> out, TooltipFlag flag) {
            out.accept(Component.literal("Польза: " + perkSummary(type)).withStyle(ChatFormatting.AQUA));
            out.accept(Component.literal("Трип: " + tripSummary(type)).withStyle(ChatFormatting.LIGHT_PURPLE));
            out.accept(Component.literal("Базовая длительность: " + (durationFor(type) / 20) + " с · чистота усиливает эффект.").withStyle(ChatFormatting.GRAY));
            out.accept(Component.literal(type == Narcotic.SBP ? "Визуал и звук только для выпившего" : "Эффекты и голос слышны игрокам рядом").withStyle(ChatFormatting.DARK_GRAY));
        }

        static byte form(ItemStack stack, String id) {
            var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (data != null) {
                String previous = data.copyTag().getStringOr("cm_brew_form", "");
                if (previous.equals("настойка")) return 1;
                if (previous.equals("порошок") || previous.equals("смесь")) return 2;
                if (previous.equals("таблетка")) return 4;
            }
            return me.copimine.fabric.brew.BrewGraph.finalForm(id);
        }

        @Override
        public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
            return switch (form(stack, id)) {
                case 4 -> net.minecraft.world.item.ItemUseAnimation.EAT;
                case 2 -> net.minecraft.world.item.ItemUseAnimation.BRUSH;
                default -> net.minecraft.world.item.ItemUseAnimation.DRINK;
            };
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity who) {
            return switch (form(stack, id)) { case 4 -> 26; case 2 -> 22; default -> 32; };
        }

        private boolean eligible(ServerPlayer p, ItemStack stack) {
            return p.isAlive() && !p.isSpectator() && AuthModule.isAuthenticated(p)
                && !p.getCooldowns().isOnCooldown(stack) && !ElixirTolerance.locked(p);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            var trace = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (trace != null && trace.copyTag().getBooleanOr("cm_brew_intermediate", false)) return InteractionResult.FAIL;
            if (player.isSpectator() || player.getCooldowns().isOnCooldown(stack) || (player instanceof ServerPlayer p && !eligible(p, stack))) {
                return InteractionResult.FAIL;
            }
            player.startUsingItem(hand);
            return InteractionResult.CONSUME;
        }

        @Override
        public void onUseTick(Level level, LivingEntity who, ItemStack stack, int remaining) {
            if (!(level instanceof ServerLevel w) || !(who instanceof ServerPlayer p) || form(stack, id) != 2 || (remaining != 13 && remaining != 7)) return;
            var gaze = p.getLookAngle();
            double side = (p.getUsedItemHand() == InteractionHand.MAIN_HAND) == (p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? 1 : -1;
            var at = p.getEyePosition().add(gaze.scale(.58)).add(-gaze.z * .23 * side, -.26, gaze.x * .23 * side);
            w.sendParticles(new net.minecraft.core.particles.DustParticleOptions(me.copimine.fabric.brew.BrewPalette.tint(id), .58f),
                at.x, at.y, at.z, remaining == 13 ? 3 : 5, .052, .04, .052, .007);
            if (remaining == 13) w.playSound(null, p.blockPosition(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, .34f, 1.35f);
        }

        @Override
        public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
            if (!(who instanceof ServerPlayer sp) || !eligible(sp, stack) || sp.getUseItem() != stack || sp.getUseItemRemainingTicks() > 1) return stack;
            byte usedForm = form(stack, id);
            int quality = ElixirQuality.read(stack, id);
            int strain = ElixirTolerance.dose(sp, id, usedForm == 2, me.copimine.fabric.brew.BrewPalette.tint(id));
            startTripInternal(sp, type, quality, strain, 0);
            sp.getCooldowns().addCooldown(stack, 48);
            return settle(sp, stack, usedForm);
        }

        private ItemStack settle(ServerPlayer p, ItemStack stack, byte form) {
            if (p.getAbilities().instabuild) return stack;
            stack.shrink(1);
            if (form == 1) {
                var bottle = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
                if (stack.isEmpty()) return bottle;
                if (!p.getInventory().add(bottle)) {
                    var drop = new ItemEntity(p.level(), p.getX(), p.getY() + .25, p.getZ(), bottle);
                    drop.setTarget(p.getUUID());
                    p.level().addFreshEntity(drop);
                }
            }
            return stack;
        }
    }

    static Laboratory laboratory() {
        return INSTANCE == null ? null : INSTANCE.laboratory;
    }

    /** Authoritative active trip type for GrimCompatBridge & FlightExemptionTracker (zero false positives). */
    public static Narcotic activeType(UUID id) {
        if (id == null) return null;
        Trip t = trips.get(id);
        return t == null ? null : t.type();
    }

    public static String hint(String id) {
        return Laboratory.hint(id);
    }

    public static String nameOf(String id) {
        if (id == null) return "Жужево";
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "feta" -> "Фета";
            case "kola" -> "Кола";
            case "girion" -> "Гирион";
            case "sos" -> "СОС";
            case "sbp" -> "СБП";
            case "drun" -> "Друн";
            case "chups" -> "Чупс";
            case "borshevik" -> "Борщевик";
            case "ashveil" -> "Пепельная вуаль";
            case "soulfire" -> "Огонь душ";
            case "voidtear" -> "Слеза пустоты";
            default -> "Жужево";
        };
    }

    public static String perkSummary(Narcotic type) {
        return switch (type) {
            case FETA -> "Скорость III, Спешка II–III, Прыгучесть II, щит +2❤, шаг +0.5 блока";
            case KOLA -> "Скорость II, Грация дельфина, Спешка I, +3 сытости, быстрое плавание и копка под водой";
            case GIRION -> "Дальность стройки +2 блока, Прыгучесть IV, Плавное падение, Сопротивление I";
            case SBP -> "Спешка II, Регенерация I, Удача II, Герой деревни I (при чистоте ≥80%)";
            case SOS -> "Сила II, Сопротивление II, Поглощение II (+4❤), стойкость к отбрасыванию +45%";
            case DRUN -> "Скорость II, Поглощение I, скорость атаки +25%, зеркальные рывки невидимости";
            case CHUPS -> "Скорость II, Ночное зрение, Удача I, 8-бит радар ближайших враждебных мобов";
            case BORSHEVIK -> "Снимает Яд/Иссушение, Регенерация II, Насыщение, Ночное зрение, притяжение опыта";
            case ASHVEIL -> "Огнестойкость (+15с), Сила I, Сопротивление I, Ночное зрение, огненная защита";
            case SOULFIRE -> "Подводное дыхание, Спешка II, Плавное падение, Ночное зрение, астральный пинг";
            case VOIDTEAR -> "Скорость II, Сопротивление I, Плавное падение, фазовый рывок (Shift+Прыжок) и спас-блинк";
            case ZHUZEVO -> "Алхимическая рулетка: шанс джекпота (Сила II + Поглощение II + Спешка II)!";
        };
    }

    public static String tripSummary(Narcotic type) {
        return switch (type) {
            case FETA -> "Неоновый туннель · голос-гелий · пружинистые подскоки";
            case KOLA -> "Шипучий шейдер · пузырьковый голос · весёлая икота";
            case GIRION -> "Желейная гравитация · подводный голос · резиновый рост";
            case SBP -> "Тёплая эйфория · киношные цвета и бархатный тембр голосов вокруг";
            case SOS -> "Титановый гигант ×1.92 · громовой бас · тяжёлые шаги голема";
            case DRUN -> "Кривое зазеркалье · инверсия клавиш · голос-качели · голоса-галлюцинации";
            case CHUPS -> "8-бит калейдоскоп · голос робота · мини-гремлин ×0.48 · чиптюн";
            case BORSHEVIK -> "Лесной морок · эхо собора · двоение зрения · вихрь лепестков";
            case ASHVEIL -> "Тепловизор Незера · голос пепельного демона · огненный вихрь";
            case SOULFIRE -> "Астральный рентген · призрачный хор · мягкое парение";
            case VOIDTEAR -> "Перевёрнутые осколки Бездны · речь задом наперёд · портальные вспышки";
            case ZHUZEVO -> "Свернувшаяся бурда · лягушачий голос · смена всех шейдеров подряд";
        };
    }

    static int durationFor(Narcotic type) {
        return switch (type) {
            case ASHVEIL, SOULFIRE -> 1100;           // 55s
            case SBP, BORSHEVIK -> 1000;              // 50s
            case KOLA, GIRION, SOS, CHUPS -> 900;     // 45s
            case VOIDTEAR -> 840;                     // 42s
            case FETA -> 800;                         // 40s
            case DRUN -> 760;                         // 38s
            case ZHUZEVO -> 560;                      // 28s base (3–5 roulette phases)
        };
    }

    static String tripMode(Narcotic type) {
        return type.name();
    }

    /** Unified trip starter used by both item consumption and admin live application. */
    static Trip startTripInternal(ServerPlayer sp, Narcotic type, int quality, int strain, int overrideDurationTicks) {
        int clampedQ = Math.clamp(quality, 1, 100);
        Trip old = trips.remove(sp.getUUID());
        if (old != null) {
            clearTrip(sp.level().getServer(), sp.getUUID(), old);
            Panel.show(sp, "trip", "RESET");
        }
        if (type == Narcotic.ZHUZEVO) {
            int count = overrideDurationTicks > 0
                ? Math.clamp(Math.round(overrideDurationTicks / 100f), 2, 12)
                : (4 + sp.getRandom().nextInt(3));
            int[] phases = new int[count];
            for (int i = 0; i < count; i++) {
                int next = sp.getRandom().nextInt(7); // 0..6 (6 = JACKPOT!)
                if (i == 0 && next == 5) next = 0;
                if (i > 0 && phases[i - 1] == next) next = (next + 1) % 7;
                phases[i] = next;
            }
            Trip trip = new Trip(sp, count * 100, phases, type, clampedQ, strain);
            trips.put(sp.getUUID(), trip);
            surge(sp, phases[0]);
            sp.sendSystemMessage(Component.literal("🐸 ЖУЖЕВО! Безумная алхимическая рулетка — держись за шляпу!"), true);
            return trip;
        }
        int baseDur = overrideDurationTicks > 0 ? Math.clamp(overrideDurationTicks, 100, 6000) : durationFor(type);
        float mult = overrideDurationTicks > 0 ? 1.0f : (ElixirQuality.life(clampedQ) * (strain >= 3 ? .55f : strain >= 2 ? .78f : 1f));
        int length = Math.max(100, Math.round(baseDur * mult));
        Trip trip = new Trip(sp, length, null, type, clampedQ, strain);
        trips.put(sp.getUUID(), trip);
        applyInitialEffects(sp, trip, type, length);
        sendTripVisual(sp, tripMode(type), length, true);
        return trip;
    }

    private static void setAttr(ServerPlayer sp, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, Identifier id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = sp.getAttribute(attr);
        if (inst != null) {
            inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
        }
    }

    private static void clearTripAttributes(ServerPlayer sp) {
        if (sp == null) return;
        removeAttr(sp, Attributes.BLOCK_INTERACTION_RANGE, ATTR_REACH);
        removeAttr(sp, Attributes.KNOCKBACK_RESISTANCE, ATTR_KB);
        removeAttr(sp, Attributes.STEP_HEIGHT, ATTR_STEP);
        removeAttr(sp, Attributes.SAFE_FALL_DISTANCE, ATTR_SAFE_FALL);
        removeAttr(sp, Attributes.WATER_MOVEMENT_EFFICIENCY, ATTR_WATER_MOVE);
        removeAttr(sp, Attributes.SUBMERGED_MINING_SPEED, ATTR_MINE_SUB);
        removeAttr(sp, Attributes.ATTACK_SPEED, ATTR_ATK_SPD);
    }

    private static void removeAttr(ServerPlayer sp, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, Identifier id) {
        AttributeInstance inst = sp.getAttribute(attr);
        if (inst != null && inst.hasModifier(id)) inst.removeModifier(id);
    }

    private static void applyInitialEffects(ServerPlayer sp, Trip trip, Narcotic type, int duration) {
        ServerLevel sl = sp.level();
        int q = trip == null ? 50 : trip.grade();
        boolean highPure = q >= 75;
        boolean masterPure = q >= 85;
        switch (type) {
            case FETA -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, duration, 2, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.HASTE, duration, highPure ? 2 : 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.ABSORPTION, duration, 0, false, false));
                setAttr(sp, Attributes.STEP_HEIGHT, ATTR_STEP, 0.5, AttributeModifier.Operation.ADD_VALUE);
                setAttr(sp, Attributes.SAFE_FALL_DISTANCE, ATTR_SAFE_FALL, 3.0, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.RABBIT_JUMP, SoundSource.PLAYERS, 1.0f, 1.85f);
                sp.sendSystemMessage(Component.literal("⚡ ФЕТА! Гиперразгон + Спешка " + (highPure ? "III" : "II") + " + шаг без барьеров! Голос — гелий!"), true);
            }
            case KOLA -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.DOLPHINS_GRACE, duration, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.HASTE, duration, highPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 0, false, true));
                sp.getFoodData().eat(highPure ? 6 : 4, 0.6f);
                setAttr(sp, Attributes.WATER_MOVEMENT_EFFICIENCY, ATTR_WATER_MOVE, 0.45, AttributeModifier.Operation.ADD_VALUE);
                setAttr(sp, Attributes.SUBMERGED_MINING_SPEED, ATTR_MINE_SUB, 0.65, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.9f, 1.45f);
                sp.sendSystemMessage(Component.literal("🫧 КОЛА! Шипучка зарядила энергией, сытостью и скоростью в воде!"), true);
            }
            case GIRION -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 60, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 3, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.RESISTANCE, duration, 0, false, true));
                setAttr(sp, Attributes.BLOCK_INTERACTION_RANGE, ATTR_REACH, highPure ? 2.5 : 2.0, AttributeModifier.Operation.ADD_VALUE);
                setAttr(sp, Attributes.SAFE_FALL_DISTANCE, ATTR_SAFE_FALL, 8.0, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 1.0f, 0.72f);
                sp.sendSystemMessage(Component.literal("🟢 ГИРИОН! Желейная гравитация и строительная дальность +" + (highPure ? "2.5" : "2.0") + " бл.!"), true);
            }
            case SBP -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.REGENERATION, Math.min(duration, 240), 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.HASTE, duration, highPure ? 1 : 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.LUCK, duration, highPure ? 1 : 0, false, false));
                if (q >= 80) {
                    grantRaw(sp, trip, new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, duration, 0, false, false));
                }
                sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.40f, 1.08f);
                sp.sendSystemMessage(Component.literal("✨ СБП! Чистая эйфория: Спешка, Удача" + (q >= 80 ? " и Герой деревни" : "") + "."), true);
            }
            case SOS -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.STRENGTH, duration, highPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.RESISTANCE, duration, masterPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.ABSORPTION, duration, highPure ? 1 : 0, false, true));
                setAttr(sp, Attributes.KNOCKBACK_RESISTANCE, ATTR_KB, highPure ? 0.55 : 0.40, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 1.0f, 0.55f);
                sp.sendSystemMessage(Component.literal("🗿 СОС! Режим титана: Сила, броня, +щит и стойкость к отбрасыванию!"), true);
            }
            case DRUN -> {
                Panel.show(sp, "trip", "INVERT");
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NAUSEA, 120, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.ABSORPTION, duration, 0, false, true));
                setAttr(sp, Attributes.ATTACK_SPEED, ATTR_ATK_SPD, 0.25, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 0.65f);
                sp.sendSystemMessage(Component.literal("🌀 ДРУН! Зазеркалье! Клавиши инвертированы, но удары и рывки молниеносны!"), true);
            }
            case CHUPS -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NIGHT_VISION, duration + 100, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.LUCK, duration, highPure ? 1 : 0, false, false));
                setAttr(sp, Attributes.STEP_HEIGHT, ATTR_STEP, 0.5, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 1.0f, 1.5f);
                sp.sendSystemMessage(Component.literal("🕹 ЧУПС! 8-бит мини-гремлин: радар врагов, Ночное зрение и голос робота!"), true);
            }
            case BORSHEVIK -> {
                sp.removeEffect(MobEffects.POISON);
                sp.removeEffect(MobEffects.WITHER);
                sp.removeEffect(MobEffects.HUNGER);
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NIGHT_VISION, duration + 80, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.REGENERATION, Math.min(duration, 240), highPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SATURATION, 40, 0, false, false));
                sl.playSound(null, sp.blockPosition(), SoundEvents.BEE_LOOP, SoundSource.PLAYERS, 0.8f, 0.9f);
                sp.sendSystemMessage(Component.literal("🌿 БОРЩЕВИК! Яды сняты, раны затягиваются, лесной магнит тянет опыт и эхо собора звенит!"), true);
            }
            case ASHVEIL -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration + 300, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.STRENGTH, duration, highPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.RESISTANCE, duration, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NIGHT_VISION, duration + 80, 0, false, false));
                sp.clearFire();
                sl.playSound(null, sp.blockPosition(), SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 0.9f, 0.72f);
                sp.sendSystemMessage(Component.literal("🔥 ПЕПЕЛЬНАЯ ВУАЛЬ! Тепловизор Незера, полный иммунитет к огню и боевая мощь!"), true);
            }
            case SOULFIRE -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NIGHT_VISION, duration + 100, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.WATER_BREATHING, duration, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.HASTE, duration, highPure ? 1 : 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 60, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0f, 0.85f);
                sp.sendSystemMessage(Component.literal("👻 ОГОНЬ ДУШ! Астральный рентген, дыхание в воде, парение и хор призраков!"), true);
            }
            case VOIDTEAR -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 80, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.RESISTANCE, duration, 0, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NIGHT_VISION, duration + 80, 0, false, false));
                setAttr(sp, Attributes.SAFE_FALL_DISTANCE, ATTR_SAFE_FALL, 12.0, AttributeModifier.Operation.ADD_VALUE);
                sl.playSound(null, sp.blockPosition(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.85f, 1.35f);
                sp.sendSystemMessage(Component.literal("🔮 СЛЕЗА ПУСТОТЫ! Присядь и прыгни для фазового рывка! Речь идёт задом наперёд!"), true);
            }
            case ZHUZEVO -> {}
        }
    }

    /** Playful, distinct periodic world/audio hallucinations & tactical perks for each elixir! */
    private static void tickElixirQuirk(ServerPlayer sp, Trip trip, Narcotic type, int age) {
        ServerLevel sl = sp.level();
        var rng = sp.getRandom();
        switch (type) {
            case FETA -> {
                if (age % 65 == 25 && sp.onGround() && !sp.isShiftKeyDown()) {
                    sp.push(0.0, 0.42, 0.0);
                    sp.syncVelocity = true;
                    sl.playSound(null, sp.blockPosition(), SoundEvents.RABBIT_JUMP, SoundSource.PLAYERS, 0.75f, 1.65f);
                }
            }
            case KOLA -> {
                if (age % 72 == 30) {
                    if (sp.onGround() && !sp.isShiftKeyDown()) {
                        sp.push(0.0, 0.30, 0.0);
                        sp.syncVelocity = true;
                    }
                    sl.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.65f, 1.25f + rng.nextFloat() * 0.4f);
                    sl.sendParticles(ParticleTypes.BUBBLE_POP, sp.getX(), sp.getY() + 1.5, sp.getZ(), 12, 0.38, 0.3, 0.38, 0.06);
                }
            }
            case GIRION -> {
                if (age % 85 == 20 && !sp.isShiftKeyDown()) {
                    grantRaw(sp, trip, new MobEffectInstance(MobEffects.LEVITATION, 14, 0, false, false));
                    sl.playSound(null, sp.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.7f, 0.85f + rng.nextFloat() * 0.3f);
                }
            }
            case SBP -> {
                if (age % 60 == 30) {
                    sl.sendParticles(sp, ParticleTypes.WAX_ON, false, false, sp.getX(), sp.getY() + 1.1, sp.getZ(), 4, 0.45, 0.35, 0.45, 0.01);
                }
            }
            case SOS -> {
                if (age % 36 == 10 && sp.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
                    sl.playSound(null, sp.blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.PLAYERS, 0.85f, 0.55f);
                    sl.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.1, sp.getZ(), 5, 0.42, 0.05, 0.42, 0.02);
                }
            }
            case DRUN -> {
                if (age % 120 == 110) {
                    Panel.show(sp, "trip", "MIRROR");
                    // Brief trickster mirror-phase stealth pulse
                    grantRaw(sp, trip, new MobEffectInstance(MobEffects.INVISIBILITY, 30, 0, false, false));
                    sl.sendParticles(ParticleTypes.PORTAL, sp.getX(), sp.getY() + 1.0, sp.getZ(), 14, 0.4, 0.6, 0.4, 0.08);
                }
                if (age % 56 == 28) {
                    SoundEvent[] funny = {SoundEvents.CHICKEN_EGG, SoundEvents.VILLAGER_AMBIENT, SoundEvents.FROG_AMBIENT, SoundEvents.GOAT_AMBIENT};
                    sl.playSound(null, sp.blockPosition(), funny[rng.nextInt(funny.length)], SoundSource.AMBIENT, 0.65f, 0.6f + rng.nextFloat() * 1.1f);
                }
            }
            case CHUPS -> {
                if (age % 38 == 16) {
                    float pitch = (float) Math.pow(2.0, (rng.nextInt(13) - 6) / 12.0);
                    sl.playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.65f, pitch);
                    sl.sendParticles(ParticleTypes.NOTE, sp.getX(), sp.getY() + 1.4, sp.getZ(), 4, 0.45, 0.35, 0.45, 0.5);
                }
                // 8-bit Tactical Hostile Radar: mark nearby hostile mobs with brief particle beacons visible to the player!
                if (age % 80 == 20) {
                    AABB box = sp.getBoundingBox().inflate(18.0);
                    int pings = 0;
                    for (LivingEntity mob : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e != sp && e instanceof Enemy && e.isAlive())) {
                        sl.sendParticles(sp, ParticleTypes.GLOW, true, false, mob.getX(), mob.getY() + mob.getBbHeight() + 0.35, mob.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
                        if (++pings >= 8) break;
                    }
                }
            }
            case BORSHEVIK -> {
                if (age % 68 == 34) {
                    SoundEvent s = rng.nextBoolean() ? SoundEvents.PANDA_SNEEZE : SoundEvents.BEE_POLLINATE;
                    sl.playSound(null, sp.blockPosition(), s, SoundSource.PLAYERS, 0.65f, 0.9f + rng.nextFloat() * 0.3f);
                    sl.sendParticles(ParticleTypes.CHERRY_LEAVES, sp.getX(), sp.getY() + 1.5, sp.getZ(), 9, 0.65, 0.4, 0.65, 0.02);
                }
                // Forest magnet: gently pull nearby XP orbs & dropped items within 6 blocks toward player!
                if (age % 12 == 0) {
                    AABB box = sp.getBoundingBox().inflate(6.0);
                    Vec3 dst = sp.position().add(0, 0.7, 0);
                    for (ExperienceOrb orb : sl.getEntitiesOfClass(ExperienceOrb.class, box, ExperienceOrb::isAlive)) {
                        Vec3 dir = dst.subtract(orb.position());
                        if (dir.lengthSqr() > 0.25) orb.setDeltaMovement(orb.getDeltaMovement().add(dir.normalize().scale(0.18)));
                    }
                    for (ItemEntity item : sl.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && !e.hasPickUpDelay())) {
                        Vec3 dir = dst.subtract(item.position());
                        if (dir.lengthSqr() > 0.5) item.setDeltaMovement(item.getDeltaMovement().add(dir.normalize().scale(0.11)));
                    }
                }
            }
            case ASHVEIL -> {
                if (sp.isOnFire()) sp.clearFire();
                if (age % 48 == 24) {
                    sl.playSound(null, sp.blockPosition(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.7f, 0.8f);
                    sl.sendParticles(ParticleTypes.FLAME, sp.getX(), sp.getY() + 0.9, sp.getZ(), 8, 0.5, 0.45, 0.5, 0.03);
                    // Singe hostile mobs crowding right next to player (<2.8 blocks)
                    for (LivingEntity mob : sl.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(2.6), e -> e != sp && e instanceof Enemy && e.isAlive())) {
                        mob.igniteForSeconds(3.0f);
                    }
                }
            }
            case SOULFIRE -> {
                if (age % 90 == 25 && !sp.isShiftKeyDown()) {
                    grantRaw(sp, trip, new MobEffectInstance(MobEffects.LEVITATION, 16, 0, false, false));
                    sl.playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.75f, 1.1f + rng.nextFloat() * 0.3f);
                }
                // Astral ping: reveal nearby living creatures with soul particles visible only to consumer!
                if (age % 70 == 15) {
                    int pings = 0;
                    for (LivingEntity mob : sl.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(15.0), e -> e != sp && e.isAlive())) {
                        sl.sendParticles(sp, ParticleTypes.SOUL_FIRE_FLAME, true, false, mob.getX(), mob.getY() + 1.0, mob.getZ(), 5, 0.22, 0.35, 0.22, 0.01);
                        if (++pings >= 10) break;
                    }
                }
            }
            case VOIDTEAR -> {
                // Controlled tactical forward phase-blink when sneaking + jumping (cooldown 3s) OR comic micro-shift!
                if (!sp.isPassenger() && sp.isShiftKeyDown() && sp.getDeltaMovement().y > 0.25 && age % 15 == 0) {
                    Vec3 look = sp.getLookAngle();
                    Vec3 flat = new Vec3(look.x, 0, look.z);
                    if (flat.lengthSqr() > 0.01) {
                        flat = flat.normalize();
                        for (int dist = 3; dist >= 2; dist--) {
                            BlockPos dst = BlockPos.containing(sp.getX() + flat.x * dist, sp.getY(), sp.getZ() + flat.z * dist);
                            if (safeBlinkPos(sl, dst)) {
                                me.copimine.fabric.anticheat.ServerAntiCheat.onServerTeleport(sp);
                                me.copimine.fabric.anticheat.GrimCompatBridge.grantBlinkGrace(sp.getUUID(), sl.getServer().getTickCount() + 45);
                                sp.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                                sl.playSound(null, dst, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.35f);
                                sl.sendParticles(ParticleTypes.PORTAL, dst.getX() + 0.5, dst.getY() + 1.0, dst.getZ() + 0.5, 18, 0.4, 0.6, 0.4, 0.16);
                                break;
                            }
                        }
                    }
                } else if (age % 110 == 55 && !sp.isPassenger() && !sp.isShiftKeyDown()) {
                    for (int tries = 0; tries < 5; tries++) {
                        int dx = rng.nextInt(5) - 2, dz = rng.nextInt(5) - 2;
                        if (dx == 0 && dz == 0) continue;
                        BlockPos dst = sp.blockPosition().offset(dx, 0, dz);
                        if (safeBlinkPos(sl, dst)) {
                            me.copimine.fabric.anticheat.ServerAntiCheat.onServerTeleport(sp);
                            me.copimine.fabric.anticheat.GrimCompatBridge.grantBlinkGrace(sp.getUUID(), sl.getServer().getTickCount() + 45);
                            sp.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                            sl.playSound(null, dst, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.65f, 1.25f);
                            sl.sendParticles(ParticleTypes.PORTAL, dst.getX() + 0.5, dst.getY() + 1.0, dst.getZ() + 0.5, 12, 0.35, 0.5, 0.35, 0.12);
                            break;
                        }
                    }
                }
            }
            case ZHUZEVO -> {
                if (age % 52 == 26) {
                    sl.playSound(null, sp.blockPosition(), SoundEvents.FROG_AMBIENT, SoundSource.PLAYERS, 0.8f, 0.75f + rng.nextFloat() * 0.35f);
                }
            }
        }
    }

    private static boolean safeBlinkPos(ServerLevel sl, BlockPos dst) {
        return sl.hasChunkAt(dst)
            && sl.getBlockState(dst).isAir()
            && sl.getBlockState(dst.above()).isAir()
            && sl.getBlockState(dst.below()).isSolidRender()
            && sl.getFluidState(dst.below()).isEmpty();
    }

    private static void register(String id, Narcotic type) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("copimine", "narcotic_" + id));
        DrugItem item = new DrugItem(id, type, new Item.Properties());
        Registry.register(BuiltInRegistries.ITEM, key, item);
        ITEMS.put(id, item);
    }

    static void sendTripVisual(ServerPlayer sp, String mode, int ticks, boolean force) {
        Trip trip = trips.get(sp.getUUID());
        if (trip == null) return;
        Protocol.TripVisual pkt = new Protocol.TripVisual(trip.entityId, sp.getUUID(), mode, ticks);
        Set<UUID> seenNow = new HashSet<>();
        for (ServerPlayer other : sp.level().getServer().getPlayerList().getPlayers()) {
            if ((trip.type == Narcotic.SBP && !other.getUUID().equals(sp.getUUID()))
                || other.level() != trip.level || other.distanceToSqr(sp) > 9216.0 || !other.isAlive()
                || !AuthModule.isAuthenticated(other) || !ServerPlayNetworking.canSend(other, Protocol.TripVisual.ID)) {
                continue;
            }
            UUID uid = other.getUUID();
            if (force || !trip.viewers.contains(uid)) {
                ServerPlayNetworking.send(other, pkt);
                if (ServerPlayNetworking.canSend(other, ElixirQuality.Frame.ID)) {
                    ServerPlayNetworking.send(other, new ElixirQuality.Frame(trip.entityId, sp.getUUID(), mode, trip.grade));
                }
            }
            seenNow.add(uid);
        }
        Protocol.TripVisual clear = new Protocol.TripVisual(trip.entityId, sp.getUUID(), "NONE", 0);
        for (UUID oldViewer : trip.viewers) {
            if (!seenNow.contains(oldViewer)) {
                ServerPlayer op = sp.level().getServer().getPlayerList().getPlayer(oldViewer);
                if (op != null && ServerPlayNetworking.canSend(op, Protocol.TripVisual.ID)) {
                    ServerPlayNetworking.send(op, clear);
                }
            }
        }
        trip.viewers.retainAll(seenNow);
        trip.viewers.addAll(seenNow);
    }

    private static void grantRaw(ServerPlayer player, Trip trip, MobEffectInstance effect) {
        if (trip != null) {
            int q = trip.grade();
            int base = effect.getAmplifier();
            int amp = (q < 30 && base > 0) ? base - 1 : base;
            effect = new MobEffectInstance(effect.getEffect(), Math.max(1, effect.getDuration()), amp, effect.isAmbient(), effect.isVisible(), effect.showIcon());
        }
        if (trip != null && !player.hasEffect(effect.getEffect()) && player.addEffect(effect)) {
            MobEffectInstance applied = player.getEffect(effect.getEffect());
            if (applied != null) {
                trip.owned().add(new OwnedBuff(applied, effect.getDuration(), effect.getAmplifier(), player.level().getServer().getTickCount()));
            }
        }
    }

    static void clearOwned(ServerPlayer player, Trip trip, int age) {
        if (player == null) return;
        clearTripAttributes(player);
        for (OwnedBuff buff : trip.owned()) {
            MobEffectInstance now = player.getEffect(buff.instance().getEffect());
            if (now == buff.instance() && now.getAmplifier() == buff.initialAmplifier() && !now.isInfiniteDuration()
                && now.getDuration() <= Math.max(0, buff.initialDuration() - (player.level().getServer().getTickCount() - buff.appliedAt())) + 2) {
                player.removeEffect(now.getEffect());
            }
        }
        trip.owned().clear();
    }

    private static boolean euphoriaWasCleansed(ServerPlayer player, Trip trip, int age) {
        if (trip.type() != Narcotic.SBP || age < 2) return false;
        for (OwnedBuff buff : trip.owned()) {
            if (buff.instance().getEffect().equals(MobEffects.HASTE) && age + 2 < buff.initialDuration()
                && !player.hasEffect(MobEffects.HASTE)) return true;
        }
        return false;
    }

    static void clearTrip(MinecraftServer srv, UUID uid, Trip trip) {
        clearOwned(srv.getPlayerList().getPlayer(uid), trip, srv.getTickCount() - trip.start());
        Protocol.TripVisual clear = new Protocol.TripVisual(trip.entityId, uid, "NONE", 0);
        for (UUID v : trip.viewers) {
            ServerPlayer p = srv.getPlayerList().getPlayer(v);
            if (p != null && ServerPlayNetworking.canSend(p, Protocol.TripVisual.ID)) {
                ServerPlayNetworking.send(p, clear);
            }
        }
    }

    private static String surgeMode(int idx) {
        return switch (idx) {
            case 0 -> "ZHUZEVO";
            case 1 -> "SOS";
            case 2 -> "CHUPS";
            case 3 -> "BORSHEVIK";
            case 4 -> "SOULFIRE";
            case 6 -> "FETA";
            default -> "DRUN";
        };
    }

    private static void surge(ServerPlayer sp, int idx) {
        Trip trip = trips.get(sp.getUUID());
        sendTripVisual(sp, surgeMode(idx), 100, true);
        Panel.show(sp, "trip", idx == 2 ? "MIRROR" : "RESET");
        switch (idx) {
            case 0 -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NAUSEA, 90, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.JUMP_BOOST, 95, 2, false, false));
            }
            case 1 -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.STRENGTH, 95, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.RESISTANCE, 95, 0, false, false));
            }
            case 2 -> grantRaw(sp, trip, new MobEffectInstance(MobEffects.SPEED, 95, 2, false, false));
            case 3 -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.REGENERATION, 95, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.NAUSEA, 70, 0, false, false));
            }
            case 4 -> {
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.LEVITATION, 20, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.GLOWING, 90, 0, false, false));
            }
            case 6 -> {
                // JACKPOT phase!
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.STRENGTH, 120, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.ABSORPTION, 120, 1, false, true));
                grantRaw(sp, trip, new MobEffectInstance(MobEffects.HASTE, 120, 1, false, true));
                sp.sendSystemMessage(Component.literal("🎰 ДЖЕКПОТ ЖУЖЕВА! Сила II + Щит +4❤ + Спешка II!"), true);
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.35f);
                return;
            }
            default -> grantRaw(sp, trip, new MobEffectInstance(MobEffects.JUMP_BOOST, 90, 1, false, false));
        }
        SoundEvent snd = switch (idx % 3) {
            case 0 -> SoundEvents.FROG_AMBIENT;
            case 1 -> SoundEvents.PHANTOM_AMBIENT;
            default -> SoundEvents.PLAYER_BURP;
        };
        sp.level().playSound(null, sp.blockPosition(), snd, SoundSource.AMBIENT, 0.55f, 0.65f + sp.getRandom().nextFloat() * 0.6f);
    }

    private void tickTrips(MinecraftServer srv) {
        ElixirTolerance.tick(srv);
        for (var it = trips.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Trip trip = e.getValue();
            int age = srv.getTickCount() - trip.start;
            ServerPlayer sp = srv.getPlayerList().getPlayer(e.getKey());
            if (sp == null || !sp.isAlive() || sp.isSpectator() || sp.level() != trip.level
                || sp.getId() != trip.entityId || !AuthModule.isAuthenticated(sp) || age >= trip.length || euphoriaWasCleansed(sp, trip, age)) {
                clearTrip(srv, e.getKey(), trip);
                if (sp != null) Panel.show(sp, "trip", "RESET");
                it.remove();
                continue;
            }
            if (trip.phases != null && age > 0 && age % 100 == 0 && (age / 100) < trip.phases.length) {
                surge(sp, trip.phases[age / 100]);
            } else if (age > 0 && age % 10 == 0) {
                String mode = trip.phases == null ? tripMode(trip.type) : surgeMode(trip.phases[Math.min(trip.phases.length - 1, age / 100)]);
                int rem = trip.phases == null ? (trip.length - age) : (100 - (age % 100));
                sendTripVisual(sp, mode, rem, false);
            }
            tickElixirQuirk(sp, trip, trip.type, age);
            if (trip.type != Narcotic.SBP && age % 14 == 0) {
                sp.level().sendParticles(tripParticles(trip.type), sp.getX(), sp.getY() + 1.0, sp.getZ(), 5, 0.38, 0.48, 0.38, 0.03);
            }
        }
    }

    private static ParticleOptions tripParticles(Narcotic type) {
        return switch (type) {
            case FETA -> ParticleTypes.ELECTRIC_SPARK;
            case KOLA -> ParticleTypes.BUBBLE_POP;
            case GIRION -> ParticleTypes.ITEM_SLIME;
            case SBP -> ParticleTypes.WAX_ON;
            case SOS -> ParticleTypes.LAVA;
            case DRUN -> ParticleTypes.END_ROD;
            case CHUPS -> ParticleTypes.NOTE;
            case BORSHEVIK -> ParticleTypes.SPORE_BLOSSOM_AIR;
            case ASHVEIL -> ParticleTypes.ASH;
            case SOULFIRE -> ParticleTypes.SOUL_FIRE_FLAME;
            case VOIDTEAR -> ParticleTypes.PORTAL;
            case ZHUZEVO -> ParticleTypes.SNEEZE;
        };
    }

    public static void registerItems() {
        ElixirTolerance.initialize();
        for (Narcotic n : Narcotic.values()) {
            register(n.name().toLowerCase(Locale.ROOT), n);
        }
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestDrugs(com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        String typed = NarcoticsAdminApi.normalized(builder.getRemaining());
        java.util.stream.Stream.concat(NarcoticsAdminApi.drugNames().stream(), java.util.stream.Stream.of("все", "all"))
            .filter(s -> NarcoticsAdminApi.normalized(s).startsWith(typed))
            .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static int giveCommand(net.minecraft.commands.CommandSourceStack source, ServerPlayer target, String name, int count) {
        if (source.getEntity() instanceof ServerPlayer actor && !me.copimine.fabric.admin.AdminHubServer.isAdmin(source.getServer(), actor)) {
            source.sendFailure(Component.literal("Недостаточно прав администратора."));
            return 0;
        }
        if (source.getEntity() instanceof ServerPlayer actor && actor != target) {
            boolean supreme = me.copimine.fabric.anticheat.SupremeAdmins.isSupreme(actor);
            if ((me.copimine.fabric.anticheat.SupremeAdmins.isSupremeUuid(target.getUUID()) || source.getServer().getPlayerList().isOp(target.nameAndId())) && !supreme) {
                source.sendFailure(Component.literal("Цель защищена уровнем доступа."));
                return 0;
            }
        }
        int result = NarcoticsAdminApi.giveCatalog(target, name, count);
        if (result == -2) { source.sendFailure(Component.literal("Выдача временно недоступна: предмет не поддерживается реестром античита.")); return 0; }
        if (result < 0) { source.sendFailure(Component.literal("Неизвестное название. /cmnarcotics list")); return 0; }
        if (result == 0) { source.sendFailure(Component.literal("Недостаточно места; ничего не выдано.")); return 0; }
        source.sendSuccess(() -> Component.literal("Выдано предметов: " + result + " · " + target.getGameProfile().name()), true);
        return result;
    }

    @Override
    public void onInitializeServer() {
        INSTANCE = this;
        this.laboratory = new Laboratory();
        this.laboratory.register();
        ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
            UUID uid = handler.player.getUUID();
            ElixirTolerance.clear(handler.player);
            clearTripAttributes(handler.player);
            Trip removed = trips.remove(uid);
            if (removed != null) {
                clearOwned(handler.player, removed, srv.getTickCount() - removed.start());
                removed.viewers.remove(uid);
                clearTrip(srv, uid, removed);
            }
            for (Trip t : trips.values()) t.viewers.remove(uid);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(srv -> {
            trips.forEach((uid, trip) -> clearOwned(srv.getPlayerList().getPlayer(uid), trip, srv.getTickCount() - trip.start()));
            trips.clear();
            ElixirTolerance.shutdown(srv);
        });
        ServerTickEvents.END_SERVER_TICK.register(this::tickTrips);
        CommandRegistrationCallback.EVENT.register((disp, reg, sel) -> {
            var root = Commands.literal("cmnarcotics")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            root.then(Commands.literal("list").executes(ctx -> {
                ctx.getSource().sendSuccess(() -> Component.literal("Эликсиры: " + String.join(", ", NarcoticsAdminApi.drugNames())), false);
                return ITEMS.size();
            }));
            var names = Commands.argument("название", net.minecraft.commands.arguments.StringArgument.greedyString())
                .suggests(net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server, ctx, builder) -> suggestDrugs(builder)));
            root.then(Commands.literal("give")
                .then(Commands.argument("player", EntityArgument.player())
                    .then(names.executes(ctx -> giveCommand(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), net.minecraft.commands.arguments.StringArgument.getString(ctx, "название"), 4)))
                    .then(Commands.literal("count").then(Commands.argument("count", net.minecraft.commands.arguments.IntegerArgument.integer(1, 16))
                        .then(Commands.argument("название", net.minecraft.commands.arguments.StringArgument.greedyString())
                            .suggests(net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server, ctx, builder) -> suggestDrugs(builder)))
                            .executes(ctx -> giveCommand(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), net.minecraft.commands.arguments.StringArgument.getString(ctx, "название"), net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "count"))))))));
            disp.register(root);
        });
    }
}
