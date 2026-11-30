"""Execute the real Wave 7 particle adapter against Paper's payload contract.

Player playtest (2026-11-29): Wave 7 "did not start" and its minibosses stood
still.  The server log showed, every tick::

    END_RIFT_WAVE_TICK_FAILED wave=7 ... IllegalArgumentException:
    data (class org.bukkit.Particle$DustOptions) should be class java.lang.Void

Every authored Wave 7 pass names a *Void-typed* vanilla particle (END_ROD,
CRIT, SONIC_BOOM, SOUL, ...) and a colour accent.  The burst emitter treated
"accent present" as "attach DustOptions", so the first spawn of every cast
threw, the trial tick aborted and the whole room froze.

The earlier guard was a source-string assertion.  This test instead compiles
and runs the production ``Wave7AbilityEffectRuntime`` against a Bukkit stub
whose ``spawnParticle`` enforces Paper's real rule, walks every authored
ability in the policy table, and fails if any non-DUST particle is ever handed
a dust payload.  It also pins the positive case: an explicit DUST pass must
still receive its payload, so the repair cannot regress into "paint nothing".
"""

from __future__ import annotations

import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
EVENT_SRC = ROOT / "copimine-end-event/src"

ABILITIES = [
    "MARKSMAN_QUICK_SHOT",
    "MARKSMAN_HEAVY_SHOT",
    "MARKSMAN_SPREAD_SHOT",
    "MARKSMAN_SUPPORT",
    "MARKSMAN_PAIRED_CROSSFIRE",
    "MARKSMAN_DEFENDER",
    "MARKSMAN_SKY_HAIL",
    "ARCHMAGE_FANGS",
    "ARCHMAGE_FANGS_GROUP",
    "ARCHMAGE_SPEAR",
    "ARCHMAGE_STEP",
    "ARCHMAGE_BEAM",
    "ARCHMAGE_CIRCLE",
    "ARCHMAGE_CROWN",
    "ARCHMAGE_REPULSE",
    "WARDEN_NARROW_STRIKE",
    "WARDEN_WIDE_STRIKE",
    "WARDEN_SWEEP",
    "WARDEN_ECHO_SPACE",
    "WARDEN_SCULK_TRACE",
    "WARDEN_SONIC_LUNGE",
    "WARDEN_SLAM",
]

