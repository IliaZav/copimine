package me.copimine.endevent.runtime;

import java.util.*;
import me.copimine.protocol.KaguneSpellFrame;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** One finite, non-destructible spell; no guardian HP, AI mobs, grab or respawn owner. */
public final class LastSealConstructRuntime {
    public record Scope(String event, long generation, UUID boss) { }
    public interface Host {
        Scope scope(LivingEntity boss);
        boolean active(LivingEntity boss);
        List<Player> participants();
        Location floor(Location near);
        boolean traversable(Location feet);
        default long animationTick(long tick) { return tick; }
        default boolean eruptionStemClear(Location feet) { return traversable(feet); }
        default double liftSpeed(Player player) { return .98D; }
        ItemDisplay create(Location origin, KaguneSpellFrame initial);
        void publish(ItemDisplay carrier, KaguneSpellFrame frame);
        default void presentation(Location origin, KaguneSpellFrame frame) { }
        default void started(Location origin, int kind, List<KaguneSpellFrame.Point> points) { }
        void warning(Location origin, List<KaguneSpellFrame.Point> points, int kind);
        void impact(Location origin, int kind);
            boolean hit(LivingEntity boss, Player player, double damage);
        void remove(ItemDisplay carrier);
        void finished(Scope scope, String reason);
        void failed(String reason);
    }
    private record FallLease(UUID world, long generation, long expiresNanos) { }
    private final Host host;
    private final Set<UUID> hits = new HashSet<>();
    // Damage listeners may reenter the encounter. A reservation is not an
    // accepted-hit receipt, and belongs to this exact synchronous contact only.
    private final Map<UUID, Object> contactReservations = new HashMap<>();
    private final Map<UUID, Location> previousPlayers = new HashMap<>();
    private final Map<UUID, FallLease> falls = new HashMap<>();
    private Scope scope;
    private ItemDisplay carrier;
    private Location origin;
    private List<KaguneSpellFrame.Point> points = List.of();
    private int kind;
    private double heading;
    private long started, lastTick = Long.MIN_VALUE, nextCleanup;
    private boolean active, impactPlayed;
    public LastSealConstructRuntime(Host host) { this.host = Objects.requireNonNull(host); }
    public boolean active() { return active; }
    /** True once this lane is cancelled and its carrier is fully retired. */
    public boolean done() {
        falls.values().removeIf(lease -> System.nanoTime() >= lease.expiresNanos());
        return !active && carrier == null && falls.isEmpty();
    }

    public boolean start(LivingEntity boss, Player target, int kind, long tick) {
        return start(boss, target, kind, tick, null);
    }

    public boolean start(LivingEntity boss, Player target, int kind, long tick, Location lockedLanding) {
        return startDelayed(boss,target,kind,tick,lockedLanding,0);
    }

