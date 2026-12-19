package me.copimine.fabric.platform;

/** An ephemeral renderer hint; never an entity field or a network authority. */
public interface PlayerSeatRenderTag {
    void copimine$seatPresentation(boolean enabled);
    boolean copimine$seatPresentation();
}