_BUKKIT_STUBS = {
    "org/bukkit/Color.java": """
package org.bukkit;

public final class Color {
    public final int red, green, blue;
    private Color(int red, int green, int blue) {
        this.red = red; this.green = green; this.blue = blue;
    }
    public static Color fromRGB(int red, int green, int blue) {
        return new Color(red, green, blue);
    }
    @Override public String toString() {
        return "Color[" + red + "," + green + "," + blue + "]";
    }
}
""",
    "org/bukkit/Particle.java": """
package org.bukkit;

/**
 * Stub with exactly the members the production runtime touches.  Every value
 * except DUST models a Void-typed particle, which is the case Paper rejects a
 * DustOptions payload for.
 */
public enum Particle {
    DUST, END_ROD, CRIT, ELECTRIC_SPARK, HAPPY_VILLAGER, SOUL_FIRE_FLAME, SOUL,
    REVERSE_PORTAL, PORTAL, DRAGON_BREATH, SONIC_BOOM, SCULK_SOUL,
    SCULK_CHARGE_POP, FLAME, SWEEP_ATTACK;

    public static final class DustOptions {
        public final Color color;
        public final float size;
        public DustOptions(Color color, float size) { this.color = color; this.size = size; }
    }

    /**
     * Paper's declared data type. The production adapter asks for it before it
     * decides whether a payload may be attached, so the stub must answer with
     * the real rule: DUST takes DustOptions, DRAGON_BREATH takes a Float (the
     * pinned Paper 26.3 API declares {@code java.lang.Float}), and every other
     * particle here is Void-typed.
     */
    @SuppressWarnings("rawtypes")
    public Class getDataType() {
        if (this == DUST) return DustOptions.class;
        if (this == DRAGON_BREATH) return Float.class;
        return Void.class;
    }
}
""",
    "org/bukkit/Bukkit.java": """
package org.bukkit;

import java.util.logging.Logger;

/** The plugin's only static service: a logger for a rejected particle. */
public final class Bukkit {
    private Bukkit() {}
    public static Logger getLogger() { return Logger.getLogger("Wave7DustProbe"); }
}
""",
    "org/bukkit/Sound.java": """
package org.bukkit;

public enum Sound {
    ENTITY_ARROW_SHOOT, ENTITY_ARROW_HIT_PLAYER, BLOCK_AMETHYST_BLOCK_CHIME,
    ENTITY_RAVAGER_ROAR, ENTITY_EVOKER_CAST_SPELL, ITEM_TRIDENT_THROW,
    ENTITY_ENDERMAN_TELEPORT, ENTITY_WARDEN_ATTACK_IMPACT,
    ENTITY_WARDEN_SONIC_BOOM, BLOCK_RESPAWN_ANCHOR_CHARGE,
    ENTITY_EVOKER_PREPARE_ATTACK, ENTITY_ILLUSIONER_PREPARE_MIRROR,
    BLOCK_BEACON_ACTIVATE, BLOCK_RESPAWN_ANCHOR_DEPLETE, ENTITY_WARDEN_ROAR,
    ENTITY_WARDEN_HEARTBEAT, ENTITY_WARDEN_LISTENING
}
""",
    "org/bukkit/util/Vector.java": """
package org.bukkit.util;

public final class Vector {
    private double x, y, z;
    public Vector(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public Vector clone() { return new Vector(x, y, z); }
    public double lengthSquared() { return x * x + y * y + z * z; }
    public Vector normalize() {
        double length = Math.sqrt(lengthSquared());
        if (length != 0.0D) { x /= length; y /= length; z /= length; }
        return this;
    }
    public Vector multiply(double factor) { x *= factor; y *= factor; z *= factor; return this; }
    public Vector add(Vector other) { x += other.x; y += other.y; z += other.z; return this; }
    public Vector subtract(Vector other) { x -= other.x; y -= other.y; z -= other.z; return this; }
    public Vector crossProduct(Vector other) {
        double nx = y * other.z - z * other.y;
        double ny = z * other.x - x * other.z;
        double nz = x * other.y - y * other.x;
        x = nx; y = ny; z = nz;
        return this;
    }
}
""",
    "org/bukkit/Location.java": """
package org.bukkit;

import org.bukkit.util.Vector;

public final class Location {
    public final World world;
    private double x, y, z;
    public Location(World world, double x, double y, double z) {
        this.world = world; this.x = x; this.y = y; this.z = z;
    }
    public World getWorld() { return world; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public Location clone() { return new Location(world, x, y, z); }
    public Location add(double dx, double dy, double dz) { x += dx; y += dy; z += dz; return this; }
    public Location add(Vector vector) {
        x += vector.getX(); y += vector.getY(); z += vector.getZ(); return this;
    }
}
""",
    "org/bukkit/World.java": """
package org.bukkit;

public class World {
    public void spawnParticle(Particle particle, Location location, int count,
                              double offsetX, double offsetY, double offsetZ, double extra) {
        Contract.spawn(particle, null);
    }
    /** Bukkit's real signature is generic: {@code <T> spawnParticle(..., T data)}. */
    public <T> void spawnParticle(Particle particle, Location location, int count,
                              double offsetX, double offsetY, double offsetZ, double extra,
                              T data) {
        Contract.spawn(particle, data);
    }
    public void playSound(Location location, Sound sound, float volume, float pitch) {
    }
}
""",
    "org/bukkit/Player.java": """
package org.bukkit;

/**
 * The player-audience sink used by CopiMineEndEvent.renderWave7AbilityBurst.
 * Its spawnParticle is generic for the same reason Bukkit's is.
 */
public final class Player {
    public final String name;
    public Player(String name) { this.name = name; }
    public <T> void spawnParticle(Particle particle, Location location, int count,
                                  double offsetX, double offsetY, double offsetZ,
                                  double extra, T data) {
        Contract.spawn(particle, data);
    }
}
""",
    "org/bukkit/Contract.java": """
package org.bukkit;

/** Paper's real payload rule, expressed as a hard failure. */
public final class Contract {
    public static int spawned;
    public static int violations;
    public static int dustPayloads;
    public static int floatPayloads;
    private Contract() {}
    public static void spawn(Particle particle, Object data) {
        spawned++;
        if (data == null) return;
        @SuppressWarnings("rawtypes")
        Class declared = particle.getDataType();
        if (!declared.isInstance(data)) {
            violations++;
            throw new IllegalArgumentException(
                    "data (class " + data.getClass().getName() + ") should be class "
                            + declared.getName());
        }
        if (data instanceof Particle.DustOptions) dustPayloads++;
        if (data instanceof Float) floatPayloads++;
    }
}
""",
}

