"""A02 / V7-80 (client half): a reasserted bind must still be exact.

The server fix pins one transfer volume per generation. That only works if the
client keeps enforcing the rule it already had: a reassertion of the same
generation may repeat the identical bounds and nothing else. These probes make
sure the fix was not smuggled in by weakening validation.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PROTOCOL = ROOT / 'tools/minecraft-26.3/client/src/main/java/me/copimine/client/ClientBridgeProtocolV4.java'


def source() -> str:
    return PROTOCOL.read_text(encoding='utf-8')


def test_a_reassertion_must_repeat_the_identical_bounds():
    text = source()
    assert 'activeEventContext.bounds().equals(bounds)' in text
    assert 'End Event context reassertion changed the active arena bounds' in text


def test_a_reassertion_still_advances_the_generation_history():
    text = source()
    assert 'End Event context reassertion has a stale generation' in text
    assert 'recordGeneration(body.generation())' in text


def test_a_bind_of_the_same_generation_that_advanced_is_never_accepted():
    text = source()
    assert 'End Event bind did not advance its generation high-water mark' in text
    assert 'exactUnbindRebind' in text


def test_mutations_still_require_their_exact_active_context():
    text = source()
    assert 'End Event mutation arrived without its exact active context' in text
    assert 'End Event stream mutated before reasserting its active context' in text
