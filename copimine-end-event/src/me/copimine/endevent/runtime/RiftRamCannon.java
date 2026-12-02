package me.copimine.endevent.runtime;

import me.copimine.endevent.domain.RiftRamTowerLayout;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/** The current main tower owns a single muzzle charge or cannonball. */
final class RiftRamCannon {
    private static final int WINDUP = 25;
    private static final int FLIGHT_LIMIT = 40;
    private static final double SPEED = 1.05D;
    private static final double DAMAGE = 9D;
    private static final double BLAST_RADIUS = 3.5D;

    private final RiftRamEncounter.Host host;
    private final Location tower;
    private int allowedAt;
    private int startedAt;
    private Location muzzle;
    private Location flightPoint;
    private Vector motion;
    private BlockDisplay barrel;
    private BlockDisplay shell;

    RiftRamCannon(RiftRamEncounter.Host host, Location tower, int tick) {
        this.host = host;
        this.tower = tower.clone();
        allowedAt = tick + 60;
    }

    boolean busy() {
        return muzzle != null;
    }

    void start(int tick, Player target) {
        if (busy() || tick < allowedAt || target == null || !target.getWorld().equals(tower.getWorld())) return;
        Location aim = target.getLocation().add(0, .9, 0);
        Vector side = aim.toVector().subtract(tower.toVector()).setY(0D);
        if (side.lengthSquared() < 36D || side.lengthSquared() > 1600D) return;
        allowedAt = tick + 30;
        Vector outward = Math.abs(side.getX()) > Math.abs(side.getZ())
                ? new Vector(Math.copySign(1, side.getX()), 0, 0)
                : new Vector(0, 0, Math.copySign(1, side.getZ()));
        Location socket = tower.clone().add(0, RiftRamTowerLayout.CANNON_HEIGHT + .5, 0)
                .add(outward.clone().multiply(2D));
        Vector heading = aim.toVector().subtract(socket.toVector()).normalize();
        Location exit = socket.clone().add(heading.clone().multiply(2.15D));
        if (!open(exit) || traceBlocks(socket, exit) != null) return;
        try {
            barrel = display(socket, Material.POLISHED_BLACKSTONE, new Vector3f(.88F, .88F, 2.2F), heading);
        } catch (RuntimeException unavailable) {
            return;
        }
        muzzle = exit;
        motion = heading.multiply(SPEED);
        startedAt = tick;
        allowedAt = tick + 115;
        sound(muzzle, Sound.ITEM_CROSSBOW_LOADING_START, 1.25F, .56F);
    }

    void tick(int tick, Ravager source, List<Player> players) {
        if (!busy()) return;
        int age = tick - startedAt;
        if (age < WINDUP) {
            if (age % 3 == 0) {
                particles(muzzle, players, Particle.ELECTRIC_SPARK, 10, .22);
                particles(muzzle, players, Particle.SMOKE, 3, .15);
            }
            return;
        }
        if (age == WINDUP) {
            if (!open(muzzle)) { cancel(); return; }
            try {
                shell = display(muzzle, Material.MAGMA_BLOCK, new Vector3f(.9F), motion);
            } catch (RuntimeException unavailable) {
                cancel();
                return;
            }
            flightPoint = muzzle.clone();
            if (barrel != null) host.move(barrel, barrel.getLocation().subtract(motion.clone().multiply(.7)));
            sound(muzzle, Sound.ENTITY_DRAGON_FIREBALL_EXPLODE, 1.5F, .52F);
            particles(muzzle, players, Particle.CAMPFIRE_COSY_SMOKE, 14, .3);
            particles(muzzle, players, Particle.FLAME, 12, .32);
            return;
        }
        if (age == WINDUP + 4 && barrel != null) {
            host.remove(barrel);
            barrel = null;
        }
        if (flightPoint == null || shell == null || !shell.isValid() || age > WINDUP + FLIGHT_LIMIT) {
            cancel();
            return;
        }
        Location next = flightPoint.clone().add(motion);
        if (!loaded(next) || !host.inArena(next)) { cancel(); return; }
        RayTraceResult block = traceBlocks(flightPoint, next);
        double stop = block == null ? motion.length()
                : block.getHitPosition().distance(flightPoint.toVector());
        Location contact = block == null ? null : block.getHitPosition().toLocation(next.getWorld());
        for (Player player : players) {
            if (!eligible(player, next)) continue;
            RayTraceResult playerHit = player.getBoundingBox().expand(.4).rayTrace(
                    flightPoint.toVector(), motion, stop);
            if (playerHit != null) {
                stop = playerHit.getHitPosition().distance(flightPoint.toVector());
                contact = playerHit.getHitPosition().toLocation(next.getWorld());
            }
        }
        if (contact != null) {
            explode(contact.subtract(motion.clone().normalize().multiply(.06D)), source, players);
            cancel();
            return;
        }
        flightPoint = next;
        if (!host.move(shell, next)) { cancel(); return; }
        particles(next, players, Particle.SMOKE, 3, .18);
        particles(next, players, Particle.FLAME, 2, .14);
    }