_PROBE = """
import org.bukkit.Color;
import org.bukkit.Contract;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Player;
import org.bukkit.World;
import org.bukkit.util.Vector;

import me.copimine.endevent.runtime.wave7.Wave7AbilityEffectRuntime;

public final class Wave7DustPayloadProbe {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        World world = new World();
        Location feet = new Location(world, 0.5D, 64.0D, 0.5D);
        Location eye = new Location(world, 0.5D, 65.6D, 0.5D);
        Location impact = new Location(world, 0.5D, 64.0D, 9.0D);
        Vector aim = new Vector(0.0D, 0.0D, 1.0D);

        int abilities = 0, emissions = 0;
        for (String ability : args) {
            final int spawnedBefore = Contract.spawned;
            boolean rendered = Wave7AbilityEffectRuntime.render(ability, eye, feet, aim, impact);
            check(rendered, ability + " lost its authored particle pass");
            check(Contract.spawned > spawnedBefore,
                    ability + " rendered no particles at all");
            abilities++;
        }

        // The shape pass must also never hand a colour to a non-DUST primary;
        // the old burst emitter treated "accent present" as "attach DustOptions"
        // and that is exactly the pairing Paper rejects.
        Wave7AbilityEffectRuntime.Emitter audit =
                (particle, point, count, spreadSquared, extra, color) -> {
                    if (particle != Particle.DUST) {
                        check(color == null,
                                "render attached a dust colour to Void-typed " + particle);
                    }
                    Contract.spawn(particle, null);
                };
        for (String ability : args) {
            check(Wave7AbilityEffectRuntime.render(ability, eye, feet, aim, impact, audit),
                    ability + " lost its authored pass in the audit emitter");
        }
        check(Contract.violations == 0,
                "the audit emitter observed a non-DUST colour: " + Contract.violations);

        // Direct emitter contract: a non-DUST particle that the caller still
        // marks with a colour must not be given a dust payload.
        Wave7AbilityEffectRuntime.Emitter guard = Wave7AbilityEffectRuntime.dustAwareEmitter(
                (particle, point, count, extra, payload) -> {
                    check(payload == null,
                            "non-DUST " + particle + " received a DustOptions payload");
                    Contract.spawn(particle, payload);
                });
        guard.emit(Particle.END_ROD, feet, 3, 0.0D, 0.0D, Color.fromRGB(236, 240, 255));
        guard.emit(Particle.SONIC_BOOM, feet, 3, 0.0D, 0.0D, Color.fromRGB(96, 226, 232));

        emissions = Contract.spawned;
        check(abilities == args.length, "not every requested ability was rendered");
        check(Contract.violations == 0,
                "a Void-typed particle was handed a DustOptions payload: "
                        + Contract.violations + " time(s)");
        check(emissions > 0, "no particles were emitted, so the check is vacuous");
        check(Contract.dustPayloads == 0,
                "no Wave 7 pass names DUST as its primary, so no dust payload should be attached");

        // Positive case: the adapter must still attach a payload to a real DUST
        // pass, otherwise the repair traded a crash for a silent effect.
        Contract.spawned = 0;
        Contract.violations = 0;
        Contract.dustPayloads = 0;
        Wave7AbilityEffectRuntime.Emitter dust = Wave7AbilityEffectRuntime.dustAwareEmitter(
                (particle, point, count, extra, payload) -> {
                    check(particle == Particle.DUST, "unexpected particle in dust case: " + particle);
                    check(payload != null, "a DUST pass lost its DustOptions payload");
                    check(payload.size > 0.0F, "dust sprite size must be positive");
                    Contract.spawn(particle, payload);
                });
        dust.emit(Particle.DUST, feet, 4, 0.0D, 0.0D, Color.fromRGB(148, 96, 226));
        check(Contract.dustPayloads == 1, "explicit DUST emission was not painted");
        check(Contract.violations == 0, "explicit DUST emission violated the payload rule");

        // A DUST emission with no colour must still never crash: the adapter
        // falls back to the authored default dust sprite instead of a null or an
        // invalid payload, so the effect is painted rather than silently lost.
        Contract.dustPayloads = 0;
        Wave7AbilityEffectRuntime.Emitter noColour = Wave7AbilityEffectRuntime.dustAwareEmitter(
                (particle, point, count, extra, payload) -> {
                    check(particle == Particle.DUST, "colourless case still names DUST");
                    check(payload != null && payload.size > 0.0F,
                            "a colourless DUST pass lost its default sprite payload");
                    Contract.spawn(particle, payload);
                });
        noColour.emit(Particle.DUST, feet, 1, 0.0D, 0.0D, null);
        check(Contract.dustPayloads == 1 && Contract.violations == 0,
                "the colourless DUST fallback did not paint exactly one valid sprite");

        // Paper 26.3 declares DRAGON_BREATH's data type as java.lang.Float. The
        // adapter must return that Float, not a DustOptions, and the sink must
        // accept it; the old unconditional DustOptions cast threw here.
        Object breath = Wave7AbilityEffectRuntime.particlePayload(Particle.DRAGON_BREATH, null);
        check(breath instanceof Float, "DRAGON_BREATH lost its Float payload: " + breath);
        check(((Float) breath) > 0F, "DRAGON_BREATH payload must be positive");
        Contract.spawned = 0;
        Contract.violations = 0;
        Contract.spawn(Particle.DRAGON_BREATH, breath);
        check(Contract.spawned == 1 && Contract.violations == 0,
                "the world sink rejected DRAGON_BREATH's Float payload");

        // Player-audience rendering (the burst path) uses the same generic
        // spawnParticle, so a viewer must accept every typed payload and reject
        // a mismatch exactly like the world sink.
        Player viewer = new Player("audience");
        Contract.spawned = 0;
        Contract.violations = 0;
        Contract.dustPayloads = 0;
        Contract.floatPayloads = 0;
        viewer.spawnParticle(Particle.DUST, feet, 1, 0.0D, 0.0D, 0.0D, 0.0D,
                Wave7AbilityEffectRuntime.particlePayload(Particle.DUST,
                        new Particle.DustOptions(Color.fromRGB(80, 200, 255), 1.0F)));
        viewer.spawnParticle(Particle.DRAGON_BREATH, feet, 1, 0.0D, 0.0D, 0.0D, 0.0D, breath);
        viewer.spawnParticle(Particle.END_ROD, feet, 1, 0.0D, 0.0D, 0.0D, 0.0D,
                Wave7AbilityEffectRuntime.particlePayload(Particle.END_ROD, null));
        check(Contract.spawned == 3 && Contract.violations == 0
                        && Contract.dustPayloads == 1 && Contract.floatPayloads == 1,
                "the player-audience sink rejected a typed payload");
    }
}
"""


