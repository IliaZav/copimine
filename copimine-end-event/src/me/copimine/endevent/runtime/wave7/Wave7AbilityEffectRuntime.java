package me.copimine.endevent.runtime.wave7;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import java.util.function.BiConsumer;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.util.Vector;
import me.copimine.endevent.domain.Wave7AbilityEffectPolicy;
import me.copimine.endevent.domain.Wave7AbilityEffectPolicy.Pass;
import me.copimine.endevent.domain.Wave7AbilityEffectPolicy.Shape;

/**
 * Executes the authored Wave 7 ability signatures with vanilla particles.
 *
 * <p>Pure geometry: this class never decides who is hit, never spawns entities
 * and never touches state. The caller hands it a shape and an emitter, so the
 * shapes can be rendered on the server for event audience and unit-tested
 * without a world. Every position is validated first, so a dead actor or a
 * coincident target produces no NaN coordinates in the wire packet.</p>
 */
public final class Wave7AbilityEffectRuntime {
    /** Sends {@code count} particles of {@code particle} with per-point spread. */
    @FunctionalInterface
    public interface Emitter {
        void emit(Particle particle, Location point, int count, double spreadSquared,
                  double extra, Color color);
    }

    /**
     * Final spawn step. {@code dust} is non-null only when {@code particle} is
     * {@link Particle#DUST}; every implementation can therefore forward it
     * without re-checking the payload contract.
     */
    @FunctionalInterface
    public interface ParticleSink {
        void spawn(Particle particle, Location point, int count, double extra,
                   Particle.DustOptions dust);
    }

    /** Authored dust sprite size, shared by every accent pass. */
    public static final float DUST_SIZE = 1.1F;
    private static final Color DEFAULT_DUST = Color.fromRGB(148, 96, 226);
    private static final Set<Particle> REPORTED_PARTICLES = ConcurrentHashMap.newKeySet();

    /**
     * Adapter from an authored {@link Emitter} to a payload-accurate
     * {@link ParticleSink}.
     *
     * <p>Bukkit validates a {@code spawnParticle} payload against the particle's
     * declared data type. A {@link Particle.DustOptions} passed to END_ROD, SOUL,
     * SONIC_BOOM or any other {@code Void}-typed particle throws
     * {@code IllegalArgumentException: data (class Particle$DustOptions) should
     * be class java.lang.Void}, which used to escape the Wave 7 tick and abort
     * the whole trial. Every payload decision now goes through this one adapter,
     * so a caller cannot reintroduce the mismatch.</p>
     *
     * @param sink final spawn step, called once per authored particle point
     * @return an emitter that only ever pairs DUST with a dust payload
     */
    public static Emitter dustAwareEmitter(ParticleSink sink) {
        if (sink == null) {
            throw new IllegalArgumentException("particle sink is required");
        }
        return (particle, point, count, spreadSquared, extra, color) -> {
            Particle.DustOptions dust = particle.getDataType() == Particle.DustOptions.class
                    ? new Particle.DustOptions(color == null ? DEFAULT_DUST : color, DUST_SIZE) : null;
            sink.spawn(particle, point, count, extra, dust);
        };
    }

    public static Object particlePayload(Particle particle, Particle.DustOptions dust) {
        Class<?> type = particle.getDataType();
        if (type == Particle.DustOptions.class) {
            return dust == null ? new Particle.DustOptions(DEFAULT_DUST, DUST_SIZE) : dust;
        }
        if (type == Float.class && particle == Particle.DRAGON_BREATH) return .65F;
        if (type != Void.class) throw new IllegalArgumentException("Unsupported particle payload " + type.getName());
        return null;
    }

    public static void reportRejectedParticle(Particle particle, RuntimeException cause) {
        if (REPORTED_PARTICLES.add(particle)) {
            Bukkit.getLogger().log(Level.WARNING, "End Rift Wave 7 particle rejected: " + particle, cause);
        }
    }

