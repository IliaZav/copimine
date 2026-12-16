package me.copimine.client;

import net.minecraft.resources.Identifier;

/** Transparent UV islands on the four authored models only. */
public final class RiftInlay {
    private static final Identifier RAM = sheet("ram"), WARDEN = sheet("warden"),
            MARKSMAN = sheet("marksman"), ARCHMAGE = sheet("archmage");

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

    private RiftInlay() {}
}
