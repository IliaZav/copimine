package me.copimine.fabric.brew;

import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * R88 Admin Brewing Blueprint Item (/cmbrew blueprint [preset]):
 * Gives admins a Litematica-style hologram blueprint item that renders a semi-transparent 3D guide
 * for constructing any CopiMine brewing rig in-world. Admin-only for now (Permissions.COMMANDS_ADMIN).
 */
public final class BrewBlueprintModule implements DedicatedServerModInitializer {
    public static final String TAG_KEY = "copimine_brew_blueprint";
    public static final String PRESET_KEY = "copimine_brew_preset";

    public static ItemStack createBlueprintItem(int presetIdx) {
        int clamped = Math.clamp(presetIdx, 0, 3);
        ItemStack stack = new ItemStack(Items.PAPER);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG_KEY, true);
        tag.putInt(PRESET_KEY, clamped);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("§bЧертёж варочной установки"));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("§7Голографический чертёж (только админ)"),
            Component.literal("§eПКМ по блоку§7 — закрепить / снять чертёж"),
            Component.literal("§eПКМ в воздух§7 — сменить схему (4 варианта)"),
            Component.literal("§eShift + ПКМ§7 — повернуть на 90°")
        )));
        return stack;
    }

    public static boolean isBlueprintItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return false;
        return cd.copyTag().getBooleanOr(TAG_KEY, false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Predicate<CommandSourceStack> adminRequirement() {
        return (Predicate) Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
    }

    @Override
    public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("cmbrew")
                .requires(adminRequirement())
                .then(Commands.literal("blueprint")
                    .executes(ctx -> giveBlueprint(ctx.getSource().getPlayerOrException(), 0))
                    .then(Commands.argument("preset", IntegerArgument.integer(0, 3))
                        .executes(ctx -> giveBlueprint(
                            ctx.getSource().getPlayerOrException(),
                            IntegerArgument.getInteger(ctx, "preset")
                        )))));
        });
    }

    private static int giveBlueprint(ServerPlayer player, int preset) {
        if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(player))return 0;
        ItemStack item = createBlueprintItem(preset);
        if (!player.getInventory().add(item)) {
            player.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                player.level(), player.getX(), player.getY() + 0.5, player.getZ(), item));
        }
        player.sendSystemMessage(Component.literal(
            "§b[Чертёж]§r Выдан голографический чертёж варочной установки.\n"
            + "§eПКМ по блоку§r — поставить/снять проекцию · §eПКМ в воздух§r — сменить схему · §eShift+ПКМ§r — повернуть на 90°."
        ));
        return 1;
    }
}
