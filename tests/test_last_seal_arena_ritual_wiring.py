"""The mobile Last Seal publishes bounded arena layers and restores owned geometry."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
MONOLITH = SRC / "CopiMineEndEvent.java"
POLICY = SRC / "domain" / "LastSealArenaRitualPolicy.java"


def _method(source: str, signature: str) -> str:
    start = source.index(signature)
    depth = 0
    for index in range(start, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start : index + 1]
    raise AssertionError(f"unterminated method: {signature}")


def test_the_arena_layers_are_published_through_the_signed_scene():
    source = MONOLITH.read_text('utf-8')
    visuals = _method(source, 'private void startCurrentLastSealVisuals(')
    assert 'if (isMobileLastSeal(boss)) publishLastSealEnvironment(false, false);' in visuals
    publish = _method(source, 'private void publishLastSealEnvironment(')
    assert 'tick - lastSealScenePublishTick < 100' in publish
    assert 'for (var cue : scene.cues())' in publish
    assert 'cue.lanes(), tick, restoring ? 42 : 260, stage' in publish
    assert 'audience, this::sendSpellCast' in publish


def test_the_arena_ritual_is_bounded_and_presentation_only():
    monolith = MONOLITH.read_text("utf-8")
    helper = _method(monolith, "private void renderLastSealArenaRitual(")
    # It reuses the bounded, distance- and audience-gated helpers instead of
    # spawning a raw particle per point.
    assert "spawnPatternRing(" in helper and "spawnPatternSegment(" in helper, (
        "the ritual must draw through the bounded pattern helpers"
    )
    for forbidden in ("damage(", "setHealth", "spawn(", "runTask", "createExplosion"):
        assert forbidden not in helper, f"the visual helper must not call {forbidden}"


def test_final_phase_entry_opens_geometry_before_the_same_actor_resumes_combat():
    source = MONOLITH.read_text('utf-8')
    scene = _method(source, 'private void startArenaMergeScene(')
    assert 'mobileLastSeal.owns(generation, boss.getUniqueId())' in scene
    assert 'startLastSealArenaReveal(boss, allowsDisposableLastSealReveal(boss))' in scene
    assert 'restoreLastSealArena()' in scene
    assert 'spawnLastSealAscensionBurst' not in scene
    tick = _method(source, 'private boolean tickLastSealArenaReveal(')
    assert 'mobileLastSeal.open(open, eventTickCounter)' in tick
    assert 'boss.setGravity(true)' in tick and 'mob.setAI(true)' in tick
    assert 'MobileLastSeal.REVEAL_DEADLINE' in tick
    assert 'restoreLastSealArena()' in tick


def test_the_policy_stays_a_bounded_pure_domain_class():
    policy = POLICY.read_text("utf-8")
    # Pure: the whole arena shape is exercised by a plain Java test.
    for forbidden in ("org.bukkit", "import org.", "Bukkit."):
        assert forbidden not in policy, f"the policy must stay Bukkit-free: {forbidden}"
    assert "SEAL_MAX_RADIUS" in policy and "SPIKE_MAX_HEIGHT" in policy, (
        "the ritual needs explicit finite ceilings"
    )
    # 2026-12-05 monument scale: the finale must keep using the arena, not
    # shrink back into a halo around the boss.
    for pin in ("SEAL_MAX_RADIUS = 24.0D", "SEAL_MIN_RADIUS = 9.0D",
                "SPIKE_BASE_RADIUS = 22.0D", "SPIKE_MAX_HEIGHT = 14.0D",
                "SIGIL_RADIUS = 14.0D", "SIGIL_HEIGHT = 13.0D",
                "SEAL_RING_POINTS = 64", "RITUAL_PERIOD_TICKS = 6",
                "ASCENSION_RING_COUNT = 4"):
        assert pin in policy, f"the arena ritual lost its authored scale: {pin}"
    assert "ascensionRingRadius(" in policy and "ascensionPoints()" in policy


def test_last_seal_long_range_particles_pass_the_force_flag_as_a_flag():
    source = MONOLITH.read_text("utf-8")
    ring_and_segment = source[source.index("private void spawnPatternRing("):
                              source.index("private void spawnPatternSegment(", source.index("private void spawnPatternSegment(") + 1)]
    segment_end = source.index("0.0D, 0.0D, 0.0D, 0.0D, null, true);",
                               source.index("private void spawnPatternSegment(", source.index("private void spawnPatternSegment(") + 1))
    assert "0.0D, 0.0D, 0.0D, 0.0D, null, true);" in ring_and_segment
    assert segment_end > 0
