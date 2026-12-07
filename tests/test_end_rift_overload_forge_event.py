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


def test_the_forge_is_not_a_threshold_list():
    text = event()
    assert 'OVERLOAD_INFERNAL_FORGE_THRESHOLDS' not in text, (
        'an HP window can be skipped or consumed while the slot is busy')
    assert 'OVERLOAD_FORGE_FIRST_REQUEST_TICKS = 480' in text, (
        'the 480-tick first request is the owner-approved value')
    assert 'OVERLOAD_FORGE_MAX_CASTS = 2' in text, (
        'the forge stays rare: at most two casts per phase')


def test_the_forge_waits_its_own_time_in_the_phase():
    text = event()
    clock = body(text, 'private void cancelBossCastForPhaseChange(')
    assert 'overloadActiveSinceTick = eventTickCounter;' in clock, (
        'the clock starts when the phase is active, not when a HP step lands')
    assert 'overloadActiveSinceTick = Long.MIN_VALUE;' in clock, (
        'leaving OVERLOAD voids the request time, so a busy slot cannot spell '
        'a queued forge for the next phase')
    loop = body(text, 'private void tickOverloadSignatureCasts(')
    assert 'eventTickCounter - overloadActiveSinceTick < OVERLOAD_FORGE_FIRST_REQUEST_TICKS' in loop
    assert 'InfernalForgePolicy.mayCast(infernalForgeLastCastTick, eventTickCounter)' in loop, (
        'the forge keeps its own cooldown and does not share ring timing')


def test_the_forge_has_its_own_cast_budget():
    loop = body(event(), 'private void tickOverloadSignatureCasts(')
    assert 'infernalForgeCasts >= OVERLOAD_FORGE_MAX_CASTS' in loop
    assert 'infernalForgeCasts++' in loop
    reset = body(event(), 'private void cancelBossCastForPhaseChange(')
    assert 'infernalForgeCasts = 0;' in reset


def test_a_busy_slot_does_not_spell_a_forge():
    loop = body(event(), 'private void tickOverloadSignatureCasts(')
    head = loop[:loop.index('double hpFraction')]
    assert 'bossAbilityState != BossAbilityState.NONE' in head, (
        'the forge must not fire while another major cast owns the boss')
    assert 'isKaguneRingCastActive()' in head
    assert 'bossHazardReservationId != null' in head


def test_the_ring_and_the_forge_are_distinct_mechanics():
    text = event()
    # The Wave 6 Ram forge is wave-scoped terrain; the boss forge is an Overload cast.
    assert 'WAVE_SIX_FORGE_PREPARED' in text
    assert 'BOSS_SPELL_INFERNAL_FORGE' in text
    loop = body(text, 'private void tickOverloadSignatureCasts(')
    assert 'RiftRamEncounter' not in loop and 'WaveSixForgePolicy' not in loop