    private static final double RING_STEP_RADIANS = Math.toRadians(15.0D);

    private Wave7AbilityEffectRuntime() {
    }

    public static boolean render(String abilityId, Location actorEye, Location actorFeet,
                                 Vector aim, Location impact) {
        List<Pass> passes = Wave7AbilityEffectPolicy.passes(abilityId);
        if (passes.isEmpty() || actorFeet == null || actorFeet.getWorld() == null) return false;
        Emitter emitter = dustAwareEmitter((particle, point, count, extra, dust) -> {
            try {
                World world = actorFeet.getWorld();
                // Hand Paper the payload exactly as the adapter typed it: a
                // DustOptions for DUST, a Float for DRAGON_BREATH, null for a
                // Void-typed particle. Casting every payload to DustOptions
                // turned the dragon-breath pass into a ClassCastException.
                world.spawnParticle(particle, point, count, 0D, 0D, 0D, extra,
                        particlePayload(particle, dust));
            } catch (RuntimeException rejected) {
                reportRejectedParticle(particle, rejected);
            }
        });
        return render(abilityId, actorEye, actorFeet, aim, impact, emitter);
    }

    /** Render every pass of {@code abilityId}; false when the ability has no authored shape. */
    public static boolean render(String abilityId, Location actorEye, Location actorFeet,
                                 Vector aim, Location impact, Emitter emitter) {
        List<Pass> passes = Wave7AbilityEffectPolicy.passes(abilityId);
        if (passes.isEmpty() || actorFeet == null || actorFeet.getWorld() == null
                || emitter == null || !finite(actorFeet)) return false;
        Vector direction = safeDirection(aim);
        boolean physicalShot = abilityId != null && (abilityId.contains("SHOT")
                || abilityId.contains("CROSSFIRE") || abilityId.equals("ARCHMAGE_SPEAR"));
        for (Pass authored : passes) {
            if (physicalShot && (authored.shape() == Shape.IMPACT_BURST
                    || authored.shape() == Shape.TARGET_OUTLINE || authored.shape() == Shape.PROJECTILE_TRAIL)) continue;
            Pass pass = physicalShot && authored.shape() == Shape.AIM_LANCE
                    ? new Pass(authored.shape(), Math.min(10,authored.count()),1.2D,.12D,authored.height(),
                            authored.spread(),authored.particle(),authored.accentParticle(),authored.glow()) : authored;
            Particle primary = particle(pass.particle());
            if (primary == null) continue;
            // Only DUST carries a DustOptions payload. An authored accent name
            // (DUST_PURPLE, ...) must never be handed to a non-dust particle:
            // Paper validates the payload against the particle's declared data
            // type and throws IllegalArgumentException, which previously escaped
            // renderWave7AbilityBurst and aborted the Wave 7 combat tick.
            Color colour = primary == Particle.DUST ? colour(pass.accentParticle()) : null;
            if (primary == Particle.DUST && colour == null) colour = DEFAULT_DUST;
            renderPass(abilityId, pass, primary, colour, actorEye == null ? actorFeet : actorEye,
                    actorFeet, direction, impact, emitter);
        }
        return true;
    }

