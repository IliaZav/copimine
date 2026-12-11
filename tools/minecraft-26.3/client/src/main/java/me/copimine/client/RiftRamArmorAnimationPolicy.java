package me.copimine.client;

/**
 * Local motion of the Rift Ram's seven forged plates.
 *
 * <p>The server owns which plates are still bolted on: the visual id
 * {@code END_RIFT_RAM_ARMOR<stage>_V1} is the accepted-impact count. This class
 * owns only what the client can animate around that fact — the short knock that
 * runs through the surviving chain when a neighbour is torn off, and the idle
 * rattle of armour that is progressively less supported. It deliberately has no
 * server state: a late join or a reconnect simply starts from the current stage
 * without replaying an old break.</p>
 */
public final class RiftRamArmorAnimationPolicy {
    /** Seven plates, matching {@link RiftRamArmorGeometry}. */
    public static final int PLATE_COUNT = 7;
    /** A chain-break reaction is visible for this many ticks, then it is gone. */
    public static final float REACTION_TICKS = 12F;

    private RiftRamArmorAnimationPolicy() {
    }

    /** Whether a locally observed chain break is still inside its reaction window. */
    public static boolean reactionActive(float sinceBreak) {
        return Float.isFinite(sinceBreak) && sinceBreak >= 0F && sinceBreak <= REACTION_TICKS;
    }

    /**
     * Decaying knock on one surviving plate after its neighbour left.
     *
     * <p>Phase depends on the plate index, so the shock travels along the chain
     * instead of every plate rotating by the same amount. The result is in
     * radians and is safe to add to the plate's authored pose.</p>
     */
    public static float breakKnock(int plate, float sinceBreak) {
        if (!reactionActive(sinceBreak)) return 0F;
        float decay = 1F - sinceBreak / REACTION_TICKS;
        return (float) (Math.sin(sinceBreak * 1.42F + plate * 1.9F) * .135F * decay * decay);
    }

    /**
     * Idle rattle of armour at the current damage stage.
     *
     * <p>With every plate bolted on the body the plates barely move; as the
     * chain loses plates the remaining ones rattle more. The motion is derived
     * from the vanilla walk clock, so it stops when the Ram stops and stays in
     * step with the legs.</p>
     */
    public static float rattle(int plate, int stage, float walkPosition, float walkSpeed) {
        float pace = Math.clamp(walkSpeed * 2.2F, 0F, 1F);
        float looseness = Math.clamp(stage / (float) PLATE_COUNT, 0F, 1F);
        double phase = walkPosition * .6662F + plate * 1.15F;
        return (float) (Math.sin(phase) * .028F * pace * (.35F + looseness));
    }

    /** Combined rotation offset for one plate this frame, in radians. */
    public static float plateRotation(int plate, int stage, float sinceBreak,
                                     float walkPosition, float walkSpeed) {
        return breakKnock(plate, sinceBreak) + rattle(plate, stage, walkPosition, walkSpeed);
    }

    /**
     * Small outward drift of a plate as its chain loosens.
     *
     * <p>Mirrored per side so the two halves open outward instead of leaning in
     * the same direction. This is a pose offset in model units, not a physics
     * simulation; the actual shed plate is a server body.</p>
     */
    public static float loosenessOffset(int plate, int stage) {
        float looseness = Math.clamp(stage / (float) PLATE_COUNT, 0F, 1F);
        float side = plate % 2 == 0 ? -1F : 1F;
        return side * looseness * .012F;
    }

    /** How far the authority's stage may be from the locally tracked one. */
    public static int clampStage(int stage) {
        return Math.max(0, Math.min(PLATE_COUNT, stage));
    }
}
