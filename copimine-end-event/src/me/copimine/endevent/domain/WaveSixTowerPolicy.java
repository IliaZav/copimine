package me.copimine.endevent.domain;

/**
 * Authoritative layout and stage rules for the Wave 6 main tower (§6.4–§6.7).
 *
 * <p>The final Rift Ram tower is not a taller copy of the four ordinary obelisks.
 * It is one building with four readable levels: the forge at the bottom, the
 * construction yard above it, the cannon deck above that, and the marksman's
 * open platform on top. Each accepted Ram collision disables exactly one level,
 * so the party can read its progress from the building itself rather than only
 * from a counter:</p>
 *
 * <ul>
 *   <li>stage 1 (first accepted collision): the cannon deck goes dark and every
 *       prepared shot is cleared;</li>
 *   <li>stage 2 (second collision): the construction yard stops building, the
 *       forge releases one final controlled spill, and the archer keeps its
 *       support until the collapse;</li>
 *   <li>stage 3 (third collision): the whole building falls, the forge cools,
 *       and a surviving marksman drops to the floor and keeps fighting.</li>
 * </ul>
 *
 * <p>All numbers here are the engineering starting profile from the master
 * specification. They are deliberately pure so the runtime, the client model and
 * the acceptance probes can be checked against one source of truth. The runtime
 * may scale a cooldown by party size, but it must never invent a different tier
 * order or a taller tower than {@link RiftRamPolicy#FINAL_PILLAR_HEIGHT}.</p>
 */
public final class WaveSixTowerPolicy {
    /** Four functional levels, bottom to top. */
    public enum Tier {
        FORGE,
        CONSTRUCTION,
        CANNON,
        PLATFORM
    }

    /** The four live states of the main tower. */
    public enum Phase {
        /** Fresh tower: every level works. */
        INTACT,
        /** First collision: the cannon deck is destroyed. */
        CANNONS_DOWN,
        /** Second collision: the yard stops, the forge spills. */
        WORKS_DOWN,
        /** Third collision: full collapse. */
        COLLAPSED
    }

    /** Height of the forge's top edge above the tower base, in blocks. */
    public static final double FORGE_TOP = 4.0D;
    /** Height of the construction yard's top edge, in blocks. */
    public static final double CONSTRUCTION_TOP = 8.0D;
    /** Height of the cannon deck's top edge, in blocks. */
    public static final double CANNON_TOP = 13.0D;
    /** The marksman platform starts here and ends at the tower crown. */
    public static final double PLATFORM_BOTTOM = CANNON_TOP;

    // --- cannon deck ---------------------------------------------------------

    /** One cannon on each side of the tower (§6.4: "четыре стороны"). */
    public static final int CANNON_COUNT = 4;
    /** Charge tell before a cannon releases its core. */
    public static final int CANNON_WARNING_TICKS = 30;
    /** Time the visible core spends in the air. */
    public static final int CANNON_FLIGHT_TICKS = 26;
    /** Gap between cannon volleys while the deck is alive. */
    public static final int CANNON_COOLDOWN_TICKS = 120;
    /** One accepted cannon blast. */
    public static final double CANNON_DAMAGE = 9.0D;
    /** Horizontal radius of the blast, in blocks. */
    public static final double CANNON_BLAST_RADIUS = 3.2D;
    /** Height of the muzzles above the tower base. */
    public static final double CANNON_MUZZLE_Y = 10.6D;
    /** Outward offset of a muzzle from the tower centre. */
    public static final double CANNON_MUZZLE_OFFSET = 3.9D;
    /** Largest number of targets one volley may address. */
    public static final int CANNON_MAX_TARGETS = CANNON_COUNT;

    // --- construction yard ---------------------------------------------------