    private static void renderPass(String ability, Pass pass, Particle particle, Color colour,
                                   Location eye, Location feet, Vector direction,
                                   Location impact, Emitter emitter) {
        boolean archer = ability.startsWith("MARKSMAN");
        boolean mage = ability.startsWith("ARCHMAGE");
        boolean warden = ability.contains("WARDEN");
        World world = feet.getWorld();
        double extra = pass.spread();
        switch (pass.shape()) {
            case GROUND_RING -> {
                double radius = Math.max(0.25D, pass.radius());
                int steps = Math.max(6, Math.min(32, pass.count()));
                for (int i = 0; i < steps; i++) {
                    double angle = i * (Math.PI * 2.0D / steps);
                    double scallop = warden ? .29D*(1+Math.cos(6*angle)) :
                            mage ? .36D*Math.pow(Math.sin(4*angle), 4) : .03D;
                    Location point = feet.clone().add(Math.cos(angle) * radius, .09D+scallop,
                            Math.sin(angle) * radius);
                    if (finite(point)) emitter.emit(particle, point, 1, 0.0D, extra, colour);
                }
            }
            case TARGET_OUTLINE -> {
                Location centre = impact == null || !finite(impact) ? feet : impact;
                double radius = Math.max(0.5D, pass.radius());
                int steps = Math.max(8, Math.min(32, pass.count()));
                for (int i = 0; i < steps; i++) {
                    double angle = i * (Math.PI * 2.0D / steps);
                    Location point = centre.clone().add(Math.cos(angle) * radius, 0.05D,
                            Math.sin(angle) * radius);
                    if (finite(point)) emitter.emit(particle, point, 1, 0.0D, extra, colour);
                }
            }
            case AIM_LANCE -> {
                double length = Math.max(0.5D, pass.extent());
                double radius = Math.max(0.0D, pass.radius());
                // Orthonormal cross-section: an oblique cast stays round instead
                // of flattening its ribbon against the world horizontal plane.
                Vector side = Math.abs(direction.getY()) > .95D ? new Vector(1,0,0)
                        : direction.clone().crossProduct(new Vector(0,1,0)).normalize();
                Vector normal = side.clone().crossProduct(direction).normalize();
                int points = Math.max(6, Math.min(40, pass.count()));
                for (int i=0; i<points; i++) {
                    double u = i/(double)(points-1), angle=u*Math.PI*4;
                    double r=radius*Math.sin(Math.PI*u);
                    if (archer) {
                        // Fletching on either side of the muzzle, no false line to the target.
                        angle=(i&1)*Math.PI;
                        r*=2.3D*(1-u);
                    } else if (warden) {
                        angle=u*Math.PI*6;
                        r*=.55D+u;
                    } else if (mage) angle+=(i&1)*Math.PI;
                    Location point=eye.clone().add(direction.clone().multiply(length*u))
                            .add(side.clone().multiply(Math.cos(angle)*r))
                            .add(normal.clone().multiply(Math.sin(angle)*r));
                    if (finite(point)) emitter.emit(particle, point, 1, 0, extra, colour);
                }
            }
            case HELIX -> {
                double radius = Math.max(0.1D, pass.radius());
                double height = Math.max(0.4D, pass.height());
                int points = Math.max(4, Math.min(40, pass.count()));
                for (int i = 0; i < points; i++) {
                    double t = i / (double) points;
                    double angle = t * Math.PI * 4.0D + (mage ? (i&1)*Math.PI : 0);
                    double reach = radius * (mage ? .6D+.55D*Math.sin(t*Math.PI) : 1D);
                    Location point = feet.clone()
                            .add(Math.cos(angle) * reach, 0.2D + t * height, Math.sin(angle) * reach);
                    if (finite(point)) emitter.emit(particle, point, 1, 0.0D, extra, colour);
                }
            }
            case IMPACT_BURST -> {
                Location centre = impact == null || !finite(impact) ? feet : impact;
                double radius = Math.max(.2D, pass.radius());
                double height = Math.max(.3D, pass.height());
                int points = Math.max(8, Math.min(40, pass.count()));
                // Golden-angle distribution covers the whole shell, not a single
                // tilted helix masquerading as a spherical burst.
                for (int i=0; i<points; i++) {
                    double y=1-2*(i+.5D)/points, r=Math.sqrt(Math.max(0,1-y*y));
                    double angle=i*Math.PI*(3-Math.sqrt(5));
                    Location point=centre.clone().add(Math.cos(angle)*r*radius,
                            .15D+(y+1)*height*.5D, Math.sin(angle)*r*radius);
                    if (finite(point)) emitter.emit(particle, point, 1,0,extra,colour);
                }
            }
            case SELF_AURA -> {
                int points = Math.max(2, Math.min(40, pass.count()));
                double radius = Math.max(0.05D, pass.radius());
                double height = Math.max(0.2D, pass.height());
                for (int i = 0; i < points; i++) {
                    double angle = i * (Math.PI * 2.0D / points);
                    Location point = feet.clone()
                            .add(Math.cos(angle) * radius, height + (archer ? .29D*Math.sin(angle) : .19D*Math.cos(3*angle)), Math.sin(angle) * radius);
                    if (finite(point)) emitter.emit(particle, point, 1, 0.0D, extra, colour);
                }
            }
            case PROJECTILE_TRAIL -> {
                Location from = eye.clone();
                int points = Math.max(2, Math.min(40, pass.count()));
                double length = Math.max(1.0D, pass.extent());
                for (int i = 0; i < points; i++) {
                    Location point = from.clone().add(direction.clone().multiply(length * i / points));
                    if (finite(point)) emitter.emit(particle, point, 1, 0.0D, extra, colour);
                }
            }
        }
    }

