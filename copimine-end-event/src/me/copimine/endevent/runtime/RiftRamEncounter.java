package me.copimine.endevent.runtime;

import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.RiftRamTowerLayout;
import me.copimine.endevent.domain.RiftRamTowerLayout.Masonry;
import java.util.function.Predicate;
import me.copimine.endevent.domain.RiftRamSwarmPolicy;
import me.copimine.endevent.domain.RamMovingEarthquakePolicy;
import me.copimine.endevent.domain.RiftRamRecoveryPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Ability;
import org.bukkit.*;
import me.copimine.endevent.runtime.compat.Attribute;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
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
    public interface Host {
        boolean active();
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
        /** Called after shooter attribution, before a real arrow enters the shared flight controller. */
        default boolean reserveMarksmanVolley(UUID group, int count) { return true; }
        default void releaseMarksmanReservations(UUID group) { }
        default boolean prepareBoneArrow(Arrow arrow, Ability ability, UUID group) { return true; }
        default boolean canLaunchBoneArrow(Location origin) { return true; }
        /**
         * Build the active pillar's real, journaled collider.
         *
         * <p>The encounter never writes terrain itself: the host owns the world
         * and the crash-safe journal, so this callback both places the solid
         * volume and guarantees it is restored.
         */
        default boolean placePillarCollider(Location centre, int halfWidth, int height,
                                            Predicate<Location> occupied) { return true; }
        default boolean protectedCell(Location cell) { return false; }
        default boolean beginSiegeTerrain(int slot, World world, Map<RiftRamTerrain.Cell, Material> edits) {
            return false;
        }
        default RiftRamTerrain.Progress advanceSiegeTerrain(int slot) { return RiftRamTerrain.Progress.FAILED; }
        default boolean clearSiegeTerrain(int slot) { return true; }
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
        int particleBudget();
        void remove(Entity entity);
        /** Moves an owned entity through the internal permit path; reports refusal. */
        boolean move(Entity entity, Location destination);
        void fail(String reason);
        void visualsChanged();
        boolean checkpoint();
    }
    private enum Action { CHASE, CHARGE_WARNING, CHARGE, STUN, TRAMPLE_WARN, TRAMPLE, RECOVER, DEAD }
    private record PillarLayer(Material material, double x, double y, double z,
                               Vector3f scale, boolean luminous) {}
    private record Debris(BlockDisplay display, Location start, Vector velocity, int born) {}
    private record StoneArc(Location origin, Location landing) {
        Location at(double progress) {
            Vector displacement = landing.toVector().subtract(origin.toVector());
            return origin.clone().add(displacement.multiply(progress))
                    .add(0, 10D * progress * (1D - progress), 0);
        }
    }
    private record FlyingStone(StoneArc arc, BlockDisplay body) {}
    private static final int STONE_WARNING_TICKS = 24;
    private static final int STONE_FLIGHT_TICKS = 30;
    private int nextStoneBarrageTick;
    private int stoneBarrageStarted;
    private final List<StoneArc> stoneWarnings = new ArrayList<>(3);
    private final List<FlyingStone> flyingStones = new ArrayList<>(3);
    private final Set<UUID> stoneBarrageVictims = new HashSet<>();
    private record SpireCast(Ability ability, UUID target, Location locked, int releaseTick) { }
    private record SkyHail(Location centre, int count, int firstVolley) { }
    private record HailVolley(Set<UUID> admitted, int expiresAt) { }
    private final Host host;
    private Ravager ram;
    private RiftRamCannon cannon;
    private RiftRamSiege siege;
    private int coolingDeadline;
    private Location skeletonPatrolTarget;
    private int recoveryTicks = 30;
    private boolean missedCharge;
    private UUID persistentId;
    private Action action = Action.CHASE;
    private int tick, actionTick, lastCharge, lastStomp, impacts, nextPillarTick;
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
    private final List<BlockDisplay> pillarDisplays = new ArrayList<>();
    private final List<Debris> debris = new ArrayList<>();
    private final Set<UUID> chargeHits = new HashSet<>(), trampleHits = new HashSet<>(), trampleRoster = new HashSet<>();
    /** Bounded multi-footfall state for the N23-P1-10 moving earthquake. */
    private int trampleBeats, trampleWarnedBeat = -1, trampleNextFrontBeat;
    /** Overlapping fronts; up to two are alive at the one-second cadence. */
    private final List<TrampleFront> trampleFronts = new ArrayList<>();
    private final Set<UUID> activeSwarm = new HashSet<>();
    private final Map<UUID, Mob> swarmActors = new HashMap<>();
    private final Map<UUID, Integer> swarmMissingSince = new HashMap<>();
    private static final int SWARM_RETRY_INTERVAL = 5;
    private static final int SWARM_RECOVERY_GRACE = 600;
    private static final NamespacedKey SWARM_SLOT = new NamespacedKey("copimineendevent", "ram_swarm_slot");
    private static final org.bukkit.persistence.PersistentDataType<String, String> SWARM_DATA =
            org.bukkit.persistence.PersistentDataType.STRING;
    private static final class SwarmRelease {
        final Location site;
        final int count;
        int admitted;
        int lastProgress = -1;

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
    private SpireCast skeletonCast;
    private SkyHail skyHail;
    private final Map<UUID, HailVolley> hailVolleys = new HashMap<>();
    private final Set<Arrow> marksmanProjectiles = new HashSet<>();
    private boolean skeletonFallen, skeletonFalling, pillarSkeletonSpawned, pillarSkeletonDefeated, ramDefeated;
    private int skeletonFallStart;
    /** Consecutive {@link #raisePillar()} refusals; bounds the no-site deferral. */
    private int pillarRaiseFailures;
    /** How many 40-tick retries a refused pillar site may consume before failing. */
    private static final int MAX_PILLAR_RAISE_RETRIES = 10;
    /** The cracked pillar's barrier was cleared but not replaced; retry it. */
    private boolean pillarColliderPending;
    private int pillarDisplayFailures;

    public RiftRamEncounter(Host host) { this.host = host; }
    public UUID id() { return ram == null ? persistentId : ram.getUniqueId(); }
    public boolean isSpireHarbinger(UUID actor) { return actor != null && actor.equals(pillarSkeletonId); }
    public boolean marksmanIsFalling(Entity actor) {
        return skeletonFalling && isSpireHarbinger(actor.getUniqueId());
    }
    public boolean admitMarksmanArrow(UUID group, Player player) {
        HailVolley volley = hailVolleys.get(group);
        return volley == null || volley.admitted().add(player.getUniqueId());
    }
    public int impacts() { return impacts; }
    public boolean complete() { return completed; }
    public boolean ready() { return !closed && (ramDefeated ? skeletonAlive() || hasPendingSwarms() || !activeSwarm.isEmpty()
            : ram != null && ram.isValid() && !ram.isDead()); }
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
        Location site = findSite(0, null);
        if (site == null) { fail("no-safe-ravager-site"); return; }
        try {
            ram = site.getWorld().spawn(site, Ravager.class, entity -> {
                entity.setPersistent(true);
                entity.setRemoveWhenFarAway(false);
                entity.setCustomName("Таран Разлома");
                entity.setCustomNameVisible(false);
                entity.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(RiftRamPolicy.healthForPlayers(players));
                entity.getAttribute(Attribute.GENERIC_SCALE).setBaseValue(RiftRamPolicy.BOSS_SCALE);
                entity.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE).setBaseValue(RiftRamPolicy.MELEE_DAMAGE);
                entity.setHealth(RiftRamPolicy.healthForPlayers(players));
            });
            host.own(ram, true);
            persistentId=ram.getUniqueId();
            if (!raisePillar()) { fail("no-safe-first-pillar"); return; }
            lastCharge = 0;
            lastStomp = 0;
            if (!host.checkpoint()) { fail("initial-checkpoint-failed"); return; }
            host.visualsChanged();
        } catch (RuntimeException failure) { fail("spawn-failed:" + failure.getClass().getSimpleName()); }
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
            candidate.setX(candidate.getBlockX() + .5D);
            candidate.setZ(candidate.getBlockZ() + .5D);
            if (pillarSiteSafe(candidate, acceptedImpacts)) return candidate;
        }
        return null;
    }

    /**
     * Admits the exact volume the host will journal, not a 3x3x4 guess.
     *
     * <p>The old probe checked the ordinary pillar footprint for every site,
     * while the monument is four blocks wide and about seven tall. That let a
     * "safe" site place a real barrier inside a player, over an obstacle or
     * across a chunk border. The dimensions come from {@link RiftRamPolicy},
     * so admission, the journal and the visible model can never disagree.</p>
     */
    private boolean pillarSiteSafe(Location at, int acceptedImpacts) {
        if (at == null || at.getWorld() == null || !host.inArena(at)) return false;
        World world = at.getWorld();
        List<Masonry> plan = RiftRamTowerLayout.forImpacts(acceptedImpacts);
        int baseX = at.getBlockX();
        int baseY = at.getBlockY();
        int baseZ = at.getBlockZ();
        for (Masonry layer : plan) {
            for (int x = layer.x(); x < layer.x() + layer.width(); x++) {
                for (int z = layer.z(); z < layer.z() + layer.depth(); z++) {
                    if (!world.isChunkLoaded((baseX + x) >> 4, (baseZ + z) >> 4)) return false;
                    if (layer.y() == 0) {
                        Block floor = world.getBlockAt(baseX + x, baseY - 1, baseZ + z);
                        if (!floor.getType().isSolid() || floor.isLiquid()
                                || floor.getState() instanceof TileState) return false;
                    }
                    for (int y = layer.y(); y < layer.y() + layer.height(); y++) {
                        Location cell = new Location(world, baseX + x + .5D, baseY + y, baseZ + z + .5D);
                        if (!host.inArena(cell) || host.protectedCell(cell)
                                || !cell.getBlock().getType().isAir()) return false;
                    }
                }
            }
        }
        // The marksman stands above the collider, so check the crown's free headroom separately.
        if (acceptedImpacts >= RiftRamPolicy.MINOR_PILLARS) {
            int crown = baseY + RiftRamTowerLayout.CROWN_HEIGHT;
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                for (int y = crown; y <= crown + 3; y++) {
                    Location cell = new Location(world, baseX + x + .5D, y, baseZ + z + .5D);
                    if (!host.inArena(cell) || !cell.getBlock().getType().isAir()) return false;
                }
            }
        }
        return true;
    }

    private boolean placeTowerCollider() {
        List<Masonry> plan = RiftRamTowerLayout.forImpacts(impacts);
        int halfWidth = impacts >= RiftRamPolicy.MINOR_PILLARS ? 5 : 4;
        int height = impacts >= RiftRamPolicy.MINOR_PILLARS ? RiftRamTowerLayout.CROWN_HEIGHT + 1 : 11;
        return host.placePillarCollider(pillar, halfWidth, height, cell -> {
            int x = cell.getBlockX() - pillar.getBlockX();
            int y = cell.getBlockY() - pillar.getBlockY();
            int z = cell.getBlockZ() - pillar.getBlockZ();
            return plan.stream().anyMatch(layer -> layer.contains(x, y, z));
        });
    }

    /**
     * Movement admission for the Ram itself (not a pillar site).
     *
     * <p>A ravager body needs a solid floor and four passable blocks on a
     * three-by-three footprint; it does not reserve a monument-sized column.
     * Charging must never warp the actor into terrain, but using the pillar
     * volume here would make every step beside a raised tower illegal.</p>
     */
    private boolean movementVolumeOpen(Location at) {
        if (at == null || at.getWorld() == null || !host.inArena(at)) return false;
        World world = at.getWorld();
        if (!world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return false;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Location column = at.clone().add(x, 0, z);
                Location floor = column.clone().subtract(0, 1, 0);
                if (!world.isChunkLoaded(column.getBlockX() >> 4, column.getBlockZ() >> 4)
                        || !host.inArena(column) || !floor.getBlock().getType().isSolid()) return false;
                for (int y = 0; y < 4; y++) {
                    Location point = column.clone().add(0, y, 0);
                    if (!host.inArena(point)) return false;
                    Block block = point.getBlock();
                    if (!block.isPassable() || block.isLiquid()) return false;
                }
            }
        }
        return true;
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

    private boolean raisePillar() {
        if (!RiftRamPolicy.mayRaisePillar(impacts) || pillarId!=null) return false;
        Location site = findSite(impacts,ram.getLocation());
        if (site==null) return false;
        pillar = site;
        pillarId = UUID.randomUUID();
        pillarImpacts = 0;
        pillarColliderPending = false;
        return buildPillar();
    }

    private boolean buildPillar() {
        Location site = pillar;
        try {
            boolean finale = RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts));
            if (!rebuildPillarDisplays()) throw new IllegalStateException("pillar-display-refused");
            // A real solid volume, so the pillar is not just a picture. The host
            // journals it, so it is removed with the pillar and restored on a
            // crash; a refusal fails the wave rather than leaving a ghost tower.
            if (!placeTowerCollider()) throw new IllegalStateException("pillar-collider-refused");
            if (finale) {
                int stage = RiftRamPolicy.finalPillarStage(impacts);
                if (stage == 0) cannon = new RiftRamCannon(host, site, tick);
                siege = new RiftRamSiege(host, site, stage, tick);
            }
            nextPillarTick = tick;
            nextStoneBarrageTick = tick + 80;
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
        pillarDisplayFailures = 0;
        return true;
    }

    private boolean pillarDisplaysIntact() {
        return pillarDisplays.size() == pillarShape().size()
                && pillarDisplays.stream().allMatch(BlockDisplay::isValid);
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
    }

    private List<PillarLayer> pillarShape() {
        return RiftRamTowerLayout.forImpacts(impacts).stream().map(box -> new PillarLayer(
                switch (box.finish()) {
                    case TILE -> Material.DEEPSLATE_TILES;
                    case BRICK -> Material.POLISHED_BLACKSTONE_BRICKS;
                    case OBSIDIAN -> Material.OBSIDIAN;
                    case CRYING -> Material.CRYING_OBSIDIAN;
                    case GILDED -> Material.GILDED_BLACKSTONE;
                    case AMETHYST -> Material.AMETHYST_BLOCK;
                    case COPPER -> Material.OXIDIZED_CUT_COPPER;
                }, box.x(), box.y(), box.z(), new Vector3f(box.width(), box.height(), box.depth()),
                box.finish() == RiftRamTowerLayout.Finish.AMETHYST)).toList();
    }

    private static Location layerOrigin(Location site, PillarLayer layer) {
        return new Location(site.getWorld(), site.getBlockX() + layer.x(),
                site.getBlockY() + layer.y(), site.getBlockZ() + layer.z());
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
        if (tick % 20 == 0) {
            hailVolleys.values().removeIf(volley -> tick >= volley.expiresAt());
            marksmanProjectiles.removeIf(arrow -> !arrow.isValid() || arrow.isDead());
        }
        if(tick%20==0 && ram!=null && ram.isValid()) publishPose();
        List<Player> players = host.players();
        tickSwarms(players);
        if (closed || completed) return;
        if (siege != null) {
            boolean freeWindow = !ramDefeated && action == Action.CHASE && !pillarColliderPending
                    && skeletonCast == null && skyHail == null && (cannon == null || !cannon.busy())
                    && tick - lastCharge < RiftRamPolicy.chargeCooldownTicks(players.size()) - 10;
            siege.tick(tick, ram, players, freeWindow);
            if (coolingDeadline != 0 && !siege.clean() && tick >= coolingDeadline) {
                suspendForRecovery("siege-terrain-restore-pending");
                return;
            }
        }
        if (ramDefeated) {
            if (pillarSkeletonDefeated && !hasPendingSwarms() && activeSwarm.isEmpty()
                    && (siege == null || siege.clean())) {
                commitActorProgress("terrain-restoration-checkpoint-failed");
                return;
            }
            if (!pillarSkeletonDefeated && !skeletonAlive()) {
                fail("final-skeleton-lost-without-death-receipt"); return;
            }
            tickPillarSkeleton(host.players());
            return;
        }
        if (ram==null || !ram.isValid() || ram.isDead()) { fail("ravager-lost-without-death-receipt"); return; }
        if (!host.inArena(ram.getLocation())) { fail("ravager-outside-arena"); return; }
        if (tick % 20 == 0) refreshMissingDisplays();
        if (closed) return;
        tickPillarSkeleton(players);
        enforceHealthFloor();
        updateDisplays();
        // A crack already cleared the live barrier before its replacement was
        // refused; reconcile that before other pillar gameplay resumes so the
        // standing pillar is never left without physical cover.
        if (pillarColliderPending && pillar != null && pillarDisplaysIntact()) {
            if (placeTowerCollider()) {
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
            case CHASE -> {
                ram.setAI(true);
                Player focus=players.stream().filter(p->p.getUniqueId().equals(chaseFocus)
                        && !p.isDead() && p.getWorld().equals(ram.getWorld())).findFirst().orElse(null);
                if (focus==null || tick>=chaseFocusUntil) {
                    focus=nearest(ram.getLocation(),players);
                    chaseFocus=focus==null?null:focus.getUniqueId(); chaseFocusUntil=tick+60;
                }
                ram.setTarget(focus);
                if (!stoneWarnings.isEmpty() || !flyingStones.isEmpty()) {
                    tickStoneBarrage(players);
                    avoidPillar();
                    return;
                }
                if (cannon != null && cannon.busy()) {
                    cannon.tick(tick, ram, players);
                    avoidPillar();
                    return;
                }
                if (siege != null && siege.busy() || skeletonCast != null || skyHail != null) {
                    avoidPillar();
                    return;
                }
                if(focus==null) return;
                // A stomp is refused during a charge, a stun, the spawn frame and
                // the completion transition: firing it there would either cancel a
                // committed charge or hit a party still reading the charge line.
                if(RiftRamPolicy.mayStartStomp(RiftRamPolicy.State.CHASING, (long)tick*50L,
                        (long)lastStomp*50L, RiftRamPolicy.stompCooldownTicks(players.size()))) {
                    begin(Action.TRAMPLE_WARN); hold();
                    ram.getWorld().playSound(ram.getLocation(),Sound.ENTITY_RAVAGER_STUNNED,1.6f,.6f);
                } else if(pillarId!=null && tick-nextPillarTick>=20
                        && tick-lastCharge>=RiftRamPolicy.chargeCooldownTicks(players.size())) {
                    target=focus.getUniqueId(); chargeAim=focus.getLocation().clone();
                    face(chargeAim); begin(Action.CHARGE_WARNING); hold();
                    ram.getWorld().playSound(ram.getLocation(),Sound.ENTITY_RAVAGER_ROAR,1.7f,.8f);
                } else {
                    tryStartStoneBarrage(focus);
                    if (cannon != null && !pillarColliderPending) cannon.start(tick, focus);
                    avoidPillar();
                }
            }
            case CHARGE_WARNING -> {
                hold();
                Player focus=players.stream().filter(p->p.getUniqueId().equals(target)).findFirst().orElse(null);
                if(focus==null) { recover(); return; }
                // Commit the last eight warning ticks so a player can dodge the
                // visible line without the Ram snapping its final facing after them.
                if (chargeAim==null || tick-actionTick < Math.max(1,RiftRamPolicy.chargeWindupTicks()-8))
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
            case RECOVER -> { hold(); if(tick-actionTick>=recoveryTicks) begin(Action.CHASE); }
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
        publishPose();
        String cue=next == Action.CHARGE_WARNING ? "ram_charge" : next == Action.TRAMPLE ? "ram_stomp"
                : next == Action.STUN ? "ram_impact" : null;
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
            case STUN -> "WAVE_HIT";
            case RECOVER -> missedCharge ? "WAVE_MISS" : "WAVE_RECOVER";
            case DEAD -> "WAVE_DEATH";
            default -> "WAVE_COMBAT";
        };
        int duration=switch(action) {
            case CHARGE_WARNING -> RiftRamPolicy.CHARGE_WINDUP_TICKS;
            case TRAMPLE_WARN -> RiftRamPolicy.STOMP_WARNING_TICKS;
            case CHARGE -> RiftRamPolicy.CHARGE_TIMEOUT_TICKS;
            case TRAMPLE -> RamMovingEarthquakePolicy.totalTicks(trampleBeats);
            case STUN -> RiftRamPolicy.IMPACT_STUN_TICKS;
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
        recover(action == Action.CHARGE, 30);
    }

    private void recover(boolean missed, int ticks) {
        lastCharge = tick;
        missedCharge = missed;
        recoveryTicks = ticks;
        begin(Action.RECOVER);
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

    private void tryStartStoneBarrage(Player target) {
        if (pillar == null || pillarColliderPending || tick < nextStoneBarrageTick
                || RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts))) return;
        nextStoneBarrageTick = tick + 25;
        Location origin = pillar.clone().add(0, 11.7D, 0);
        Location centre = target.getLocation();
        centre.setY(host.floorY() + 1.08D);
        Vector aim = centre.toVector().subtract(origin.toVector()).setY(0D);
        if (aim.lengthSquared() < 25D || aim.lengthSquared() > 1024D) return;
        Vector lateral = aim.normalize().crossProduct(new Vector(0, 1, 0));
        for (int lane = -1; lane <= 1; lane++) {
            Location landing = centre.clone().add(lateral.clone().multiply(lane * 3.4D));
            if (!stoneAirClear(landing) || !landing.clone().subtract(0, .25D, 0).getBlock().getType().isSolid()) continue;
            StoneArc arc = new StoneArc(origin, landing);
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
        if (stoneWarnings.isEmpty()) return;
        stoneBarrageStarted = tick;
        nextStoneBarrageTick = tick + 115;
        stoneBarrageVictims.clear();
        origin.getWorld().playSound(origin, Sound.BLOCK_PISTON_EXTEND, 1.5F, .52F);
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
                        Math.sin(angle) * .14D), tick));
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

    private void charge(List<Player> players) {
        int age = tick - actionTick;
        if (age >= RiftRamPolicy.CHARGE_TIMEOUT_TICKS) { recover(); return; }
        Location from = ram.getLocation();
        Vector motion = direction.clone().multiply(RiftRamPolicy.chargeSpeed(impacts)
                * Math.min(1D, .35D + age * .10D));
        double primary = pillarId == null || pillarColliderPending || banked
                ? Double.POSITIVE_INFINITY : firstTowerContact(from, motion);
        RiftRamSiege.Hit auxiliary = siege == null ? null : siege.firstContact(from, motion, ram.getBoundingBox());
        boolean hitsAuxiliary = auxiliary != null && auxiliary.fraction() <= primary;
        double contact = hitsAuxiliary ? auxiliary.fraction() : primary;
        double fraction = Double.isFinite(contact) ? Math.max(0D, contact - .025D) : 1D;
        Location to = from.clone().add(motion.clone().multiply(fraction));
        for (double step = .13D; step < fraction; step += .13D) {
            if (!chargeBodyOpen(from.clone().add(motion.clone().multiply(step)))) {
                recover();
                return;
            }
        }
        if (!chargeBodyOpen(to)) { recover(); return; }
        if (fraction > 0D && !host.move(ram, to)) { recover(); return; }
        if (hitsAuxiliary) {
            if (!siege.shatter(auxiliary, players)) suspendForRecovery("auxiliary-restore-pending");
            else recover(false, 16);
            return;
        }
        if (Double.isFinite(contact)) { impact(); return; }
        if ((tick - actionTick) % 3 == 0) chargeTell(null, RiftRamPolicy.chargeWindupTicks());
        if ((tick - actionTick) % 6 == 0)
            ram.getWorld().playSound(to, Sound.ENTITY_RAVAGER_STEP, 1.4F, .7F);
        for(Player player:players) {
            if (closed || !host.active()) return;
            if(Math.abs(player.getY()-from.getY())>3 || !RiftRamPolicy.chargeHitsPlayer(from.getX(),from.getZ(),to.getX(),to.getZ(),
                    player.getX(),player.getZ(),chargeHits.contains(player.getUniqueId()))) continue;
            chargeHits.add(player.getUniqueId());
            if(host.damage(ram, player, RiftRamPolicy.CHARGE_DAMAGE)) {
                player.setVelocity(direction.clone().multiply(.5).setY(.2));
                // Owner-approved 5 s stun + Blindness on a legitimate hit (§6,
                // §20.4). Slowness VII drives movement negative, so this is a
                // real stop, not a token slow; chargeHits admits one hit per
                // player per charge, so it cannot chain into permanent control.
                player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,
                        RiftRamPolicy.CHARGE_BLINDNESS_TICKS, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                        RiftRamPolicy.CHARGE_STUN_TICKS,
                        RiftRamPolicy.CHARGE_STUN_SLOWNESS_AMPLIFIER));
                ram.getWorld().playSound(player.getLocation(),Sound.ENTITY_RAVAGER_ATTACK,1.2f,.8f);
                // A victim consumes only its own hit receipt. Continue along
                // the locked segment; body-blocking must not cancel the pillar run.
            }
        }
    }

    private double firstTowerContact(Location from, Vector motion) {
        var bounds = ram.getBoundingBox();
        double entry = Double.POSITIVE_INFINITY;
        for (Masonry box : RiftRamTowerLayout.forImpacts(impacts)) {
            entry = Math.min(entry, RiftRamTowerLayout.contact(from.getX() - pillar.getBlockX(),
                    from.getY() - pillar.getBlockY(), from.getZ() - pillar.getBlockZ(),
                    motion.getX(), motion.getY(), motion.getZ(),
                    bounds.getWidthX() * .5D, bounds.getHeight(), bounds.getWidthZ() * .5D, box));
        }
        return entry;
    }

    private boolean chargeBodyOpen(Location at) {
        World world = at.getWorld();
        var body = ram.getBoundingBox();
        double halfX = body.getWidthX() * .5D - 1E-4D;
        double halfZ = body.getWidthZ() * .5D - 1E-4D;
        for (int x = (int) Math.floor(at.getX() - halfX); x < at.getX() + halfX; x++) {
            for (int z = (int) Math.floor(at.getZ() - halfZ); z < at.getZ() + halfZ; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)
                        || !world.getBlockAt(x, at.getBlockY() - 1, z).getType().isSolid()) return false;
                for (int y = at.getBlockY(); y < at.getY() + body.getHeight(); y++) {
                    Location cell = new Location(world, x + .5D, y, z + .5D);
                    if (!host.inArena(cell) || !cell.getBlock().isPassable() || cell.getBlock().isLiquid())
                        return false;
                }
            }
        }
        return true;
    }

    private void impact() {
        if(action!=Action.CHARGE || banked || pillarId==null
                || impacts>=RiftRamPolicy.REQUIRED_IMPACTS) return;
        banked=true; impacts++; lastCharge=tick;
        clearCannon();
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
            pillarId=null; pillar=null; nextPillarTick=tick+35;
            int requested = RiftRamSwarmPolicy.requestedFor(pillarOrdinal,
                    RiftRamPolicy.releasePressureBonus(scalePlayers));
            // Book the whole release before spawning. The living cap limits admission, not debt.
            swarmReleases.putIfAbsent(pillarOrdinal, new SwarmRelease(struck, requested, 0));
        }
        begin(Action.STUN);
        if (siege != null) {
            if (spent) {
                siege.cool(tick);
                coolingDeadline = tick + 240;
            } else {
                siege.stage(RiftRamPolicy.finalPillarStage(impacts), tick);
            }
        }
        if(!host.checkpoint()) { fail("impact-checkpoint-failed"); return; }
        presentPillarImpact(struck, spent, impacts == RiftRamPolicy.REQUIRED_IMPACTS);
        if (spent) {
            // A surviving marksman rides the falling pillar down rather than
            // being deleted with it: it lands and keeps fighting on the floor.
            dropPillarSkeleton();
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
        int shards = 3 + (impacts % 3);
        for(int i=0;i<shards;i++) {
            double angle=i*2*Math.PI/shards;
            Location start=ram.getLocation().clone().add(0,2,0);
            try {
                BlockDisplay shard = block(start, Material.NETHERITE_BLOCK, new Vector3f(.25f, .15f, .4f));
                debris.add(new Debris(shard, start, new Vector(Math.cos(angle)*.15, .22, Math.sin(angle)*.15), tick));
            } catch (RuntimeException refusedShard) {
                // The impact and its release are already committed.
            }
        }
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
        // Keep the Ram genuinely moving: native AI hunts the nearest body, which
        // is what makes each footfall origin advance across the arena instead of
        // pulsing from one spot.
        ram.setAI(true);
        ram.setTarget(nearest(ram.getLocation(),players));
        int latest=RamMovingEarthquakePolicy.beatIndex(trampleBeats,elapsed);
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
            dust(contact,90,1.5,.3);
            ram.getWorld().playSound(contact,Sound.ENTITY_RAVAGER_STEP,2.1f,.5f);
            ram.getWorld().playSound(contact,Sound.BLOCK_ANVIL_LAND,1.4f,.55f);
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
                if(RamMovingEarthquakePolicy.frontHits(distance,p.getY()-host.floorY()-1,p.isOnGround(),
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
        int samples=Math.max(16,Math.min(Math.min(96,host.particleBudget()/3),
                (int)Math.ceil(2*Math.PI*Math.max(1.0D,radius)/.65)));
        double floor = host.floorY() + 1.0D;
        var stone = Material.DEEPSLATE.createBlockData();
        var hotSeam = new Particle.DustOptions(Color.fromRGB(0xD48DFF), 1.1F);
        List<Player> nearby = viewers.stream().filter(viewer -> viewer.getWorld().equals(front.origin.getWorld()))
                .filter(viewer -> viewer.getLocation().distanceSquared(front.origin) <= (radius + 36) * (radius + 36))
                .toList();
        for (int i = 0; i < samples; i++) {
            double angle = 2 * Math.PI * i / samples;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double crest = .36D + .23D * Math.abs(Math.sin(angle * 5 + front.beat * .8D));
            Location seam = new Location(front.origin.getWorld(),
                    front.origin.getX() + cos * radius, floor + .08D, front.origin.getZ() + sin * radius);
            if (!host.inArena(seam)) continue;
            Location lip = seam.clone().add(-cos * .23D, crest, -sin * .23D);
            for (Player viewer : nearby) {
                viewer.spawnParticle(Particle.DUST, seam, 1, .07, .06, .07, 0, hotSeam);
                viewer.spawnParticle(Particle.BLOCK, lip, 1, .13, crest * .35, .13, .025, stone);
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

    private void updateDisplays() {
        for(Iterator<Debris> it=debris.iterator();it.hasNext();) {
            Debris d=it.next(); int age=tick-d.born();
            if (age >= 30 || !d.display().isValid()) { host.remove(d.display()); it.remove(); continue; }
            Location at=d.start().clone().add(d.velocity().clone().multiply(age)).add(0,-.012*age*age,0);
            host.move(d.display(), at);
            Transformation t=d.display().getTransformation();
            d.display().setTransformation(new Transformation(t.getTranslation(),new Quaternionf().rotateXYZ(age*.18f,age*.12f,age*.09f),t.getScale(),t.getRightRotation()));
        }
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
            if (release.admitted >= release.count || room <= 0) continue;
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
        for (int distance = 0; distance <= 4; distance++) {
            int alternatives = distance == 0 ? 1 : 8;
            for (int step = 0; step < alternatives; step++) {
                double angle = (seed + step) * Math.PI / 4D;
                Location site = origin.clone().add(Math.round(Math.cos(angle) * distance), 0D,
                        Math.round(Math.sin(angle) * distance));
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
            cancelMarksmanCasts();
        } else if (Objects.equals(id(), entity)) {
            if (ramDefeated) return;
            if (impacts != RiftRamPolicy.REQUIRED_IMPACTS) {
                fail("premature-ravager-death"); return;
            }
            ramDefeated = true;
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
                && activeSwarm.isEmpty() && (siege == null || siege.clean());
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
        pillarColliderPending = !placeTowerCollider();
        repairPillarDisplays();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4D;
            int y = RiftRamPolicy.finalPillarStage(impacts) == 1
                    ? RiftRamTowerLayout.CANNON_HEIGHT : RiftRamTowerLayout.CONSTRUCTION_HEIGHT;
            Location start = pillar.clone().add(Math.cos(angle) * 2.4D, y, Math.sin(angle) * 2.4D);
            try {
                BlockDisplay shard = block(start, Material.POLISHED_BLACKSTONE_BRICKS, new Vector3f(.9F, .6F, .9F));
                debris.add(new Debris(shard, start, new Vector(Math.cos(angle) * .17D, .16D,
                        Math.sin(angle) * .17D), tick));
            } catch (RuntimeException unavailable) {
                // Structural state already owns the lost level.
            }
        }
    }

    private double standingPillarPlatformHeight() {
        return RiftRamTowerLayout.CROWN_HEIGHT;
    }

    private void clearCannon() {
        if (cannon == null) return;
        cannon.cancel();
        cannon = null;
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
        try {
            pillarSkeleton = at.getWorld().spawn(at, Skeleton.class, entity -> {
                entity.setPersistent(true);
                entity.setRemoveWhenFarAway(false);
                // On the platform the server owns the actor's position through the
                // patrol moves; gravity is only switched on for the real fall.
                entity.setGravity(false);
                entity.setAI(false);
                entity.setAware(false);
                entity.setCustomName("Предвестник Башни Разлома");
                entity.setCustomNameVisible(false);
                entity.getAttribute(Attribute.GENERIC_MAX_HEALTH)
                        .setBaseValue(WaveSixPillarSkeletonPolicy.HEALTH);
                entity.setHealth(WaveSixPillarSkeletonPolicy.HEALTH);
                entity.getAttribute(Attribute.GENERIC_SCALE).setBaseValue(1.4D);
                // The marksman never shoots a vanilla arrow: every shot is an
                // event-owned modelled projectile released by fireBoneVolley().
                entity.getEquipment().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.BOW));
                entity.getEquipment().setItemInMainHandDropChance(0f);
            });
            host.own(pillarSkeleton, true);
            pillarSkeletonId = pillarSkeleton.getUniqueId();
            pillarSkeletonSpawned = true;
            pillarSkeletonDefeated = false;
            skeletonFallen = false;
            skeletonFalling = false;
            skeletonFallStart = 0;
            skeletonStep = 0;
            skeletonLastTriple = -1; skeletonLastBone = -1; skeletonLastMove = -1;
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
        return pillarSkeleton != null && pillarSkeleton.isValid() && !pillarSkeleton.isDead();
    }

    /**
     * Drive the marksman: it repositions and fires real modelled volleys.
     *
     * <p>It only fires when it has a live target and the phase allows it; a dead
     * skeleton stops firing immediately because the actor no longer answers.</p>
     */
    private void tickPillarSkeleton(List<Player> players) {
        if (!skeletonAlive()) return;
        if (skeletonFalling) {
            skeletonCast = null;
            tickSkeletonFall();
            if (closed || skeletonFalling || !skeletonAlive()) return;
        }
        if (pillar == null && !skeletonFallen) return;
        if (skyHail != null) {
            tickSkyHail();
            return;
        }
        if (skeletonCast != null) {
            tickSpireCast(players);
            return;
        }
        Player target = players.stream().filter(player -> player.getUniqueId().equals(skeletonFocus)
                && player.isOnline() && !player.isDead() && player.getWorld().equals(pillarSkeleton.getWorld()))
                .findFirst().orElse(null);
        if (target == null || tick >= skeletonFocusUntil) {
            List<Player> visible = players.stream().filter(player -> player.isOnline() && !player.isDead()
                    && player.getWorld().equals(pillarSkeleton.getWorld()) && pillarSkeleton.hasLineOfSight(player)).toList();
            target = nearest(pillarSkeleton.getLocation(), visible.isEmpty() ? players : visible);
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
        if (skeletonFallen) {
            pillarSkeleton.setGravity(true);
            pillarSkeleton.setAI(true);
            pillarSkeleton.setAware(true);
            pillarSkeleton.setTarget(target);
            if(tick%10==0) {
                if(target!=null && (pillarSkeleton.getLocation().distanceSquared(target.getLocation())>64D
                        || !pillarSkeleton.hasLineOfSight(target)))
                    pillarSkeleton.getPathfinder().moveTo(target.getLocation(),1.0D);
                else pillarSkeleton.getPathfinder().stopPathfinding();
            }
        }
        // Only a standing platform owns the elevated patrol. Once landed the
        // same actor keeps its normal pathing and its authored ranged attacks.
        if (!skeletonFallen && pillar != null) moveMarksmanOnCrown();
        if (tick < skeletonNextCastTick || action == Action.CHARGE || action == Action.CHARGE_WARNING
                || action == Action.TRAMPLE || action == Action.TRAMPLE_WARN
                || cannon != null && cannon.busy() || siege != null && siege.busy() || target == null) return;
        if (!ramDefeated && action == Action.CHASE && pillarId != null
                && tick - lastCharge >= RiftRamPolicy.chargeCooldownTicks(players.size())) return;
        double range = Math.hypot(pillarSkeleton.getX() - target.getX(), pillarSkeleton.getZ() - target.getZ());
        Ability ability = WaveSixPillarSkeletonPolicy.nextAbility(
                tick, skeletonLastTriple, skeletonLastBone, skeletonLastLance, hasTarget, range);
        if (ability == WaveSixPillarSkeletonPolicy.Ability.NONE) return;
        int warning = WaveSixPillarSkeletonPolicy.warningTicks(ability);
        Location locked = target.getLocation().clone();
        skeletonCast = new SpireCast(ability, target.getUniqueId(), locked, tick + warning);
        pillarSkeleton.getPathfinder().stopPathfinding();
        host.pose(pillarSkeleton, ability == Ability.BONE_RAIN ? "WAVE_HAIL_AIM" : "WAVE_WINDUP",
                ability == Ability.BONE_RAIN ? warning - 16 : warning);
        if (ability == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN) {
            dust(locked, 22, 1.1D, .08D);
            locked.getWorld().playSound(locked, Sound.ENTITY_SKELETON_HURT, 1.2F, .55F);
        } else {
            pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                    Sound.ITEM_CROSSBOW_LOADING_START, 1.3F,
                    ability == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE ? .65F : 1.1F);
        }
    }

    private void moveMarksmanOnCrown() {
        Location current = pillarSkeleton.getLocation();
        if (WaveSixPillarSkeletonPolicy.shouldReposition(tick, skeletonLastMove)) {
            skeletonLastMove = tick;
            double[] offset = WaveSixPillarSkeletonPolicy.patrolOffset(++skeletonStep);
            skeletonPatrolTarget = pillar.clone().add(offset[0] * 1.65D,
                    standingPillarPlatformHeight(), offset[1] * 1.65D);
        }
        if (skeletonPatrolTarget == null) return;
        Vector remaining = skeletonPatrolTarget.toVector().subtract(current.toVector());
        if (remaining.lengthSquared() < .012D) return;
        Location next = current.add(remaining.multiply(Math.min(1D, .12D / remaining.length())));
        if (next.getBlock().isPassable() && next.clone().add(0, 2D, 0).getBlock().isPassable())
            host.move(pillarSkeleton, next);
    }

    private void tickSpireCast(List<Player> players) {
        SpireCast cast = skeletonCast;
        if (action == Action.CHARGE || action == Action.CHARGE_WARNING
                || !host.active() || !host.owns(pillarSkeleton)) {
            skeletonCast = null;
            skeletonNextCastTick = tick + 20;
            host.pose(pillarSkeleton, "WAVE_RECOVER", 10);
            return;
        }
        if (tick < cast.releaseTick()) {
            int remaining = cast.releaseTick() - tick;
            if (cast.ability() == Ability.BONE_RAIN && remaining == 16) {
                pillarSkeleton.setRotation(pillarSkeleton.getYaw(), -65F);
                host.pose(pillarSkeleton, "WAVE_HAIL_CHARGE", remaining);
                pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                        Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.6F, 1.35F);
            }
            if (tick % 5 == 0) presentSpireCharge(players, cast);
            return;
        }
        skeletonCast = null;
        skeletonNextCastTick = tick + 20;
        boolean validTarget = players.stream().anyMatch(player -> player.getUniqueId().equals(cast.target())
                && player.isOnline() && !player.isDead() && player.getWorld().equals(cast.locked().getWorld()));
        if (!validTarget) return;
        Location locked = cast.locked();
        boolean accepted;
        switch (cast.ability()) {
            case BONE_RAIN -> {
                int count = Math.clamp(6 + players.size() / 4, 6, 10);
                accepted = fireBoneRain(locked, count, 0);
                if (accepted) {
                    skeletonLastBone = tick;
                    skyHail = new SkyHail(locked, count, tick);
                }
            }
            case TRIPLE_SHOT -> {
                accepted = fireBoneVolley(locked, WaveSixPillarSkeletonPolicy.tripleShotDirections(
                        locked.getX() - pillarSkeleton.getX(), locked.getZ() - pillarSkeleton.getZ()),
                        WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_SPEED, WaveSixPillarSkeletonPolicy.ARROW_DAMAGE,
                        Ability.TRIPLE_SHOT);
                if (accepted) skeletonLastTriple = tick;
            }
            case SPIRE_LANCE -> {
                accepted = fireBoneVolley(locked, WaveSixPillarSkeletonPolicy.spread(
                        locked.getX() - pillarSkeleton.getX(), locked.getZ() - pillarSkeleton.getZ(), 1, 0D),
                        WaveSixPillarSkeletonPolicy.SPIRE_LANCE_SPEED, WaveSixPillarSkeletonPolicy.SPIRE_LANCE_DAMAGE,
                        Ability.SPIRE_LANCE);
                if (accepted) skeletonLastLance = tick;
            }
            default -> { return; }
        }
        if (accepted) {
            skeletonNextCastTick = tick + 38;
            host.pose(pillarSkeleton, "WAVE_RELEASE", 12);
            if (cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE)
                pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2F, .55F);
            if (cast.ability() == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN)
                locked.getWorld().playSound(locked, Sound.BLOCK_BONE_BLOCK_BREAK, .85F, .64F);
            pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(), Sound.ENTITY_SKELETON_SHOOT,
                    1.4F, cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE ? .48F : .85F);
        } else {
            host.pose(pillarSkeleton, "WAVE_RECOVER", 10);
        }
    }

    private void presentSpireCharge(List<Player> players, SpireCast cast) {
        Location center = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN
                ? cast.locked().clone().add(0, .12D, 0) : pillarSkeleton.getLocation().add(0, 1.5D, 0);
        boolean rain = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.BONE_RAIN;
        boolean lance = cast.ability() == WaveSixPillarSkeletonPolicy.Ability.SPIRE_LANCE;
        Vector direction = cast.locked().toVector().subtract(center.toVector()).setY(0);
        if (direction.lengthSquared() < .001D) direction.setZ(1);
        direction.normalize();
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        double radius = rain ? 1.18D : lance ? .44D : .28D;
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4 + tick * .11D;
            Location point = center.clone();
            if (rain) point.add(Math.cos(angle) * radius, (i & 1) * .18D, Math.sin(angle) * radius);
            else point.add(side.clone().multiply(Math.cos(angle) * radius))
                    .add(0, Math.sin(angle) * radius, 0).add(direction.clone().multiply((i & 1) * .38D));
            if (!host.inArena(point)) continue;
            for (Player viewer : players) {
                if (viewer.getWorld().equals(point.getWorld()) && viewer.getLocation().distanceSquared(point) < 48 * 48)
                    viewer.spawnParticle(lance ? Particle.ELECTRIC_SPARK : rain ? Particle.ASH : Particle.CRIT,
                            point, 1, .018D, .018D, .018D, .015D);
            }
        }
        if (rain) {
            double extent = cast.releaseTick() - tick > 16 ? 2.4D : 5D;
            for (int i = 0; i < 12; i++) {
                double offset = (i % 3 - 1) * extent;
                Location edge = center.clone();
                switch (i / 3) {
                    case 0 -> edge.add(offset, 0, -extent);
                    case 1 -> edge.add(offset, 0, extent);
                    case 2 -> edge.add(-extent, 0, offset);
                    case 3 -> edge.add(extent, 0, offset);
                    default -> throw new IllegalStateException();
                }
                if (host.inArena(edge)) dust(edge, 2, .16D, .08D);
            }
            Location above = center.clone().add(0, Math.min(3.5D, WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT), 0);
            if (!host.inArena(above) || !above.getBlock().isPassable()) return;
            for (Player viewer : players) {
                if (viewer.getWorld().equals(above.getWorld()) && viewer.getLocation().distanceSquared(above) < 48 * 48) {
                    viewer.spawnParticle(Particle.SOUL, above, 3, .53D, .18D, .53D, .016D);
                }
            }
        }
    }

    private void tickSkyHail() {
        int age = tick - skyHail.firstVolley();
        if (age == 10 || age == 20) fireBoneRain(skyHail.centre(), skyHail.count(), age / 10);
        if (age >= 20) skyHail = null;
    }

    private boolean fireBoneRain(Location target, int count, int row) {
        if (!target.getWorld().equals(pillarSkeleton.getWorld())) return false;
        UUID volley = UUID.randomUUID();
        if (!host.reserveMarksmanVolley(volley, count)) return false;
        int admitted = 0;
        try {
            for (int slot = 0; slot < count; slot++) {
                double angle = (slot + row * .75D) * 2.399963D;
                double radius = slot == 0 ? 0D : 4.9D * Math.sqrt((double) slot / (count - 1));
                Location column = target.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
                Location origin = hailOrigin(column);
                if (origin != null && releaseSpireArrow(origin, new Vector(0, -1, 0),
                        WaveSixPillarSkeletonPolicy.BONE_RAIN_SPEED,
                        WaveSixPillarSkeletonPolicy.ARROW_DAMAGE, Ability.BONE_RAIN, volley)) admitted++;
            }
        } finally {
            host.releaseMarksmanReservations(volley);
        }
        if (admitted == 0) return false;
        hailVolleys.put(volley, new HailVolley(new HashSet<>(),
                tick + WaveSixPillarSkeletonPolicy.PROJECTILE_LIFETIME_TICKS));
        target.getWorld().playSound(target, Sound.ENTITY_SKELETON_SHOOT, 1.3F, .6F);
        return true;
    }

    private Location hailOrigin(Location column) {
        Location top = null;
        for (int y = 1; y <= WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT; y++) {
            Location candidate = column.clone().add(0, y, 0);
            if (!host.inArena(candidate) || !host.canLaunchBoneArrow(candidate)) break;
            if (y >= 5) top = candidate;
        }
        return top;
    }

    private boolean fireBoneVolley(Location target, double[][] headings, double speed, double damage, Ability ability) {
        if (headings.length == 0 || !pillarSkeleton.getWorld().equals(target.getWorld())) return false;
        UUID volley = UUID.randomUUID();
        if (!host.reserveMarksmanVolley(volley, headings.length)) return false;
        Location eye = pillarSkeleton.getEyeLocation();
        double horizontal = Math.hypot(target.getX() - eye.getX(), target.getZ() - eye.getZ());
        double pitch = ((target.getY() + .9D) - eye.getY()) / Math.max(.001D, horizontal);
        int admitted = 0;
        try {
            for (double[] heading : headings) {
                Vector aim = new Vector(heading[0], pitch, heading[1]).normalize();
                Location origin = eye.clone().add(aim.clone().multiply(.7D));
                if (releaseSpireArrow(origin, aim, speed, damage, ability, volley)) admitted++;
            }
        } finally {
            host.releaseMarksmanReservations(volley);
        }
        return admitted > 0;
    }

    private boolean releaseSpireArrow(Location origin, Vector direction, double speed, double damage,
                                      Ability ability, UUID volley) {
        Arrow arrow = null;
        try {
            arrow = host.canLaunchBoneArrow(origin) ? host.spawnBoneArrow(origin, direction, speed, damage) : null;
            if (arrow != null) {
                arrow.setShooter(pillarSkeleton);
                arrow.setDamage(damage);
                if (host.prepareBoneArrow(arrow, ability, volley)) {
                    marksmanProjectiles.add(arrow);
                    return true;
                }
            }
        } catch (RuntimeException unavailable) {
            // A refused Sky Hail slot does not erase its other admitted arrows.
        }
        if (arrow != null) host.remove(arrow);
        return false;
    }

    private void cancelMarksmanCasts() {
        skeletonCast = null;
        skyHail = null;
        marksmanProjectiles.forEach(host::remove);
        marksmanProjectiles.clear();
        hailVolleys.clear();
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
        if (!WaveSixPillarSkeletonPolicy.shouldFall(impacts, skeletonAlive(), skeletonFallen)) return;
        if (skeletonFalling) return;
        cancelMarksmanCasts();
        skeletonFalling = true;
        skeletonFallStart = tick;
        host.pose(pillarSkeleton, "WAVE_FALL", WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS);
        pillarSkeleton.setAI(false);
        pillarSkeleton.setAware(false);
        pillarSkeleton.setTarget(null);
        pillarSkeleton.setGravity(true);
        // Cancel any residual horizontal drift, then let gravity do the work.
        pillarSkeleton.setVelocity(new Vector(0, pillarSkeleton.getVelocity().getY(), 0));
        pillarSkeleton.getWorld().playSound(pillarSkeleton.getLocation(),
                Sound.ENTITY_SKELETON_STEP, 1.5f, .7f);
        dust(pillarSkeleton.getLocation(), 12, .6, .3);
    }

    /** Observe the real fall; commit the landing only after ground contact. */
    private void tickSkeletonFall() {
        if (!skeletonAlive()) { skeletonFalling = false; return; }
        Location at = pillarSkeleton.getLocation();
        if (WaveSixPillarSkeletonPolicy.hasLanded(at.getY(), host.floorY(), pillarSkeleton.isOnGround())) {
            landPillarSkeleton(at);
            return;
        }
        if (tick - skeletonFallStart < WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS) return;
        // Bounded fallback: physics could not settle (a lip, a fence, a slab).
        Location floor = at.clone();
        floor.setY(host.floorY() + 1.0D);
        for (int i = 0; i < 17; i++) {
            double angle = i * 2.399963D;
            Location candidate = floor.clone().add(Math.cos(angle) * i * .35D, 0, Math.sin(angle) * i * .35D);
            if (!host.swarmVolumeFree(candidate, pillarSkeleton.getWidth(), pillarSkeleton.getHeight())
                    || !host.move(pillarSkeleton, candidate)) continue;
            landPillarSkeleton(pillarSkeleton.getLocation());
            return;
        }
        fail("skeleton-landing-refused");
    }

    private void landPillarSkeleton(Location at) {
        skeletonFalling = false;
        skeletonFallen = true;
        host.pose(pillarSkeleton, "WAVE_RECOVER", 12);
        if (!host.checkpoint()) { fail("skeleton-landing-checkpoint-failed"); return; }
        if (closed) return;
        at.getWorld().playSound(at, Sound.ENTITY_SKELETON_STEP, 1.5f, .7f);
        dust(at, 30, .8, .5);
    }

    private boolean clearPillar() {
        clearStoneBarrage();
        clearCannon();
        boolean restored = host.clearPillarCollider();
        clearPillarDisplays(); pillar=null; pillarId=null;
        pillarColliderPending = false;
        pillarDisplayFailures = 0;
        return restored;
    }
    private void cleanupDisplays() { cleanupDisplays(false); }
    private void cleanupDisplays(boolean preserveActors) {
        clearPillar();
        if (siege != null && !siege.close())
            host.fail("RIFT_RAM:siege-terrain-restore-pending");
        cancelMarksmanCasts();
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
        trampleNextFrontBeat = 0; trampleWarnedBeat = -1;
    }
    public void close() {
        if(closed) return;
        closed=true; cleanupDisplays();
        if(ram!=null && ram.isValid()) host.remove(ram);
    }
    /** Remove transient presentation at shutdown while retaining the persistent actor. */
    public void suspend() {
        closed=true; cleanupDisplays(true);
        if (skeletonAlive()) { pillarSkeleton.setAI(false); pillarSkeleton.setAware(false); }
        if(ram!=null && ram.isValid()) hold();
    }

    public Map<String,String> snapshot() {
        Map<String,String> data=new LinkedHashMap<>();
        data.put("ram.schema","3");
        data.put("ram.defeated",Boolean.toString(ramDefeated));
        data.put("ram.skeleton-spawned",Boolean.toString(pillarSkeletonSpawned));
        data.put("ram.skeleton-defeated",Boolean.toString(pillarSkeletonDefeated));
        data.put("ram.skeleton-fallen",Boolean.toString(skeletonFallen));
        data.put("ram.uuid",String.valueOf(id()));
        data.put("ram.impacts",Integer.toString(impacts));
        data.put("ram.tick",Integer.toString(tick));
        data.put("ram.last-charge",Integer.toString(lastCharge));
        data.put("ram.last-stomp",Integer.toString(lastStomp));
        data.put("ram.action",action.name());
        data.put("ram.action-tick",Integer.toString(actionTick));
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
            if(!"2".equals(data.get("ram.schema")) && !"3".equals(data.get("ram.schema")))
                throw new IllegalArgumentException("legacy-schema");
            impacts=Integer.parseInt(data.get("ram.impacts"));
            // A schema-2 receipt was written under the old five-plate model, so
            // an impact count above the current plate count belongs to a build
            // that no longer exists. Refusing it fails closed into recovery
            // instead of silently reinterpreting plate state.
            if(impacts<0 || impacts>RiftRamPolicy.REQUIRED_IMPACTS)
                throw new IllegalArgumentException("impact-range");
            RiftRamRecoveryPolicy.Actors actors = RiftRamRecoveryPolicy.decodeActors(data, impacts);
            ramDefeated = actors.ramDefeated();
            pillarSkeletonSpawned = actors.skeletonSpawned();
            pillarSkeletonDefeated = actors.skeletonDefeated();
            skeletonFallen = actors.skeletonFallen();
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
                    Location savedAt = marksman.getLocation();
                    Location floorProjection = savedAt.clone();
                    floorProjection.setY(host.floorY() + 1.0D);
                    // Platform actors legitimately stand above the player's arena
                    // ceiling. Validate their footprint and bounded role height,
                    // without expanding the arena used for player eligibility.
                    if (!host.inArena(floorProjection)
                            || !Double.isFinite(savedAt.getY())
                            || savedAt.getY() < host.floorY() + .5D
                            || savedAt.getY() > host.floorY() + 3.0D + RiftRamTowerLayout.CROWN_HEIGHT)
                        throw new IllegalArgumentException("saved-skeleton-outside-role-volume");
                    pillarSkeleton = marksman;
                    if (!skeletonFallen) {
                        // A restored platform marksman is positioned by the patrol
                        // moves, exactly like a freshly spawned one.
                        marksman.setGravity(false);
                    }
                }
            }
            if(data.containsKey("ram.pillar-id")) {
                if(impacts>=RiftRamPolicy.REQUIRED_IMPACTS)
                    throw new IllegalArgumentException("pillar-after-final-impact");
                pillarId=UUID.fromString(data.get("ram.pillar-id"));
                String[] xyz=data.get("ram.pillar").split(",");
                if(xyz.length!=3) throw new IllegalArgumentException("pillar-coordinate-count");
                double x=Double.parseDouble(xyz[0]),y=Double.parseDouble(xyz[1]),z=Double.parseDouble(xyz[2]);
                if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)) throw new IllegalArgumentException("pillar-nonfinite");
                pillar=new Location(ram.getWorld(),x,y,z);
                if(!pillarSiteSafe(pillar, impacts) || !buildPillar()) throw new IllegalArgumentException("pillar-site-invalid");
            }
            // A crash after collision commit but before the accepted landing
            // resumes that landing, never a replacement actor or a new impact.
            if (impacts == RiftRamPolicy.REQUIRED_IMPACTS && skeletonAlive() && !skeletonFallen) {
                dropPillarSkeleton();
                if (closed) return;
            }
            if (!ramDefeated) hold();
            host.visualsChanged();
        } catch(RuntimeException failure) { fail("restore-refused:"+failure.getMessage()); }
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
        for (int ordinal = 1; ordinal <= RiftRamPolicy.PILLAR_COUNT; ordinal++) {
            String stored = data.get("ram.swarm." + ordinal);
            if (stored == null) continue;
            String[] fields = stored.split(",", -1);
            int destroyed = impacts == RiftRamPolicy.REQUIRED_IMPACTS
                    ? RiftRamPolicy.PILLAR_COUNT : Math.min(impacts, RiftRamPolicy.PILLAR_COUNT - 1);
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