    /** Starting number of reserved/standing defensive structures. */
    public static final int DEFAULT_STRUCTURES = 5;
    /** Hard cap, including building and reserved structures (§6.5). */
    public static final int MAX_STRUCTURES = 6;
    /** A wall is 5–8 blocks long. */
    public static final int WALL_MIN_LENGTH = 5;
    public static final int WALL_MAX_LENGTH = 8;
    /** A wall is 3–4 blocks high; the runtime uses the lower readable profile. */
    public static final int WALL_HEIGHT = 3;
    /** A wall stands 12–18 seconds unless it is rammed. */
    public static final int WALL_LIFETIME_MIN_TICKS = 240;
    public static final int WALL_LIFETIME_MAX_TICKS = 360;
    /** Ticks between the announced building site and its raised segments. */
    public static final int BUILD_WARNING_TICKS = 30;
    /** Base footprint of an auxiliary turret (§6.5: 3×3/4×4). */
    public static final int TURRET_BASE = 3;
    /** Auxiliary turrets are 5–7 blocks high. */
    public static final int TURRET_HEIGHT = 5;
    /** Ticks between two construction attempts while the yard lives. */
    public static final int BUILD_INTERVAL_TICKS = 110;
    /** Ring radius at which the yard raises its structures around the tower. */
    public static final double STRUCTURE_RING_RADIUS = 7.4D;

    // --- forge ---------------------------------------------------------------

    /** Main lava channels around the base (§6.6: 4–5). */
    public static final int FORGE_CHANNELS = 5;
    /** Branches off those channels (§6.6: 8–12). */
    public static final int FORGE_BRANCHES = 8;
    /** Radius of the managed lava surface at the intact stage. */
    public static final double FORGE_RADIUS = 6.5D;
    /** Extra radius of the final spill at stage 2. */
    public static final double FORGE_SPILL_RADIUS = 9.0D;
    /** One forge burn pulse applies at most this damage. */
    public static final double FORGE_DAMAGE = 2.0D;
    /** Burn cadence while a player stands in the managed lava surface. */
    public static final int FORGE_PULSE_TICKS = 20;

    private WaveSixTowerPolicy() {
    }

    /** Map the final pillar's crack stage (0..3) onto a tower phase. */
    public static Phase phase(int finalPillarStage) {
        int stage = Math.max(0, Math.min(3, finalPillarStage));
        return switch (stage) {
            case 0 -> Phase.INTACT;
            case 1 -> Phase.CANNONS_DOWN;
            case 2 -> Phase.WORKS_DOWN;
            default -> Phase.COLLAPSED;
        };
    }

    /** Whether a tier still functions in this phase. */
    public static boolean tierActive(Phase phase, Tier tier) {
        if (phase == null || tier == null) return false;
        return switch (tier) {
            case CANNON -> phase == Phase.INTACT;
            case CONSTRUCTION -> phase == Phase.INTACT || phase == Phase.CANNONS_DOWN;
            case FORGE -> phase != Phase.COLLAPSED;
            case PLATFORM -> phase != Phase.COLLAPSED;
        };
    }

    /** Whether the cannon deck may schedule a volley. */
    public static boolean cannonsActive(Phase phase) {
        return tierActive(phase, Tier.CANNON);
    }

    /** Whether the construction yard may create another structure. */
    public static boolean constructionActive(Phase phase) {
        return tierActive(phase, Tier.CONSTRUCTION);
    }

    /** Whether the managed forge lava is hot. */
    public static boolean forgeActive(Phase phase) {
        return tierActive(phase, Tier.FORGE);
    }

    /** Whether another defensive structure may be reserved or built. */
    public static boolean mayBuild(Phase phase, int liveStructures) {
        return constructionActive(phase) && Math.max(0, liveStructures) < MAX_STRUCTURES;
    }

    /** How many structures a fresh encounter reserves before the first hit. */
    public static int initialStructureBudget() {
        return DEFAULT_STRUCTURES;
    }

    /** Deterministic wall length for a construction slot (5–8). */
    public static int wallLength(int slot) {
        int span = WALL_MAX_LENGTH - WALL_MIN_LENGTH + 1;
        return WALL_MIN_LENGTH + Math.floorMod(slot, span);
    }