@pytest.fixture(scope="module")
def probe_root(tmp_path_factory: pytest.TempPathFactory) -> Path:
    root = tmp_path_factory.mktemp("wave7-dust-payload")
    for relative, text in _BUKKIT_STUBS.items():
        destination = root / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(text, encoding="utf-8")
    (root / "Wave7DustPayloadProbe.java").write_text(_PROBE, encoding="utf-8")

    probe = root / "Wave7DustPayloadProbe.java"
    result = subprocess.run(
        [
            "javac",
            "-encoding", "UTF-8",
            "-sourcepath", f"{root}{__import__('os').pathsep}{EVENT_SRC}",
            "-d", str(root),
            str(probe),
        ],
        capture_output=True,
        text=True,
    )
    assert result.returncode == 0, result.stdout + result.stderr
    return root


def test_every_wave7_ability_obeys_the_particle_payload_contract(probe_root: Path) -> None:
    result = subprocess.run(
        ["java", "-cp", str(probe_root), "Wave7DustPayloadProbe", *ABILITIES],
        capture_output=True,
        text=True,
    )
    assert result.returncode == 0, result.stdout + result.stderr


def test_world_sink_does_not_narrow_the_typed_payload() -> None:
    """The sink must forward the adapter's payload type unchanged.

    Paper types DRAGON_BREATH as ``java.lang.Float``. Casting every payload to
    ``Particle.DustOptions`` therefore threw a ClassCastException inside the
    caught ``RuntimeException`` branch, silently dropping the particles. The
    runtime contract is exercised above; this guard stops the cast from being
    reintroduced on a pass the authored policy table does not currently name.
    """
    source = (
        EVENT_SRC / "me/copimine/endevent/runtime/wave7/Wave7AbilityEffectRuntime.java"
    ).read_text(encoding="utf-8")
    assert "(Particle.DustOptions) particlePayload" not in source, (
        "the world sink narrows every payload to DustOptions again"
    )
    assert "particlePayload(particle, dust)" in source, (
        "the world sink no longer forwards the typed payload"
    )
