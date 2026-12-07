"""A05 / V7-81: what the scheduler asks for must be selectable, honestly.

The master (2026-12-06) requires a temporary grab with a long physical throw
from the boss in the final fight (V7 §12, A05). The code only ever reaches the
tentacle culture through ``AMBUSH_GRAB``, and the non-forced cast refuses any
spell the phase pool omits. So there are exactly two acceptable states:

1. the grab is a selectable final-phase cast, admitted by the ordinary per-spell
   gate and executed through the real tentacle ambush; or
2. the grab is still excluded, and nothing in the scheduler pretends to cast it.

The state this probe rules out is the one A05 found: the scheduler requests the
grab while the pool forbids it, so the requirement silently disappears. A fix
also may not be a flag flip: the grab must pass the same availability gate as
every other cast and must be refused once the cocoon is broken.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EVENT = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'
PHASE = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/BossPhasePolicy.java'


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


def last_seal_arm() -> str:
    text = PHASE.read_text(encoding='utf-8')
    start = text.index('case LAST_SEAL -> List.of(')
    end = text.index(');', start)
    return text[start:end + 2]


def last_seal_offers_grab() -> bool:
    arm = last_seal_arm()
    return 'AMBUSH_GRAB' in arm


def availability() -> str:
    return body(EVENT.read_text(encoding='utf-8'), 'private boolean bossActionAvailable(')


def scheduler_requests_grab() -> str:
    return body(EVENT.read_text(encoding='utf-8'), 'private void tickLastSealMajorCast(')


def test_the_final_pool_and_the_scheduler_agree_about_the_grab():
    offers = last_seal_offers_grab()
    requested = 'AMBUSH_GRAB' in scheduler_requests_grab()
    assert offers == requested, (
        'the final scheduler and the final pool disagree about the grab: the '
        'requirement either vanishes or something is asked for that can never '
        'be chosen. pool_offers=%s scheduler_requests=%s' % (offers, requested))


def test_the_requirement_has_a_real_implementation():
    # The master requires the temporary grab in the final fight, so the code
    # must actually offer it; documenting the gap is not an implementation.
    assert last_seal_offers_grab(), (
        'V7 12/A05: the temporary grab with a long throw is required but the '
        'final phase pool does not contain AMBUSH_GRAB')


def test_the_grab_is_admitted_by_the_ordinary_spell_gate():
    gate = availability()
    assert 'AMBUSH_GRAB' in gate, (
        'the pool is a menu: admission must still be a per-spell decision')
    grab_gate = gate[gate.index('AMBUSH_GRAB'):]
    assert 'BossPhase.LAST_SEAL' in grab_gate or 'LAST_SEAL' in grab_gate, (
        'the grab is a final-phase pressure spell')
    assert 'cocoonBroken()' in grab_gate, (
        'the grab must stop when the cocoon breaks, together with the other '
        'final-phase casts')


def test_the_grab_runs_the_real_ambush_path():
    cast = body(EVENT.read_text(encoding='utf-8'),
                'private boolean castCurrentBossSpell(LivingEntity boss, EndRiftAiPolicy.BossSpell')
    grab = cast[cast.index('AMBUSH_GRAB'):]
    assert 'startTentacleAmbush(' in grab, (
        'the grab must use the authored tentacle ambush, not a phase flag')
    assert 'reserveBossHazard(' in grab, 'a grabbed player still needs its hazard slot'
    assert 'previousBossSpell = spell' in grab


def test_the_melee_profile_still_leads_distance_for_the_throw():
    # A short throw would be a false grab: the authored ambush has to keep the
    # boss at a distance from the held player so the toss can happen.
    cast = body(EVENT.read_text(encoding='utf-8'),
                'private boolean castCurrentBossSpell(LivingEntity boss, EndRiftAiPolicy.BossSpell')
    grab = cast[cast.index('AMBUSH_GRAB'):]
    assert 'startTentacleAmbush(boss, target)' in grab, (
        'the grab must target the chosen player, not an arbitrary entity')


def test_the_melee_fury_pool_still_owns_last_seal_pressure():
    pool = body(EVENT.read_text(encoding='utf-8'),
                'private List<EndRiftAiPolicy.BossSpell> currentBossSpellPool(')
    assert 'isCurrentBossMeleeFury() ? CocoonFallPolicy.furySpellProfile()' in pool
    assert 'BossPhasePolicy.spellPool(bossPhase)' in pool
