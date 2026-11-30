"""Prove the boss durability contracts at the adapter boundary.

The two probes compile the real adapter methods against small stubs, so the
assertions describe behaviour (ordering, rejection, retry) instead of the
presence of a source string.
"""

from pathlib import Path
import os
import shutil
import subprocess


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def _method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for cursor in range(opening, len(source)):
        depth += (source[cursor] == "{") - (source[cursor] == "}")
        if depth == 0:
            return source[start : cursor + 1]
    raise AssertionError(f"unterminated method: {signature}")


def _tool(name):
    java_home = os.environ.get("JAVA_HOME")
    executable = name + (".exe" if os.name == "nt" else "")
    if java_home:
        candidate = Path(java_home) / "bin" / executable
        if candidate.is_file():
            return str(candidate)
    found = shutil.which(name)
    assert found, f"{name} is required to compile the boss durability probe"
    return found


def _run_probe(tmp_path, name, probe_source, domain_types=()):
    probe = tmp_path / f"{name}.java"
    probe.write_text(probe_source, encoding="utf-8")
    compiled = subprocess.run(
        [_tool("javac"), "-encoding", "UTF-8", "-d", str(tmp_path),
         *(str(DOMAIN / (type_name + ".java")) for type_name in domain_types),
         str(probe)],
        capture_output=True, text=True)
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    executed = subprocess.run(
        [_tool("java"), "-cp", str(tmp_path), name],
        capture_output=True, text=True)
    assert executed.returncode == 0, executed.stdout + executed.stderr


def test_half_repel_is_durable_before_its_effects(tmp_path):
    method = _method(SOURCE.read_text(encoding="utf-8"),
                     "private void commitBossHalfRepel(LivingEntity boss)")
    _run_probe(tmp_path, "BossHalfRepelProbe", r'''
import java.util.*;

public class BossHalfRepelProbe {
    static final class LivingEntity {
        UUID getUniqueId() { return UUID.fromString("00000000-0000-0000-0000-0000000000aa"); }
    }
    static final class Log { void warning(String message) { } }

    final Log log = new Log();
    Log getLogger() { return log; }
    long eventId = 1L;
    boolean bossHalfRepelCommitted;
    boolean saveResult = true;
    boolean effects;
    final List<String> order = new ArrayList<>();

    boolean saveStateSync() { order.add("save"); return saveResult; }
    void cancelBossCastForHalfRepel() { order.add("cancel"); }
    void applyBossHalfRepel(LivingEntity boss) { order.add("effects"); effects = true; }

''' + method + r'''

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        BossHalfRepelProbe durable = new BossHalfRepelProbe();
        durable.commitBossHalfRepel(new LivingEntity());
        check(durable.bossHalfRepelCommitted && durable.effects,
                "a saved repel must stay committed and play its effects");
        check(durable.order.equals(List.of("save", "cancel", "effects")),
                "the cast must be cancelled after the durable save and before the effects: " + durable.order);

        BossHalfRepelProbe failed = new BossHalfRepelProbe();
        failed.saveResult = false;
        failed.commitBossHalfRepel(new LivingEntity());
        check(!failed.bossHalfRepelCommitted,
                "a failed save must release the flag so a later tick retries");
        check(!failed.effects && failed.order.equals(List.of("save")),
                "a failed save must not play the blind/slow/knockback: " + failed.order);

        failed.saveResult = true;
        failed.commitBossHalfRepel(new LivingEntity());
        check(failed.bossHalfRepelCommitted && failed.effects,
                "the retry after a failed save must apply the repel once");
        check(failed.order.equals(List.of("save", "save", "cancel", "effects")),
                "retry must save before the effects exactly once: " + failed.order);
    }
}
''')


