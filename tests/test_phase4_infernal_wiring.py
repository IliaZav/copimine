"""Phase 4 infernal expansion - the live wiring in the real end-event monolith.

The pure policies are proven in ``test_phase4_infernal_expansion.py``. This file
proves the *server* really consults them: the Overload floor is the static
80/20 split of the whole allowed arena, the two signature spells are gated once
per earned phase opportunity, and the Infernal Forge's vulnerable window really feeds the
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


def test_overload_routes_both_natural_casts_through_the_shared_schedule():
    source = _source()
    assert "import me.copimine.endevent.domain.OverloadSignatureSchedule;" in source
    assert "import me.copimine.endevent.domain.RiftFireRingPolicy;" in source
    assert "import me.copimine.endevent.domain.InfernalForgePolicy;" in source
    # The main boss tick runs the signature loop.
    assert "tickOverloadSignatureCasts(boss);" in source
    assert "overloadSignatures.dispatch(bossAbilityPhaseTicks" in source
    # Both spells really exist as server implementations.
    assert "private String startRiftFireRing(" in source
    assert "private String startInfernalForge(" in source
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
    assert "clearOverloadSignatureCasts();" in source
    assert "overloadSignatures.reset();" in source
    assert "overloadFireRingTask.cancel();" in source
    assert "overloadForgeTask.cancel();" in source


def test_the_burning_floor_never_blocks_the_ring_or_forge_forever():
    """V7 §10.3.3/§10.4: the Inferno is background, not a heavy-attack slot.

    ``ArenaInfernoPolicy`` may forbid a *new* inferno or a hard restraint while
    the floor burns, but the presence of ``arenaInfernoBlocks`` must never
    deactivate the ring/forge ticker: a phase-long burning floor would then
    silently delete both set-pieces.
    """

    source = _source()
    start = source.index("private void tickOverloadSignatureCasts(")
    guard = source[start:source.index("private void clearOverloadSignatureCasts(", start)]
    assert "!arenaInfernoBlocks.isEmpty()" not in guard, (
        "the inferno floor must not gate the OVERLOAD set-pieces"
    )
    assert "bossHealthFraction" not in guard
    # The real compatibility rule still exists, just not as a blanket gate.
    assert "ArenaInfernoPolicy.allowsConcurrent(" in source
