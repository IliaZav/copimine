package me.copimine.fabric.admin;

import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** Only explicit, authorized admin opens reach the single unified hub. */
public final class AdminHubRoute {
    private static final PermissionCheck ADMIN = new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private AdminHubRoute() {}
    public static int open(CommandSourceStack src, int tab) {
        if (src == null) return 0;
        ServerPlayer user = src.getPlayer();
        // Keep every check from DeskServer.allowed. Do not fall back to AdminFrame or DeskFrame.
        if (user == null || user.connection == null || user.hasDisconnected()
            || !ADMIN.check(src.permissions()) || !ADMIN.check(user.permissions())
            || src.getServer().getPlayerList().getPlayer(user.getUUID()) != user
            || !AuthModule.isAuthenticated(user) || !AdminHubServer.isAdmin(src.getServer(), user)) {
            src.sendFailure(Component.literal("\u0412\u043e\u0439\u0434\u0438\u0442\u0435 \u043f\u043e\u0434 \u0443\u0447\u0451\u0442\u043d\u043e\u0439 \u0437\u0430\u043f\u0438\u0441\u044c\u044e \u0430\u0434\u043c\u0438\u043d\u0438\u0441\u0442\u0440\u0430\u0442\u043e\u0440\u0430."));
            return 0;
        }
        if (!ServerPlayNetworking.canSend(user, AdminHubWire.SyncFrame.ID)) {
            src.sendFailure(Component.literal("\u041e\u0431\u043d\u043e\u0432\u0438\u0442\u0435 CopiMine \u0447\u0435\u0440\u0435\u0437 \u043b\u0430\u0443\u043d\u0447\u0435\u0440 \u0434\u043b\u044f \u043e\u0442\u043a\u0440\u044b\u0442\u0438\u044f \u0430\u0434\u043c\u0438\u043d\u043a\u0438."));
            return 0;
        }
        return AdminHubServer.openHub(src, tab) ? 1 : 0;
    }
}
