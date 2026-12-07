"""A02 / V7-80: the client must see the whole transfer volume before CONTEXT_BIND.

The bridge used to extend the arena bounds when the Last Seal hall opened
(``activeHall.x() - activeHall.radius()``), so a player who was already bound
received new bounds for the same generation. ``ClientBridgeProtocolV4``
correctly rejects that as a re-bind conflict, which is why the client logged
``End Event context reassertion changed the active arena bounds`` and stopped
applying data for 85 seconds (master section 24.3).

The transfer volume is now the square plus every radius the present plan will
ever produce, so it is constant from the first bind until the attempt ends.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'


def source() -> str:
    return SOURCE.read_text(encoding='utf-8')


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


def test_the_bridge_context_never_grows_when_the_hall_opens():
    context = body(source(), 'EndEventBridgeV4Access.EventContext currentEndEventBridgeContext(')
    assert 'activeHall' not in context, (
        'the context must not depend on a boolean "opened" flag; otherwise the '
        'same generation gets two different volumes')
    assert 'Math.min(arenaMinX' not in context and 'Math.max(arenaMaxX' not in context, (
        'the bounds must not be widened when the hall opens')


def test_the_transfer_volume_covers_the_square_and_every_presented_radius():
    context = body(source(), 'EndEventBridgeV4Access.EventContext currentEndEventBridgeContext(')
    volume = body(source(), 'private EndEventBridgeV4Access.EventContext transferVolumeContext(')
    assert 'transferVolumeContext(' in context, 'the bind publishes the computed volume'
    # The arithmetic itself runs in the pure policy, which
    # EndEventTransferVolumePolicyTest drives with real values. Here we only
    # require that the server actually delegates to it with the real plan.
    assert 'EndEventTransferVolumePolicy.of(' in volume, (
        'the production volume must come from the tested policy')
    assert 'lastSealArena.plan()' in volume, (
        'the plan is known before the reveal, so the volume never grows later')
    assert 'new EndEventTransferVolumePolicy.Hall(' in volume, (
        'the authored plan must be handed over, not a placeholder')


def test_the_bound_context_is_the_pinned_one():
    context = body(source(), 'EndEventBridgeV4Access.EventContext currentEndEventBridgeContext(')
    assert 'boundEndEventBridgeContext' in context, (
        'the published context must be the instance pinned for this generation')
