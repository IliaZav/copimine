package me.copimine.client.admin;

import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.admin.AdminHubWire;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** Client receiver wiring for CopiMine R107 Unified Admin Hub. */
public final class AdminHubClient {
    private static final AtomicBoolean INIT = new AtomicBoolean();

    private AdminHubClient() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ClientPlayNetworking.registerGlobalReceiver(AdminHubWire.SyncFrame.ID, (payload, ctx) ->
            ctx.client().execute(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui != null && mc.gui.screen() instanceof AdminHubScreen hub) {
                    hub.applySync(payload);
                } else if (payload.openTab() >= 0 && mc.gui != null) {
                    mc.gui.setScreen(new AdminHubScreen(payload));
                }
            }));
        ClientPlayNetworking.registerGlobalReceiver(AdminHubWire.ConfirmDimension.ID,(payload,ctx)->ctx.client().execute(()->{
            Minecraft mc=Minecraft.getInstance();if(mc.gui!=null&&mc.gui.screen() instanceof AdminHubScreen hub)hub.offerDimension(payload);
        }));
        ClientPlayNetworking.registerGlobalReceiver(AdminHubWire.FeedbackFrame.ID, (payload, ctx) ->
            ctx.client().execute(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui != null && mc.gui.screen() instanceof AdminHubScreen hub) {
                    hub.showToast(payload.ok(), payload.message());
                }
            }));
    }

    public static void sendAction(String action, String target, String arg1, String arg2) {
        if (ClientPlayNetworking.canSend(AdminHubWire.ActionRequest.ID)) {
            ClientPlayNetworking.send(new AdminHubWire.ActionRequest(action, target, arg1, arg2));
        }
    }

    public static void requestRefresh(int tab) {
        if (ClientPlayNetworking.canSend(AdminHubWire.RefreshRequest.ID)) {
            ClientPlayNetworking.send(new AdminHubWire.RefreshRequest(tab));
        }
    }
}
