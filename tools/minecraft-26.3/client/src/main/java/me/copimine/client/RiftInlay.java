package me.copimine.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Transparent UV islands on the four authored models only. */
public final class RiftInlay {
    private static final Identifier RAM = sheet("ram"), WARDEN = sheet("warden"),
            MARKSMAN = sheet("marksman"), ARCHMAGE = sheet("archmage");
    /** Cached per-sheet emissive descriptors so adjacent actors batch together. */
    private static final Map<Identifier, RenderType> LAYERS = new ConcurrentHashMap<>();

    private static Identifier sheet(String role) {
        return Identifier.fromNamespaceAndPath("copimineclient", "textures/gui/rift_" + role + "_inlay.png");
    }

    public static Identifier texture(String visual) {
        return switch (visual) {
            case Wave7NamedTrialVisualPolicy.WARDEN_VISUAL -> WARDEN;
            case Wave7NamedTrialVisualPolicy.MARKSMAN_VISUAL -> MARKSMAN;
            case Wave7NamedTrialVisualPolicy.ARCHMAGE_VISUAL -> ARCHMAGE;
            default -> RiftRamVisualPolicy.isRiftRamVisual(visual) ? RAM : null;
        };
    }

    /** Shared emissive layer for a visual's inlay, or null when it has none. */
    public static RenderType layer(String visual) {
        Identifier texture = texture(visual);
        return texture == null ? null : LAYERS.computeIfAbsent(texture, RenderTypes::entityTranslucentEmissive);
    }

    private RiftInlay() {}
}
