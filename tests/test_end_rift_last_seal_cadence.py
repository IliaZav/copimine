"""The production cocoon has one major-cast owner after the arena reveal."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
EVENT_SOURCE = (ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
                / "CopiMineEndEvent.java")


def _method(source: str, signature: str) -> str:
    start = source.index(signature)
    depth = 0
    for index in range(start, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError(f"unterminated method: {signature}")



def test_major_casts_use_the_single_siege_dispatch():
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    tick = _method(source, "private void tickCurrentBoss(")
    assert tick.index("tickLastSealMajorCast(boss, finalSealPinned, now)") < tick.index("castBossSpell(boss, false)")
    dispatch = _method(source, "private void tickLastSealMajorCast(")
    assert "lastSealGuardiansAdmitted()" in dispatch
    assert "bossHazardReservationId != null" in dispatch
    assert "isKaguneRingCastActive()" in dispatch
    assert dispatch.index("tryStartCocoonBeam") < dispatch.index("lastSealMajorCasts.tryStart")
    # The three pooled cocoon casts and the beam make the approved set of four;
    # the mapping lives in the pure helper so the timer can rank, not hardcode.
    mapping = _method(source, "private static EndRiftAiPolicy.BossSpell lastSealSpellFor(")
    assert all(spell in mapping for spell in ("KAGUNE_ERUPTION", "KAGUNE_STAB", "SMALL_KAGUNE"))
    assert "CHEST_BEAM" not in mapping
    collapse = _method(source, "private void beginCocoonFall(")
    assert "lastSealMajorCasts.clear()" in collapse
    assert 'clearKaguneRingCast("cocoon-broken")' in collapse


def test_last_seal_casts_follow_the_brain_not_a_blind_timer():
    """§9.5: readiness stays timed, but the choice of ready cast is contextual."""
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    dispatch = _method(source, "private void tickLastSealMajorCast(")
    assert "ready -> rankLastSealCasts(boss, ready)" in dispatch, (
        "the ready subset must be ranked by the boss brain, not fired in due order"
    )
    assert "bossBrain.recordAccepted" in dispatch, (
        "accepted LAST_SEAL casts must enter the brain history so repeats are penalised"
    )
    ranker = _method(source, "private List<LastSealMajorCastSchedule.Cast> rankLastSealCasts(")
    assert "chooseCurrentBossDecision(boss, pool)" in ranker
    assert "spellForAbility(decision.ability().ability())" in ranker
    # The pure schedule owns readiness; the ranker can only reorder ready casts.
    schedule = (ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
                / "runtime" / "LastSealMajorCastSchedule.java").read_text(encoding="utf-8")
    assert "java.util.function.Function<List<Cast>, List<Cast>> rank" in schedule
    assert "dueOrder.contains(cast)" in schedule
    assert "IllegalStateException" not in schedule


def test_tentacle_throw_keeps_the_high_arena_arc():
    """§12.2: the committed throw is powerful, high and far toward the rim."""
    policy = (ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
              / "domain" / "TentacleThrowPolicy.java").read_text(encoding="utf-8")
    assert "VERTICAL_SPEED = 2.54D" in policy, (
        "the authored throw must peak around thirty blocks, not the old flat 0.72"
    )
    assert "MAX_FLIGHT_TICKS = 80" in policy, (
        "the safe-flight audit must cover the whole thirty-block arc"
    )
    assert "Math.min(1.25D, impulse)" not in policy, (
        "the apex simulation must not clamp the authored throw back to nine blocks"
    )
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    search = _method(source, "private TentacleThrowPolicy.Launch safeTentacleThrowLaunch(")
    assert "heightShare * 5.0D" in search, (
        "the safe-throw search must prefer the high arc, not only raw distance"
    )
    assert ".92D" in search and ".38D" in search, (
        "low-arc fallbacks stay available for a low ceiling"
    )
    whip = _method(source, "private void renderTentacleThrowRelease(")
    assert "Particle.SWEEP_ATTACK" in whip and "Particle.END_ROD" in whip, (
        "the release must read as a visible whip, not a silent velocity change"
    )
    assert "Sound.ENTITY_PLAYER_ATTACK_SWEEP" in whip
    throw_branch = source[source.index("case THROW -> {"):]
    throw_branch = throw_branch[:throw_branch.index("case MISS_RECOVERY ->")]
    assert "renderTentacleThrowRelease(display, target," in throw_branch


def test_kagune_contacts_show_a_visible_impact():
    """§12.2: no silent health drops from ring rows, lances or 5x5 stems."""
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    ring_remove = source.index("public void repelPrelude")
    ring_hit = source.rindex(
        "public boolean hit(LivingEntity boss, Player player, double damage)", 0, ring_remove)
    assert "renderBossContactImpact(boss, player," in source[ring_hit:ring_remove]
    construct_remove = source.index("public void remove(ItemDisplay carrier)")
    construct_hit = source.rindex(
        "public boolean hit(LivingEntity boss, Player player, double damage)",
        0, construct_remove)
    assert "renderBossContactImpact(boss, player," in source[construct_hit:construct_remove]


def test_permanent_hold_uses_the_policy_window():
    """§12.2: the hold is the policy's 44-tick window, not a hardcoded clock."""
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    assert "state.temporary() ? animation\n                                    : TentacleAnimationPolicy.State.HOLD" in source


