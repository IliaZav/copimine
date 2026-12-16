package me.copimine.endevent.runtime;

import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.RiftRamSwarmPolicy;
import me.copimine.endevent.domain.RamMovingEarthquakePolicy;
import me.copimine.endevent.domain.RiftRamRecoveryPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.ArrowKind;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Movement;
import me.copimine.endevent.domain.WaveSixForgePolicy;
import me.copimine.endevent.domain.WaveSixTowerPolicy;
import me.copimine.endevent.domain.WaveSixApproachPolicy;
import me.copimine.endevent.domain.WaveSixApproachPolicy.Column;
import org.bukkit.*;
import me.copimine.endevent.runtime.compat.Attribute;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/**
 * One generation's Wave 6.
 *
 * <p>No independent scheduled tasks, and no direct terrain writes: the pillar is
 * solid through a host-owned, crash-safe journaled collider
 * ({@link Host#placePillarCollider} / {@link Host#clearPillarCollider}), so the
 * encounter never touches world blocks itself.</p>
 */
public final class RiftRamEncounter {
    public enum ForgeProgress { IN_PROGRESS, COMPLETE, FAILED }
    public interface Host {
        boolean active();
        default void footfall(Ravager actor, Location origin, boolean finale) {}
        default void pose(Ravager actor,String pose,int durationTicks) { }
        default void pose(Skeleton actor, String pose, int durationTicks) { }
        default void abilitySound(Ravager actor,String cue) { }
        List<Player> players();
        default int scalePlayers() { return players().size(); }
        Location core();
        int floorY();
        boolean inArena(Location location);
        void own(Entity entity, boolean combat);
        default void ownSwarm(Mob actor) { own(actor, true); }
        boolean owns(Entity entity);
        boolean damage(Ravager source, Player player, double amount);
        /** Damages a player from an event-owned actor that is not the Ram. */
        boolean damage(LivingEntity source, Player player, double amount);
        /** Spawns a visible, event-owned modelled arrow and returns its handle. */
        Arrow spawnBoneArrow(Location origin, Vector direction, double speed, double damage);
        /**
         * Called after shooter attribution, before a real arrow enters the shared
         * flight controller. The kind is explicit: the §6.7 arrow types must not
         * be inferred from a damage threshold.
         */
        default boolean beginHail(int count) { return true; }
        default void endHail() { }
        default boolean prepareBoneArrow(Arrow arrow, ArrowKind kind) { return true; }
        default boolean canLaunchBoneArrow(Location origin) { return true; }
        /**
         * Build the active pillar's real, journaled collider.
         *
         * <p>The encounter never writes terrain itself: the host owns the world
         * and the crash-safe journal, so this callback both places the solid
         * volume and guarantees it is restored.
         */
        default boolean placePillarCollider(Location centre, int halfWidth, int height) { return true; }
        /** Restore every pillar collider cell this encounter placed. */
        default boolean clearPillarCollider() { return true; }
        /**
         * Whether the exact collider volume is free of living bodies.
         *
         * <p>Block passability alone is not enough: a player standing where the
         * column will be journaled would be entombed. The host owns entity
         * lookups, so admission delegates the AABB test to it.</p>
         */
        default boolean volumeFree(Location centre, int halfWidth, int height) { return true; }
        boolean swarmVolumeFree(Location site, double width, double height);
        /**
         * Place one defensive structure as real, journaled blocks (§6.5).
         * Returns a batch id, or a negative value when the site is refused.
         */
        default int placeStructure(List<int[]> cells, List<String> materials) { return -1; }
        /** Restore one structure's real blocks; false means the restore is pending. */
        default boolean clearStructure(int batchId) { return false; }
        boolean ownsStructureCollider(int batchId, World world, int[] cell);
        /**
         * Place the §6.6 forge lava network as real, journaled blocks.
         * Returns a batch id, or a negative value when no cell could be proven
         * safe. A refused cell is skipped; a refused site is reported.
         */
        default int placeForgeTerrain(List<int[]> cells, List<String> materials) { return -1; }
        default boolean ownsForgeLava(int batchId, World world, int x, int z) { return false; }
        default ForgeProgress advanceForgeTerrain(int batchId) { return ForgeProgress.COMPLETE; }
        default ForgeProgress coolForgeTerrain(int batchId) {
            return clearForgeTerrain(batchId) ? ForgeProgress.COMPLETE : ForgeProgress.IN_PROGRESS;
        }
        /** Restore the forge relief; false means the restore is still pending. */
        default boolean clearForgeTerrain(int batchId) { return false; }
        int particleBudget();
        void remove(Entity entity);
        /** Moves an owned entity through the internal permit path; reports refusal. */
        boolean move(Entity entity, Location destination);
        void fail(String reason);
        void visualsChanged();
        boolean checkpoint();
        /** Diagnostic breadcrumb; probes and the production host may ignore it. */
        default void log(String message) { }
    }
    private boolean chargeMissed;

    private enum Action { AWAKENING, CHASE, CHARGE_WARNING, CHARGE, STUN, BARRIER_HIT, TRAMPLE_WARN, TRAMPLE, RECOVER, DEAD }
    private static final int BARRIER_HIT_RECOVERY_TICKS = 32;
    private record PlateSocket(String model, Vector offset, Vector3f size) {}
    private static final List<PlateSocket> PLATE_SOCKETS = List.of(
            new PlateSocket("pauldron", new Vector(-1.35D, 2.2D, .3D), new Vector3f(.55F, 1.75F, 2.35F)),
            new PlateSocket("pauldron", new Vector(1.35D, 2.2D, .3D), new Vector3f(.55F, 1.75F, 2.35F)),
            new PlateSocket("keel", new Vector(0D, 3.12D, .1D), new Vector3f(2.15F, .55F, 2.15F)),
            new PlateSocket("bracer", new Vector(-1.0D, 1.0D, -.8D), new Vector3f(.55F, .95F, .75F)),
            new PlateSocket("bracer", new Vector(1.0D, 1.0D, -.8D), new Vector3f(.55F, .95F, .75F)),
            new PlateSocket("greave", new Vector(-1.0D, .9D, .85D), new Vector3f(.55F, .95F, .75F)),
            new PlateSocket("greave", new Vector(1.0D, .9D, .85D), new Vector3f(.55F, .95F, .75F)));
    private record PillarLayer(Material material, double x, double y, double z,
                               Vector3f scale, boolean luminous) {}
    /** {@code plate} marks a forged plate torn from the body, not a stone shard. */
    private record Debris(Display display, Location start, Vector velocity, int born, boolean plate) {}
    private record StoneArc(Location origin, Location landing) {
        Location at(double progress) {
            Vector displacement = landing.toVector().subtract(origin.toVector());
            return origin.clone().add(displacement.multiply(progress))
                    .add(0, 10D * progress * (1D - progress), 0);
        }
    }
    private record FlyingStone(StoneArc arc, BlockDisplay body) {}
    /** One visible cannon core in flight, with its locked landing point. */
    private record CannonCore(StoneArc arc, BlockDisplay body, Location landing) {}
    /** A fired cannon core that has already been paid for this volley. */
    private record CannonWarning(Location landing, int cannon) {}
    /** A short muzzle kick after a cannon fired. */
    private record Recoil(BlockDisplay body, Location origin, Vector outward, int born) {}
    /** One construction-yard structure: a wall or an auxiliary tower. */
    private static final class Construction {
        /** Host batch id owning the real blocks; negative while nothing was placed. */
        final int batchId;
        final Location centre;
        final List<int[]> cells;
        final boolean wall;
        final int born;
        final int slot;
        /** Set when the host refused a restore; the ownership is retried. */
        boolean retirePending;
        Construction(int batchId, Location centre, List<int[]> cells, boolean wall, int born, int slot) {
            this.batchId = batchId;
            this.centre = centre;
            this.cells = List.copyOf(cells);
            this.wall = wall;
            this.born = born;
            this.slot = slot;
        }
    }
    private static final int CANNON_WARNING_TICKS = WaveSixTowerPolicy.CANNON_WARNING_TICKS;
    private static final int CANNON_FLIGHT_TICKS = WaveSixTowerPolicy.CANNON_FLIGHT_TICKS;
    private static final int STONE_WARNING_TICKS = 24;
    private static final int STONE_FLIGHT_TICKS = 30;
    private int nextStoneBarrageTick;
    private int stoneBarrageStarted;
    private final List<StoneArc> stoneWarnings = new ArrayList<>(6);
    private final List<FlyingStone> flyingStones = new ArrayList<>(3);
    private final Set<UUID> stoneBarrageVictims = new HashSet<>();
    /** Main-tower cannon deck. */
    private int nextCannonTick, cannonVolleyStarted = -1;
    private final List<CannonWarning> cannonWarnings = new ArrayList<>(WaveSixTowerPolicy.CANNON_COUNT);
    private final List<CannonCore> cannonCores = new ArrayList<>(WaveSixTowerPolicy.CANNON_COUNT);
    private final List<Recoil> cannonRecoils = new ArrayList<>(WaveSixTowerPolicy.CANNON_COUNT);
    private final Set<UUID> cannonVictims = new HashSet<>();
    /** Main-tower construction yard. */
    private int nextBuildTick, structureSerial;
    private final List<Construction> structures = new ArrayList<>(WaveSixTowerPolicy.MAX_STRUCTURES);
    /** Announced construction site; blocks are only written when it matures. */
    private BuildRequest pendingBuild;
    private final List<BlockDisplay> risingMasonry = new ArrayList<>();
    /** Single tower planner: one action at a time (cannons, yard, forge). */
    private int nextTowerActionTick, towerActionSlot;
    /** Main-tower forge relief: the phase whose real trench network is live. */
    private WaveSixTowerPolicy.Phase forgePhase;
    private List<WaveSixForgePolicy.Cell> forgePlan = List.of();
    /**
     * The phase whose blocks are actually installed in the world.
     *
     * <p>{@link #forgePhase} is announced one carve-warning earlier, so it must
     * never drive burn effects: for those two seconds the old relief (or none)
     * is still in the floor, and a new mask would burn a dry surface.</p>
     */
    private WaveSixTowerPolicy.Phase forgeInstalledPhase;
    private int forgeEscapeStarted = -1;
    private WaveSixTowerPolicy.Phase forgeApplyingPhase;
    /** Host batch owning the real lava blocks; negative while nothing is carved. */
    private int forgeBatchId = -1;
    /** Tick at which the announced floor gives way, or -1 while idle. */
    private int forgeApplyAt = -1;
    /** A failed restore keeps the batch owned; retry it on later ticks. */
    private boolean forgeRestorePending;
    private int forgeRestoreRetryAt = -1;
    private int forgeRestoreFailures;
    private int forgeAttempts;
    private int forgeTelegraphBeat;
    private record SpireCast(WaveSixPillarSkeletonPolicy.Ability ability, UUID target,
                             Location locked, int releaseTick) { }

    /** One scheduled volley of the sky hail: a fixed area and release time. */
    private static final class HailVolley {
        final Location centre;
        final double[][] offsets;
        final int releaseTick;
        final int volley;
        final Set<UUID> hits = new HashSet<>();
        final List<Arrow> arrows = new ArrayList<>();
        boolean released;
        HailVolley(Location centre, double[][] offsets, int releaseTick, int volley) {
            this.centre = centre;
            this.offsets = offsets;
            this.releaseTick = releaseTick;
            this.volley = volley;
        }
    }

    /** One physical falling arrow and its bounded lifetime. */
    private record HailDrop(int expires, HailVolley volley, Arrow arrow) { }

    /** One heavy rupture bolt in flight; its AoE is applied on real impact. */
    private static final class RuptureBolt {
        final Arrow arrow;
        final int born;
        final Set<UUID> hits = new HashSet<>();
        RuptureBolt(Arrow arrow, int born) {
            this.arrow = arrow;
            this.born = born;
        }
    }
    private final Host host;
    private Ravager ram;
    private UUID persistentId;
    private Action action = Action.CHASE;
    private int tick, actionTick, lastCharge, lastStomp, impacts, nextPillarTick;
    /** Tick of the last chain break; drives the reaction of the remaining plates. */
    /**
     * Collisions already absorbed by the pillar that is currently standing.
     *
     * <p>Distinct from {@link #impacts}, which is the encounter-wide total that
     * drives the armour ladder and the boss bar. The final pillar survives two
     * collisions, so the runtime cannot retire the pillar just because the
     * global count moved.</p>
     */
    private int pillarImpacts;
    private boolean completed, closed, banked;
    private UUID target;
    private Vector direction;
    private Location pillar, chargeAim;
    private UUID chaseFocus;
    private int chaseFocusUntil;
    private UUID pillarId;
    /**
     * §2.4/§6: the siege opens with a bounded, readable awakening instead of an
     * instant spawn. Beat 1 is the ground rumble, beat 2 raises the first tower
     * beside the arrival point, beat 3 bolts on the armour and wakes the Ram. No
     * checkpoint is written until beat 3 completes, so a restart during the
     * four-second opening simply replays it; a half-awakened wave can never be
     * persisted and restored without its Ram.
     */
    private int awakenBeat;
    /** Reserved ground the Ram will erupt from; never the tower footprint. */
    private Location awakenSite;
    /** Next age (ticks since the opening began) that a refused pillar may retry at. */
    private int awakenRetryAt = AWAKENING_PILLAR_TICK;
    private int nextRamEmergenceAge;
    private final List<BlockDisplay> pillarDisplays = new ArrayList<>();
    private final Map<UUID,Location> pillarRestPositions = new HashMap<>();
    private final List<Debris> debris = new ArrayList<>();
    private final Set<UUID> chargeHits = new HashSet<>(), trampleHits = new HashSet<>(), trampleRoster = new HashSet<>();
    private record ChargeStun(UUID world, int endsAt) {}
    private final Map<UUID, ChargeStun> chargeStuns = new HashMap<>();
    /** Bounded multi-footfall state for the N23-P1-10 moving earthquake. */
    private int trampleBeats, trampleWarnedBeat = -1, trampleNextFrontBeat;
    /** Overlapping fronts; up to two are alive at the one-second cadence. */
    private final List<TrampleFront> trampleFronts = new ArrayList<>();
    private final Set<UUID> activeSwarm = new HashSet<>();
    private final Map<UUID, Mob> swarmActors = new HashMap<>();
    private final Map<UUID, Integer> swarmMissingSince = new HashMap<>();
    private static final int SWARM_RETRY_INTERVAL = 5;
    private static final int SWARM_RECOVERY_GRACE = 600;
    /** §2.4 siege opening: hard cap, and the two staged beats inside it. */
    private static final int AWAKENING_MAX_TICKS = 100;
    private static final int AWAKENING_PILLAR_TICK = 30;
    private static final int AWAKENING_RAM_TICK = 60;
    private static final NamespacedKey SWARM_SLOT = new NamespacedKey("copimineendevent", "ram_swarm_slot");
    private static final org.bukkit.persistence.PersistentDataType<String, String> SWARM_DATA =
            org.bukkit.persistence.PersistentDataType.STRING;
    private static final class SwarmRelease {
        final Location site;
        final int count;
        int admitted;
        int lastProgress = -1;
        int nextAttempt;

        SwarmRelease(Location site, int count, int admitted) {
            this.site = site;
            this.count = count;
            this.admitted = admitted;
        }
    }
    private final Map<Integer, SwarmRelease> swarmReleases = new TreeMap<>();
    private int scalePlayers;
    /**
     * The elite marksman that holds the final pillar.
     *
     * <p>This is the only skeleton-on-a-pillar mechanic in the event. It exists
     * for the duration of the final pillar only, and a survivor drops to the
     * arena floor when that pillar collapses so it can never be orphaned.</p>
     */
    private Skeleton pillarSkeleton;
    private UUID pillarSkeletonId;
    private UUID skeletonFocus;
    private int skeletonFocusUntil;
    private int skeletonLastTriple = -1, skeletonLastBone = -1, skeletonLastMove = -1, skeletonStep;
    private int skeletonLastLance = -1, skeletonNextCastTick;
    /** §6.7: last use of the sky hail and the rupture bolt. */
    private int skeletonLastHail = -1, skeletonLastRupture = -1;
    /** Set while the hail's second charge stage is being shown. */
    private boolean spireHailHeld;
    /** Scheduled falling volleys of the current sky hail. */
    private final List<HailVolley> hailVolleys = new ArrayList<>(WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS);
    /** Falling arrows that are already in the air, waiting for their landing. */
    private final List<HailDrop> hailDrops = new ArrayList<>(WaveSixPillarSkeletonPolicy.SKY_HAIL_MAX_ARROWS);
    /** Heavy rupture bolts currently in flight. */
    private final List<RuptureBolt> ruptureBolts = new ArrayList<>(2);
    private final List<Arrow> spireTripleArrows = new ArrayList<>(9);
    private SpireCast skeletonCast;
    private Movement skeletonMovement = Movement.PLATFORM;
    private Location skeletonPatrolGoal, skeletonMoveDestination;
    private boolean pillarSkeletonSpawned, pillarSkeletonDefeated, ramDefeated;
    private int skeletonFallStart;
    /** Consecutive {@link #raisePillar()} refusals; bounds the no-site deferral. */
    private int pillarRaiseFailures;
    /** How many 40-tick retries a refused pillar site may consume before failing. */
    private static final int MAX_PILLAR_RAISE_RETRIES = 10;
    /** A refused final emergence frame still has to settle onto the pillar top. */
    private boolean pillarSettlePending;
    /** The cracked pillar's barrier was cleared but not replaced; retry it. */
    private boolean pillarColliderPending;
    private int pillarDisplayFailures;

    public RiftRamEncounter(Host host) { this.host = host; }
    public UUID id() { return ram == null ? persistentId : ram.getUniqueId(); }

    /** A08/V7-86: the tower marksman UUID, so the host can tell its modes apart. */
    public UUID marksmanId() { return pillarSkeletonId; }

    /**
     * A08/V7-86: whether the marksman is still on the platform. On the platform
     * the host owns its position (patrol); the generic wave AI must not path it.
     */
    public boolean marksmanOnPlatform() {
        return pillarSkeleton != null && pillarSkeletonSpawned && !pillarSkeletonDefeated
                && skeletonMovement == Movement.PLATFORM;
    }
    public boolean isSpireHarbinger(UUID actor) { return actor != null && actor.equals(pillarSkeletonId); }
    public Movement spireMovement(Entity actor) {
        return actor != null && actor == pillarSkeleton && isSpireHarbinger(actor.getUniqueId())
                && !closed && host.active() && skeletonAlive() ? skeletonMovement : null;
    }

    /** A generic combat teleport token alone cannot move the marksman. */
    public boolean permitsSpireTeleport(Entity actor, Location destination) {
        return spireMovement(actor) != null && skeletonMoveDestination != null
                && sameSkeletonPosition(skeletonMoveDestination, destination, 1e-5D)
                && (skeletonMovement == Movement.PLATFORM ? onSkeletonPlatform(destination)
                        : drySkeletonLanding(destination));
    }
    public int impacts() { return impacts; }
    public boolean complete() { return completed; }
    /**
     * True once the encounter owns a running siege. The staged awakening counts:
     * the wave is legitimately live even though the Ram body appears on beat 3.
     * The wave-start gate uses this to distinguish "opened" from "failed to open".
     */
    public boolean ready() { return !closed && (action == Action.AWAKENING
            || (ramDefeated ? skeletonAlive() || hasPendingSwarms() || !activeSwarm.isEmpty()
            : ram != null && ram.isValid() && !ram.isDead())); }
    /**
     * True only while the staged opening runs. The Ram body does not exist yet,
     * so the boss bar is hidden instead of publishing an empty, misleading bar.
     */
    public boolean awakening() { return action == Action.AWAKENING; }
    /** Live body health, or zero when the actor is gone. Presentation only. */
    public double health() {
        return ram != null && ram.isValid() && !ram.isDead() ? Math.max(0.0D, ram.getHealth()) : 0.0D;
    }
    /** Authored maximum health, so the bar's fill is a true share of the real bar. */
    public double maximumHealth() {
        if (ram == null || !ram.isValid()) return 0.0D;
        return Math.max(1.0D, ram.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue());
    }

    public void start(int players) {
        if (ram != null || closed) throw new IllegalStateException("Rift Ram already started");
        scalePlayers = Math.max(1, players);
        Location core = host.core();
        if (core == null) { fail("no-core-anchor"); return; }
        // The opening reserves one legal site up front so the rumble, the tower
        // and the Ram all describe the same ground. A refused site still fails
        // with the same bounded reason the old instant spawn used.
        Location site = findSite(0, null);
        if (site == null) { fail("no-safe-ravager-site"); return; }
        try {
            awakenSite = site.clone();
            awakenBeat = 1;
            awakenRetryAt = AWAKENING_PILLAR_TICK;
            begin(Action.AWAKENING);
            // Beat 1 (§6.1 tell): the whole arena feels the siege arrive before
            // any actor exists. Dust and a low roar only; nothing can be hit.
            shakeDust(core, 90, 3.2D, .35D);
            shakeDust(site, 60, 2.4D, .30D);
            core.getWorld().playSound(core, Sound.ENTITY_RAVAGER_ROAR, 2.2f, .42f);
            core.getWorld().playSound(core, Sound.BLOCK_DEEPSLATE_BREAK, 2.0f, .48f);
            core.getWorld().playSound(core, Sound.BLOCK_ANVIL_LAND, 1.2f, .38f);
            host.visualsChanged();
            host.log("RIFT_RAM_AWAKENING beat=1 site=" + site.getBlockX() + ","
                    + site.getBlockY() + "," + site.getBlockZ());
            // No checkpoint here: the awakening is replayable and only beat 3
            // commits a state that a restart may rehydrate.
        } catch (RuntimeException failure) { fail("spawn-failed:" + failure.getClass().getSimpleName()); }
    }