    /** Play the authored release sound for one ability. */
    public static void playRelease(World world, Location at, String abilityId, float volume, float pitch) {
        play(world, at, Wave7AbilityEffectPolicy.releaseSound(abilityId), volume, pitch);
    }

    /** Play the authored telegraph cue for one ability. */
    public static void playTelegraph(World world, Location at, String abilityId) {
        play(world, at, Wave7AbilityEffectPolicy.telegraphSound(abilityId), 0.45F, 1.0F);
    }

    private static void play(World world, Location at, String soundName, float volume, float pitch) {
        if (world == null || at == null || soundName == null || soundName.isBlank()) return;
        try {
            Sound sound = Sound.valueOf(soundName);
            world.playSound(at, sound, volume, pitch);
        } catch (IllegalArgumentException unknownSound) {
            // An unresolved key is a silent ability, never a crash.
        }
    }

    /** A shape executor for a caller that only has a level emitter. */
    public static Emitter adapt(BiConsumer<Particle, Location> emit) {
        return (particle, point, count, spreadSquared, extra, color) -> {
            for (int i = 0; i < count; i++) emit.accept(particle, point);
        };
    }

    private static Particle particle(String name) {
        if (name == null || name.isBlank()) return null;
        String trimmed = name.trim().toUpperCase(java.util.Locale.ROOT);
        int underscore = trimmed.lastIndexOf('_');
        if (trimmed.startsWith("DUST_") && underscore > 0) return Particle.DUST;
        try {
            return Particle.valueOf(trimmed);
        } catch (IllegalArgumentException unknownParticle) {
            return null;
        }
    }

    private static Color colour(String accent) {
        if (accent == null) return null;
        return switch (accent.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "DUST_PURPLE" -> Color.fromRGB(148, 96, 226);
            case "DUST_CYAN" -> Color.fromRGB(96, 226, 232);
            case "DUST_RED" -> Color.fromRGB(226, 72, 66);
            case "DUST_WHITE" -> Color.fromRGB(236, 240, 255);
            case "DUST_GREEN" -> Color.fromRGB(110, 236, 150);
            case "DUST_MAGENTA" -> Color.fromRGB(232, 96, 214);
            default -> null;
        };
    }

    private static Vector safeDirection(Vector aim) {
        if (aim == null || !finite(aim) || aim.lengthSquared() < 1.0E-6D) {
            return new Vector(0.0D, 0.0D, 1.0D);
        }
        return aim.clone().normalize();
    }

    private static boolean finite(Location location) {
        return location != null && location.getWorld() != null
                && Double.isFinite(location.getX()) && Double.isFinite(location.getY())
                && Double.isFinite(location.getZ());
    }

    private static boolean finite(Vector vector) {
        return Double.isFinite(vector.getX()) && Double.isFinite(vector.getY())
                && Double.isFinite(vector.getZ());
    }
}
