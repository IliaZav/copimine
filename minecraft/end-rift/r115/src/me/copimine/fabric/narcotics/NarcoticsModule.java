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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * R93 Overhauled Alchemy Elixir Effects Module:
 * - Preserves all 12 registered elixir items, admin commands, and Laboratory bridge.
 * - Gives EVERY SINGLE ONE of the 12 elixirs its own distinct shader, VoiceChat DSP mode,
 *   scale/color deformation, playful periodic world/audio hallucinations, and balanced gameplay quirk!
 */
public final class NarcoticsModule implements DedicatedServerModInitializer {
    private static NarcoticsModule INSTANCE;
    private Laboratory laboratory;
    private static final Map<UUID, Trip> trips = new HashMap<>();
    public static final Map<String, DrugItem> ITEMS = new LinkedHashMap<>();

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

    record Trip(int start, int length, int[] phases, Narcotic type, int grade, int strain, ServerLevel level, int entityId, Set<UUID> viewers, java.util.List<OwnedBuff> owned) {
        Trip(ServerPlayer p, int length, int[] phases, Narcotic type) {
            this(p,length,phases,type,50,0);}
        Trip(ServerPlayer p,int length,int[] phases,Narcotic type,int grade,int strain){this(p.level().getServer().getTickCount(), length, phases, type, grade,strain,p.level(), p.getId(), new HashSet<>(), new java.util.ArrayList<>(2));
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
            String desc = switch (type) {
                case FETA -> "Гиперразгон · голос гелий · прыжки + неоновый туннель · 18 с";
                case KOLA -> "Шипучка · голос с пузырьками · икота-подскоки · 18 с";
                case GIRION -> "Желейная гравитация · подводный голос · резиновый рост · 20 с";
                case SBP -> "Эйфория · регенерация I (6 с), спешка I (20 с) · насыщенные цвета и мягкий тембр голосов вокруг";
                case SOS -> "Титановый гигант · глубокий бас · рост ×2 · 20 с";
                case DRUN -> "Кривое зазеркалье · голос-качели · инверсия клавиш · 18 с";
                case CHUPS -> "8-бит калейдоскоп · голос робота · мини-гремлин · 20 с";
                case BORSHEVIK -> "Лесной морок · эхо собора · двоение зрения · 20 с";
                case ASHVEIL -> "Тепловизор Незера · голос пепельного духа · огнестойкость · 22 с";
                case SOULFIRE -> "Астральный рентген · хор призраков · парение · 22 с";
                case VOIDTEAR -> "Осколки перевёрнутого мира · речь задом наперёд · микро-блинки · 18 с";
                case ZHUZEVO -> "Свернувшаяся бурда · квакающий голос · случайная рулетка · 12–20 с";
            };
            out.accept(Component.literal(desc).withStyle(ChatFormatting.GRAY));
            out.accept(Component.literal("Чистота партии меняет силу и время действия; указано базовое время.").withStyle(ChatFormatting.DARK_GRAY));
            out.accept(Component.literal(type == Narcotic.SBP ? "Только для выпившего" : "Эффекты видны и слышны игрокам рядом").withStyle(ChatFormatting.DARK_GRAY));
        }

