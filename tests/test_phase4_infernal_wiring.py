"""Phase 4 infernal expansion - the live wiring in the real end-event monolith.

The pure policies are proven in ``test_phase4_infernal_expansion.py``. This file
proves the *server* really consults them: the Overload floor is the static
80/20 split of the whole allowed arena, the two signature spells are gated once
per HP threshold, and the Infernal Forge's vulnerable window really feeds the
boss damage multiplier.
"""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MONOLITH = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"


def _source() -> str:
    return MONOLITH.read_text(encoding="utf-8")


def test_inferno_floor_is_the_static_80_20_split():
    source = _source()
    assert "import me.copimine.endevent.domain.InfernoSurfacePolicy;" in source
    # The cast paints one static network over the whole allowed square.
    assert "InfernoSurfacePolicy.paint(" in source
    assert "InfernoSurfacePolicy.isHot(" in source
    assert "private void paintInfernoSafeNetwork(Map<InfernoArenaLifecyclePolicy.Cell, Block> eligibleFloor," in source
    assert "paintInfernoSafeNetwork(eligibleFloor, radius, surface);" in source
    # The retired decaying cold islands must not come back.
    assert "InfernoDecayPolicy" not in source
    assert "arenaInfernoLastRelocateTick" not in source
    assert "relocateInfernoSafeCells" not in source


def test_inferno_ratio_shortfall_keeps_a_bounded_environment():
    """V7 §10.4: a discrete 80/20 shortfall may log, but never abandons Inferno.

    A disconnected or partially loaded floor can make the connected safe budget
    unreachable. The runtime must still burn every cell the policy classifies as
    hot and leave the routes it did fit, instead of refusing the whole phase-3
    environment and silently deleting the approved arena transformation.
    """

    source = _source()
    start = source.index("if (!surface.meetsApprovedRatio())")
    end = source.index("}", start)
    block = source[start:end]
    assert "BOSS_SPELL_ARENA_INFERNO_RATIO_FALLBACK" in block
    assert "InfernoSurfacePolicy.describe(surface)" in block
    assert "return;" not in block


def test_phase4_signature_spells_gated_once_per_threshold():
    source = _source()
    assert "import me.copimine.endevent.domain.BossSignatureCastGatePolicy;" in source
    assert "import me.copimine.endevent.domain.RiftFireRingPolicy;" in source
    assert "import me.copimine.endevent.domain.InfernalForgePolicy;" in source
    # The main boss tick runs the signature loop.
    assert "tickOverloadSignatureCasts(boss);" in source
    assert "BossSignatureCastGatePolicy.gate(" in source
    assert "OVERLOAD_FIRE_RING_THRESHOLDS" in source
    # A12/V7-91: the forge is a rare Overload event on its own cooldown, not an
    # HP-threshold set-piece. The ring keeps its threshold journal.
    assert "OVERLOAD_FORGE_FIRST_REQUEST_TICKS" in source
    assert "OVERLOAD_FORGE_MAX_CASTS" in source
    # Both spells really exist as server implementations.
    assert "private boolean startRiftFireRing(" in source
    assert "private boolean startInfernalForge(" in source
    assert "RiftFireRingPolicy.mayReachRing(" in source
    assert "InfernalForgePolicy.impulseConnects(" in source
    assert "InfernalForgePolicy.slamConnects(" in source


def test_forge_vulnerable_window_reaches_the_damage_multiplier():
    source = _source()
    assert "infernalForgeVulnerableUntilTick" in source
    assert "InfernalForgePolicy.VULNERABILITY_DAMAGE_MULTIPLIER" in source
    assert "return InfernalForgePolicy.VULNERABILITY_DAMAGE_MULTIPLIER;" in source


def test_signature_ledgers_retire_on_phase_leave():
    source = _source()
    assert "overloadFireRingSpentThresholds.clear();" in source
    assert "infernalForgeCasts = 0;" in source


def _signature_thresholds(source: str, name: str) -> list[float]:
    import re

    match = re.search(
        rf"{name}\s*=\s*List\.of\(([^)]*)\)", source
    )
    assert match, f"{name} must stay a real configured threshold list"
    return [float(value.strip().rstrip("D")) for value in match.group(1).split(",")]


def test_signature_thresholds_are_inside_the_overload_band():
    """V7-19: a threshold below the OVERLOAD floor is a silently deleted cast.

    The phase walk moves to RAGE at ``0.30`` (``BossPhase.OVERLOAD`` is
    ``(0.30, 0.45]``). The former ring/forge lists ended at ``0.30``/``0.26``,
    so their second authored set-piece could never fire. Every configured
    threshold must stay strictly inside the band it is gated to.
    """

    source = _source()
    ring = _signature_thresholds(source, "OVERLOAD_FIRE_RING_THRESHOLDS")
    for name, thresholds in (("ring", ring),):
        assert len(thresholds) == 2, f"{name} keeps two staggered set-pieces"
        assert thresholds == sorted(thresholds, reverse=True), (
            f"{name} thresholds are listed highest-first"
        )
        for threshold in thresholds:
            assert 0.30 < threshold <= 0.45, (
                f"{name} threshold {threshold} is outside OVERLOAD (0.30, 0.45]"
            )
    # A12/V7-91: the forge no longer shares ring windows because it no longer
    # uses HP at all; it is armed by time in the phase and its own cooldown.
    assert "OVERLOAD_FORGE_FIRST_REQUEST_TICKS = 480" in source
    assert "OVERLOAD_FORGE_MAX_CASTS = 2" in source


def test_the_solved_ring_and_forge_budgets_stay_at_the_approved_values():
    """A12 / V7-91, owner decision 2026-12-07 (master §24.3).

    A phase-long OVERLOAD keeps two ring events and two forge events. The forge
    is armed by time in the phase (480 ticks in), never by HP thresholds, and
    the ring ledger has one spent bit per ring event, so the count cannot grow
    behind the owner's back.
    """

    source = _source()
    assert "OVERLOAD_FORGE_FIRST_REQUEST_TICKS = 480" in source
    assert "OVERLOAD_FORGE_MAX_CASTS = 2" in source
    ring = _signature_thresholds(source, "OVERLOAD_FIRE_RING_THRESHOLDS")
    assert len(ring) == 2, ring


def test_the_burning_floor_never_blocks_the_ring_or_forge_forever():
    """V7 §10.3.3/§10.4: the Inferno is background, not a heavy-attack slot.

    ``ArenaInfernoPolicy`` may forbid a *new* inferno or a hard restraint while
    the floor burns, but the presence of ``arenaInfernoBlocks`` must never
    deactivate the ring/forge ticker: a phase-long burning floor would then
    silently delete both set-pieces.
    """

    source = _source()
    start = source.index("private void tickOverloadSignatureCasts(")
    gate_start = source.index("bossAbilityState != BossAbilityState.NONE", start)
    spend_ring = source.index("overloadFireRingSpentThresholds.add(", start)
    guard = source[gate_start:spend_ring]
    assert "!arenaInfernoBlocks.isEmpty()" not in guard, (
        "the inferno floor must not gate the OVERLOAD set-pieces"
    )
    # The real compatibility rule still exists, just not as a blanket gate.
    assert "ArenaInfernoPolicy.allowsConcurrent(" in source