    /** Deterministic wall lifetime for a construction slot (12–18 s). */
    public static int wallLifetimeTicks(int slot) {
        int span = WALL_LIFETIME_MAX_TICKS - WALL_LIFETIME_MIN_TICKS + 1;
        return WALL_LIFETIME_MIN_TICKS + Math.floorMod(slot * 40, span);
    }

    /** Radius of the hot surface in the current phase. */
    public static double forgeRadius(Phase phase) {
        if (!forgeActive(phase)) return 0.0D;
        return phase == Phase.WORKS_DOWN ? FORGE_SPILL_RADIUS : FORGE_RADIUS;
    }

    /** Damage of one forge pulse in the current phase. */
    public static double forgeDamage(Phase phase) {
        if (!forgeActive(phase)) return 0.0D;
        return phase == Phase.WORKS_DOWN ? FORGE_DAMAGE + 1.0D : FORGE_DAMAGE;
    }

    /**
     * Whether a standing point is on the managed forge surface.
     *
     * <p>The channels are radial, so a single polar test covers both the five
     * main channels and the branches without storing every block coordinate.
     * The test is only used for the server-authoritative burn; the visual cells
     * are separate displays built by the runtime from the same radius/channel
     * distribution.</p>
     */
    public static boolean onForgeSurface(Phase phase, double dx, double dz, double feetAboveFloor) {
        if (!forgeActive(phase)) return false;
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Double.isFinite(feetAboveFloor)) {
            return false;
        }
        if (feetAboveFloor < -0.3D || feetAboveFloor > 0.4D) return false;
        double radius = Math.hypot(dx, dz);
        if (radius < 2.4D || radius > forgeRadius(phase)) return false;
        // Five radial channels, each about three blocks wide. The branches sit
        // between them and are narrower; the polar test keeps both readable.
        for (int channel = 0; channel < FORGE_CHANNELS; channel++) {
            double angle = Math.PI * 2.0D * channel / FORGE_CHANNELS;
            double along = dx * Math.cos(angle) + dz * Math.sin(angle);
            double across = Math.abs(-dx * Math.sin(angle) + dz * Math.cos(angle));
            if (along > 0 && across <= 1.6D) return true;
        }
        for (int branch = 0; branch < FORGE_BRANCHES; branch++) {
            double angle = Math.PI * 2.0D * branch / FORGE_BRANCHES + Math.PI / FORGE_BRANCHES;
            double along = dx * Math.cos(angle) + dz * Math.sin(angle);
            double across = Math.abs(-dx * Math.sin(angle) + dz * Math.cos(angle));
            if (along > 0 && across <= 0.9D) return true;
        }
        return false;
    }

    /**
     * The four muzzle positions for a tower centred at {@code centre}.
     *
     * <p>Returned as {dx, dz} pairs so the runtime can place the display
     * barrels and the projectile origins from one table. The deck is square, so
     * the four sides are the cardinal directions.</p>
     */
    public static double[][] cannonOffsets() {
        return new double[][]{
                { CANNON_MUZZLE_OFFSET, 0.0D },
                { -CANNON_MUZZLE_OFFSET, 0.0D },
                { 0.0D, CANNON_MUZZLE_OFFSET },
                { 0.0D, -CANNON_MUZZLE_OFFSET }
        };
    }

    /** Vertical start of a tier, in blocks above the tower base. */
    public static double tierBottom(Tier tier) {
        return switch (tier) {
            case FORGE -> 0.0D;
            case CONSTRUCTION -> FORGE_TOP;
            case CANNON -> CONSTRUCTION_TOP;
            case PLATFORM -> PLATFORM_BOTTOM;
        };
    }

    /** Vertical end of a tier, in blocks above the tower base. */
    public static double tierTop(Tier tier) {
        return switch (tier) {
            case FORGE -> FORGE_TOP;
            case CONSTRUCTION -> CONSTRUCTION_TOP;
            case CANNON -> CANNON_TOP;
            case PLATFORM -> RiftRamPolicy.FINAL_PILLAR_HEIGHT;
        };
    }

    /** Height of a tier, in blocks. */
    public static double tierHeight(Tier tier) {
        return tierTop(tier) - tierBottom(tier);
    }
}
