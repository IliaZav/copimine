"""The production cocoon has one major-cast owner after the arena reveal."""
from pathlib import Path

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
    assert all(spell in dispatch for spell in ("KAGUNE_ERUPTION", "KAGUNE_STAB", "SMALL_KAGUNE"))
    collapse = _method(source, "private void beginCocoonFall(")
    assert "lastSealMajorCasts.clear()" in collapse
    assert 'clearKaguneRingCast("cocoon-broken")' in collapse