        static byte form(ItemStack stack,String id){
            var data=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if(data!=null){String previous=data.copyTag().getStringOr("cm_brew_form","");
                if(previous.equals("настойка"))return 1;if(previous.equals("порошок")||previous.equals("смесь"))return 2;if(previous.equals("таблетка"))return 4;}
            return me.copimine.fabric.brew.BrewGraph.finalForm(id);
        }
        @Override public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack){return switch(form(stack,id)){
            case 4->net.minecraft.world.item.ItemUseAnimation.EAT;
            case 2->net.minecraft.world.item.ItemUseAnimation.BRUSH;
            default->net.minecraft.world.item.ItemUseAnimation.DRINK;};}
        @Override public int getUseDuration(ItemStack stack,net.minecraft.world.entity.LivingEntity who){return switch(form(stack,id)){case 4->26;case 2->22;default->32;};}
        private boolean eligible(ServerPlayer p,ItemStack stack){return p.isAlive()&&!p.isSpectator()&&AuthModule.isAuthenticated(p)
                &&!p.getCooldowns().isOnCooldown(stack)&&!ElixirTolerance.locked(p);}
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
            var stack=player.getItemInHand(hand);var trace=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if(trace!=null&&trace.copyTag().getBooleanOr("cm_brew_intermediate",false))return InteractionResult.FAIL;
            if(player.isSpectator()||player.getCooldowns().isOnCooldown(stack)||player instanceof ServerPlayer p&&!eligible(p,stack))return InteractionResult.FAIL;
            player.startUsingItem(hand);return InteractionResult.CONSUME;
        }
        @Override public void onUseTick(Level level,net.minecraft.world.entity.LivingEntity who,ItemStack stack,int remaining){
            if(!(level instanceof ServerLevel w)||!(who instanceof ServerPlayer p)||form(stack,id)!=2||remaining!=13&&remaining!=7)return;
            var gaze=p.getLookAngle();double side=(p.getUsedItemHand()==InteractionHand.MAIN_HAND)==(p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT)?1:-1;
            var at=p.getEyePosition().add(gaze.scale(.58)).add(-gaze.z*.23*side,-.26,gaze.x*.23*side);
            w.sendParticles(new net.minecraft.core.particles.DustParticleOptions(me.copimine.fabric.brew.BrewPalette.tint(id),.58f),at.x,at.y,at.z,remaining==13?3:5,.052,.04,.052,.007);
            if(remaining==13)w.playSound(null,p.blockPosition(),SoundEvents.BUNDLE_REMOVE_ONE,SoundSource.PLAYERS,.34f,1.35f);
        }
        @Override public ItemStack finishUsingItem(ItemStack stack,Level level,net.minecraft.world.entity.LivingEntity who){
            if(!(who instanceof ServerPlayer sp)||!eligible(sp,stack)||sp.getUseItem()!=stack||sp.getUseItemRemainingTicks()>1)return stack;
            byte usedForm=form(stack,id);
            var old=trips.remove(sp.getUUID());if(old!=null){clearTrip(sp.level().getServer(),sp.getUUID(),old);Panel.show(sp,"trip","RESET");}
            int strain=ElixirTolerance.dose(sp,id,usedForm==2,me.copimine.fabric.brew.BrewPalette.tint(id));
            if (type == Narcotic.ZHUZEVO) {
                int count = 3 + sp.getRandom().nextInt(3);
                int[] phases = new int[count];
                for (int i = 0; i < count; i++) {
                    int next = sp.getRandom().nextInt(6);
                    if (i == 0 && next == 5) next = 0;
                    if (i > 0 && phases[i - 1] == next) next = (next + 1) % 6;
                    phases[i] = next;
                }
                Trip trip = new Trip(sp, count * 80, phases, type);
                trips.put(sp.getUUID(), trip);
                surge(sp, phases[0]);
                sp.sendSystemMessage(Component.literal("Фу, Жужево! Мир поплыл, а голос заквакал..."), true);
                sp.getCooldowns().addCooldown(stack, 48);
                return settle(sp,stack,usedForm);
            }

            int quality=ElixirQuality.read(stack,id);int duration=Math.round(durationFor(type)*ElixirQuality.life(quality)*(strain>=3?.50f:strain>=2?.75f:1f));
            Trip trip = new Trip(sp, duration, null, type,quality,strain);
            trips.put(sp.getUUID(), trip);
            applyInitialEffects(sp, type, durationFor(type));
            sendTripVisual(sp, tripMode(type), duration, true);
            sp.getCooldowns().addCooldown(stack, 48);
            return settle(sp,stack,usedForm);
        }
        private ItemStack settle(ServerPlayer p,ItemStack stack,byte form){if(p.getAbilities().instabuild)return stack;stack.shrink(1);
            if(form==1){var bottle=new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);if(stack.isEmpty())return bottle;if(!p.getInventory().add(bottle)){var drop=new ItemEntity(p.level(),p.getX(),p.getY()+.25,p.getZ(),bottle);drop.setTarget(p.getUUID());p.level().addFreshEntity(drop);}}
            return stack;
        }
    }

    static Laboratory laboratory() {
        return INSTANCE == null ? null : INSTANCE.laboratory;
    }

    public static String hint(String id) {
        return Laboratory.hint(id);
    }

    public static String nameOf(String id) {
        if (id == null) return "Жужево";
        return switch (id) {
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

    private static int durationFor(Narcotic type) {
        return switch (type) {
            case ASHVEIL, SOULFIRE -> 440; // 22s
            case GIRION, SBP, SOS, CHUPS, BORSHEVIK -> 400; // 20s
            case FETA, KOLA, DRUN, VOIDTEAR -> 360; // 18s
            case ZHUZEVO -> 320;
        };
    }

    private static String tripMode(Narcotic type) {
        return type.name();
    }

    private static void applyInitialEffects(ServerPlayer sp, Narcotic type, int duration) {
        ServerLevel sl = sp.level();
        switch (type) {
            case FETA -> {
                grant(sp,new MobEffectInstance(MobEffects.SPEED, duration, 2, false, true));
                grant(sp,new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 2, false, true));
                grant(sp,new MobEffectInstance(MobEffects.HASTE, duration, 1, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.RABBIT_JUMP, SoundSource.PLAYERS, 1.0f, 1.85f);
                sp.sendSystemMessage(Component.literal("⚡ ГИПЕРРАЗГОН! Ноги сами пружинят, а голос пищит как гелий!"), true);
            }
            case KOLA -> {
                grant(sp,new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grant(sp,new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.9f, 1.45f);
                sp.sendSystemMessage(Component.literal("🫧 Шипучка ударила в голову! Пузырьки повсюду!"), true);
            }
            case GIRION -> {
                grant(sp,new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 40, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 3, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 1.0f, 0.72f);
                sp.sendSystemMessage(Component.literal("🟢 Мир стал желейным! Гравитация ослабла!"), true);
            }
            case SBP -> {
                Trip trip = trips.get(sp.getUUID());
                // Do not shorten or consume a beacon/potion buff, even if it is the same level.
                giveEuphoriaBuff(sp, trip, new MobEffectInstance(MobEffects.REGENERATION, 120, 0, false, false));
                giveEuphoriaBuff(sp, trip, new MobEffectInstance(MobEffects.HASTE, duration, 0, false, false));
                sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.30f, 1.08f);
            }
            case SOS -> {
                grant(sp,new MobEffectInstance(MobEffects.STRENGTH, duration, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.RESISTANCE, duration, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.SLOWNESS, duration, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 1.0f, 0.55f);
                sp.sendSystemMessage(Component.literal("🗿 ТИТАН! Ты вырос вдвое, а голос гремит басом!"), true);
            }
            case DRUN -> {
                Panel.show(sp, "trip", "INVERT");
                grant(sp,new MobEffectInstance(MobEffects.NAUSEA, 140, 0, false, false));
                grant(sp,new MobEffectInstance(MobEffects.SPEED, duration, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 0.65f);
                sp.sendSystemMessage(Component.literal("🌀 Зазеркалье! Лево и право поменялись местами!"), true);
            }
            case CHUPS -> {
                grant(sp,new MobEffectInstance(MobEffects.SPEED, duration, 1, false, true));
                grant(sp,new MobEffectInstance(MobEffects.NIGHT_VISION, duration, 0, false, false));
                sl.playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 1.0f, 1.5f);
                sp.sendSystemMessage(Component.literal("🕹 8-БИТ РЕЖИМ! Мир в пикселях, голос как у робота!"), true);
            }
            case BORSHEVIK -> {
                grant(sp,new MobEffectInstance(MobEffects.NIGHT_VISION, duration, 0, false, false));
                grant(sp,new MobEffectInstance(MobEffects.REGENERATION, 160, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.BEE_LOOP, SoundSource.PLAYERS, 0.8f, 0.9f);
                sp.sendSystemMessage(Component.literal("🌿 Лесной морок! В глазах двоится, голос отдаётся эхом!"), true);
            }
            case ASHVEIL -> {
                grant(sp,new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration + 100, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.STRENGTH, duration, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 0.9f, 0.72f);
                sp.sendSystemMessage(Component.literal("🔥 Включён тепловизор Незера! Воздух плавится от жара!"), true);
            }
            case SOULFIRE -> {
                grant(sp,new MobEffectInstance(MobEffects.NIGHT_VISION, duration, 0, false, false));
                grant(sp,new MobEffectInstance(MobEffects.GLOWING, duration, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 40, 0, false, true));
                sl.playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0f, 0.85f);
                sp.sendSystemMessage(Component.literal("👻 Астральный рентген! Ты видишь контуры мира и поёшь хором!"), true);
            }
            case VOIDTEAR -> {
                grant(sp,new MobEffectInstance(MobEffects.SLOW_FALLING, duration + 60, 0, false, true));
                grant(sp,new MobEffectInstance(MobEffects.NIGHT_VISION, duration, 0, false, false));
                sl.playSound(null, sp.blockPosition(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.85f, 1.35f);
                sp.sendSystemMessage(Component.literal("В осколках бездны мир отражается вверх дном."), true);
            }
            case ZHUZEVO -> {}
        }
    }

    /** Playful, distinct periodic world/audio hallucinations & physics quirks for each elixir! */
    private static void tickElixirQuirk(ServerPlayer sp, Narcotic type, int age) {
        ServerLevel sl = sp.level();
        var rng = sp.getRandom();
        switch (type) {
            case FETA -> {
                if (age % 55 == 25 && sp.onGround()) {
                    sp.push(0.0, 0.44, 0.0);
                    sp.syncVelocity = true;
                    sl.playSound(null, sp.blockPosition(), SoundEvents.RABBIT_JUMP, SoundSource.PLAYERS, 0.8f, 1.65f);
                }
            }
            case KOLA -> {
                if (age % 64 == 30) {
                    if (sp.onGround()) {
                        sp.push(0.0, 0.34, 0.0);
                        sp.syncVelocity = true;
                    }
                    sl.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.7f, 1.25f + rng.nextFloat() * 0.4f);
                    sl.sendParticles(ParticleTypes.BUBBLE_POP, sp.getX(), sp.getY() + 1.5, sp.getZ(), 10, 0.35, 0.3, 0.35, 0.06);
                }
            }
            case GIRION -> {
                if (age % 70 == 20) {
                    grant(sp,new MobEffectInstance(MobEffects.LEVITATION, 16, 0, false, false));
                    sl.playSound(null, sp.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.75f, 0.85f + rng.nextFloat() * 0.3f);
                }
            }
            case SBP -> { /* The colour grade and gentle voice timbre are continuous, not pulsed. */ }
            case SOS -> {
                if (age % 40 == 10 && sp.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
                    sl.playSound(null, sp.blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.PLAYERS, 0.85f, 0.55f);
                    sl.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.1, sp.getZ(), 4, 0.4, 0.05, 0.4, 0.02);
                }
            }
            case DRUN -> {
                if (age % 120 == 110) {
                    Panel.show(sp, "trip", "MIRROR");
                }
                if (age % 56 == 28) {
                    SoundEvent[] funny = {SoundEvents.CHICKEN_EGG, SoundEvents.VILLAGER_AMBIENT, SoundEvents.FROG_AMBIENT, SoundEvents.GOAT_AMBIENT};
                    sl.playSound(null, sp.blockPosition(), funny[rng.nextInt(funny.length)], SoundSource.AMBIENT, 0.65f, 0.6f + rng.nextFloat() * 1.1f);
                }
            }
            case CHUPS -> {
                if (age % 32 == 16) {
                    float pitch = (float) Math.pow(2.0, (rng.nextInt(13) - 6) / 12.0);
                    sl.playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.7f, pitch);
                    sl.sendParticles(ParticleTypes.NOTE, sp.getX(), sp.getY() + 1.4, sp.getZ(), 4, 0.45, 0.35, 0.45, 0.5);
                }
            }
            case BORSHEVIK -> {
                if (age % 68 == 34) {
                    SoundEvent s = rng.nextBoolean() ? SoundEvents.PANDA_SNEEZE : SoundEvents.BEE_POLLINATE;
                    sl.playSound(null, sp.blockPosition(), s, SoundSource.PLAYERS, 0.7f, 0.9f + rng.nextFloat() * 0.3f);
                    sl.sendParticles(ParticleTypes.CHERRY_LEAVES, sp.getX(), sp.getY() + 1.5, sp.getZ(), 8, 0.6, 0.4, 0.6, 0.02);
                }
            }
            case ASHVEIL -> {
                if (age % 50 == 25) {
                    sl.playSound(null, sp.blockPosition(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.75f, 0.8f);
                    sl.sendParticles(ParticleTypes.FLAME, sp.getX(), sp.getY() + 0.9, sp.getZ(), 6, 0.45, 0.45, 0.45, 0.03);
                }
            }
            case SOULFIRE -> {
                if (age % 75 == 25) {
                    grant(sp,new MobEffectInstance(MobEffects.LEVITATION, 22, 0, false, false));
                    sl.playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.75f, 1.1f + rng.nextFloat() * 0.3f);
                }
            }
            case VOIDTEAR -> {
                if (age % 85 == 45 && !sp.isPassenger()) {
                    // Safe 2-block comical micro-blink (ONLY into 2-high air above solid non-hazardous ground!)
                    for (int tries = 0; tries < 6; tries++) {
                        int dx = rng.nextInt(5) - 2;
                        int dz = rng.nextInt(5) - 2;
                        if (dx == 0 && dz == 0) continue;
                        BlockPos dst = sp.blockPosition().offset(dx, 0, dz);
                        if (sl.hasChunkAt(dst)
                            && sl.getBlockState(dst).isAir()
                            && sl.getBlockState(dst.above()).isAir()
                            && sl.getBlockState(dst.below()).isSolidRender()
                            && sl.getFluidState(dst.below()).isEmpty()) {
                            sp.teleportTo(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5);
                            sl.playSound(null, dst, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.75f, 1.25f);
                            sl.sendParticles(ParticleTypes.PORTAL, dst.getX() + 0.5, dst.getY() + 1.0, dst.getZ() + 0.5, 14, 0.4, 0.6, 0.4, 0.15);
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

    private static void register(String id, Narcotic type) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("copimine", "narcotic_" + id));
        DrugItem item = new DrugItem(id, type, new Item.Properties());
        Registry.register(BuiltInRegistries.ITEM, key, item);
        ITEMS.put(id, item);
    }

    private static void sendTripVisual(ServerPlayer sp, String mode, int ticks, boolean force) {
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
                ServerPlayNetworking.send(other, pkt);if(ServerPlayNetworking.canSend(other,ElixirQuality.Frame.ID))ServerPlayNetworking.send(other,new ElixirQuality.Frame(trip.entityId,sp.getUUID(),mode,trip.grade));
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

    private static void grant(ServerPlayer p,MobEffectInstance effect){giveEuphoriaBuff(p,trips.get(p.getUUID()),effect);}
    private static void giveEuphoriaBuff(ServerPlayer player, Trip trip, MobEffectInstance effect) {
        if(trip!=null){int q=trip.grade();float life=ElixirQuality.life(q)*(trip.strain()>=3?.50f:trip.strain()>=2?.75f:1f);
          int base=effect.getAmplifier(),amp=base;if(q<35 && base>0)amp=base-1;
          // Only pre-existing tiered fantasy bonuses can use their strong tier. Euphoria always retains tier I.
          if(trip.type()!=Narcotic.SBP && q>=85 && (effect.getEffect().equals(MobEffects.SLOWNESS)||effect.getEffect().equals(MobEffects.JUMP_BOOST)&&base==0))amp=Math.min(2,base+1);
          effect=new MobEffectInstance(effect.getEffect(),Math.max(1,Math.round(effect.getDuration()*life)),amp,effect.isAmbient(),effect.isVisible(),effect.showIcon());}
        if (trip != null && !player.hasEffect(effect.getEffect()) && player.addEffect(effect)) {
            MobEffectInstance applied = player.getEffect(effect.getEffect());
            if (applied != null) trip.owned().add(new OwnedBuff(applied, effect.getDuration(),effect.getAmplifier(),player.level().getServer().getTickCount()));
        }
    }

    private static void clearOwned(ServerPlayer player, Trip trip, int age) {
        if (player == null) return;
        for (OwnedBuff buff : trip.owned()) {
            MobEffectInstance now = player.getEffect(buff.instance().getEffect());
            // Vanilla may upgrade an instance in place. Never erase a later extended or stronger potion.
            if (now == buff.instance() && now.getAmplifier() == buff.initialAmplifier() && !now.isInfiniteDuration()
                && now.getDuration() <= Math.max(0, buff.initialDuration() - (player.level().getServer().getTickCount()-buff.appliedAt())) + 2) {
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

    private static void clearTrip(MinecraftServer srv, UUID uid, Trip trip) {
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
            default -> "DRUN";
        };
    }

    private static void surge(ServerPlayer sp, int idx) {
        sendTripVisual(sp, surgeMode(idx), 80, true);
        Panel.show(sp, "trip", idx == 2 ? "MIRROR" : "RESET");
        switch (idx) {
            case 0 -> {
                grant(sp,new MobEffectInstance(MobEffects.NAUSEA, 80, 0, false, false));
                grant(sp,new MobEffectInstance(MobEffects.WEAKNESS, 75, 0, false, false));
            }
            case 1 -> {
                grant(sp,new MobEffectInstance(MobEffects.SLOWNESS, 76, 1, false, false));
                grant(sp,new MobEffectInstance(MobEffects.STRENGTH, 64, 0, false, false));
            }
            case 2 -> grant(sp,new MobEffectInstance(MobEffects.SPEED, 60, 1, false, false));
            case 3 -> {
                grant(sp,new MobEffectInstance(MobEffects.HUNGER, 75, 1, false, false));
                grant(sp,new MobEffectInstance(MobEffects.NAUSEA, 60, 0, false, false));
            }
            case 4 -> {
                grant(sp,new MobEffectInstance(MobEffects.LEVITATION, 16, 0, false, false));
                grant(sp,new MobEffectInstance(MobEffects.GLOWING, 72, 0, false, false));
            }
            default -> grant(sp,new MobEffectInstance(MobEffects.JUMP_BOOST, 70, 1, false, false));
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
            if (trip.phases != null && age > 0 && age % 80 == 0) {
                surge(sp, trip.phases[age / 80]);
            } else if (age > 0 && age % 10 == 0) {
                String mode = trip.phases == null ? tripMode(trip.type) : surgeMode(trip.phases[age / 80]);
                int rem = trip.phases == null ? (trip.length - age) : (80 - (age % 80));
                sendTripVisual(sp, mode, rem, false);
            }
            tickElixirQuirk(sp, trip.type, age);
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
        String typed=NarcoticsAdminApi.normalized(builder.getRemaining());
        java.util.stream.Stream.concat(NarcoticsAdminApi.drugNames().stream(),java.util.stream.Stream.of("все","all")).filter(s->NarcoticsAdminApi.normalized(s).startsWith(typed)).forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static int giveCommand(net.minecraft.commands.CommandSourceStack source,ServerPlayer target,String name,int count){
        // Same authenticated administrator hierarchy as the native admin GUI; console remains trusted.
        if(source.getEntity() instanceof ServerPlayer actor && !me.copimine.fabric.admin.AdminHubServer.isAdmin(source.getServer(),actor)){
            source.sendFailure(Component.literal("Недостаточно прав администратора."));return 0;
        }
        if(source.getEntity() instanceof ServerPlayer actor && actor!=target){
            boolean supreme=me.copimine.fabric.anticheat.SupremeAdmins.isSupreme(actor);
            if((me.copimine.fabric.anticheat.SupremeAdmins.isSupremeUuid(target.getUUID())||source.getServer().getPlayerList().isOp(target.nameAndId()))&&!supreme){source.sendFailure(Component.literal("Цель защищена уровнем доступа."));return 0;}
        }
        int result=NarcoticsAdminApi.giveCatalog(target,name,count);
        if(result==-2){source.sendFailure(Component.literal("Выдача временно недоступна: предмет не поддерживается реестром античита."));return 0;}
        if(result<0){source.sendFailure(Component.literal("Неизвестное название. /cmnarcotics list"));return 0;}
        if(result==0){source.sendFailure(Component.literal("Недостаточно места; ничего не выдано."));return 0;}
        source.sendSuccess(()->Component.literal("Выдано предметов: "+result+" · "+target.getGameProfile().name()),true);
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
            trips.clear(); ElixirTolerance.shutdown(srv);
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
                .suggests(net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server,ctx,builder)->suggestDrugs(builder)));
            root.then(Commands.literal("give")
                .then(Commands.argument("player", EntityArgument.player())
                    .then(names.executes(ctx -> giveCommand(ctx.getSource(), EntityArgument.getPlayer(ctx,"player"),net.minecraft.commands.arguments.StringArgument.getString(ctx,"название"),4)))
                    .then(Commands.literal("count").then(Commands.argument("count",net.minecraft.commands.arguments.IntegerArgument.integer(1,16))
                        .then(Commands.argument("название",net.minecraft.commands.arguments.StringArgument.greedyString())
                            .suggests(net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server,ctx,builder)->suggestDrugs(builder)))
                            .executes(ctx->giveCommand(ctx.getSource(),EntityArgument.getPlayer(ctx,"player"),net.minecraft.commands.arguments.StringArgument.getString(ctx,"название"),net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx,"count"))))))));
            disp.register(root);
        });
    }
}