    /** Publish the footprint immediately. Delay only the emergence, never retarget. */
    public boolean startDelayed(LivingEntity boss, Player target, int kind, long tick, Location lockedLanding, int delay) {
        if (delay < 0 || delay > 36) return false;
        if (active || boss == null || target == null || !host.active(boss)
                || kind < KaguneSpellFrame.STAB || kind > KaguneSpellFrame.ERUPTION) return false;
        if (!retire()) return false;
        try {
            Scope owner = host.scope(boss);
            if (owner == null || owner.event() == null || owner.event().isBlank() || owner.generation() <= 0) return false;
            // Lock the chosen ground before the warning. Movement can dodge either spell.
            Location ground = host.floor(lockedLanding == null ? target.getLocation() : lockedLanding);
            if (ground == null || !host.traversable(ground)) return false;
            Location at = ground.clone();
            double angle;
            if (kind == KaguneSpellFrame.STAB) {
                Vector approach = ground.toVector().subtract(boss.getLocation().toVector()).setY(0);
                if (approach.lengthSquared() < .01D) approach = new Vector(0, 0, 1);
                approach.normalize();
                at = host.floor(ground.clone().subtract(approach.clone().multiply(2.5D)));
                if (at == null || !host.traversable(at)) return false;
                angle = Math.atan2(approach.getZ(), approach.getX());
                // Do not thrust through a wall/Core to reach the locked point.
                for (int i = 0; i <= 6; i++) {
                    Location along = at.clone().add(approach.clone().multiply(i * .5D));
                    if (!host.traversable(along)) return false;
                }
            } else {
                angle = 0D;
                at = eruptionCentre(ground);
                if (at == null) return false;
            }
            List<KaguneSpellFrame.Point> planned = kind == KaguneSpellFrame.STAB
                    ? List.of(new KaguneSpellFrame.Point(0, 0, 0)) : ERUPTION_STEMS;
            scope = owner; origin = at; points = List.copyOf(planned); this.kind = kind; heading = angle;
            started = host.animationTick(tick); staggerTicks = delay; lastTick = Long.MIN_VALUE; hits.clear(); previousPlayers.clear(); impactPlayed = false;
            falls.values().removeIf(lease -> System.nanoTime() >= lease.expiresNanos());
            carrier = host.create(origin, frame(0));
            if (carrier == null || !carrier.isValid()) throw new IllegalStateException("construct-carrier-refused");
            host.publish(carrier, frame(0));
            active = true;
            host.started(origin, kind, points);
            host.warning(origin, points, kind);
            return true;
        } catch (RuntimeException failure) { cancel("admission-failed"); host.failed(failure.toString()); return false; }
    }

    private static final List<KaguneSpellFrame.Point> ERUPTION_STEMS = List.of(
            new KaguneSpellFrame.Point(0D, 0D, 0D),
            new KaguneSpellFrame.Point(-1.5D, 0D, -1.5D), new KaguneSpellFrame.Point(1.5D, 0D, -1.5D),
            new KaguneSpellFrame.Point(-1.5D, 0D, 1.5D), new KaguneSpellFrame.Point(1.5D, 0D, 1.5D));

    private Location eruptionCentre(Location targetFloor) {
        double baseX = Math.floor(targetFloor.getX()) + .5D;
        double baseZ = Math.floor(targetFloor.getZ()) + .5D;
        for (int[] offset : new int[][]{{0, 0}, {-2, 0}, {2, 0}, {0, -2}, {0, 2}}) {
            Location centre = new Location(targetFloor.getWorld(), baseX + offset[0],
                    targetFloor.getY(), baseZ + offset[1]);
            if (eruptionSquareClear(centre)) return centre;
        }
        return null;
    }

