package me.copimine.endevent.runtime;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import me.copimine.endevent.domain.TentacleAnimationPolicy;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Grounded temporary carrier driven by the same rig and entity rotation as its client. */
public final class MobileKaguneSweep {
    // A player starting at the root needs about 30 ticks just to walk out
    // of R6. Fifteen extra ticks leave space for seeing and reacting to it.
    public static final int WARNING = 45;
    public static final int ACTIVE = 30;
    public static final int RECOVERY = 20;
    public static final double RADIUS = 6D;
    private static final float CONTACT_PITCH = -50F;
    private static final int SAMPLES_PER_TICK = 6;

    private final Location root;
    private final ItemDisplay carrier;
    private final int started;
    private final Set<UUID> accepted = new HashSet<>();
    private int previousAge = -1;
    private TentacleAnimationPolicy.State visualState = TentacleAnimationPolicy.State.SMALL_WINDUP;

    public MobileKaguneSweep(Location root, ItemDisplay carrier, int started) {
        this.root = root.clone();
        this.carrier = carrier;
        this.started = started;
    }

    public interface Host {
        boolean active();
        List<Player> targets(Location root);
        void phase(TentacleAnimationPolicy.State state);
        boolean hit(Player target);
    }

    public int age(int tick) { return tick - started; }
    public Location root() { return root.clone(); }
    public ItemDisplay carrier() { return carrier; }

    /** Returns false once this carrier needs to be removed. */
    public boolean advance(int now, Host host) {
        int age = now - started;
        if (!host.active() || age < 0 || age > WARNING + ACTIVE + RECOVERY) return false;
        if (age <= previousAge) return true;
        TentacleAnimationPolicy.State next = stateAt(age);
        if (next != visualState) {
            visualState = next;
            host.phase(next);
        }
        carrier.setRotation(yaw(age), pitch(age));
        int from = Math.max(WARNING, previousAge);
        int until = Math.min(WARNING + ACTIVE, age);
        previousAge = age;
        if (until < from || until == from && age > WARNING) return true;
        List<Player> targets = host.targets(root()).stream()
                .filter(player -> !accepted.contains(player.getUniqueId())).toList();
        if (targets.isEmpty()) return true;

        var attempted = new HashSet<UUID>();
        for (int sample = from * SAMPLES_PER_TICK; sample <= until * SAMPLES_PER_TICK; sample++) {
            double at = sample / (double) SAMPLES_PER_TICK;
            var sections = activePose(root, carrier.getUniqueId(), at - WARNING);
            for (Player player : targets) {
                if (!host.active()) return false;
                UUID id = player.getUniqueId();
                if (attempted.contains(id) || accepted.contains(id)
                        || sections.stream().filter(section -> section.index() >= PermanentKaguneRig.BODY_SECTION)
                                .noneMatch(section -> section.overlaps(player.getBoundingBox()))) continue;
                attempted.add(id);
                if (host.hit(player) && host.active()) {
                    accepted.add(id);
                    Vector outward = player.getLocation().toVector().subtract(root.toVector()).setY(0D);
                    if (outward.lengthSquared() > .001D) {
                        player.setVelocity(outward.normalize().multiply(.7D).setY(.20D));
                    }
                }
            }
        }
        return true;
    }

    public static List<PermanentKaguneRig.Section> activePose(Location root, UUID carrier, double elapsed) {
        Location pose = root.clone();
        pose.setYaw(root.getYaw() + (float) (360D * Math.clamp(elapsed / ACTIVE, 0D, 1D)));
        pose.setPitch(CONTACT_PITCH);
        return PermanentKaguneRig.sample(pose, carrier,
                TentacleAnimationPolicy.wireName(TentacleAnimationPolicy.State.SMALL_STRIKE), elapsed, ACTIVE);
    }

    private static TentacleAnimationPolicy.State stateAt(int age) {
        if (age < WARNING) return TentacleAnimationPolicy.State.SMALL_WINDUP;
        if (age < WARNING + ACTIVE) return TentacleAnimationPolicy.State.SMALL_STRIKE;
        return TentacleAnimationPolicy.State.SMALL_RECOVERY;
    }

    private float yaw(double age) {
        return root.getYaw() + (float) (360D * Math.clamp((age - WARNING) / ACTIVE, 0D, 1D));
    }

    private static float pitch(int age) {
        if (age < WARNING) return CONTACT_PITCH * age / WARNING;
        return CONTACT_PITCH * (1F - Math.max(0, age - WARNING - ACTIVE) / (float) RECOVERY);
    }
}
