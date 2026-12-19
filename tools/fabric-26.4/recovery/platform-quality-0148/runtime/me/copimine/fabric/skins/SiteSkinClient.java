package me.copimine.fabric.skins;

import java.util.*;
import com.mojang.blaze3d.platform.NativeImage;
import me.copimine.client.input.SiteSkinLegacyInvoker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Session-scoped textures from the CopiMine server. No disk cache or external fetch. */
public final class SiteSkinClient implements ClientModInitializer {
    private record Entry(Identifier id, TextureResources texture, PlayerModelType model) {}
    private static final Map<UUID, Entry> SKINS = new LinkedHashMap<>();
    private static final int MAX_SKINS = 200;
    private static ClientPacketListener owner;

    @Override public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            if (owner == handler) {
                clear(client);
                owner = null;
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(SiteSkinPayload.ID, (skin, context) -> {
            var client = context.client();
            var connection = context.player().connection;
            client.execute(() -> accept(client, connection, skin));
        });
    }

    private static void accept(Minecraft client, ClientPacketListener connection, SiteSkinPayload skin) {
        if (connection == null || client.getConnection() != connection) return;
        if (owner != connection) {
            clear(client);
            owner = connection;
        }
        byte[] image = skin.png();
        if (image.length == 0) { remove(client, skin.player()); return; }
        if (!SKINS.containsKey(skin.player()) && SKINS.size() >= MAX_SKINS)
            remove(client, SKINS.keySet().iterator().next());
        var id = Identifier.fromNamespaceAndPath("copimine", "site_skin/" + skin.player());
        TextureResources texture = null;
        try (var pixels = SiteSkinLegacyInvoker.copimine$legacy(NativeImage.read(image), "CopiMine skin")) {
            texture = TextureResources.from2dImage(id::toString, pixels);
            remove(client, skin.player());
            client.getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            SKINS.put(skin.player(), new Entry(id, texture, skin.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE));
        } catch (RuntimeException | java.io.IOException e) {
            if (texture != null) texture.close();
        }
    }

    public static PlayerSkin apply(UUID id, PlayerSkin original) {
        if (owner == null || Minecraft.getInstance().getConnection() != owner) return original;
        Entry entry = SKINS.get(id);
        if (entry == null) return original;
        return PlayerSkin.insecure(new ClientAsset.DownloadedTexture(entry.id(), ""),
                original.cape(), original.elytra(), entry.model());
    }
    private static void remove(Minecraft client, UUID player) {
        Entry old = SKINS.remove(player);
        if (old == null) return;
        client.getTextureManager().release(old.id());
        old.texture().close();
    }
    private static void clear(Minecraft client) {
        for (UUID id : List.copyOf(SKINS.keySet())) remove(client, id);
    }
}
