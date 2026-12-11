"""A12 / V7-91: the boss forge is a rare Overload event, not an HP window.

§10.3.2 makes the forge a global Overload cast with its own cooldown: first
request 480 ticks into the active phase, at most twice per phase. The shipped
code bound it to HP thresholds (0.36 / 0.31), so a phase that never crossed 0.31,
or that reached the window while the heavy slot was busy, silently deleted the
cast. It is a different mechanic from the Wave 6 Ram forge and only shares the
name.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EVENT = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'


def body(text: str, signature: str) -> str:
    start = text.index(signature)
    open_at = text.index('{', start)
    depth = 0
    for index in range(open_at, len(text)):
        if text[index] == '{':
            depth += 1
        elif text[index] == '}':
            depth -= 1
            if depth == 0:
                return text[open_at:index + 1]
    raise AssertionError('unterminated: ' + signature)


def event() -> str:
    return EVENT.read_text(encoding='utf-8')


def test_the_forge_uses_two_phase_clock_opportunities_instead_of_hp_thresholds():
    schedule = EVENT.parent / 'domain/OverloadSignatureSchedule.java'
    policy = schedule.read_text(encoding='utf-8')
    assert 'RING(240, RiftFireRingPolicy.COOLDOWN_TICKS)' in policy
    assert 'FORGE(480, InfernalForgePolicy.COOLDOWN_TICKS)' in policy
    assert 'MAX_ACCEPTED = 2' in policy
    loop = body(event(), 'private void tickOverloadSignatureCasts(')
    assert 'overloadSignatures.dispatch(bossAbilityPhaseTicks' in loop
    assert 'bossHazardReservationId != null' in loop
    assert 'bossAbilityState != BossAbilityState.NONE' in loop
    assert 'OVERLOAD_INFERNAL_FORGE_THRESHOLDS' not in event()


def test_the_ring_and_the_forge_are_distinct_mechanics():
    text = event()
    # The Wave 6 Ram forge is wave-scoped terrain; the boss forge is an Overload cast.
    assert 'WAVE_SIX_FORGE_PREPARED' in text
    assert 'BOSS_SPELL_INFERNAL_FORGE' in text
    loop = body(text, 'private void tickOverloadSignatureCasts(')
    assert 'RiftRamEncounter' not in loop and 'WaveSixForgePolicy' not in loop