def test_surviving_seal_pressure_tightens_but_never_spams(tmp_path):
    """§12.2: the remaining seal answers faster, within a hard safety floor."""
    schedule_source = (ROOT / "copimine-end-event" / "src" / "me" / "copimine"
                       / "endevent" / "runtime" / "LastSealMajorCastSchedule.java")
    schedule = schedule_source.read_text(encoding="utf-8")
    assert "MAX_PRESSURE_ACCELERATION = 0.30D" in schedule
    assert "MIN_PRESSURE_COOLDOWN_TICKS = 60L" in schedule
    dispatch = _method(EVENT_SOURCE.read_text(encoding="utf-8"),
                       "private void tickLastSealMajorCast(")
    assert "SealBeat.fromDeaths(guardianRosterOriginal, deaths)" in dispatch
    assert "cast -> beat.admits(cast, beatAge)" in dispatch
    assert "if (beatAge < 30L) return;" in dispatch
    assert "spent | beatBit" in dispatch
    assert "int deaths = guardianDeaths.destroyedCount()" in dispatch and "(double) deaths / guardianRosterOriginal" in dispatch, (
        "pressure must come from the frozen roster, not the live party size"
    )
    assert "RIFT_LAST_SEAL_CAST" in dispatch, "the pressured cadence must be observable"
    probe = tmp_path / "PressureProbe.java"
    probe.write_text(
        r'''
import me.copimine.endevent.runtime.LastSealMajorCastSchedule;
import java.util.List;
import java.util.UUID;

public class PressureProbe {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        check(LastSealMajorCastSchedule.cooldownTicks(
                        LastSealMajorCastSchedule.Cast.ERUPTION, 0.0D) == 240L,
                "no pressure keeps the approved 240-tick eruption cooldown");
        check(LastSealMajorCastSchedule.cooldownTicks(
                        LastSealMajorCastSchedule.Cast.ERUPTION, 1.0D) == 168L,
                "full pressure sheds exactly thirty percent");
        check(LastSealMajorCastSchedule.cooldownTicks(
                        LastSealMajorCastSchedule.Cast.RING, 1.0D) == 616L,
                "the ring cooldown is accelerated, not removed");
        for (double pressure = 0.0D; pressure <= 1.0D; pressure += 0.1D) {
            long cooldown = LastSealMajorCastSchedule.cooldownTicks(
                    LastSealMajorCastSchedule.Cast.ERUPTION, pressure);
            check(cooldown >= LastSealMajorCastSchedule.MIN_PRESSURE_COOLDOWN_TICKS,
                    "a pressured cooldown never drops below the floor: " + cooldown);
        }
        check(LastSealMajorCastSchedule.cooldownTicks(null, 1.0D)
                        == LastSealMajorCastSchedule.MIN_PRESSURE_COOLDOWN_TICKS,
                "an unknown cast still obeys the floor");

        LastSealMajorCastSchedule schedule = new LastSealMajorCastSchedule();
        UUID boss = UUID.fromString("00000000-0000-0000-0000-000000000001");
        check(!schedule.tryStart(7L, boss, 0L, 1.0D, null, cast -> true),
                "nothing is due at tick zero");
        check(schedule.tryStart(7L, boss, 235L, 1.0D,
                        ready -> List.of(LastSealMajorCastSchedule.Cast.RING),
                        cast -> cast == LastSealMajorCastSchedule.Cast.RING),
                "the ring starts when it is due");
        check(!schedule.tryStart(7L, boss, 850L, 1.0D,
                        ready -> List.of(LastSealMajorCastSchedule.Cast.RING),
                        cast -> cast == LastSealMajorCastSchedule.Cast.RING),
                "the ring is not ready one tick before its pressured cooldown");
        check(schedule.tryStart(7L, boss, 851L, 1.0D,
                        ready -> List.of(LastSealMajorCastSchedule.Cast.RING),
                        cast -> cast == LastSealMajorCastSchedule.Cast.RING),
                "the ring returns on the pressured cooldown");
    }
}
''',
        encoding="utf-8",
    )
    compiled = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
         str(schedule_source), str(probe)],
        capture_output=True, text=True,
    )
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    executed = subprocess.run(
        ["java", "-cp", str(tmp_path), "PressureProbe"], capture_output=True, text=True
    )
    assert executed.returncode == 0, executed.stdout + executed.stderr


def test_followup_keeps_the_landing_lock_through_fall_protection():
    source = EVENT_SOURCE.read_text(encoding="utf-8")
    combo = _method(source, "private void tickLastSealThrowFollowup(")
    assert "isLastSealMajorTarget(target)" not in combo
    assert "isPlayerUnderTentacleControl(target)" in combo
    assert "target.getVelocity().getY() > .1D" in combo
    assert "eventTickCounter, combo.landing()" in combo
    assert "lastSealThrowFollowup = null;" in combo
