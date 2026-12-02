"""Legacy small-actor cleanup and melee remain scoped; siege ID routes to the finite ring."""
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MONOLITH = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
POLICY = ROOT / "copimine-end-event/src/me/copimine/endevent/domain/SmallKaguneSpawnPolicy.java"


def test_old_spell_id_dispatches_the_finite_ring():
    source = MONOLITH.read_text("utf-8")
    start = source.index("if (spell == EndRiftAiPolicy.BossSpell.SMALL_KAGUNE) {")
    end = source.index("Player target = currentBrainTarget", start)
    assert "startKaguneRingCast(boss)" in source[start:end]
    assert "spawnTentacle(" not in source[start:end]


def test_policy_declares_the_thirty_living_cap():
    source = POLICY.read_text("utf-8")
    assert "MAX_LIVING = 30" in source
    assert "RETIRED_TEMPORARY_LIMIT = 6" in source


def test_lifetime_expiry_is_retired_not_merely_lengthened():
    """Contract 18.1: each survives until players actually kill it."""
    policy = ROOT / "copimine-end-event/src/me/copimine/endevent/domain/SmallKagunePolicy.java"
    source = policy.read_text("utf-8")
    assert "public static boolean expired(long nowTick, long expiresAtTick) {\n        return false;" in source, (
        "expired must be hard-false; a long timer is still not 'survives until killed'"
    )


def test_small_kagune_strike_from_fixed_anchors_and_retire_if_deserted():
    """The V7 owner replaced whole-body movement with rooted attacks."""
    source = MONOLITH.read_text("utf-8")
    small = source[source.index("private void tickSmallKagune(ItemDisplay display"):
                   source.index("private boolean smallKaguneFaces(")]
    assert "pursueSmallKagune" not in source
    assert "teleportCombatEntity(" not in small
    assert "withinSmallKaguneRange(display, player)" in small
    assert "carrier.hasLineOfSight(player)" in small
    assert "SMALL_WINDUP" in small and "SMALL_STRIKE" in small
    assert "elapsed >= 120L" in small and "TentacleAnimationPolicy.State.RETRACT" in small
