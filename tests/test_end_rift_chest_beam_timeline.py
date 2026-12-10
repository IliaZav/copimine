"""A03/V7-83: the authored beam timeline must not be doubled.

The old dispatcher ran its own CHARGE_TICKS window and then handed the chest
beam to a resolve stage that charged again, so the real path was 430 ticks, the
FIRE receipt was written a charge before the dangerous part and the cooldown
started before the beam stopped firing. These probes read the live source of the
end-event plugin and fail on that shape.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'
POLICY = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/ChestBeamPolicy.java'
TIMELINE = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/BossCastTimelinePolicy.java'


def source() -> str:
    return SOURCE.read_text(encoding='utf-8')


def method_body(text: str, signature: str) -> str:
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
    raise AssertionError(f'unterminated method: {signature}')


def test_the_authored_timeline_is_50_160_30_with_a_2400_cooldown():
    policy = POLICY.read_text(encoding='utf-8')
    assert re.search(r'public static final int CHARGE_TICKS = 50;', policy)
    assert re.search(r'public static final int FIRE_TICKS = 160;', policy)
    assert re.search(r'public static final int AFTERMATH_TICKS = 30;', policy)
    assert re.search(r'public static final int COOLDOWN_TICKS = 2400;', policy)


def test_the_dispatcher_does_not_charge_a_self_staged_spell_twice():
    text = source()
    body = method_body(text, 'private boolean telegraphBossSpell(')
    # The charge length used by the dispatcher must come from the shared policy,
    # not from the spell's own telegraph, which is why the old code staged the
    # beam for two full charges.
    assert 'dispatcherTelegraphTicks(spell)' in body
    assert 'int telegraphTicks = spellTelegraphTicks(spell);' not in body
    # A spell that owns its resolve stage must release the body when the
    # dispatcher is done, otherwise the charge is followed by a frozen stand.
    assert 'ownsResolvedTimeline(spell)' in body


def test_the_chest_beam_owns_its_whole_timeline():
    text = source()
    helper = method_body(text, 'private static boolean ownsResolvedTimeline(')
    assert 'CHEST_BEAM' in helper
    # The dispatcher must hand the beam a zero-tick charge only through the
    # shared helper, so the authored 50-tick charge is the only one.
    probe = method_body(text, 'private int dispatcherTelegraphTicks(')
    assert 'BossCastTimelinePolicy.dispatcherTelegraph(' in probe
    assert 'ownsResolvedTimeline(spell)' in probe
    start = method_body(text, 'private boolean startChestBeam(')
    tick = method_body(text, 'private void tickChestBeam(')
    assert 'runTaskTimer' in start and 'bossChestBeam != cast' in start
    assert 'cast.age++' in tick and 'ChestBeamPolicy.TOTAL_TICKS' in tick


def test_fire_is_receipted_once_inside_the_dangerous_window():
    text = source()
    tick = method_body(text, 'private void tickChestBeam(')
    assert tick.count('"BOSS_CHEST_BEAM_FIRE') == 1
    assert '!cast.fired && length > 0D && ChestBeamPolicy.damagesAt(tick)' in tick
    assert 'cast.fired = true' in tick
    contacts = method_body(text, 'private void applyChestBeamContacts(')
    assert 'tick < cast.nextHitAttempt.getOrDefault(id, 0)' in contacts
    assert 'tick + ChestBeamPolicy.CONTACT_INTERVAL_TICKS' in contacts


def test_cooldown_begins_at_terminal_completion_or_cancellation():
    text = source()
    start = method_body(text, 'private boolean startChestBeam(')
    tick = method_body(text, 'private void tickChestBeam(')
    stop = method_body(text, 'private void stopChestBeam(')
    assert 'ChestBeamPolicy.TOTAL_TICKS' in start and 'bossCastDeadlineMillis' in start
    assert 'stopChestBeam("completed")' in tick
    assert 'bossChestBeamCooldownUntilTick = eventTickCounter + ChestBeamPolicy.COOLDOWN_TICKS' in stop
    assert 'bossChestBeamCooldownUntilTick =' not in start


def test_the_cooldown_policy_is_the_authored_end_of_the_dangerous_part():
    timeline = TIMELINE.read_text(encoding='utf-8')
    body = method_body(timeline, 'public static long cooldownFrom(')
    assert 'releaseTick(chargeTicks) + Math.max(0, fireTicks)' in body