def test_two_simultaneous_lethal_hits_commit_the_defeat_exactly_once(tmp_path):
    """Spec 8.1: a second lethal hit in the same tick must not restart the defeat."""
    method = _method(SOURCE.read_text(encoding="utf-8"),
                     "private void commitOfficialBossDefeat(LivingEntity boss, Entity source)")
    _run_probe(tmp_path, "BossSingleDefeatProbe", r"""
import java.util.*;
import me.copimine.endevent.domain.*;

public class BossSingleDefeatProbe {
    static class Entity {
        private final UUID id = UUID.randomUUID();
        UUID getUniqueId() { return id; }
    }
    static final class Player extends Entity { }
    static final class LivingEntity {
        double health = 1.0D;
        boolean dead;
        boolean valid = true;
        double getHealth() { return health; }
        void setHealth(double value) { health = value; dead = value <= 0.0D; }
        boolean isDead() { return dead; }
        boolean isValid() { return valid; }
        void setInvulnerable(boolean value) { }
        PersistentDataContainer getPersistentDataContainer() { return new PersistentDataContainer(); }
        UUID getUniqueId() { return UUID.fromString("00000000-0000-0000-0000-0000000000aa"); }
    }
    static final class PersistentDataType {
        static final PersistentDataType BYTE = new PersistentDataType();
    }
    static final class PersistentDataContainer {
        void set(Object key, PersistentDataType type, byte value) { }
    }
    static final class Log {
        void info(String message) { }
    }

    final Log log = new Log();
    Log getLogger() { return log; }
    long eventId = 42L;
    BossPhase bossPhase = BossPhase.LAST_SEAL;
    UUID bossKillerUuid;
    boolean bossDefeatCinematicStarted;
    boolean testBoss;
    Object keyBossDefeatPending;
    Player owner;
    int prepares;
    int cinematics;

    Player playerDamageOwner(Entity source) { return owner; }
    boolean isActiveBossParticipant(Player player) { return true; }
    boolean isOfficialBoss(LivingEntity boss) { return false; }
    boolean isTestBoss(LivingEntity boss) { return testBoss; }
    boolean prepareOfficialBossDefeat(LivingEntity boss) { prepares++; return true; }
    void startBossDefeatCinematic(LivingEntity boss, Player finisher) {
        cinematics++;
        bossDefeatCinematicStarted = true;
    }

""" + method + r"""

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        BossSingleDefeatProbe probe = new BossSingleDefeatProbe();
        probe.owner = new Player();
        LivingEntity boss = new LivingEntity();
        probe.commitOfficialBossDefeat(boss, probe.owner);
        probe.commitOfficialBossDefeat(boss, probe.owner);
        check(probe.cinematics == 1,
                "two simultaneous lethal hits started " + probe.cinematics + " defeat cinematics");
        check(probe.prepares == 1,
                "the defeat preparation ran " + probe.prepares + " times for one death");
        check(boss.health > 0.0D && !boss.isDead(),
                "the committed cinematic must not zero real health inline");

        BossSingleDefeatProbe repeated = new BossSingleDefeatProbe();
        repeated.owner = new Player();
        LivingEntity second = new LivingEntity();
        repeated.commitOfficialBossDefeat(second, repeated.owner);
        repeated.commitOfficialBossDefeat(second, repeated.owner);
        check(repeated.cinematics == 1 && repeated.prepares == 1,
                "a replayed lethal callback re-ran the committed defeat");

        BossSingleDefeatProbe immediate = new BossSingleDefeatProbe();
        immediate.owner = null;
        LivingEntity environmentBoss = new LivingEntity();
        immediate.commitOfficialBossDefeat(environmentBoss, new Entity());
        check(immediate.cinematics == 0 && immediate.prepares == 1,
                "an environment hit must use the immediate path, never the player cinematic");
        check(environmentBoss.health == 0.0D,
                "the immediate path must still commit the durable death");
        immediate.commitOfficialBossDefeat(environmentBoss, new Entity());
        check(immediate.prepares == 1,
                "the immediate path re-prepared an already committed defeat");
    }
}
""", ("BossDefeatCinematicPolicy", "BossPhase"))