    private boolean eruptionSquareClear(Location centre) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (!host.traversable(centre.clone().add(x, 0D, z))) return false;
        }
        for (var stem : ERUPTION_STEMS) {
            if (!host.eruptionStemClear(centre.clone().add(stem.x(), 0D, stem.z()))) return false;
        }
        return true;
    }

    private int staggerTicks;

    public void tick(LivingEntity boss, long tick) {
        tick = host.animationTick(tick);
        if (!active) {
            if (carrier != null && tick >= nextCleanup) { nextCleanup = tick + 20L; retire(); }
            return;
        }
        if (tick == lastTick) return;
        if (boss == null || !host.active(boss) || !Objects.equals(scope, host.scope(boss))
                || carrier == null || !carrier.isValid() || tick < started || tick < lastTick) {
            cancel("owner-or-clock-lost"); return;
        }
        lastTick = tick;
        int age = (int) Math.min(1000L, tick - started - staggerTicks);
        if (age < 0) return;
        if (age >= 76) { cancel("complete"); return; }
        try {
            KaguneSpellFrame current = frame(age);
            host.publish(carrier, current); // Never damage from a frame that failed to publish.
            if (age % 4 == 0 && current.stage() != KaguneSpellFrame.WARNING)
                host.presentation(origin, current);
            if (current.stage() == KaguneSpellFrame.WARNING && age % 8 == 0) host.warning(origin, points, kind);
            if (current.canDamage() && !impactPlayed) { impactPlayed = true; host.impact(origin, kind); }
            for (Player player : host.participants()) {
                if (!active || !host.active(boss) || !Objects.equals(scope, host.scope(boss))) {
                    cancel("owner-changed-during-contact"); return;
                }
                if (player == null || !player.isOnline() || player.isDead() || !origin.getWorld().equals(player.getWorld())) continue;
                Location at = player.getLocation(), before = previousPlayers.put(player.getUniqueId(), at.clone());
                if (!current.canDamage() || hits.contains(player.getUniqueId())) continue;
                if (before == null || !before.getWorld().equals(at.getWorld()) || before.distanceSquared(at) > 25D) before = at;
                if (!current.contacts(relative(before), relative(at), player.getWidth() / 2D, player.getHeight())) continue;
                UUID playerId = player.getUniqueId();
                Object reservation = new Object();
                if (contactReservations.putIfAbsent(playerId, reservation) != null) continue;
                Scope contactScope = scope;
                ItemDisplay contactCarrier = carrier;
                long contactStarted = started;
                boolean accepted;
                try {
                    accepted = host.hit(boss, player, kind == KaguneSpellFrame.STAB ? 8D : 7D);
                } finally {
                    contactReservations.remove(playerId, reservation);
                }
                // A callback may finish this cast and admit another. Never write
                // its predecessor's receipt or cancel the newly admitted cast.
                if (!active || scope != contactScope || carrier != contactCarrier || started != contactStarted) return;
                if (!active || !host.active(boss) || !Objects.equals(scope, host.scope(boss))) {
                    cancel("owner-changed-after-contact"); return;
                }
                if (!accepted) continue;
                hits.add(playerId);
                if (kind == KaguneSpellFrame.ERUPTION) {
                    double launch = host.liftSpeed(player);
                    if (launch > 0D) {
                        falls.put(player.getUniqueId(), new FallLease(player.getWorld().getUID(), scope.generation(),
                                System.nanoTime() + 6_000_000_000L));
                        player.setFallDistance(0F);
                        player.setVelocity(new Vector(0D, launch, 0D));
                    }
                }
            }
        } catch (RuntimeException failure) { cancel("frame-failed"); host.failed(failure.toString()); }
    }

    private KaguneSpellFrame.Point relative(Location at) {
        return new KaguneSpellFrame.Point(at.getX()-origin.getX(), at.getY()-origin.getY(), at.getZ()-origin.getZ());
    }

    private KaguneSpellFrame frame(int age) {
        int stage = age < 30 ? KaguneSpellFrame.WARNING : age < 46 ? KaguneSpellFrame.EMERGING
                : age < 58 ? KaguneSpellFrame.STRIKING : KaguneSpellFrame.RETRACTING;
        int start = stage == 0 ? 0 : stage == 1 ? 30 : stage == 2 ? 46 : 58;
        int length = stage == 0 ? 30 : stage == 1 ? 16 : stage == 2 ? 12 : 18;
        return new KaguneSpellFrame(kind, stage, Math.min(1D, (age-start)/(double)length),
                Math.max(0D, (age-start-1)/(double)length), heading, points);
    }

    public boolean hasFallLease(Player player, long generation) {
        FallLease lease = falls.get(player.getUniqueId());
        return lease != null && lease.generation() == generation && System.nanoTime() < lease.expiresNanos()
                && lease.world().equals(player.getWorld().getUID());
    }

    public boolean consumeFall(Player player, long generation) {
        FallLease lease = falls.remove(player.getUniqueId());
        falls.values().removeIf(value -> System.nanoTime() >= value.expiresNanos());
        return lease != null && lease.generation() == generation && System.nanoTime() < lease.expiresNanos()
                && lease.world().equals(player.getWorld().getUID());
    }

    private boolean retire() {
        if (carrier == null) return true;
        try { host.remove(carrier); if (!carrier.isValid()) { carrier = null; return true; } }
        catch (RuntimeException ignored) { /* Keep the UUID for bounded cleanup retries. */ }
        return false;
    }

    public void cancel(String reason) {
        boolean running = active; active = false; retire(); hits.clear(); previousPlayers.clear();
        if (running) host.finished(scope, reason);
    }
}
