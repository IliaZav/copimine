package me.copimine.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import me.copimine.client.EventHud;
import me.copimine.client.RiftVfx;
import me.copimine.client.TripVisuals;
import me.copimine.client.WorldScreen;
import me.copimine.client.AdminScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class RiftClient implements ClientModInitializer {
    public void onInitializeClient() {
        me.copimine.client.NativeRenderers.register();
        me.copimine.fabric.dungeon.BuilderOverlay.register();
        RiftVfx.register();
        ClientPlayNetworking.registerGlobalReceiver(Panel.Menu.ID,(menu,ctx)->
            Minecraft.getInstance().gui.setScreen(new ServiceScreen(menu.panel(),true)));
        ClientPlayNetworking.registerGlobalReceiver(Panel.ID,(panel,ctx)->{
            if(panel.page().equals("trip")){TripInput.start(panel.lines().getFirst());return;}
            if(panel.page().equals("recipesChanged")){
                if(Minecraft.getInstance().gui.screen() instanceof LabScreen s && s.selecting())
                    Minecraft.getInstance().gui.setScreen(new LabScreen(new Panel("recipes",panel.lines())));
                return;
            }
            if(panel.page().equals("recipes")||panel.page().equals("labPlay")){
                Minecraft.getInstance().gui.setScreen(new LabScreen(panel));return;
            }
            Minecraft.getInstance().gui.setScreen(new ServiceScreen(panel));
        });
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("copimine","event_hud"),EventHud.INSTANCE);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,game) -> {
            TripInput.reset();RiftVfx.clear();TripVisuals.clear();EventHud.reset();
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.State.ID,(f,ctx) -> {
            // End Rift reset owns only Rift state. Trip visuals have their own packet lease.
            if(f.generation()==0){RiftVfx.clear();EventHud.reset();return;}
            EventHud.accept(f);
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Fx.ID,(f,ctx) -> {
            RiftVfx.accept(f);
            if(f.kind()==Protocol.Fx.CINEMATIC)EventHud.acceptCinematic(f.label(),f.ticks());
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Fog.ID,(f,ctx) -> EventHud.accept(f));
        ClientPlayNetworking.registerGlobalReceiver(Protocol.TripVisual.ID,(f,ctx) -> TripVisuals.accept(f));
        ClientPlayNetworking.registerGlobalReceiver(Protocol.WorldFrame.ID,(f,ctx) -> {
            var game=Minecraft.getInstance();
            game.gui.setScreen(new WorldScreen(f));
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.AdminFrame.ID,(f,ctx) -> {
            var game=Minecraft.getInstance();
            game.gui.setScreen(new AdminScreen(f));
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Shock.ID,(f,ctx)->RiftVfx.accept(f));
    }
}
