"""The LAST_SEAL arena ritual must be large, bounded and presentation-only.

The final phase used to be announced by two small rings around the boss itself,
so the biggest fight in the encounter looked smaller than the earlier ones. The
ritual is now driven by `LastSealArenaRitualPolicy`, whose geometry is proven in
`LastSealArenaRitualPolicyTest`. This probe covers the wiring the policy test
cannot see: the monolith must actually draw the arena-scale layers, must do it
through the bounded pattern helpers, and must emit the one-shot ascension read
exactly on LAST_SEAL entry.
"""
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


def test_the_arena_ritual_is_driven_by_the_policy():
    monolith = MONOLITH.read_text("utf-8")
    visuals = _method(monolith, "private void startCurrentLastSealVisuals(")
    # The heavy arena layers redraw on the policy's slower cadence...
    assert "LastSealArenaRitualPolicy.ritualDue(" in visuals, (
        "the arena ritual must run on the policy cadence, not every tick"
    )
    assert "renderLastSealArenaRitual(" in visuals, (
        "the arena-scale layers must actually be drawn"
    )
    helper = _method(monolith, "private void renderLastSealArenaRitual(")
    # ...and each layer reads its geometry from the shared policy.
    for symbol in ("sealRadius(", "sealPhase(", "sigilRadius(", "sigilPhase(",
                   "spikeAngle(", "spikeHeight(", "pillarAngle("):
        assert f"LastSealArenaRitualPolicy.{symbol}" in helper, (
            f"the ritual must derive {symbol} from the policy"
        )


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


def test_the_ascension_burst_is_emitted_once_inside_the_merge_scene():
    monolith = MONOLITH.read_text("utf-8")
    entry = monolith.index("transition.entered().contains(BossPhase.LAST_SEAL)")
    block = monolith[entry : entry + 1600]
    # The retired ~5 s last-stand intro claimed the transformation was done and
    # is replaced by the directed 12-16 s five-shot merge scene (V6 §13.2).
    assert "startArenaMergeScene(boss)" in block, (
        "the entry must launch the directed arena-merge scene"
    )
    assert "ArenaMergeCinematicPolicy.totalMillis()" in block, (
        "the body must be held for the full directed scene"
    )
    assert "LAST_STAND_INTRO_MILLIS" not in block, (
        "the entry must not fall back to a short intro that fakes the transformation"
    )
    start = monolith.index("private void startArenaMergeScene(")
    scene = monolith[start : monolith.index("private void playArenaMergeCue(", start)]
    ignite = scene.index("ArenaMergeCinematicPolicy.Shot.LAST_SEAL_IGNITES")
    assert "spawnLastSealAscensionBurst(boss)" in scene[ignite:], (
        "the seal-ignite shot must own the single ascension read"
    )
    burst = _method(monolith, "private void spawnLastSealAscensionBurst(")
    # One-shot: it must not schedule a repeating task of its own.
    assert "runTask" not in burst, "the ascension read is a single emission, not a task"
    assert "END_ROD" in burst and "GROWL" in burst, (
        "the ascension read must lift a spine to the boss and roar"
    )
    # 2026-12-05: the hand-off now opens four concentric floor rings that reach
    # almost the arena edge instead of three small rings under the boss.
    assert "LastSealArenaRitualPolicy.ASCENSION_RING_COUNT" in burst
    assert "LastSealArenaRitualPolicy.ascensionRingRadius(" in burst
    assert "LastSealArenaRitualPolicy.ASCENSION_RING_POINTS" in burst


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