    void cancel() {
        if (barrel != null) host.remove(barrel);
        if (shell != null) host.remove(shell);
        barrel = null;
        shell = null;
        flightPoint = null;
        muzzle = null;
        motion = null;
    }

    private void explode(Location at, Ravager source, List<Player> players) {
        sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.8F, .65F);
        particles(at, players, Particle.EXPLOSION, 2, .4);
        particles(at, players, Particle.CAMPFIRE_COSY_SMOKE, 15, .55);
        for (Player player : players) {
            if (!host.active() || !source.isValid() || source.isDead() || !host.owns(source)) return;
            if (!eligible(player, at) || player.getLocation().distanceSquared(at) > BLAST_RADIUS * BLAST_RADIUS
                    || traceBlocks(at, player.getEyeLocation()) != null) continue;
            host.damage(source, player, DAMAGE);
        }
    }

    private BlockDisplay display(Location at, Material material, Vector3f size, Vector heading) {
        Quaternionf rotation = new Quaternionf().rotationTo(new Vector3f(0, 0, 1),
                new Vector3f((float) heading.getX(), (float) heading.getY(), (float) heading.getZ()).normalize());
        BlockDisplay display = at.getWorld().spawn(at, BlockDisplay.class, actor -> {
            actor.setBlock(material.createBlockData());
            actor.setPersistent(false);
            actor.setInvulnerable(true);
            actor.setGravity(false);
            actor.setTeleportDuration(1);
            actor.setTransformation(new Transformation(
                    new Vector3f(-size.x * .5F, -size.y * .5F, 0),
                    rotation, size, new Quaternionf()));
        });
        if (!display.isValid()) throw new IllegalStateException("cannon-display-refused");
        try {
            host.own(display, false);
            return display;
        } catch (RuntimeException failed) {
            host.remove(display);
            throw failed;
        }
    }

    private boolean open(Location point) {
        return host.inArena(point) && loaded(point) && point.getBlock().isPassable();
    }

    private static boolean loaded(Location point) {
        return point.getWorld().isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4);
    }

    private static RayTraceResult traceBlocks(Location start, Location end) {
        Vector offset = end.toVector().subtract(start.toVector());
        if (offset.lengthSquared() < 1E-8) return null;
        return start.getWorld().rayTraceBlocks(start, offset, offset.length(), FluidCollisionMode.NEVER, true);
    }

    private static boolean eligible(Player player, Location at) {
        return player.isOnline() && !player.isDead() && player.getWorld().equals(at.getWorld());
    }

    private static void particles(Location at, List<Player> players, Particle type, int count, double spread) {
        for (Player player : players) {
            if (eligible(player, at) && player.getLocation().distanceSquared(at) < 48D * 48D)
                player.spawnParticle(type, at, count, spread, spread, spread, .02D);
        }
    }

    private static void sound(Location at, Sound type, float volume, float pitch) {
        at.getWorld().playSound(at, type, volume, pitch);
    }
}
