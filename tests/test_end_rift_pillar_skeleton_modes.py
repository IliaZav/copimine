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


def test_the_policy_has_one_restore_volume():
    text = POLICY.read_text(encoding='utf-8')
    assert 'ROLE_VOLUME_ABOVE_FLOOR' in text, (
        'the marksman restore needs one authoritative height contract')
    assert 'savedHeightPlausible' in text
    assert 'PLATFORM_HEIGHT' in text, 'the platform height is the real upper bound'


def test_restore_accepts_landed_and_platform_actors():
    restore = body(runtime(), 'public void restore(Map<String,String> data)')
    actor = restore[restore.index('if (pillarSkeletonSpawned)'):]
    saved = actor[actor.index('Location savedAt = marksman.getLocation();'):]
    saved = saved[:saved.index('pillarSkeleton = marksman;')]
    assert '3.0D' not in saved, (
        'a hard-coded three-block ceiling rejects a real platform actor and a '
        'legitimately landed one')
    assert 'WaveSixPillarSkeletonPolicy.savedHeightPlausible(' in saved, (
        'validation must use the shared role volume')


def test_restore_puts_the_actor_back_into_its_saved_mode():
    restore = body(runtime(), 'public void restore(Map<String,String> data)')
    actor = restore[restore.index('if (pillarSkeletonSpawned)'):]
    assert 'pillarSkeleton = marksman;' in actor
    assert 'if (!skeletonFallen)' in actor
    assert 'setGravity(false)' in actor, (
        'a platform actor resumes the host-owned patrol (no gravity)')
    assert 'marksman.setAI(true)' in actor, (
        'an AI-disabled fall must not stay disabled after a restart')


def test_the_wave_ai_owner_never_repaths_the_platform_actor():
    event = EVENT.read_text(encoding='utf-8')
    ai = body(event, 'private boolean isWaveAiCombatEntity(Entity entity)')
    assert 'isPillarMarksmanOnPlatform(entity)' in ai, (
        'the generic wave AI would path and clamp the marksman on the platform')
    matcher = body(event, 'private boolean isPillarMarksmanOnPlatform(Entity entity)')
    assert 'marksmanOnPlatform()' in matcher, (
        'the platform state is the encounter\'s, not a guess from physics')


def test_each_mode_owns_its_motion():
    spawn = body(runtime(), 'private void spawnPillarSkeleton(')
    assert 'setGravity(false)' in spawn, 'the platform actor is not physics-driven'
    drop = body(runtime(), 'private void dropPillarSkeleton(')
    assert 'setAI(false)' in drop and 'setGravity(true)' in drop, (
        'the fall is a gravity-driven drop with AI off, not a teleport')
    landed = body(runtime(), 'private void landPillarSkeleton(')
    assert 'checkpoint()' in landed, 'a landing must be saved before it is relied on'
