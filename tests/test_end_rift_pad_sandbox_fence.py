"""A10 / V7-88: seal pads and runes belong to an attempt, never to a sandbox.

``/cmend wave spawn`` leaves the official state machine in READY_FOR_PLAYERS
while a disposable test wave is active. The persisted-visual repair rebuilt the
rune overlays straight from the saved pad roster, so a test spawn could draw the
Last Seal runes (the OCCUPIED profile is ``minecraft:note``) next to a sandbox
wave. The pad floor, the Core and every combat telegraph stay; only the
attempt-bound rune layer is fenced.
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


def test_one_gate_decides_whether_the_rune_layer_exists():
    text = event()
    assert 'private boolean padRuneVisible()' in text, (
        'the rebuild and the repair must share one visibility gate')
    gate = body(text, 'private boolean padRuneVisible()')
    assert 'ritualPadsVisible()' in gate, 'the phase gate is the base admission'


def test_the_repair_tick_cannot_rebuild_runes_outside_an_attempt():
    repair = body(event(), 'private void maintainRitualVisuals()')
    head = repair[:repair.index('World world = Bukkit.getWorld(worldName);')]
    assert 'padRuneVisible()' in head, (
        'an active test wave sits in READY_FOR_PLAYERS and the repair used to '
        'rebuild the Last Seal runes from the saved roster anyway')


def test_a_test_gate_does_not_count_as_an_attempt():
    gate = body(event(), 'private boolean ritualPadsVisible()')
    assert 'isCombatPhase()' in gate
    assert 'UNLOCKED' not in gate, 'the sandbox lives in READY_FOR_PLAYERS, not UNLOCKED'


def test_the_pad_floor_and_the_core_are_not_gated():
    text = event()
    # Only the rune layer is attempt-bound; the physical pad floor stays.
    assert 'padRuneVisible()' not in body(text, 'private void rebuildPersistedVisuals()'), (
        'rebuildPersistedVisuals also restores the Core and the physical pads')


def test_the_occupied_profile_is_still_the_note():
    policy = (ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/'
              'ZoneVisualPolicy.java').read_text(encoding='utf-8')
    assert '"minecraft:note"' in policy, (
        'the audit names this as the visible symptom of a pad in a wrong phase')
