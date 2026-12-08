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


def test_the_transfer_volume_covers_the_square_and_the_published_circle():
    text = source()
    context = body(text, 'EndEventBridgeV4Access.EventContext currentEndEventBridgeContext(')
    volume = body(text, 'private EndRiftPresentationEnvelope ensureEndRiftPresentationEnvelope(')
    assert 'ensureEndRiftPresentationEnvelope(world, eventUuid)' in context
    assert 'lastSealArena.publishedGeometry(' in volume
    assert 'plan.digest().equalsIgnoreCase(approved)' in volume
    assert 'plan.x() - plan.radius()' in volume and 'plan.z() + plan.radius()' in volume
    assert 'Math.min(arenaMinY, plan.rescueY())' in volume


def test_the_bound_context_has_durable_ownership_before_first_bind():
    volume = body(source(), 'private EndRiftPresentationEnvelope ensureEndRiftPresentationEnvelope(')
    assert 'EndRiftPresentationEnvelope.decode(presentationEnvelopeState)' in volume
    assert 'restored.owns(eventUuid, generation, dimension)' in volume
    assert 'saveStateSync()' in volume and 'presentationEnvelope = null' in volume
