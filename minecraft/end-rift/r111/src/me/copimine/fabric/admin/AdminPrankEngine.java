package me.copimine.fabric.admin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import me.copimine.fabric.anticheat.ServerCheatGuard;
import me.copimine.fabric.narcotics.NarcoticsAdminApi;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * R111 Complex, Multi-Stage Cinematic Prank Engine (100% non-destructive:
 * zero block damage, zero lethal damage, zero item loss, automatic attribute restore!).
 * Supports 14 multi-tick staged pranks PLUS all 15 native PrankScenes (scene_1..scene_15).
 */
public final class AdminPrankEngine {
    public static final Map<String, String> PRANK_LABELS = new LinkedHashMap<>();
    static {
        PRANK_LABELS.put("elder_scare",      "Скример Древнего Стража");
        PRANK_LABELS.put("creeper_ambush",   "Крипер за спиной");
        PRANK_LABELS.put("warden_stalk",     "Охота Хранителя (5 сек)");
        PRANK_LABELS.put("fake_ban",         "Фейк-бан за печеньки");
        PRANK_LABELS.put("space_launch",     "Запуск в космос + парашют");
        PRANK_LABELS.put("dejavu",           "Петля Дежавю (×2 ТП)");
        PRANK_LABELS.put("spin_carousel",    "Карусель камеры 720°");
        PRANK_LABELS.put("moon_gravity",     "Лунная гравитация (12 с)");
        PRANK_LABELS.put("mini_giant",       "Качели роста (0.45×↔2×)");
        PRANK_LABELS.put("lightning_omen",   "Молния с небес (без урона)");
        PRANK_LABELS.put("villager_choir",   "Хор жителей вокруг ушей");
        PRANK_LABELS.put("boing_trampoline", "Супер-батут (10 с)");
        PRANK_LABELS.put("rift_haunt",       "Шёпот Разлома Энда");
        PRANK_LABELS.put("firework_salute",  "Салют вокруг игрока");
        PRANK_LABELS.put("anvil_fakeout",    "Наковальня с неба (фейк)");
        PRANK_LABELS.put("ghost_loot",       "Фейк-выигрыш 1 000 000");
    }

    public static final String[] CLASSIC_SCENE_NAMES = {
        "Сцена 1 · Шаги сзади",
        "Сцена 2 · Стук в дверь",
        "Сцена 3 · Взгляд Эндермена",
        "Сцена 4 · Дыхание Хранителя",
        "Сцена 5 · Шипение крипера",
        "Сцена 6 · Куриный след",
        "Сцена 7 · Дождь опыта",
        "Сцена 8 · Дельфин рядом",
        "Сцена 9 · Аметистовый звон",
        "Сцена 10 · Фейерверк",
        "Сцена 11 · Наковальня с неба",
        "Сцена 12 · Эхо кристалла",
        "Сцена 13 · Стая летучих мышей",
        "Сцена 14 · Портал-призрак",
        "Сцена 15 · Захлопнутый люк"
    };

    private static final class ActivePrank {
        final UUID playerId;
        final String kind;
        final ServerLevel originLevel;
        final Vec3 originPos;
        final float originYaw;
        final double savedScale;
        final double savedGravity;
        final double savedJump;
        boolean attrsModified;
        int age;

        ActivePrank(ServerPlayer p, String kind) {
            this.playerId = p.getUUID();
            this.kind = kind;
            this.originLevel = p.level();
            this.originPos = p.position();
            this.originYaw = p.getYRot();
            this.savedScale = readAttr(p, Attributes.SCALE, 1.0);
            this.savedGravity = readAttr(p, Attributes.GRAVITY, 0.08);
            this.savedJump = readAttr(p, Attributes.JUMP_STRENGTH, 0.42);
        }
    }

    private static final Map<UUID, ActivePrank> ACTIVE = new ConcurrentHashMap<>();

    private AdminPrankEngine() {}

    public static String start(ServerPlayer actor, ServerPlayer target, String rawKind) {
        if (target == null || target.isRemoved()) return null;
        String kind = rawKind == null ? "" : rawKind.trim().toLowerCase(Locale.ROOT);

        // Classic PrankScenes 1..15 bridge
        if (kind.startsWith("scene_")) {
            try {
                int id = Integer.parseInt(kind.substring(6));
                if (id >= 1 && id <= 15) {
                    PrankScenes.start(actor, target, id);
                    return "Запущена " + CLASSIC_SCENE_NAMES[id - 1] + " для " + target.getGameProfile().name();
                }
            } catch (NumberFormatException ignored) {}
            return null;
        }

        if (!PRANK_LABELS.containsKey(kind)) return null;
        stop(target);
        ActivePrank prank = new ActivePrank(target, kind);
        ACTIVE.put(target.getUUID(), prank);
        // Execute tick 0 immediately so instant-impact pranks feel snappy
        if (!step(target, prank)) {
            restore(target, prank);
            ACTIVE.remove(target.getUUID(), prank);
        }
        return "Прикол «" + PRANK_LABELS.get(kind) + "» запущен на " + target.getGameProfile().name();
    }

