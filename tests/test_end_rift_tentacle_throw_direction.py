"""A11 / V7-89: a committed throw carries the target away from the boss body.

A mobile boss cannot be assumed to stand in the arena centre. The old safe-launch
search allowed headings up to 180 degrees off the release vector and accepted any
landing six blocks from the player's origin, so a throw could be short (a drop)
or reversed (the gag pulling the player *to* the boss). The correction search is
now judged against the boss-to-target heading, and the floor of the check is the
policy predicate used by the real landing callback.
"""
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
POLICY = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/TentacleThrowPolicy.java'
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


def _probe(expression: str, argv: list[float]) -> bool:
    source = POLICY.read_text(encoding='utf-8')
    assert 'public static boolean carriesTargetAway(' in source
    import subprocess
    tmp = ROOT / '.opencode' / 'tmp' / 'a11probe'
    tmp.mkdir(parents=True, exist_ok=True)
    args = ', '.join(repr(v) for v in argv)
    java = tmp / 'A11Probe.java'
    java.write_text(
        'import me.copimine.endevent.domain.TentacleThrowPolicy;\n'
        'public final class A11Probe {\n'
        '    public static void main(String[] a) {\n'
        f'        System.out.println(TentacleThrowPolicy.{expression}({args}));\n'
        '    }\n'
        '}\n', encoding='utf-8')
    javac = subprocess.run(['javac', '-encoding', 'UTF-8', '-sourcepath',
                            str(ROOT / 'copimine-end-event' / 'src'), '-d', str(tmp), str(java)],
                           capture_output=True, text=True)
    assert javac.returncode == 0, javac.stdout + javac.stderr
    run = subprocess.run(['java', '-cp', str(tmp), 'A11Probe'], capture_output=True, text=True)
    assert run.returncode == 0, run.stdout + run.stderr
    return run.stdout.strip() == 'true'


def test_mobile_throw_is_locked_to_the_current_boss_and_a_safe_landing():
    text = EVENT.read_text(encoding='utf-8')
    release = body(text, 'private void releaseTentaclePlayer(')
    assert 'launch = chooseOutwardTentacleThrow(liveBoss(), target)' in release
    assert 'if (!mobileGrab) launch = safeTentacleThrowLaunch' in release
    search = body(text, 'private TentacleThrowPolicy.Launch chooseOutwardTentacleThrow(')
    assert 'Location source = boss.getLocation()' in search
    assert 'body.getX() - source.getX(), body.getZ() - source.getZ()' in search
    assert 'candidate -> measureTentacleFlight(target, candidate)' in search
    assert 'Math.PI' not in search and 'launchTowardArenaEdge' not in search


def test_a_short_landing_is_not_a_throw():
    # Boss at the origin, target 4 blocks out, landing only 2 blocks further.
    assert not _probe('carriesTargetAway', [0.0, 0.0, 4.0, 0.0, 6.0, 0.0])


def test_a_reversed_landing_is_not_a_throw():
    # Target 4 blocks out, landing 6 blocks on the other side of the boss.
    assert not _probe('carriesTargetAway', [0.0, 0.0, 4.0, 0.0, -2.0, 0.0])


def test_a_real_throw_carries_the_target_to_the_rim():
    assert _probe('carriesTargetAway', [0.0, 0.0, 4.0, 0.0, 24.0, 0.0])


def test_a_zero_vector_is_rejected_instead_of_guessed():
    assert not _probe('carriesTargetAway', [0.0, 0.0, 0.0, 0.0, 10.0, 0.0])
    assert not _probe('carriesTargetAway', [0.0, 0.0, 4.0, 0.0, 4.0, 0.0])


def test_a_mobile_boss_uses_its_real_body():
    # Boss not at the centre: away is measured from the boss, not [0,0].
    assert not _probe('carriesTargetAway', [10.0, 0.0, 14.0, 0.0, 10.0, 0.0])
    assert _probe('carriesTargetAway', [10.0, 0.0, 14.0, 0.0, 30.0, 0.0])
