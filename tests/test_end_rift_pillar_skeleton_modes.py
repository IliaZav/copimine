"""A08 / V7-86: the tower marksman has one movement contract, including restore.

The final marksman lives in three states, and each one owns motion itself:

* on the platform, its position comes only from the host's patrol
  (``host.move``) and the generic wave AI must never re-path it;
* while falling it is driven by gravity with AI disabled;
* after landing it is an ordinary mob with AI and pathfinding.

The shipped restore validated the saved position against ``floor+3`` and
ignored the real fall and landing, so a legitimately landed actor (or one
caught mid-fall) could be rejected by a restart. These probes pin the saved
actor to the same three-mode contract and make the height check use the real
platform volume instead of a hard-coded guess.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'
POLICY = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/WaveSixPillarSkeletonPolicy.java'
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


def runtime() -> str:
    return RUNTIME.read_text(encoding='utf-8')


def test_restoration_uses_current_tower_and_exclusive_actor_states():
    text = runtime()
    role = body(text, 'private boolean restorableSkeletonLocation(')
    assert 'WaveSixPillarSkeletonPolicy.onPlatform(dx, dy, dz, impacts)' in role
    restore = body(text, 'public void restore(Map<String,String> data)')
    assert 'restorableSkeletonLocation(marksman.getLocation())' in restore
    assert 'restoreSpireClocks(data)' in restore and 'configureSkeletonMovement()' in restore

def test_platform_and_fall_do_not_compete_with_navigation():
    event = EVENT.read_text(encoding='utf-8')
    ai = body(event, 'private boolean isWaveAiCombatEntity(Entity entity)')
    assert 'currentSpireMovement(entity)' in ai
    rules = body(runtime(), 'private void configureSkeletonMovement()')
    assert 'Movement.PLATFORM' in rules and 'Movement.GROUNDED' in rules
    drop = body(runtime(), 'private void dropPillarSkeleton(')
    assert 'Movement.FALLING' in drop and 'configureSkeletonMovement()' in drop
    landed = body(runtime(), 'private void landPillarSkeleton(')
    assert 'checkpoint()' in landed
