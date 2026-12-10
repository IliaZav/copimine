"""A06 / V7-84: the forge belongs to the final main tower and nothing else.

``RiftRamEncounter.buildPillar`` rebuilds every support along the Ram's route,
and each rebuild asked for a forge refresh. The refresh only tested whether the
phase says the forge is active, and a stage-0 (no accepted impacts) phase is
active, so an ordinary support at impacts 0..4 got the final tower's forge --
lava carved under a support that is not the main tower at all. The tick and the
surge were already gated by the standing main tower; the refresh was not.

These probes pin one admission: the standing main tower. They also keep the Ram
rescue tied to the same surface, so a real forge still cannot trap it.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'


def source() -> str:
    return RUNTIME.read_text(encoding='utf-8')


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


def test_the_forge_terrain_is_gated_by_the_standing_main_tower():
    refresh = body(source(), 'private void refreshForgeTerrain()')
    guard = refresh[:refresh.index('if (phase == forgePhase)')]
    assert 'ownsActiveForge(phase)' in guard
    owner = body(source(), 'private boolean ownsActiveForge(')
    assert 'mainTowerStanding()' in owner and 'phase == towerPhase()' in owner, (
        'every support rebuild calls this refresh, so only the final main '
        'tower may start carving a forge: ' + guard)


def test_a_missing_or_collapsed_main_tower_clears_instead_of_carving():
    refresh = body(source(), 'private void refreshForgeTerrain()')
    guard = refresh[:refresh.index('if (phase == forgePhase)')]
    assert 'clearForgeTerrain()' in guard, (
        'a support or a collapsed tower must actively restore its terrain')
    assert 'forgeApplyAt = -1' in guard


def test_the_tick_and_the_surge_use_the_same_admission():
    mechanisms = body(source(), 'private void tickTowerMechanisms(')
    assert 'tickForgeTerrain();' in mechanisms
    assert 'if (!mainTowerStanding()) return;' in mechanisms[mechanisms.index('tickForgeTerrain();'):], (
        'the forge tick must not run for a non-main support')
    surge = body(source(), 'private void forgeSurge(')
    assert 'forgeLive()' in surge, 'a surge without a live forge is not a forge'


def test_the_ram_rescue_still_targets_the_forge_only():
    fetch = body(source(), 'private boolean rescueRamFromForge()')
    assert 'forgeLive()' in fetch, (
        'the rescue must key off a live forge, not every pillar')
    assert 'isCarvedForgeColumn(' in fetch, (
        'the rescue may only lift the Ram out of a real carved forge column')
