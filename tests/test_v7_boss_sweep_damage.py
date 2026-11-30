"""Guardian preserves the native finalized value of incidental and primary hits."""
from pathlib import Path

from tests.test_boss_phase_damage_transaction_adapter import _method


ROOT = Path(__file__).resolve().parents[1]


def test_native_sweep_does_not_invent_a_weapon_multiplier():
    source = (ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java").read_text(encoding="utf-8")
    route = _method(source, "private void handleCurrentBossDamage(")
    finalized = route.index("double finalDamage = Math.max(0.0D, event.getFinalDamage())")
    classifier = route.index("BossHitClassificationPolicy.classify(", finalized)
    assert route.index("activeBossDamageOwner(") < finalized < classifier
    assert "getCooledAttackStrength" not in route and "getAttribute(" not in route
    assert "ENTITY_SWEEP_ATTACK" not in route
    assert route.index("event.setCancelled(true);", classifier) < route.index("commitCurrentBossHealth(")