    /**
     * Bounded staged siege opening (§2.4, §6.1). At most 100 ticks: the tension
     * must be readable, never a hidden wait, and a refused pillar site counts
     * against the same budget instead of hanging the wave.
     */
    private void tickAwakening(List<Player> players) {
        // The budget is absolute: retries consume the same 100 ticks instead of
        // restarting the clock, so a refusing site can only postpone, never hang.
        int age = tick - actionTick;
        if (age > AWAKENING_MAX_TICKS) {
            fail("awakening-exceeded-bound:" + age);
            return;
        }
        if (awakenBeat == 1 && age >= awakenRetryAt) {
            awakenBeat = 2;
            // A replayed opening (restart mid-awakening) has no reserved ground
            // yet, and a lost site must never reach spawnRam(null). Reacquire it
            // first, then keep the tower at least six blocks away from it.
            if (awakenSite == null) awakenSite = findSite(0, null);
            if (awakenSite == null) { fail("no-safe-ravager-site"); return; }
            // The tower and the Ram are two different anchors: the Ram's ground
            // is reserved, so the first tower is admitted at least six blocks
            // away. The old instant spawn built the tower at the Ram's feet.
            Location towerSite = findSite(impacts, awakenSite);
            if (towerSite == null || pillarId != null) {
                // No legal site in the opening: keep the same bounded retry
                // ladder as a normal pillar raise, inside the same budget.
                if (++pillarRaiseFailures > MAX_PILLAR_RAISE_RETRIES) {
                    fail("no-safe-first-pillar"); return;
                }
                awakenBeat = 1;
                awakenRetryAt = age + 20;
                return;
            }
            pillar = towerSite.clone();
            pillarId = UUID.randomUUID();
            pillarImpacts = 0;
            pillarSettlePending = false;
            pillarColliderPending = false;
            if (!buildPillar()) {
                clearPillar();
                if (++pillarRaiseFailures > MAX_PILLAR_RAISE_RETRIES) {
                    fail("no-safe-first-pillar"); return;
                }
                awakenBeat = 1;
                awakenRetryAt = age + 20;
                return;
            }
            pillarRaiseFailures = 0;
            wakeDust(towerSite, 40, 2.0D);
            host.log("RIFT_RAM_AWAKENING beat=2 tower=" + towerSite.getBlockX() + ","
                    + towerSite.getBlockY() + "," + towerSite.getBlockZ());
            return;
        }
        if (awakenBeat == 2 && age >= Math.max(nextRamEmergenceAge,
                Math.max(AWAKENING_RAM_TICK, awakenRetryAt + 20))) {
            if (awakenSite == null) { fail("no-safe-ravager-site"); return; }
            if (!pillarSiteSafe(awakenSite, 0)) {
                Location alternate = findSite(0, pillar);
                nextRamEmergenceAge = age + 10;
                if (alternate != null) {
                    awakenSite = alternate;
                    shakeDust(awakenSite, 55, 2.4D, .35D);
                }
                return;
            }
            awakenBeat = 3;
            if (!spawnRam(awakenSite)) return;
            Location at = ram.getLocation();
            shakeDust(at, 70, 2.6D, .45D);
            at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_ROAR, 2.6f, .55f);
            at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_STEP, 2.4f, .5f);
            lastCharge = tick;
            lastStomp = tick;
            nextStoneBarrageTick = Math.max(nextStoneBarrageTick, tick + 60);
            nextCannonTick = Math.max(nextCannonTick, tick + 35);
            nextBuildTick = Math.max(nextBuildTick, tick + 45);
            // Leave the opening state before writing the checkpoint: a snapshot
            // that says "awakening" must never also contain a live Ram.
            begin(Action.CHASE);
            // The state a restart may legally rehydrate exists only now: Ram,
            // armour and the first tower are all real.
            if (!host.checkpoint()) { fail("initial-checkpoint-failed"); return; }
            host.visualsChanged();
            host.log("RIFT_RAM_AWAKENING beat=3 ram=" + ram.getUniqueId()
                    + " health=" + (int) ram.getHealth() + "/" + (int) ram.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue());
        }
    }

    /** Spawns the one official Ravager on the reserved site (§6.2). */
    private boolean spawnRam(Location site) {
        try {
            ram = site.getWorld().spawn(site, Ravager.class, entity -> {
                entity.setPersistent(true);
                entity.setRemoveWhenFarAway(false);
                entity.setCustomName("Таран Разлома");
                entity.setCustomNameVisible(false);
                entity.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(RiftRamPolicy.healthForPlayers(scalePlayers));
                entity.getAttribute(Attribute.GENERIC_SCALE).setBaseValue(RiftRamPolicy.BOSS_SCALE);
                entity.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE).setBaseValue(RiftRamPolicy.MELEE_DAMAGE);
                entity.setHealth(RiftRamPolicy.healthForPlayers(scalePlayers));
            });
            host.own(ram, true);
            persistentId = ram.getUniqueId();
            return true;
        } catch (RuntimeException failure) {
            fail("spawn-failed:" + failure.getClass().getSimpleName());
            return false;
        }
    }

    /** Dust that every nearby participant sees, matching the file's own particle rule. */
    private void shakeDust(Location at, int count, double spread, double height) {
        dust(at, count, spread, height);
        for (Player viewer : host.players()) {
            if (!viewer.getWorld().equals(at.getWorld())) continue;
            if (viewer.getLocation().distanceSquared(at) >= 48 * 48) continue;
            viewer.playSound(at, Sound.ENTITY_RAVAGER_ROAR, 1.1f, .4f);
        }
    }

    private void wakeDust(Location at, int count, double spread) {
        dust(at, count, spread, .25D);
        at.getWorld().playSound(at, Sound.BLOCK_DEEPSLATE_PLACE, 2.1f, .4f);
        at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_STEP, 1.8f, .55f);
    }

    /** Deterministic, bounded search; all occupied volume and floor cells must be safe. */
    private Location findSite(int acceptedImpacts, Location avoid) {
        Location core = host.core();
        if (core == null) return null;
        // The layout angle is keyed to the pillar being raised, while the
        // admitted volume must use the SAME impact count as the collider that
        // buildPillar() will journal.
        int ordinal = acceptedImpacts + 1;
        for (int i=0;i<32;i++) {
            double angle = (ordinal * 2.399963 + i * Math.PI / 16);
            double radius = 10 + i % 3 * 2;
            Location candidate = new Location(core.getWorld(), core.getBlockX()+.5+Math.cos(angle)*radius,
                    host.floorY()+1,core.getBlockZ()+.5+Math.sin(angle)*radius);
            if (avoid != null && candidate.distanceSquared(avoid)<36) continue;
            if (pillarSiteSafe(candidate, acceptedImpacts)) return candidate;
        }
        return null;
    }

    /**
     * Admits the exact volume the host will journal, not a 3x3x4 guess.
     *
     * <p>The old probe checked the ordinary pillar footprint for every site,
     * while the final monument is seven blocks wide and seventeen tall. That
     * let a "safe" site place a real barrier inside a player, over an obstacle
     * or across a chunk border. The dimensions come from {@link RiftRamPolicy},
     * so admission, the journal and the visible model can never disagree.</p>
     */
    private boolean pillarSiteSafe(Location at, int acceptedImpacts) {
        if (at == null || at.getWorld() == null || !host.inArena(at)) return false;
        World world = at.getWorld();
        int halfWidth = RiftRamPolicy.pillarColliderHalfWidth(acceptedImpacts);
        int height = RiftRamPolicy.pillarColliderHeight(acceptedImpacts);
        int minX = (int) Math.floor(at.getX() - halfWidth);
        int maxX = (int) Math.floor(at.getX() + halfWidth) - 1;
        int minZ = (int) Math.floor(at.getZ() - halfWidth);
        int maxZ = (int) Math.floor(at.getZ() + halfWidth) - 1;
        if (maxX < minX) maxX = minX;
        if (maxZ < minZ) maxZ = minZ;
        int baseY = at.getBlockY();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // Every column must be loaded; a tower straddling a chunk edge
                // may not be reserved half in an unavailable chunk.
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
                if (!host.inArena(new Location(world, x + .5, baseY, z + .5))) return false;
                Block floor = world.getBlockAt(x, baseY - 1, z);
                if (!floor.getType().isSolid() || floor.isLiquid()
                        || floor.getState() instanceof TileState) return false;
                for (int y = baseY; y < baseY + height; y++) {
                    Block cell = world.getBlockAt(x, y, z);
                    if (!cell.isPassable() || cell.isLiquid()
                            || cell.getState() instanceof TileState) return false;
                }
            }
        }
        // Blocks alone are not enough: a player standing where the
        // column will be journaled would be entombed. The host owns entity
        // lookups, so admission delegates the AABB test to it.
        return host.volumeFree(at, halfWidth, height);
    }

    /** Test a feet-relative body against the current floor and a proposed mutation. */
    private boolean movementVolumeOpen(Location at, BoundingBox body, Set<Column> blocked) {
        if (at == null || at.getWorld() == null || !host.inArena(at)) return false;
        World world = at.getWorld();
        BoundingBox moved = body.clone().shift(at.getX(), at.getY(), at.getZ());
        int baseY = (int) Math.floor(moved.getMinY() + 1e-6D);
        int topY = (int) Math.floor(moved.getMaxY() - 1e-6D);
        if (baseY <= world.getMinHeight() || topY >= world.getMaxHeight()) return false;
        int maxX = (int) Math.floor(moved.getMaxX() - 1e-6D);
        int maxZ = (int) Math.floor(moved.getMaxZ() - 1e-6D);
        for (int x = (int) Math.floor(moved.getMinX() + 1e-6D); x <= maxX; x++) {
            for (int z = (int) Math.floor(moved.getMinZ() + 1e-6D); z <= maxZ; z++) {
                if (!blocked.isEmpty() && blocked.contains(new Column(x, z))) return false;
                if (!world.isChunkLoaded(x >> 4, z >> 4)
                        || !world.getBlockAt(x, baseY - 1, z).getType().isSolid()) return false;
                for (int y = baseY; y <= topY; y++) {
                    Location point = new Location(world, x + .5D, y, z + .5D);
                    if (!host.inArena(point)) return false;
                    Block block = point.getBlock();
                    if (!block.isPassable() || block.isLiquid()) return false;
                }
            }
        }
        return true;
    }

    private static BoundingBox bodyAtFeet(LivingEntity actor, Location feet) {
        return actor.getBoundingBox().shift(-feet.getX(), -feet.getY(), -feet.getZ());
    }

    private boolean walkLineOpen(Location from, Location to, BoundingBox body, Set<Column> blocked) {
        int samples = Math.max(1, (int) Math.ceil(from.distance(to) / .4D));
        Vector step = to.toVector().subtract(from.toVector()).multiply(1D / samples);
        Location sample = from.clone();
        if (!movementVolumeOpen(sample, body, blocked)) return false;
        for (int i = 0; i < samples; i++) {
            if (!movementVolumeOpen(sample.add(step), body, blocked)) return false;
        }
        return true;
    }

    private Location approachPoint(Column column) {
        return new Location(pillar.getWorld(), column.x() + .5D, host.floorY() + 1D, column.z() + .5D);
    }

    /** Prove a connected approach, a turning pocket, and a straight charge into the live collider. */
    private Set<Column> blockedColumns(List<int[]> proposedCells) {
        Set<Column> blocked = new HashSet<>();
        for (int[] cell : proposedCells) blocked.add(new Column(cell[0], cell[2]));
        return blocked;
    }

    private record ChargeLane(Location lure, Location lip, Location left, Location right) {}

    private Set<Column> drySiegeRoutes(Set<Column> blocked, Location construction) {
        if (pillar == null || ram == null || !ram.isValid() || ram.isDead()) return Set.of();
        Location feet = ram.getLocation();
        BoundingBox body = bodyAtFeet(ram, feet);
        Map<Column, ChargeLane> lures = new LinkedHashMap<>();
        for (int bearing = 0; bearing < 12; bearing++) {
            double angle = bearing * Math.PI / 6D;
            double x = Math.cos(angle), z = Math.sin(angle);
            Column start = new Column((int) Math.floor(pillar.getX() + 17D * x),
                    (int) Math.floor(pillar.getZ() + 17D * z));
            Location lure = approachPoint(start);
            Location aim = pillar.clone();
            aim.setY(lure.getY());
            BoundingBox atLure = body.clone().shift(lure.getX(), lure.getY(), lure.getZ());
            double contact = pillarChargeEntry(lure, aim, atLure);
            if (contact <= 0D) continue;
            Vector charging = aim.toVector().subtract(lure.toVector());
            double run = contact * charging.length();
            if (run < 8D) continue;
            Location lip = lure.clone().add(charging.normalize().multiply(run - .025D));
            Location turnLeft = lure.clone().add(-z * 1.25D, 0D, x * 1.25D);
            Location turnRight = lure.clone().add(z * 1.25D, 0D, -x * 1.25D);
            if (walkLineOpen(turnLeft, turnRight, body, blocked)
                    && walkLineOpen(lure, lip, body, blocked)) {
                lures.put(start, new ChargeLane(lure, lip, turnLeft, turnRight));
            }
        }
        List<Column> ramRoute = siegeRoute(ram, feet, body, blocked, List.copyOf(lures.keySet()));
        if (ramRoute.isEmpty()) return Set.of();
        Column rally = ramRoute.getLast();
        List<Column> escape = List.of(rally);
        Set<Column> reserved = new HashSet<>();
        reserveRouteFloor(reserved, ramRoute, feet, body);
        ChargeLane lane = lures.get(rally);
        reserveLineFloor(reserved, lane.lure(), lane.lip(), body);
        reserveLineFloor(reserved, lane.left(), lane.right(), body);
        for (Player player : host.players()) {
            if (player == null || player.isDead() || !pillar.getWorld().equals(player.getWorld())) continue;
            Location at = player.getLocation();
            if (construction != null && at.distanceSquared(construction) > 12D * 12D) continue;
            BoundingBox playerBody = bodyAtFeet(player, at);
            List<Column> route = siegeRoute(player, at, playerBody, blocked, escape);
            if (route.isEmpty()) return Set.of();
            reserveRouteFloor(reserved, route, at, playerBody);
        }
        return reserved;
    }

    private List<Column> siegeRoute(LivingEntity actor, Location feet, BoundingBox body,
                                      Set<Column> blocked, List<Column> lures) {
        if (!pillar.getWorld().equals(actor.getWorld()) || lures.isEmpty()) return List.of();
        Column start = new Column(feet.getBlockX(), feet.getBlockZ());
        Location projected = feet.clone();
        projected.setY(host.floorY() + 1D);
        if (!walkLineOpen(projected, approachPoint(start), body, blocked)) return List.of();
        Map<Column, Boolean> visited = new HashMap<>();
        return WaveSixApproachPolicy.route(start, lures, column -> visited.computeIfAbsent(column,
                key -> movementVolumeOpen(approachPoint(key), body, blocked)));
    }

    private void reserveRouteFloor(Set<Column> reserved, List<Column> route, Location feet, BoundingBox body) {
        Location projected = feet.clone();
        projected.setY(host.floorY() + 1D);
        reserveLineFloor(reserved, projected, approachPoint(route.getFirst()), body);
        for (Column column : route) reserveBodyFloor(reserved, approachPoint(column), body);
    }

    private static void reserveLineFloor(Set<Column> reserved, Location from, Location to, BoundingBox body) {
        int samples = Math.max(1, (int) Math.ceil(from.distance(to) / .4D));
        Vector step = to.toVector().subtract(from.toVector()).multiply(1D / samples);
        Location sample = from.clone();
        reserveBodyFloor(reserved, sample, body);
        for (int index = 0; index < samples; index++) reserveBodyFloor(reserved, sample.add(step), body);
    }

    private static void reserveBodyFloor(Set<Column> reserved, Location at, BoundingBox body) {
        int maxX = (int) Math.floor(at.getX() + body.getMaxX() - 1e-6D);
        int maxZ = (int) Math.floor(at.getZ() + body.getMaxZ() - 1e-6D);
        for (int x = (int) Math.floor(at.getX() + body.getMinX() + 1e-6D); x <= maxX; x++) {
            for (int z = (int) Math.floor(at.getZ() + body.getMinZ() + 1e-6D); z <= maxZ; z++) {
                reserved.add(new Column(x, z));
            }
        }
    }

    private BlockDisplay block(Location at, Material material, Vector3f size) {
        BlockDisplay display = at.getWorld().spawn(at, BlockDisplay.class, entity -> {
            entity.setBlock(material.createBlockData());
            entity.setPersistent(false);
            entity.setInvulnerable(true);
            entity.setGravity(false);
            entity.setInterpolationDuration(2);
            entity.setTeleportDuration(1);
            entity.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),size,new Quaternionf()));
        });
        if (display == null || !display.isValid()) throw new IllegalStateException("display-spawn-refused");
        try {
            host.own(display, false);
            return display;
        } catch (RuntimeException failedRegistration) {
            host.remove(display);
            throw failedRegistration;
        }
    }

    /** The signed stage drives attached plates. Only the detached piece has a server entity. */
    private void shedArmorPlate() {
        PlateSocket socket = PLATE_SOCKETS.get(impacts - 1);
        double yaw = Math.toRadians(ram.getLocation().getYaw());
        Location at = plateWorldLocation(socket.offset(), yaw);
        at.setYaw(ram.getLocation().getYaw());
        at.setPitch(0F);
        at.getWorld().playSound(at, Sound.BLOCK_ANVIL_BREAK, 1.7F, .68F);
        dust(at, 14, .3D, .25D);
        if (debris.size() >= RiftRamPolicy.PLATE_DEBRIS_CAP) return;
        RiftRamPolicy.PlateDirection outward = RiftRamPolicy.plateOutward(impacts);
        double outwardX = outward.x() * Math.cos(yaw) - outward.z() * Math.sin(yaw);
        double outwardZ = outward.x() * Math.sin(yaw) + outward.z() * Math.cos(yaw);
        RiftRamPolicy.PlateVelocity velocity = RiftRamPolicy.shedPlateVelocity(outwardX, outwardZ,
                direction == null ? 0D : direction.getX(), direction == null ? 0D : direction.getZ(),
                RiftRamPolicy.chargeSpeed(impacts - 1));
        ItemDisplay display = null;
        try {
            ItemStack item = new ItemStack(Material.NETHERITE_SCRAP);
            // setItemModel is 26.3-only; the migration gate links this class against the
            // legacy 1.21.1 API, so route through the reflective compat shim. On the 26.3
            // server the method is present and the plate renders; on the legacy compile it
            // is a no-op and the numeric custom-model-data identity still applies.
            item.editMeta(meta -> me.copimine.endevent.presentation.ItemPresentationComponents.setItemModel(
                    meta, new NamespacedKey("copimineclient", "ram_plate_" + socket.model())));
            display = at.getWorld().spawn(at, ItemDisplay.class, entity -> {
                entity.setItemStack(item);
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                entity.setPersistent(false);
                entity.setInvulnerable(true);
                entity.setGravity(false);
                entity.setInterpolationDuration(2);
                entity.setTeleportDuration(1);
                entity.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        socket.size(), new Quaternionf()));
            });
            if (display == null || !display.isValid()) throw new IllegalStateException("plate-display-refused");
            host.own(display, false);
            debris.add(new Debris(display, at, new Vector(velocity.x(), velocity.y(), velocity.z()), tick, true));
        } catch (RuntimeException refusedDisplay) {
            if (display != null) host.remove(display);
            host.log("RIFT_RAM_PLATE_REFUSED section=" + impacts);
        }
    }

    private boolean raisePillar() {
        if (!RiftRamPolicy.mayRaisePillar(impacts) || pillarId!=null) return false;
        Location site = findSite(impacts,ram.getLocation());
        if (site==null) return false;
        pillar = site;
        pillarId = UUID.randomUUID();
        pillarImpacts = 0;
        pillarSettlePending = false;
        pillarColliderPending = false;
        if (!buildPillar()) return false;
        // Only a new tower gets the ascent cue. Rebuilding displays on resume is silent.
        for (Player viewer : host.players()) {
            if (viewer.getWorld().equals(site.getWorld()) && viewer.getLocation().distanceSquared(site) < 48 * 48)
                viewer.playSound(site, "copimineclient:score/rise", org.bukkit.SoundCategory.BLOCKS,
                        .92F, .84F + .05F * RiftRamPolicy.pillarOrdinal(impacts));
        }
        return true;
    }

    private boolean buildPillar() {
        Location site = pillar;
        try {
            boolean finale = RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts));
            if (!rebuildPillarDisplays()) throw new IllegalStateException("pillar-display-refused");
            // A real solid volume, so the pillar is not just a picture. The host
            // journals it, so it is removed with the pillar and restored on a
            // crash; a refusal fails the wave rather than leaving a ghost tower.
            if (!host.placePillarCollider(site,
                    RiftRamPolicy.pillarColliderHalfWidth(impacts),
                    RiftRamPolicy.pillarColliderHeight(impacts)))
                throw new IllegalStateException("pillar-collider-refused");
            nextPillarTick = tick;
            nextStoneBarrageTick = tick + 80;
            nextCannonTick = tick + 50;
            nextBuildTick = tick + 60;
            structureSerial = 0;
            refreshForgeTerrain();
            if (finale) seedTowerDefences();
            site.getWorld().playSound(site,Sound.BLOCK_DEEPSLATE_PLACE, finale?2.4f:1.6f, finale?.35f:.5f);
            if (finale && !pillarSkeletonSpawned) {
                spawnPillarSkeleton();
                if (!skeletonAlive()) throw new IllegalStateException("final-skeleton-spawn-failed");
            }
            return true;
        } catch(RuntimeException failure) { clearPillar(); return false; }
    }

    private boolean rebuildPillarDisplays() {
        List<BlockDisplay> replacements = new ArrayList<>();
        try {
            for (PillarLayer layer : pillarShape()) {
                BlockDisplay display = block(layerOrigin(pillar, layer), layer.material(), layer.scale());
                replacements.add(display);
                if (layer.luminous()) display.setBrightness(new Display.Brightness(15, 10));
            }
        } catch (RuntimeException refusedDisplay) {
            replacements.forEach(host::remove);
            return false;
        }
        clearPillarDisplays();
        pillarDisplays.addAll(replacements);
        for (BlockDisplay display : replacements) {
            pillarRestPositions.put(display.getUniqueId(), display.getLocation().clone());
        }
        pillarDisplayFailures = 0;
        return true;
    }

    private boolean pillarDisplaysIntact() {
        int expected = pillarShape().size();
        return pillarDisplays.size() == expected && pillarDisplays.stream().allMatch(BlockDisplay::isValid);
    }

    private boolean repairPillarDisplays() {
        if (pillarDisplaysIntact() || rebuildPillarDisplays()) return true;
        if (pillarDisplays.stream().noneMatch(BlockDisplay::isValid) || ++pillarDisplayFailures >= 3) {
            suspendForRecovery("pillar-presentation-unavailable");
        }
        return false;
    }

    private void clearPillarDisplays() {
        for (BlockDisplay display : pillarDisplays) host.remove(display);
        pillarDisplays.clear();
        pillarRestPositions.clear();
    }

    private List<PillarLayer> pillarShape() {
        boolean finale = RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts));
        float shrink = RiftRamPolicy.pillarFootprintShrink(impacts);
        float height = (float) RiftRamPolicy.pillarSilhouetteHeight(impacts);
        float width = (finale ? RiftRamPolicy.FINAL_PILLAR_FOOTPRINT : RiftRamPolicy.PILLAR_FOOTPRINT) * shrink;
        float cap = (finale ? RiftRamPolicy.FINAL_PILLAR_CAP_WIDTH : RiftRamPolicy.PILLAR_CAP_WIDTH) * shrink;
        int cracks = finale ? RiftRamPolicy.finalPillarStage(impacts) : 0;
        WaveSixTowerPolicy.Phase phase = WaveSixTowerPolicy.phase(cracks);
        var layers = new ArrayList<PillarLayer>(finale ? 26 : 20);
        layers.add(pillarTier(Material.DEEPSLATE_TILES, width * 1.08F, 0, .36F, false));
        layers.add(pillarTier(Material.POLISHED_BLACKSTONE_BRICKS, width * .94F, .36D, .29F, false));
        // Four buttresses frame recessed panels. Their tops stay below the shooting deck.
        int ordinal = RiftRamPolicy.pillarOrdinal(impacts);
        Material inlay = finale ? (cracks == 0 ? Material.SHROOMLIGHT : Material.MAGMA_BLOCK)
                : switch (ordinal) {
                    case 1 -> Material.AMETHYST_BLOCK;
                    case 2 -> Material.CRYING_OBSIDIAN;
                    case 3 -> Material.GILDED_BLACKSTONE;
                    default -> Material.MAGMA_BLOCK;
                };
        float post = width * .135F;
        float reach = width * .418F;
        for (int face = 0; face < 4; face++) {
            double sx = face < 2 ? -1 : 1, sz = face % 2 == 0 ? -1 : 1;
            double x = sx * reach - post * .5D, z = sz * reach - post * .5D;
            layers.add(new PillarLayer(cracks > 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS
                    : Material.POLISHED_BLACKSTONE_BRICKS, x, .65D, z,
                    new Vector3f(post, height * .77F, post), false));
            layers.add(new PillarLayer(inlay, x, .65D + height * .77D, z,
                    new Vector3f(post, height * .064F, post), true));
            double dx = face == 0 ? -1 : face == 1 ? 1 : 0;
            double dz = face == 2 ? -1 : face == 3 ? 1 : 0;
            float w = (float) (width * (dx == 0 ? .112D : .055D));
            float depth = (float) (width * (dz == 0 ? .112D : .055D));
            layers.add(new PillarLayer(inlay, dx * width * (finale ? .35D : .39D) - w / 2,
                    height * .32D, dz * width * (finale ? .35D : .39D) - depth / 2,
                    new Vector3f(w, height * .255F, depth), true));
        }
        if (finale) {
            // §6.4: four readable levels, bottom to top. Each segment is its own
            // silhouette, material and brightness, so a disabled level is visible
            // from the floor instead of only being a counter on a boss bar.
            double scale = height / RiftRamPolicy.FINAL_PILLAR_HEIGHT;
            double forgeTop = WaveSixTowerPolicy.FORGE_TOP * scale;
            double yardTop = WaveSixTowerPolicy.CONSTRUCTION_TOP * scale;
            double deckTop = WaveSixTowerPolicy.CANNON_TOP * scale;
            // Forge: the wide, hot base. On the second collision the forge
            // releases its last spill and the shell reads as open magma.
            layers.add(pillarTier(phase == WaveSixTowerPolicy.Phase.WORKS_DOWN
                            ? Material.MAGMA_BLOCK : Material.OBSIDIAN,
                    width * .72F, .65D, (float) Math.max(.6D, forgeTop - .65D),
                    phase == WaveSixTowerPolicy.Phase.WORKS_DOWN));
            // Construction yard: scaffolding bands make it read as a workshop,
            // not a continuation of the forge. The bands survive the cannon
            // loss and disappear only when the yard itself is disabled.
            layers.add(pillarTier(phase == WaveSixTowerPolicy.Phase.WORKS_DOWN
                            || phase == WaveSixTowerPolicy.Phase.COLLAPSED
                            ? Material.CRACKED_DEEPSLATE_TILES
                            : cracks >= 1 ? Material.DEEPSLATE_TILES : Material.DEEPSLATE_BRICKS,
                    width * .68F, forgeTop, (float) Math.max(.6D, yardTop - forgeTop), false));
            if (WaveSixTowerPolicy.constructionActive(phase)) {
                layers.add(pillarTier(Material.DARK_OAK_PLANKS, width * .74F,
                        forgeTop + .12D, .14F, false));
                layers.add(pillarTier(Material.DARK_OAK_PLANKS, width * .74F,
                        yardTop - .26D, .14F, false));
            }
            // Cannon deck: a solid drum with four barrels. The first collision
            // destroys the deck, so its barrels are gone from the silhouette.
            layers.add(pillarTier(cracks >= 1 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS
                            : Material.POLISHED_DEEPSLATE,
                    width * .62F, yardTop, (float) Math.max(.6D, deckTop - yardTop),
                    false));
            if (WaveSixTowerPolicy.cannonsActive(phase)) {
                for (double[] offset : WaveSixTowerPolicy.cannonOffsets()) {
                    // Socket, tapered body, two raised bindings and a recessed luminous eye.
                    double y = WaveSixTowerPolicy.CANNON_MUZZLE_Y * scale;
                    for (int band = 0; band < 5; band++) {
                        Material stone = switch (band) {
                            case 0 -> Material.CHISELED_POLISHED_BLACKSTONE;
                            case 1 -> Material.DEEPSLATE_TILES;
                            case 2 -> Material.GILDED_BLACKSTONE;
                            case 3 -> Material.POLISHED_BLACKSTONE_BRICKS;
                            default -> Material.SHROOMLIGHT;
                        };
                        float size = switch (band) {
                            case 0 -> 2.15F; case 1 -> 1.27F; case 2 -> 1.73F; case 3 -> 1.58F; default -> .84F;
                        };
                        float length = switch (band) {
                            case 0 -> .92F; case 1 -> 2.10F; case 2 -> .32F; case 3 -> .43F; default -> .18F;
                        };
                        double shift = switch (band) {
                            case 0 -> -1.02; case 1 -> -.08; case 2 -> -.39; case 3 -> .82; default -> 1.06;
                        };
                        float w = offset[0] == 0 ? size : length;
                        float depth = offset[1] == 0 ? size : length;
                        layers.add(new PillarLayer(stone, offset[0]*scale + Math.signum(offset[0])*shift - w/2,
                                y-size/2, offset[1]*scale + Math.signum(offset[1])*shift - depth/2,
                                new Vector3f(w,size,depth), band == 4 || band == 2));
                    }
                }
            }
            // The marksman's platform: a real support column up to a wide deck,
            // then the crown. Without the column the deck would float above the
            // cannon drum, which is exactly the "loose stretched blocks" the
            // specification forbids.
            double platformDeckY = height - 1.5D;
            layers.add(pillarTier(Material.POLISHED_DEEPSLATE, width * .55F, deckTop,
                    (float) Math.max(.5D, platformDeckY - deckTop), false));
            layers.add(pillarTier(Material.CHISELED_POLISHED_BLACKSTONE, cap,
                    platformDeckY, .5F, false));
            layers.add(pillarTier(cracks >= 2 ? Material.SHROOMLIGHT : Material.GILDED_BLACKSTONE,
                    cap * .86F, platformDeckY + .5D,
                    (float) Math.max(.2D, height - (platformDeckY + .5D)), true));
            return layers;
        }
        layers.add(pillarTier(Material.OBSIDIAN, width * .78F, .65D, height - 1.35F, false));
        layers.add(pillarTier(Material.CHISELED_POLISHED_BLACKSTONE, cap, height - .70D, .38F, false));
        layers.add(pillarTier(Material.CRYING_OBSIDIAN, cap * .83F, height - .32D, .32F, true));
        layers.add(pillarTier(Material.CRYING_OBSIDIAN, width * .88F, height * .28D, .19F, true));
        layers.add(pillarTier(Material.AMETHYST_BLOCK, width * .86F, height * .63D, .22F, true));
        layers.add(pillarTier(Material.POLISHED_DEEPSLATE, width * .9F, height * .76D, .18F, false));
        return layers;
    }

    private static PillarLayer pillarTier(Material material, float width, double y, float height, boolean luminous) {
        return new PillarLayer(material, -width * .5D, y, -width * .5D,
                new Vector3f(width, height, width), luminous);
    }

    private static Location layerOrigin(Location site, PillarLayer layer) {
        return site.clone().add(layer.x(), layer.y(), layer.z());
    }

    public void tick() {
        if (closed || completed || !host.active()) return;
        try { advance(); }
        catch (RuntimeException failure) {
            // Keep the exact clause in the recovery reason: the previous message
            // only carried the exception class, so a live failure gave no clue
            // which of the many hardness guards tripped.
            String detail = failure.getMessage();
            fail("tick-exception:" + failure.getClass().getSimpleName()
                    + (detail == null || detail.isBlank() ? "" : ":" + detail));
        }
    }

    private void advance() {
        tick++;
        if (!chargeStuns.isEmpty()) chargeStuns.values().removeIf(stun -> stun.endsAt() <= tick);
        if(tick%20==0 && ram!=null && ram.isValid()) publishPose();
        List<Player> players = host.players();
        tickSwarms(players);
        if (closed || completed) return;
        if (ramDefeated) {
            retryPendingForgeRestore();
            if (closed || completed || !host.active()) return;
            if (!pillarSkeletonDefeated && !skeletonAlive()) {
                suspendForRecovery("final-skeleton-lost-without-death-receipt"); return;
            }
            tickPillarSkeleton(host.players());
            // Plates already in the air keep tumbling and expire; the armour
            // rig and pillar no longer update because the body is gone.
            updateDebris();
            return;
        }
        // §2.4 staged opening: beats 1–2 run before the Ram exists, so the
        // normal Ram guards, tower attacks and the health floor are all off.
        if (action == Action.AWAKENING) {
            tickAwakening(players);
            if (closed || completed) return;
            updateDisplays();
            return;
        }
        if (ram==null || !ram.isValid() || ram.isDead()) { fail("ravager-lost-without-death-receipt"); return; }
        if (pillarSkeletonSpawned && !pillarSkeletonDefeated && !skeletonAlive()) {
            suspendForRecovery("final-skeleton-lost-without-death-receipt"); return;
        }
        tickPillarSkeleton(players);
        if (closed) return;
        if (!host.inArena(ram.getLocation())) {
            if (rescueRamFromForge()) {
                if (forgeEscapeStarted < 0) forgeEscapeStarted = tick;
                if (tick - forgeEscapeStarted < 48) return;
            }
            fail("ravager-outside-arena");
            return;
        }
        forgeEscapeStarted = -1;
        if (tick % 20 == 0) refreshMissingDisplays();
        if (closed) return;
        tickTowerMechanisms(players);
        if (closed) return;
        enforceHealthFloor();
        updateDisplays();
        // A crack already cleared the live barrier before its replacement was
        // refused; reconcile that before other pillar gameplay resumes so the
        // standing pillar is never left without physical cover.
        if (pillarColliderPending && pillar != null && pillarDisplaysIntact()) {
            if (host.placePillarCollider(pillar,
                    RiftRamPolicy.pillarColliderHalfWidth(impacts),
                    RiftRamPolicy.pillarColliderHeight(impacts))) {
                pillarColliderPending = false;
            }
        }
        if (pillarId==null && RiftRamPolicy.mayRaisePillar(impacts) && tick>=nextPillarTick) {
            if(!raisePillar()) {
                // No safe site right now (a body in the way, terrain changed).
                // Defer instead of ending the encounter: the pillar is mandatory
                // for progress, so retry shortly rather than fail outright. A
                // permanently blocked site must not hang the wave forever, so the
                // retries are bounded and then fail with the exact impact index.
                nextPillarTick = tick + 40;
                if(++pillarRaiseFailures > MAX_PILLAR_RAISE_RETRIES) {
                    fail("no-safe-next-pillar:"+(impacts+1)+":retries="+pillarRaiseFailures);
                    return;
                }
            } else {
                pillarRaiseFailures = 0;
                if(!host.checkpoint()) { fail("pillar-checkpoint-failed"); return; }
            }
        }
        switch(action) {
            case AWAKENING -> { /* staged opening is handled before the Ram guards */ }
            case CHASE -> {
                ram.setAI(true);
                Player focus=players.stream().filter(p->p.getUniqueId().equals(chaseFocus)
                        && !p.isDead() && p.getWorld().equals(ram.getWorld())).findFirst().orElse(null);
                if (focus==null || tick>=chaseFocusUntil) {
                    focus=choosePursuitTarget(players);
                    chaseFocus=focus==null?null:focus.getUniqueId(); chaseFocusUntil=tick+60;
                }
                ram.setTarget(focus);
                if (!stoneWarnings.isEmpty() || !flyingStones.isEmpty()) {
                    tickStoneBarrage(players);
                    avoidPillar();
                    return;
                }
                if (focus == null) return;
                if (cannonVolleyStarted >= 0) {
                    avoidPillar();
                    return;
                }
                // The players' charge into the live tower advances the siege.
                // Give that window priority when both signature moves are ready.
                if (pillarId != null && !pillarColliderPending && tick - nextPillarTick >= 20
                        && tick - lastCharge >= RiftRamPolicy.chargeCooldownTicks(players.size())) {
                    target = focus.getUniqueId();
                    chargeAim = focus.getLocation().clone();
                    face(chargeAim);
                    begin(Action.CHARGE_WARNING);
                    hold();
                    ram.getWorld().playSound(ram.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.7F, .8F);
                } else if (RiftRamPolicy.mayStartStomp(RiftRamPolicy.State.CHASING, (long) tick * 50L,
                        (long) lastStomp * 50L, RiftRamPolicy.stompCooldownTicks(players.size()))) {
                    begin(Action.TRAMPLE_WARN);
                    hold();
                    ram.getWorld().playSound(ram.getLocation(), Sound.ENTITY_RAVAGER_STUNNED, 1.6F, .6F);
                } else {
                    if (tick%12==0 && !structures.isEmpty()) flankSiegeCover(focus);
                    tryStartStoneBarrage(focus, players);
                    avoidPillar();
                }
            }
            case CHARGE_WARNING -> {
                hold();
                Player focus=players.stream().filter(p->p.getUniqueId().equals(target)).findFirst().orElse(null);
                if(focus==null) { recover(); return; }
                // Commit the end of the windup so a player can dodge the
                // visible line without the Ram snapping its final facing after them.
                if (chargeAim==null || tick-actionTick < Math.max(1,RiftRamPolicy.chargeWindupTicks()-RiftRamPolicy.CHARGE_LOCK_TICKS))
                    chargeAim=focus.getLocation().clone();
                face(chargeAim);
                chargeTell(focus, tick-actionTick);
                if(tick-actionTick>=RiftRamPolicy.chargeWindupTicks()) {
                    double[] locked=RiftRamPolicy.lockChargeDirection(ram.getX(),ram.getY(),ram.getZ(),chargeAim.getX(),chargeAim.getY(),chargeAim.getZ());
                    if(locked==null) { recover(); return; }
                    direction=new Vector(locked[0],0,locked[1]); banked=false; chargeHits.clear(); begin(Action.CHARGE);
                }
            }
            case CHARGE -> charge(players);
            case STUN -> { hold(); if(tick-actionTick>=RiftRamPolicy.IMPACT_STUN_TICKS) begin(Action.CHASE); }
            case BARRIER_HIT -> { hold(); if (tick - actionTick >= BARRIER_HIT_RECOVERY_TICKS) begin(Action.CHASE); }
            case RECOVER -> { hold(); if(tick-actionTick>=30) begin(Action.CHASE); }
            case TRAMPLE_WARN -> {
                hold(); dust(ram.getLocation(),18,.8,.15);
                if(tick-actionTick>=RiftRamPolicy.STOMP_WARNING_TICKS) {
                    // Bounded multitbeat opening: the party size picks 5 or 6
                    // footfalls, the roster is frozen now so a late arrival cannot
                    // be hit by a front it never saw, and every per-beat set is
                    // reset before the first foot lands.
                    trampleBeats=RamMovingEarthquakePolicy.beatsFor(players.size());
                    trampleHits.clear(); trampleRoster.clear();
                    trampleFronts.clear(); trampleNextFrontBeat=0; trampleWarnedBeat=-1;
                    for(Player p:players) trampleRoster.add(p.getUniqueId());
                    lastStomp=tick; begin(Action.TRAMPLE);
                    dust(ram.getLocation(),120,1.7,.25);
                    ram.getWorld().playSound(ram.getLocation(),Sound.ENTITY_RAVAGER_STEP,2.4f,.5f);
                    ram.getWorld().playSound(ram.getLocation(),Sound.BLOCK_ANVIL_LAND,1.5f,.55f);
                }
            }
            case TRAMPLE -> trample(players);
            case DEAD -> { }
        }
    }

    private void begin(Action next) {
        action=next; actionTick=tick;
        if (next != Action.RECOVER) chargeMissed = false;
        publishPose();
        String cue=next == Action.CHARGE_WARNING ? "ram_charge" : next == Action.TRAMPLE ? "ram_stomp"
                : next == Action.STUN || next == Action.BARRIER_HIT ? "ram_impact" : null;
        if(cue!=null && ram!=null && ram.isValid()) host.abilitySound(ram,cue);
    }
    /** Leased heartbeat for late bindings; audio belongs exclusively to begin(). */
    private void publishPose() {
        if(ram==null || !ram.isValid()) return;
        String pose=switch(action) {
            case CHARGE_WARNING -> "WAVE_WINDUP";
            case TRAMPLE_WARN -> "WAVE_FROZEN";
            case TRAMPLE -> "WAVE_RELEASE";
            case CHARGE -> "WAVE_CHARGE";
            case STUN, BARRIER_HIT -> "WAVE_HIT";
            case RECOVER -> chargeMissed ? "WAVE_MISS" : "WAVE_RECOVER";
            case DEAD -> "WAVE_DEATH";
            default -> "WAVE_COMBAT";
        };
        int duration=switch(action) {
            case CHARGE_WARNING -> RiftRamPolicy.CHARGE_WINDUP_TICKS;
            case TRAMPLE_WARN -> RiftRamPolicy.STOMP_WARNING_TICKS;
            case CHARGE -> RiftRamPolicy.CHARGE_TIMEOUT_TICKS;
            case TRAMPLE -> RamMovingEarthquakePolicy.totalTicks(trampleBeats);
            case STUN -> RiftRamPolicy.IMPACT_STUN_TICKS;
            case BARRIER_HIT -> BARRIER_HIT_RECOVERY_TICKS;
            default -> 30;
        };
        host.pose(ram,pose,Math.max(1,duration-Math.max(0,tick-actionTick)));
    }
    private void hold() {
        ram.setAI(false);
        ram.setTarget(null);
        // Do NOT zero the velocity here. Bukkit turns a zeroed velocity on a body
        // whose position is already stale into a server-side teleport, and that
        // teleport arrives WITHOUT an internal permit, so the wave teleport guard
        // cancelled it and logged WAVE_TELEPORT_BLOCKED every ~11 seconds. The
        // AI is already off and the target already cleared, which is what "hold"
        // means; the residual velocity decays on its own without a position write.
    }
    private void recover() {
        chargeMissed = action == Action.CHARGE;
        lastCharge = tick;
        begin(Action.RECOVER);
    }
    private void flankSiegeCover(Player target) {
        Location from=ram.getLocation(), to=target.getLocation();
        ChargeContact hit=firstChargeContact(from,to,ram.getBoundingBox());
        if(hit==null || hit.obstacle()==null || !hit.obstacle().wall) return;
        Construction wall=hit.obstacle();
        int[] first=wall.cells.getFirst(), last=wall.cells.getLast();
        Vector axis=new Vector(last[0]-first[0],0,last[2]-first[2]);
        if(axis.lengthSquared()<1) return;
        axis.normalize();
        Location best=null;
        double cost=Double.MAX_VALUE;
        for(int sign : new int[]{-1,1}) {
            int[] edge=sign<0 ? first : last;
            Location aim=new Location(from.getWorld(),edge[0]+.5,host.floorY()+1,edge[2]+.5)
                    .add(axis.clone().multiply(sign*(ram.getWidth()*.5+1.25)));
            if(!host.inArena(aim) || !aim.getWorld().isChunkLoaded(aim.getBlockX()>>4,aim.getBlockZ()>>4)
                    || !aim.getBlock().isPassable() || !aim.clone().subtract(0,1,0).getBlock().getType().isSolid()
                    || aim.getBlock().isLiquid()) continue;
            double distance=from.distance(aim)+aim.distance(to);
            if(distance<cost) { best=aim; cost=distance; }
        }
        if(best!=null) ram.getPathfinder().moveTo(best,1.08D);
    }

    private Player choosePursuitTarget(List<Player> players) {
        Location from = ram.getLocation();
        Player best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Player candidate : players) {
            if (candidate.isDead() || !candidate.isOnline() || candidate.getWorld() != from.getWorld()) continue;
            Location at = candidate.getLocation();
            double range = from.distance(at);
            // Keep a player who is actively baiting a charge. Otherwise prefer visible threats
            // and give an equally near flanker a turn after the three-second focus window.
            double score = range + (ram.hasLineOfSight(candidate) ? 0 : 7D)
                    + (candidate.getUniqueId().equals(chaseFocus) ? 3.5D : 0D);
            if (pillar != null && range > 2D) {
                double x = at.getX() - from.getX(), z = at.getZ() - from.getZ();
                double px = pillar.getX() - from.getX(), pz = pillar.getZ() - from.getZ();
                double length = Math.max(.1D, Math.hypot(x, z));
                double along = (px*x + pz*z) / length;
                double lateral = Math.abs(px*z - pz*x) / length;
                if (along > 0D && along < length + 4D && lateral < 2.8D) score -= 6D;
            }
            if (!structures.isEmpty()) {
                ChargeContact cover=firstChargeContact(from,at,ram.getBoundingBox());
                // Never discount an unobstructed bait line through the tower. If the
                // only route is walled, the charge can still break the obstruction.
                if (cover!=null && cover.obstacle()!=null) score+=cover.obstacle().wall ? 5D : 3D;
            }
            if (score < bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }

    private Player nearest(Location origin,List<Player> players) {
        return players.stream().filter(p->p.getWorld().equals(origin.getWorld()) && !p.isDead())
                .min(Comparator.comparingDouble(p->p.getLocation().distanceSquared(origin))).orElse(null);
    }
    private void face(Location target) {
        Vector v=target.toVector().subtract(ram.getLocation().toVector());
        ram.setRotation((float)Math.toDegrees(Math.atan2(-v.getX(),v.getZ())),0);
    }
    private void avoidPillar() {
        if(pillar==null || ram.getLocation().distanceSquared(pillar)>16) return;
        Vector away=ram.getLocation().toVector().subtract(pillar.toVector()).setY(0);
        if(away.lengthSquared()<.01) away=new Vector(1,0,0);
        Vector tangent=new Vector(-away.getZ(),0,away.getX()).normalize().multiply(.25);
        if (ram.getTarget() != null && ram.getTarget().getWorld() == ram.getWorld()) {
            Vector desired = ram.getTarget().getLocation().toVector().subtract(ram.getLocation().toVector());
            if (desired.dot(tangent) < 0D) tangent.multiply(-1);
        }
        // N23-P1-10: the body must point along its actual translation. The old
        // code wrote a tangent velocity without reorienting, so the Ram slid
        // sideways. Rotate into the tangent first (the spec's simpler robust
        // option) using the same yaw convention as face(), then accelerate.
        ram.setRotation(RamMovingEarthquakePolicy.gaitYaw(tangent.getX(), tangent.getZ()), 0);
        ram.setVelocity(tangent.setY(ram.getVelocity().getY()));
    }
    /**
     * The run-up tell, W6-02.
     *
     * <p>The playtest asked for "red eyes and smoke from the nostrils while it
     * winds up", because the old warning was a roar and a stationary body: from
     * across the arena a charging Ravager looked exactly like an idle one until
     * it was already moving. The tell is deliberately three separate channels so
     * a player who has lost one of them (fog, darkness, a bad camera angle) still
     * reads the others:</p>
     *
     * <ul>
     *   <li>a red glow at the eye line that grows as the commit approaches;</li>
     *   <li>smoke that pours forward from the snout along the locked heading;</li>
     *   <li>deepslate dust kicked up under the hooves, faster each second.</li>
     * </ul>
     *
     * <p>All three are viewer-local and bounded, so a large arena does not pay
     * for players who cannot see the Ram anyway.</p>
     */
    private void chargeTell(Player focus, int elapsed) {
        int windup = Math.max(1, RiftRamPolicy.chargeWindupTicks());
        double progress = Math.min(1.0D, (double) elapsed / (double) windup);
        double bodyScale = RiftRamPolicy.BOSS_SCALE;
        Vector heading = action == Action.CHARGE && direction != null ? direction.clone()
                : chargeAim != null ? chargeAim.toVector().subtract(ram.getLocation().toVector()).setY(0)
                : focus == null && direction != null ? direction.clone()
                : focus == null ? ram.getLocation().getDirection().setY(0)
                : new Vector(focus.getX() - ram.getX(), 0, focus.getZ() - ram.getZ());
        if (heading.lengthSquared() < 1.0E-4D) heading = new Vector(0, 0, 1);
        heading.normalize();
        int commit = windup - RiftRamPolicy.CHARGE_LOCK_TICKS;
        if (focus != null && action != Action.CHARGE && (elapsed % 4 == 0 || elapsed == commit)) {
            boolean locked = elapsed >= commit;
            if (elapsed == commit)
                ram.getWorld().playSound(ram.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.4F, 1.35F);
            var border = new Particle.DustOptions(Color.fromRGB(locked ? 0xFF763E : 0xBA8BFF), locked ? 1.35F : 1F);
            Location center = ram.getLocation().clone();
            center.setY(host.floorY() + 1.14D);
            Vector side = new Vector(-heading.getZ(), 0, heading.getX()).multiply(RiftRamPolicy.CHARGE_HIT_RADIUS);
            for (int step = 1; step <= 24; step++) {
                center.add(heading);
                if (!host.inArena(center) || !center.getWorld().isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)
                        || !center.getBlock().isPassable()) break;
                if ((step & 1) != 0) continue;
                for (int sign : new int[]{-1, 1}) {
                    Location rail = center.clone().add(side.clone().multiply(sign));
                    if (host.inArena(rail) && rail.getWorld().isChunkLoaded(rail.getBlockX() >> 4, rail.getBlockZ() >> 4)
                            && rail.getBlock().isPassable())
                        rail.getWorld().spawnParticle(Particle.DUST, rail, 1, 0, 0, 0, 0, border);
                }
                if (locked && step % 8 == ((elapsed - commit) / 2) % 8)
                    center.getWorld().spawnParticle(Particle.CRIT, center, 3, .15D, .12D, .15D, .02D);
            }
        }
        Location eyes = ram.getLocation().clone().add(heading.clone().multiply(1.05D * bodyScale))
                .add(0, 1.75D * bodyScale, 0);
        Vector eyeSide = new Vector(-heading.getZ(), 0, heading.getX()).multiply(0.3D * bodyScale);
        Location snout = ram.getLocation().clone()
                .add(heading.clone().multiply(1.35D * bodyScale)).add(0, 1.55D * bodyScale, 0);
        Location hooves = ram.getLocation().clone().add(0, 0.12D, 0);
        // Eyes brighten in discrete steps rather than continuously: a visible
        // jump each second reads as "it is getting angrier", where a smooth ramp
        // just looks like static.
        int eyeCount = 2 + (int) Math.round(progress * 6.0D);
        int smokeCount = 3 + (int) Math.round(progress * 9.0D);
        int hoofCount = 4 + (elapsed % 6 == 0 ? 6 : 0);
        for (Player viewer : host.players()) {
            if (!viewer.getWorld().equals(ram.getWorld())) continue;
            if (viewer.getLocation().distanceSquared(eyes) > 48 * 48) continue;
            for (int side : new int[]{-1, 1}) {
                viewer.spawnParticle(Particle.DUST, eyes.clone().add(eyeSide.clone().multiply(side)),
                        Math.max(1, eyeCount / 2), 0.035D, 0.035D, 0.035D, 0.0D,
                        new Particle.DustOptions(Color.fromRGB(255, 26, 18), 0.75F));
            }
            viewer.spawnParticle(Particle.SMOKE, snout, smokeCount, 0.18D, 0.12D, 0.18D, 0.02D);
            if (progress > 0.5D) {
                // Late in the windup the snout smoke turns into the hot,
                // suppressed charge that precedes the launch.
                viewer.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, snout, 1, 0.12D, 0.08D, 0.12D, 0.0D);
            }
            viewer.spawnParticle(Particle.BLOCK, hooves, hoofCount, 0.7D, 0.02D, 0.7D, 0.0D,
                    Material.DEEPSLATE.createBlockData());
        }
    }

    private void tryStartStoneBarrage(Player target, List<Player> players) {
        if (pillar == null || pillarColliderPending || tick < nextStoneBarrageTick
                || RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts))) return;
        nextStoneBarrageTick = tick + 25;
        Location origin = pillar.clone().add(0, RiftRamPolicy.pillarSilhouetteHeight(impacts) + .7D, 0);
        int quota = Math.clamp(3 + (players.size() + 1) / 5, 3, 6);
        Location focus = target.getLocation();
        // Keep the Ram's target readable and let the tower pressure exposed players
        // farther back. The two formations use separate firing lanes when possible.
        Location backline = players.stream().filter(player -> !player.isDead() && player.getWorld().equals(origin.getWorld()))
                .map(Player::getLocation)
                .filter(location -> horizontalDistanceSquared(origin, location) >= 25D
                        && horizontalDistanceSquared(origin, location) <= 1024D)
                .max(Comparator.comparingDouble(location -> horizontalDistanceSquared(focus, location)))
                .orElse(focus);
        boolean split = quota > 3 && horizontalDistanceSquared(focus, backline) >= 36D;
        admitStoneLanes(origin, backline, split ? 3 : quota);
        if (split) admitStoneLanes(origin, focus, quota);
        if (stoneWarnings.size() < 3) {
            admitStoneLanes(origin, focus, quota);
            if (stoneWarnings.size() < 3) {
                stoneWarnings.clear();
                return;
            }
        }
        stoneBarrageStarted = tick;
        nextStoneBarrageTick = tick + 115;
        stoneBarrageVictims.clear();
        origin.getWorld().playSound(origin, Sound.BLOCK_PISTON_EXTEND, 1.5F, .52F);
    }

    private void admitStoneLanes(Location origin, Location target, int quota) {
        Location centre = target.clone();
        centre.setY(host.floorY() + 1.08D);
        Vector aim = centre.toVector().subtract(origin.toVector()).setY(0D);
        if (aim.lengthSquared() < 25D || aim.lengthSquared() > 1024D) return;
        aim.normalize();
        Vector lateral = aim.clone().crossProduct(new Vector(0, 1, 0));
        for (int lane = 0; lane < 9 && stoneWarnings.size() < quota; lane++) {
            int column = lane % 5;
            double across = (column % 2 == 0 ? 1 : -1) * ((column + 1) / 2) * 3.4D;
            double along = lane < 5 ? 0D : -3.4D;
            Location landing = centre.clone().add(lateral.clone().multiply(across)).add(aim.clone().multiply(along));
            if (!stoneAirClear(landing) || !landing.clone().subtract(0, .25D, 0).getBlock().getType().isSolid()) continue;
            if (stoneWarnings.stream().anyMatch(arc -> arc.landing().distanceSquared(landing) < 9D)) continue;
            Location chamber = origin.clone().add(lateral.clone().multiply(lane % 2 == 0 ? 1.65D : -1.65D));
            StoneArc arc = new StoneArc(chamber, landing);
            boolean clear = true;
            for (int i = 0; i < STONE_FLIGHT_TICKS; i++) {
                if (!stoneSegmentClear(arc.at((double) i / STONE_FLIGHT_TICKS),
                        arc.at((i + 1D) / STONE_FLIGHT_TICKS))) {
                    clear = false;
                    break;
                }
            }
            if (clear) stoneWarnings.add(arc);
        }
    }

    private static double horizontalDistanceSquared(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        return dx * dx + dz * dz;
    }

    private boolean stoneAirClear(Location at) {
        return host.inArena(at) && at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                && at.getBlock().isPassable() && !at.getBlock().isLiquid();
    }

    private boolean stoneSegmentClear(Location from, Location to) {
        if (!stoneAirClear(from) || !stoneAirClear(to)) return false;
        Vector step = to.toVector().subtract(from.toVector());
        double length = step.length();
        return length < 1.0E-5D || from.getWorld().rayTraceBlocks(from,
                step.multiply(1D / length), length, FluidCollisionMode.ALWAYS, true) == null;
    }

    private void tickStoneBarrage(List<Player> players) {
        int age = tick - stoneBarrageStarted;
        if (age <= STONE_WARNING_TICKS) {
            for (StoneArc arc : stoneWarnings) {
                if (age % 4 == 0) {
                    renderStoneWarning(arc.landing(), false);
                    arc.origin().getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, arc.origin(), 6, .38D, .2D, .38D, .01D);
                }
                if (age < STONE_WARNING_TICKS) continue;
                try {
                    BlockDisplay body = block(arc.origin(), Material.DEEPSLATE,
                            new Vector3f(1.45F, 1.25F, 1.35F));
                    flyingStones.add(new FlyingStone(arc, body));
                } catch (RuntimeException unavailable) {
                    // Without a visible projectile there is no contact damage.
                }
            }
            if (age == STONE_WARNING_TICKS) {
                stoneWarnings.clear();
                if (!flyingStones.isEmpty()) pillar.getWorld().playSound(pillar, Sound.ENTITY_GENERIC_EXPLODE, 1.4F, .53F);
            }
            return;
        }
        int flight = age - STONE_WARNING_TICKS;
        for (Iterator<FlyingStone> iterator = flyingStones.iterator(); iterator.hasNext();) {
            FlyingStone stone = iterator.next();
            Location from = stone.arc().at((flight - 1D) / STONE_FLIGHT_TICKS);
            Location to = stone.arc().at((double) flight / STONE_FLIGHT_TICKS);
            if (stone.body().isValid() && stoneSegmentClear(from, to) && host.move(stone.body(), to)) {
                stone.body().setTransformation(new Transformation(new Vector3f(-.72F, -.6F, -.67F),
                        new Quaternionf().rotateXYZ(flight * .17F, flight * .23F, flight * .13F),
                        new Vector3f(1.45F, 1.25F, 1.35F), new Quaternionf()));
                if (flight < STONE_FLIGHT_TICKS) {
                    if (flight % 2 == 0) {
                        from.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,from,1,.16,.12,.16,.008);
                        to.getWorld().spawnParticle(Particle.FALLING_LAVA,to,2,.37,.31,.37,0);
                    }
                    if (flight % 6 == 0) renderStoneWarning(stone.arc().landing(), true);
                    continue;
                }
                impactStone(to, players);
            }
            host.remove(stone.body());
            iterator.remove();
        }
    }

    private void renderStoneWarning(Location landing, boolean released) {
        Color color = released ? Color.fromRGB(255, 79, 37) : Color.fromRGB(255, 133, 56);
        var warning = new Particle.DustOptions(color, 1.3F);
        for (int point = 0; point < 12; point++) {
            double angle = Math.PI * 2D * point / 12D;
            Location rim = landing.clone().add(Math.cos(angle) * 3D, .08D, Math.sin(angle) * 3D);
            if (host.inArena(rim)) rim.getWorld().spawnParticle(Particle.DUST, rim, 1, 0, 0, 0, 0, warning);
        }
    }

    private void impactStone(Location at, List<Player> players) {
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.9F, .65F);
        dust(at, 44, 1.3D, .45D);
        for (int shard = 0; shard < 4 && debris.size() < 24; shard++) {
            double angle = Math.PI * .5D * shard + tick * .07D;
            try {
                BlockDisplay fragment = block(at, Material.TUFF, new Vector3f(.32F, .24F, .28F));
                debris.add(new Debris(fragment, at, new Vector(Math.cos(angle) * .14D, .25D,
                        Math.sin(angle) * .14D), tick, false));
            } catch (RuntimeException unavailable) {
                break;
            }
        }
        for (Player player : players) {
            if (player.isDead() || !player.getWorld().equals(at.getWorld())
                    || player.getLocation().distanceSquared(at) > 9D
                    || stoneBarrageVictims.contains(player.getUniqueId())
                    || !stoneSegmentClear(at, player.getLocation().add(0, .8D, 0))) continue;
            if (host.damage(ram, player, 9D)) stoneBarrageVictims.add(player.getUniqueId());
        }
    }

    private void clearStoneBarrage() {
        for (FlyingStone stone : flyingStones) host.remove(stone.body());
        flyingStones.clear();
        stoneWarnings.clear();
        stoneBarrageVictims.clear();
    }

    // =====================================================================
    // Wave 6 main-tower tiers (§6.4-§6.7)
    // =====================================================================

    /** True while the oversized final tower is standing at a live stage. */
    private boolean mainTowerStanding() {
        return pillar != null && impacts < RiftRamPolicy.REQUIRED_IMPACTS
                && RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts));
    }

    private WaveSixTowerPolicy.Phase towerPhase() {
        return WaveSixTowerPolicy.phase(RiftRamPolicy.finalPillarStage(impacts));
    }

    private boolean ownsActiveForge(WaveSixTowerPolicy.Phase phase) {
        return mainTowerStanding() && pillarId != null && !pillarColliderPending
                && phase != null && phase == towerPhase()
                && WaveSixTowerPolicy.forgeActive(phase);
    }

    /** Drive the cannon deck, construction yard and forge every tick. */
    private void tickTowerMechanisms(List<Player> players) {
        tickForgeTerrain();
        if (!mainTowerStanding()) return;
        WaveSixTowerPolicy.Phase phase = towerPhase();
        // The archer is a separate limited actor; everything below is the single
        // tower planner, which alternates cannons, construction and a forge surge
        // so the tower never stacks two unavoidable attacks on one Ram cycle.
        tickConstruction(phase);
        tickForge(players, phase);
        tickCannonRecoils();
        if (cannonVolleyStarted >= 0) {
            if (!WaveSixTowerPolicy.cannonsActive(phase)) clearCannonVolley(true);
            else { tickCannonVolley(players); return; }
        }
        if (pendingBuild != null) return;
        if (tick < nextTowerActionTick) return;
        if (action == Action.CHARGE || action == Action.CHARGE_WARNING || action == Action.TRAMPLE) {
            // Never open a tower attack the party cannot react to while the Ram
            // already owns their movement.
            nextTowerActionTick = tick + 20;
            return;
        }
        int chosen = -1;
        for (int probe = 0; probe < 3 && chosen < 0; probe++) {
            int candidate = (towerActionSlot + probe) % 3;
            if (candidate == 0 && WaveSixTowerPolicy.cannonsActive(phase)
                    && tick >= nextCannonTick) chosen = candidate;
            if (candidate == 1 && tick >= nextBuildTick
                    && WaveSixTowerPolicy.mayBuild(phase, structures.size())) chosen = candidate;
            if (candidate == 2 && ownsActiveForge(phase)) chosen = candidate;
        }
        if (chosen < 0) {
            nextTowerActionTick = tick + 40;
            return;
        }
        towerActionSlot = (chosen + 1) % 3;
        if (chosen == 0) {
            tryStartCannonVolley(players);
            nextTowerActionTick = tick + Math.max(40, WaveSixTowerPolicy.CANNON_COOLDOWN_TICKS / 2);
        } else if (chosen == 1) {
            pendingBuild = announceBuild(structureSerial);
            if (pendingBuild == null) structureSerial++;
            nextTowerActionTick = tick + (pendingBuild == null ? 40 : WaveSixTowerPolicy.BUILD_INTERVAL_TICKS);
        } else {
            forgeSurge(players, phase);
            nextTowerActionTick = tick + WaveSixTowerPolicy.FORGE_PULSE_TICKS * 5;
        }
    }

    /** A deliberate, readable forge surge rather than a silent passive burn. */
    private void forgeSurge(List<Player> players, WaveSixTowerPolicy.Phase phase) {
        WaveSixTowerPolicy.Phase live = forgeInstalledPhase;
        if (!forgeLive()) return;
        pillar.getWorld().playSound(pillar, Sound.BLOCK_LAVA_AMBIENT, 2.0F, .45F);
        pillar.getWorld().playSound(pillar, Sound.BLOCK_FURNACE_FIRE_CRACKLE, 1.8F, .5F);
        showForgeVents(live, true);
        for (Player player : players) {
            if (player == null || player.isDead() || !player.getWorld().equals(pillar.getWorld())) continue;
            if (!burnsInstalledRelief(player, live)) continue;
            if (host.damage(ram, player, WaveSixTowerPolicy.forgeDamage(live))) {
                player.setFireTicks(Math.max(player.getFireTicks(), 60));
                Vector lift = player.getVelocity();
                lift.setY(Math.max(.68, lift.getY()));
                player.setVelocity(lift);
                player.getWorld().spawnParticle(Particle.FLAME, player.getLocation(), 14,.32,.6,.32,.08);
            }
        }
    }

    // --- cannon deck -----------------------------------------------------

    private Location cannonMuzzle(int index) {
        double[] offset = WaveSixTowerPolicy.cannonOffsets()[Math.floorMod(index,
                WaveSixTowerPolicy.CANNON_COUNT)];
        double scale = RiftRamPolicy.pillarSilhouetteHeight(impacts)
                / RiftRamPolicy.FINAL_PILLAR_HEIGHT;
        return pillar.clone().add(offset[0] * scale + Math.signum(offset[0])*1.15,
                WaveSixTowerPolicy.CANNON_MUZZLE_Y * scale, offset[1] * scale + Math.signum(offset[1])*1.15);
    }

    private void tryStartCannonVolley(List<Player> players) {
        List<Player> targets = players.stream()
                .filter(player -> player != null && player.isOnline() && !player.isDead()
                        && player.getWorld().equals(pillar.getWorld()))
                .sorted(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(pillar)))
                .limit(WaveSixTowerPolicy.CANNON_MAX_TARGETS)
                .toList();
        if (targets.isEmpty()) {
            nextCannonTick = tick + 40;
            return;
        }
        cannonWarnings.clear();
        for (int cannon = 0; cannon < WaveSixTowerPolicy.CANNON_COUNT; cannon++) {
            Player target = targets.get(cannon % targets.size());
            Location landing = target.getLocation().clone();
            landing.setY(host.floorY() + 1.0D);
            if (!host.inArena(landing) || !landing.getBlock().isPassable()
                    || landing.getBlock().isLiquid()) continue;
            cannonWarnings.add(new CannonWarning(landing, cannon));
        }
        if (cannonWarnings.isEmpty()) {
            nextCannonTick = tick + 40;
            return;
        }
        cannonVictims.clear();
        cannonVolleyStarted = tick;
        nextCannonTick = tick + WaveSixTowerPolicy.CANNON_COOLDOWN_TICKS;
        pillar.getWorld().playSound(pillar, Sound.BLOCK_PISTON_EXTEND, 1.9F, .42F);
        pillar.getWorld().playSound(pillar, Sound.ENTITY_BLAZE_SHOOT, 1.2F, .6F);
        try {
            host.log("RIFT_RAM_CANNON_VOLLEY impacts=" + impacts + " muzzles="
                    + cannonWarnings.size() + " tick=" + tick);
        } catch (RuntimeException ignored) {
            // Diagnostics only.
        }
    }

    private void tickCannonVolley(List<Player> players) {
        int age = tick - cannonVolleyStarted;
        if (age < CANNON_WARNING_TICKS) {
            if (age % 4 == 0) {
                for (CannonWarning warning : cannonWarnings) {
                    renderCannonWarning(warning.landing());
                    warning.landing().getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,
                            warning.landing().clone().add(0, 1.0D, 0), 3, .35D, .2D, .35D, .01D);
                }
            }
            return;
        }
        // The Ram's forge rescue skips the tower ticks for up to 48 ticks, so the
        // exact release tick can be passed while the waggle is still armed. Release
        // once on the first update at or after the warning window and restart the
        // flight clock, so the telegraphed volley still fires exactly once instead
        // of vanishing without a core; an uninterrupted volley keeps its release.
        if (WaveSixTowerPolicy.cannonReleaseDue(age, !cannonWarnings.isEmpty())) {
            if (age > CANNON_WARNING_TICKS) {
                cannonVolleyStarted = tick - CANNON_WARNING_TICKS;
                age = CANNON_WARNING_TICKS;
            }
            for (CannonWarning warning : cannonWarnings) {
                try {
                    Location muzzle = cannonMuzzle(warning.cannon());
                    Vector outward = muzzle.toVector().subtract(pillar.toVector()).setY(0D).normalize();
                    // Spawn just ahead of the barrel lip, clear of the tower's own solid collider.
                    Location start = muzzle.clone().add(outward.multiply(1.05D));
                    if (!stoneAirClear(start)) continue;
                    BlockDisplay core = block(start, Material.MAGMA_BLOCK,
                            new Vector3f(.95F, .95F, .95F));
                    cannonCores.add(new CannonCore(new StoneArc(start, warning.landing()),
                            core, warning.landing()));
                    recoilCannon(warning.cannon(), muzzle);
                } catch (RuntimeException refusedCore) {
                    // A missing visible core must not deal invisible damage.
                }
            }
            cannonWarnings.clear();
            if (cannonCores.isEmpty()) {
                cannonVolleyStarted = -1;
                return;
            }
            pillar.getWorld().playSound(pillar, Sound.ENTITY_GENERIC_EXPLODE, 1.5F, .6F);
        }
        int flight = age - CANNON_WARNING_TICKS;
        for (Iterator<CannonCore> iterator = cannonCores.iterator(); iterator.hasNext();) {
            CannonCore core = iterator.next();
            Location previous = core.arc().at(Math.max(0D, (flight - 1D) / CANNON_FLIGHT_TICKS));
            Location next = core.arc().at(Math.min(1D, (double) flight / CANNON_FLIGHT_TICKS));
            if (core.body().isValid() && stoneSegmentClear(previous, next) && host.move(core.body(), next)) {
                var spin = new Quaternionf().rotateXYZ(flight * .19F, flight * .29F, flight * .13F);
                var size = new Vector3f(1.25F, .92F, .92F);
                core.body().setTransformation(new Transformation(
                        spin.transform(new Vector3f(size).mul(-.5F)), spin, size, new Quaternionf()));
                if (flight % 3 == 0) {
                    next.getWorld().spawnParticle(Particle.LARGE_SMOKE, previous, 4, .18D, .18D, .18D, .025D);
                    next.getWorld().spawnParticle(Particle.FLAME, next, 3, .24D, .16D, .24D, .03D);
                }
                if (flight < CANNON_FLIGHT_TICKS) continue;
                impactCannon(core.landing(), players);
            } else if (core.body().isValid()) {
                dust(previous, 16, .45D, .35D);
                previous.getWorld().playSound(previous, Sound.BLOCK_DEEPSLATE_BREAK, 1.4F, .55F);
            }
            host.remove(core.body());
            iterator.remove();
        }
        if (cannonCores.isEmpty()) cannonVolleyStarted = -1;
    }

    /** A visible, short muzzle kick: the barrel body jolts outward and settles. */
    private void recoilCannon(int cannon, Location muzzle) {
        double[] offset = WaveSixTowerPolicy.cannonOffsets()[Math.floorMod(cannon,
                WaveSixTowerPolicy.CANNON_COUNT)];
        Vector outward = new Vector(offset[0], 0, offset[1]).normalize();
        try {
            BlockDisplay kick = block(muzzle.clone().subtract(.39,.39,.39), Material.SHROOMLIGHT,
                    new Vector3f(.78F, .78F, .78F));
            cannonRecoils.add(new Recoil(kick, muzzle.clone().subtract(.39,.39,.39), outward, tick));
        } catch (RuntimeException refused) {
            // The shot is already paid for; a missing flash must not stop it.
        }
        muzzle.getWorld().spawnParticle(Particle.LARGE_SMOKE, muzzle, 12, .3D, .3D, .3D, .02D);
        muzzle.getWorld().spawnParticle(Particle.FLAME, muzzle.clone().add(outward.clone().multiply(.6D)),
                8, .2D, .2D, .2D, .01D);
        muzzle.getWorld().playSound(muzzle, Sound.ENTITY_GHAST_SHOOT, 1.4F, .55F);
    }

    private void tickCannonRecoils() {
        for (Iterator<Recoil> iterator = cannonRecoils.iterator(); iterator.hasNext();) {
            Recoil recoil = iterator.next();
            int age = tick - recoil.born();
            if (age >= 6 || !recoil.body().isValid()) {
                host.remove(recoil.body());
                iterator.remove();
                continue;
            }
            double reach = .55D * (1D - age / 6D);
            host.move(recoil.body(), recoil.origin().clone()
                    .add(recoil.outward().clone().multiply(reach)));
        }
    }

    private void renderCannonWarning(Location landing) {
        var warning = new Particle.DustOptions(Color.fromRGB(255, 92, 22), 1.5F);
        for (int point = 0; point < 16; point++) {
            double angle = Math.PI * 2D * point / 16D;
            Location rim = landing.clone().add(Math.cos(angle) * WaveSixTowerPolicy.CANNON_BLAST_RADIUS,
                    .08D, Math.sin(angle) * WaveSixTowerPolicy.CANNON_BLAST_RADIUS);
            if (host.inArena(rim)) rim.getWorld().spawnParticle(Particle.DUST, rim, 1, 0, 0, 0, 0, warning);
        }
    }

    private void impactCannon(Location at, List<Player> players) {
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 2.0F, .5F);
        at.getWorld().playSound(at, Sound.BLOCK_LAVA_POP, 1.8F, .7F);
        dust(at, 36, 1.1D, .35D);
        at.getWorld().spawnParticle(Particle.LAVA, at.clone().add(0, .4D, 0), 14, .8D, .35D, .8D, 0);
        double radiusSquared = WaveSixTowerPolicy.CANNON_BLAST_RADIUS
                * WaveSixTowerPolicy.CANNON_BLAST_RADIUS;
        for (Player player : players) {
            if (player == null || player.isDead() || !player.getWorld().equals(at.getWorld())
                    || player.getLocation().distanceSquared(at) > radiusSquared
                    || cannonVictims.contains(player.getUniqueId())
                    || !stoneSegmentClear(at.clone().add(0D, .25D, 0D), player.getEyeLocation())) continue;
            if (host.damage(ram, player, WaveSixTowerPolicy.CANNON_DAMAGE)) {
                cannonVictims.add(player.getUniqueId());
            }
        }
    }

    private void clearCannonVolley(boolean tell) {
        for (CannonCore core : cannonCores) host.remove(core.body());
        cannonCores.clear();
        for (Recoil recoil : cannonRecoils) host.remove(recoil.body());
        cannonRecoils.clear();
        cannonWarnings.clear();
        cannonVictims.clear();
        if (tell && cannonVolleyStarted >= 0 && pillar != null) {
            pillar.getWorld().playSound(pillar, Sound.BLOCK_DEEPSLATE_BREAK, 1.6F, .5F);
        }
        cannonVolleyStarted = -1;
    }

    // --- construction yard ------------------------------------------------

    private void tickConstruction(WaveSixTowerPolicy.Phase phase) {
        if (!WaveSixTowerPolicy.constructionActive(phase)) {
            clearBuildPreview();
            pendingBuild = null;
            if (!structures.isEmpty()) collapseStructures(true);
            return;
        }
        expireStructures();
        retryPendingStructureRetirement();
        if (pendingBuild != null) {
            if (action == Action.CHARGE_WARNING || action == Action.CHARGE || action == Action.TRAMPLE) {
                clearBuildPreview();
                pendingBuild = null;
                nextBuildTick = tick + 40;
                return;
            }
            if (tick < pendingBuild.readyTick()) {
                renderBuildTelegraph(pendingBuild);
                return;
            }
            BuildRequest request = pendingBuild;
            pendingBuild = null;
            clearBuildPreview();
            if (placeStructure(request)) {
                nextBuildTick = tick + WaveSixTowerPolicy.BUILD_INTERVAL_TICKS;
            } else {
                // Rotate to the next ring slot instead of retrying a site the
                // host keeps refusing (an occupied cell, a chunk boundary).
                structureSerial++;
                nextBuildTick = tick + 40;
            }
            return;
        }
    }

    /** One announced construction: the site is fixed before any block is written. */
    private record BuildRequest(int slot, boolean wall, int length, Location centre,
                                double angle, int readyTick) { }

    /**
     * §6.4/§6.5: a fresh main tower already owns its starting defensive set.
     * The yard then tops the set up to the cap while it is still working.
     */
    private void seedTowerDefences() {
        int seeded = 0;
        int budget = WaveSixTowerPolicy.initialStructureBudget();
        for (int slot = 0; slot < WaveSixTowerPolicy.MAX_STRUCTURES && seeded < budget; slot++) {
            BuildRequest request = announceBuild(slot);
            if (request == null) continue;
            if (placeStructure(request)) seeded++;
        }
        nextBuildTick = tick + WaveSixTowerPolicy.BUILD_INTERVAL_TICKS;
    }

    private BuildRequest announceBuild(int slot) {
        int candidate = Math.floorMod(slot, WaveSixTowerPolicy.MAX_STRUCTURES);
        double angle = Math.PI * 2D * candidate / WaveSixTowerPolicy.MAX_STRUCTURES + .35D;
        Location centre = pillar.clone().add(Math.cos(angle) * WaveSixTowerPolicy.STRUCTURE_RING_RADIUS, 0,
                Math.sin(angle) * WaveSixTowerPolicy.STRUCTURE_RING_RADIUS);
        centre.setY(host.floorY() + 1.0D);
        if (!host.inArena(centre)) return null;
        for (Player player : host.players()) {
            if (player != null && player.getLocation().distanceSquared(centre) < 6.25D) return null;
        }
        // Never raise a wall on the Ram itself or in front of a committed charge.
        if (ram != null && ram.isValid() && ram.getLocation().distanceSquared(centre) < 30.25D) {
            return null;
        }
        boolean wall = candidate % 2 == 0;
        int length = wall ? WaveSixTowerPolicy.wallLength(candidate) : WaveSixTowerPolicy.TURRET_BASE;
        return new BuildRequest(candidate, wall, length, centre, angle,
                tick + WaveSixTowerPolicy.BUILD_WARNING_TICKS);
    }

    private void renderBuildTelegraph(BuildRequest request) {
        int age = WaveSixTowerPolicy.BUILD_WARNING_TICKS - (request.readyTick() - tick);
        int points = request.wall() ? request.length() : 4;
        if (age == 1) {
            Location source = pillar.clone().add(Math.cos(request.angle()) * 4.1D,
                    WaveSixTowerPolicy.CONSTRUCTION_TOP - 2.2D, Math.sin(request.angle()) * 4.1D);
            source.getWorld().playSound(source, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.1F, .86F);
            Vector guide = request.centre().toVector().subtract(source.toVector());
            for (int i = 0; i <= 12; i++) {
                double share = i / 12D;
                Location spark = source.clone().add(guide.clone().multiply(share)).add(0D, 3D * share * (1D - share), 0D);
                if (stoneAirClear(spark)) spark.getWorld().spawnParticle(Particle.REVERSE_PORTAL,
                        spark, 2, .11D, .11D, .11D, .01D);
            }
        }
        if (age >= 10 && risingMasonry.isEmpty()) {
            for (int point = 0; point < points; point++) {
                Location at = buildPreviewAnchor(request, point, points);
                if (!stoneAirClear(at)) continue;
                try {
                    BlockDisplay preview = block(at, point%3==0 ? Material.GILDED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS, new Vector3f(.7F, .12F, .7F));
                    preview.setBrightness(new Display.Brightness(12, 12));
                    risingMasonry.add(preview);
                } catch (RuntimeException unavailable) {
                    break;
                }
            }
        }
        if (age % 3 != 0) return;
        for (int point = 0; point < points; point++) {
            Location at = buildPreviewAnchor(request, point, points);
            if (stoneAirClear(at)) at.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                    at.clone().add(.35D, .16D, .35D), 2, .28D, .10D, .28D, .01D);
        }
        for (int index = 0; index < risingMasonry.size(); index++) {
            BlockDisplay preview = risingMasonry.get(index);
            if (!preview.isValid()) continue;
            float rise = (float) Math.clamp((age - 10D - index * 1.1D) / 13D, 0D, 1D);
            preview.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(.7F, .12F + rise * (request.wall() ? 2.72F : 3.38F), .7F), new Quaternionf()));
        }
        if (age % 9 == 0) request.centre().getWorld().playSound(request.centre(),
                Sound.BLOCK_STONE_HIT, .72F, .58F + age * .012F);
    }

    private static Location buildPreviewAnchor(BuildRequest request, int point, int count) {
        Location at = request.centre().clone();
        if (request.wall()) {
            double along = point - (count - 1) / 2D;
            at.add(-Math.sin(request.angle()) * along, 0D, Math.cos(request.angle()) * along);
        } else {
            double span = WaveSixTowerPolicy.TURRET_BASE - 1D;
            at.add(point % 2 * span, 0D, point / 2 * span);
        }
        return new Location(at.getWorld(), at.getBlockX() + .15D, at.getBlockY() + .04D, at.getBlockZ() + .15D);
    }

    private void clearBuildPreview() {
        for (BlockDisplay display : risingMasonry) host.remove(display);
        risingMasonry.clear();
    }

    /** The exact cells and materials a request will occupy. */
    private boolean placeStructure(BuildRequest request) {
        List<int[]> cells = new ArrayList<>(32);
        List<String> materials = new ArrayList<>(32);
        String wallMaterial = Material.POLISHED_BLACKSTONE.createBlockData().getAsString();
        int floor = host.floorY() + 1;
        if (request.wall()) {
            Vector tangent = new Vector(-Math.sin(request.angle()), 0, Math.cos(request.angle()));
            for (int column = 0; column < request.length(); column++) {
                double along = column - (request.length() - 1) / 2D;
                Location columnAt = request.centre().clone().add(tangent.clone().multiply(along));
                for (int level = 0; level < WaveSixTowerPolicy.WALL_HEIGHT; level++) {
                    // Crenellated shoulders and a jumpable centre sill.
                    if (Math.abs(along) <= .51 && level > 0) continue;
                    if (level == 2 && column != 0 && column != request.length()-1 && column%2 == 1) continue;
                    Location at = new Location(columnAt.getWorld(), columnAt.getBlockX(),
                            floor + level, columnAt.getBlockZ());
                    if (!host.inArena(at) || !at.getBlock().isPassable()) return false;
                    cells.add(new int[]{at.getBlockX(), floor + level, at.getBlockZ()});
                    boolean end = column==0 || column==request.length()-1;
                    Material accent = level==0 ? Material.DEEPSLATE_TILES :
                            level==2 ? (end ? Material.GILDED_BLACKSTONE : Material.POLISHED_BLACKSTONE_BRICKS)
                            : end ? Material.CRYING_OBSIDIAN : column%3==1 ? Material.CHISELED_POLISHED_BLACKSTONE : null;
                    materials.add(accent==null ? wallMaterial : accent.createBlockData().getAsString());
                }
            }
            return placeReachableStructure(request, cells, materials, floor, request.centre());
        }
        int base = WaveSixTowerPolicy.TURRET_BASE;
        for (int dx = 0; dx < base; dx++) {
            for (int dz = 0; dz < base; dz++) {
                cells.add(new int[]{request.centre().getBlockX() + dx, floor, request.centre().getBlockZ() + dz});
                boolean corner = dx != base/2 && dz != base/2;
                materials.add((corner ? Material.CHISELED_DEEPSLATE : Material.DEEPSLATE_BRICKS)
                        .createBlockData().getAsString());
                if (Math.abs(dx-base/2)+Math.abs(dz-base/2)==1) {
                    for (int level : new int[]{1, WaveSixTowerPolicy.TURRET_HEIGHT-2}) {
                        cells.add(new int[]{request.centre().getBlockX()+dx, floor+level, request.centre().getBlockZ()+dz});
                        materials.add((level==1 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.GILDED_BLACKSTONE)
                                .createBlockData().getAsString());
                    }
                }
            }
        }
        // The turret's core column is centred on the footprint so its silhouette
        // reads as one tower rather than a base with an off-centre spike.
        int coreX = request.centre().getBlockX() + base / 2;
        int coreZ = request.centre().getBlockZ() + base / 2;
        for (int level = 1; level < WaveSixTowerPolicy.TURRET_HEIGHT; level++) {
            cells.add(new int[]{coreX, floor + level, coreZ});
            materials.add(level == WaveSixTowerPolicy.TURRET_HEIGHT - 1
                    ? Material.SHROOMLIGHT.createBlockData().getAsString()
                    : Material.CHISELED_POLISHED_BLACKSTONE.createBlockData().getAsString());
        }
        return placeReachableStructure(request, cells, materials, floor,
                request.centre().clone().add(base / 2D, 0, base / 2D));
    }

    private boolean placeReachableStructure(BuildRequest request, List<int[]> cells, List<String> materials,
                                            int floor, Location sound) {
        return !drySiegeRoutes(blockedColumns(cells), request.centre()).isEmpty()
                && finishStructure(host.placeStructure(cells, materials), cells, floor,
                        request.wall(), request.slot(), sound);
    }

    /**
     * Adopt a placed batch, deriving the collision box from the exact cells the
     * host journaled. The visible wall and the volume that stops a charge must be
     * the same object, so neither is allowed to use a separately rounded guess.
     */
    private boolean finishStructure(int batchId, List<int[]> cells, int floor,
                                    boolean wall, int slot, Location sound) {
        if (batchId < 0 || cells.isEmpty()) return false;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] cell : cells) {
            minX = Math.min(minX, cell[0]);
            minZ = Math.min(minZ, cell[2]);
            maxX = Math.max(maxX, cell[0]);
            maxZ = Math.max(maxZ, cell[2]);
        }
        Location centre = new Location(sound.getWorld(),
                (minX + maxX + 1) / 2D, floor, (minZ + maxZ + 1) / 2D);
        structures.add(new Construction(batchId, centre, cells, wall, tick, slot));
        structureSerial++;
        sound.getWorld().playSound(sound, Sound.BLOCK_STONE_PLACE, 1.7F, .6F);
        sound.getWorld().playSound(sound, Sound.BLOCK_ANVIL_LAND, .8F, .7F);
        dust(sound.clone().add(0, .4D, 0), 26, 1D, .3D);
        return true;
    }

    private void expireStructures() {
        for (Iterator<Construction> iterator = structures.iterator(); iterator.hasNext();) {
            Construction structure = iterator.next();
            if (!structure.wall) continue;
            if (tick - structure.born <= WaveSixTowerPolicy.wallLifetimeTicks(structure.slot)) continue;
            if (retireStructure(structure)) iterator.remove();
        }
    }

    /** Retry restores the host refused earlier instead of dropping ownership. */
    private void retryPendingStructureRetirement() {
        for (Iterator<Construction> iterator = structures.iterator(); iterator.hasNext();) {
            Construction structure = iterator.next();
            if (!structure.retirePending) continue;
            if (retireStructure(structure)) iterator.remove();
        }
    }

    private boolean retireStructure(Construction structure) {
        if (!host.clearStructure(structure.batchId)) {
            structure.retirePending = true;
            return false;
        }
        structure.retirePending = false;
        structure.centre.getWorld().playSound(structure.centre,
                Sound.BLOCK_DEEPSLATE_BREAK, 1.1F, .7F);
        dust(structure.centre.clone().add(0, .6D, 0), 16, .9D, .3D);
        return true;
    }

    private void collapseStructures(boolean crumble) {
        pendingBuild = null;
        clearBuildPreview();
        for (Construction structure : structures) {
            // A refused restore stays pending and owned; the host journal keeps
            // it recoverable instead of pretending the arena is clean.
            if (host.clearStructure(structure.batchId)) {
                if (crumble) {
                    dust(structure.centre.clone().add(0, .6D, 0), 22, 1D, .3D);
                    structure.centre.getWorld().playSound(structure.centre,
                            Sound.BLOCK_DEEPSLATE_BREAK, 1.6F, .6F);
                }
            } else {
                structure.retirePending = true;
            }
        }
        structures.removeIf(structure -> !structure.retirePending);
    }

    /**
     * Stop a committed charge on the first construction obstacle it crosses.
     *
     * <p>The collision is a real swept segment against the structure's authored
     * footprint, and it is compared with the tower's entry point so a wall behind
     * the tower can never steal the pillar impact. Hitting a wall costs no plate,
     * no swarm release and no objective progress; the Ram simply recovers and
     * must line up again.</p>
     */
    private record ChargeContact(double entry, Construction obstacle) {}

    private ChargeContact firstChargeContact(Location from, Location to, BoundingBox body) {
        double pillarEntry = pillarChargeEntry(from, to, body);
        ChargeContact closest = pillarEntry < 0D ? null : new ChargeContact(pillarEntry, null);
        for (Construction structure : structures) {
            for (int[] cell : structure.cells) {
                double entry = chargeEntry(from, to, body,
                        cell[0], cell[1], cell[2], cell[0] + 1D, cell[1] + 1D, cell[2] + 1D);
                if (entry >= 0D && (closest == null || entry < closest.entry())
                        && host.ownsStructureCollider(structure.batchId, from.getWorld(), cell)) {
                    closest = new ChargeContact(entry, structure);
                }
            }
        }
        return closest;
    }

    private double pillarChargeEntry(Location from, Location to, BoundingBox body) {
        if (pillarId == null || pillarColliderPending) return -1D;
        int half = RiftRamPolicy.pillarColliderHalfWidth(impacts);
        double minX = Math.floor(pillar.getX() - half);
        double minZ = Math.floor(pillar.getZ() - half);
        int minY = pillar.getBlockY();
        return chargeEntry(from, to, body, minX, minY, minZ,
                minX + 2D * half, minY + RiftRamPolicy.pillarColliderHeight(impacts), minZ + 2D * half);
    }

    private static double chargeEntry(Location from, Location to, BoundingBox body,
                                      double minX, double minY, double minZ,
                                      double maxX, double maxY, double maxZ) {
        return segmentEntryT(from, to,
                minX - (body.getMaxX() - from.getX()), minY - (body.getMaxY() - from.getY()),
                minZ - (body.getMaxZ() - from.getZ()), maxX + (from.getX() - body.getMinX()),
                maxY + (from.getY() - body.getMinY()), maxZ + (from.getZ() - body.getMinZ()));
    }

    /** Slab entry parameter for a segment against an axis-aligned box, or -1. */
    private static double segmentEntryT(Location from, Location to,
                                        double minX, double minY, double minZ,
                                        double maxX, double maxY, double maxZ) {
        double[] start = {from.getX(), from.getY(), from.getZ()};
        double[] end = {to.getX(), to.getY(), to.getZ()};
        double[] near = {minX, minY, minZ};
        double[] far = {maxX, maxY, maxZ};
        double entry = 0D, exit = 1D;
        for (int axis = 0; axis < 3; axis++) {
            double step = end[axis] - start[axis];
            if (Math.abs(step) < 1.0E-9D) {
                if (start[axis] < near[axis] || start[axis] > far[axis]) return -1D;
                continue;
            }
            double first = (near[axis] - start[axis]) / step;
            double last = (far[axis] - start[axis]) / step;
            entry = Math.max(entry, Math.min(first, last));
            exit = Math.min(exit, Math.max(first, last));
            if (entry > exit) return -1D;
        }
        return entry;
    }

    // --- forge lava network (§6.6) ---------------------------------------

    /**
     * Re-seat the forge relief for the current tower phase.
     *
     * <p>Every accepted Ram collision changes the phase, and the bottom level has
     * to change with it: the old network is restored to its journaled originals
     * first, then the floor is announced and only after
     * {@link WaveSixForgePolicy#CARVE_WARNING_TICKS} of cracking does the new,
     * larger mask give way. Nothing is written while the party still stands on a
     * cell that is about to be dug.</p>
     */
    private void refreshForgeTerrain() {
        WaveSixTowerPolicy.Phase phase = towerPhase();
        if (!ownsActiveForge(phase)) {
            clearForgeTerrain();
            forgePhase = null;
            forgeApplyAt = -1;
            return;
        }
        if (phase == forgePhase) return;
        forgePhase = phase;
        forgePlan = WaveSixForgePolicy.cells(phase);
        forgeAttempts = 0;
        clearForgeTerrain();
        announceForgeCarve(phase);
        forgeApplyAt = tick + WaveSixForgePolicy.CARVE_WARNING_TICKS;
    }

    /**
     * Keep the Ram out of its own trenches.
     *
     * <p>The forge is a real two-block relief, but the Ram is a ground walker
     * with a one-block step. Once the lava is bedded at the bottom of a trench
     * the encounter would stall with the Ram standing in it. The Ram is
     * invulnerable, so this is not a damage bug: it is a progression bug. Push
     * it back toward the dry disc inside {@link WaveSixForgePolicy#CHANNEL_START}
     * with a bounded upward impulse. The nudge is deliberately small and only
     * fires while the feet are actually below the dry floor.</p>
     */
    private boolean rescueRamFromForge() {
        if (!forgeLive() || ram == null || !ram.isValid() || ram.isDead() || pillar == null) return false;
        Location at = ram.getLocation();
        if (at.getY() > host.floorY() + .75D || at.getY() < host.floorY() - WaveSixForgePolicy.MAX_DEPTH
                || !isCarvedForgeColumn(at, forgeInstalledPhase)) return false;
        double dx = at.getX() - pillar.getX();
        double dz = at.getZ() - pillar.getZ();
        Vector inward = new Vector(-dx, 0.0D, -dz);
        if (inward.lengthSquared() < 0.25D) {
            inward = direction == null ? new Vector(1.0D, 0.0D, 0.0D)
                    : direction.clone().setY(0.0D);
        }
        inward.normalize().multiply(0.34D).setY(0.45D);
        ram.setVelocity(inward);
        ram.setFireTicks(0);
        return true;
    }

    /** Drive the announced carve; called every tick while the tower stands. */
    private void tickForgeTerrain() {
        rescueRamFromForge();
        retryPendingForgeRestore();
        if (closed || completed) return;
        if (!ownsActiveForge(towerPhase())) {
            if (forgeApplyingPhase != null || forgeInstalledPhase != null || forgeApplyAt >= 0) {
                clearForgeTerrain();
            }
            forgePhase = null;
            return;
        }
        if (forgePhase != towerPhase()) refreshForgeTerrain();
        if (forgeApplyingPhase != null) {
            if (action != Action.CHARGE_WARNING && action != Action.CHARGE && action != Action.TRAMPLE) {
                tickForgeCarve();
            }
            return;
        }
        if (forgeApplyAt < 0) return;
        if (tick < forgeApplyAt) {
            renderForgeTelegraph();
            return;
        }
        if (action == Action.CHARGE_WARNING || action == Action.CHARGE || action == Action.TRAMPLE) {
            renderForgeTelegraph();
            return;
        }
        forgeApplyAt = -1;
        applyForgeTerrain(forgePhase);
    }

    private void announceForgeCarve(WaveSixTowerPolicy.Phase phase) {
        if (!ownsActiveForge(phase)) return;
        forgeTelegraphBeat = tick - 4;
        pillar.getWorld().playSound(pillar, Sound.BLOCK_LAVA_EXTINGUISH, 2.0F, .5F);
        pillar.getWorld().playSound(pillar, Sound.BLOCK_DEEPSLATE_BREAK, 2.0F, .45F);
        host.log("RIFT_FORGE_TELEGRAPH wave6 stage=" + phase
                + " cells=" + WaveSixForgePolicy.plannedCells(phase)
                + " radius=" + String.format(java.util.Locale.ROOT, "%.1f",
                        WaveSixForgePolicy.maxRadius(phase)));
        renderForgeTelegraph();
    }

    /** Visible two-second warning: the planned floor cracks before it falls. */
    private void renderForgeTelegraph() {
        if (!ownsActiveForge(forgePhase) || tick - forgeTelegraphBeat < 4) return;
        forgeTelegraphBeat = tick;
        World world = pillar.getWorld();
        List<WaveSixForgePolicy.Cell> trench = forgePlan;
        int stride = Math.max(1, (trench.size() + 79) / 80);
        int offset = Math.floorMod(tick / 4, stride);
        for (int index = offset; index < trench.size(); index += stride) {
            WaveSixForgePolicy.Cell cell = trench.get(index);
            Location at = new Location(world, pillar.getBlockX() + cell.dx() + .5D,
                    host.floorY(), pillar.getBlockZ() + cell.dz() + .5D);
            if (!host.inArena(at)) continue;
            at.add(0D, 1.12D, 0D);
            world.spawnParticle(Particle.SMOKE, at, 1, .24D, .04D, .24D, .01D);
            if(index%3==0) world.spawnParticle(Particle.DUST,at,1,.05,.06,.05,0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(cell.depth()==WaveSixForgePolicy.MAX_DEPTH
                            ? 0xFF501F : 0xFFD66C),1.38F));
            if (cell.depth() == WaveSixForgePolicy.MAX_DEPTH) {
                world.spawnParticle(Particle.LAVA, at, 1, .08D, .02D, .08D, 0);
            }
        }
        world.playSound(pillar, Sound.BLOCK_DEEPSLATE_HIT, 1.4F, .4F);
    }

    /**
     * Carve the planned mask and fill it with real, event-owned lava.
     *
     * <p>The host journals every original BlockData before the first write, skips
     * a cell a player or the Ram occupies, and refuses a cell it cannot prove
     * safe. A single refusal is retried; three in a row leave the forge without
     * relief and say so in the log instead of silently keeping a hot floor.</p>
     */
    private void applyForgeTerrain(WaveSixTowerPolicy.Phase phase) {
        if (closed || !ownsActiveForge(phase)) return;
        if (forgeBatchId >= 0) {
            forgeApplyAt = tick + 20;
            return;
        }
        int floor = host.floorY();
        List<int[]> cells = new ArrayList<>(2048);
        List<String> materials = new ArrayList<>(2048);
        String lava = Material.LAVA.createBlockData().getAsString();
        String air = Material.AIR.createBlockData().getAsString();
        List<WaveSixForgePolicy.Cell> ordered = forgePlan.stream()
                .sorted(Comparator.comparingInt(cell -> cell.dx() * cell.dx() + cell.dz() * cell.dz()))
                .toList();
        for (WaveSixForgePolicy.Cell cell : ordered) {
            int x = pillar.getBlockX() + cell.dx();
            int z = pillar.getBlockZ() + cell.dz();
            Location top = new Location(pillar.getWorld(), x + .5D, floor, z + .5D);
            if (!host.inArena(top)) continue;
            int bottom = floor - cell.depth();
            if (bottom <= top.getWorld().getMinHeight()) continue;
            for (int level = 0; level < cell.depth(); level++) {
                cells.add(new int[]{x, floor - level, z});
                materials.add(air);
            }
            cells.add(new int[]{x, bottom, z});
            materials.add(lava);
        }
        if (cells.isEmpty()) {
            host.log("RIFT_FORGE_REFUSED wave6 stage=" + phase + " reason=no-safe-cell");
            return;
        }
        boolean routeOpen = !drySiegeRoutes(blockedColumns(cells), null).isEmpty();
        if (!routeOpen && forgeAttempts < 3) {
            Set<Column> reserve = drySiegeRoutes(Set.of(), null);
            List<WaveSixForgePolicy.Cell> adjusted = forgePlan.stream().filter(cell -> !reserve.contains(
                    new Column(pillar.getBlockX() + cell.dx(), pillar.getBlockZ() + cell.dz()))).toList();
            if (!reserve.isEmpty() && adjusted.size() < forgePlan.size()
                    && adjusted.size() >= WaveSixForgePolicy.plannedCells(phase) * .75D) {
                ++forgeAttempts;
                host.log("RIFT_FORGE_DRY_CROSSINGS stage=" + phase + " columns=" + (forgePlan.size() - adjusted.size()));
                forgePlan = adjusted;
                announceForgeCarve(phase);
                forgeApplyAt = tick + WaveSixForgePolicy.CARVE_WARNING_TICKS;
                return;
            }
        }
        int batch = routeOpen ? host.placeForgeTerrain(cells, materials) : -1;
        if (batch >= 0) {
            forgeBatchId = batch;
            forgeApplyingPhase = phase;
            host.log("RIFT_FORGE_CARVE_BEGIN wave6 stage=" + phase + " cells=" + cells.size()
                    + " planned=" + WaveSixForgePolicy.plannedCells(phase) + " batch=" + batch);
            return;
        }
        forgeAttempts++;
        host.log("RIFT_FORGE_REFUSED wave6 stage=" + phase + " attempt=" + forgeAttempts
                + " cells=" + cells.size() + " reason=" + (routeOpen ? "host-refused" : "no-charge-route"));
        if (forgeAttempts < 3) forgeApplyAt = tick + 40;
    }

    private void tickForgeCarve() {
        if (!ownsActiveForge(forgeApplyingPhase) || forgeRestorePending) {
            clearForgeTerrain();
            return;
        }
        ForgeProgress progress = host.advanceForgeTerrain(forgeBatchId);
        if (progress == ForgeProgress.IN_PROGRESS) return;
        if (progress == ForgeProgress.FAILED) {
            clearForgeTerrain();
            if (++forgeAttempts < 3) {
                announceForgeCarve(forgePhase);
                forgeApplyAt = tick + WaveSixForgePolicy.CARVE_WARNING_TICKS;
            }
            return;
        }
        forgeInstalledPhase = forgeApplyingPhase;
        forgeApplyingPhase = null;
        forgeAttempts = 0;
        host.log("RIFT_FORGE_BUILT wave6 stage=" + forgeInstalledPhase + " batch=" + forgeBatchId);
        pillar.getWorld().playSound(pillar, Sound.BLOCK_LAVA_POP, 2.0F, .6F);
        pillar.getWorld().playSound(pillar, Sound.BLOCK_FIRE_AMBIENT, 1.6F, .55F);
    }

    /** Stop the lava and restore every journaled cell, in the host's order. */
    private void clearForgeTerrain() {
        forgeApplyAt = -1;
        forgeApplyingPhase = null;
        forgeInstalledPhase = null;
        if (forgeBatchId < 0) {
            forgeRestorePending = false;
            forgeRestoreRetryAt = -1;
            forgeRestoreFailures = 0;
            return;
        }
        forgeRestorePending = true;
        if (closed) {
            forgeRestoreRetryAt = -1;
            retryPendingForgeRestore();
        } else if (forgeRestoreRetryAt < 0) {
            forgeRestoreRetryAt = tick + 1;
        }
    }

    /**
     * Retry a restore the host refused earlier.
     *
     * <p>A failed clear leaves real lava blocks journaled under an event owner.
     * The batch is deliberately retained until the host confirms the restore,
     * because dropping the id would strand the relief until a server restart.
     * </p>
     */
    private void retryPendingForgeRestore() {
        if (!forgeRestorePending || forgeBatchId < 0) return;
        if (forgeRestoreRetryAt >= 0 && tick < forgeRestoreRetryAt) return;
        ForgeProgress progress = closed
                ? (host.clearForgeTerrain(forgeBatchId) ? ForgeProgress.COMPLETE : ForgeProgress.FAILED)
                : host.coolForgeTerrain(forgeBatchId);
        if (progress == ForgeProgress.COMPLETE) {
            forgeBatchId = -1;
            forgeInstalledPhase = null;
            forgeRestorePending = false;
            forgeRestoreRetryAt = -1;
            forgeRestoreFailures = 0;
            host.log("RIFT_FORGE_CLEARED wave6 retry");
            if (!closed && ramDefeated && pillarSkeletonDefeated && !hasPendingSwarms() && activeSwarm.isEmpty()) {
                commitActorProgress("forge-restoration-checkpoint-failed");
            }
            return;
        }
        if (progress == ForgeProgress.IN_PROGRESS) {
            forgeRestoreRetryAt = tick + 1;
            return;
        }
        forgeRestoreRetryAt = tick + 40;
        host.log("RIFT_FORGE_RESTORE_PENDING wave6 batch=" + forgeBatchId);
        if (!closed && ++forgeRestoreFailures >= 3) {
            suspendForRecovery("forge-terrain-restore-blocked");
        }
    }

    /** Whether the real relief is currently in the world. */
    private boolean forgeLive() {
        return forgeBatchId >= 0 && !forgeRestorePending && ownsActiveForge(forgeInstalledPhase);
    }

    /**
     * A burn sample applies only when the planned cell is really carved.
     *
     * <p>The plan is a request: a cell can be skipped because a body stood on it,
     * a chunk was unavailable, or the host refused it. Reading the real block
     * keeps the pulse honest and never burns a player through an untouched
     * floor.</p>
     */
    private boolean burnsInstalledRelief(Player player, WaveSixTowerPolicy.Phase phase) {
        if (player == null || pillar == null || phase == null) return false;
        Location at = player.getLocation();
        double dx = at.getBlockX() - pillar.getBlockX();
        double dz = at.getBlockZ() - pillar.getBlockZ();
        if (!WaveSixForgePolicy.burns(phase, dx, dz, at.getY() - (host.floorY() + 1.0D))) {
            return false;
        }
        return isCarvedForgeColumn(at, phase);
    }

    private boolean isCarvedForgeColumn(Location at, WaveSixTowerPolicy.Phase phase) {
        World world = at.getWorld();
        if (!world.equals(pillar.getWorld())) return false;
        int x = at.getBlockX(), z = at.getBlockZ(), y = host.floorY();
        int depth = WaveSixForgePolicy.depthAt(phase, x - pillar.getBlockX(), z - pillar.getBlockZ());
        if (depth <= 0 || y - depth < world.getMinHeight() || y >= world.getMaxHeight()
                || !world.isChunkLoaded(x >> 4, z >> 4)) return false;
        return world.getBlockAt(x, y, z).isPassable()
                && host.ownsForgeLava(forgeBatchId, world, x, z)
                && world.getBlockAt(x, y - depth, z).getType() == Material.LAVA;
    }

    /**
     * Overtime burn on the real relief.
     *
     * <p>The lava blocks already hurt whoever stands in them; this pulse is the
     * tower's own forge damage, so the hazard is a mechanic with a rhythm rather
     * than a silent environmental accident. It only runs while the journaled
     * relief is actually present, so a refused build can never burn a player
     * through a dry floor.</p>
     */
    private void showForgeVents(WaveSixTowerPolicy.Phase live, boolean burst) {
        int count = forgePlan.size();
        if (count == 0) return;
        int samples = Math.min(count, burst ? 32 : 12);
        for (int i=0; i<samples; i++) {
            var cell = forgePlan.get((i*count/samples + tick/4) % count);
            Location vent = new Location(pillar.getWorld(), pillar.getBlockX()+cell.dx()+.5,
                    host.floorY()+1.04, pillar.getBlockZ()+cell.dz()+.5);
            if (!isCarvedForgeColumn(vent, live)) continue;
            vent.getWorld().spawnParticle(Particle.FLAME, vent, burst ? 6 : 2, .16,.07,.16, burst ? .14 : .025);
            if (burst) vent.getWorld().spawnParticle(Particle.LAVA, vent, 1, .1,.05,.1, 0);
        }
    }

    private void tickForge(List<Player> players, WaveSixTowerPolicy.Phase phase) {
        if (tick % 6 == 0 && forgeLive()) showForgeVents(forgeInstalledPhase, false);
        WaveSixTowerPolicy.Phase live = forgeInstalledPhase;
        if (!forgeLive() || tick % WaveSixTowerPolicy.FORGE_PULSE_TICKS != 0) {
            return;
        }
        for (Player player : players) {
            if (player == null || player.isDead() || !player.getWorld().equals(pillar.getWorld())) {
                continue;
            }
            if (!burnsInstalledRelief(player, live)) continue;
            if (host.damage(ram, player, WaveSixTowerPolicy.forgeDamage(live))) {
                player.setFireTicks(Math.max(player.getFireTicks(), 40));
                player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().clone().add(0, .2D, 0),
                        8, .35D, .1D, .35D, .01D);
            }
        }
    }


    private void charge(List<Player> players) {
        int elapsed = tick - actionTick;
        if (elapsed >= RiftRamPolicy.CHARGE_TIMEOUT_TICKS) { recover(); return; }
        double acceleration = Math.min(1D, .45D + (elapsed - 1) * .09D);
        Location from = ram.getLocation();
        double step = RiftRamPolicy.chargeSpeed(impacts) * acceleration;
        Location to = from.clone().add(direction.clone().multiply(step));
        BoundingBox body = ram.getBoundingBox();
        ChargeContact contact = firstChargeContact(from, to, body);
        // Test the real corridor up to the face of the first owned collider.
        // A foreign wall or a gap before that face must still stop the run.
        Location travelled = contact == null ? to : from.clone()
                .add(direction.clone().multiply(Math.max(0D, step * contact.entry() - .025D)));
        BoundingBox feetRelative = body.clone().shift(-from.getX(), -from.getY(), -from.getZ());
        if (!walkLineOpen(from, travelled, feetRelative, Set.of())) {
            recover();
            return;
        }
        if (from.distance(travelled) > .001D) {
            if (!host.move(ram, travelled) || ram.getLocation().distance(travelled) > .06D) {
                recover();
                return;
            }
            resolveChargePlayers(players, from, travelled, body);
        }
        if (closed || !host.active()) return;
        if (contact != null) {
            Construction obstacle = contact.obstacle();
            if (obstacle != null) {
                if (retireStructure(obstacle)) {
                    structures.remove(obstacle);
                    // Bait a charge into a signal pylon to interrupt the next barrage.
                    if (!obstacle.wall && skeletonAlive()) {
                        skeletonCast = null;
                        hailVolleys.clear();
                        skeletonNextCastTick = Math.max(skeletonNextCastTick, tick + 80);
                        host.pose(pillarSkeleton, "WAVE_RECOVER", 20);
                        pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                                Sound.BLOCK_AMETHYST_BLOCK_BREAK, 2F, .58F);
                    }
                    nextTowerActionTick = Math.max(nextTowerActionTick, tick + 50);
                }
                lastCharge = tick;
                begin(Action.BARRIER_HIT);
            } else if (!banked && tick - nextPillarTick >= 20) impact();
            else recover();
            return;
        }
        if (elapsed % 3 == 0) chargeTell(null, RiftRamPolicy.chargeWindupTicks());
        if (elapsed % 6 == 0) ram.getWorld().playSound(travelled, Sound.ENTITY_RAVAGER_STEP, 1.4F, .7F);
    }

    private void resolveChargePlayers(List<Player> players, Location from, Location travelled, BoundingBox body) {
        for (Player player : players) {
            if (closed || !host.active()) return;
            if (player == null || player.isDead() || !from.getWorld().equals(player.getWorld())
                    || chargeHits.contains(player.getUniqueId())) continue;
            BoundingBox victim = player.getBoundingBox();
            double entry = chargeEntry(from, travelled, body, victim.getMinX(), victim.getMinY(), victim.getMinZ(),
                    victim.getMaxX(), victim.getMaxY(), victim.getMaxZ());
            if (entry < 0D) continue;
            chargeHits.add(player.getUniqueId());
            if (host.damage(ram, player, RiftRamPolicy.CHARGE_DAMAGE)
                    && !closed && host.active() && !player.isDead() && !chargeStunned(player)) {
                chargeStuns.put(player.getUniqueId(), new ChargeStun(player.getWorld().getUID(),
                        tick + RiftRamPolicy.CHARGE_STUN_TICKS));
                player.setVelocity(new Vector(0D, Math.min(0D, player.getVelocity().getY()), 0D));
                player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,
                        RiftRamPolicy.CHARGE_BLINDNESS_TICKS, 0));
                ram.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ATTACK, 1.2F, .8F);
            }
        }
    }

    public boolean chargeStunned(Player player) {
        if (closed || completed || ramDefeated || player == null || !host.active()) return false;
        ChargeStun stun = chargeStuns.get(player.getUniqueId());
        return stun != null && stun.endsAt() > tick && stun.world().equals(player.getWorld().getUID());
    }

    public void releaseChargeStun(UUID player) {
        chargeStuns.remove(player);
    }

    private void impact() {
        if(action!=Action.CHARGE || banked || pillarId==null
                || impacts>=RiftRamPolicy.REQUIRED_IMPACTS) return;
        banked=true; impacts++; lastCharge=tick;
        // The roster decides whether this collision SPENT the pillar. An ordinary
        // pillar dies to its first hit; the final pillar absorbs three, cracking
        // visibly on each, and only the third brings it down.
        int pillarOrdinal = RiftRamPolicy.pillarOrdinal(impacts - 1);
        boolean spent = !RiftRamPolicy.isFinalPillar(pillarOrdinal)
                || RiftRamPolicy.impactsRemainingOnPillar(impacts) == 0;
        // Per-pillar absorption, not the encounter total: an ordinary pillar is
        // always 1, and the final one counts 1, 2, 3 and then resets with it.
        pillarImpacts = spent ? 0 : pillarImpacts + 1;
        Location struck = pillar.clone();
        if (spent) {
            dropPillarSkeleton();
            pillarId=null; pillar=null; nextPillarTick=tick+35;
            int requested = RiftRamSwarmPolicy.requestedFor(pillarOrdinal,
                    RiftRamPolicy.releasePressureBonus(scalePlayers));
            // Book the whole release before spawning. The living cap limits admission, not debt.
            swarmReleases.putIfAbsent(pillarOrdinal, new SwarmRelease(struck, requested, 0));
        }
        begin(Action.STUN);
        if(!host.checkpoint()) { fail("impact-checkpoint-failed"); return; }
        presentPillarImpact(struck, spent, impacts == RiftRamPolicy.REQUIRED_IMPACTS);
        if (spent) {
            // A surviving marksman rides the falling pillar down rather than
            // being deleted with it: it lands and keeps fighting on the floor.
            if (closed) return;
            if (!clearPillar()) { fail("pillar-collider-restore-pending"); return; }
            dust(struck.clone().add(0,1.5,0),100,1.2,1.5);
            struck.getWorld().playSound(struck,Sound.BLOCK_DEEPSLATE_BREAK,2,.6f);
            struck.getWorld().playSound(ram.getLocation(),Sound.BLOCK_ANVIL_BREAK,2,.75f);
        } else {
            // A surviving pillar must show that the collision landed on IT,
            // not that the party hit a wall for nothing.
            crackPillar();
            if (closed) return;
            dust(struck.clone().add(0,1.5,0),40,.7,.6);
            struck.getWorld().playSound(struck,Sound.BLOCK_DEEPSLATE_HIT,2,.55f);
            struck.getWorld().playSound(ram.getLocation(),Sound.ENTITY_IRON_GOLEM_HURT,1.8f,.7f);
        }
        shedArmorPlate();
        // impact() already entered STUN before the durable checkpoint. Re-entering
        // here replayed its sound and presentation for the same accepted collision.
        hold(); host.visualsChanged();
    }

    /**
     * The N23-P1-10 moving arena-wide earthquake.
     *
     * <p>Replaces the old single stationary radius-12 seam. The Ram stampedes
     * while making a bounded 5..6 footfalls at a one-second cadence; each
     * deliberate foot contact owns exactly one expanding front that travels out
     * to the arena edge. Because a front lives 1.2 s while the next foot lands
     * after 1.0 s, two fronts are normally visible at different radii — the
     * owner-approved reading of "3+ pulse fronts exist at different stages".
     * The whole Trample lasts 5.8-6.8 s, inside the pinned 5-7 s window. A
     * grounded player who does not jump is hit once per front that sweeps them;
     * a timed jump (or a raised block) clears it. Each front carries its own
     * resolved set, so a player can be caught by more than one front, but no
     * single front can hit them twice.</p>
     */
    private void trample(List<Player> players) {
        if (ram == null || !ram.isValid()) { begin(Action.RECOVER); return; }
        int elapsed=tick-actionTick;
        if(elapsed>=RamMovingEarthquakePolicy.totalTicks(trampleBeats)) {
            trampleRoster.clear(); trampleHits.clear(); trampleFronts.clear();
            begin(Action.RECOVER); return;
        }
        // Commit to the warned chase for one stride. A runner who dodged a
        // previous crest can draw the next one away from wounded teammates.
        int latest=RamMovingEarthquakePolicy.beatIndex(trampleBeats,elapsed);
        if (!ram.hasAI()) ram.setAI(true);
        var pursuit = ram.getTarget();
        if (latest != trampleWarnedBeat || pursuit == null || !pursuit.isValid()
                || !trampleRoster.contains(pursuit.getUniqueId()) || !players.contains(pursuit)) {
            Player chosen = null;
            double best = Double.POSITIVE_INFINITY;
            Location hoof = ram.getLocation();
            for (Player runner : players) {
                if (!trampleRoster.contains(runner.getUniqueId()) || runner.getWorld() != ram.getWorld()) continue;
                double score = hoof.distance(runner.getLocation())
                        + (trampleHits.contains(runner.getUniqueId()) ? 5.0D : 0.0D);
                if (score < best) { best = score; chosen = runner; }
            }
            if (chosen != pursuit) ram.setTarget(chosen);
        }
        if(latest!=trampleWarnedBeat) {
            trampleWarnedBeat=latest;
            // A readable ground tell under the approaching foot, so the party
            // can see where the next front starts and time the jump.
            dust(ram.getLocation(),32,1.3,.12);
            ram.getWorld().playSound(ram.getLocation(),Sound.ENTITY_RAVAGER_STEP,1.5f,.7f);
        }
        // Release every footfall whose tell has elapsed from the CURRENT hoof
        // contact, and retire fronts that have finished travelling. A server
        // hiccup can release two due beats in one frame; both keep their own
        // origin and damage set, and the cast still ends on the frozen timeline.
        while(trampleNextFrontBeat<=latest
                && elapsed>=RamMovingEarthquakePolicy.frontStartTick(trampleNextFrontBeat)) {
            int beat=trampleNextFrontBeat++;
            Location contact=ram.getLocation().clone();
            trampleFronts.add(new TrampleFront(contact,beat,elapsed));
            host.footfall(ram, contact, beat == trampleBeats - 1);
            dust(contact,24,1.5,.3);
            ram.getWorld().playSound(contact,Sound.ENTITY_RAVAGER_STEP,2.1f,.5f);
            ram.getWorld().playSound(contact,Sound.BLOCK_ANVIL_LAND,1.4f,beat == trampleBeats - 1 ? .35f : .55f + beat * .08f);
        }
        Set<UUID> eligible=new HashSet<>();
        for(Player p:players) eligible.add(p.getUniqueId());
        for(TrampleFront front : new ArrayList<>(trampleFronts)) {
            int intoFront=front.intoFront(elapsed);
            if(intoFront>RamMovingEarthquakePolicy.BEAT_FRONT_TICKS) {
                trampleFronts.remove(front);
                continue;
            }
            if(intoFront<1) continue;
            double radius=RamMovingEarthquakePolicy.frontRadius(intoFront);
            drawTrampleFront(players,front,radius);
            double damage=RamMovingEarthquakePolicy.damageFor(front.beat,trampleBeats);
            for(Player p:players) {
                if(!trampleRoster.contains(p.getUniqueId())
                        || !p.getWorld().equals(front.origin.getWorld())) continue;
                double distance=Math.hypot(p.getX()-front.origin.getX(),p.getZ()-front.origin.getZ());
                // Crossing above the crest spends this front, even if the player
                // lands in its trailing tolerance band on the next tick.
                double feet=p.getY()-host.floorY()-1;
                if(distance>=front.radius && distance<=radius && (!p.isOnGround() || feet>0.55D)) {
                    front.resolved.add(p.getUniqueId());
                    continue;
                }
                if(RamMovingEarthquakePolicy.frontHits(distance,feet,p.isOnGround(),
                        front.radius,radius,front.resolved.contains(p.getUniqueId()))) {
                    // Resolve once per front, but only an ACCEPTED damage
                    // application becomes a hit: a protected or otherwise refused
                    // body must not be recorded as struck nor receive the
                    // secondary slow, so the shown front never disagrees with an
                    // accepted receipt.
                    front.resolved.add(p.getUniqueId());
                    if(!host.damage(ram,p,damage)) continue;
                    trampleHits.add(p.getUniqueId());
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                            RamMovingEarthquakePolicy.BEAT_SLOW_TICKS,
                            RamMovingEarthquakePolicy.BEAT_SLOW_AMPLIFIER));
                    p.getWorld().playSound(p.getLocation(),Sound.BLOCK_ANVIL_LAND,0.9F,0.55F);
                }
            }
            front.radius=radius;
        }
        trampleRoster.retainAll(eligible);
    }

    /** One live expanding earthquake front with its own origin and hit receipt set. */
    private static final class TrampleFront {
        final Location origin;
        final int beat;
        final int footfallTick;
        double radius;
        final Set<UUID> resolved = new HashSet<>();

        TrampleFront(Location origin, int beat, int footfallTick) {
            this.origin = origin;
            this.beat = beat;
            this.footfallTick = footfallTick;
        }

        int intoFront(int now) {
            return now - footfallTick + 1;
        }
    }

    /**
     * The bounded particle front for one footfall.
     *
     * <p>A ground seam, a lifted lip and a sparse debris lift share the one fast
     * moving edge so the party can read where the front is and when to jump. The
     * sample count is capped by the host's particle budget and drawn only for
     * nearby viewers, so a large party cannot multiply the cost.</p>
     */
    private void drawTrampleFront(List<Player> viewers, TrampleFront front, double radius) {
        if(front.origin==null) return;
        if (front.intoFront(tick-actionTick) % 2 == 0) return;
        int samples=Math.max(12,Math.min(Math.min(36,host.particleBudget()/6),
                (int)Math.ceil(2*Math.PI*Math.max(1.0D,radius)/.65)));
        double floor = host.floorY() + 1.0D;
        var stone = Material.DEEPSLATE.createBlockData();
        boolean finale = front.beat == trampleBeats - 1;
        var hotSeam = new Particle.DustOptions(Color.fromRGB(finale ? 0xFFAD42 : 0xD48DFF), finale ? 1.5F : 1.1F);
        List<Player> nearby = viewers.stream().filter(viewer -> viewer.getWorld().equals(front.origin.getWorld()))
                .filter(viewer -> viewer.getLocation().distanceSquared(front.origin) <= (radius + 36) * (radius + 36))
                .toList();
        for (int i = 0; i < samples; i++) {
            // Offset successive samples by half a cell to fill the moving arc
            // without doubling the packet budget on wide fronts.
            double phase = ((front.intoFront(tick-actionTick) / 2) & 1) * .5D;
            double angle = 2 * Math.PI * (i + phase) / samples;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double crest = (finale ? .64D : .36D) + .23D * Math.abs(Math.sin(angle * 5 + front.beat * .8D));
            Location seam = new Location(front.origin.getWorld(),
                    front.origin.getX() + cos * radius, floor + .08D, front.origin.getZ() + sin * radius);
            if (!host.inArena(seam)) continue;
            Location lip = seam.clone().add(-cos * .23D, crest, -sin * .23D);
            for (Player viewer : nearby) {
                viewer.spawnParticle(Particle.DUST, seam, 1, .07, .06, .07, 0, hotSeam);
                if ((i & 1) == 0) viewer.spawnParticle(Particle.BLOCK, lip, 1, .13, crest * .35, .13, .025, stone);
                if ((i & 3) == 0) viewer.spawnParticle(Particle.ASH, lip, 2, .22, crest * .45, .22, .035);
            }
        }
    }
    private void presentPillarImpact(Location struck, boolean collapsed, boolean finalCollapse) {
        double size = finalCollapse ? 5.5D : collapsed ? 3.7D : 2.25D;
        int facets = finalCollapse ? 24 : 16;
        var color = new Particle.DustOptions(Color.fromRGB(finalCollapse ? 0xFFD6FF : 0xC55EED), 1.5F);
        List<Player> nearby = host.players().stream()
                .filter(player -> player.getWorld().equals(struck.getWorld()))
                .filter(player -> player.getLocation().distanceSquared(struck) < 48 * 48)
                .toList();
        for (int index = 0; index < facets; index++) {
            double phi = 2 * Math.PI * index / facets;
            double edge = size * (.78D + .22D * Math.cos(phi * 4D));
            Location seam = struck.clone().add(Math.cos(phi) * edge, .16D, Math.sin(phi) * edge);
            if (!host.inArena(seam)) continue;
            Location debris = seam.clone().add(0, (index % 3 + 1) * (collapsed ? .44D : .22D), 0);
            for (Player viewer : nearby) {
                viewer.spawnParticle(Particle.DUST, seam, 2, .08D, .04D, .08D, 0D, color);
                viewer.spawnParticle(Particle.ELECTRIC_SPARK, debris, 2, .18D, .23D, .18D, .04D);
            }
        }
        for (Player viewer : nearby) {
            viewer.playSound(struck, collapsed ? "copimineclient:score/crumble" : "copimineclient:score/cleave",
                    org.bukkit.SoundCategory.BLOCKS, collapsed ? 1.05F : .74F, finalCollapse ? .78F : 1F);
        }
        struck.getWorld().playSound(struck, finalCollapse ? Sound.ENTITY_WARDEN_SONIC_BOOM
                : Sound.BLOCK_AMETHYST_CLUSTER_BREAK, finalCollapse ? 2.1F : 1.15F, collapsed ? .53F : .88F);
    }

    private void dust(Location at,int count,double spread,double height) {
        for(Player viewer:host.players()) if(viewer.getWorld().equals(at.getWorld()) && viewer.getLocation().distanceSquared(at)<48*48)
            viewer.spawnParticle(Particle.BLOCK,at,count,spread,height,spread,0,Material.DEEPSLATE.createBlockData());
    }
    /**
     * Keep the Ravager above the floor while its armour holds.
     *
     * <p>This is a floor, not healing: the damage lands and the bar moves, but a
     * burst cannot end the encounter before the fifth pillar. Without it the
     * whole mechanic is optional and a geared party skips the fight.</p>
     */
    private void enforceHealthFloor() {
        double maximum = ram.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue();
        double floor = RiftRamPolicy.healthFloor(impacts, maximum);
        if (ram.getHealth() < floor) ram.setHealth(floor);
    }

    private void refreshMissingDisplays() {
        if (pillar != null) repairPillarDisplays();
    }

    private void showSiegeAscent(double t) {
        boolean main=RiftRamPolicy.pillarOrdinal(impacts)==5;
        int n=main ? 48 : 24;
        double height=RiftRamPolicy.pillarSilhouetteHeight(impacts);
        World world=pillar.getWorld();
        for(int i=0;i<n;i++) {
            double a=2*Math.PI*i/n+2.6*t;
            double r=(main ? 6.4 : 3.15)*(1.36-.61*t);
            Location point=pillar.clone().add(Math.cos(a)*r,.22+height*t*(.85+.14*Math.cos(a*4)),Math.sin(a)*r);
            if(!host.inArena(point)) continue;
            world.spawnParticle(i%3==0 ? Particle.END_ROD : Particle.ELECTRIC_SPARK,point,1,.05,.09,.05,.008);
            if(main && i%4==0) {
                Location column=pillar.clone().add(Math.cos(a)*r,.18,Math.sin(a)*r);
                world.spawnParticle(Particle.FLAME,column,3,.12,.68,.12,.045);
            }
        }
        if(main && t>=.99D) world.playSound(pillar,Sound.BLOCK_END_PORTAL_SPAWN,1.8F,.52F);
    }

    private void siegeAccent() {
        if (ram == null || !ram.isValid() || ram.isDead() || tick % 3 != 0) return;
        Location base=ram.getLocation();
        double a=Math.toRadians(base.getYaw());
        double size=ram.getWidth()*.47;
        boolean drive=action==Action.CHARGE || action==Action.CHARGE_WARNING;
        boolean earth=action==Action.TRAMPLE || action==Action.TRAMPLE_WARN;
        if(!drive && !earth && action!=Action.STUN && action!=Action.BARRIER_HIT) return;
        for(int i=0;i<16;i++) {
            double angle=i*Math.PI/8+tick*.19;
            double radius=earth ? size*(1.12+.31*Math.cos((tick-actionTick)*.29)) : size;
            double side=drive ? (i%2==0?1:-1)*radius : Math.cos(angle)*radius;
            double fore=drive ? size*(1.15D-i*.1D) : Math.sin(angle)*radius;
            double y=drive ? .35+ram.getHeight()*(1-i/16D)*.65 : earth ? .19 : ram.getHeight()+.28*Math.sin(angle*3);
            Location at=base.clone().add(Math.cos(a)*side-Math.sin(a)*fore,y,Math.sin(a)*side+Math.cos(a)*fore);
            base.getWorld().spawnParticle(drive?Particle.FLAME:earth?Particle.CRIT:Particle.ELECTRIC_SPARK,
                    at,1,.055,.09,.055,.018);
        }
    }

    private void updateDisplays() {
        siegeAccent();
        if(pillar!=null && tick-nextPillarTick<=20) {
            double progress=Math.clamp((tick-nextPillarTick)/20D,0D,1D);
            if(tick%2==0) showSiegeAscent(progress);
            for(BlockDisplay display:pillarDisplays) {
                Location rest=pillarRestPositions.get(display.getUniqueId());
                // A cosmetic emergence frame must never abort the encounter: a
                // refused move is retried, and a display whose rest transform was
                // lost is simply skipped.
                if(rest==null) continue;
                double tier = Math.clamp((rest.getY()-pillar.getY()) /
                        Math.max(1D,RiftRamPolicy.pillarSilhouetteHeight(impacts)),0D,1D);
                double lift = Math.clamp((progress-tier*.29D)/.71D,0D,1D);
                double shift = (1-lift*lift*(3-2*lift));
                Location target=rest.clone().add((rest.getX()-pillar.getX())*.25D*shift,
                        -(3D+5*tier)*shift,(rest.getZ()-pillar.getZ())*.25D*shift);
                if(!host.move(display,target) && progress>=1D) {
                    // The LAST frame is the one that matters: if it is refused the
                    // display would stay underground for the pillar's whole life,
                    // so keep the rest position pending until a move succeeds.
                    pillarSettlePending = true;
                }
            }
        } else if(pillar!=null && pillarSettlePending) {
            // Finish a refused final emergence frame even after the window closed.
            pillarSettlePending = false;
            for(BlockDisplay display:pillarDisplays) {
                Location rest=pillarRestPositions.get(display.getUniqueId());
                if(rest==null) continue;
                if(!host.move(display,rest.clone())) pillarSettlePending = true;
            }
        }
        updateDebris();
    }

    /**
     * Moves and expires the debris bodies.
     *
     * <p>Shed plates keep flying after the Ram dies: they are already in the
     * air, and dropping their update on death would freeze them mid-tumble.
     * Called from the normal frame and from the post-defeat branch.</p>
     */
    private void updateDebris() {
        for(Iterator<Debris> it=debris.iterator();it.hasNext();) {
            Debris d=it.next(); int age=tick-d.born();
            int lifetime=d.plate()?RiftRamPolicy.PLATE_DEBRIS_LIFETIME_TICKS:30;
            if (age >= lifetime || !d.display().isValid()) { host.remove(d.display()); it.remove(); continue; }
            float spin=d.plate()?(float)RiftRamPolicy.plateSpin(age,d.born()):age*.18f;
            Quaternionf rotation=new Quaternionf().rotateXYZ(spin,spin*.65f,spin*.4f);
            RiftRamPolicy.PlateFlight flight=RiftRamPolicy.plateFlight(
                    d.velocity().getX(),d.velocity().getY(),d.velocity().getZ(),
                    age,d.start().getY(),host.floorY()+1D);
            Location at=d.start().clone().add(flight.x(),flight.y(),flight.z());
            if(d.plate()) {
                // A block display rotates around its centre. Once the plate is
                // tumbling on its side, clamping the centre to the floor would
                // push a corner through the ground, so the real lowest corner
                // decides the landing height.
                Vector3f size=d.display().getTransformation().getScale();
                double clearance=plateRestClearance(size,rotation);
                double free=d.start().getY()+RiftRamPolicy.plateHeight(d.velocity().getY(),age);
                at.setY(Math.max(host.floorY()+clearance+.02D,free));
            }
            host.move(d.display(), at);
            Transformation t=d.display().getTransformation();
            d.display().setTransformation(new Transformation(t.getTranslation(),
                    rotation,t.getScale(),t.getRightRotation()));
        }
    }

    /** World position of an authored plate socket for the current Ram pose. */
    private Location plateWorldLocation(Vector offset,double yaw) {
        return ram.getLocation().clone().add(
                offset.getX()*Math.cos(yaw)-offset.getZ()*Math.sin(yaw),
                offset.getY(),
                offset.getX()*Math.sin(yaw)+offset.getZ()*Math.cos(yaw));
    }

    /** Clearance of the lowest rotated corner of a plate above its centre. */
    private static double plateRestClearance(Vector3f size,Quaternionf rotation) {
        Vector3f xAxis=rotation.transform(new Vector3f(1F,0F,0F));
        Vector3f yAxis=rotation.transform(new Vector3f(0F,1F,0F));
        Vector3f zAxis=rotation.transform(new Vector3f(0F,0F,1F));
        return RiftRamPolicy.plateRestClearance(size.x*.5D,size.y*.5D,size.z*.5D,
                xAxis.y,yAxis.y,zAxis.y);
    }
    private boolean hasPendingSwarms() {
        return swarmReleases.values().stream().anyMatch(release -> release.admitted < release.count);
    }

    private String swarmSlot(int pillarOrdinal, int index) {
        return persistentId + ":" + pillarOrdinal + ":" + index;
    }

    /**
     * The approved elite archetype for one deterministic pack slot.
     *
     * <p>Master V7 §22.2 retired the Endermite-only release: every shattered
     * pillar now mixes the canonical zombie/skeleton/spider/enderman roles, so
     * the pack changes shape from release to release instead of repeating one
     * small body.</p>
     */
    private static Class<? extends Mob> swarmClass(RiftRamSwarmPolicy.Archetype archetype) {
        return switch (archetype) {
            case ZOMBIE -> Zombie.class;
            case SKELETON -> Skeleton.class;
            case SPIDER -> Spider.class;
            case ENDERMAN -> Enderman.class;
        };
    }

    private void tickSwarms(List<Player> players) {
        if (players.isEmpty() || tick % SWARM_RETRY_INTERVAL != 0) return;
        Set<UUID> activePlayers = new HashSet<>();
        for (Player player : players) activePlayers.add(player.getUniqueId());
        for (UUID id : activeSwarm) {
            Mob actor = swarmActors.get(id);
            if (actor == null || !actor.isValid() || actor.isDead()) {
                Entity loaded = Bukkit.getEntity(id);
                if (loaded instanceof Mob candidate && candidate.isValid() && !candidate.isDead() && host.owns(candidate)) {
                    actor = candidate;
                    swarmActors.put(id, actor);
                } else {
                    int missing = swarmMissingSince.computeIfAbsent(id, ignored -> tick);
                    if (tick - missing >= SWARM_RECOVERY_GRACE) {
                        suspendForRecovery("missing-swarm-body:" + id);
                        return;
                    }
                    continue;
                }
            }
            swarmMissingSince.remove(id);
            LivingEntity current = actor.getTarget();
            if (!(current instanceof Player player) || !activePlayers.contains(player.getUniqueId())) {
                actor.setTarget(nearest(actor.getLocation(), players));
            }
        }
        if (!hasPendingSwarms()) return;
        int room = RiftRamPolicy.SWARM_CAP - activeSwarm.size();
        if (room <= 0) {
            for (SwarmRelease release : swarmReleases.values()) release.lastProgress = -1;
            return;
        }
        boolean changed = false;
        for (var entry : swarmReleases.entrySet()) {
            SwarmRelease release = entry.getValue();
            if (release.admitted >= release.count || room <= 0 || tick < release.nextAttempt) continue;
            release.nextAttempt = tick + 10;
            if (release.lastProgress < 0) release.lastProgress = tick;
            while (room > 0 && release.admitted < release.count) {
                int ordinal = entry.getKey();
                int index = release.admitted;
                RiftRamSwarmPolicy.Archetype archetype =
                        RiftRamSwarmPolicy.archetypeFor(ordinal, index);
                Class<? extends Mob> type = swarmClass(archetype);
                Location site = swarmSpawnSite(release.site, archetype, ordinal + index);
                if (site == null) break;
                Mob actor = site.getWorld().spawn(site, type, born -> {
                    born.getPersistentDataContainer().set(SWARM_SLOT, SWARM_DATA, swarmSlot(ordinal, index));
                    born.setPersistent(true);
                    born.setRemoveWhenFarAway(false);
                    // Wave 2 skeletons own a triple-arrow/arrow-rain profile, so
                    // "elite swarm" must stay a WAVE MOB. `ownSwarm` promotes the
                    // roster to EVENT_KIND_ELITE, which would silently give these
                    // Wave 6 reinforcements elite HP and abilities.
                    host.own(born, true);
                });
                if (!actor.isValid() || actor.isDead()) {
                    host.remove(actor);
                    break;
                }
                swarmActors.put(actor.getUniqueId(), actor);
                activeSwarm.add(actor.getUniqueId());
                actor.setTarget(nearest(site, players));
                release.admitted++;
                release.lastProgress = tick;
                room--;
                changed = true;
            }
            if (release.admitted < release.count && tick - release.lastProgress >= SWARM_RECOVERY_GRACE) {
                suspendForRecovery("no-safe-swarm-site:" + entry.getKey() + ":" + release.admitted);
                return;
            }
        }
        if (changed && !host.checkpoint()) {
            suspendForRecovery("swarm-release-checkpoint-failed");
        }
    }

    private Location swarmSpawnSite(Location origin, RiftRamSwarmPolicy.Archetype archetype, int seed) {
        double width = archetype == RiftRamSwarmPolicy.Archetype.SPIDER ? 1.4D : 0.6D;
        double height = switch (archetype) {
            case ZOMBIE -> 1.95D;
            case SKELETON -> 1.99D;
            case SPIDER -> 0.9D;
            case ENDERMAN -> 2.9D;
        };
        if (host.swarmVolumeFree(origin, width, height)) return origin.clone();
        for (int radius = 1; radius <= 4; radius++) {
            int sideLength = 2 * radius;
            int perimeter = 4 * sideLength;
            int start = Math.floorMod(seed * 3, perimeter);
            for (int step = 0; step < perimeter; step++) {
                int index = (start + step) % perimeter;
                int side = index / sideLength;
                int along = index % sideLength;
                int x = switch (side) {
                    case 0 -> -radius + along;
                    case 1 -> radius;
                    case 2 -> radius - along;
                    default -> -radius;
                };
                int z = switch (side) {
                    case 0 -> -radius;
                    case 1 -> -radius + along;
                    case 2 -> radius;
                    default -> radius - along;
                };
                Location site = origin.clone().add(x, 0D, z);
                if (host.swarmVolumeFree(site, width, height)) return site;
            }
        }
        return null;
    }

    private void suspendForRecovery(String reason) {
        // Leave the booked UUIDs and persistent bodies available to the normal
        // restore path. Losing sight of a mob is never a death receipt.
        host.checkpoint();
        suspend();
        host.fail("RIFT_RAM:" + reason);
    }

    /** Only a real owned death or an admitted deferred swarm can advance completion. */
    public void died(UUID entity) {
        if (closed || completed || entity == null) return;
        if (Objects.equals(pillarSkeletonId, entity)) {
            if (!pillarSkeletonSpawned || pillarSkeletonDefeated) return;
            pillarSkeletonDefeated = true;
            // §6.7: a dead marksman cannot keep a volley in the air.
            cancelSkeletonProjectiles();
        } else if (Objects.equals(id(), entity)) {
            if (ramDefeated) return;
            if (impacts != RiftRamPolicy.REQUIRED_IMPACTS) {
                fail("premature-ravager-death"); return;
            }
            ramDefeated = true;
            chargeStuns.clear();
        } else {
            if (!activeSwarm.remove(entity)) return;
            swarmActors.remove(entity);
            swarmMissingSince.remove(entity);
        }
        if (ramDefeated) action = Action.DEAD;
        commitActorProgress("actor-death-checkpoint-failed");
    }

    private void commitActorProgress(String failure) {
        completed = ramDefeated && pillarSkeletonDefeated && !hasPendingSwarms()
                && activeSwarm.isEmpty() && forgeBatchId < 0;
        if (!host.checkpoint()) {
            completed = false; fail(failure); return;
        }
        // A surviving marksman remains a required combat actor after the Ram
        // dies. Neither its removal nor the Ram's corpse is a victory receipt.
        if (completed) cleanupDisplays();
    }

    /**
     * Show real damage on a pillar that survived the collision.
     *
     * <p>The final pillar absorbs three collisions, so two of them must leave a
     * mark. Each stage re-seats the display pieces lower and narrower and drops
     * the crown section further, so an intact pillar, a cracked one and one with
     * its core exposed are three different silhouettes rather than one shape
     * with a counter behind it.</p>
     */
    private void crackPillar() {
        if (pillar == null) return;
        List<PillarLayer> layers = pillarShape();
        if (!repairPillarDisplays()) {
            if (!closed) pillarColliderPending = true;
            return;
        }
        for (int index = 0; index < pillarDisplays.size(); index++) {
            BlockDisplay display = pillarDisplays.get(index);
            PillarLayer layer = layers.get(index);
            Location destination = layerOrigin(pillar, layer);
            pillarRestPositions.put(display.getUniqueId(), destination);
            if (!host.move(display, destination)) pillarSettlePending = true;
            display.setBlock(layer.material().createBlockData());
            display.setBrightness(layer.luminous() ? new Display.Brightness(15, 10) : null);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    layer.scale(), new Quaternionf()));
        }
        // §6.4 stage changes: the forge re-seats its hot surface at the new
        // radius, the cannon deck clears anything already charged, and the yard
        // stops building once it is disabled.
        refreshForgeTerrain();
        WaveSixTowerPolicy.Phase phase = WaveSixTowerPolicy.phase(RiftRamPolicy.finalPillarStage(impacts));
        if (!WaveSixTowerPolicy.cannonsActive(phase)) clearCannonVolley(true);
        if (!WaveSixTowerPolicy.constructionActive(phase)) collapseStructures(true);
        // A cracked pillar is shorter and narrower on screen, so its barrier must
        // shrink with it: otherwise the party would keep a full-height invisible
        // wall where the model already lost a section. The host clears the old
        // volume before journaling the new one, so this stays crash-safe. A
        // refusal is a presentation degradation, never a reason to abort the Ram:
        // the host already logs END_RIFT_RAM_PILLAR_COLLIDER_REFUSED, and the
        // old barrier (or none) is preferable to ending the whole wave. The
        // rebuild already cleared the old volume though, so a refusal has to be
        // retried: otherwise the standing pillar keeps no physical cover at all.
        if (host.placePillarCollider(pillar,
                RiftRamPolicy.pillarColliderHalfWidth(impacts),
                RiftRamPolicy.pillarColliderHeight(impacts))) {
            pillarColliderPending = false;
        } else {
            pillarColliderPending = true;
        }
        if (skeletonAlive() && skeletonMovement == Movement.PLATFORM && !seatSkeletonPlatform()) {
            fail("skeleton-cracked-platform-refused");
            return;
        }
        // Loose rubble reads as material that actually left the pillar. A refused
        // shard spawn is pure decoration and must not abort the encounter.
        for (int i=0;i<6;i++) {
            double angle=i*Math.PI/3;
            Location start=pillar.clone().add(Math.cos(angle)*1.1,1.4,Math.sin(angle)*1.1);
            try {
                BlockDisplay shard=block(start,Material.OBSIDIAN,new Vector3f(.22f,.18f,.3f));
                debris.add(new Debris(shard,start,new Vector(Math.cos(angle)*.1,.18,Math.sin(angle)*.1),tick,false));
            } catch (RuntimeException refusedShard) {
                // Presentation only: skip the shard, keep the pillar and the wave.
            }
        }
    }

    private double standingPillarPlatformHeight() {
        return RiftRamPolicy.pillarPlatformHeight(impacts);
    }

    private boolean onSkeletonPlatform(Location at) {
        return at != null && pillar != null && pillar.getWorld().equals(at.getWorld())
                && WaveSixPillarSkeletonPolicy.onPlatform(at.getX() - pillar.getX(),
                        at.getY() - pillar.getY(), at.getZ() - pillar.getZ(), impacts)
                && skeletonBodyClear(at);
    }

    private boolean seatSkeletonPlatform() {
        Location at = pillarSkeleton.getLocation();
        skeletonPatrolGoal = null;
        return onSkeletonPlatform(at)
                || moveSkeleton(pillar.clone().add(0, standingPillarPlatformHeight(), 0));
    }

    private static boolean sameSkeletonPosition(Location at, Location to, double tolerance) {
        return at != null && to != null && at.getWorld() != null && at.getWorld().equals(to.getWorld())
                && at.distanceSquared(to) <= tolerance * tolerance;
    }

    private boolean moveSkeleton(Location destination) {
        skeletonMoveDestination = destination.clone();
        try {
            host.move(pillarSkeleton, destination);
            return sameSkeletonPosition(pillarSkeleton.getLocation(), destination,
                    WaveSixPillarSkeletonPolicy.POSITION_TOLERANCE);
        } finally {
            skeletonMoveDestination = null;
        }
    }

    /**
     * Bring up the elite marksman on top of the final pillar.
     *
     * <p>It is a real, killable actor with its own health so the party can choose
     * to answer it while they line the Ram up. It deliberately does not carry a
     * custom model here: the runtime owns gameplay, the client owns presentation,
     * and the actor carries a stable visual id the client binds to.</p>
     */
    private void spawnPillarSkeleton() {
        if (pillar == null || pillarSkeletonSpawned) return;
        Location at = pillar.clone().add(0, standingPillarPlatformHeight(), 0);
        if (!onSkeletonPlatform(at)) return;
        try {
            pillarSkeleton = at.getWorld().spawn(at, Skeleton.class, entity -> {
                entity.setPersistent(true);
                entity.setRemoveWhenFarAway(false);
                // On the platform the server owns the actor's position through the
                // patrol moves; gravity is only switched on for the real fall.
                entity.setGravity(false);
                entity.setCustomName("Предвестник Башни Разлома");
                entity.setCustomNameVisible(false);
                entity.getAttribute(Attribute.GENERIC_MAX_HEALTH)
                        .setBaseValue(WaveSixPillarSkeletonPolicy.HEALTH);
                entity.getAttribute(Attribute.GENERIC_SCALE)
                        .setBaseValue(WaveSixPillarSkeletonPolicy.SCALE);
                entity.setHealth(WaveSixPillarSkeletonPolicy.HEALTH);
                entity.setGlowing(true);
                entity.getEquipment().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.BOW));
                entity.getEquipment().setItemInMainHandDropChance(0f);
            });
            if (!sameSkeletonPosition(pillarSkeleton.getLocation(), at,
                    WaveSixPillarSkeletonPolicy.POSITION_TOLERANCE))
                throw new IllegalStateException("skeleton-spawn-moved");
            host.own(pillarSkeleton, true);
            pillarSkeletonId = pillarSkeleton.getUniqueId();
            pillarSkeletonSpawned = true;
            pillarSkeletonDefeated = false;
            skeletonMovement = Movement.PLATFORM;
            configureSkeletonMovement();
            skeletonFallStart = 0;
            skeletonStep = 0;
            skeletonLastTriple = -1; skeletonLastBone = -1; skeletonLastMove = -1;
            skeletonLastLance = -1; skeletonLastHail = -1; skeletonLastRupture = -1;
            skeletonNextCastTick = 0;
            hailVolleys.clear();
            ruptureBolts.clear();
            at.getWorld().playSound(at, Sound.ENTITY_SKELETON_AMBIENT, 1.6f, .8f);
            host.visualsChanged();
        } catch (RuntimeException failure) {
            if (pillarSkeleton != null) host.remove(pillarSkeleton);
            pillarSkeleton = null; pillarSkeletonId = null;
            pillarSkeletonSpawned = false;
        }
    }

    /** True while the marksman is alive and still our actor. */
    private boolean skeletonAlive() {
        return !pillarSkeletonDefeated && pillarSkeleton != null
                && pillarSkeleton.isValid() && !pillarSkeleton.isDead() && host.owns(pillarSkeleton);
    }

    private void configureSkeletonMovement() {
        Bukkit.getMobGoals().removeAllGoals(pillarSkeleton);
        pillarSkeleton.getPathfinder().stopPathfinding();
        pillarSkeleton.setTarget(null);
        pillarSkeleton.setGravity(skeletonMovement != Movement.PLATFORM);
        boolean grounded = skeletonMovement == Movement.GROUNDED;
        // Physics continues with empty native goals, including during the fall.
        pillarSkeleton.setAI(skeletonMovement != Movement.PLATFORM);
        pillarSkeleton.setAware(grounded);
    }

    private void tickSkeletonPatrol() {
        Location at = pillarSkeleton.getLocation();
        if (WaveSixPillarSkeletonPolicy.shouldReposition(tick, skeletonLastMove)) {
            skeletonLastMove = tick;
            double[] offset = WaveSixPillarSkeletonPolicy.patrolOffset(++skeletonStep);
            double scale = WaveSixPillarSkeletonPolicy.platformPatrolRadius(impacts)
                    / WaveSixPillarSkeletonPolicy.PATROL_RADIUS;
            skeletonPatrolGoal = pillar.clone().add(offset[0] * scale,
                    standingPillarPlatformHeight(), offset[1] * scale);
        }
        if (skeletonPatrolGoal == null) return;
        Vector step = skeletonPatrolGoal.toVector().subtract(at.toVector());
        double length = step.length();
        if (length <= WaveSixPillarSkeletonPolicy.PATROL_SPEED) {
            skeletonPatrolGoal = null;
        } else {
            step.multiply(WaveSixPillarSkeletonPolicy.PATROL_SPEED / length);
        }
        Location next = at.add(step);
        if (length > 1e-5D && onSkeletonPlatform(next) && !moveSkeleton(next)) {
            skeletonPatrolGoal = null;
        }
    }

    /**
     * Drive the marksman: it repositions and fires real modelled volleys.
     *
     * <p>It only fires when it has a live target and the phase allows it; a dead
     * skeleton stops firing immediately because the actor no longer answers.</p>
     */
    private void tickPillarSkeleton(List<Player> players) {
        if (!skeletonAlive()) return;
        if (skeletonMovement == Movement.FALLING) {
            skeletonCast = null;
            tickSkeletonFall();
            if (closed || skeletonMovement == Movement.FALLING || !skeletonAlive()) return;
        }
        if (skeletonMovement == Movement.PLATFORM && (pillar == null || !onSkeletonPlatform(pillarSkeleton.getLocation()))) {
            if (pillar == null || !seatSkeletonPlatform()) fail("skeleton-outside-platform");
            return;
        }
        if (skeletonMovement == Movement.GROUNDED && !host.inArena(pillarSkeleton.getLocation())) {
            Location fallback = findDrySkeletonLanding(pillarSkeleton.getLocation());
            if (fallback == null || !moveSkeleton(fallback)) fail("skeleton-ground-containment-refused");
            return;
        }
        tickSkeletonProjectiles();
        if (skeletonCast != null) {
            tickSpireCast(players);
            return;
        }
        Player target = players.stream().filter(player -> player.getUniqueId().equals(skeletonFocus)
                && player.isOnline() && !player.isDead() && player.getWorld().equals(pillarSkeleton.getWorld()))
                .findFirst().orElse(null);
        if (target == null || tick >= skeletonFocusUntil) {
            List<Player> reachable = players.stream().filter(player -> player.isOnline() && !player.isDead()
                    && player.getWorld().equals(pillarSkeleton.getWorld())).toList();
            List<Player> visible = reachable.stream().filter(pillarSkeleton::hasLineOfSight).toList();
            target = nearest(pillarSkeleton.getLocation(), visible.isEmpty() ? reachable : visible);
            skeletonFocus = target == null ? null : target.getUniqueId();
            skeletonFocusUntil = tick + 60;
        }
        boolean hasTarget = target != null && pillarSkeleton.hasLineOfSight(target);
        if (hasTarget) {
            Vector toward=target.getEyeLocation().toVector().subtract(pillarSkeleton.getEyeLocation().toVector());
            double horizontal=Math.hypot(toward.getX(),toward.getZ());
            if(toward.lengthSquared()>.001D) pillarSkeleton.setRotation(
                    (float)Math.toDegrees(Math.atan2(-toward.getX(),toward.getZ())),
                    (float)-Math.toDegrees(Math.atan2(toward.getY(),horizontal)));
        }
        if (skeletonMovement == Movement.GROUNDED) {
            if(tick%10==0) {
                if(target!=null && (pillarSkeleton.getLocation().distanceSquared(target.getLocation())>64D
                        || !pillarSkeleton.hasLineOfSight(target)))
                    pillarSkeleton.getPathfinder().moveTo(target.getLocation(),1.0D);
                else pillarSkeleton.getPathfinder().stopPathfinding();
            }
        }
        // Only a standing platform owns the elevated patrol. Once landed the
        // same actor keeps its normal pathing and its authored ranged attacks.
        if (skeletonMovement == Movement.PLATFORM) {
            if (target != null && (!hasTarget || tick % 10 == 0)) {
                Vector line = target.getLocation().toVector().subtract(pillar.toVector()).setY(0);
                if (line.lengthSquared() > .01D) {
                    skeletonPatrolGoal = pillar.clone().add(0, standingPillarPlatformHeight(), 0)
                            .add(line.normalize().multiply(WaveSixPillarSkeletonPolicy.platformPatrolRadius(impacts)));
                    skeletonLastMove = tick;
                }
            }
            tickSkeletonPatrol();
        }
        // N23-P1-10: the marksman keeps firing through the Ram's moving quake, so
        // the Trample window is a genuinely coordinated dangerous window instead
        // of a quiet gap in the pressure. Only a committed charge pauses it.
        if (tick < skeletonNextCastTick || target == null) return;
        double range = Math.sqrt(horizontalDistanceSquared(pillarSkeleton.getLocation(), target.getLocation()));
        WaveSixPillarSkeletonPolicy.Ability ability = WaveSixPillarSkeletonPolicy.nextAbility(
                tick, skeletonLastTriple, skeletonLastBone, skeletonLastHail,
                skeletonLastRupture, hasTarget, range);
        if (ability == WaveSixPillarSkeletonPolicy.Ability.NONE && skeletonMovement == Movement.PLATFORM)
            ability = WaveSixPillarSkeletonPolicy.overhead(tick, skeletonLastHail, skeletonLastBone, range);
        if (ability == WaveSixPillarSkeletonPolicy.Ability.NONE) return;
        int warning = WaveSixPillarSkeletonPolicy.warningTicks(ability);
        Location locked = target.getLocation().clone();
        skeletonCast = new SpireCast(ability, target.getUniqueId(), locked, tick + warning);
        spireHailHeld = false;
        pillarSkeleton.getPathfinder().stopPathfinding();
        switch (ability) {
            case SKY_HAIL -> host.pose(pillarSkeleton, "WAVE_HAIL_AIM",
                    Math.max(1, warning - WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS));
            case RUPTURE_ARROW, SPIRE_LANCE -> host.pose(pillarSkeleton, "WAVE_LANCE_WINDUP", warning);
            default -> host.pose(pillarSkeleton, "WAVE_WINDUP", warning);
        }
        if (ability == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN) {
            dust(locked, 22, 1.1D, .08D);
            locked.getWorld().playSound(locked, Sound.ENTITY_SKELETON_HURT, 1.2F, .55F);
        } else if (ability == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL) {
            // §6.7: the two charge stages are announced separately, not as one
            // long WAVE_WINDUP. The first tells the party "raise the eyes"; the
            // second tells them the first volley is about to leave.
            locked.getWorld().playSound(locked, Sound.BLOCK_BEACON_ACTIVATE, .9F, 1.35F);
            pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                    Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 1.4F, .55F);
        } else {
            pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                    Sound.ITEM_CROSSBOW_LOADING_START, 1.3F,
                    ability == WaveSixPillarSkeletonPolicy.Ability.RUPTURE_ARROW ? .55F : 1.1F);
        }
    }

    private void tickSpireCast(List<Player> players) {
        SpireCast cast = skeletonCast;
        if (!host.active() || !host.owns(pillarSkeleton)) {
            skeletonCast = null;
            skeletonNextCastTick = tick + 20;
            host.pose(pillarSkeleton, "WAVE_RECOVER", 10);
            return;
        }
        if (cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL && !spireHailHeld
                && tick >= cast.releaseTick() - WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS) {
            spireHailHeld = true;
            cast = new SpireCast(cast.ability(), cast.target(), cast.locked(),
                    tick + WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS);
            skeletonCast = cast;
            host.pose(pillarSkeleton, "WAVE_HAIL_CHARGE", WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS);
            cast.locked().getWorld().playSound(cast.locked(), Sound.BLOCK_BEACON_POWER_SELECT, 1.1F, 1.6F);
        }
        if (tick < cast.releaseTick()) {
            if (tick % 5 == 0) presentSpireCharge(players, cast);
            return;
        }
        skeletonCast = null;
        skeletonNextCastTick = tick + 20;
        SpireCast committed = cast;
        boolean validTarget = players.stream().anyMatch(player -> player.getUniqueId().equals(committed.target())
                && player.isOnline() && !player.isDead() && player.getWorld().equals(committed.locked().getWorld()));
        if (!validTarget) return;
        Location locked = cast.locked();
        boolean accepted;
        switch (cast.ability()) {
            case BONE_RAIN -> {
                accepted = fireBoneRain(locked);
                if (accepted) skeletonLastBone = tick;
            }
            case SKY_HAIL -> {
                accepted = scheduleSkyHail(locked);
                if (accepted) skeletonLastHail = tick;
            }
            case TRIPLE_SHOT -> {
                accepted = fireBoneVolley(locked, WaveSixPillarSkeletonPolicy.tripleShotDirections(
                        locked.getX() - pillarSkeleton.getX(), locked.getZ() - pillarSkeleton.getZ()),
                        WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_SPEED, WaveSixPillarSkeletonPolicy.ARROW_DAMAGE);
                if (accepted) skeletonLastTriple = tick;
            }
            case RUPTURE_ARROW, SPIRE_LANCE -> {
                accepted = fireRuptureBolt(locked);
                if (accepted) skeletonLastRupture = tick;
            }
            default -> { return; }
        }
        if (accepted) {
            int recovery = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL ? 56 : 38;
            skeletonNextCastTick = tick + recovery;
            host.pose(pillarSkeleton, cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL
                    ? "WAVE_HAIL_RELEASE" : "WAVE_RELEASE", 12);
            boolean heavy = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.RUPTURE_ARROW
                    || cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE;
            if (heavy)
                pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2F, .55F);
            if (cast.ability() == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN)
                locked.getWorld().playSound(locked, Sound.BLOCK_BONE_BLOCK_BREAK, .85F, .64F);
            if (cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL)
                locked.getWorld().playSound(locked, Sound.ENTITY_ENDER_DRAGON_SHOOT, .8F, 1.5F);
            pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(), Sound.ENTITY_SKELETON_SHOOT,
                    1.4F, heavy ? .48F : .85F);
        } else {
            host.pose(pillarSkeleton, "WAVE_RECOVER", 10);
        }
    }

    private void presentSpireCharge(List<Player> players, SpireCast cast) {
        if (tick%3==0) {
            Location eye=pillarSkeleton.getEyeLocation();
            double remaining=Math.clamp((cast.releaseTick()-tick)/34D,0D,1D);
            int kind=switch(cast.ability()) {
                case SKY_HAIL -> 6;
                case BONE_RAIN -> 5;
                case TRIPLE_SHOT -> 3;
                default -> 4;
            };
            var ink=new Particle.DustOptions(org.bukkit.Color.fromRGB(switch(kind) {
                case 3 -> 0xFFE599;
                case 4 -> 0xFF482C;
                case 5 -> 0xABDFFF;
                default -> 0xE287FF;
            }),1.42F);
            for(int i=0;i<kind*4;i++) {
                double a=i*Math.PI*2/(kind*4)+tick*.12;
                double r=(.63D+remaining)*(.75+.23*Math.cos(a*kind-tick*.12*kind));
                Location point=eye.clone().add(r*Math.cos(a),.73D+.27*Math.sin(kind*a),r*Math.sin(a));
                eye.getWorld().spawnParticle(Particle.DUST,point,1,.02,.02,.02,0,ink);
            }
        }
        boolean hail = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SKY_HAIL;
        boolean rain = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN;
        boolean heavy = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.RUPTURE_ARROW
                || cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE;
        if (hail) {
            // The marksman actually aims its weapon at the sky, and the second
            // stage is a visibly different tell before the first volley leaves.
            boolean held = spireHailHeld;
            pillarSkeleton.setRotation(pillarSkeleton.getLocation().getYaw(), -78F);
            Location above = cast.locked().clone().add(0, 2.4D, 0);
            for (Player viewer : players) {
                if (viewer.getWorld().equals(above.getWorld())
                        && viewer.getLocation().distanceSquared(above) < 48 * 48) {
                    viewer.spawnParticle(held ? Particle.SOUL_FIRE_FLAME : Particle.ASH,
                            above, held ? 4 : 2, .55D, .12D, .55D, .012D);
                    viewer.spawnParticle(Particle.CRIT, pillarSkeleton.getLocation().add(0, 1.6D, 0),
                            held ? 5 : 2, .18D, .25D, .18D, .02D);
                    if (tick % 10 == 0) {
                        double edge = WaveSixPillarSkeletonPolicy.SKY_HAIL_AREA_HALF;
                        for (double dx : new double[]{-edge, 0D, edge}) {
                            for (double dz : new double[]{-edge, 0D, edge}) {
                                if (dx == 0D && dz == 0D) continue;
                                Location boundary = cast.locked().clone().add(dx, .12D, dz);
                                if (stoneAirClear(boundary))
                                    viewer.spawnParticle(held ? Particle.SOUL_FIRE_FLAME : Particle.ASH,
                                            boundary, 2, .1D, .06D, .1D, .01D);
                            }
                        }
                    }
                }
            }
            return;
        }
        spireHailHeld = false;
        Location center = rain ? cast.locked().clone().add(0, .12D, 0)
                : pillarSkeleton.getLocation().add(0, 1.5D, 0);
        Vector direction = cast.locked().toVector().subtract(center.toVector()).setY(0);
        if (direction.lengthSquared() < .001D) direction.setZ(1);
        direction.normalize();
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        double radius = rain ? 1.18D : heavy ? .44D : .28D;
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4 + tick * .11D;
            Location point = center.clone();
            if (rain) point.add(Math.cos(angle) * radius, (i & 1) * .18D, Math.sin(angle) * radius);
            else point.add(side.clone().multiply(Math.cos(angle) * radius))
                    .add(0, Math.sin(angle) * radius, 0).add(direction.clone().multiply((i & 1) * .38D));
            if (!host.inArena(point)) continue;
            for (Player viewer : players) {
                if (viewer.getWorld().equals(point.getWorld()) && viewer.getLocation().distanceSquared(point) < 48 * 48)
                    viewer.spawnParticle(heavy ? Particle.ELECTRIC_SPARK : rain ? Particle.ASH : Particle.CRIT,
                            point, 1, .018D, .018D, .018D, .015D);
            }
        }
        if (rain) {
            Location above = center.clone().add(0, Math.min(3.5D, WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT), 0);
            if (!host.inArena(above) || !above.getBlock().isPassable()) return;
            for (Player viewer : players) {
                if (viewer.getWorld().equals(above.getWorld()) && viewer.getLocation().distanceSquared(above) < 48 * 48) {
                    viewer.spawnParticle(Particle.SOUL, above, 3, .53D, .18D, .53D, .016D);
                }
            }
        }
    }

    /**
     * Drop a real rain volley out of the air onto the target.
     *
     * <p>Arrows are spawned {@link WaveSixPillarSkeletonPolicy#BONE_RAIN_HEIGHT}
     * above the arena and fall under gravity; the skeleton no longer fires a
     * second horizontal fan dressed up as a different ability. One arrow lands
     * on the victim's feet and the rest bracket it, so stepping out of the
     * centre is the counterplay.</p>
     */
    private boolean fireBoneRain(Location target) {
        World world = target.getWorld();
        if (world == null || !world.equals(pillarSkeleton.getWorld())) return false;
        List<Arrow> volley = new ArrayList<>(WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS);
        for (double[] offset : WaveSixPillarSkeletonPolicy.boneRainOffsets()) {
            Location landing = hailLanding(target, offset);
            Location origin = landing == null ? null : hailSpawn(landing);
            if (origin == null || origin.getY() < landing.getY() + 3) {
                volley.forEach(host::remove);
                return false;
            }
            origin.setY(Math.min(origin.getY(), target.getY() + WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT));
            if (!releaseSpireArrow(volley, origin, new Vector(0, -1, 0),
                    WaveSixPillarSkeletonPolicy.BONE_RAIN_SPEED, WaveSixPillarSkeletonPolicy.ARROW_DAMAGE,
                    ArrowKind.RAIN))
                return false;
        }
        // The tell is above the victim, where the arrows come from, so a player
        // who is looking at the skeleton still hears where the danger is.
        world.playSound(target.clone().add(0, WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT, 0),
                Sound.ENTITY_SKELETON_SHOOT, 1.2f, .6f);
        return true;
    }

    /** Releases one modelled volley along the given horizontal directions. */
    private boolean fireBoneVolley(Location target, double[][] directions, double speed, double damage) {
        if (directions.length == 0 || !pillarSkeleton.getWorld().equals(target.getWorld())) return false;
        List<Arrow> volley = new ArrayList<>(directions.length);
        for (double[] dir : directions) {
            if (dir == null || dir.length < 2) {
                volley.forEach(host::remove);
                return false;
            }
            Location origin = pillarSkeleton.getEyeLocation();
            double dy = (target.getY() + 0.9D) - origin.getY();
            Vector aim = new Vector(dir[0], 0, dir[1]);
            double horizontal = Math.hypot(target.getX() - pillarSkeleton.getX(),
                    target.getZ() - pillarSkeleton.getZ());
            if (horizontal > 1.0E-6D) aim.setY(dy / horizontal);
            aim.normalize();
            if (!releaseSpireArrow(volley, origin, aim, speed, damage, ArrowKind.TRIPLE)) return false;
        }
        spireTripleArrows.addAll(volley);
        host.log("RIFT_SKELETON_TRIPLE_RELEASED wave6 arrows=" + volley.size());
        return volley.size() == directions.length;
    }

    private boolean releaseSpireArrow(List<Arrow> volley, Location origin, Vector direction,
                                      double speed, double damage, ArrowKind kind) {
        Arrow arrow = null;
        try {
            arrow = host.canLaunchBoneArrow(origin) ? host.spawnBoneArrow(origin, direction, speed, damage) : null;
            if (arrow != null) {
                volley.add(arrow);
                arrow.setShooter(pillarSkeleton);
                arrow.setDamage(damage);
                if (host.prepareBoneArrow(arrow, kind)) return true;
            }
        } catch (RuntimeException failure) {
            // Roll back the incomplete volley as one attack.
        }
        // Every arrow that reached the list is removed exactly once; an arrow
        // whose hand-off was refused is already in the list by then.
        for (Arrow other : volley) host.remove(other);
        volley.clear();
        return false;
    }

    // --- §6.7 sky hail: three real volleys over a fixed 10x10 area ---------

    /**
     * Schedule the whole sky-hail attack.
     *
     * <p>The area and the release times are fixed before the first arrow leaves,
     * so the party can read the danger zone and step out of it. Each of the three
     * volleys is released separately; an impossible slot (solid ceiling, a
     * landing outside the arena) is skipped, and only an attack with no usable
     * slot at all is refused instead of being reported as a successful empty
     * volley.</p>
     */
    private boolean scheduleSkyHail(Location centre) {
        if (centre == null || pillarSkeleton == null
                || !centre.getWorld().equals(pillarSkeleton.getWorld())) return false;
        int arrows = WaveSixPillarSkeletonPolicy.skyHailArrows(host.scalePlayers());
        double[][] offsets = WaveSixPillarSkeletonPolicy.skyHailOffsets(arrows);
        int perVolley = offsets.length / WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS;
        if (perVolley <= 0) return false;
        hailVolleys.clear();
        int scheduled = 0;
        int retained = 0;
        for (int volley = 0; volley < WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS; volley++) {
            List<double[]> valid = new ArrayList<>(perVolley);
            for (int slot = 0; slot < perVolley; slot++) {
                double[] offset = offsets[volley * perVolley + slot];
                if (hailLanding(centre, offset) == null) continue;
                valid.add(offset);
            }
            if (valid.isEmpty()) continue;
            hailVolleys.add(new HailVolley(centre.clone(), valid.toArray(new double[0][]),
                    tick + volley * WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEY_GAP_TICKS, volley));
            retained += valid.size();
            scheduled++;
        }
        if (scheduled != WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS) {
            hailVolleys.clear();
            return false;
        }
        centre.getWorld().playSound(centre, Sound.ENTITY_ENDER_DRAGON_SHOOT, 1.0F, 1.4F);
        // Report what was actually kept after slot validation, not the nominal
        // perVolley*scheduled request; each volley logs its real releases later.
        host.log("RIFT_SKELETON_SKY_HAIL wave6 arrows=" + retained
                + " volleys=" + scheduled + " area=10x10");
        return true;
    }

    /** A validated landing cell for one hail offset, or null. */
    private Location hailLanding(Location centre, double[] offset) {
        Location landing = centre.clone().add(offset[0], 0, offset[1]);
        landing.setY(host.floorY() + 1.0D);
        if (!stoneAirClear(landing)) return null;
        return landing;
    }

    /** Highest free spawn point below a real ceiling, or null. */
    private Location hailSpawn(Location landing) {
        Location spawn = landing.clone().add(0, WaveSixPillarSkeletonPolicy.SKY_HAIL_HEIGHT, 0);
        for (double y = 1.0D; y <= WaveSixPillarSkeletonPolicy.SKY_HAIL_HEIGHT; y += 1.0D) {
            Location at = landing.clone().add(0, y, 0);
            if (at.getBlock().isPassable()) continue;
            spawn = landing.clone().add(0,
                    Math.max(1.0D, y - WaveSixPillarSkeletonPolicy.SKY_HAIL_CEILING_MARGIN), 0);
            break;
        }
        return spawn.getY() >= landing.getY() + 3 && host.canLaunchBoneArrow(spawn) ? spawn : null;
    }

    private void releaseHailVolley(HailVolley volley) {
        volley.released = true;
        if (pillarSkeleton == null || !skeletonAlive()) return;
        if (!host.beginHail(volley.offsets.length)) {
            host.log("RIFT_SKELETON_HAIL_VOLLEY_REFUSED wave6 capacity volley=" + volley.volley);
            return;
        }
        try {
            releaseReservedHail(volley);
        } finally {
            host.endHail();
        }
    }

    private void releaseReservedHail(HailVolley volley) {
        int released = 0;
        for (double[] offset : volley.offsets) {
            Location landing = hailLanding(volley.centre, offset);
            if (landing == null) continue;
            Location spawn = hailSpawn(landing);
            if (spawn == null) continue;
            Arrow arrow = null;
            try {
                arrow = host.spawnBoneArrow(spawn, new Vector(0, -1, 0),
                        WaveSixPillarSkeletonPolicy.BONE_RAIN_SPEED, 0.0D);
                if (arrow == null || !host.prepareBoneArrow(arrow, ArrowKind.RAIN)) {
                    if (arrow != null) host.remove(arrow);
                    continue;
                }
                arrow.setShooter(pillarSkeleton);
                spawnHailFlash(spawn);
                volley.arrows.add(arrow);
                hailDrops.add(new HailDrop(tick + WaveSixPillarSkeletonPolicy.PROJECTILE_LIFETIME_TICKS,
                        volley, arrow));
                released++;
            } catch (RuntimeException refused) {
                if (arrow != null) host.remove(arrow);
            }
        }
        if (released == 0) {
            host.log("RIFT_SKELETON_HAIL_VOLLEY_REFUSED wave6 volley=" + volley.volley);
            return;
        }
        volley.centre.getWorld().playSound(volley.centre, Sound.ENTITY_ARROW_SHOOT, 1.2F, .5F);
        host.log("RIFT_SKELETON_HAIL_VOLLEY wave6 volley=" + volley.volley
                + " arrows=" + released);
    }

    private void spawnHailFlash(Location spawn) {
        spawn.getWorld().spawnParticle(Particle.END_ROD, spawn, 3, .11, .16, .11, .025);
    }

    private void resolveHailImpact(HailDrop drop, Location at, List<Player> players) {
        World world = at.getWorld();
        world.spawnParticle(Particle.CRIT, at.clone().add(0, .2D, 0), 6, .3D, .1D, .3D, .02D);
        world.spawnParticle(Particle.SMOKE, at, 3, .25D, .05D, .25D, .01D);
        world.playSound(at, Sound.ENTITY_ARROW_HIT, .9F, 1.1F);
        if (pillarSkeleton == null || !skeletonAlive()) return;
        for (Player player : players) {
            if (!spireImpactCanHit(at, player, WaveSixPillarSkeletonPolicy.SKY_HAIL_IMPACT_RADIUS)
                    || drop.volley().hits.contains(player.getUniqueId())) continue;
            if (host.damage(pillarSkeleton, player, WaveSixPillarSkeletonPolicy.SKY_HAIL_DAMAGE))
                drop.volley().hits.add(player.getUniqueId());
        }
    }

    // --- §6.7 rupture bolt: a separate heavy charge with a real AoE --------

    private boolean fireRuptureBolt(Location target) {
        if (pillarSkeleton == null || target == null
                || !target.getWorld().equals(pillarSkeleton.getWorld())) return false;
        Location origin = pillarSkeleton.getEyeLocation();
        Vector aim = target.clone().add(0, .9D, 0).toVector().subtract(origin.toVector());
        if (aim.lengthSquared() < .01D) return false;
        aim.normalize();
        Arrow arrow = null;
        try {
            arrow = host.canLaunchBoneArrow(origin)
                    ? host.spawnBoneArrow(origin, aim, WaveSixPillarSkeletonPolicy.RUPTURE_SPEED, 0.0D) : null;
            if (arrow == null || !host.prepareBoneArrow(arrow, ArrowKind.RUPTURE)) {
                if (arrow != null) host.remove(arrow);
                return false;
            }
            arrow.setShooter(pillarSkeleton);
            ruptureBolts.add(new RuptureBolt(arrow, tick));
            host.log("RIFT_SKELETON_RUPTURE_RELEASED wave6");
            return true;
        } catch (RuntimeException refused) {
            if (arrow != null) host.remove(arrow);
            return false;
        }
    }

    private void tickRuptureBolts() {
        for (Iterator<RuptureBolt> it = ruptureBolts.iterator(); it.hasNext();) {
            RuptureBolt bolt = it.next();
            Arrow arrow = bolt.arrow;
            if (arrow == null || !arrow.isValid() || arrow.isDead()) {
                it.remove();
                continue;
            }
            if (tick - bolt.born >= WaveSixPillarSkeletonPolicy.RUPTURE_FLIGHT_TICKS) {
                it.remove();
                host.remove(arrow);
            }
        }
    }

    public boolean ownsSpireAreaProjectile(Arrow arrow) {
        return arrow != null && (hailDrops.stream().anyMatch(drop -> drop.arrow() == arrow)
                || ruptureBolts.stream().anyMatch(bolt -> bolt.arrow == arrow));
    }

    /** Consume one actual Paper collision; a despawn or timeout never deals damage. */
    public void spireProjectileImpact(Arrow arrow, Location at) {
        if (!ownsSpireAreaProjectile(arrow)) return;
        if (closed || !host.active() || !skeletonAlive() || !host.owns(arrow)
                || !anchorInArena(at) || skeletonMovement == Movement.FALLING) return;
        for (Iterator<HailDrop> it = hailDrops.iterator(); it.hasNext();) {
            HailDrop drop = it.next();
            if (drop.arrow() != arrow) continue;
            it.remove();
            drop.volley().arrows.remove(arrow);
            host.remove(arrow);
            resolveHailImpact(drop, at, host.players());
            return;
        }
        for (Iterator<RuptureBolt> it = ruptureBolts.iterator(); it.hasNext();) {
            RuptureBolt bolt = it.next();
            if (bolt.arrow != arrow) continue;
            it.remove();
            host.remove(arrow);
            detonateRupture(at, host.players(), bolt);
            return;
        }
    }

    private boolean anchorInArena(Location at) {
        if (at == null || !pillarSkeleton.getWorld().equals(at.getWorld())) return false;
        Location projection = at.clone();
        projection.setY(host.floorY() + 1D);
        return host.inArena(projection);
    }

    private boolean spireImpactCanHit(Location at, Player player, double radius) {
        if (player == null || !player.isOnline() || player.isDead() || !player.getWorld().equals(at.getWorld()))
            return false;
        Location torso = player.getLocation().add(0, .9D, 0);
        Vector direction = torso.toVector().subtract(at.toVector());
        double distance = direction.length();
        return distance <= radius && (distance < .02D
                || at.getWorld().rayTraceBlocks(at, direction.multiply(1D / distance), distance,
                        FluidCollisionMode.NEVER, true) == null);
    }

    /**
     * The rupture bolt's one AoE.
     *
     * <p>The blast is one counted hit per body inside the radius, applied where
     * the real projectile stopped, never a damage value inferred from the arrow.
     * The floor is not destroyed: the effect is a shockwave, not a crater.</p>
     */
    private void detonateRupture(Location at, List<Player> players, RuptureBolt bolt) {
        World world = at.getWorld();
        world.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.LARGE_SMOKE, at, 14, 1.1D, .4D, 1.1D, .02D);
        world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.3F, .65F);
        if (pillarSkeleton == null || !skeletonAlive()) return;
        for (Player player : players) {
            if (!spireImpactCanHit(at, player, WaveSixPillarSkeletonPolicy.RUPTURE_RADIUS)
                    || bolt.hits.contains(player.getUniqueId())) continue;
            if (host.damage(pillarSkeleton, player, WaveSixPillarSkeletonPolicy.RUPTURE_DAMAGE))
                bolt.hits.add(player.getUniqueId());
        }
    }

    /** Drive the scheduled volleys, their landings and every bolt in flight. */
    private void tickSkeletonProjectiles() {
        for (Iterator<HailVolley> it = hailVolleys.iterator(); it.hasNext();) {
            HailVolley volley = it.next();
            if (tick < volley.releaseTick) continue;
            it.remove();
            releaseHailVolley(volley);
        }
        for (Iterator<HailDrop> it = hailDrops.iterator(); it.hasNext();) {
            HailDrop drop = it.next();
            if (tick < drop.expires() && drop.arrow().isValid() && !drop.arrow().isDead()) continue;
            it.remove();
            drop.volley().arrows.remove(drop.arrow());
            host.remove(drop.arrow());
        }
        if (!ruptureBolts.isEmpty()) tickRuptureBolts();
        spireTripleArrows.removeIf(arrow -> !arrow.isValid() || arrow.isDead());
        if (!spireTripleArrows.isEmpty() || tick % 2 == 0) {
            for (RuptureBolt bolt : ruptureBolts) traceSpireShot(bolt.arrow, 0xFF542B);
            for (Arrow shot : spireTripleArrows) traceSpireShot(shot, 0xFFDA72);
            int budget = 8;
            for (HailDrop drop : hailDrops) {
                if ((drop.arrow().getEntityId() + tick / 2) % 2 != 0) continue;
                traceSpireShot(drop.arrow(), 0x83EFFF);
                if (--budget == 0) break;
            }
        }
    }

    private void traceSpireShot(Arrow arrow, int rgb) {
        Vector velocity = arrow.getVelocity();
        if (velocity.lengthSquared() < .01 || arrow.isInBlock()) return;
        Location point = arrow.getLocation();
        Vector step = velocity.normalize().multiply(-.58);
        for (int i = 0; i < 3; i++) {
            point.add(step);
            point.getWorld().spawnParticle(Particle.DUST, point, 1, .015, .015, .015, 0,
                    new Particle.DustOptions(Color.fromRGB(rgb), 1.18F - i * .32F));
        }
    }

    /** Cancel every arrow this marksman still owns (death, transition, cleanup). */
    private void cancelSkeletonProjectiles() {
        for (HailVolley volley : hailVolleys) {
            for (Arrow arrow : volley.arrows) host.remove(arrow);
        }
        hailVolleys.clear();
        for (HailDrop drop : hailDrops) {
            if (drop.arrow() != null) host.remove(drop.arrow());
        }
        hailDrops.clear();
        for (RuptureBolt bolt : ruptureBolts) {
            if (bolt.arrow != null) host.remove(bolt.arrow);
        }
        ruptureBolts.clear();
        spireTripleArrows.forEach(host::remove);
        spireTripleArrows.clear();
    }

    /**
     * Hand a surviving marksman to gravity when the final pillar collapses.
     *
     * <p>The shipped code teleported the actor to the floor and recorded the
     * landing in the same call, so there was no fall to see and a checkpoint
     * could claim a landing before any physics ran. The actor is now released
     * with gravity enabled and its landing is only committed once its own body
     * reports ground contact near the floor (see {@link #tickSkeletonFall}).</p>
     *
     * <p>It never becomes an orphan: a bounded fallback moves it to a vetted
     * floor cell if the physics cannot resolve, and a total failure fails the
     * wave into recovery rather than leaving a live actor on a destroyed
     * pillar.</p>
     */
    private void dropPillarSkeleton() {
        if (!WaveSixPillarSkeletonPolicy.shouldFall(
                impacts, skeletonAlive(), skeletonMovement != Movement.PLATFORM)) return;
        skeletonMovement = Movement.FALLING;
        skeletonFallStart = tick;
        cancelSkeletonProjectiles();
        skeletonCast = null;
        configureSkeletonMovement();
        host.pose(pillarSkeleton, "WAVE_FALL", WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS);
        pillarSkeleton.setFallDistance(0F);
        pillarSkeleton.setVelocity(new Vector());
        pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                Sound.ENTITY_SKELETON_STEP, 1.5f, .7f);
        dust(pillarSkeleton.getLocation(), 12, .6, .3);
    }

    /** Observe the real fall; commit the landing only after ground contact. */
    private void tickSkeletonFall() {
        if (!skeletonAlive()) return;
        Location at = pillarSkeleton.getLocation();
        if (pillarSkeleton.isOnGround() && drySkeletonLanding(at)) {
            landPillarSkeleton(at);
            return;
        }
        if (tick - skeletonFallStart < WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS) return;
        Location floor = findDrySkeletonLanding(at);
        if (floor == null || !moveSkeleton(floor) || !drySkeletonLanding(pillarSkeleton.getLocation())) {
            fail("skeleton-landing-refused");
            return;
        }
        landPillarSkeleton(pillarSkeleton.getLocation());
    }

    private void landPillarSkeleton(Location at) {
        skeletonMovement = Movement.GROUNDED;
        pillarSkeleton.setFallDistance(0F);
        configureSkeletonMovement();
        if (!host.checkpoint()) { fail("skeleton-landing-checkpoint-failed"); return; }
        if (closed) return;
        host.pose(pillarSkeleton, "WAVE_RECOVER", 12);
        at.getWorld().playSound(at, Sound.ENTITY_SKELETON_STEP, 1.5f, .7f);
        dust(at, 30, .8, .5);
    }

    private boolean skeletonBodyClear(Location at) {
        World world = at.getWorld();
        if (world == null || at.getY() < world.getMinHeight() || at.getY() + 2.8D >= world.getMaxHeight())
            return false;
        // A double-scale skeleton needs a 1.2 by 3.98 block clearance envelope.
        for (double dx : new double[]{-.61D, 0D, .61D}) {
            for (double dz : new double[]{-.61D, 0D, .61D}) {
                for (double dy : new double[]{.02D, .95D, 1.9D, 2.85D, 3.99D}) {
                    if (!drySkeletonCell(at.clone().add(dx, dy, dz))) return false;
                }
            }
        }
        return true;
    }

    private static boolean drySkeletonCell(Location at) {
        if (!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return false;
        Block cell = at.getBlock();
        return cell.isPassable() && !cell.isLiquid()
                && cell.getType() != Material.FIRE && cell.getType() != Material.SOUL_FIRE;
    }

    private boolean drySkeletonFloor(Location at) {
        if (Math.abs(at.getY() - (host.floorY() + 1D)) > WaveSixPillarSkeletonPolicy.POSITION_TOLERANCE
                || !host.inArena(at) || !skeletonBodyClear(at)) return false;
        for (double dx : new double[]{-.61D, 0D, .61D}) {
            for (double dz : new double[]{-.61D, 0D, .61D}) {
                Block support = at.clone().add(dx, -.13D, dz).getBlock();
                if (!support.getType().isOccluding() || support.getType() == Material.MAGMA_BLOCK) return false;
            }
        }
        return true;
    }

    private boolean drySkeletonLanding(Location at) {
        if (!drySkeletonFloor(at)) return false;
        // Prove a continuous, body-wide route out of the landing cell. A dry
        // one-cell ledge surrounded by excavated channels is not an exit.
        for (int[] axis : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            boolean clear = true;
            for (double step = .5D; step <= 3D; step += .5D) {
                if (!drySkeletonFloor(at.clone().add(axis[0] * step, 0, axis[1] * step))) {
                    clear = false;
                    break;
                }
            }
            if (clear) return true;
        }
        return false;
    }

    private Location findDrySkeletonLanding(Location origin) {
        int radius = WaveSixPillarSkeletonPolicy.LANDING_SEARCH_RADIUS;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    Location candidate = new Location(origin.getWorld(), origin.getBlockX() + dx + .5D,
                            host.floorY() + 1D, origin.getBlockZ() + dz + .5D,
                            origin.getYaw(), origin.getPitch());
                    if (drySkeletonLanding(candidate)) return candidate;
                }
            }
        }
        return null;
    }

    /**
     * Local inspection: raise the main tower without replaying the four
     * ordinary pillars.
     *
     * <p>Reachable only from `/cmend test ram`, behind the diagnostic
     * permission, and never from an official attempt. It uses the production
     * `raisePillar()`/`crackPillar()` path, so the tower, its collider, the
     * seeded structures, the cannon deck and the forge surface are the same
     * objects a real fifth pillar creates.</p>
     */
    public boolean debugRaiseFinalTower(int stage) {
        if (closed || completed || !host.active()) return false;
        if (impacts > RiftRamPolicy.MINOR_PILLARS) return false;
        if (pillarId != null && !clearPillar()) return false;
        impacts = RiftRamPolicy.MINOR_PILLARS;
        lastCharge = tick;
        if (!raisePillar()) return false;
        int wanted = Math.max(0, Math.min(2, stage));
        for (int step = 0; step < wanted; step++) {
            impacts++;
            crackPillar();
            if (closed) return false;
        }
        if (!host.checkpoint()) { fail("debug-tower-checkpoint-failed"); return false; }
        return true;
    }

    private boolean clearPillar() {
        clearStoneBarrage();
        clearCannonVolley(false);
        collapseStructures(false);
        clearForgeTerrain();
        forgePhase = null;
        forgeAttempts = 0;
        boolean restored = host.clearPillarCollider();
        clearPillarDisplays(); pillar=null; pillarId=null;
        pillarSettlePending = false; pillarColliderPending = false;
        pillarDisplayFailures = 0;
        // The tower no longer stands in its own channels, so a restore the host
        // refused earlier gets one immediate retry; the batch stays owned and
        // tickForgeTerrain keeps retrying while the encounter is still live.
        if (forgeRestorePending) {
            forgeRestoreRetryAt = -1;
            retryPendingForgeRestore();
        }
        return restored;
    }
    private void cleanupDisplays() { cleanupDisplays(false); }
    private void cleanupDisplays(boolean preserveActors) {
        clearPillar();
        for(Debris d:debris) host.remove(d.display()); debris.clear();
        // Suspend keeps persistent combat bodies available for restart adoption.
        if (!preserveActors) {
            for (Mob mite : swarmActors.values()) host.remove(mite);
            swarmActors.clear();
            swarmMissingSince.clear();
            activeSwarm.clear();
            if (pillarSkeleton != null && pillarSkeleton.isValid()) host.remove(pillarSkeleton);
            // The actor is gone; its UUID remains the durable death identity.
            pillarSkeleton = null;
        }
        trampleHits.clear(); trampleRoster.clear(); trampleFronts.clear(); chargeHits.clear();
        chargeStuns.clear();
        trampleNextFrontBeat = 0; trampleWarnedBeat = -1;
    }
    public void close() {
        if(closed) return;
        closed=true; cleanupDisplays();
        cancelSkeletonProjectiles();
        if(ram!=null && ram.isValid()) host.remove(ram);
    }
    /** Remove transient presentation at shutdown while retaining the persistent actor. */
    public void suspend() {
        closed=true; cleanupDisplays(true);
        cancelSkeletonProjectiles();
        if (skeletonAlive()) { pillarSkeleton.setAI(false); pillarSkeleton.setAware(false); }
        if(ram!=null && ram.isValid()) hold();
    }

    public Map<String,String> snapshot() {
        Map<String,String> data=new LinkedHashMap<>();
        data.put("ram.schema","4");
        data.put("ram.defeated",Boolean.toString(ramDefeated));
        data.put("ram.skeleton-spawned",Boolean.toString(pillarSkeletonSpawned));
        data.put("ram.skeleton-defeated",Boolean.toString(pillarSkeletonDefeated));
        data.put("ram.skeleton-movement", skeletonMovement.name());
        data.put("ram.skeleton-fall-remaining", Integer.toString(skeletonMovement == Movement.FALLING
                ? Math.max(0, WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS - (tick - skeletonFallStart)) : 0));
        data.put("ram.skeleton-triple-remaining", Integer.toString(spireCooldownRemaining(
                skeletonLastTriple, WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS)));
        data.put("ram.skeleton-hail-remaining", Integer.toString(spireCooldownRemaining(
                skeletonLastHail, WaveSixPillarSkeletonPolicy.SKY_HAIL_COOLDOWN_TICKS)));
        data.put("ram.skeleton-rupture-remaining", Integer.toString(spireCooldownRemaining(
                skeletonLastRupture, WaveSixPillarSkeletonPolicy.RUPTURE_COOLDOWN_TICKS)));
        data.put("ram.skeleton-cast-remaining", Integer.toString(Math.max(0, skeletonNextCastTick - tick)));
        data.put("ram.uuid",String.valueOf(id()));
        data.put("ram.impacts",Integer.toString(impacts));
        data.put("ram.tick",Integer.toString(tick));
        data.put("ram.last-charge",Integer.toString(lastCharge));
        data.put("ram.last-stomp",Integer.toString(lastStomp));
        data.put("ram.action",action.name());
        data.put("ram.action-tick",Integer.toString(actionTick));
        data.put("ram.awakening",Boolean.toString(action==Action.AWAKENING));
        data.put("ram.next-pillar",Integer.toString(nextPillarTick));
        data.put("ram.pillar-impacts",Integer.toString(pillarImpacts));
        if (!activeSwarm.isEmpty()) data.put("ram.active-swarm", activeSwarm.stream()
                .map(UUID::toString).sorted().collect(java.util.stream.Collectors.joining(",")));
        swarmReleases.forEach((ordinal, release) -> data.put("ram.swarm." + ordinal,
                release.site.getX() + "," + release.site.getY() + "," + release.site.getZ()
                        + "," + release.count + "," + release.admitted));
        if (pillarSkeletonId != null) data.put("ram.skeleton",pillarSkeletonId.toString());
        data.put("ram.complete",Boolean.toString(completed));
        data.put("ram.target",target==null?"":target.toString());
        if(direction!=null) data.put("ram.direction",direction.getX()+","+direction.getZ());
        if(pillarId!=null) {
            data.put("ram.pillar-id",pillarId.toString());
            data.put("ram.pillar",pillar.getX()+","+pillar.getY()+","+pillar.getZ());
        }
        return Map.copyOf(data);
    }

    public void restore(Map<String,String> data) {
        try {
            if(!Set.of("2", "3", "4").contains(data.getOrDefault("ram.schema", "")))
                throw new IllegalArgumentException("legacy-schema");
            impacts=Integer.parseInt(data.get("ram.impacts"));
            // A schema-2 receipt was written under the old five-plate model, so
            // an impact count above the current plate count belongs to a build
            // that no longer exists. Refusing it fails closed into recovery
            // instead of silently reinterpreting plate state.
            if(impacts<0 || impacts>RiftRamPolicy.REQUIRED_IMPACTS)
                throw new IllegalArgumentException("impact-range");
            // §2.4: a snapshot taken during the four-second staged opening has
            // no Ram body yet. Restoring it must replay the opening, never claim
            // a missing persistent Ravager and never commit a half-built siege.
            if ("true".equals(data.get("ram.awakening"))) {
                tick=Integer.parseInt(data.getOrDefault("ram.tick","0"));
                if (tick<0) throw new IllegalArgumentException("invalid-clock");
                scalePlayers=Math.max(1,host.scalePlayers());
                awakenBeat=1;
                awakenSite=null;
                awakenRetryAt=AWAKENING_PILLAR_TICK;
                action=Action.AWAKENING;
                actionTick=tick;
                lastCharge=tick; lastStomp=tick;
                host.visualsChanged();
                return;
            }
            RiftRamRecoveryPolicy.Actors actors = RiftRamRecoveryPolicy.decodeActors(data, impacts);
            ramDefeated = actors.ramDefeated();
            pillarSkeletonSpawned = actors.skeletonSpawned();
            pillarSkeletonDefeated = actors.skeletonDefeated();
            skeletonMovement = actors.skeletonMovement();
            pillarSkeletonId = actors.skeletonId();
            persistentId=UUID.fromString(data.get("ram.uuid"));
            String receipt=data.get("ram.complete");
            if(!"true".equals(receipt) && !"false".equals(receipt)) throw new IllegalArgumentException("invalid-completion-receipt");
            if("true".equals(receipt)) {
                if(impacts!=RiftRamPolicy.REQUIRED_IMPACTS)
                    throw new IllegalArgumentException("premature-completion-receipt");
                completed=true; action=Action.DEAD; return;
            }
            tick=Integer.parseInt(data.get("ram.tick"));
            lastCharge=Integer.parseInt(data.get("ram.last-charge"));
            lastStomp=Integer.parseInt(data.get("ram.last-stomp"));
            if(tick<0 || lastCharge<0 || lastStomp<0 || lastCharge>tick || lastStomp>tick)
                throw new IllegalArgumentException("invalid-clock");
            Entity entity=Bukkit.getEntity(persistentId);
            if (!ramDefeated) {
                if (!(entity instanceof Ravager existing) || !existing.isValid() || existing.isDead())
                    throw new IllegalArgumentException("missing-persistent-ravager");
                if (!host.owns(existing)) throw new IllegalArgumentException("foreign-ravager");
                ram = existing;
                if (!host.inArena(ram.getLocation())) throw new IllegalArgumentException("actor-outside-arena");
            } else if (entity != null && entity.isValid() && !entity.isDead()) {
                throw new IllegalArgumentException("dead-ravager-still-live");
            }
            Location core = host.core();
            World actorWorld = ram != null ? ram.getWorld() : core == null ? null : core.getWorld();
            if (actorWorld == null) throw new IllegalArgumentException("missing-encounter-world");
            scalePlayers = Math.max(1, host.scalePlayers());
            restoreSwarmReleases(data, actorWorld);
            // In-flight actions never replay after restart. Require fresh warning after recovery.
            action=ramDefeated ? Action.DEAD : Action.RECOVER;
            actionTick=tick; lastCharge=tick; lastStomp=tick;
            nextPillarTick=tick+35;
            // How much of the standing pillar is already gone, so a restarted
            // final pillar resumes at its real damage stage instead of rebuilding
            // intact and silently refunding two collisions.
            pillarImpacts = RiftRamRecoveryPolicy.pillarImpacts(data, impacts);
            if (data.containsKey("ram.pillar-id")) {
                if (impacts >= RiftRamPolicy.REQUIRED_IMPACTS)
                    throw new IllegalArgumentException("pillar-after-final-impact");
                pillarId = UUID.fromString(data.get("ram.pillar-id"));
                String[] xyz = data.get("ram.pillar").split(",");
                if (xyz.length != 3) throw new IllegalArgumentException("pillar-coordinate-count");
                double x = Double.parseDouble(xyz[0]), y = Double.parseDouble(xyz[1]), z = Double.parseDouble(xyz[2]);
                if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                    throw new IllegalArgumentException("pillar-nonfinite");
                pillar = new Location(actorWorld, x, y, z);
                if (!pillarSiteSafe(pillar, impacts)) throw new IllegalArgumentException("pillar-site-invalid");
            }
            // Resolve and validate the saved combat actor BEFORE rebuilding
            // presentation. Never overwrite a freshly spawned replacement.
            if (pillarSkeletonSpawned) {
                Entity saved = Bukkit.getEntity(pillarSkeletonId);
                if (pillarSkeletonDefeated) {
                    if (saved != null && saved.isValid() && !saved.isDead())
                        throw new IllegalArgumentException("dead-skeleton-still-live");
                } else {
                    if (!(saved instanceof Skeleton marksman) || !marksman.isValid()
                            || marksman.isDead() || !host.owns(marksman)
                            || !actorWorld.equals(marksman.getWorld()))
                        throw new IllegalArgumentException("missing-or-foreign-saved-skeleton");
                    if (!restorableSkeletonLocation(marksman.getLocation()))
                        throw new IllegalArgumentException("saved-skeleton-outside-role-volume");
                    pillarSkeleton = marksman;
                    restoreSpireClocks(data);
                    configureSkeletonMovement();
                }
            }
            if (pillar != null && !buildPillar()) throw new IllegalArgumentException("pillar-site-invalid");
            if (skeletonAlive()) {
                if (skeletonMovement == Movement.PLATFORM && !seatSkeletonPlatform())
                    throw new IllegalArgumentException("saved-skeleton-platform-refused");
                if (skeletonMovement == Movement.FALLING)
                    host.pose(pillarSkeleton, "WAVE_FALL", Math.max(1,
                            WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS - (tick - skeletonFallStart)));
            }
            if (!ramDefeated) hold();
            host.visualsChanged();
        } catch(RuntimeException failure) { fail("restore-refused:"+failure.getMessage()); }
    }

    private boolean restorableSkeletonLocation(Location at) {
        Location projection = at.clone();
        projection.setY(host.floorY() + 1D);
        if (!Double.isFinite(at.getY()) || !host.inArena(projection)) return false;
        if (skeletonMovement == Movement.PLATFORM) {
            if (pillar == null || !pillar.getWorld().equals(at.getWorld())) return false;
            double dx = at.getX() - pillar.getX(), dy = at.getY() - pillar.getY(), dz = at.getZ() - pillar.getZ();
            return WaveSixPillarSkeletonPolicy.onPlatform(dx, dy, dz, impacts)
                    // The impact receipt precedes moving the skeleton down to the
                    // next deck. Recover the previous deck in that crash window.
                    || impacts > RiftRamPolicy.MINOR_PILLARS
                    && WaveSixPillarSkeletonPolicy.onPlatform(dx, dy, dz, impacts - 1);
        }
        if (skeletonMovement == Movement.GROUNDED) return host.inArena(at) && skeletonBodyClear(at);
        double maximum = host.floorY() + 2D
                + RiftRamPolicy.pillarPlatformHeight(RiftRamPolicy.REQUIRED_IMPACTS - 1);
        return at.getY() >= host.floorY() - WaveSixForgePolicy.MAX_DEPTH && at.getY() <= maximum;
    }

    private int spireCooldownRemaining(int last, int duration) {
        return last < 0 ? 0 : Math.max(0, duration - (tick - last));
    }

    private void restoreSpireClocks(Map<String, String> data) {
        int fall = spireRemaining(data, "fall", WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS,
                WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS);
        skeletonFallStart = tick - (WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS - fall);
        skeletonLastTriple = restoreSpireLast(data, "triple", WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS);
        skeletonLastHail = restoreSpireLast(data, "hail", WaveSixPillarSkeletonPolicy.SKY_HAIL_COOLDOWN_TICKS);
        skeletonLastRupture = restoreSpireLast(data, "rupture", WaveSixPillarSkeletonPolicy.RUPTURE_COOLDOWN_TICKS);
        skeletonNextCastTick = tick + spireRemaining(data, "cast", 100, 20);
    }

    private int restoreSpireLast(Map<String, String> data, String key, int duration) {
        int remaining = spireRemaining(data, key, duration, 0);
        return remaining == 0 ? Integer.MIN_VALUE : tick - (duration - remaining);
    }

    private static int spireRemaining(Map<String, String> data, String key, int maximum, int fallback) {
        int remaining = Integer.parseInt(data.getOrDefault("ram.skeleton-" + key + "-remaining",
                Integer.toString(fallback)));
        if (remaining < 0 || remaining > maximum) throw new IllegalArgumentException("invalid-skeleton-" + key);
        return remaining;
    }
    public static boolean isPersistedSwarm(Entity entity, Map<String, String> data) {
        if (!(entity instanceof Mob)) return false;
        String slot = entity.getPersistentDataContainer().get(SWARM_SLOT, SWARM_DATA);
        String owner = data.get("ram.uuid");
        if (slot == null || owner == null || !slot.startsWith(owner + ":")) return false;
        String[] parts = slot.split(":", -1);
        if (parts.length != 3) return false;
        String record = data.get("ram.swarm." + parts[1]);
        if (record == null) return false;
        String[] fields = record.split(",", -1);
        if (fields.length != 5) return false;
        try {
            int index = Integer.parseInt(parts[2]);
            if (index < 0 || index >= Integer.parseInt(fields[3])) return false;
            if (index >= Integer.parseInt(fields[4])) return true;
            String active = data.get("ram.active-swarm");
            return active != null && Arrays.asList(active.split(",")).contains(entity.getUniqueId().toString());
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private void restoreSwarmReleases(Map<String, String> data, World world) {
        int destroyed = impacts == RiftRamPolicy.REQUIRED_IMPACTS
                ? RiftRamPolicy.PILLAR_COUNT : Math.min(impacts, RiftRamPolicy.PILLAR_COUNT - 1);
        for (int ordinal = 1; ordinal <= RiftRamPolicy.PILLAR_COUNT; ordinal++) {
            String stored = data.get("ram.swarm." + ordinal);
            if (stored == null) {
                // Schema 4 writes one receipt per already-destroyed pillar, so a
                // gap means the checkpoint lost a live reinforcement reservation
                // and must not be resumed as if the release had finished.
                if (ordinal <= destroyed && "4".equals(data.get("ram.schema"))) {
                    throw new IllegalArgumentException("missing-swarm-receipt:" + ordinal);
                }
                continue;
            }
            String[] fields = stored.split(",", -1);
            if (ordinal > destroyed || fields.length != 5) throw new IllegalArgumentException("invalid-swarm-receipt");
            double x = Double.parseDouble(fields[0]), y = Double.parseDouble(fields[1]), z = Double.parseDouble(fields[2]);
            int count = Integer.parseInt(fields[3]), admitted = Integer.parseInt(fields[4]);
            Location site = new Location(world, x, y, z);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !host.inArena(site)
                    // Older checkpoints capped the reservation itself and can contain 0 or 1.
                    || count < 0 || count > RiftRamPolicy.SWARM_MAX
                    || admitted < 0 || admitted > count) throw new IllegalArgumentException("invalid-swarm-receipt");
            swarmReleases.put(ordinal, new SwarmRelease(site, count, admitted));
        }
        String active = data.get("ram.active-swarm");
        if (active != null) {
            String[] identities = active.split(",", -1);
            if (identities.length > RiftRamPolicy.SWARM_CAP)
                throw new IllegalArgumentException("swarm-cap-exceeded");
            for (String identity : identities) {
                if (!activeSwarm.add(UUID.fromString(identity))) throw new IllegalArgumentException("duplicate-swarm-id");
            }
        }
        Map<String, Mob> found = new HashMap<>();
        for (Mob mite : world.getEntitiesByClass(Mob.class)) {
            if (!mite.isValid() || mite.isDead() || !isPersistedSwarm(mite, data) || !host.owns(mite)) continue;
            swarmActors.put(mite.getUniqueId(), mite);
            activeSwarm.add(mite.getUniqueId());
            String slot = mite.getPersistentDataContainer().get(SWARM_SLOT, SWARM_DATA);
            if (slot != null && found.putIfAbsent(slot, mite) != null) {
                throw new IllegalArgumentException("duplicate-swarm-slot");
            }
        }
        // Adopt any physical actor saved between its spawn and the next checkpoint.
        for (var entry : swarmReleases.entrySet()) {
            SwarmRelease release = entry.getValue();
            while (release.admitted < release.count && found.containsKey(swarmSlot(entry.getKey(), release.admitted))) {
                release.admitted++;
            }
        }
        if (activeSwarm.size() > RiftRamPolicy.SWARM_CAP)
            throw new IllegalArgumentException("swarm-cap-exceeded");
        completed = ramDefeated && pillarSkeletonDefeated && !hasPendingSwarms() && activeSwarm.isEmpty();
    }

    public void adoptReloadedSwarm(Entity entity, Map<String, String> checkpoint) {
        if (closed || completed || !(entity instanceof Mob mite) || !host.owns(mite)
                || !isPersistedSwarm(mite, checkpoint)) return;
        UUID id = mite.getUniqueId();
        if (activeSwarm.contains(id)) {
            swarmActors.put(id, mite);
            return;
        }
        String slot = mite.getPersistentDataContainer().get(SWARM_SLOT, SWARM_DATA);
        for (var entry : swarmReleases.entrySet()) {
            SwarmRelease release = entry.getValue();
            if (release.admitted >= release.count || !swarmSlot(entry.getKey(), release.admitted).equals(slot)) continue;
            if (activeSwarm.size() >= RiftRamPolicy.SWARM_CAP) {
                fail("reloaded-swarm-cap-exceeded");
                return;
            }
            activeSwarm.add(id);
            swarmActors.put(id, mite);
            release.admitted++;
            commitActorProgress("reloaded-swarm-checkpoint-failed");
            return;
        }
    }

    private void fail(String reason) {
        // Preserve the last authoritative identity before presentation cleanup.
        if(ram!=null) host.checkpoint();
        close(); host.fail("RIFT_RAM:"+reason);
    }
}
