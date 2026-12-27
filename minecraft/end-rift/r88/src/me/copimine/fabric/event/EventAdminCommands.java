package me.copimine.fabric.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.Predicate;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * R88 EventAdminCommands (/cmevent, alias /riftadmin):
 * Admin controls for safely testing, damaging, phase-jumping, despawning, and resetting the End Rift event.
 */
public final class EventAdminCommands implements DedicatedServerModInitializer {

    @Override
    public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerRoot(dispatcher, "cmevent");
            registerRoot(dispatcher, "riftadmin");
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Predicate<CommandSourceStack> adminRequirement() {
        return (Predicate) Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
    }

    private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher, String name) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(name)
            .requires(adminRequirement())
            .executes(ctx -> sendHelp(ctx.getSource()))
            .then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource())))
            .then(Commands.literal("status").executes(ctx -> cmdStatus(ctx.getSource())))
            .then(Commands.literal("despawn").executes(ctx -> cmdDespawn(ctx.getSource())))
            .then(Commands.literal("clearmobs").executes(ctx -> cmdClearMobs(ctx.getSource())))
            .then(Commands.literal("stop").executes(ctx -> cmdStop(ctx.getSource(), false)))
            .then(Commands.literal("reset").executes(ctx -> cmdStop(ctx.getSource(), true)))
            .then(Commands.literal("damage")
                .then(Commands.argument("amount", FloatArgument.floatArg(0.5f, 100000.0f))
                    .executes(ctx -> cmdDamage(ctx.getSource(), FloatArgument.getFloat(ctx, "amount")))))
            .then(Commands.literal("hp")
                .then(Commands.argument("percent", FloatArgument.floatArg(0.0f, 100.0f))
                    .executes(ctx -> cmdHpPercent(ctx.getSource(), FloatArgument.getFloat(ctx, "percent")))))
            .then(Commands.literal("heal")
                .executes(ctx -> cmdHpPercent(ctx.getSource(), 100.0f))
                .then(Commands.argument("percent", FloatArgument.floatArg(1.0f, 100.0f))
                    .executes(ctx -> cmdHpPercent(ctx.getSource(), FloatArgument.getFloat(ctx, "percent")))))
            .then(Commands.literal("phase")
                .then(Commands.argument("phase", IntegerArgument.integer(1, 4))
                    .executes(ctx -> cmdPhase(ctx.getSource(), IntegerArgument.getInteger(ctx, "phase")))))
            .then(Commands.literal("wave")
                .then(Commands.argument("wave", IntegerArgument.integer(1, 7))
                    .executes(ctx -> cmdWave(ctx.getSource(), IntegerArgument.getInteger(ctx, "wave")))))
            .then(Commands.literal("cinematic")
                .then(Commands.argument("phase", IntegerArgument.integer(3, 4))
                    .executes(ctx -> cmdCinematic(ctx.getSource(), IntegerArgument.getInteger(ctx, "phase")))));
        dispatcher.register(root);
    }

    private static int sendHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal(
            "§a[CopiMine Event]§r Команды управления ивентом (/cmevent или /riftadmin):\n"
            + "§e/cmevent status§r — состояние ивента, фаза и HP босса\n"
            + "§e/cmevent damage <число>§r — нанести боссу точный урон\n"
            + "§e/cmevent hp <0..100>§r — выставить HP босса в % (триггерит переходы фаз)\n"
            + "§e/cmevent heal [%]§r — вылечить босса\n"
            + "§e/cmevent phase <1..4>§r — заспавнить или перевести босса в фазу 1–4\n"
            + "§e/cmevent cinematic <3|4>§r — запустить синематик перехода III или IV фазы\n"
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
                // Drop HP slightly below the target phase threshold so the real transition & cinematic execute cleanly!
                float targetPct = switch (targetPhase) {
                    case 2 -> 74.0f;
                    case 3 -> 49.0f;
                    case 4 -> 24.0f;
                    default -> 99.0f;
                };
                float targetHp = Math.max(1.0f, boss.getMaxHealth() * (targetPct / 100.0f));
                boss.setHealth(targetHp);
                src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r HP босса снижено до " + (int) targetPct + "% — запускается переход в фазу " + targetPhase + "."), true);
                return 1;
            }
        }
        int res = rift.boss(player, targetPhase);
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен босс, фаза " + targetPhase + "."), true);
        return res;
    }

    private static int cmdCinematic(CommandSourceStack src, int phase) {
        RiftService rift = RiftService.get();
        if (rift == null) {
            src.sendFailure(Component.literal("RiftService не инициализирован."));
            return 0;
        }
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (Exception e) {
            src.sendFailure(Component.literal("Команду /cmevent cinematic нужно выполнять от имени игрока."));
            return 0;
        }
        if (phase == 3) {
            int res = rift.boss(player, 3);
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен переход и синематик III фазы."), true);
            return res;
        }
        RiftMobs.Guardian boss = rift.bossMob();
        if (boss != null && boss.isAlive() && boss.phase() == 2) {
            // Trigger genuine Phase III -> Phase IV collapse + cinematic on the active boss
            boss.setHealth(Math.max(1.0f, boss.getMaxHealth() * 0.24f));
            src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен реальный переход III -> IV фазы с раскрытием большой арены."), true);
            return 1;
        }
        int res = rift.lastSealPreview(player);
        src.sendSuccess(() -> Component.literal("§a[CopiMine Event]§r Запущен предпросмотр синематика IV фазы."), true);
        return res;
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
