package me.copimine.fabric.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.lang.reflect.Field;
import java.util.Locale;
import java.util.function.Predicate;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * R112 EventAdminCommands (/cmevent, alias /riftadmin, shared into /cmend):
 * Admin controls for testing, damaging, fast phase-jumping (including direct Phase IV cinematic),
 * triggering all 3 Phase IV grand specials (cross / implosion / storm), previewing composer tracks, and resetting.
 */
public final class EventAdminCommands implements DedicatedServerModInitializer {

    record Transition(RiftService service, Object state, ServerPlayer owner, long until) {}
    private static Transition pending;

    @Override
    public void onInitializeServer() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(s -> pending = null);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            var plan = pending;
            if (plan == null) return;
            var r = RiftService.get();
            if (r != plan.service || !r.active() || r.state() != plan.state || plan.owner.isRemoved()
                || plan.owner.level().getGameTime() > plan.until
                || !me.copimine.fabric.auth.AuthModule.isAuthenticated(plan.owner)) {
                pending = null;
                return;
            }
            var actor = r.bossMob();
            if (actor == null) return;
            if (actor.phase() > 2 || !actor.isAlive() || actor.level() != plan.owner.level()) {
                pending = null;
                return;
            }
            if (actor.phase() == 2 && r.bossVulnerable(actor)) {
                pending = null;
                actor.setHealth(Math.max(1, actor.getMaxHealth() * 0.29f));
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerRoot(dispatcher, "cmevent");
            registerRoot(dispatcher, "riftadmin");
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Predicate<CommandSourceStack> adminRequirement() {
        return (Predicate) Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
    }

    private static boolean verified(CommandSourceStack src) {
        return !(src.getEntity() instanceof ServerPlayer player)
            || me.copimine.fabric.auth.AuthModule.isAuthenticated(player);
    }

    private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher, String name) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(name)
            .requires(adminRequirement())
            .executes(ctx -> !verified(ctx.getSource()) ? 0 : sendHelp(ctx.getSource()))
            .then(Commands.literal("help").executes(ctx -> !verified(ctx.getSource()) ? 0 : sendHelp(ctx.getSource())))
            .then(Commands.literal("status").executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdStatus(ctx.getSource())))
            .then(Commands.literal("despawn").executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdDespawn(ctx.getSource())))
            .then(Commands.literal("clearmobs").executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdClearMobs(ctx.getSource())))
            .then(Commands.literal("stop").executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdStop(ctx.getSource(), false)))
            .then(Commands.literal("reset").executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdStop(ctx.getSource(), true)))
            .then(Commands.literal("damage")
                .then(Commands.argument("amount", FloatArgument.floatArg(0.5f, 100000.0f))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdDamage(ctx.getSource(), FloatArgument.getFloat(ctx, "amount")))))
            .then(Commands.literal("hp")
                .then(Commands.argument("percent", FloatArgument.floatArg(0.0f, 100.0f))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdHpPercent(ctx.getSource(), FloatArgument.getFloat(ctx, "percent")))))
            .then(Commands.literal("heal")
                .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdHpPercent(ctx.getSource(), 100.0f))
                .then(Commands.argument("percent", FloatArgument.floatArg(1.0f, 100.0f))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdHpPercent(ctx.getSource(), FloatArgument.getFloat(ctx, "percent")))))
            .then(Commands.literal("phase")
                .then(Commands.argument("phase", IntegerArgument.integer(1, 4))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdPhase(ctx.getSource(), IntegerArgument.getInteger(ctx, "phase")))))
            .then(Commands.literal("wave")
                .then(Commands.argument("wave", IntegerArgument.integer(1, 7))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdWave(ctx.getSource(), IntegerArgument.getInteger(ctx, "wave")))))
            .then(Commands.literal("cinematic")
                .then(Commands.argument("phase", IntegerArgument.integer(3, 4))
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdCinematic(ctx.getSource(), IntegerArgument.getInteger(ctx, "phase")))))
            .then(Commands.literal("special")
                .then(Commands.argument("kind", StringArgument.word())
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdSpecial(ctx.getSource(), StringArgumentType.getString(ctx, "kind")))))
            .then(Commands.literal("music")
                .then(Commands.argument("track", StringArgument.word())
                    .executes(ctx -> !verified(ctx.getSource()) ? 0 : cmdMusic(ctx.getSource(), StringArgumentType.getString(ctx, "track")))));
        dispatcher.register(root);
    }

    private static int sendHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal(
            "§a[CopiMine Event]§r Команды управления ивентом (/cmevent или /cmend):\n"
            + "§e/cmevent status§r — состояние ивента, фаза и HP босса\n"
            + "§e/cmevent damage <число>§r — нанести боссу точный урон\n"
            + "§e/cmevent hp <0..100>§r — выставить HP босса в % (триггерит переходы фаз)\n"
            + "§e/cmevent heal [%]§r — вылечить босса\n"
            + "§e/cmevent phase <1..4>§r — заспавнить или перевести босса в фазу 1–4\n"
            + "§e/cmevent cinematic <3|4>§r — запустить синематик перехода III или IV фазы\n"
            + "§e/cmevent special <kiln|meteors|forge|cross|implosion|storm|grab|enrage>§r — спецатаки III и IV фаз\n"
            + "§e/cmevent music <wave_1..7|phase1..4|cinematic|victory|stop>§r — проверить музыку\n"
            + "§e/cmevent wave <1..7>§r — перейти к волне 1–7\n"
            + "§e/cmevent despawn§r — безопасно убрать босса и его эффекты\n"
            + "§e/cmevent clearmobs§r — убрать всех мобов/тентакли ивента на арене\n"
            + "§e/cmevent stop | reset§r — остановить ивент и восстановить арену"
        ), false);
        return 1;
    }

    private static int cmdStatus(CommandSourceStack src) {
        RiftService rift = RiftService.get();
        if (rift == null) {
            src.sendFailure(Component.literal("RiftService не инициализирован."));
            return 0;
        }
        RiftMobs.Guardian boss = rift.bossMob();
        String bossInfo;
        if (boss != null && boss.isAlive()) {
            float hp = boss.getHealth();
            float max = Math.max(1.0f, boss.getMaxHealth());
            bossInfo = String.format("Босс: жив | Фаза %d/4 | HP %.1f / %.1f (%.1f%%) | cast=%d",
                boss.phase() + 1, hp, max, (hp * 100.0f) / max, boss.cast());
        } else {
            bossInfo = "Босс: отсутствует";
        }
        String line = rift.statusLine();
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r " + bossInfo + "\n§7" + line), false);
        return 1;
    }

    private static int cmdDamage(CommandSourceStack src, float amount) {
        RiftService rift = RiftService.get();
        RiftMobs.Guardian boss = rift == null ? null : rift.bossMob();
        if (boss == null || !boss.isAlive()) {
            src.sendFailure(Component.literal("Живой босс сейчас не найден."));
            return 0;
        }
        ServerLevel level = (ServerLevel) boss.level();
        float before = boss.getHealth();
        if (amount >= before) {
            boss.setPermanentlyInvulnerable(false);
            boss.setHealth(0.5f);
            boss.hurtServer(level, level.damageSources().genericKill(), 10000.0f);
            src.sendSuccess(() -> Component.literal(String.format("§a[CopiMine Event]§r Боссу нанесён смертельный урон (было %.1f HP).", before)), true);
        } else {
            float after = Math.max(1.0f, before - amount);
            boss.setHealth(after);
            src.sendSuccess(() -> Component.literal(String.format(
                "§a[CopiMine Event]§r Урон -%.1f HP -> осталось %.1f / %.1f HP (%.1f%%).",
                amount, after, boss.getMaxHealth(), (after * 100.0f) / Math.max(1.0f, boss.getMaxHealth())
            )), true);
        }
        return 1;
    }

    private static int cmdHpPercent(CommandSourceStack src, float percent) {
        RiftService rift = RiftService.get();
        RiftMobs.Guardian boss = rift == null ? null : rift.bossMob();
        if (boss == null || !boss.isAlive()) {
            src.sendFailure(Component.literal("Живой босс сейчас не найден."));
            return 0;
        }
        float max = Math.max(1.0f, boss.getMaxHealth());
        if (percent <= 0.0f) {
            return cmdDamage(src, boss.getHealth() + 10.0f);
        }
        float target = Math.clamp(max * (percent / 100.0f), 1.0f, max);
        boss.setHealth(target);
        src.sendSuccess(() -> Component.literal(String.format(
            "§a[CopiMine Event]§r HP босса выставлено: %.1f / %.1f (%.1f%%).",
            target, max, (target * 100.0f) / max
        )), true);
        return 1;
    }

    private static void skipOverloadPreview(RiftService rift) {
        try {
            Field f = RiftService.class.getDeclaredField("previewOverloadIntro");
            f.setAccessible(true);
            f.setBoolean(rift, false);
        } catch (Throwable ignored) {
        }
    }

    private static int cmdPhase(CommandSourceStack src, int targetPhase) {
        RiftService rift = RiftService.get();
        if (rift == null) {
            src.sendFailure(Component.literal("RiftService не инициализирован."));
            return 0;
        }
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (Exception e) {
            src.sendFailure(Component.literal("Команду /cmevent phase нужно выполнять от имени игрока."));
            return 0;
        }
        RiftMobs.Guardian boss = rift.bossMob();
        if (boss != null && boss.isAlive()) {
            int cur = boss.phase() + 1;
            if (targetPhase > cur) {
                float targetPct = switch (targetPhase) {
                    case 2 -> 69.0f;
                    case 3 -> 49.0f;
                    case 4 -> 29.0f;
                    default -> 99.0f;
                };
                float targetHp = Math.max(1.0f, boss.getMaxHealth() * (targetPct / 100.0f));
                boss.setHealth(targetHp);
                src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r HP босса снижено до " + (int) targetPct + "% — запускается переход в фазу " + targetPhase + "."), true);
                return 1;
            }
        }
        if (targetPhase == 4) {
            if (boss != null && boss.isAlive()) {
                src.sendFailure(Component.literal("IV фаза уже идёт. Для повтора сначала завершите текущую попытку."));
                return 0;
            }
            int started = rift.boss(player, 3);
            if (started > 0) {
                skipOverloadPreview(rift);
                pending = new Transition(rift, rift.state(), player, player.level().getGameTime() + 1800);
                src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Страж призван — сразу запускается синематик раскрытия большой арены IV фазы."), true);
            }
            return started;
        }
        pending = null;
        int res = rift.boss(player, targetPhase);
        if (res <= 0) return res;
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен босс, фаза " + targetPhase + "."), true);
        return res;
    }

    private static int cmdCinematic(CommandSourceStack src, int phase) {
        RiftService rift = RiftService.get();
        if (rift == null) {
            src.sendFailure(Component.literal("RiftService не инициализирован."));
            return 0;
        }
        try {
            src.getPlayerOrException();
        } catch (Exception e) {
            src.sendFailure(Component.literal("Команду /cmevent cinematic нужно выполнять от имени игрока."));
            return 0;
        }
        return cmdPhase(src, phase);
    }

    private static int cmdSpecial(CommandSourceStack src, String kind) {
        RiftService rift = RiftService.get();
        if (rift == null || rift.bossMob() == null || !rift.bossMob().isAlive()) {
            src.sendFailure(Component.literal("Для запуска спецатаки нужен живой босс в III или IV фазе."));
            return 0;
        }
        String k = kind.toLowerCase(Locale.ROOT);
        if (k.equals("kiln") || k.equals("chains") || k.equals("цепи") || k.equals("плиты")
            || k.equals("meteors") || k.equals("meteor") || k.equals("метеоры")
            || k.equals("forge") || k.equals("nova") || k.equals("горн")) {
            boolean ok = CalderaDuel.forceSpecial(rift, k);
            if (!ok) {
                src.sendFailure(Component.literal("Босс должен быть в III фазе (Печь) с активным участником на арене."));
                return 0;
            }
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущена спецатака III фазы: " + k + "."), true);
            return 1;
        }
        if (k.equals("grab") || k.equals("захват")) {
            boolean ok = RaidHands.forceGrab(rift);
            if (!ok) {
                src.sendFailure(Component.literal("Босс должен быть в IV фазе с живой целью в прямой видимости."));
                return 0;
            }
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен многоцелевой захват кагуне IV фазы."), true);
            return 1;
        }
        if (k.equals("enrage") || k.equals("ярость")) {
            boolean ok = AbyssalSpecials.forceEnrage(rift);
            if (!ok) {
                src.sendFailure(Component.literal("Ярость (<20% HP) доступна в IV фазе босса."));
                return 0;
            }
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Активирован «ПОСЛЕДНИЙ РУБЕЖ» (ярость IV фазы <20% HP)."), true);
            return 1;
        }
        int family = switch (k) {
            case "cross", "крест" -> AbyssalSpecials.FAMILY_CROSS;
            case "implosion", "void", "схлопывание" -> AbyssalSpecials.FAMILY_IMPLOSION;
            case "storm", "шторм", "небо" -> AbyssalSpecials.FAMILY_STORM;
            default -> 0;
        };
        if (family == 0) {
            src.sendFailure(Component.literal("Доступные спецатаки: III фаза (kiln | meteors | forge) · IV фаза (cross | implosion | storm | grab | enrage)"));
            return 0;
        }
        boolean ok = AbyssalSpecials.forceStart(rift, rift.bossWorld(), rift.bossMob(), rift.bossArena(), family, 300);
        if (!ok) {
            src.sendFailure(Component.literal("Босс должен быть в IV фазе на раскрытой большой арене (R=58)."));
            return 0;
        }
        String label = family == AbyssalSpecials.FAMILY_CROSS ? "Сходящийся крест разломов"
            : family == AbyssalSpecials.FAMILY_IMPLOSION ? "Схлопывание Бездны" : "Разлом Небес (Астральный шторм)";
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущена спецатака IV фазы: " + label + "."), true);
        return 1;
    }

    private static int cmdMusic(CommandSourceStack src, String track) {
        String key = track.toLowerCase(Locale.ROOT);
        if (key.equals("stop") || key.equals("off")) {
            EventMusicServer.forceTrack(src.getServer(), "");
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Музыка ивента остановлена."), false);
            return 1;
        }
        String path = switch (key) {
            case "wave_1", "1" -> "end_rift/wave_1";
            case "wave_2", "2" -> "end_rift/wave_2";
            case "wave_3", "3" -> "end_rift/wave_3";
            case "wave_4", "4" -> "end_rift/wave_4";
            case "wave_5", "5" -> "end_rift/wave_5";
            case "wave_6", "6" -> "end_rift/wave_6";
            case "wave_7", "7" -> "end_rift/wave_7";
            case "phase1", "awakening", "boss1" -> "end_rift/boss_awakening";
            case "phase2", "rift", "boss2" -> "end_rift/boss_rift";
            case "phase3", "overload", "boss3" -> "end_rift/boss_overload";
            case "phase4", "last_seal", "boss4" -> "end_rift/boss_last_seal";
            case "cinematic" -> "end_rift/boss_cinematic";
            case "victory" -> "end_rift/victory";
            case "finish" -> "end_rift/boss_finish";
            default -> null;
        };
        if (path == null) {
            src.sendFailure(Component.literal("Треки: wave_1..wave_7, phase1..phase4 (awakening/rift/overload/last_seal), cinematic, victory, stop"));
            return 0;
        }
        EventMusicServer.forceTrack(src.getServer(), path);
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Включён трек: " + path), false);
        return 1;
    }

    private static int cmdWave(CommandSourceStack src, int wave) {
        RiftService rift = RiftService.get();
        if (rift == null) return 0;
        try {
            ServerPlayer player = src.getPlayerOrException();
            int res = rift.wave(player, wave);
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Переход на волну " + wave + "."), true);
            return res;
        } catch (Exception e) {
            src.sendFailure(Component.literal("Выполняйте команду от имени игрока."));
            return 0;
        }
    }

    private static int cmdClearMobs(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        RiftService rift = RiftService.get();
        ArenaConfig arena = rift == null ? null : rift.arena();
        double cx = arena != null ? arena.x() : src.getPosition().x;
        double cy = arena != null ? arena.y() : src.getPosition().y;
        double cz = arena != null ? arena.z() : src.getPosition().z;
        double r = arena != null ? Math.max(72.0, arena.radius() + 28.0) : 80.0;
        AABB box = new AABB(cx - r, cy - 32.0, cz - r, cx + r, cy + 64.0, cz + r);
        int removed = 0;
        for (Entity e : level.getEntities((Entity) null, box, ent -> ent != null && ent.isAlive() && !(ent instanceof ServerPlayer))) {
            boolean isEventEnt = e instanceof RiftMobs.Tentacle
                || e instanceof RiftMobs.Riftling
                || e instanceof RiftMobs.Carrier
                || e instanceof RiftMobs.Seal
                || e.entityTags().contains(CalderaDuel.MINION)
                || e.entityTags().contains(CalderaDuel.SHOT)
                || e.entityTags().contains(CalderaDuel.PROP)
                || e.entityTags().contains(ForgeMesh.TAG)
                || e.entityTags().contains("copimine.scene.preview")
                || (e instanceof Mob && e.entityTags().stream().anyMatch(t -> t.startsWith("copimine")));
            if (isEventEnt) {
                e.discard();
                removed++;
            }
        }
        int count = removed;
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Удалено сущностей ивента: " + count + "."), true);
        return 1;
    }

    private static int cmdDespawn(CommandSourceStack src) {
        pending = null;
        EventMusicServer.stopNow(src.getServer());
        RiftService rift = RiftService.get();
        if (rift == null) return 0;
        ServerLevel level = src.getLevel();
        rift.endSealPreview();
        CalderaDuel.leaving(level);
        ForgeChains.leaving(level);
        RiftMobs.Guardian boss = rift.bossMob();
        if (boss != null && boss.isAlive()) {
            boss.discard();
        }
        cmdClearMobs(src);
        try {
            ServerPlayer player = src.getPlayer();
            if (player != null) {
                rift.stop(player);
            } else {
                rift.cleanup(true);
            }
        } catch (Exception ignored) {
            rift.cleanup(true);
        }
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Босс деспавнут, аренды и эффекты арены очищены."), true);
        return 1;
    }

    private static int cmdStop(CommandSourceStack src, boolean fullReset) {
        pending = null;
        EventMusicServer.stopNow(src.getServer());
        RiftService rift = RiftService.get();
        if (rift == null) return 0;
        ServerLevel level = src.getLevel();
        rift.endSealPreview();
        CalderaDuel.leaving(level);
        ForgeChains.leaving(level);
        ServerPlayer player = src.getPlayer();
        if (player != null) {
            rift.stop(player);
        }
        if (fullReset) {
            rift.cleanup(true);
            cmdClearMobs(src);
        }
        src.sendSuccess(() -> Component.literal(fullReset
            ? "§a[CopiMine Event]§r Ивент полностью сброшен, арена восстановлена."
            : "§a[CopiMine Event]§r Ивент остановлен."
        ), true);
        return 1;
    }
}