    public static boolean stop(ServerPlayer target) {
        if (target == null) return false;
        boolean stoppedClassic = stopClassicScene(target.getUUID());
        ActivePrank old = ACTIVE.remove(target.getUUID());
        if (old != null) {
            restore(target, old);
            return true;
        }
        return stoppedClassic;
    }

    @SuppressWarnings("unchecked")
    private static boolean stopClassicScene(UUID uuid) {
        try {
            var f = PrankScenes.class.getDeclaredField("running");
            f.setAccessible(true);
            var map = (Map<UUID, ?>) f.get(null);
            return map != null && map.remove(uuid) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void onDisconnect(ServerPlayer p) {
        if (p != null) stop(p);
    }

    public static void clearAll(MinecraftServer server) {
        for (var entry : List.copyOf(ACTIVE.entrySet())) {
            ServerPlayer p = server != null ? server.getPlayerList().getPlayer(entry.getKey()) : null;
            if (p != null) restore(p, entry.getValue());
        }
        ACTIVE.clear();
    }

    public static boolean isRunning(UUID uuid) {
        return ACTIVE.containsKey(uuid);
    }

    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        for (var it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            ActivePrank prank = entry.getValue();
            if (p == null || p.isRemoved()) {
                it.remove();
                continue;
            }
            prank.age++;
            if (prank.age % 10 == 0) {
                try { ServerCheatGuard.clearPlayer(p.getUUID()); } catch (Throwable ignored) {}
            }
            boolean keep = false;
            try {
                keep = step(p, prank);
            } catch (Throwable ignored) {}
            if (!keep) {
                restore(p, prank);
                it.remove();
            }
        }
    }

    private static boolean step(ServerPlayer p, ActivePrank st) {
        ServerLevel w = p.level();
        Vec3 pos = p.position();
        Vec3 look = p.getLookAngle();
        Vec3 behind = pos.subtract(look.x * 1.4, 0.0, look.z * 1.4).add(0, 1.0, 0);
        int t = st.age;

        return switch (st.kind) {
            case "elder_scare" -> {
                if (t == 0) {
                    p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 1.0f));
                    p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 45, 0, true, false, false));
                    play(w, pos, SoundEvents.ELDER_GUARDIAN_CURSE, 1.0f, 0.9f);
                    particles(w, ParticleTypes.BUBBLE_POP, pos.add(0, 1.2, 0), 28, 0.8);
                }
                yield t < 20;
            }
            case "creeper_ambush" -> {
                if (t == 0) {
                    play(w, behind, SoundEvents.CREEPER_PRIMED, 1.15f, 1.0f);
                    particles(w, ParticleTypes.LARGE_SMOKE, behind, 14, 0.35);
                } else if (t == 12) {
                    particles(w, ParticleTypes.SMOKE, behind, 18, 0.45);
                } else if (t == 28) {
                    play(w, behind, SoundEvents.GENERIC_EXPLODE.value(), 0.95f, 1.15f);
                    particles(w, ParticleTypes.EXPLOSION_EMITTER, behind, 1, 0.1);
                    particles(w, ParticleTypes.CAMPFIRE_COSY_SMOKE, behind, 16, 0.5);
                    p.sendOverlayMessage(Component.literal("§7Фух… показалось. Ни один блок не пострадал!"));
                }
                yield t < 32;
            }
            case "warden_stalk" -> {
                if (t == 0) {
                    p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 110, 0, true, false, false));
                    play(w, behind, SoundEvents.WARDEN_HEARTBEAT, 1.2f, 0.85f);
                    particles(w, ParticleTypes.SCULK_SOUL, behind, 12, 0.5);
                } else if (t == 25 || t == 50) {
                    play(w, behind, SoundEvents.WARDEN_HEARTBEAT, 1.3f, 0.95f + t * 0.002f);
                    particles(w, ParticleTypes.SCULK_SOUL, behind, 14, 0.6);
                } else if (t == 68) {
                    play(w, behind, SoundEvents.WARDEN_EMERGE, 1.1f, 0.9f);
                    particles(w, ParticleTypes.SONIC_BOOM, pos.add(look.scale(2.5)).add(0, 1.2, 0), 2, 0.2);
                } else if (t == 88) {
                    play(w, pos, SoundEvents.WARDEN_ROAR, 1.0f, 0.95f);
                    p.sendOverlayMessage(Component.literal("§3Темнота отступает… Хранитель ушёл."));
                }
                yield t < 96;
            }
            case "fake_ban" -> {
                if (t == 0) {
                    title(p, "§cОБНАРУЖЕН ЧИТ", "§eНесанкционированная любовь к печенькам");
                    play(w, pos, SoundEvents.ANVIL_LAND, 0.7f, 0.8f);
                } else if (t == 25) {
                    title(p, "§cБЛОКИРОВКА ЧЕРЕЗ 3…", "§7Проверка карманов на крошки");
                    play(w, pos, SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.75f);
                } else if (t == 45) {
                    title(p, "§cБЛОКИРОВКА ЧЕРЕЗ 2…", "§7Почти готово…");
                    play(w, pos, SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.9f);
                } else if (t == 65) {
                    title(p, "§cБЛОКИРОВКА ЧЕРЕЗ 1…", "§7Прощай, мир!");
                    play(w, pos, SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 1.1f);
                } else if (t == 85) {
                    title(p, "§aШУТКА ОТ АДМИНОВ :)", "§fДержи печеньку правды!");
                    play(w, pos, SoundEvents.PLAYER_LEVELUP, 1.0f, 1.2f);
                    particles(w, ParticleTypes.HAPPY_VILLAGER, pos.add(0, 1.2, 0), 24, 0.7);
                    ItemStack cookie = new ItemStack(Items.COOKIE, 1);
                    cookie.set(DataComponents.CUSTOM_NAME, Component.literal("§6Печенька правды"));
                    NarcoticsAdminApi.placeItem(p, cookie, false);
                }
                yield t < 90;
            }
            case "space_launch" -> {
                if (t == 0) {
                    title(p, "§bПОЕХАЛИ!", "§7Запуск на орбиту CopiMine (с парашютом)");
                    play(w, pos, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.2f, 0.9f);
                    p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 260, 0, true, false, false));
                }
                if (t <= 34 && t % 2 == 0) {
                    p.setDeltaMovement(p.getDeltaMovement().x * 0.6, 0.72, p.getDeltaMovement().z * 0.6);
                    p.syncVelocity = true;
                    particles(w, ParticleTypes.FIREWORK, pos, 10, 0.25);
                    if (t % 10 == 0) play(w, pos, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.7f, 1.1f + t * 0.01f);
                }
                if (t == 36) {
                    play(w, pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, 1.0f, 1.1f);
                    particles(w, ParticleTypes.END_ROD, pos, 28, 0.9);
                    p.sendOverlayMessage(Component.literal("§aПарашют раскрыт — мягкой посадки!"));
                }
                yield t < 44;
            }
            case "dejavu" -> {
                if (t == 0) {
                    p.sendOverlayMessage(Component.literal("§dЧто-то в этом месте кажется знакомым…"));
                } else if (t == 50) {
                    if (p.level() == st.originLevel) {
                        p.teleportTo(st.originLevel, st.originPos.x, st.originPos.y, st.originPos.z, Set.of(), st.originYaw, p.getXRot(), false);
                        play(w, st.originPos, SoundEvents.ENDERMAN_TELEPORT, 1.0f, 1.0f);
                        particles(w, ParticleTypes.PORTAL, st.originPos.add(0, 1, 0), 30, 0.6);
                        title(p, "§dДЕЖАВЮ?", "§7Кажется, ты уже здесь стоял…");
                    }
                } else if (t == 100) {
                    if (p.level() == st.originLevel) {
                        p.teleportTo(st.originLevel, st.originPos.x, st.originPos.y, st.originPos.z, Set.of(), st.originYaw, p.getXRot(), false);
                        play(w, st.originPos, SoundEvents.ENDERMAN_TELEPORT, 1.0f, 0.85f);
                        particles(w, ParticleTypes.PORTAL, st.originPos.add(0, 1, 0), 36, 0.7);
                        p.sendOverlayMessage(Component.literal("§dЛадно, теперь точно отпускаем!"));
                    }
                }
                yield t < 105;
            }
            case "spin_carousel" -> {
                if (t <= 44) {
                    float yaw = st.originYaw + (t * 720f / 44f);
                    p.teleportTo(w, pos.x, pos.y, pos.z, Set.of(), yaw, p.getXRot(), false);
                    if (t % 4 == 0) {
                        play(w, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.7f, 0.7f + (t / 44f) * 1.1f);
                        particles(w, ParticleTypes.NOTE, pos.add(0, 1.8, 0), 4, 0.6);
                    }
                }
                yield t < 46;
            }
            case "moon_gravity" -> {
                if (t == 0) {
                    st.attrsModified = true;
                    setAttr(p, Attributes.GRAVITY, 0.02);
                    setAttr(p, Attributes.JUMP_STRENGTH, 0.62);
                    p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 260, 0, true, false, false));
                    title(p, "§bЛУННАЯ ГРАВИТАЦИЯ", "§712 секунд невесомости");
                    play(w, pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 0.75f);
                }
                if (t % 8 == 0) particles(w, ParticleTypes.END_ROD, pos.add(0, 0.3, 0), 6, 0.5);
                yield t < 240;
            }
            case "mini_giant" -> {
                if (t == 0) {
                    st.attrsModified = true;
                    setAttr(p, Attributes.SCALE, 0.45);
                    title(p, "§eОЙ, ТЫ УМЕНЬШИЛСЯ!", "§7Режим лилипута на 4 секунды");
                    play(w, pos, SoundEvents.PUFFER_FISH_BLOW_OUT, 1.0f, 1.5f);
                    particles(w, ParticleTypes.CLOUD, pos.add(0, 0.5, 0), 16, 0.4);
                } else if (t == 80) {
                    setAttr(p, Attributes.SCALE, 2.0);
                    title(p, "§6А ТЕПЕРЬ ТЫ ТИТАН!", "§7Режим гиганта на 4 секунды");
                    play(w, pos, SoundEvents.RAVAGER_ROAR, 0.8f, 0.8f);
                    particles(w, ParticleTypes.EXPLOSION, pos.add(0, 1.2, 0), 8, 0.8);
                } else if (t == 160) {
                    p.sendOverlayMessage(Component.literal("§aОбычный рост возвращён!"));
                }
                yield t < 162;
            }
            case "lightning_omen" -> {
                if (t == 0) {
                    LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(w, EntitySpawnReason.COMMAND);
                    if (bolt != null) {
                        bolt.setPos(pos.x, pos.y, pos.z);
                        bolt.setVisualOnly(true);
                        w.addFreshEntity(bolt);
                    }
                    p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, true, false, false));
                    title(p, "§eНЕБЕСА ВИДЯТ ТЕБЯ", "§7Молния прошла без вреда");
                }
                yield t < 20;
            }
            case "villager_choir" -> {
                if (t % 7 == 0 && t < 75) {
                    double ang = t * 0.5;
                    Vec3 spot = pos.add(Math.cos(ang) * 2.2, 1.2, Math.sin(ang) * 2.2);
                    play(w, spot, (t / 7) % 3 == 0 ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_AMBIENT, 1.0f, 0.7f + (t % 28) * 0.03f);
                    particles(w, ParticleTypes.HAPPY_VILLAGER, spot, 5, 0.3);
                }
                if (t == 75) {
                    play(w, pos, SoundEvents.BELL_BLOCK, 1.0f, 1.0f);
                    p.sendOverlayMessage(Component.literal("§aХор жителей одобряет тебя. Хммм!"));
                }
                yield t < 80;
            }
            case "boing_trampoline" -> {
                if (t == 0) {
                    p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 200, 5, true, false, false));
                    p.addEffect(new MobEffectInstance(MobEffects.SPEED, 200, 1, true, false, false));
                    p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 240, 0, true, false, false));
                    title(p, "§aСУПЕР-БАТУТ!", "§7Прыгай выше облаков (10 с)");
                    play(w, pos, SoundEvents.SLIME_JUMP, 1.2f, 0.9f);
                }
                if (t % 12 == 0) {
                    particles(w, ParticleTypes.ITEM_SLIME, pos, 8, 0.4);
                    if (p.getDeltaMovement().y > 0.25) play(w, pos, SoundEvents.SLIME_JUMP, 0.9f, 1.2f);
                }
                yield t < 200;
            }
            case "rift_haunt" -> {
                if (t == 0) {
                    title(p, "§5РАЗЛОМ СМОТРИТ В ОТВЕТ…", "§7Эхо Бездны рядом");
                    play(w, pos, SoundEvents.PORTAL_TRIGGER, 0.9f, 0.65f);
                    p.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 85, 0, true, false, false));
                }
                if (t % 4 == 0 && t < 80) {
                    double ang = t * 0.35;
                    Vec3 ring = pos.add(Math.cos(ang) * 2.0, 1.0 + Math.sin(ang) * 0.5, Math.sin(ang) * 2.0);
                    particles(w, ParticleTypes.REVERSE_PORTAL, ring, 8, 0.15);
                    particles(w, ParticleTypes.END_ROD, ring, 2, 0.05);
                }
                if (t == 80) play(w, pos, SoundEvents.ENDERMAN_STARE, 0.65f, 0.7f);
                yield t < 90;
            }
            case "firework_salute" -> {
                if (t % 10 == 0 && t <= 50) {
                    double ang = t * 0.62;
                    Vec3 burst = pos.add(Math.cos(ang) * 3.0, 2.2 + (t % 20) * 0.08, Math.sin(ang) * 3.0);
                    play(w, burst, SoundEvents.FIREWORK_ROCKET_BLAST, 1.0f, 0.95f + (t / 60f) * 0.3f);
                    play(w, burst, SoundEvents.FIREWORK_ROCKET_TWINKLE, 0.7f, 1.15f);
                    particles(w, ParticleTypes.FIREWORK, burst, 28, 0.75);
                    particles(w, ParticleTypes.GLOW, burst, 12, 0.6);
                }
                yield t < 60;
            }
            case "anvil_fakeout" -> {
                if (t == 0) {
                    play(w, pos.add(0, 6.0, 0), SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.8f, 0.45f);
                    p.sendOverlayMessage(Component.literal("§cОй, подними голову вверх…"));
                } else if (t == 8 || t == 14) {
                    particles(w, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.add(0, 3.8 - (t * 0.12), 0), 10, 0.25);
                } else if (t == 22) {
                    play(w, pos, SoundEvents.ANVIL_LAND, 1.2f, 0.75f);
                    particles(w, ParticleTypes.CLOUD, pos.add(0, 1.5, 0), 22, 0.55);
                    title(p, "§cБУМ! ПРЯМО В МАКУШКУ!", "§7Хорошо, что наковальня поролоновая");
                    ItemStack foam = new ItemStack(Items.SNOWBALL, 1);
                    foam.set(DataComponents.CUSTOM_NAME, Component.literal("§7Поролоновая наковальня"));
                    NarcoticsAdminApi.placeItem(p, foam, false);
                }
                yield t < 26;
            }
            case "ghost_loot" -> {
                if (t == 0) {
                    title(p, "§6ВЫ ВЫИГРАЛИ 1 000 000!", "§eПолучение джекпота CopiMine…");
                    play(w, pos, SoundEvents.PLAYER_LEVELUP, 1.1f, 1.0f);
                }
                if (t % 5 == 0 && t < 65) {
                    particles(w, ParticleTypes.WAX_ON, pos.add(0, 2.2, 0), 12, 0.9);
                    play(w, pos, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 0.9f + (t / 70f) * 0.6f);
                }
                if (t == 70) {
                    title(p, "§eЛАДНО, ВОТ ТВОЯ СДАЧА", "§7Джекпот был голограммой админа :)");
                    play(w, pos, SoundEvents.VILLAGER_YES, 1.0f, 1.1f);
                    ItemStack nugget = new ItemStack(Items.GOLD_NUGGET, 1);
                    nugget.set(DataComponents.CUSTOM_NAME, Component.literal("§6Почти миллион"));
                    NarcoticsAdminApi.placeItem(p, nugget, false);
                }
                yield t < 75;
            }
            default -> false;
        };
    }

    private static void restore(ServerPlayer p, ActivePrank st) {
        try { ServerCheatGuard.clearPlayer(p.getUUID()); } catch (Throwable ignored) {}
        if (!st.attrsModified) return;
        setAttr(p, Attributes.SCALE, st.savedScale);
        setAttr(p, Attributes.GRAVITY, st.savedGravity);
        setAttr(p, Attributes.JUMP_STRENGTH, st.savedJump);
    }

    public static double readAttr(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double fallback) {
        AttributeInstance inst = p.getAttribute(attr);
        return inst != null ? inst.getBaseValue() : fallback;
    }

    public static void setAttr(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double val) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst != null) inst.setBaseValue(val);
    }

    private static void title(ServerPlayer p, String main, String sub) {
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(main)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(sub)));
    }

    private static void play(ServerLevel w, Vec3 pos, SoundEvent ev, float vol, float pitch) {
        w.playSound(null, pos.x, pos.y, pos.z, ev, SoundSource.PLAYERS, vol, pitch);
    }

    private static void particles(ServerLevel w, ParticleOptions type, Vec3 pos, int count, double spread) {
        w.sendParticles(type, pos.x, pos.y, pos.z, count, spread, spread, spread, 0.03);
    }
}
